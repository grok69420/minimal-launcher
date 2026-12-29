import React, {useState} from 'react';
import {
  View,
  Text,
  ScrollView,
  StyleSheet,
} from 'react-native';
import Icon from '../components/Icon';
import PressScale from '../components/PressScale';
import ScreenHeader from '../components/ScreenHeader';
import AppPickerSheet from '../components/AppPickerSheet';
import useBlockingStatus, {BLOCKING_STATUS} from '../utils/useBlockingStatus';
import {reportTo} from '../utils/report';
import {colors, GUTTER, radius} from '../theme';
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
    title: 'Usage access',
    desc: 'Lets the launcher detect which app is open so it can block it.',
    required: true,
    open: openUsageStatsSettings,
  },
  {
    key: 'overlay',
    title: 'Display over other apps',
    desc: 'Shows the block screen on top of distracting apps. Without this, blocking can’t work on modern Android.',
    required: true,
    open: openOverlaySettings,
  },
  {
    key: 'defaultLauncher',
    title: 'Set as default launcher',
    desc: 'Makes this your home screen so focus stays front and centre.',
    required: false,
    open: openHomeSettings,
  },
  {
    key: 'batteryOptIgnored',
    title: 'Ignore battery optimization',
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
export function UnlockHelp() {
  return (
    <View style={styles.testCard}>
      <Text style={styles.cardTitle}>If Android says “App was denied access”</Text>
      <Text style={styles.cardDesc}>
        Android locks usage access and display over other apps for apps installed from a browser or file. You unlock it once:
      </Text>
      <Text style={styles.cardDesc}>1. Tap Grant on Usage access and try the switch. Close the message Android shows.</Text>
      <Text style={styles.cardDesc}>
        2. Tap Open App info below and stay on that page: the option isn’t under Permissions. Tap ⋮ in the top right corner, then “Allow restricted settings”. If there is no ⋮, look at the bottom of the page.
      </Text>
      <Text style={styles.cardDesc}>3. Come back here and tap Grant again. Updates keep it unlocked.</Text>
      <View style={styles.testActions}>
        <PressScale
          style={styles.plainBtn}
          accessibilityRole="button"
          onPress={() => openAppInfo().catch(reportTo('permissions.appInfo'))}>
          <Text style={styles.plainBtnText}>Open App info</Text>
        </PressScale>
      </View>
    </View>
  );
}

// One permission with its Grant button; the first-run guide shows them too.
// Only the one to do next has a filled button (main).
export function PermissionCard({permission: p, granted, onGrant, main = false}) {
  return (
    <View style={styles.card}>
      <View style={styles.cardTop}>
        <View style={styles.cardTitleRow}>
          <Text style={styles.cardTitle}>{p.title}</Text>
          {p.required && !granted ? (
            <Text style={styles.requiredTag}>Required</Text>
          ) : null}
        </View>
        {granted ? (
          <View
            style={styles.grantedPill}
            accessible
            accessibilityLabel={`${p.title} granted`}>
            <Icon name="check" size={20} />
          </View>
        ) : (
          <PressScale
            style={main ? styles.grantBtn : styles.plainBtn}
            accessibilityRole="button"
            accessibilityLabel={`Grant ${p.title}`}
            onPress={() => {
              onGrant?.(p.key);
              p.open().catch(reportTo('permissions'));
            }}>
            <Text style={main ? styles.grantBtnText : styles.plainBtnText}>Grant</Text>
          </PressScale>
        )}
      </View>
      {/* Below the button, not beside it, so it gets the full width. */}
      <Text style={[styles.cardDesc, styles.permissionDesc]}>{p.desc}</Text>
    </View>
  );
}

export default function PermissionsScreen({navigate, onBack = () => navigate('home'), testStep, setTestStep, focusUntil, mode = MODES.focus, settings = DEFAULT_SETTINGS}) {
  const {permissions, state} = useBlockingStatus(focusUntil);
  const [testApps, setTestApps] = useState(null);
  const [loading, setLoading] = useState(false);
  const [launching, setLaunching] = useState(false);
  const [tried, setTried] = useState([]);
  const active = state === 'active';
  const next = testStep === 'confirm' ? null : PERMISSIONS.find(p => !permissions[p.key]);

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
      <ScreenHeader title="Permissions" onBack={onBack} />

      <ScrollView
        contentContainerStyle={styles.scroll}>
        <View>
          <View style={!active && styles.statusBanner}>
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
            <Text style={styles.testMessage} accessibilityLiveRegion="polite">Preparing the blocking check</Text>
          ) : null}
          {testStep === 'confirm' ? (
            <View style={styles.testCard}>
              <Text style={styles.cardTitle}>Did you see the block screen?</Text>
              <Text style={styles.cardDesc}>Choose what you saw after opening the app.</Text>
              <View style={styles.testActions}>
                <PressScale style={styles.grantBtn} accessibilityRole="button" onPress={() => setTestStep('passed')}>
                  <Text style={styles.grantBtnText}>I saw it</Text>
                </PressScale>
                <PressScale style={styles.plainBtn} accessibilityRole="button" onPress={() => setTestStep('missed')}>
                  <Text style={styles.plainBtnText}>It did not show</Text>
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

          {needsUnlockHelp(permissions, tried) ? <UnlockHelp /> : null}
          {PERMISSIONS.map(p => (
            <PermissionCard
              key={p.key}
              permission={p}
              granted={!!permissions[p.key]}
              main={p === next}
              onGrant={key => setTried(old => [...old, key])}
            />
          ))}

          <Text style={styles.footnote}>
            The blocking check and your answer stay on this device.
          </Text>
        </View>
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

const styles = StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg},
  scroll: {paddingHorizontal: GUTTER, paddingBottom: 48},
  statusText: {color: colors.gold, fontSize: 16, marginBottom: 20},
  statusBanner: {backgroundColor: colors.raised, borderRadius: radius.md, padding: 18, marginBottom: 20},
  statusWarn: {color: colors.text, fontWeight: '600', marginBottom: 0},
  card: {paddingVertical: 14},
  cardTop: {minHeight: 48, flexDirection: 'row', alignItems: 'center', gap: 20},
  testCard: {backgroundColor: colors.raised, borderRadius: radius.md, padding: 20, marginBottom: 16},
  testMessage: {color: colors.text, fontSize: 15, marginBottom: 16, lineHeight: 22},
  testActions: {flexDirection: 'row', gap: 12, marginTop: 16},
  cardTitleRow: {flex: 1, flexDirection: 'row', alignItems: 'center', flexWrap: 'wrap'},
  cardTitle: {color: colors.text, fontSize: 16, flexShrink: 1, marginRight: 10},
  requiredTag: {color: colors.gold, fontSize: 13},
  permissionDesc: {marginTop: 0},
  cardDesc: {color: colors.dim, fontSize: 14, lineHeight: 20, marginTop: 6},
  grantBtn: {
    minHeight: 48,
    justifyContent: 'center',
    backgroundColor: colors.gold,
    borderRadius: radius.pill,
    paddingHorizontal: 22,
    paddingVertical: 9,
  },
  grantBtnText: {color: colors.onGold, fontSize: 15, fontWeight: '600'},
  plainBtn: {
    minHeight: 48,
    justifyContent: 'center',
    borderWidth: 1,
    borderColor: colors.gold,
    borderRadius: radius.pill,
    paddingHorizontal: 21,
    paddingVertical: 8,
  },
  plainBtnText: {color: colors.gold, fontSize: 15, fontWeight: '600'},
  grantedPill: {width: 32, height: 32, alignItems: 'center', justifyContent: 'center'},
  footnote: {color: colors.dim, fontSize: 13, marginTop: 20, lineHeight: 19},
});
