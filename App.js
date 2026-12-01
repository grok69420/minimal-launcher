import React, {useState, useEffect, useCallback} from 'react';
import {StyleSheet, StatusBar, BackHandler, DeviceEventEmitter} from 'react-native';
import HomeScreen from './src/screens/HomeScreen';
import AppDrawerScreen from './src/screens/AppDrawerScreen';
import BlockedAppsScreen from './src/screens/BlockedAppsScreen';
import PermissionsScreen from './src/screens/PermissionsScreen';
import PinScreen from './src/screens/PinScreen';
import SettingsScreen from './src/screens/SettingsScreen';
import FadeInView from './src/components/FadeInView';
import ErrorBoundary from './src/components/ErrorBoundary';
import SystemBarsFrame from './src/components/SystemBarsFrame';
import {SafeAreaProvider} from 'react-native-safe-area-context';
import {reportTo} from './src/utils/report';
import {colors} from './src/theme';
import {MODES, scheduledMode} from './src/utils/modes';
import {backTarget, HOME_PRESSED_EVENT} from './src/utils/navigation';
import {DEFAULT_SETTINGS, loadSettings, saveSettings, themedMode} from './src/utils/settings';
import {
  hasPin,
  getPermissionStatus,
  startBlockerService,
  getFocusState,
  startFocusTimer,
  stopFocusTimer,
} from './src/utils/nativeApi';
import {explainStrict} from './src/utils/rules';

export default function App() {
  return (
    <SafeAreaProvider>
      <Launcher />
    </SafeAreaProvider>
  );
}

function Launcher() {
  const [screen, setScreen] = useState('home');
  const [pendingAfterPin, setPendingAfterPin] = useState('blocked');
  const [now, setNow] = useState(new Date());
  const [modeOverride, setModeOverride] = useState(null);
  const [settings, setSettings] = useState(DEFAULT_SETTINGS);

  useEffect(() => {
    loadSettings().then(setSettings).catch(reportTo('settings.load'));
  }, []);
  const updateSettings = useCallback(patch => {
    setSettings(s => {
      const next = {...s, ...patch};
      saveSettings(next).catch(e => {
        // Refused (strict mode): go back to what is saved.
        if (explainStrict(e)) loadSettings().then(setSettings).catch(reportTo('settings.load'));
        else reportTo('settings.save')(e);
      });
      return next;
    });
  }, []);

  // Focus timer: while it runs the mode is Focus.
  const [focusUntil, setFocusUntil] = useState(0);
  const refreshFocus = useCallback(() => {
    Promise.resolve()
      .then(() => getFocusState())
      .then(f => setFocusUntil((f && f.focusUntil) || 0))
      .catch(reportTo('focus.state'));
  }, []);
  useEffect(refreshFocus, [refreshFocus]);
  const startTimer = useCallback(
    minutes => startFocusTimer(minutes).then(setFocusUntil).catch(reportTo('focus.start')),
    [],
  );
  const stopTimer = useCallback(
    () =>
      stopFocusTimer()
        .then(() => setFocusUntil(0))
        .catch(e => {
          if (!explainStrict(e)) reportTo('focus.stop')(e);
        }),
    [],
  );

  // Tick the clock and re-evaluate the focus-mode schedule.
  useEffect(() => {
    const t = setInterval(() => setNow(new Date()), 15000);
    return () => clearInterval(t);
  }, []);

  const scheduledKey = scheduledMode(now);
  // A hand-picked mode lasts until the schedule moves to the next mode.
  const [overrideFor, setOverrideFor] = useState(null);
  useEffect(() => {
    if (overrideFor && overrideFor !== scheduledKey) {
      setModeOverride(null);
      setOverrideFor(null);
    }
  }, [scheduledKey, overrideFor]);
  const timerOn = focusUntil > now.getTime();
  const mode = themedMode(MODES[timerOn ? 'focus' : modeOverride || scheduledKey], settings.theme);
  const pickMode = useCallback(
    key => {
      setModeOverride(key === scheduledKey ? null : key);
      setOverrideFor(key === scheduledKey ? null : scheduledKey);
    },
    [scheduledKey],
  );

  // Start the blocker as soon as the launcher opens, if it's allowed to run.
  useEffect(() => {
    getPermissionStatus()
      .then(s => {
        if (s.usageStats && s.overlay) startBlockerService().catch(reportTo('app'));
      })
      .catch(reportTo('app'));
  }, []);

  // Android Back: see backTarget. Always handled, so a launcher never exits.
  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      const target = backTarget(screen);
      if (target) setScreen(target);
      return true;
    });
    return () => sub.remove();
  }, [screen]);

  // Android Home while the launcher is open: back to the home screen, and
  // homePresses lets the home screen close any open sheet.
  const [homePresses, setHomePresses] = useState(0);
  useEffect(() => {
    const sub = DeviceEventEmitter.addListener(HOME_PRESSED_EVENT, () => {
      setScreen('home');
      setHomePresses(n => n + 1);
    });
    return () => sub.remove();
  }, []);

  // Navigation with a PIN gate in front of the blocklist.
  const navigate = useCallback(async target => {
    if (target === 'blocked') {
      const locked = await hasPin().catch(() => false);
      if (locked) {
        setPendingAfterPin('blocked');
        setScreen('pinVerify');
        return;
      }
    }
    setScreen(target);
  }, []);

  let content;
  if (screen === 'home')
    content = (
      <HomeScreen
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
      />
    );
  else if (screen === 'drawer' || screen === 'search')
    content = (
      <AppDrawerScreen
        navigate={navigate}
        mode={mode}
        settings={settings}
        updateSettings={updateSettings}
        autoFocus={screen === 'search'}
      />
    );
  else if (screen === 'settings')
    content = (
      <SettingsScreen
        navigate={navigate}
        mode={mode}
        settings={settings}
        updateSettings={updateSettings}
      />
    );
  else if (screen === 'blocked') content = <BlockedAppsScreen navigate={navigate} />;
  else if (screen === 'permissions') content = <PermissionsScreen navigate={navigate} />;
  else if (screen === 'pinVerify')
    content = (
      <PinScreen
        mode="verify"
        onSuccess={() => setScreen(pendingAfterPin)}
        onCancel={() => setScreen('home')}
      />
    );
  else if (screen === 'pinSet')
    content = (
      <PinScreen
        mode="set"
        onSuccess={() => setScreen('blocked')}
        onCancel={() => setScreen('blocked')}
      />
    );

  const barColor =
    screen === 'home'
      ? mode.bg
      : ['drawer', 'search', 'settings'].includes(screen)
      ? mode.panel
      : colors.bg;
  return (
    <SystemBarsFrame color={barColor}>
      <StatusBar
        barStyle={screen === 'home' && mode.fg === '#141414' ? 'dark-content' : 'light-content'}
      />
      <ErrorBoundary onRestart={() => setScreen('home')}>
        <FadeInView key={screen} style={styles.fill}>
          {content}
        </FadeInView>
      </ErrorBoundary>
    </SystemBarsFrame>
  );
}

const styles = StyleSheet.create({
  fill: {flex: 1},
});
