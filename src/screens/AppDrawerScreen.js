import React, {memo, useState, useEffect, useCallback, useRef, useMemo} from 'react';
import {
  View,
  Text,
  Pressable,
  TextInput,
  StyleSheet,
  Keyboard,
  useWindowDimensions,
} from 'react-native';
import {useSharedValue} from 'react-native-reanimated';
import {GestureDetector, FlatList} from 'react-native-gesture-handler';
import {useSwipeDownToClose} from '../utils/gestures';
import {TOP_ZONE_SHARE} from '../utils/motion';
import {
  blockFor,
  clearTempBlock,
  getTempBlocks,
  getUsageToday,
  haptic,
} from '../utils/nativeApi';
import {knownApps, knownBlocked, loadApps as readApps, loadBlocked, saveBlocked as writeBlocked} from '../utils/appList';
import {setRule, explainStrict, minutesLeft} from '../utils/rules';
import {reportTo} from '../utils/report';
import {openApp, appKey} from '../utils/apps';
import {isLeftOut} from '../utils/essentials';
import AppSheet from '../components/AppSheet';
import FolderSheet from '../components/FolderSheet';
import {
  folderOf,
  moveToFolder,
  addFolder,
  updateFolder,
  removeFolder,
  blocklistForFolder,
} from '../utils/folders';
import {DEFAULT_SETTINGS, withNames, textStyle} from '../utils/settings';

const noop = () => {};

// One app in the list. memo, with plain values as props, so opening the list,
// searching or blocking an app only redraws the rows that change.
const AppRow = memo(function AppRow({item, isBlocked, minutes, isHidden, color, nameStyle, onOpen, onOptions}) {
  const fg = {color};
  const tag = [styles.tag, fg, {borderColor: color}];
  return (
    <View style={styles.row}>
      <Pressable
        onPress={() => onOpen(item)}
        onLongPress={() => {
          haptic('longPress');
          onOptions(item);
        }}
        accessibilityRole="button"
        accessibilityHint={isBlocked ? 'Blocked app' : undefined}
        style={[styles.rowMain, item.inFolder && styles.indent, isBlocked && styles.dim]}>
        <Text style={[styles.appName, nameStyle, fg]} numberOfLines={1}>
          {item.appName}
        </Text>
        {isBlocked ? <Text style={tag}>{minutes ? `${minutes} min` : 'Blocked'}</Text> : null}
        {item.work ? <Text style={tag}>Work</Text> : null}
        {isHidden ? <Text style={tag}>Hidden</Text> : null}
      </Pressable>
      <Pressable
        onPress={() => onOptions(item)}
        accessibilityRole="button"
        accessibilityLabel={`Options for ${item.appName}`}
        style={styles.more}>
        <Text style={[styles.moreText, fg]}>···</Text>
      </Pressable>
    </View>
  );
});

export default function AppDrawerScreen({
  navigate,
  // Runs an action after asking for the PIN, if one is set.
  withPin = action => action(),
  mode,
  settings = DEFAULT_SETTINGS,
  updateSettings = noop,
  autoFocus = false,
  // false while the list is slid away under the home screen: it stays
  // mounted so opening it is instant.
  visible = true,
  // Changes each minute while the list is open, so timed blocks count down.
  now = null,
  // How far the list is slid down (0 = open). App owns it so the home
  // screen's swipe up can drag the list in.
  drawerY,
  dragging,
}) {
  const [rawApps, setApps] = useState(knownApps);
  const [showHidden, setShowHidden] = useState(false);
  const [blocked, setBlocked] = useState(() => new Set(knownBlocked()));
  const [search, setSearch] = useState('');
  const [loading, setLoading] = useState(() => !knownApps().length);
  const [sheetApp, setSheetApp] = useState(null);
  const [openFolder, setOpenFolder] = useState(null);
  const [folderSheetId, setFolderSheetId] = useState(null);
  const [temp, setTemp] = useState({});
  const loadTemp = useCallback(() => {
    if (typeof getTempBlocks !== 'function') return;
    getTempBlocks()
      .then(t => {
        const next = t || {};
        const pkgs = Object.keys(next);
        // The same blocks as before: nothing to redraw.
        setTemp(old =>
          pkgs.length === Object.keys(old).length && pkgs.every(p => old[p] === next[p]) ? old : next,
        );
      })
      .catch(reportTo('drawer.temp'));
  }, []);
  // Apps blocked only while the current mode is on.
  const inMode = useMemo(
    () => new Set(settings.modeBlocks?.[mode.key] || []),
    [settings.modeBlocks, mode.key],
  );
  // How long each app was used today, for the app sheet.
  const [usage, setUsage] = useState({});
  useEffect(() => {
    if (!sheetApp) return;
    Promise.resolve()
      .then(() => getUsageToday())
      .then(u => setUsage(u || {}))
      .catch(reportTo('drawer.usage'));
  }, [sheetApp]);
  const tempUntil = pkg => (temp[pkg] > Date.now() ? temp[pkg] : 0);

  const loadApps = useCallback(() => {
    Promise.all([readApps(), loadBlocked()])
      .then(([appList, blockedList]) => {
        setApps(appList);
        setBlocked(old =>
          old.size === blockedList.length && blockedList.every(p => old.has(p)) ? old : new Set(blockedList),
        );
      })
      .catch(reportTo('drawer.load'))
      .finally(() => setLoading(false));
  }, []);

  // Ready before the first swipe, so the list isn't blank as it slides in.
  useEffect(loadApps, [loadApps]);

  // Fresh apps and blocks each time the list opens; a clean list each
  // time it closes.
  const searchRef = useRef(null);
  const listRef = useRef(null);
  useEffect(() => {
    if (visible) {
      loadApps();
      loadTemp();
      // Only when swipe-up is set to search: an open keyboard takes the
      // first Back press, so Back can look broken.
      if (autoFocus && searchRef.current) searchRef.current.focus();
    } else {
      Keyboard.dismiss();
      setSearch('');
      setOpenFolder(null);
      setSheetApp(null);
      setFolderSheetId(null);
      if (listRef.current) listRef.current.scrollToOffset({offset: 0, animated: false});
    }
  }, [visible, autoFocus, loadApps, loadTemp]);

  const hiddenSet = useMemo(() => new Set(settings.hidden), [settings.hidden]);
  const named = useMemo(
    () => withNames(rawApps.filter(a => !isLeftOut(a, settings)), settings.names),
    [rawApps, settings],
  );
  const hiddenCount = named.filter(a => hiddenSet.has(a.packageName)).length;
  const apps = showHidden ? named : named.filter(a => !hiddenSet.has(a.packageName));
  const q = search.trim().toLowerCase();
  const filtered = q ? apps.filter(a => a.appName.toLowerCase().includes(q)) : apps;
  const folders = useMemo(() => settings.folders || [], [settings.folders]);

  // Without a search: folders first (an open one shows its apps under it),
  // then the apps in no folder.
  const listData = useMemo(() => {
    if (q) return filtered;
    const inFolder = new Set(folders.flatMap(f => f.apps));
    const rows = [];
    folders.forEach(f => {
      const members = apps.filter(a => f.apps.includes(a.packageName));
      rows.push({type: 'folder', folder: f, count: members.length});
      if (openFolder === f.id) members.forEach(a => rows.push({...a, inFolder: true}));
    });
    return rows.concat(apps.filter(a => !inFolder.has(a.packageName)));
  }, [q, filtered, folders, apps, openFolder]);

  // Saves a new blocklist; on a strict-mode refusal, puts the old one back.
  const saveBlocked = useCallback(
    (next, where) => {
      const prev = blocked;
      setBlocked(next);
      return writeBlocked([...next]).then(
        () => true,
        e => {
          setBlocked(prev);
          if (!explainStrict(e)) reportTo(where)(e);
          return false;
        },
      );
    },
    [blocked],
  );

  const moveApp = useCallback(
    (app, folderId, list = folders) => {
      updateSettings({folders: moveToFolder(list, app.packageName, folderId)});
      const target = list.find(f => f.id === folderId);
      if (target && target.blocked && !blocked.has(app.packageName)) {
        saveBlocked(new Set([...blocked, app.packageName]), 'drawer.folderBlock');
      }
      setSheetApp(null);
    },
    [folders, blocked, saveBlocked, updateSettings],
  );

  const newFolder = useCallback(
    (app, name) => {
      const made = addFolder(folders, name);
      moveApp(app, made.id, made.folders);
    },
    [folders, moveApp],
  );

  const folderSheet = folders.find(f => f.id === folderSheetId) || null;
  const toggleFolderBlock = useCallback(
    folder => {
      const on = !folder.blocked;
      const save = () =>
        saveBlocked(blocklistForFolder(blocked, folder, on), 'drawer.folderBlock').then(
          ok => ok && updateSettings({folders: updateFolder(folders, folder.id, {blocked: on})}),
        );
      return on ? save() : withPin(save);
    },
    [blocked, folders, saveBlocked, updateSettings, withPin],
  );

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
      const pkg = app.packageName;
      if (blocked.has(pkg) || inMode.has(pkg) || temp[pkg] > Date.now()) {
        setSheetApp(app);
        return;
      }
      setSheetApp(null);
      openApp(app).catch(reportTo('drawer.launch'));
    },
    [blocked, inMode, temp],
  );

  const toggleBlock = useCallback(
    app => {
      const next = new Set(blocked);
      if (!next.delete(app.packageName)) next.add(app.packageName);
      const save = () => saveBlocked(next, 'drawer.block');
      // Unblocking here needs the PIN too, or the lock on the blocklist
      // could be walked around.
      return blocked.has(app.packageName) ? withPin(save) : save();
    },
    [blocked, saveBlocked, withPin],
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
      withPin(() =>
        clearTempBlock(app.packageName)
          .then(() => {
            setSheetApp(null);
            loadTemp();
          })
          .catch(e => {
            if (!explainStrict(e)) reportTo('drawer.clearTemp')(e);
          }),
      ),
    [loadTemp, withPin],
  );

  // Swipe down closes the list when it's scrolled to the top, or from
  // anywhere when the swipe starts in the top part of the screen.
  const {height} = useWindowDimensions();
  const ownY = useSharedValue(0);
  const slide = drawerY || ownY;
  const scrollY = useSharedValue(0);
  const goHome = useCallback(() => navigate('home'), [navigate]);
  const swipe = useSwipeDownToClose({
    translate: slide,
    size: height,
    onClose: goHome,
    scrollY,
    topZone: height * TOP_ZONE_SHARE,
    dragging,
  });

  const fg = useMemo(() => ({color: mode.panelFg}), [mode.panelFg]);
  const nameStyle = useMemo(() => textStyle(settings, 22), [settings]);

  const renderItem = useCallback(
    ({item}) => {
      if (item.type === 'folder') {
        const f = item.folder;
        const isOpen = openFolder === f.id;
        return (
          <Pressable
            onPress={() => setOpenFolder(isOpen ? null : f.id)}
            onLongPress={() => {
              haptic('longPress');
              setFolderSheetId(f.id);
            }}
            accessibilityRole="button"
            accessibilityState={{expanded: isOpen}}
            accessibilityHint="Long-press for folder options"
            style={styles.rowMain}>
            <Text style={[styles.folderName, nameStyle, fg]} numberOfLines={1}>
              {isOpen ? '▾ ' : '▸ '}
              {f.name}
            </Text>
            <Text style={[styles.tag, fg, {borderColor: mode.panelFg}]}>
              {f.blocked ? 'Blocked' : item.count}
            </Text>
          </Pressable>
        );
      }
      const until = temp[item.packageName] > Date.now() ? temp[item.packageName] : 0;
      const isBlocked =
        blocked.has(item.packageName) || inMode.has(item.packageName) || !!until;
      return (
        <AppRow
          item={item}
          isBlocked={isBlocked}
          minutes={until ? minutesLeft(until) : 0}
          isHidden={hiddenSet.has(item.packageName)}
          color={mode.panelFg}
          nameStyle={nameStyle}
          onOpen={open}
          onOptions={setSheetApp}
        />
      );
    },
    [blocked, inMode, temp, open, fg, mode.panelFg, nameStyle, hiddenSet, openFolder],
  );

  return (
    <GestureDetector gesture={swipe}>
    <View style={[styles.container, {backgroundColor: mode.panel}]}>
      <View style={styles.handle} />
      <View style={styles.header}>
        <Pressable
          onPress={() => navigate('home')}
          accessibilityRole="button"
          accessibilityLabel="Back to home"
          style={styles.back}>
          <Text style={[styles.backText, fg]} allowFontScaling={false}>‹</Text>
        </Pressable>
        <TextInput
          ref={searchRef}
          style={[styles.search, fg, {borderColor: mode.panelFg}]}
          placeholder="Search apps"
          placeholderTextColor={mode.panelFg}
          accessibilityLabel="Search apps"
          value={search}
          onChangeText={setSearch}
          autoCorrect={false}
          autoCapitalize="none"
          returnKeyType="go"
          onSubmitEditing={() => {
            if (q && filtered.length) open(filtered[0]);
          }}
        />
      </View>
      <Text style={[styles.count, fg]}>
        {loading ? 'Loading apps' : `${filtered.length} ${filtered.length === 1 ? 'app' : 'apps'}`}
        {!loading && settings.essentialOnly ? ' · Essentials only' : ''}
      </Text>
      <FlatList
        ref={listRef}
        requireToFail={swipe}
        onScroll={e => {
          scrollY.value = e.nativeEvent.contentOffset.y;
        }}
        scrollEventThrottle={16}
        data={listData}
        extraData={now}
        keyExtractor={item => (item.type === 'folder' ? `folder:${item.folder.id}` : appKey(item))}
        renderItem={renderItem}
        keyboardShouldPersistTaps="handled"
        showsVerticalScrollIndicator={false}
        contentContainerStyle={styles.list}
        ListEmptyComponent={
          loading ? null : (
            <Text style={[styles.empty, fg]}>
              {q ? `No apps match “${search.trim()}”` : 'No apps to show'}
            </Text>
          )
        }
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
        modeName={sheetApp && inMode.has(sheetApp.packageName) ? mode.name : null}
        usedToday={sheetApp ? usage[sheetApp.packageName] || 0 : 0}
        onBlockFor={minutes => sheetApp && blockAWhile(sheetApp, minutes)}
        onClearTemp={() => sheetApp && unblockTemp(sheetApp)}
        folders={folders}
        folderId={sheetApp ? (folderOf(folders, sheetApp.packageName) || {}).id || null : null}
        onMoveToFolder={id => sheetApp && moveApp(sheetApp, id)}
        onNewFolder={name => sheetApp && newFolder(sheetApp, name)}
        onClose={() => setSheetApp(null)}
      />
      <FolderSheet
        folder={folderSheet}
        onRename={name =>
          folderSheet && updateSettings({folders: updateFolder(folders, folderSheet.id, {name})})
        }
        onToggleBlock={() => folderSheet && toggleFolderBlock(folderSheet)}
        onDelete={() => {
          if (!folderSheet) return;
          updateSettings({folders: removeFolder(folders, folderSheet.id)});
          setFolderSheetId(null);
        }}
        onClose={() => setFolderSheetId(null)}
      />
    </View>
    </GestureDetector>
  );
}

const styles = StyleSheet.create({
  container: {flex: 1, paddingTop: 36},
  handle: {
    alignSelf: 'center',
    width: 40,
    height: 4,
    borderRadius: 2,
    marginBottom: 8,
    backgroundColor: 'rgba(128,128,128,0.5)',
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 12,
    gap: 8,
  },
  back: {
    width: 48,
    height: 48,
    alignItems: 'center',
    justifyContent: 'center',
  },
  backText: {fontSize: 34, lineHeight: 36, transform: [{rotate: '-90deg'}]},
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
    opacity: 0.88,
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
  // Faint, but still readable on every colour (at least 4.5 to 1).
  dim: {opacity: 0.86},
  empty: {fontSize: 16, paddingHorizontal: 16, paddingVertical: 24},
  indent: {paddingLeft: 40},
  folderName: {fontSize: 22, fontWeight: '800', flexShrink: 1},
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
    width: 48,
    height: 48,
    alignItems: 'center',
    justifyContent: 'center',
  },
  moreText: {fontSize: 20, fontWeight: '700'},
});
