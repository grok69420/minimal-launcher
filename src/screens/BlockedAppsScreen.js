import React, {memo, useState, useEffect, useCallback, useMemo, useRef} from 'react';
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
import AppPickerSheet from '../components/AppPickerSheet';
import {
  isBlockingEnabled,
  setBlockingEnabled,
  getPermissionStatus,
  hasPin,
  clearPin,
} from '../utils/nativeApi';
import {loadApps, loadBlocked, saveBlocked} from '../utils/appList';
import {DEFAULT_BLOCKED_APPS} from '../utils/defaultBlockedApps';
import {reportTo} from '../utils/report';
import {explainStrict} from '../utils/rules';
import {panelColors, radius} from '../theme';
import {MODES, MODE_ORDER} from '../utils/modes';
import {setModeBlock} from '../utils/blocks';
import {isLeftOut, pickable, suggestEssentials} from '../utils/essentials';
import {DEFAULT_SETTINGS} from '../utils/settings';

const noop = () => {};
// The first list is blocked all the time; each mode can add its own.
const LISTS = [['always', 'Always'], ...MODE_ORDER.map(key => [key, MODES[key].name])];

// The whole row switches it; TalkBack uses the switch.
const BlockRow = memo(function BlockRow({pkg, name, isBlocked, onToggle, colors, styles}) {
  const toggle = () => onToggle(pkg);
  return (
    <Pressable accessible={false} onPress={toggle} style={styles.row}>
      <Text style={[styles.appName, isBlocked && styles.blockedText]} numberOfLines={1}>
        {name}
      </Text>
      <Switch
        accessibilityLabel={`Block ${name}`}
        value={isBlocked}
        onValueChange={toggle}
        trackColor={{true: colors.switchOn, false: colors.border}}
        thumbColor={isBlocked ? colors.accent : colors.thumbOff}
      />
    </Pressable>
  );
});

export default function BlockedAppsScreen({
  navigate,
  onBack = () => navigate('home'),
  mode = MODES.focus,
  settings = DEFAULT_SETTINGS,
  updateSettings = noop,
}) {
  const colors = useMemo(() => panelColors(mode), [mode]);
  const styles = useMemo(() => makeStyles(colors), [colors]);
  const [search, setSearch] = useState('');
  const [list, setList] = useState('always');
  const byMode = list !== 'always';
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
      loadApps(),
      loadBlocked(),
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
      if (byMode) {
        const on = !(settings.modeBlocks[list] || []).includes(pkg);
        await updateSettings({modeBlocks: setModeBlock(settings.modeBlocks, list, pkg, on)});
        return;
      }
      const next = new Set(blocked);
      if (next.has(pkg)) next.delete(pkg);
      else next.add(pkg);
      setBlocked(next);
      await saveBlocked([...next]).catch(e => {
        setBlocked(blocked);
        if (!explainStrict(e)) reportTo('blocklist.toggle')(e);
      });
    },
    [blocked, byMode, list, settings.modeBlocks, updateSettings],
  );

  // Always the newest toggleApp, in a function that never changes, so the
  // other rows don't redraw when one app is switched.
  const latestToggle = useRef(toggleApp);
  useEffect(() => {
    latestToggle.current = toggleApp;
  }, [toggleApp]);
  const onToggle = useCallback(pkg => latestToggle.current(pkg), []);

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
    try {
      await saveBlocked([...next]);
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
  // A mode's list leaves out the apps that are blocked all the time anyway.
  const offered = byMode ? apps.filter(a => !blocked.has(a.packageName)) : apps;
  const shown = q ? offered.filter(a => a.appName.toLowerCase().includes(q)) : offered;
  const picked = byMode ? new Set(settings.modeBlocks[list] || []) : blocked;
  const blockedApps = shown.filter(a => picked.has(a.packageName));
  const unblockedApps = shown.filter(a => !picked.has(a.packageName) && !isLeftOut(a, settings));
  const leftOut = apps.filter(a => !blocked.has(a.packageName) && isLeftOut(a, settings)).length;

  const listData = [
    ...(blockedApps.length > 0
      ? [
          {type: 'header', id: 'h1', label: `${byMode ? `Blocked in ${MODES[list].name}` : 'Blocked'}  (${blockedApps.length})`},
          ...blockedApps.map(a => ({type: 'app', ...a, isBlocked: true})),
        ]
      : []),
    ...(unblockedApps.length > 0 ? [{type: 'header', id: 'h2', label: essentialOnly ? 'Essential apps' : 'Not blocked'}] : []),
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

      <Pressable
        accessible={false}
        onPress={() => toggleEssentials(!essentialOnly)}
        style={styles.card}>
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
          trackColor={{true: colors.switchOn, false: colors.border}}
          thumbColor={essentialOnly ? colors.accent : colors.thumbOff}
        />
      </Pressable>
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
            {pinSet ? 'PIN lock is on' : 'Set up PIN lock'}
          </Text>
          <Text style={styles.cardSub}>
            {pinSet ? 'Tap to remove protection' : 'Ask for a PIN before apps can be unblocked'}
          </Text>
        </View>
        <Text style={styles.chevron}>›</Text>
      </PressScale>

      <Text style={styles.listsTitle} accessibilityRole="header">When to block</Text>
      <View style={styles.lists}>
        {LISTS.map(([key, name]) => {
          const on = key === list;
          return (
            <PressScale
              key={key}
              accessibilityRole="button"
              accessibilityLabel={`Blocklist: ${name}`}
              accessibilityState={{selected: on}}
              onPress={() => setList(key)}
              style={[styles.listChip, on && styles.listChipOn]}>
              <Text style={[styles.listText, on && styles.listTextOn]}>{name}</Text>
            </PressScale>
          );
        })}
      </View>
      {byMode ? (
        <Text style={styles.listsNote}>
          Blocked only while {MODES[list].name} is on, on top of the Always list.
        </Text>
      ) : (
        <PressScale
          style={styles.defaultsBtn}
          accessibilityRole="button"
          onPress={blockDefaults}>
          <Text style={styles.defaultsBtnText}>Block common distracting apps</Text>
        </PressScale>
      )}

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
          <Text style={styles.backText} allowFontScaling={false}>‹</Text>
        </PressScale>
        <Text style={styles.title} accessibilityRole="header">Blocklist</Text>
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
              return <Text style={styles.sectionHeader} accessibilityRole="header">{item.label}</Text>;
            }
            return (
              <BlockRow
                pkg={item.packageName}
                name={item.appName}
                isBlocked={item.isBlocked}
                onToggle={onToggle}
                colors={colors}
                styles={styles}
              />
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

const makeStyles = colors => StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg, paddingTop: 16},
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 12,
    gap: 4,
    marginBottom: 16,
  },
  // Same header as Settings: a 48dp back target and a large title.
  backBtn: {width: 48, height: 48, alignItems: 'center', justifyContent: 'center'},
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
  listsTitle: {
    color: colors.text,
    fontSize: 16,
    fontWeight: '600',
    marginHorizontal: 16,
    marginTop: 8,
    marginBottom: 10,
  },
  lists: {flexDirection: 'row', flexWrap: 'wrap', gap: 8, marginHorizontal: 16, marginBottom: 12},
  listChip: {
    minHeight: 48,
    justifyContent: 'center',
    borderWidth: 2,
    borderColor: colors.border,
    borderRadius: radius.pill,
    paddingHorizontal: 16,
  },
  listChipOn: {backgroundColor: colors.accent, borderColor: colors.accent},
  listText: {color: colors.text, fontSize: 14, fontWeight: '700'},
  listTextOn: {color: colors.onAccent},
  listsNote: {
    color: colors.textDim,
    fontSize: 14,
    lineHeight: 19,
    marginHorizontal: 16,
    marginBottom: 12,
  },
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
