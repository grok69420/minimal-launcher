import React, {memo, useState, useEffect, useCallback, useRef, useMemo} from 'react';
import {
  View,
  Text,
  Pressable,
  TextInput,
  StyleSheet,
  Keyboard,
  AppState,
  useWindowDimensions,
} from 'react-native';
import {useSharedValue} from 'react-native-reanimated';
import {GestureDetector, FlatList} from 'react-native-gesture-handler';
import {useSwipeDownToClose} from '../utils/gestures';
import {TOP_ZONE_SHARE} from '../utils/motion';
import {
  blockFor,
  clearTempBlock,
  getPermissionStatus,
  getTempBlocks,
  getUsageToday,
  haptic,
} from '../utils/nativeApi';
import {knownApps, knownBlocked, loadApps as readApps, loadBlocked, saveBlocked as writeBlocked} from '../utils/appList';
import {setRule, explainStrict, minutesLeft} from '../utils/rules';
import {reportTo} from '../utils/report';
import {openApp, appKey} from '../utils/apps';
import {blockedIn} from '../utils/blocks';
import {isLeftOut} from '../utils/essentials';
import Icon from '../components/Icon';
import LoadFailed from '../components/LoadFailed';
import AppSheet from '../components/AppSheet';
import FolderSheet from '../components/FolderSheet';
import SkeletonRows from '../components/SkeletonRows';
import {
  folderOf,
  moveToFolder,
  addFolder,
  updateFolder,
  removeFolder,
  blocklistForFolder,
  addedByFolder,
} from '../utils/folders';
import {colors, GUTTER, radius} from '../theme';
import {DEFAULT_SETTINGS, withNames, textStyle} from '../utils/settings';

const noop = () => {};

// One app in the list. memo, with plain values as props, so opening the list,
// searching or blocking an app only redraws the rows that change.
const AppRow = memo(function AppRow({item, isBlocked, minutes, isHidden, nameStyle, onOpen, onOptions}) {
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
        style={[styles.rowMain, item.inFolder && styles.indent]}>
        <Text style={[styles.appName, nameStyle, isBlocked && styles.blocked]} numberOfLines={1}>
          {item.appName}
        </Text>
        {isBlocked ? <Text style={styles.tag}>{minutes ? `${minutes} min` : 'Blocked'}</Text> : null}
        {item.work ? <Text style={styles.tag}>Work</Text> : null}
        {isHidden ? <Text style={styles.tag}>Hidden</Text> : null}
      </Pressable>
      <Pressable
        onPress={() => onOptions(item)}
        accessibilityRole="button"
        accessibilityLabel={`Options for ${item.appName}`}
        style={styles.more}>
        <Icon name="more" color={colors.off} />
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
  const [failed, setFailed] = useState(false);
  const [sheetApp, setSheetApp] = useState(null);
  const [openFolder, setOpenFolder] = useState(null);
  const [folderSheetId, setFolderSheetId] = useState(null);
  const [temp, setTemp] = useState({});
  // Blocking is switched off for now: blocked apps open as usual.
  const [paused, setPaused] = useState(false);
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
    () => blockedIn([], settings, mode.key, now || new Date()),
    [settings, mode.key, now],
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
    Promise.resolve()
      .then(() => getPermissionStatus())
      .then(status => setPaused(!!status.paused))
      .catch(reportTo('drawer.paused'));
    Promise.all([readApps(), loadBlocked()])
      .then(([appList, blockedList]) => {
        setApps(appList);
        setFailed(false);
        setBlocked(old =>
          old.size === blockedList.length && blockedList.every(p => old.has(p)) ? old : new Set(blockedList),
        );
      })
      .catch(e => {
        reportTo('drawer.load')(e);
        setFailed(true);
      })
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

  // Back from an app opened here: it may be blocked now, or uninstalled.
  useEffect(() => {
    if (!visible) return undefined;
    const sub = AppState.addEventListener('change', state => {
      if (state !== 'active') return;
      loadApps();
      loadTemp();
    });
    return () => sub.remove();
  }, [visible, loadApps, loadTemp]);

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
      const target = list.find(f => f.id === folderId);
      const joins = target && target.blocked && !blocked.has(app.packageName);
      let next = moveToFolder(list, app.packageName, folderId);
      if (joins && target.added) {
        next = updateFolder(next, folderId, {added: [...target.added, app.packageName]});
      }
      updateSettings({folders: next});
      if (joins) {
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
          ok =>
            ok &&
            updateSettings({
              folders: updateFolder(folders, folder.id, {
                blocked: on,
                added: on ? addedByFolder(blocked, folder) : [],
              }),
            }),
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
      if (!paused && (blocked.has(pkg) || inMode.has(pkg) || temp[pkg] > Date.now())) {
        setSheetApp(app);
        return;
      }
      setSheetApp(null);
      openApp(app, 'drawer.launch');
    },
    [blocked, inMode, temp, paused],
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
      updateSettings(saved => ({
        appRules: setRule(saved.appRules || {}, app.packageName, key, value),
      })),
    [updateSettings],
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

  const nameStyle = useMemo(() => textStyle(settings, 23), [settings]);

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
            <Icon name={isOpen ? 'down' : 'right'} size={16} style={styles.folderArrow} />
            <Text style={[styles.appName, nameStyle]} numberOfLines={1}>
              {f.name}
            </Text>
            <Text style={styles.tag}>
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
          nameStyle={nameStyle}
          onOpen={open}
          onOptions={setSheetApp}
        />
      );
    },
    [blocked, inMode, temp, open, nameStyle, hiddenSet, openFolder],
  );

  return (
    <GestureDetector gesture={swipe}>
    <View style={styles.container}>
      <View style={styles.handle} />
      <View style={styles.header}>
        <Pressable
          onPress={() => navigate('home')}
          accessibilityRole="button"
          accessibilityLabel="Back to home"
          style={styles.back}>
          <Text style={styles.backText} allowFontScaling={false}>‹</Text>
        </Pressable>
        <TextInput
          ref={searchRef}
          style={styles.search}
          placeholder="Search apps"
          placeholderTextColor={colors.dim}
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
      {settings.essentialOnly ? <Text style={styles.count}>Essentials only</Text> : null}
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
          loading ? (
            <SkeletonRows inset={0} />
          ) : failed && !rawApps.length ? (
            <LoadFailed onRetry={loadApps} inset={0} />
          ) : (
            <Text style={styles.empty}>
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
              <Text style={styles.hiddenText}>
                {showHidden ? 'Leave out hidden apps' : `Show ${hiddenCount} hidden`}
              </Text>
            </Pressable>
          ) : null
        }
      />
      <AppSheet
        app={sheetApp}
        paused={paused}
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
  container: {flex: 1, backgroundColor: colors.bg, paddingTop: 20},
  handle: {
    alignSelf: 'center',
    width: 36,
    height: 4,
    borderRadius: 2,
    marginBottom: 20,
    backgroundColor: colors.line,
  },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingLeft: 16,
    paddingRight: GUTTER,
    paddingBottom: 12,
    gap: 8,
  },
  back: {
    width: 48,
    height: 48,
    alignItems: 'center',
    justifyContent: 'center',
  },
  backText: {color: colors.gold, fontSize: 34, lineHeight: 36, transform: [{rotate: '-90deg'}]},
  // Filled, with no outline: the quietest thing that still looks like a field.
  search: {
    flex: 1,
    minHeight: 52,
    borderRadius: radius.pill,
    backgroundColor: colors.raised,
    paddingHorizontal: 22,
    fontSize: 16,
    color: colors.text,
  },
  count: {color: colors.dim, paddingHorizontal: GUTTER, paddingVertical: 8, fontSize: 14},
  list: {paddingLeft: GUTTER, paddingRight: 16, paddingTop: 8, paddingBottom: 48},
  row: {flexDirection: 'row', alignItems: 'center'},
  rowMain: {
    flex: 1,
    minHeight: 60,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 14,
  },
  empty: {color: colors.dim, fontSize: 16, paddingVertical: 28},
  indent: {paddingLeft: 26},
  folderArrow: {marginRight: 10},
  appName: {color: colors.text, flexShrink: 1},
  blocked: {color: colors.dim},
  tag: {color: colors.gold, fontSize: 13},
  hiddenToggle: {minHeight: 60, justifyContent: 'center'},
  hiddenText: {color: colors.gold, fontSize: 15},
  more: {
    width: 48,
    height: 48,
    alignItems: 'center',
    justifyContent: 'center',
  },
});
