import React, {useState, useEffect, useCallback, useRef, useMemo} from 'react';
import {View, Text, FlatList, Pressable, TextInput, StyleSheet, PanResponder} from 'react-native';
import {
  getInstalledApps,
  getBlockedApps,
  setBlockedApps,
  launchApp,
  blockFor,
  clearTempBlock,
  getTempBlocks,
} from '../utils/nativeApi';
import {setRule, explainStrict, minutesLeft} from '../utils/rules';
import {reportTo} from '../utils/report';
import AppSheet from '../components/AppSheet';
import {DEFAULT_SETTINGS, withNames, textStyle} from '../utils/settings';

const noop = () => {};

export default function AppDrawerScreen({
  navigate,
  mode,
  settings = DEFAULT_SETTINGS,
  updateSettings = noop,
  autoFocus = false,
}) {
  const [rawApps, setApps] = useState([]);
  const [showHidden, setShowHidden] = useState(false);
  const [blocked, setBlocked] = useState(new Set());
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(true);
  const [sheetApp, setSheetApp] = useState(null);
  const [temp, setTemp] = useState({});
  const loadTemp = useCallback(() => {
    if (typeof getTempBlocks !== 'function') return;
    getTempBlocks()
      .then(t => setTemp(t || {}))
      .catch(reportTo('drawer.temp'));
  }, []);
  useEffect(loadTemp, [loadTemp]);
  const tempUntil = pkg => (temp[pkg] > Date.now() ? temp[pkg] : 0);

  useEffect(() => {
    Promise.all([getInstalledApps(), getBlockedApps()])
      .then(([appList, blockedList]) => {
        setApps(appList);
        setBlocked(new Set(blockedList));
      })
      .catch(reportTo('drawer.load'))
      .finally(() => setLoading(false));
  }, []);

  const hiddenSet = useMemo(() => new Set(settings.hidden), [settings.hidden]);
  const named = useMemo(() => withNames(rawApps, settings.names), [rawApps, settings.names]);
  const hiddenCount = named.filter(a => hiddenSet.has(a.packageName)).length;
  const apps = showHidden ? named : named.filter(a => !hiddenSet.has(a.packageName));
  const q = search.trim().toLowerCase();
  const filtered = q ? apps.filter(a => a.appName.toLowerCase().includes(q)) : apps;

  const rename = useCallback(
    (app, name) => {
      const names = {...settings.names};
      if (name) names[app.packageName] = name;
      else delete names[app.packageName];
      updateSettings({names});
      setSheetApp(null);
    },
    [settings.names, updateSettings],
  );

  const toggleHide = useCallback(
    app => {
      const pkg = app.packageName;
      const hidden = settings.hidden.includes(pkg)
        ? settings.hidden.filter(p => p !== pkg)
        : [...settings.hidden, pkg];
      updateSettings({hidden});
      setSheetApp(null);
    },
    [settings.hidden, updateSettings],
  );

  const open = useCallback(
    app => {
      if (blocked.has(app.packageName) || temp[app.packageName] > Date.now()) {
        setSheetApp(app);
        return;
      }
      setSheetApp(null);
      launchApp(app.packageName).catch(reportTo('drawer.launch'));
    },
    [blocked, temp],
  );

  const toggleBlock = useCallback(
    async app => {
      const next = new Set(blocked);
      if (next.has(app.packageName)) next.delete(app.packageName);
      else next.add(app.packageName);
      setBlocked(next);
      await setBlockedApps([...next]).catch(e => {
        setBlocked(blocked);
        if (!explainStrict(e)) reportTo('drawer.block')(e);
      });
    },
    [blocked],
  );

  const changeRule = useCallback(
    (app, key, value) =>
      updateSettings({appRules: setRule(settings.appRules || {}, app.packageName, key, value)}),
    [settings.appRules, updateSettings],
  );

  const blockAWhile = useCallback(
    (app, minutes) => {
      setSheetApp(null);
      blockFor(app.packageName, minutes).then(loadTemp).catch(reportTo('drawer.blockFor'));
    },
    [loadTemp],
  );

  const unblockTemp = useCallback(
    app =>
      clearTempBlock(app.packageName)
        .then(() => {
          setSheetApp(null);
          loadTemp();
        })
        .catch(e => {
          if (!explainStrict(e)) reportTo('drawer.clearTemp')(e);
        }),
    [loadTemp],
  );

  const pan = useRef(
    PanResponder.create({
      onMoveShouldSetPanResponder: (_, g) => g.dy > 15 && Math.abs(g.dy) > Math.abs(g.dx),
      onPanResponderRelease: (_, g) => {
        if (g.dy > 80) navigate('home');
      },
    }),
  ).current;

  const fg = useMemo(() => ({color: mode.panelFg}), [mode.panelFg]);
  const nameStyle = useMemo(() => textStyle(settings, 22), [settings]);

  const renderItem = useCallback(
    ({item}) => {
      const until = temp[item.packageName] > Date.now() ? temp[item.packageName] : 0;
      const isBlocked = blocked.has(item.packageName) || !!until;
      return (
        <View style={styles.row}>
          <Pressable
            onPress={() => open(item)}
            onLongPress={() => setSheetApp(item)}
            accessibilityRole="button"
            accessibilityHint={isBlocked ? 'Blocked app' : undefined}
            style={[styles.rowMain, isBlocked && styles.dim]}>
            <Text style={[styles.appName, nameStyle, fg]} numberOfLines={1}>
              {item.appName}
            </Text>
            {isBlocked ? (
              <Text style={[styles.tag, fg, {borderColor: mode.panelFg}]}>
                {until ? `${minutesLeft(until)} min` : 'Blocked'}
              </Text>
            ) : null}
            {hiddenSet.has(item.packageName) ? (
              <Text style={[styles.tag, fg, {borderColor: mode.panelFg}]}>Hidden</Text>
            ) : null}
          </Pressable>
          <Pressable
            onPress={() => setSheetApp(item)}
            accessibilityRole="button"
            accessibilityLabel={`Options for ${item.appName}`}
            style={styles.more}>
            <Text style={[styles.moreText, fg]}>···</Text>
          </Pressable>
        </View>
      );
    },
    [blocked, temp, open, fg, mode.panelFg, nameStyle, hiddenSet],
  );

  return (
    <View style={[styles.container, {backgroundColor: mode.panel}]}>
      <View style={styles.header} {...pan.panHandlers}>
        <Pressable
          onPress={() => navigate('home')}
          accessibilityRole="button"
          accessibilityLabel="Back to home"
          style={styles.back}>
          <Text style={[styles.backText, fg]}>⌄</Text>
        </Pressable>
        <TextInput
          style={[styles.search, fg, {borderColor: mode.panelFg}]}
          placeholder="Search apps"
          placeholderTextColor={mode.panelFg}
          accessibilityLabel="Search apps"
          value={search}
          onChangeText={setSearch}
          // No autoFocus: an open keyboard takes the first Back press, so
          // Back looked broken. Tap the field to search.
          autoFocus={autoFocus}
          autoCorrect={false}
          autoCapitalize="none"
          returnKeyType="go"
          onSubmitEditing={() => {
            if (filtered.length === 1) open(filtered[0]);
          }}
        />
      </View>
      <Text style={[styles.count, fg]}>
        {loading ? 'Loading apps' : `${filtered.length} ${filtered.length === 1 ? 'app' : 'apps'}`}
      </Text>
      <FlatList
        data={filtered}
        keyExtractor={item => item.packageName}
        renderItem={renderItem}
        keyboardShouldPersistTaps="handled"
        showsVerticalScrollIndicator={false}
        contentContainerStyle={styles.list}
        ListFooterComponent={
          hiddenCount > 0 && !q ? (
            <Pressable
              onPress={() => setShowHidden(v => !v)}
              accessibilityRole="button"
              style={styles.hiddenToggle}>
              <Text style={[styles.count, fg]}>
                {showHidden ? 'Leave out hidden apps' : `Show ${hiddenCount} hidden`}
              </Text>
            </Pressable>
          ) : null
        }
      />
      <AppSheet
        app={sheetApp}
        blocked={!!sheetApp && blocked.has(sheetApp.packageName)}
        hidden={!!sheetApp && hiddenSet.has(sheetApp.packageName)}
        customName={!!sheetApp && !!settings.names[sheetApp.packageName]}
        onOpen={() => sheetApp && open(sheetApp)}
        onToggleBlock={() => sheetApp && toggleBlock(sheetApp)}
        onRename={name => sheetApp && rename(sheetApp, name)}
        onToggleHide={() => sheetApp && toggleHide(sheetApp)}
        rule={sheetApp ? (settings.appRules || {})[sheetApp.packageName] : null}
        onRuleChange={(key, value) => sheetApp && changeRule(sheetApp, key, value)}
        tempUntil={sheetApp ? tempUntil(sheetApp.packageName) : 0}
        onBlockFor={minutes => sheetApp && blockAWhile(sheetApp, minutes)}
        onClearTemp={() => sheetApp && unblockTemp(sheetApp)}
        onClose={() => setSheetApp(null)}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: {flex: 1, paddingTop: 48},
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 12,
    gap: 8,
  },
  back: {
    width: 44,
    height: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  backText: {fontSize: 28, lineHeight: 30},
  search: {
    flex: 1,
    minHeight: 48,
    borderWidth: 2,
    borderRadius: 14,
    paddingHorizontal: 16,
    fontSize: 16,
  },
  count: {
    paddingHorizontal: 28,
    paddingTop: 14,
    paddingBottom: 6,
    fontSize: 12,
    fontWeight: '700',
    letterSpacing: 1.5,
    textTransform: 'uppercase',
    opacity: 0.8,
  },
  list: {paddingHorizontal: 12, paddingBottom: 32},
  row: {flexDirection: 'row', alignItems: 'center'},
  rowMain: {
    flex: 1,
    minHeight: 52,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 16,
    gap: 10,
  },
  dim: {opacity: 0.55},
  appName: {fontSize: 22, fontWeight: '500', flexShrink: 1},
  tag: {
    fontSize: 11,
    fontWeight: '700',
    letterSpacing: 1,
    textTransform: 'uppercase',
    borderWidth: 1.5,
    borderRadius: 999,
    paddingHorizontal: 8,
    paddingVertical: 2,
  },
  hiddenToggle: {minHeight: 48, justifyContent: 'center'},
  more: {
    width: 44,
    height: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  moreText: {fontSize: 20, fontWeight: '700'},
});
