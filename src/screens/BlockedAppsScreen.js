import React, {useState, useEffect, useCallback, useMemo} from 'react';
import {
  View,
  Text,
  FlatList,
  Switch,
  StyleSheet,
  Alert,
  AppState,
} from 'react-native';
import PressScale from '../components/PressScale';
import AppPickerSheet from '../components/AppPickerSheet';
import {
  getInstalledApps,
  getBlockedApps,
  setBlockedApps,
  isBlockingEnabled,
  setBlockingEnabled,
  getPermissionStatus,
  hasPin,
  clearPin,
} from '../utils/nativeApi';
import {DEFAULT_BLOCKED_APPS} from '../utils/defaultBlockedApps';
import {reportTo} from '../utils/report';
import {explainStrict} from '../utils/rules';
import {isLeftOut, pickable, suggestEssentials} from '../utils/essentials';
import {DEFAULT_SETTINGS} from '../utils/settings';
import {colors, radius} from '../theme';

const noop = () => {};

export default function BlockedAppsScreen({
  navigate,
  settings = DEFAULT_SETTINGS,
  updateSettings = noop,
}) {
  const [apps, setApps] = useState([]);
  const [blocked, setBlocked] = useState(new Set());
  const [enabled, setEnabled] = useState(true);
  const [coreReady, setCoreReady] = useState(true);
  const [pinSet, setPinSet] = useState(false);
  const [loading, setLoading] = useState(true);
  const [allApps, setAllApps] = useState([]); // work apps too
  const [picking, setPicking] = useState(false);

  const loadAll = useCallback(() => {
    Promise.all([
      getInstalledApps(),
      getBlockedApps(),
      isBlockingEnabled(),
      getPermissionStatus(),
      hasPin(),
    ])
      .then(([appList, blockedList, blockOn, perm, pin]) => {
        setAllApps(appList);
        setApps(appList.filter(a => !a.work).sort((a, b) => a.appName.localeCompare(b.appName)));
        setBlocked(new Set(blockedList));
        setEnabled(blockOn);
        setCoreReady(!!(perm.usageStats && perm.overlay));
        setPinSet(pin);
        setLoading(false);
      })
      .catch(() => setLoading(false));
  }, []);

  useEffect(() => {
    loadAll();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') loadAll();
    });
    return () => sub.remove();
  }, [loadAll]);

  const toggleApp = useCallback(
    async pkg => {
      const next = new Set(blocked);
      if (next.has(pkg)) next.delete(pkg);
      else next.add(pkg);
      setBlocked(next);
      await setBlockedApps([...next]).catch(e => {
        setBlocked(blocked);
        if (!explainStrict(e)) reportTo('blocklist.toggle')(e);
      });
    },
    [blocked],
  );

  const toggleEnabled = useCallback(async val => {
    setEnabled(val);
    await setBlockingEnabled(val).catch(e => {
      setEnabled(!val);
      if (!explainStrict(e)) reportTo('blocklist.enabled')(e);
    });
  }, []);

  // Turning it on starts with the choice of apps; the rest follows from it.
  const saveEssentials = useCallback(
    async essentialApps => {
      setPicking(false);
      const ok = await updateSettings({essentialOnly: true, essentialApps});
      if (ok && !enabled) await toggleEnabled(true);
    },
    [updateSettings, enabled, toggleEnabled],
  );
  const essentialOnly = settings.essentialOnly;
  const choices = useMemo(
    () => pickable(allApps, blocked, settings.names),
    [allApps, blocked, settings.names],
  );
  const toggleEssentials = on => (on ? setPicking(true) : updateSettings({essentialOnly: false}));

  const blockDefaults = useCallback(async () => {
    const installedPkgs = new Set(apps.map(a => a.packageName));
    const next = new Set(blocked);
    let added = 0;
    DEFAULT_BLOCKED_APPS.forEach(pkg => {
      if (installedPkgs.has(pkg) && !next.has(pkg)) {
        next.add(pkg);
        added++;
      }
    });
    if (added === 0) {
      Alert.alert(
        'Nothing to add',
        'The common distracting apps are either not installed or already blocked.',
      );
      return;
    }
    setBlocked(next);
    await setBlockedApps([...next]);
    Alert.alert(
      `Blocked ${added} app${added > 1 ? 's' : ''}`,
      'Common distracting apps are now blocked.',
    );
  }, [blocked, apps]);

  const handlePinAction = useCallback(() => {
    if (pinSet) {
      Alert.alert('Remove PIN lock?', 'Your blocklist will no longer be protected.', [
        {
          text: 'Remove',
          style: 'destructive',
          onPress: async () => {
            await clearPin().catch(reportTo('blocklist'));
            setPinSet(false);
          },
        },
        {text: 'Cancel', style: 'cancel'},
      ]);
    } else {
      navigate('pinSet');
    }
  }, [pinSet, navigate]);

  const blockedApps = apps.filter(a => blocked.has(a.packageName));
  const unblockedApps = apps.filter(
    a => !blocked.has(a.packageName) && !isLeftOut(a, settings),
  );
  const leftOut = apps.filter(a => !blocked.has(a.packageName) && isLeftOut(a, settings)).length;

  const listData = [
    ...(blockedApps.length > 0
      ? [
          {type: 'header', id: 'h1', label: `Blocked  (${blockedApps.length})`},
          ...blockedApps.map(a => ({type: 'app', ...a, isBlocked: true})),
        ]
      : []),
    {type: 'header', id: 'h2', label: essentialOnly ? 'Essential apps' : 'All apps'},
    ...unblockedApps.map(a => ({type: 'app', ...a, isBlocked: false})),
  ];

  const ListHeader = (
    <View>
      {!coreReady && (
        <PressScale
          style={styles.permBanner}
          accessibilityRole="button"
          onPress={() => navigate('permissions')}>
          <Text style={styles.permTitle}>⚠️ Blocking is inactive</Text>
          <Text style={styles.permBody}>Tap to grant the permissions blocking needs to work.</Text>
        </PressScale>
      )}

      <View style={styles.card}>
        <View style={styles.cardTextWrap}>
          <Text style={styles.cardLabel}>Blocking enabled</Text>
          <Text style={styles.cardSub}>
            {enabled ? 'Blocked apps are intercepted' : 'Blocking is paused'}
          </Text>
        </View>
        <Switch
          accessibilityLabel="Blocking enabled"
          value={enabled}
          onValueChange={toggleEnabled}
          trackColor={{true: colors.accent, false: colors.border}}
          thumbColor="#fff"
        />
      </View>

      <View style={styles.card}>
        <View style={styles.cardTextWrap}>
          <Text style={styles.cardLabel}>Essential apps only</Text>
          <Text style={styles.cardSub}>
            {essentialOnly
              ? `${leftOut} other ${leftOut === 1 ? 'app is' : 'apps are'} hidden and blocked`
              : 'Pick the apps you need. The rest are hidden and blocked, new ones too.'}
          </Text>
        </View>
        <Switch
          accessibilityLabel="Essential apps only"
          value={essentialOnly}
          onValueChange={toggleEssentials}
          trackColor={{true: colors.accent, false: colors.border}}
          thumbColor="#fff"
        />
      </View>
      {essentialOnly ? (
        <PressScale
          style={styles.card}
          accessibilityRole="button"
          onPress={() => setPicking(true)}>
          <Text style={[styles.cardLabel, styles.cardTextWrap]}>Change essential apps</Text>
          <Text style={styles.chevron}>›</Text>
        </PressScale>
      ) : null}

      <PressScale
        style={styles.card}
        accessibilityRole="button"
        onPress={handlePinAction}>
        <View style={styles.cardTextWrap}>
          <Text style={styles.cardLabel}>
            {pinSet ? '🔒  PIN lock is on' : '🔓  Set up PIN lock'}
          </Text>
          <Text style={styles.cardSub}>
            {pinSet ? 'Tap to remove protection' : 'Protect this screen from impulsive changes'}
          </Text>
        </View>
        <Text style={styles.chevron}>›</Text>
      </PressScale>

      <PressScale
        style={styles.defaultsBtn}
        accessibilityRole="button"
        onPress={blockDefaults}>
        <Text style={styles.defaultsBtnText}>🛡️ Block common distracting apps</Text>
      </PressScale>
    </View>
  );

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
        <Text style={styles.title}>Blocklist</Text>
      </View>

      {loading ? (
        <Text style={styles.loading}>Loading…</Text>
      ) : (
        <FlatList
          data={listData}
          ListHeaderComponent={ListHeader}
          keyExtractor={(item, i) => (item.type === 'header' ? item.id : item.packageName)}
          renderItem={({item}) => {
            if (item.type === 'header') {
              return <Text style={styles.sectionHeader}>{item.label}</Text>;
            }
            return (
              <View style={styles.row}>
                <Text
                  style={[styles.appName, item.isBlocked && styles.blockedText]}
                  numberOfLines={1}>
                  {item.appName}
                </Text>
                <Switch
                  accessibilityLabel={`Block ${item.appName}`}
                  value={item.isBlocked}
                  onValueChange={() => toggleApp(item.packageName)}
                  trackColor={{true: colors.accent, false: colors.border}}
                  thumbColor="#fff"
                />
              </View>
            );
          }}
          showsVerticalScrollIndicator={false}
          contentContainerStyle={styles.listContent}
        />
      )}
      <AppPickerSheet
        visible={picking}
        title="Essential apps"
        subtitle="Tick the apps you need. Phone, clock and Android settings always stay. Apps on your blocklist stay blocked."
        apps={choices}
        multi
        selected={
          essentialOnly || settings.essentialApps.length
            ? settings.essentialApps
            : suggestEssentials(choices, settings.homeApps)
        }
        onPick={saveEssentials}
        onClose={() => setPicking(false)}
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
    marginBottom: 16,
  },
  // Same header as Settings: a 44dp back target and a large title.
  backBtn: {width: 44, height: 44, alignItems: 'center', justifyContent: 'center'},
  backText: {color: colors.text, fontSize: 34, lineHeight: 36},
  title: {color: colors.text, fontSize: 28, fontWeight: '700', flexShrink: 1},
  permBanner: {
    backgroundColor: '#1F1A0A',
    borderColor: colors.warn,
    borderWidth: 1,
    borderRadius: radius.md,
    marginHorizontal: 16,
    marginBottom: 14,
    padding: 14,
  },
  permTitle: {color: colors.warn, fontWeight: '700', marginBottom: 4, fontSize: 14},
  permBody: {color: colors.textDim, fontSize: 13, lineHeight: 18},
  card: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    backgroundColor: colors.card,
    borderWidth: 1,
    borderColor: colors.border,
    marginHorizontal: 16,
    borderRadius: radius.md,
    padding: 16,
    marginBottom: 12,
  },
  cardTextWrap: {flex: 1, marginRight: 12},
  cardLabel: {color: colors.text, fontSize: 16, fontWeight: '600'},
  cardSub: {color: colors.textDim, fontSize: 12, marginTop: 3},
  chevron: {color: colors.textFaint, fontSize: 24, fontWeight: '300'},
  defaultsBtn: {
    backgroundColor: colors.cardActive,
    borderColor: colors.accent,
    borderWidth: 1,
    borderRadius: radius.md,
    marginHorizontal: 16,
    padding: 14,
    marginBottom: 18,
    alignItems: 'center',
  },
  defaultsBtnText: {color: colors.accent, fontSize: 14, fontWeight: '700'},
  loading: {color: colors.textDim, textAlign: 'center', marginTop: 48},
  listContent: {paddingBottom: 40},
  sectionHeader: {
    color: colors.textFaint,
    fontSize: 11,
    fontWeight: '700',
    letterSpacing: 1.5,
    textTransform: 'uppercase',
    paddingHorizontal: 20,
    paddingTop: 18,
    paddingBottom: 8,
  },
  row: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingHorizontal: 20,
    paddingVertical: 9,
  },
  appName: {color: colors.text, fontSize: 15, flex: 1, marginRight: 12},
  blockedText: {color: colors.danger},
});
