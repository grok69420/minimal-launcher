import React, {useState, useEffect, useRef, useCallback, useMemo} from 'react';
import {
  View,
  Text,
  Pressable,
  StyleSheet,
  AppState,
  useWindowDimensions,
} from 'react-native';
import PressScale from '../components/PressScale';
import {launchApp, openDefault, lockScreen} from '../utils/nativeApi';
import {knownApps, knownBlocked, loadApps, loadBlocked} from '../utils/appList';
import useBlockingStatus, {BLOCKING_STATUS} from '../utils/useBlockingStatus';
import {reportTo} from '../utils/report';
import {askAccessibility} from '../utils/disclosures';
import {openApp} from '../utils/apps';
import {clockParts, pickedNow, scheduledEnd, timeOfDay} from '../utils/modes';
import {blockedIn} from '../utils/blocks';
import {pickFavourites} from '../utils/favourites';
import {isLeftOut} from '../utils/essentials';
import {homeLayout} from '../utils/homeLayout';
import {useSharedValue, withSpring} from 'react-native-reanimated';
import {scheduleOnRN} from 'react-native-worklets';
import {GestureDetector, usePanGesture} from 'react-native-gesture-handler';
import ModeSheet from '../components/ModeSheet';
import {PANEL_SPRING, shouldFinish} from '../utils/motion';
import {DEFAULT_SETTINGS, withNames, textStyle} from '../utils/settings';

// Open the app the user chose for a role, or the system default.
export function openRole(pkg, kind) {
  const p = pkg ? launchApp(pkg).catch(() => openDefault(kind)) : openDefault(kind);
  return p.catch(reportTo(`home.${kind}`));
}

// Movement (points) before a touch on home counts as a swipe.
const SWIPE_START = 15;

// Which way a finished swipe went, or null.
export function swipeDirection(dx, dy) {
  if (Math.abs(dy) >= Math.abs(dx)) {
    if (dy < -60) return 'up';
    return null;
  }
  if (dx > 80) return 'right';
  if (dx < -80) return 'left';
  return null;
}

export default function HomeScreen({
  navigate,
  mode,
  scheduledKey,
  now,
  onPickMode,
  homePresses = 0,
  settings = DEFAULT_SETTINGS,
  focusUntil = 0,
  onStartTimer,
  onStopTimer,
  blockingCheckPending,
  // How far the app list is slid down (screen height = closed). A swipe up
  // drags the list in with the finger.
  drawerY,
  // Who is moving the list by hand: 'home', 'list' or null.
  dragging,
}) {
  const [apps, setApps] = useState(knownApps);
  const [always, setBlocked] = useState(knownBlocked);
  const blocked = useMemo(() => blockedIn(always, settings, mode.key), [always, settings, mode.key]);
  const {state: blockingState} = useBlockingStatus(focusUntil);
  const needsSetup = ['missing', 'failed', 'unknown'].includes(blockingState);
  const [modesOpen, setModesOpen] = useState(false);
  // The Home button closes the mode sheet, like Back does.
  useEffect(() => setModesOpen(false), [homePresses]);
  const {height, width, fontScale} = useWindowDimensions();
  // The space the home screen really gets, inside the system bars.
  const [frame, setFrame] = useState(null);
  const onFrame = e => {
    const {width: w, height: h} = e.nativeEvent.layout;
    if (!frame || frame.width !== w || frame.height !== h) setFrame({width: w, height: h});
  };

  const refresh = useCallback(() => {
    Promise.all([loadApps(), loadBlocked()])
      .then(([list, blockedList]) => {
        setApps(list);
        setBlocked(blockedList);
      })
      .catch(reportTo('home.apps'));
  }, []);

  useEffect(() => {
    refresh();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') refresh();
    });
    return () => sub.remove();
  }, [refresh]);

  // Finished swipes: up opens the list, search or web search; right and
  // left open the phone and camera apps.
  const onSwipe = useCallback(
    (dx, dy) => {
      const dir = swipeDirection(dx, dy);
      if (dir === 'up') {
        if (settings.swipeUp === 'web') openDefault('websearch').catch(reportTo('home.search'));
        else navigate(settings.swipeUp === 'search' ? 'search' : 'drawer');
      } else if (dir === 'right') openRole(settings.phoneApp, 'phone');
      else if (dir === 'left') openRole(settings.cameraApp, 'camera');
    },
    [settings, navigate],
  );

  // A swipe up pulls the app list in with the finger (unless swipe-up is
  // set to web search). It all runs on the UI thread.
  const ownY = useSharedValue(height);
  const listY = drawerY || ownY;
  const dragsList = settings.swipeUp !== 'web';
  const vertical = useSharedValue(false);
  // Where the finger landed, and how far it had moved when the swipe was
  // recognised: the translations below only count from there.
  const startX = useSharedValue(0);
  const startY = useSharedValue(0);
  const leadX = useSharedValue(0);
  const leadY = useSharedValue(0);
  const target = settings.swipeUp === 'search' ? 'search' : 'drawer';
  const pan = usePanGesture({
    minDistance: SWIPE_START,
    onBegin: e => {
      'worklet';
      startX.value = e.absoluteX;
      startY.value = e.absoluteY;
    },
    onActivate: e => {
      'worklet';
      leadX.value = e.absoluteX - startX.value;
      leadY.value = e.absoluteY - startY.value;
      vertical.value = Math.abs(leadY.value) >= Math.abs(leadX.value);
    },
    onUpdate: e => {
      'worklet';
      if (dragsList && vertical.value) {
        const dy = leadY.value + e.translationY + SWIPE_START;
        listY.value = Math.min(height, Math.max(0, height + dy));
        if (dragging) dragging.value = 'home';
      }
    },
    onDeactivate: e => {
      'worklet';
      const dx = leadX.value + e.translationX;
      const dy = leadY.value + e.translationY;
      if (dragsList && vertical.value) {
        const spring = {...PANEL_SPRING, velocity: e.velocityY};
        if (!e.canceled && shouldFinish(-dy, -e.velocityY, height)) {
          listY.value = withSpring(0, spring, done => {
            if (dragging) dragging.value = null;
            if (done) scheduleOnRN(navigate, target);
          });
        } else {
          listY.value = withSpring(height, spring, () => {
            if (dragging) dragging.value = null;
          });
        }
        return;
      }
      if (!e.canceled) scheduleOnRN(onSwipe, dx, dy);
    },
  });

  // Double tap on an empty part of the home screen locks the phone. The row
  // containers below pass taps through (box-none) so their gaps count as empty.
  const lastTap = useRef(0);
  const onBackgroundTap = e => {
    if (!settings.doubleTapLock) return;
    // When the finger landed, not when a busy phone got round to telling us.
    const t = e?.nativeEvent?.timestamp || Date.now();
    if (t - lastTap.current > 350) {
      lastTap.current = t;
      return;
    }
    lastTap.current = 0;
    // Double-tap to lock needs the accessibility helper (Android 9 or newer).
    lockScreen().catch(() => askAccessibility('home.a11y'));
  };

  const {hh, mm} = clockParts(now, settings.clock12);
  const dateStr = useMemo(
    () => now.toLocaleDateString(undefined, {weekday: 'long', day: 'numeric', month: 'long'}),
    [now],
  );
  const clock12 = settings.clock12;
  const timeNow = timeOfDay(now, clock12);
  const endsAt = focusUntil || (pickedNow(settings.pickedMode, now.getTime()) && settings.pickedMode.until);
  const ends = endsAt
    ? timeOfDay(new Date(endsAt), clock12)
    : scheduledEnd(now, mode.key, settings.modeSchedule, clock12);
  const showWarning = needsSetup || blockingCheckPending;
  const box = frame || {width, height};
  const named = useMemo(
    () => withNames(apps.filter(a => !a.work && !isLeftOut(a, settings)), settings.names),
    [apps, settings],
  );
  const chosen = settings.homeApps
    ? settings.homeApps
        .map(p => named.find(a => a.packageName === p))
        .filter(a => a && !blocked.has(a.packageName))
    : null;
  const layout = homeLayout(
    box.height,
    showWarning,
    box.width,
    (fontScale || 1) * (settings.textScale || 1),
    chosen ? chosen.length : undefined,
  );
  const clockStyle = {
    fontSize: layout.clockSize,
    lineHeight: layout.clockLine,
    // Big digits carry a side bearing: pull them back to the text edge.
    marginLeft: -Math.round(layout.clockSize * 0.03),
  };
  const hidden = new Set(settings.hidden);
  const favs = chosen
    ? chosen.slice(0, layout.favCount)
    : pickFavourites(
        named.filter(a => !hidden.has(a.packageName)),
        blocked,
        layout.favCount,
      );
  const fg = {color: mode.fg};
  const favFont = textStyle(settings, 30);
  const dateFont = textStyle(settings, 16);
  const family = favFont.fontFamily ? {fontFamily: favFont.fontFamily} : null;
  // Short status beside the mode. Problems get the card below the clock
  // instead, so the top row never runs off the screen.
  const topStatus =
    blockingState === 'active'
      ? settings.essentialOnly
        ? 'Essentials only'
        : blocked.size
        ? `${blocked.size} blocked`
        : 'Blocking on'
      : blockingState === 'paused'
      ? 'Paused'
      : null;
  const warnTitle = blockingCheckPending
    ? 'Blocking check not finished'
    : BLOCKING_STATUS[blockingState];
  const warnAction = blockingCheckPending ? 'Finish blocking check' : 'Review blocking setup';

  const topBar = (
    <View style={styles.topBar} pointerEvents="box-none">
      <PressScale
        onPress={() => setModesOpen(true)}
        accessibilityRole="button"
        accessibilityLabel={`Focus mode: ${mode.name}. Change mode`}
        hitSlop={6}
        style={[styles.chip, {borderColor: mode.fg}]}>
        <View style={[styles.dot, {backgroundColor: mode.fg}]} />
        <Text style={[styles.chipText, fg]} numberOfLines={1} maxFontSizeMultiplier={1.3}>
          {mode.name}
          {ends ? ` · until ${ends}` : ''}
        </Text>
      </PressScale>
      {topStatus ? (
        <Text
          style={[styles.meta, fg]}
          numberOfLines={1}
          maxFontSizeMultiplier={1.2}
          adjustsFontSizeToFit
          minimumFontScale={0.7}>
          {topStatus}
        </Text>
      ) : null}
    </View>
  );

  const clock = (
    <PressScale
      onPress={() => openRole(settings.clockApp, 'clock')}
      accessibilityRole="button"
      accessibilityLabel={`${timeNow}, ${dateStr}`}
      accessibilityHint="Opens the clock app"
      style={styles.clockBox}>
      {layout.wide ? (
        <Text
          style={[styles.clock, clockStyle, family, fg]}
          numberOfLines={1}
          allowFontScaling={false}>
          {hh}:{mm}
        </Text>
      ) : (
        <>
          <Text style={[styles.clock, clockStyle, family, fg]} allowFontScaling={false}>
            {hh}
          </Text>
          <Text style={[styles.clock, clockStyle, family, fg]} allowFontScaling={false}>
            {mm}
          </Text>
        </>
      )}
      <Text
        style={[styles.date, dateFont, fg]}
        numberOfLines={1}
        adjustsFontSizeToFit
        minimumFontScale={0.6}>
        {clock12 ? `${timeNow.slice(-2)} · ${dateStr}` : dateStr}
      </Text>
    </PressScale>
  );

  const warning = showWarning ? (
    <PressScale
      onPress={() => navigate('permissions')}
      accessibilityRole="button"
      accessibilityLabel={`${warnTitle}. ${warnAction}`}
      style={[styles.warn, {backgroundColor: mode.fg}]}>
      <View style={styles.warnBody}>
        <Text
          style={[styles.warnTitle, {color: mode.bg}]}
          numberOfLines={1}
          adjustsFontSizeToFit
          minimumFontScale={0.6}>
          {warnTitle}
        </Text>
        <Text
          style={[styles.warnText, {color: mode.bg}]}
          numberOfLines={1}
          adjustsFontSizeToFit
          minimumFontScale={0.6}>
          {warnAction}
        </Text>
      </View>
      <Text style={[styles.warnArrow, {color: mode.bg}]}>›</Text>
    </PressScale>
  ) : null;

  const favList = (
    <View accessibilityRole="menu" pointerEvents="box-none">
      {favs.map(a => (
        <PressScale
          key={a.packageName}
          onPress={() => openApp(a).catch(reportTo('home.launch'))}
          accessibilityRole="button"
          style={styles.fav}>
          <Text style={[styles.favText, favFont, fg]} numberOfLines={1}>
            {a.appName}
          </Text>
        </PressScale>
      ))}
    </View>
  );

  const links = (
    <View style={styles.bottomRow} pointerEvents="box-none">
      {[
        ['drawer', 'All apps'],
        ['blocked', 'Blocklist'],
        ['settings', 'Settings'],
      ].map(([to, label]) => (
        <PressScale
          key={to}
          onPress={() => navigate(to)}
          accessibilityRole="button"
          style={styles.link}>
          <Text
            style={[styles.linkText, fg]}
            numberOfLines={1}
            maxFontSizeMultiplier={1.2}
            adjustsFontSizeToFit
            minimumFontScale={0.75}>
            {label}
          </Text>
        </PressScale>
      ))}
    </View>
  );

  return (
    <GestureDetector gesture={pan}>
    <View
      onLayout={onFrame}
      style={[
        styles.container,
        {backgroundColor: mode.bg, paddingTop: layout.padTop, paddingBottom: layout.padBottom},
      ]}>
      <Pressable
        style={StyleSheet.absoluteFill}
        onPress={onBackgroundTap}
        accessible={false}
        importantForAccessibility="no"
      />
      {topBar}
      {layout.wide ? (
        <View style={styles.columns} pointerEvents="box-none">
          <View style={styles.column} pointerEvents="box-none">
            {clock}
            {warning}
          </View>
          <View style={styles.column} pointerEvents="box-none">
            {favList}
            {links}
          </View>
        </View>
      ) : (
        <>
          {clock}
          {warning}
          <View style={styles.spacer} pointerEvents="none" />
          {favList}
          {links}
        </>
      )}

      <ModeSheet
        visible={modesOpen}
        current={mode.key}
        scheduled={scheduledKey}
        onPick={key => {
          onPickMode(key);
          setModesOpen(false);
        }}
        onClose={() => setModesOpen(false)}
        focusUntil={focusUntil}
        h12={clock12}
        preferredMinutes={settings.focusMinutes}
        today={settings.modeSchedule?.[now.getDay()]}
        onStartTimer={
          onStartTimer &&
          (m => {
            onStartTimer(m);
            setModesOpen(false);
          })
        }
        onStopTimer={onStopTimer}
      />
    </View>
    </GestureDetector>
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    paddingHorizontal: 28,
  },
  topBar: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: 16,
  },
  chip: {
    minHeight: 44,
    flexDirection: 'row',
    alignItems: 'center',
    alignSelf: 'flex-start',
    flexShrink: 0,
    maxWidth: '100%',
    paddingHorizontal: 16,
    borderRadius: 999,
    borderWidth: 2,
  },
  dot: {width: 8, height: 8, borderRadius: 4, marginRight: 8},
  chipText: {fontSize: 14, fontWeight: '600', flexShrink: 1},
  meta: {
    fontSize: 12,
    fontWeight: '700',
    letterSpacing: 1.2,
    textTransform: 'uppercase',
    opacity: 0.88,
    flexShrink: 1,
    textAlign: 'right',
  },
  clockBox: {alignSelf: 'flex-start', marginTop: 12},
  clock: {
    fontWeight: '700',
    letterSpacing: -8,
    includeFontPadding: false,
  },
  date: {fontSize: 16, fontWeight: '500', marginTop: 14},
  warn: {
    marginTop: 20,
    borderRadius: 16,
    paddingLeft: 18,
    paddingRight: 14,
    paddingVertical: 12,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
  },
  warnBody: {flex: 1},
  warnTitle: {fontSize: 15, fontWeight: '700'},
  warnText: {fontSize: 13, fontWeight: '500', marginTop: 2, opacity: 0.88},
  warnArrow: {fontSize: 28, lineHeight: 30, fontWeight: '500'},
  spacer: {flex: 1},
  columns: {flex: 1, flexDirection: 'row', gap: 32},
  column: {flex: 1, justifyContent: 'flex-end'},
  fav: {minHeight: 48, justifyContent: 'center'},
  favText: {fontSize: 30, fontWeight: '500'},
  bottomRow: {flexDirection: 'row', justifyContent: 'space-between', gap: 16, marginTop: 12},
  // Links share the row and shrink a little with very large system text.
  link: {minHeight: 48, justifyContent: 'center', flexShrink: 1},
  linkText: {
    fontSize: 13,
    fontWeight: '700',
    letterSpacing: 1.2,
    textTransform: 'uppercase',
  },
});
