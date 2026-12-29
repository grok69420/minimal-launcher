import React, {useState, useEffect, useRef} from 'react';
import {View, Text, TextInput, StyleSheet} from 'react-native';
import Icon from './Icon';
import PressScale from './PressScale';
import BottomSheet, {SheetRow} from './BottomSheet';
import Toggle from './Toggle';
import {getShortcuts, startShortcut} from '../utils/nativeApi';
import {reportTo} from '../utils/report';
import {duration} from '../utils/usage';
import {RULES, RULE_ORDER, BLOCK_FOR, ruleLabel, nextStep, minutesLeft} from '../utils/rules';
import {button, buttonText, colors, field} from '../theme';

// Per-app actions: open, shortcuts, rename, hide, block.
export default function AppSheet({
  app: current,
  blocked,
  // Blocking is switched off for now, so blocked apps open too.
  paused = false,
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
  // Stays mounted while the sheet slides away.
  const last = useRef(null);
  if (current) last.current = current;
  const app = last.current;
  const [pickFolder, setPickFolder] = useState(false);
  const [naming, setNaming] = useState(false);
  const [newFolder, setNewFolder] = useState('');
  const [pickTime, setPickTime] = useState(false);
  const [pickLimit, setPickLimit] = useState(false);
  const [shortcuts, setShortcuts] = useState([]);
  const [renaming, setRenaming] = useState(false);
  const [name, setName] = useState('');
  const pkg = current ? current.packageName : null;
  // Android would open a shortcut in the personal copy of a work app.
  const noShortcuts = blocked || (!!current && !!current.work);

  useEffect(() => {
    setRenaming(false);
    setPickTime(false);
    setPickLimit(false);
    setPickFolder(false);
    setNewFolder('');
    setNaming(false);
    setShortcuts([]);
    if (!pkg || noShortcuts || typeof getShortcuts !== 'function') return;
    let live = true;
    getShortcuts(pkg)
      .then(list => live && setShortcuts(list || []))
      .catch(reportTo('sheet.shortcuts'));
    return () => {
      live = false;
    };
  }, [pkg, noShortcuts]);

  if (!app) return null;
  const used = usedToday >= 60000 ? ` Used for ${duration(usedToday)} today.` : '';

  const limit = (rule && rule.daily) || 0;
  const limitReached = limit > 0 && usedToday >= limit * 60000;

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
              <Text style={styles.saveText}>Save name</Text>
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
              <Text style={styles.saveText}>Add folder</Text>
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
        paused && (blocked || tempUntil || modeName)
          ? `On your blocklist, but blocking is paused.${used}`
          : blocked
          ? `Blocked. Opening it shows the block screen.${used}`
          : tempUntil
          ? `Blocked for ${minutesLeft(tempUntil)} more min.${used}`
          : modeName
          ? `Blocked while ${modeName} is on. Change that in the blocklist.${used}`
          : limitReached
          ? `Daily limit used up. It starts over at midnight.${used}`
          : `Not blocked.${used}`
      }>
      {paused || (!blocked && !tempUntil && !modeName) ? <SheetRow label="Open" onPress={onOpen} /> : null}
      {shortcuts.map(s => (
        <SheetRow
          key={s.id}
          indent
          label={s.label}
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
          right={<Icon name={pickTime ? 'down' : 'right'} />}
        />
      ) : null}
      {pickTime
        ? BLOCK_FOR.map(o => (
            <SheetRow
              key={o.minutes}
              indent
              label={o.label}
              onPress={() => {
                setPickTime(false);
                onBlockFor(o.minutes);
              }}
            />
          ))
        : null}
      {onRuleChange && !blocked ? (
        <SheetRow
          label={RULES.daily.label}
          onPress={() => setPickLimit(v => !v)}
          accessibilityState={{expanded: pickLimit}}
          right={<Text style={styles.value}>{ruleLabel('daily', limit)}</Text>}
        />
      ) : null}
      {pickLimit && onRuleChange && !blocked
        ? RULES.daily.steps.map(minutes => (
            <SheetRow
              key={minutes}
              indent
              label={ruleLabel('daily', minutes)}
              onPress={() => {
                setPickLimit(false);
                onRuleChange('daily', minutes);
              }}
              accessibilityState={{selected: minutes === limit}}
              right={minutes === limit ? <Icon name="check" /> : null}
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
            <SheetRow indent label="Take out of the folder" onPress={() => onMoveToFolder(null)} />
          ) : null}
          {folders
            .filter(f => f.id !== folderId)
            .map(f => (
              <SheetRow
                key={f.id}
                indent
                label={`Move to ${f.name}`}
                onPress={() => onMoveToFolder(f.id)}
              />
            ))}
          <SheetRow indent label="New folder" onPress={() => setNaming(true)} />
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

const styles = StyleSheet.create({
  value: {color: colors.gold, fontSize: 15},
  renameRow: {flexDirection: 'row', alignItems: 'center', gap: 12, paddingVertical: 12},
  input: {...field, flex: 1},
  save: {...button, paddingHorizontal: 24},
  saveText: buttonText,
});
