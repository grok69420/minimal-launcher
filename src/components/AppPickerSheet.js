import React, {memo, useState, useEffect, useCallback, useRef} from 'react';
import {Text, TextInput, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet, {SheetList, SheetRow} from './BottomSheet';
import {useSheetColors, useSheetStyles} from '../utils/sheetTheme';

// memo: ticking one app redraws only the rows whose tick changes.
const PickRow = memo(function PickRow({pkg, name, on, mark, multi, onPress, checkStyle}) {
  return (
    <SheetRow
      label={name}
      onPress={() => onPress(pkg)}
      accessibilityState={multi ? {checked: on} : {selected: on}}
      right={on ? <Text style={checkStyle}>{mark}</Text> : null}
    />
  );
});

// Pick apps. Single mode: tapping an app picks it (noneLabel adds a row
// for "no app"). Multi mode: tap to tick, then Done.
export default function AppPickerSheet({
  visible,
  title,
  subtitle,
  apps,
  multi = false,
  max,
  // Closing the sheet keeps the ticks, like Done.
  saveOnClose = false,
  selected = [],
  noneLabel,
  onPick,
  onClose,
}) {
  const styles = useSheetStyles(makeStyles);
  const colors = useSheetColors();
  const [query, setQuery] = useState('');
  const [picked, setPicked] = useState(selected);
  useEffect(() => {
    if (visible) {
      // Leave out apps that were uninstalled since: they can't be shown, so
      // they could never be unticked and would still use up a place.
      setPicked(apps.length ? selected.filter(p => apps.some(a => a.packageName === p)) : selected);
      setQuery('');
    }
    // Reset only when the sheet opens.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [visible]);

  const q = query.trim().toLowerCase();
  const shown = q ? apps.filter(a => a.appName.toLowerCase().includes(q)) : apps;
  const full = multi && max && picked.length >= max;

  const toggle = pkg => {
    if (picked.includes(pkg)) setPicked(picked.filter(p => p !== pkg));
    else if (!full) setPicked([...picked, pkg]);
  };

  // Always the newest choice handler, in a function that never changes.
  const latestPress = useRef(null);
  useEffect(() => {
    latestPress.current = multi ? toggle : onPick;
  });
  const onRow = useCallback(pkg => latestPress.current(pkg), []);

  const close = () => {
    const changed = picked.length !== selected.length || picked.some((p, i) => p !== selected[i]);
    if (multi && saveOnClose && changed) onPick(picked);
    else onClose();
  };

  return (
    <BottomSheet
      scroll={false}
      visible={visible}
      onClose={close}
      title={title}
      subtitle={subtitle}>
      {apps.length > 8 ? (
        <TextInput
          style={styles.search}
          placeholder="Search apps"
          placeholderTextColor={colors.dim}
          accessibilityLabel="Search apps"
          value={query}
          onChangeText={setQuery}
          autoCorrect={false}
          autoCapitalize="none"
        />
      ) : null}
      {noneLabel && !multi ? (
        <SheetRow
          label={noneLabel}
          onPress={() => onPick(null)}
          right={selected.length === 0 ? <Text style={styles.check}>✓</Text> : null}
        />
      ) : null}
      <SheetList
        data={shown}
        keyExtractor={a => a.packageName}
        ListEmptyComponent={
          <Text style={styles.empty}>
            {q ? `No apps match “${query.trim()}”` : 'No apps to show'}
          </Text>
        }
        renderItem={({item}) => {
          const on = multi
            ? picked.includes(item.packageName)
            : selected.includes(item.packageName);
          return (
            <PickRow
              pkg={item.packageName}
              name={item.appName}
              on={on}
              // Where the order matters, show it.
              mark={max ? picked.indexOf(item.packageName) + 1 : '✓'}
              multi={multi}
              onPress={onRow}
              checkStyle={styles.check}
            />
          );
        }}
      />
      {multi ? (
        <PressScale onPress={() => onPick(picked)} accessibilityRole="button" style={styles.done}>
          <Text style={styles.doneText}>Done{max ? `  ·  ${picked.length} of ${max}` : ''}</Text>
        </PressScale>
      ) : null}
    </BottomSheet>
  );
}

const makeStyles = c => StyleSheet.create({
  search: {
    minHeight: 48,
    borderWidth: 2,
    borderColor: c.ink,
    borderRadius: 14,
    paddingHorizontal: 16,
    fontSize: 16,
    color: c.ink,
    marginVertical: 8,
  },
  check: {color: c.ink, fontSize: 18, fontWeight: '700'},
  empty: {color: c.dim, fontSize: 15, paddingVertical: 24, textAlign: 'center'},
  done: {
    marginTop: 16,
    minHeight: 52,
    borderRadius: 999,
    backgroundColor: c.ink,
    alignItems: 'center',
    justifyContent: 'center',
  },
  doneText: {color: c.paper, fontSize: 16, fontWeight: '700'},
});
