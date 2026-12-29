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
import Icon from '../components/Icon';
import PressScale from '../components/PressScale';
import ScreenHeader from '../components/ScreenHeader';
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
import LoadFailed from '../components/LoadFailed';
import SkeletonRows from '../components/SkeletonRows';
import {reportTo} from '../utils/report';
import {explainStrict} from '../utils/rules';
import {colors, field, GUTTER, radius, TITLE_FONT, TITLE_MAX_SCALE} from '../theme';
import {MODES, MODE_ORDER} from '../utils/modes';
import {setModeBlock} from '../utils/blocks';
import {isLeftOut, pickable, suggestEssentials} from '../utils/essentials';
import {DEFAULT_SETTINGS, withNames} from '../utils/settings';

const noop = () => {};
const SWITCH_TRACK = {true: colors.line, false: colors.line};
// The first list is blocked all the time; each mode can add its own.
const LISTS = [['always', 'Always'], ...MODE_ORDER.map(key => [key, MODES[key].name])];

// The whole row switches it; TalkBack uses the switch.
const BlockRow = memo(function BlockRow({pkg, name, isBlocked, onToggle}) {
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
        trackColor={SWITCH_TRACK}
        thumbColor={isBlocked ? colors.gold : colors.off}
      />
    </Pressable>
  );
});

export default function BlockedAppsScreen({
  navigate,
  onBack = () => navigate('home'),
  settings = DEFAULT_SETTINGS,
  updateSettings = noop,
}) {
  const [search, setSearch] = useState('');
  const [list, setList] = useState('always');
  const byMode = list !== 'always';
  const [personal, setPersonal] = useState([]);
  // Under the names the user gave them, as in the app list.
  const apps = useMemo(() => withNames(personal, settings.names), [personal, settings.names]);
  const [blocked, setBlocked] = useState(new Set());
  // The newest blocklist, also before it is drawn: two apps can be switched in between.
  const latestBlocked = useRef(blocked);
  const showBlocked = useCallback(next => {
    latestBlocked.current = next;
    setBlocked(next);
  }, []);
  const [enabled, setEnabled] = useState(true);
  const [coreReady, setCoreReady] = useState(true);
  const [pinSet, setPinSet] = useState(false);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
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
        setPersonal(appList.filter(a => !a.work));
        showBlocked(new Set(blockedList));
        setEnabled(blockOn);
        setCoreReady(!!(perm.usageStats && perm.overlay));
        setPinSet(pin);
        setFailed(false);
        setLoading(false);
      })
      .catch(e => {
        reportTo('blocklist.load')(e);
        setFailed(true);
        setLoading(false);
      });
  }, [showBlocked]);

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
        // From what is saved when it's this one's turn, so switching two apps
        // quickly keeps both.
        await updateSettings(({modeBlocks}) => ({
          modeBlocks: setModeBlock(modeBlocks, list, pkg, !(modeBlocks[list] || []).includes(pkg)),
        }));
        return;
      }
      const was = latestBlocked.current.has(pkg);
      const withApp = on => {
        const next = new Set(latestBlocked.current);
        if (on) next.add(pkg);
        else next.delete(pkg);
        return next;
      };
      showBlocked(withApp(!was));
      await saveBlocked([...latestBlocked.current]).catch(e => {
        // Only this app goes back: another may have been switched since.
        showBlocked(withApp(was));
        if (!explainStrict(e)) reportTo('blocklist.toggle')(e);
      });
    },
    [showBlocked, byMode, list, updateSettings],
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
    async picked => {
      setPicking(false);
      // The picker leaves out apps on the blocklist. They stay essential, for
      // when they are taken off it.
      const kept = settings.essentialApps.filter(p => blocked.has(p) && !picked.includes(p));
      const essentialApps = [...picked, ...kept];
      const ok = await updateSettings({essentialOnly: true, essentialApps});
      // Only turning it on ends a pause, not a new choice of apps.
      if (ok && !enabled && !settings.essentialOnly) await toggleEnabled(true);
    },
    [updateSettings, enabled, toggleEnabled, settings.essentialApps, settings.essentialOnly, blocked],
  );
  const essentialOnly = settings.essentialOnly;
  const choices = useMemo(
    () => pickable(allApps, blocked, settings.names),
    [allApps, blocked, settings.names],
  );
  const toggleEssentials = on => (on ? setPicking(true) : updateSettings({essentialOnly: false}));

  const blockDefaults = useCallback(async () => {
    const installedPkgs = new Set(apps.map(a => a.packageName));
    const was = latestBlocked.current;
    const added = DEFAULT_BLOCKED_APPS.filter(pkg => installedPkgs.has(pkg) && !was.has(pkg));
    if (added.length === 0) {
      Alert.alert(
        'Nothing to add',
        'The common distracting apps are either not installed or already blocked.',
      );
      return;
    }
    showBlocked(new Set([...was, ...added]));
    try {
      await saveBlocked([...latestBlocked.current]);
    } catch (e) {
      // Only these go back: an app may have been switched since.
      showBlocked(new Set([...latestBlocked.current].filter(pkg => !added.includes(pkg))));
      reportTo('blocklist.defaults')(e);
      Alert.alert('Blocklist not saved', 'No apps were added. Try again.');
      return;
    }
  }, [apps, showBlocked]);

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
          trackColor={SWITCH_TRACK}
          thumbColor={enabled ? colors.gold : colors.off}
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
          trackColor={SWITCH_TRACK}
          thumbColor={essentialOnly ? colors.gold : colors.off}
        />
      </Pressable>
      {essentialOnly ? (
        <PressScale
          style={styles.card}
          accessibilityRole="button"
          onPress={() => setPicking(true)}>
          <Text style={[styles.cardLabel, styles.cardTextWrap]}>Change essential apps</Text>
          <Icon name="right" color={colors.dim} />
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
        <Icon name="right" color={colors.dim} />
      </PressScale>

      <Text
        style={styles.listsTitle}
        maxFontSizeMultiplier={TITLE_MAX_SCALE}
        accessibilityRole="header">
        When to block
      </Text>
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
        placeholderTextColor={colors.dim}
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
      <ScreenHeader title="Blocklist" onBack={onBack} />

      {loading ? (
        <SkeletonRows />
      ) : failed && !allApps.length ? (
        <LoadFailed onRetry={loadAll} />
      ) : (
        <FlatList
          data={listData}
          ListHeaderComponent={ListHeader}
          ListEmptyComponent={
            <Text style={styles.empty}>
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

const styles = StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg},
  permBanner: {
    backgroundColor: colors.gold,
    borderRadius: radius.md,
    marginHorizontal: GUTTER,
    marginBottom: 16,
    padding: 18,
  },
  permTitle: {color: colors.onGold, fontWeight: '600', marginBottom: 4, fontSize: 16},
  permBody: {color: colors.onGold, fontSize: 14, lineHeight: 20},
  card: {
    minHeight: 60,
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingHorizontal: GUTTER,
    paddingVertical: 14,
  },
  cardTextWrap: {flex: 1, marginRight: 20},
  cardLabel: {color: colors.text, fontSize: 16},
  cardSub: {color: colors.dim, fontSize: 14, lineHeight: 20, marginTop: 4},
  listsTitle: {
    color: colors.text,
    fontFamily: TITLE_FONT,
    fontSize: 22,
    marginHorizontal: GUTTER,
    marginTop: 36,
    marginBottom: 12,
  },
  // Plain words with a gold line under the chosen one.
  lists: {flexDirection: 'row', flexWrap: 'wrap', columnGap: 16, marginHorizontal: GUTTER, marginBottom: 16},
  listChip: {
    minWidth: 44,
    minHeight: 48,
    justifyContent: 'center',
    borderBottomWidth: 1,
    borderBottomColor: 'transparent',
  },
  listChipOn: {borderBottomColor: colors.gold},
  listText: {color: colors.dim, fontSize: 15},
  listTextOn: {color: colors.gold},
  listsNote: {
    color: colors.dim,
    fontSize: 14,
    lineHeight: 20,
    marginHorizontal: GUTTER,
    marginBottom: 16,
  },
  defaultsBtn: {minHeight: 48, justifyContent: 'center', marginHorizontal: GUTTER, marginBottom: 12},
  defaultsBtnText: {color: colors.gold, fontSize: 16},
  search: {...field, marginHorizontal: GUTTER},
  empty: {color: colors.dim, fontSize: 16, textAlign: 'center', marginTop: 48},
  listContent: {paddingBottom: 48},
  sectionHeader: {color: colors.dim, fontSize: 14, paddingHorizontal: GUTTER, paddingTop: 28, paddingBottom: 8},
  row: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    paddingHorizontal: GUTTER,
    minHeight: 60,
  },
  appName: {color: colors.text, fontSize: 18, flex: 1, marginRight: 20},
  blockedText: {color: colors.gold},
});
