import React, {useState, useEffect} from 'react';
import {View, Text, TextInput, Pressable, StyleSheet} from 'react-native';
import BottomSheet, {SheetRow, Toggle} from './BottomSheet';
import {getShortcuts, startShortcut} from '../utils/nativeApi';
import {reportTo} from '../utils/report';
import {RULES, RULE_ORDER, BLOCK_FOR, ruleLabel, nextStep, minutesLeft} from '../utils/rules';

// Per-app actions: open, shortcuts, rename, hide, block.
export default function AppSheet({
  app,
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
  onBlockFor,
  onClearTemp,
  onClose,
}) {
  const [pickTime, setPickTime] = useState(false);
  const [shortcuts, setShortcuts] = useState([]);
  const [renaming, setRenaming] = useState(false);
  const [name, setName] = useState('');
  const pkg = app ? app.packageName : null;

  useEffect(() => {
    setRenaming(false);
    setPickTime(false);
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

  const startRename = () => {
    setName(app.appName);
    setRenaming(true);
  };
  const saveName = value => {
    onRename && onRename(value.trim());
    setRenaming(false);
  };

  return (
    <BottomSheet
      scroll
      visible={!!app}
      onClose={onClose}
      title={app.appName}
      subtitle={
        blocked
          ? 'Blocked. Opening it shows the block screen.'
          : tempUntil
          ? `Blocked for ${minutesLeft(tempUntil)} more min`
          : 'Not blocked'
      }>
      {!blocked && !tempUntil ? <SheetRow label="Open" onPress={onOpen} /> : null}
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
      {onRename ? (
        renaming ? (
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
            <Pressable
              onPress={() => saveName(name)}
              accessibilityRole="button"
              style={styles.save}>
              <Text style={styles.saveText}>Save</Text>
            </Pressable>
          </View>
        ) : (
          <SheetRow label="Rename" onPress={startRename} />
        )
      ) : null}
      {onRename && customName ? (
        <SheetRow label="Use the original name" onPress={() => saveName('')} />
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
  value: {color: '#141414', fontSize: 15, fontWeight: '700'},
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
    borderColor: '#141414',
    borderRadius: 14,
    paddingHorizontal: 14,
    fontSize: 16,
    color: '#141414',
  },
  save: {
    minHeight: 48,
    paddingHorizontal: 18,
    borderRadius: 14,
    backgroundColor: '#141414',
    justifyContent: 'center',
  },
  saveText: {color: '#FFFFFF', fontSize: 15, fontWeight: '700'},
});
