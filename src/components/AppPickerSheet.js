import React, {memo, useState, useEffect, useCallback, useRef} from 'react';
import {Text, TextInput, StyleSheet} from 'react-native';
import Icon from './Icon';
import PressScale from './PressScale';
import BottomSheet, {SheetList, SheetRow} from './BottomSheet';
import {button, buttonText, colors, field} from '../theme';

// memo: ticking one app redraws only the rows whose tick changes.
const PickRow = memo(function PickRow({pkg, name, on, mark, multi, onPress}) {
  return (
    <SheetRow
      label={name}
      onPress={() => onPress(pkg)}
      accessibilityState={multi ? {checked: on} : {selected: on}}
      right={on ? mark ? <Text style={styles.order}>{mark}</Text> : <Icon name="check" /> : null}
    />
  );
});

// Pick apps. Single mode: tapping an app picks it (noneLabel adds a row
// for "no app"). Multi mode: tap to tick, then Save apps.
export default function AppPickerSheet({
  visible,
  title,
  subtitle,
  apps,
  multi = false,
  max,
  // Closing the sheet keeps the ticks, like Save apps.
  saveOnClose = false,
  selected = [],
  noneLabel,
  onPick,
  onClose,
}) {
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
          right={selected.length === 0 ? <Icon name="check" /> : null}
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
              mark={max ? picked.indexOf(item.packageName) + 1 : 0}
              multi={multi}
              onPress={onRow}
            />
          );
        }}
      />
      {multi ? (
        <PressScale onPress={() => onPick(picked)} accessibilityRole="button" style={styles.done}>
          <Text style={styles.doneText}>Save apps{max ? ` (${picked.length} of ${max})` : ''}</Text>
        </PressScale>
      ) : null}
    </BottomSheet>
  );
}

const styles = StyleSheet.create({
  search: {...field, marginTop: 12, marginBottom: 8},
  order: {color: colors.gold, fontSize: 18},
  empty: {color: colors.dim, fontSize: 15, paddingVertical: 32, textAlign: 'center'},
  done: {...button, marginTop: 20},
  doneText: buttonText,
});
