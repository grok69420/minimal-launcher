import React, {useMemo, useState} from 'react';
import {
  View,
  Text,
  ScrollView,
  StyleSheet,
} from 'react-native';
import PressScale from '../components/PressScale';
import AppPickerSheet from '../components/AppPickerSheet';
import useBlockingStatus, {BLOCKING_STATUS} from '../utils/useBlockingStatus';
import FadeInView from '../components/FadeInView';
import {reportTo} from '../utils/report';
import {panelColors, radius} from '../theme';
import {MODES} from '../utils/modes';
import {blockedIn} from '../utils/blocks';
import {isLeftOut} from '../utils/essentials';
import {DEFAULT_SETTINGS} from '../utils/settings';
import {
  getInstalledApps,
  getBlockedApps,
  getTempBlocks,
  launchApp,
  openUsageStatsSettings,
  openOverlaySettings,
  openHomeSettings,
  openAppInfo,
  requestIgnoreBatteryOptimization,
  requestNotificationPermission,
} from '../utils/nativeApi';

export const PERMISSIONS = [
  {
    key: 'usageStats',
    title: 'Usage Access',
    desc: 'Lets the launcher detect which app is open so it can block it.',
    required: true,
    open: openUsageStatsSettings,
  },
  {
    key: 'overlay',
    title: 'Display Over Other Apps',
    desc: 'Shows the block screen on top of distracting apps. Without this, blocking can’t work on modern Android.',
    required: true,
    open: openOverlaySettings,
  },
  {
    key: 'defaultLauncher',
    title: 'Set as Default Launcher',
    desc: 'Makes this your home screen so focus stays front and centre.',
    required: false,
    open: openHomeSettings,
  },
  {
    key: 'batteryOptIgnored',
    title: 'Ignore Battery Optimization',
    desc: 'Stops Android from closing the blocker in the background to save power.',
    required: false,
    open: requestIgnoreBatteryOptimization,
  },
  {
    key: 'notifications',
    title: 'Notifications',
    desc: 'Shows that blocking is running, and tells you when a focus session ends.',
    required: false,
    open: requestNotificationPermission,
  },
];

const TEST_MESSAGES = {
  empty: 'Add an installed app to your blocklist first.',
  failed: 'Couldn’t open the blocking check. Try again.',
  passed: 'You saw the block screen. The check passed.',
  missed: 'The block screen didn’t appear. Review the permissions below and run the check again.',
};

const RESTRICTED = ['usageStats', 'overlay'];

// Android 15+ answers "App was denied access" for these two when the app was
// installed from a browser or file. Android won't say whether the lock is
// still on, so this goes away once one of them is granted, and comes back for
// one that was tried and is still missing.
export function needsUnlockHelp(permissions, tried) {
  if (!permissions.mayBeRestricted) return false;
  const missing = RESTRICTED.filter(key => !permissions[key]);
  return missing.length === RESTRICTED.length || missing.some(key => tried.includes(key));
}

// The steps that lift the lock. The option in App info only exists after
// Android has refused once, so the first step can't be skipped.
export function UnlockHelp({mode}) {
  const colors = useMemo(() => panelColors(mode), [mode]);
  const styles = useMemo(() => makeStyles(colors), [colors]);
  return (
    <View style={styles.testCard}>
      <Text style={styles.cardTitle}>If Android says “App was denied access”</Text>
      <Text style={styles.cardDesc}>
        Android locks usage access and display over other apps for apps installed from a browser or file. You unlock it once:
      </Text>
      <Text style={styles.cardDesc}>1. Tap Grant on Usage Access and try the switch. Close the message Android shows.</Text>
      <Text style={styles.cardDesc}>
        2. Tap Open App info below and stay on that page: the option isn’t under Permissions. Tap ⋮ in the top right corner, then “Allow restricted settings”. If there is no ⋮, look at the bottom of the page.
      </Text>
      <Text style={styles.cardDesc}>3. Come back here and tap Grant again. Updates keep it unlocked.</Text>
      <View style={styles.testActions}>
        <PressScale
          style={styles.grantBtn}
          accessibilityRole="button"
          onPress={() => openAppInfo().catch(reportTo('permissions.appInfo'))}>
          <Text style={styles.grantBtnText}>Open App info</Text>
        </PressScale>
      </View>
    </View>
  );
}

// One permission with its Grant button; the first-run guide shows them too.
export function PermissionCard({permission: p, granted, mode, onGrant}) {
  const colors = useMemo(() => panelColors(mode), [mode]);
  const styles = useMemo(() => makeStyles(colors), [colors]);
  return (
    <View style={styles.card}>
      <View style={styles.cardBody}>
        <View style={styles.cardTitleRow}>
          <Text style={styles.cardTitle}>{p.title}</Text>
          {p.required && !granted ? (
            <Text style={styles.requiredTag}>REQUIRED</Text>
          ) : null}
        </View>
        <Text style={styles.cardDesc}>{p.desc}</Text>
      </View>
      {granted ? (
        <View
          style={styles.grantedPill}
          accessible
          accessibilityLabel={`${p.title} granted`}>
          <Text style={styles.grantedText} allowFontScaling={false}>✓</Text>
        </View>
      ) : (
        <PressScale
          style={styles.grantBtn}
          accessibilityRole="button"
          accessibilityLabel={`Grant ${p.title}`}
          onPress={() => {
            onGrant?.(p.key);
            p.open().catch(reportTo('permissions'));
          }}>
          <Text style={styles.grantBtnText}>Grant</Text>
        </PressScale>
      )}
    </View>
  );
}

export default function PermissionsScreen({navigate, onBack = () => navigate('home'), testStep, setTestStep, focusUntil, mode = MODES.focus, settings = DEFAULT_SETTINGS}) {
  const colors = useMemo(() => panelColors(mode), [mode]);
  const styles = useMemo(() => makeStyles(colors), [colors]);
  const {permissions, state} = useBlockingStatus(focusUntil);
  const [testApps, setTestApps] = useState(null);
  const [loading, setLoading] = useState(false);
  const [launching, setLaunching] = useState(false);
  const [tried, setTried] = useState([]);
  const active = state === 'active';

  const chooseTestApp = async () => {
    setLoading(true);
    try {
      const [apps, blocked, timed] = await Promise.all([
        getInstalledApps(),
        getBlockedApps(),
        getTempBlocks(),
      ]);
      const now = blockedIn(blocked, settings, mode.key);
      const candidates = apps.filter(app =>
        !app.work &&
        (now.has(app.packageName) ||
          timed[app.packageName] > Date.now() ||
          isLeftOut(app, settings)),
      );
      setTestApps(candidates.length ? candidates : null);
      setTestStep(candidates.length ? null : 'empty');
    } catch {
      setTestStep('failed');
    } finally {
      setLoading(false);
    }
  };

  const openTestApp = async pkg => {
    setTestApps(null);
    setLaunching(true);
    setTestStep('confirm');
    try {
      await launchApp(pkg);
    } catch {
      setTestStep('failed');
    } finally {
      setLaunching(false);
    }
  };

  return (
    <View style={styles.container}>
      <View style={styles.header}>
        <PressScale
          onPress={onBack}
          style={styles.backBtn}
          hitSlop={{top: 12, bottom: 12, left: 12, right: 12}}
          accessibilityRole="button"
          accessibilityLabel="Back">
          <Text style={styles.backText} allowFontScaling={false}>‹</Text>
        </PressScale>
        <Text style={styles.title} accessibilityRole="header">Permissions</Text>
      </View>

      <ScrollView
        showsVerticalScrollIndicator={false}
        contentContainerStyle={styles.scroll}>
        <FadeInView>
          <View
            style={[styles.statusBanner, active ? styles.bannerOk : styles.bannerWarn]}>
            <Text style={[styles.statusText, !active && styles.statusWarn]} accessibilityLiveRegion="polite">
              {BLOCKING_STATUS[state]}
            </Text>
          </View>

          {active && testStep !== 'confirm' && !loading && !launching ? (
            <PressScale style={styles.testCard} accessibilityRole="button" onPress={chooseTestApp}>
              <Text style={styles.cardTitle}>Test blocking</Text>
              <Text style={styles.cardDesc}>Open an app from your blocklist to check the block screen.</Text>
            </PressScale>
          ) : null}
          {loading || launching ? (
            <Text style={styles.testMessage} accessibilityLiveRegion="polite">Preparing the blocking check…</Text>
          ) : null}
          {testStep === 'confirm' ? (
            <View style={styles.testCard}>
              <Text style={styles.cardTitle}>Did you see the block screen?</Text>
              <Text style={styles.cardDesc}>Choose what you saw after opening the app.</Text>
              <View style={styles.testActions}>
                <PressScale style={styles.grantBtn} accessibilityRole="button" onPress={() => setTestStep('passed')}>
                  <Text style={styles.grantBtnText}>Yes</Text>
                </PressScale>
                <PressScale style={styles.grantBtn} accessibilityRole="button" onPress={() => setTestStep('missed')}>
                  <Text style={styles.grantBtnText}>No</Text>
                </PressScale>
              </View>
            </View>
          ) : null}
          {TEST_MESSAGES[testStep] ? (
            <Text style={styles.testMessage} accessibilityLiveRegion="polite">{TEST_MESSAGES[testStep]}</Text>
          ) : null}

          {testStep === 'empty' ? (
            <PressScale style={styles.testCard} accessibilityRole="button" onPress={() => navigate('blocked')}>
              <Text style={styles.cardTitle}>Open blocklist</Text>
            </PressScale>
          ) : null}

          {needsUnlockHelp(permissions, tried) ? <UnlockHelp mode={mode} /> : null}
          {PERMISSIONS.map(p => (
            <PermissionCard
              key={p.key}
              permission={p}
              granted={!!permissions[p.key]}
              mode={mode}
              onGrant={key => setTried(old => [...old, key])}
            />
          ))}

          <Text style={styles.footnote}>
            The blocking check and your answer stay on this device.
          </Text>
        </FadeInView>
      </ScrollView>
      <AppPickerSheet
        visible={active && !!testApps}
        title="Choose a blocked app"
        subtitle="Look for the block screen, then return here to tell us what you saw."
        apps={testApps || []}
        onPick={openTestApp}
        onClose={() => setTestApps(null)}
      />
    </View>
  );
}

const makeStyles = colors => StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg, paddingTop: 16},
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 12,
    gap: 4,
    marginBottom: 14,
  },
  // Same header as Settings: a 48dp back target and a large title.
  backBtn: {width: 48, height: 48, alignItems: 'center', justifyContent: 'center'},
  backText: {color: colors.text, fontSize: 34, lineHeight: 36},
  title: {color: colors.text, fontSize: 28, fontWeight: '700', flexShrink: 1},
  scroll: {paddingHorizontal: 16, paddingBottom: 40},
  statusBanner: {
    flexDirection: 'row',
    alignItems: 'center',
    borderRadius: radius.md,
    padding: 14,
    marginBottom: 18,
    borderWidth: 1,
  },
  bannerOk: {backgroundColor: colors.card, borderColor: colors.border},
  bannerWarn: {backgroundColor: colors.accent, borderColor: colors.accent},
  statusText: {color: colors.text, fontSize: 16, fontWeight: '700', flex: 1},
  statusWarn: {color: colors.onAccent},
  card: {
    flexDirection: 'row',
    alignItems: 'center',
    backgroundColor: colors.card,
    borderRadius: radius.md,
    borderWidth: 1,
    borderColor: colors.border,
    padding: 16,
    marginBottom: 12,
  },
  testCard: {backgroundColor: colors.card, borderRadius: radius.md, padding: 16, marginBottom: 12},
  testMessage: {color: colors.text, marginBottom: 12, lineHeight: 19},
  testActions: {flexDirection: 'row', gap: 10, marginTop: 12},
  cardBody: {flex: 1, marginRight: 12},
  cardTitleRow: {flexDirection: 'row', alignItems: 'center', flexWrap: 'wrap'},
  cardTitle: {color: colors.text, fontSize: 16, fontWeight: '600', flexShrink: 1},
  requiredTag: {
    color: colors.text,
    fontSize: 11,
    fontWeight: '800',
    letterSpacing: 0.8,
    marginLeft: 8,
    marginTop: 1,
  },
  cardDesc: {color: colors.textDim, fontSize: 14, lineHeight: 19, marginTop: 4},
  grantBtn: {
    minHeight: 48,
    justifyContent: 'center',
    backgroundColor: colors.accent,
    borderRadius: radius.pill,
    paddingHorizontal: 18,
    paddingVertical: 9,
  },
  grantBtnText: {color: colors.onAccent, fontSize: 14, fontWeight: '700'},
  grantedPill: {
    width: 32,
    height: 32,
    borderRadius: 16,
    borderWidth: 2,
    borderColor: colors.accent,
    alignItems: 'center',
    justifyContent: 'center',
  },
  grantedText: {color: colors.text, fontSize: 16, fontWeight: '900'},
  footnote: {
    color: colors.textDim,
    fontSize: 12,
    textAlign: 'center',
    marginTop: 16,
    lineHeight: 17,
  },
});
