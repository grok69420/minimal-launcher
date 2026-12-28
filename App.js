import React, {memo, useState, useEffect, useCallback, useRef} from 'react';
import {
  View,
  StyleSheet,
  StatusBar,
  BackHandler,
  DeviceEventEmitter,
  Alert,
  AppState,
  useWindowDimensions,
} from 'react-native';
import Animated, {
  useSharedValue,
  useAnimatedStyle,
  withSpring,
  interpolate,
  Extrapolation,
} from 'react-native-reanimated';
import {scheduleOnUI} from 'react-native-worklets';
import {GestureHandlerRootView} from 'react-native-gesture-handler';
import HomeScreen from './src/screens/HomeScreen';
import AppDrawerScreen from './src/screens/AppDrawerScreen';
import BlockedAppsScreen from './src/screens/BlockedAppsScreen';
import PermissionsScreen from './src/screens/PermissionsScreen';
import PinScreen from './src/screens/PinScreen';
import GuideScreen from './src/screens/GuideScreen';
import SettingsScreen from './src/screens/SettingsScreen';
import FadeInView from './src/components/FadeInView';
import ErrorBoundary from './src/components/ErrorBoundary';
import SystemBarsFrame from './src/components/SystemBarsFrame';
import {SafeAreaProvider} from 'react-native-safe-area-context';
import {reportTo} from './src/utils/report';
import {PANEL_SPRING} from './src/utils/motion';
import {MODES, currentMode, pickMode as pickedFor, pickStrictMode, scheduledMode, timeOfDay} from './src/utils/modes';
import {needsPin, stopNeedsPin} from './src/utils/blocks';
import {HOME_ONLY, HOME_PRESSED_EVENT, goBack, openScreen} from './src/utils/navigation';
import {DEFAULT_SETTINGS, loadSettings, saveSettings} from './src/utils/settings';
import {
  hasPin,
  isBlockingEnabled,
  getBlockedApps,
  getFocusState,
  startFocusTimer,
  stopFocusTimer,
  setRotation,
} from './src/utils/nativeApi';
import {colors} from './src/theme';
import {explainStrict} from './src/utils/rules';

// Home and the app list are on screen together, one sliding over the other.
// memo: each redraws only for its own changes, so opening the list doesn't
// redraw home mid-slide, and the clock doesn't redraw the hidden list.
const Home = memo(HomeScreen);
const AppList = memo(AppDrawerScreen);

export default function App() {
  return (
    <GestureHandlerRootView style={styles.fill}>
      <SafeAreaProvider>
        <Launcher />
      </SafeAreaProvider>
    </GestureHandlerRootView>
  );
}

function Launcher() {
  const [stack, setStack] = useState(HOME_ONLY);
  const screen = stack[stack.length - 1];
  const back = useCallback(() => setStack(goBack), []);
  const [blockingCheck, setBlockingCheck] = useState(null);
  // What to do once the PIN is entered.
  const afterPin = useRef(null);
  const [now, setNow] = useState(new Date());
  const [settings, setSettings] = useState(DEFAULT_SETTINGS);

  const settingsRef = useRef(null);
  const pendingSettings = useRef(Promise.resolve());
  // patch: the changed settings, or a function that makes them from the saved ones.
  const updateSettings = useCallback(patch => {
    const apply = async () => {
      try {
        const saved = settingsRef.current ?? await loadSettings();
        if (!patch) {
          settingsRef.current = saved;
          setSettings(saved);
          return true;
        }
        const next = {...saved, ...(typeof patch === 'function' ? patch(saved) : patch)};
        await saveSettings(next);
        settingsRef.current = next;
        setSettings(next);
        return true;
      } catch (error) {
        if (!explainStrict(error)) {
          reportTo(patch ? 'settings.save' : 'settings.load')(error);
          if (patch) Alert.alert('Couldn’t save settings', 'Try saving again.');
        }
        return false;
      }
    };
    const queued = pendingSettings.current.then(apply);
    pendingSettings.current = queued;
    return queued;
  }, []);

  useEffect(() => {
    updateSettings(null)
      .then(async ok => {
        // A new install starts with the guide.
        if (!ok || settingsRef.current.guideDone) return;
        const list = await getBlockedApps();
        if (!list.length) setStack(s => openScreen(s, 'guide'));
      })
      .catch(reportTo('guide.start'));
  }, [updateSettings]);

  // Focus timer: while it runs the mode is Focus.
  const [focusUntil, setFocusUntil] = useState(0);
  const refreshFocus = useCallback(() => {
    Promise.resolve()
      .then(() => getFocusState())
      .then(f => setFocusUntil((f && f.focusUntil) || 0))
      .catch(reportTo('focus.state'));
  }, []);
  useEffect(() => {
    refreshFocus();
    // The end moves when the phone's clock is changed.
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') refreshFocus();
    });
    return () => sub.remove();
  }, [refreshFocus]);
  const startTimer = useCallback(
    minutes => startFocusTimer(minutes)
      .then(until => {
        setFocusUntil(until);
        updateSettings({focusMinutes: minutes});
      })
      .catch(reportTo('focus.start')),
    [updateSettings],
  );
  // Tick the clock and re-evaluate the focus-mode schedule.
  // Ticks right as each minute starts, and when a focus timer ends.
  useEffect(() => {
    let t;
    const tick = () => {
      clearTimeout(t);
      const at = Date.now();
      setNow(new Date(at));
      const toMinute = 60000 - (at % 60000);
      const toTimerEnd = focusUntil > at ? focusUntil - at : Infinity;
      t = setTimeout(tick, Math.min(toMinute, toTimerEnd) + 20);
    };
    tick();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') tick();
    });
    return () => {
      clearTimeout(t);
      sub.remove();
    };
  }, [focusUntil]);

  const scheduledKey = scheduledMode(now, settings.modeSchedule);
  const timerOn = focusUntil > now.getTime();
  const modeKey = timerOn ? 'focus' : currentMode(settings, now);
  const mode = MODES[modeKey];
  // Screen rotation choice (MainActivity also applies it at start).
  useEffect(() => {
    Promise.resolve()
      .then(() => setRotation(settings.rotation || 'phone'))
      .catch(reportTo('settings.rotation'));
  }, [settings.rotation]);

  // Android Back. Always handled, so a launcher never exits.
  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      back();
      return true;
    });
    return () => sub.remove();
  }, [back]);

  // Android Home while the launcher is open: back to the home screen, and
  // homePresses lets the home screen close any open sheet.
  const [homePresses, setHomePresses] = useState(0);
  useEffect(() => {
    const sub = DeviceEventEmitter.addListener(HOME_PRESSED_EVENT, () => {
      // Granting access can end with a press on Home: carry on with the guide.
      setStack(s => (s[s.length - 1] === 'guide' ? s : HOME_ONLY));
      setHomePresses(n => n + 1);
    });
    return () => sub.remove();
  }, []);

  // Runs action, after asking for the PIN if one is set.
  const withPin = useCallback(async action => {
    const locked = await hasPin().catch(() => false);
    if (!locked) return action();
    afterPin.current = action;
    setStack(s => openScreen(s, 'pinVerify'));
  }, []);
  const pinPassed = useCallback(async () => {
    const action = afterPin.current;
    afterPin.current = null;
    // Finish the change first, so the screen behind shows it.
    if (action) await action();
    setStack(s => (s[s.length - 1] === 'pinVerify' ? goBack(s) : s));
  }, []);

  const stopTimer = useCallback(async () => {
    const stop = () =>
      stopFocusTimer()
        .then(() => setFocusUntil(0))
        .catch(e => {
          if (!explainStrict(e)) reportTo('focus.stop')(e);
        });
    const enabled = await isBlockingEnabled().catch(() => true);
    return stopNeedsPin(settingsRef.current || DEFAULT_SETTINGS, enabled) ? withPin(stop) : stop();
  }, [withPin]);

  // Saves settings, asking for the PIN first if they would loosen blocking.
  const changeSettings = useCallback(
    patch => {
      const old = settingsRef.current;
      const next = typeof patch === 'function' ? patch(old || DEFAULT_SETTINGS) : patch;
      if (old && needsPin(old, next)) return withPin(() => updateSettings(patch));
      return updateSettings(patch);
    },
    [updateSettings, withPin],
  );

  const pickMode = useCallback(
    key => {
      const at = new Date();
      const strict = m => settings.strictModes.includes(m);
      const pickedMode = (strict(key) ? pickStrictMode : pickedFor)(key, at, settings.modeSchedule);
      const save = () => changeSettings({pickedMode});
      if (!pickedMode || !strict(key) || strict(currentMode(settings, at))) return save();
      const until = `until ${timeOfDay(new Date(pickedMode.until), settings.clock12)}`;
      return Alert.alert(
        `Start ${MODES[key].name} with strict mode?`,
        `You won’t be able to unblock apps or leave this mode ${until}.`,
        [{text: 'Cancel', style: 'cancel'}, {text: 'Start', onPress: save}],
      );
    },
    [settings, changeSettings],
  );

  // Navigation with a PIN gate in front of the blocklist.
  const navigate = useCallback(
    target => {
      if (target !== 'blocked') {
        setStack(s => openScreen(s, target));
        return;
      }
      withPin(() =>
        setStack(s => openScreen(s.filter(x => x !== 'pinVerify'), 'blocked')),
      );
    },
    [withPin],
  );

  // Home and the app list share one layer: the list stays mounted and
  // slides over home (drawerY: 0 open, screen height closed), so opening
  // and closing it is a UI-thread slide that can follow the finger.
  const {height} = useWindowDimensions();
  const drawerOpen = screen === 'drawer' || screen === 'search';
  const onHomeLayer = screen === 'home' || drawerOpen;
  const drawerY = useSharedValue(drawerOpen ? 0 : height);
  const dragging = useSharedValue(null);
  useEffect(() => {
    scheduleOnUI(() => {
      'worklet';
      // On a busy phone this can come after the next swipe has started on the
      // screen it opened. That swipe wins, or it would spring back.
      if (dragging.value === (drawerOpen ? 'list' : 'home')) return;
      dragging.value = null;
      drawerY.value = withSpring(drawerOpen ? 0 : height, PANEL_SPRING);
    });
  }, [drawerOpen, height, drawerY, dragging]);
  const drawerStyle = useAnimatedStyle(() => ({transform: [{translateY: drawerY.value}]}));
  // Home eases back and dims a little as the list comes over it.
  const homeStyle = useAnimatedStyle(() => {
    const open = interpolate(drawerY.value, [0, height], [1, 0], Extrapolation.CLAMP);
    return {opacity: 1 - open * 0.5, transform: [{scale: 1 - open * 0.06}]};
  });

  let content;
  if (onHomeLayer)
    content = (
      <View style={styles.fill}>
        <Animated.View
          style={[styles.fill, homeStyle]}
          importantForAccessibility={drawerOpen ? 'no-hide-descendants' : 'auto'}>
          <Home
        navigate={navigate}
        mode={mode}
        scheduledKey={scheduledKey}
        now={now}
        onPickMode={pickMode}
        homePresses={homePresses}
        settings={settings}
        focusUntil={timerOn ? focusUntil : 0}
        onStartTimer={startTimer}
        onStopTimer={stopTimer}
        blockingCheckPending={blockingCheck === 'confirm'}
            drawerY={drawerY}
            dragging={dragging}
          />
        </Animated.View>
        <Animated.View
          style={[StyleSheet.absoluteFill, drawerStyle]}
          pointerEvents={drawerOpen ? 'auto' : 'none'}
          importantForAccessibility={drawerOpen ? 'auto' : 'no-hide-descendants'}>
          <AppList
            navigate={navigate}
            withPin={withPin}
            mode={mode}
            settings={settings}
            updateSettings={changeSettings}
            autoFocus={screen === 'search'}
            visible={drawerOpen}
            now={drawerOpen ? now : null}
            drawerY={drawerY}
            dragging={dragging}
          />
        </Animated.View>
      </View>
    );
  else if (screen === 'settings')
    content = (
      <SettingsScreen
        navigate={navigate}
        settings={settings}
        updateSettings={changeSettings}
      />
    );
  else if (screen === 'guide')
    content = (
      <GuideScreen
        onDone={() => {
          updateSettings({guideDone: true});
          back();
        }}
      />
    );
  else if (screen === 'blocked')
    content = (
      <BlockedAppsScreen
        navigate={navigate}
        onBack={back}
        mode={mode}
        settings={settings}
        updateSettings={updateSettings}
      />
    );
  else if (screen === 'permissions')
    content = (
      <PermissionsScreen
        navigate={navigate}
        onBack={back}
        mode={mode}
        settings={settings}
        testStep={blockingCheck}
        setTestStep={setBlockingCheck}
        focusUntil={timerOn ? focusUntil : 0}
      />
    );
  else if (screen === 'pinVerify')
    content = (
      <PinScreen
        mode="verify"
        onSuccess={pinPassed}
        onCancel={back}
      />
    );
  else if (screen === 'pinSet')
    content = (
      <PinScreen
        mode="set"
        onSuccess={back}
        onCancel={back}
      />
    );

  return (
    <SystemBarsFrame color={colors.bg}>
      <StatusBar barStyle="light-content" />
      <ErrorBoundary onRestart={() => setStack(HOME_ONLY)}>
        <FadeInView key={onHomeLayer ? 'home' : screen} style={styles.fill}>
          {content}
        </FadeInView>
      </ErrorBoundary>
    </SystemBarsFrame>
  );
}

const styles = StyleSheet.create({
  fill: {flex: 1},
});
