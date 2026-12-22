import React, {useState, useEffect, useCallback, useMemo} from 'react';
import {
  View,
  Text,
  TextInput,
  Pressable,
  FlatList,
  Switch,
  StyleSheet,
  Alert,
  AppState,
} from 'react-native';
import PressScale from '../components/PressScale';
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
import {panelColors, radius} from '../theme';
import {MODES} from '../utils/modes';

export default function BlockedAppsScreen({
  navigate,
  onBack = () => navigate('home'),
  mode = MODES.focus,
}) {
  const colors = useMemo(() => panelColors(mode), [mode]);
  const styles = useMemo(() => makeStyles(colors), [colors]);
  const [search, setSearch] = useState('');
  const [apps, setApps] = useState([]);
  const [blocked, setBlocked] = useState(new Set());
  const [enabled, setEnabled] = useState(true);
  const [coreReady, setCoreReady] = useState(true);
  const [pinSet, setPinSet] = useState(false);
  const [loading, setLoading] = useState(true);

  const loadAll = useCallback(() => {
    Promise.all([
      getInstalledApps(),
      getBlockedApps(),
      isBlockingEnabled(),
      getPermissionStatus(),
      hasPin(),
    ])
      .then(([appList, blockedList, blockOn, perm, pin]) => {
        setApps(appList.filter(a => !a.work).sort((a, b) => a.appName.localeCompare(b.appName)));
        setBlocked(new Set(blockedList));
        setEnabled(blockOn);
        setCoreReady(!!(perm.usageStats && perm.overlay));
        setPinSet(pin);
        setLoading(false);
      })
      .catch(e => {
        reportTo('blocklist.load')(e);
        setLoading(false);
      });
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
    try {
      await setBlockedApps([...next]);
    } catch (e) {
      setBlocked(blocked);
      reportTo('blocklist.defaults')(e);
      Alert.alert('Couldn’t block the apps', 'Try again.');
      return;
    }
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

  const q = search.trim().toLowerCase();
  const shown = q ? apps.filter(a => a.appName.toLowerCase().includes(q)) : apps;
  const blockedApps = shown.filter(a => blocked.has(a.packageName));
  const unblockedApps = shown.filter(a => !blocked.has(a.packageName));

  const listData = [
    ...(blockedApps.length > 0
      ? [
          {type: 'header', id: 'h1', label: `Blocked  (${blockedApps.length})`},
          ...blockedApps.map(a => ({type: 'app', ...a, isBlocked: true})),
        ]
      : []),
    ...(unblockedApps.length > 0 ? [{type: 'header', id: 'h2', label: 'Not blocked'}] : []),
    ...unblockedApps.map(a => ({type: 'app', ...a, isBlocked: false})),
  ];

  const ListHeader = (
    <View>
      {!coreReady && (
        <PressScale
          style={styles.permBanner}
          accessibilityRole="button"
          onPress={() => navigate('permissions')}>
          <Text style={styles.permTitle}>Blocking is inactive</Text>
          <Text style={styles.permBody}>Tap to grant the permissions blocking needs to work.</Text>
        </PressScale>
      )}

      <Pressable
        accessible={false}
        onPress={() => toggleEnabled(!enabled)}
        style={styles.card}>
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
          trackColor={{true: colors.switchOn, false: colors.border}}
          thumbColor={enabled ? colors.accent : colors.thumbOff}
        />
      </Pressable>

      <PressScale
        style={styles.card}
        accessibilityRole="button"
        onPress={handlePinAction}>
        <View style={styles.cardTextWrap}>
          <Text style={styles.cardLabel}>
            {pinSet ? 'PIN lock is on' : 'Set up PIN lock'}
          </Text>
          <Text style={styles.cardSub}>
            {pinSet ? 'Tap to remove protection' : 'Ask for a PIN before apps can be unblocked'}
          </Text>
        </View>
        <Text style={styles.chevron}>›</Text>
      </PressScale>

      <PressScale
        style={styles.defaultsBtn}
        accessibilityRole="button"
        onPress={blockDefaults}>
        <Text style={styles.defaultsBtnText}>Block common distracting apps</Text>
      </PressScale>

      <TextInput
        style={styles.search}
        placeholder="Search apps"
        placeholderTextColor={colors.textDim}
        accessibilityLabel="Search apps"
        value={search}
        onChangeText={setSearch}
        autoCorrect={false}
        autoCapitalize="none"
      />
    </View>
  );

  return (
    <View style={styles.container}>
      <View style={styles.header}>
        <PressScale
          onPress={onBack}
          style={styles.backBtn}
          hitSlop={{top: 12, bottom: 12, left: 12, right: 12}}
          accessibilityRole="button"
          accessibilityLabel="Back">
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
          ListEmptyComponent={
            <Text style={styles.loading}>
              {q ? `No apps match “${search.trim()}”` : 'No apps to show'}
            </Text>
          }
          keyboardShouldPersistTaps="handled"
          keyExtractor={item => (item.type === 'header' ? item.id : item.packageName)}
          renderItem={({item}) => {
            if (item.type === 'header') {
              return <Text style={styles.sectionHeader}>{item.label}</Text>;
            }
            return (
              // The whole row switches it; TalkBack uses the switch.
              <Pressable
                accessible={false}
                onPress={() => toggleApp(item.packageName)}
                style={styles.row}>
                <Text
                  style={[styles.appName, item.isBlocked && styles.blockedText]}
                  numberOfLines={1}>
                  {item.appName}
                </Text>
                <Switch
                  accessibilityLabel={`Block ${item.appName}`}
                  value={item.isBlocked}
                  onValueChange={() => toggleApp(item.packageName)}
                  trackColor={{true: colors.switchOn, false: colors.border}}
                  thumbColor={item.isBlocked ? colors.accent : colors.thumbOff}
                />
              </Pressable>
            );
          }}
          showsVerticalScrollIndicator={false}
          contentContainerStyle={styles.listContent}
        />
      )}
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
    marginBottom: 16,
  },
  // Same header as Settings: a 44dp back target and a large title.
  backBtn: {width: 44, height: 44, alignItems: 'center', justifyContent: 'center'},
  backText: {color: colors.text, fontSize: 34, lineHeight: 36},
  title: {color: colors.text, fontSize: 28, fontWeight: '700', flexShrink: 1},
  permBanner: {
    backgroundColor: colors.accent,
    borderRadius: radius.md,
    marginHorizontal: 16,
    marginBottom: 14,
    padding: 14,
  },
  permTitle: {color: colors.onAccent, fontWeight: '700', marginBottom: 4, fontSize: 14},
  permBody: {color: colors.onAccent, fontSize: 13, lineHeight: 18},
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
  cardSub: {color: colors.textDim, fontSize: 13, marginTop: 3},
  chevron: {color: colors.textDim, fontSize: 24, fontWeight: '300'},
  defaultsBtn: {
    minHeight: 48,
    justifyContent: 'center',
    borderColor: colors.accent,
    borderWidth: 2,
    borderRadius: radius.md,
    marginHorizontal: 16,
    padding: 12,
    marginBottom: 12,
    alignItems: 'center',
  },
  defaultsBtnText: {color: colors.accent, fontSize: 14, fontWeight: '700'},
  search: {
    minHeight: 48,
    borderWidth: 2,
    borderColor: colors.border,
    borderRadius: radius.md,
    marginHorizontal: 16,
    paddingHorizontal: 16,
    fontSize: 16,
    color: colors.text,
  },
  loading: {color: colors.textDim, textAlign: 'center', marginTop: 48},
  listContent: {paddingBottom: 40},
  sectionHeader: {
    color: colors.textDim,
    fontSize: 12,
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
    minHeight: 52,
  },
  appName: {color: colors.text, fontSize: 17, flex: 1, marginRight: 12},
  blockedText: {fontWeight: '700'},
});
