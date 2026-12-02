import React, {useState, useEffect, useRef, useCallback} from 'react';
import {
  Alert,
  View,
  Text,
  Pressable,
  PanResponder,
  StyleSheet,
  AppState,
  useWindowDimensions,
} from 'react-native';
import {
  getInstalledApps,
  getBlockedApps,
  launchApp,
  openDefault,
  hasOptionalServices,
  lockScreen,
  openAccessibilitySettings,
} from '../utils/nativeApi';
import useBlockingStatus, {BLOCKING_STATUS} from '../utils/useBlockingStatus';
import {reportTo} from '../utils/report';
import {openApp} from '../utils/apps';
import {clockParts, scheduledEnd} from '../utils/modes';
import {pickFavourites} from '../utils/favourites';
import {homeLayout} from '../utils/homeLayout';
import ModeSheet from '../components/ModeSheet';
import {DEFAULT_SETTINGS, withNames, textStyle} from '../utils/settings';

// Open the app the user chose for a role, or the system default.
export function openRole(pkg, kind) {
  const p = pkg ? launchApp(pkg).catch(() => openDefault(kind)) : openDefault(kind);
  return p.catch(reportTo(`home.${kind}`));
}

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
}) {
  const [apps, setApps] = useState([]);
  const [blocked, setBlocked] = useState(new Set());
  const {state: blockingState} = useBlockingStatus(focusUntil);
  const needsSetup = ['missing', 'failed', 'unknown'].includes(blockingState);
  const [modesOpen, setModesOpen] = useState(false);
  // The Home button closes the mode sheet, like Back does.
  useEffect(() => setModesOpen(false), [homePresses]);
  const {height} = useWindowDimensions();

  const refresh = useCallback(() => {
    Promise.all([getInstalledApps(), getBlockedApps()])
      .then(([list, blockedList]) => {
        setApps(list.sort((a, b) => a.appName.localeCompare(b.appName)));
        setBlocked(new Set(blockedList));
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

  // The responder is made once, so it reads the latest settings from a ref.
  const settingsRef = useRef(settings);
  settingsRef.current = settings;
  const pan = useRef(
    PanResponder.create({
      onMoveShouldSetPanResponder: (_, g) => Math.max(Math.abs(g.dx), Math.abs(g.dy)) > 15,
      onPanResponderRelease: (_, g) => {
        const s = settingsRef.current;
        const dir = swipeDirection(g.dx, g.dy);
        if (dir === 'up') {
          if (s.swipeUp === 'web') openDefault('websearch').catch(reportTo('home.search'));
          else navigate(s.swipeUp === 'search' ? 'search' : 'drawer');
        } else if (dir === 'right') openRole(s.phoneApp, 'phone');
        else if (dir === 'left') openRole(s.cameraApp, 'camera');
      },
    }),
  ).current;

  // Double tap on an empty part of the home screen locks the phone.
  const lastTap = useRef(0);
  const onBackgroundTap = () => {
    const t = Date.now();
    if (t - lastTap.current > 350) {
      lastTap.current = t;
      return;
    }
    lastTap.current = 0;
    lockScreen().catch(() =>
      Alert.alert(
        'Turn on the focus helper',
        'Double-tap to lock needs the Minimal Launcher focus helper in Accessibility settings (Android 9 or newer).',
        [
          {text: 'Not now', style: 'cancel'},
          {
            text: 'Open settings',
            onPress: () => openAccessibilitySettings().catch(reportTo('home.a11y')),
          },
        ],
      ),
    );
  };

  const {hh, mm} = clockParts(now);
  const dateStr = now.toLocaleDateString(undefined, {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
  });
  const timerEnd = focusUntil ? clockParts(new Date(focusUntil)) : null;
  const ends = timerEnd ? `${timerEnd.hh}:${timerEnd.mm}` : scheduledEnd(now, mode.key, settings.modeSchedule);
  const layout = homeLayout(height, needsSetup || blockingCheckPending);
  const clockStyle = {
    fontSize: layout.clockSize,
    lineHeight: layout.clockLine,
  };
  const named = withNames(
    apps.filter(a => !a.work),
    settings.names,
  );
  const hidden = new Set(settings.hidden);
  const favs = settings.homeApps
    ? settings.homeApps
        .map(p => named.find(a => a.packageName === p))
        .filter(a => a && !blocked.has(a.packageName))
        .slice(0, layout.favCount)
    : pickFavourites(
        named.filter(a => !hidden.has(a.packageName)),
        blocked,
        layout.favCount,
      );
  const fg = {color: mode.fg};
  const favFont = textStyle(settings, 30);
  const dateFont = textStyle(settings, 16);
  const family = favFont.fontFamily ? {fontFamily: favFont.fontFamily} : null;

  return (
    <View style={[styles.container, {backgroundColor: mode.bg}]} {...pan.panHandlers}>
      {hasOptionalServices && settings.doubleTapLock ? (
        <Pressable
          style={StyleSheet.absoluteFill}
          onPress={onBackgroundTap}
          accessible={false}
          importantForAccessibility="no"
        />
      ) : null}
      <View style={styles.topBar}>
        <Pressable
          onPress={() => setModesOpen(true)}
          accessibilityRole="button"
          accessibilityLabel={`Focus mode: ${mode.name}. Change mode`}
          style={[styles.chip, {borderColor: mode.fg}]}>
          <View style={[styles.dot, {backgroundColor: mode.fg}]} />
          <Text style={[styles.chipText, fg]}>
            {mode.name}
            {ends ? ` · until ${ends}` : ''}
          </Text>
        </Pressable>
        <Text style={[styles.meta, fg]}>
          {blockingState === 'active'
            ? `Active · ${blocked.size} blocked`
            : BLOCKING_STATUS[blockingState]}
        </Text>
      </View>

      <Pressable
        onPress={() => openRole(settings.clockApp, 'clock')}
        accessibilityRole="button"
        accessibilityLabel={`${hh}:${mm}, ${dateStr}`}
        accessibilityHint="Opens the clock app">
        <Text style={[styles.clock, clockStyle, family, fg]}>{hh}</Text>
        <Text style={[styles.clock, clockStyle, family, fg]}>{mm}</Text>
        <Text style={[styles.date, dateFont, fg]}>{dateStr}</Text>
      </Pressable>

      {needsSetup || blockingCheckPending ? (
        <Pressable
          onPress={() => navigate('permissions')}
          accessibilityRole="button"
          style={[styles.warn, {backgroundColor: mode.fg}]}>
          <Text style={[styles.warnText, {color: mode.bg}]}>
            {blockingCheckPending ? 'Finish blocking check' : 'Review blocking setup'}
          </Text>
        </Pressable>
      ) : null}

      <View style={styles.spacer} />

      <View accessibilityRole="menu">
        {favs.map(a => (
          <Pressable
            key={a.packageName}
            onPress={() => openApp(a).catch(reportTo('home.launch'))}
            accessibilityRole="button"
            style={styles.fav}>
            <Text style={[styles.favText, favFont, fg]}>{a.appName}</Text>
          </Pressable>
        ))}
      </View>

      <View style={styles.bottomRow}>
        <Pressable
          onPress={() => navigate('drawer')}
          accessibilityRole="button"
          style={styles.link}>
          <Text style={[styles.linkText, fg]}>All apps</Text>
        </Pressable>
        <Pressable
          onPress={() => navigate('blocked')}
          accessibilityRole="button"
          style={styles.link}>
          <Text style={[styles.linkText, fg]}>Blocklist</Text>
        </Pressable>
        <Pressable
          onPress={() => navigate('settings')}
          accessibilityRole="button"
          style={styles.link}>
          <Text style={[styles.linkText, fg]}>Settings</Text>
        </Pressable>
      </View>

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
  );
}

const styles = StyleSheet.create({
  container: {
    flex: 1,
    paddingHorizontal: 28,
    paddingTop: 52,
    paddingBottom: 28,
  },
  topBar: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
  },
  chip: {
    minHeight: 44,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 16,
    borderRadius: 999,
    borderWidth: 2,
  },
  dot: {width: 8, height: 8, borderRadius: 4, marginRight: 8},
  chipText: {fontSize: 14, fontWeight: '600'},
  meta: {fontSize: 13, fontWeight: '500'},
  clock: {
    fontWeight: '700',
    letterSpacing: -8,
    includeFontPadding: false,
    marginTop: 4,
  },
  date: {fontSize: 16, fontWeight: '500', marginTop: 14},
  warn: {
    marginTop: 20,
    borderRadius: 14,
    paddingHorizontal: 16,
    paddingVertical: 14,
  },
  warnText: {fontSize: 15, fontWeight: '600'},
  spacer: {flex: 1},
  fav: {minHeight: 48, justifyContent: 'center'},
  favText: {fontSize: 30, fontWeight: '500'},
  bottomRow: {flexDirection: 'row', gap: 24, marginTop: 16},
  link: {minHeight: 44, justifyContent: 'center'},
  linkText: {
    fontSize: 13,
    fontWeight: '700',
    letterSpacing: 1.5,
    textTransform: 'uppercase',
  },
});
