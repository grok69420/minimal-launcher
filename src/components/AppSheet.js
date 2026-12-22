import React, {useState, useEffect, useRef} from 'react';
import {View, Text, TextInput, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet, {SheetRow, Toggle} from './BottomSheet';
import {getShortcuts, startShortcut} from '../utils/nativeApi';
import {reportTo} from '../utils/report';
import {duration} from '../utils/usage';
import {RULES, RULE_ORDER, BLOCK_FOR, ruleLabel, nextStep, minutesLeft} from '../utils/rules';
import {useSheetColors, useSheetStyles} from '../utils/sheetTheme';

// Per-app actions: open, shortcuts, rename, hide, block.
export default function AppSheet({
  app: current,
  blocked,
  hidden = false,
  customName,
  onOpen,
  onToggleBlock,
  onRename,
  onToggleHide,
  rule,
  onRuleChange,
  tempUntil = 0,
  // Name of the current mode, if only that mode blocks the app.
  modeName = null,
  usedToday = 0,
  onBlockFor,
  onClearTemp,
  folders,
  folderId = null,
  onMoveToFolder,
  onNewFolder,
  onClose,
}) {
  const styles = useSheetStyles(makeStyles);
  const colors = useSheetColors();
  // Stays mounted while the sheet slides away.
  const last = useRef(null);
  if (current) last.current = current;
  const app = last.current;
  const [pickFolder, setPickFolder] = useState(false);
  const [naming, setNaming] = useState(false);
  const [newFolder, setNewFolder] = useState('');
  const [pickTime, setPickTime] = useState(false);
  const [shortcuts, setShortcuts] = useState([]);
  const [renaming, setRenaming] = useState(false);
  const [name, setName] = useState('');
  const pkg = current ? current.packageName : null;

  useEffect(() => {
    setRenaming(false);
    setPickTime(false);
    setPickFolder(false);
    setNewFolder('');
    setNaming(false);
    setShortcuts([]);
    if (!pkg || blocked || typeof getShortcuts !== 'function') return;
    let live = true;
    getShortcuts(pkg)
      .then(list => live && setShortcuts(list || []))
      .catch(reportTo('sheet.shortcuts'));
    return () => {
      live = false;
    };
  }, [pkg, blocked]);

  if (!app) return null;
  const used = usedToday >= 60000 ? ` Used for ${duration(usedToday)} today.` : '';

  const startRename = () => {
    setName(app.appName);
    setRenaming(true);
  };
  const saveName = value => {
    onRename && onRename(value.trim());
    setRenaming(false);
  };

  // Typing gets a tall sheet of its own, so the keyboard can't cover the field.
  if (renaming || naming) {
    return (
      <BottomSheet
        tall
        visible={!!current}
        onClose={onClose}
        title={renaming ? 'Rename' : 'New folder'}
        subtitle={app.appName}>
        {renaming ? (
          <View style={styles.renameRow}>
            <TextInput
              style={styles.input}
              value={name}
              onChangeText={setName}
              autoFocus
              accessibilityLabel="New name"
              returnKeyType="done"
              onSubmitEditing={() => saveName(name)}
            />
            <PressScale
              onPress={() => saveName(name)}
              accessibilityRole="button"
              style={styles.save}>
              <Text style={styles.saveText}>Save</Text>
            </PressScale>
          </View>
        ) : (
          <View style={styles.renameRow}>
            <TextInput
              style={styles.input}
              value={newFolder}
              onChangeText={setNewFolder}
              autoFocus
              placeholder="New folder name"
              placeholderTextColor={colors.dim}
              accessibilityLabel="New folder name"
              returnKeyType="done"
              onSubmitEditing={() => newFolder.trim() && onNewFolder(newFolder)}
            />
            <PressScale
              onPress={() => newFolder.trim() && onNewFolder(newFolder)}
              accessibilityRole="button"
              style={styles.save}>
              <Text style={styles.saveText}>Add</Text>
            </PressScale>
          </View>
        )}
      </BottomSheet>
    );
  }

  return (
    <BottomSheet
      visible={!!current}
      onClose={onClose}
      title={app.appName}
      subtitle={
        blocked
          ? `Blocked. Opening it shows the block screen.${used}`
          : tempUntil
          ? `Blocked for ${minutesLeft(tempUntil)} more min.${used}`
          : modeName
          ? `Blocked while ${modeName} is on. Change that in the blocklist.${used}`
          : `Not blocked.${used}`
      }>
      {!blocked && !tempUntil && !modeName ? <SheetRow label="Open" onPress={onOpen} /> : null}
      {shortcuts.map(s => (
        <SheetRow
          key={s.id}
          label={`  ${s.label}`}
          onPress={() => {
            onClose();
            startShortcut(pkg, s.id).catch(reportTo('sheet.shortcut'));
          }}
        />
      ))}
      <SheetRow
        label="Block this app"
        onPress={onToggleBlock}
        accessibilityState={{checked: blocked}}
        right={<Toggle on={blocked} />}
      />
      {tempUntil && onClearTemp ? <SheetRow label="Unblock now" onPress={onClearTemp} /> : null}
      {!blocked && onBlockFor ? (
        <SheetRow
          label={tempUntil ? 'Block for longer' : 'Block for a while'}
          onPress={() => setPickTime(v => !v)}
          accessibilityState={{expanded: pickTime}}
          right={<Text style={styles.value}>{pickTime ? '−' : '+'}</Text>}
        />
      ) : null}
      {pickTime
        ? BLOCK_FOR.map(o => (
            <SheetRow
              key={o.minutes}
              label={`    ${o.label}`}
              onPress={() => {
                setPickTime(false);
                onBlockFor(o.minutes);
              }}
            />
          ))
        : null}
      {onRuleChange && !blocked
        ? RULE_ORDER.map(key => {
            const value = (rule && rule[key]) || 0;
            return (
              <SheetRow
                key={key}
                label={RULES[key].label}
                onPress={() => onRuleChange(key, nextStep(key, value))}
                right={<Text style={styles.value}>{ruleLabel(key, value)}</Text>}
              />
            );
          })
        : null}
      {onRename ? <SheetRow label="Rename" onPress={startRename} /> : null}
      {onRename && customName ? (
        <SheetRow label="Use the original name" onPress={() => saveName('')} />
      ) : null}
      {onMoveToFolder ? (
        <SheetRow
          label="Folder"
          onPress={() => setPickFolder(v => !v)}
          accessibilityState={{expanded: pickFolder}}
          right={
            <Text style={styles.value}>
              {(folders.find(f => f.id === folderId) || {name: 'None'}).name}
            </Text>
          }
        />
      ) : null}
      {pickFolder ? (
        <>
          {folderId ? (
            <SheetRow label="    Take out of the folder" onPress={() => onMoveToFolder(null)} />
          ) : null}
          {folders
            .filter(f => f.id !== folderId)
            .map(f => (
              <SheetRow
                key={f.id}
                label={`    Move to ${f.name}`}
                onPress={() => onMoveToFolder(f.id)}
              />
            ))}
          <SheetRow label="    New folder" onPress={() => setNaming(true)} />
        </>
      ) : null}
      {onToggleHide ? (
        <SheetRow
          label="Hide from the app list"
          onPress={onToggleHide}
          accessibilityState={{checked: hidden}}
          right={<Toggle on={hidden} />}
        />
      ) : null}
    </BottomSheet>
  );
}

const makeStyles = c => StyleSheet.create({
  value: {color: c.ink, fontSize: 15, fontWeight: '700'},
  renameRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
    paddingVertical: 8,
  },
  input: {
    flex: 1,
    minHeight: 48,
    borderWidth: 2,
    borderColor: c.ink,
    borderRadius: 14,
    paddingHorizontal: 14,
    fontSize: 16,
    color: c.ink,
  },
  save: {
    minHeight: 48,
    paddingHorizontal: 18,
    borderRadius: 14,
    backgroundColor: c.ink,
    justifyContent: 'center',
  },
  saveText: {color: c.paper, fontSize: 15, fontWeight: '700'},
});
