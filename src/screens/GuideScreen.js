import React, {useEffect, useRef, useState} from 'react';
import {BackHandler, View, Text, ScrollView, StyleSheet, useWindowDimensions} from 'react-native';
import PressScale from '../components/PressScale';
import AppPickerSheet from '../components/AppPickerSheet';
import {PERMISSIONS, PermissionCard, UnlockHelp, needsUnlockHelp} from './PermissionsScreen';
import useBlockingStatus from '../utils/useBlockingStatus';
import {DEFAULT_BLOCKED_APPS} from '../utils/defaultBlockedApps';
import {loadApps, loadBlocked, saveBlocked} from '../utils/appList';
import {reportTo} from '../utils/report';
import {button, buttonText, colors, GUTTER, radius, TITLE_FONT} from '../theme';

const STEPS = [
  {
    title: 'A quieter phone',
    text: 'Home shows the time and a few apps, and follows your day: focus, evening, sleep and free time.\n\nThree short steps set up blocking. You can change everything later in Settings.',
    next: 'Set up blocking',
  },
  {
    title: 'Let it block',
    text: 'Android needs you to allow both of these before any app can be blocked.',
    permissions: ['usageStats', 'overlay'],
    next: 'Choose apps to block',
  },
  {
    title: 'Pick what to block',
    text: 'Opening one of these shows a block screen instead. You can block more for each mode later, in the blocklist.',
    apps: true,
    next: 'Set as home app',
  },
  {
    title: 'Make it your home',
    text: 'These keep the launcher in front and blocking running.',
    permissions: ['defaultLauncher', 'batteryOptIgnored', 'notifications'],
    next: 'Finish setup',
  },
];

// Shown once on a new install, and again from Settings.
export default function GuideScreen({onDone}) {
  const {permissions} = useBlockingStatus();
  const [at, setAt] = useState(0);
  const [apps, setApps] = useState([]);
  const [blocked, setBlocked] = useState([]);
  const [picked, setPicked] = useState([]);
  const [choosing, setChoosing] = useState(false);
  const added = useRef(false);
  const [error, setError] = useState('');
  const [tried, setTried] = useState([]);
  const step = STEPS[at];
  // Sideways there is little height: the buttons share one row.
  const {width, height} = useWindowDimensions();
  const wide = width > height && width >= 480;

  useEffect(() => {
    Promise.all([loadApps(), loadBlocked()])
      .then(([list, already]) => {
        // Only adds blocks, so it can't be used to get around the PIN.
        const free = list
          .filter(a => !a.work && !already.includes(a.packageName))
          .sort((a, b) => a.appName.localeCompare(b.appName));
        setApps(free);
        setBlocked(already);
        setPicked(free.map(a => a.packageName).filter(p => DEFAULT_BLOCKED_APPS.includes(p)));
      })
      .catch(reportTo('guide.apps'));
  }, []);

  // Back goes one step back; on the first step the app takes it, to home.
  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      if (at === 0) return false;
      setAt(at - 1);
      return true;
    });
    return () => sub.remove();
  }, [at]);

  const next = async () => {
    setError('');
    // Going back and unticking an app takes off what this step added.
    if (step.apps && (picked.length || added.current)) {
      try {
        const all = [...new Set([...blocked, ...picked])];
        await saveBlocked(all);
        added.current = picked.length > 0;
      } catch (e) {
        reportTo('guide.block')(e);
        setError('Couldn’t save the blocklist. Try again.');
        return;
      }
    }
    if (at === STEPS.length - 1) onDone();
    else setAt(at + 1);
  };

  const names = apps.filter(a => picked.includes(a.packageName));
  return (
    <View style={styles.container}>
      <ScrollView key={at} contentContainerStyle={[styles.body, wide && styles.bodyWide]}>
        <Text style={styles.count}>
          {at + 1} of {STEPS.length}
        </Text>
        <Text
          style={[styles.title, wide && styles.titleWide]}
          maxFontSizeMultiplier={1.25}
          accessibilityRole="header">
          {step.title}
        </Text>
        <Text style={styles.text}>{step.text}</Text>
        {step.permissions
          ? PERMISSIONS.filter(p => step.permissions.includes(p.key)).map(p => (
              <PermissionCard
                key={p.key}
                permission={p}
                granted={!!permissions[p.key]}
                onGrant={key => setTried(old => [...old, key])}
              />
            ))
          : null}
        {step.permissions?.includes('usageStats') && needsUnlockHelp(permissions, tried) ? (
          <UnlockHelp />
        ) : null}
        {step.apps ? (
          <>
            <Text style={styles.names}>
              {names.length ? names.map(a => a.appName).join(', ') : 'No apps picked yet'}
            </Text>
            <PressScale
              onPress={() => setChoosing(true)}
              accessibilityRole="button"
              style={styles.choose}>
              <Text style={styles.chooseText}>Choose apps</Text>
            </PressScale>
          </>
        ) : null}
        {error ? <Text style={styles.text}>{error}</Text> : null}
      </ScrollView>
      <View style={[styles.actions, wide && styles.actionsWide]}>
        <PressScale
          onPress={next}
          accessibilityRole="button"
          style={[styles.next, wide && styles.nextWide]}>
          <Text style={styles.nextText}>{step.next}</Text>
        </PressScale>
        <PressScale onPress={onDone} accessibilityRole="button" style={styles.skip}>
          <Text style={styles.skipText}>Skip setup</Text>
        </PressScale>
      </View>
      <AppPickerSheet
        visible={choosing}
        title="Apps to block"
        apps={apps}
        multi
        saveOnClose
        selected={picked}
        onPick={list => {
          setPicked(list);
          setChoosing(false);
        }}
        onClose={() => setChoosing(false)}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg, paddingHorizontal: GUTTER, paddingBottom: 12},
  body: {flexGrow: 1, paddingTop: 48, paddingBottom: 24},
  bodyWide: {paddingTop: 12},
  count: {color: colors.gold, fontSize: 15},
  title: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 40, marginTop: 12},
  titleWide: {fontSize: 28},
  text: {color: colors.dim, fontSize: 16, lineHeight: 26, marginTop: 18, marginBottom: 28},
  names: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 22, lineHeight: 34, marginBottom: 28},
  choose: {
    minHeight: 48,
    alignSelf: 'flex-start',
    justifyContent: 'center',
    borderWidth: 1,
    borderColor: colors.gold,
    borderRadius: radius.pill,
    paddingHorizontal: 24,
  },
  chooseText: {color: colors.gold, fontSize: 16},
  next: button,
  actions: {paddingTop: 12},
  actionsWide: {flexDirection: 'row-reverse', alignItems: 'center', gap: 16},
  nextWide: {flex: 1},
  nextText: buttonText,
  skip: {minHeight: 52, alignItems: 'center', justifyContent: 'center'},
  skipText: {color: colors.dim, fontSize: 15},
});
