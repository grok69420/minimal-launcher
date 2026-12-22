import React, {useState} from 'react';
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
import {isLeftOut} from '../utils/essentials';
import {DEFAULT_SETTINGS} from '../utils/settings';
import {colors, radius} from '../theme';
import {
  getInstalledApps,
  getBlockedApps,
  getTempBlocks,
  launchApp,
  openUsageStatsSettings,
  openOverlaySettings,
  openHomeSettings,
  requestIgnoreBatteryOptimization,
  requestNotificationPermission,
} from '../utils/nativeApi';

const PERMISSIONS = [
  {
    key: 'usageStats',
    icon: '📊',
    title: 'Usage Access',
    desc: 'Lets the launcher detect which app is open so it can block it.',
    required: true,
    open: openUsageStatsSettings,
  },
  {
    key: 'overlay',
    icon: '🪟',
    title: 'Display Over Other Apps',
    desc: 'Shows the block screen on top of distracting apps. Without this, blocking can’t work on modern Android.',
    required: true,
    open: openOverlaySettings,
  },
  {
    key: 'defaultLauncher',
    icon: '🏠',
    title: 'Set as Default Launcher',
    desc: 'Makes this your home screen so focus stays front and centre.',
    required: false,
    open: openHomeSettings,
  },
  {
    key: 'batteryOptIgnored',
    icon: '🔋',
    title: 'Ignore Battery Optimization',
    desc: 'Stops Android from killing the blocker in the background.',
    required: false,
    open: requestIgnoreBatteryOptimization,
  },
  {
    key: 'notifications',
    icon: '🔔',
    title: 'Notifications',
    desc: 'Shows the quiet focus-mode status notification.',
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

export default function PermissionsScreen({
  navigate,
  testStep,
  setTestStep,
  focusUntil,
  settings = DEFAULT_SETTINGS,
}) {
  const {permissions, state} = useBlockingStatus(focusUntil);
  const [testApps, setTestApps] = useState(null);
  const [loading, setLoading] = useState(false);
  const [launching, setLaunching] = useState(false);
  const active = state === 'active';

  const chooseTestApp = async () => {
    setLoading(true);
    try {
      const [apps, blocked, timed] = await Promise.all([
        getInstalledApps(),
        getBlockedApps(),
        getTempBlocks(),
      ]);
      const candidates = apps.filter(app =>
        !app.work && (blocked.includes(app.packageName) ||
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
          onPress={() => navigate('home')}
          style={styles.backBtn}
          hitSlop={{top: 12, bottom: 12, left: 12, right: 12}}
          accessibilityRole="button"
          accessibilityLabel="Back to home">
          <Text style={styles.backText}>‹</Text>
        </PressScale>
        <Text style={styles.title}>Permissions</Text>
      </View>

      <ScrollView
        showsVerticalScrollIndicator={false}
        contentContainerStyle={styles.scroll}>
        <FadeInView>
          <View
            style={[styles.statusBanner, active ? styles.bannerOk : styles.bannerWarn]}>
            <Text style={styles.statusEmoji} importantForAccessibility="no">{active ? '✅' : '⚠️'}</Text>
            <Text style={styles.statusText} accessibilityLiveRegion="polite">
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
                  <Text style={styles.grantText}>Yes</Text>
                </PressScale>
                <PressScale style={styles.grantBtn} accessibilityRole="button" onPress={() => setTestStep('missed')}>
                  <Text style={styles.grantText}>No</Text>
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

          {PERMISSIONS.map(p => {
            const granted = !!permissions[p.key];
            return (
              <View key={p.key} style={styles.card}>
                <Text style={styles.cardIcon} importantForAccessibility="no">
                  {p.icon}
                </Text>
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
                    <Text style={styles.grantedText}>✓</Text>
                  </View>
                ) : (
                  <PressScale
                    style={styles.grantBtn}
                    accessibilityRole="button"
                    accessibilityLabel={`Grant ${p.title}`}
                    onPress={() => p.open().catch(reportTo('permissions'))}>
                    <Text style={styles.grantBtnText}>Grant</Text>
                  </PressScale>
                )}
              </View>
            );
          })}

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

const styles = StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg, paddingTop: 48},
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 12,
    gap: 4,
    marginBottom: 14,
  },
  // Same header as Settings: a 44dp back target and a large title.
  backBtn: {width: 44, height: 44, alignItems: 'center', justifyContent: 'center'},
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
  bannerOk: {backgroundColor: '#0E1F18', borderColor: colors.success},
  bannerWarn: {backgroundColor: '#1F1A0A', borderColor: colors.warn},
  statusEmoji: {fontSize: 18, marginRight: 10},
  statusText: {color: colors.text, fontSize: 13.5, flex: 1, lineHeight: 19},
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
  cardIcon: {fontSize: 24, marginRight: 14},
  cardBody: {flex: 1, marginRight: 12},
  cardTitleRow: {flexDirection: 'row', alignItems: 'center', flexWrap: 'wrap'},
  cardTitle: {color: colors.text, fontSize: 15.5, fontWeight: '600', flexShrink: 1},
  requiredTag: {
    color: colors.warn,
    fontSize: 9,
    fontWeight: '800',
    letterSpacing: 0.8,
    marginLeft: 8,
    marginTop: 1,
  },
  cardDesc: {color: colors.textDim, fontSize: 12.5, lineHeight: 17, marginTop: 4},
  grantBtn: {
    minHeight: 48,
    justifyContent: 'center',
    backgroundColor: colors.accent,
    borderRadius: radius.pill,
    paddingHorizontal: 18,
    paddingVertical: 9,
  },
  grantBtnText: {color: '#fff', fontSize: 13, fontWeight: '700'},
  grantedPill: {
    width: 32,
    height: 32,
    borderRadius: 16,
    backgroundColor: colors.success,
    alignItems: 'center',
    justifyContent: 'center',
  },
  grantedText: {color: '#06281C', fontSize: 16, fontWeight: '900'},
  footnote: {
    color: colors.textFaint,
    fontSize: 12,
    textAlign: 'center',
    marginTop: 16,
    lineHeight: 17,
  },
});
