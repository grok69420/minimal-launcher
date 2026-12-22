import React, {useState, useEffect} from 'react';
import {Text, TextInput, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet, {SheetList, SheetRow} from './BottomSheet';

// Pick apps. Single mode: tapping an app picks it (noneLabel adds a row
// for "no app"). Multi mode: tap to tick, then Done.
export default function AppPickerSheet({
  visible,
  title,
  subtitle,
  apps,
  multi = false,
  max,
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

  return (
    <BottomSheet
      scroll={false}
      visible={visible}
      onClose={onClose}
      title={title}
      subtitle={subtitle}>
      {apps.length > 8 ? (
        <TextInput
          style={styles.search}
          placeholder="Search apps"
          placeholderTextColor="#5C5C5C"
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
            <SheetRow
              label={item.appName}
              onPress={() => (multi ? toggle(item.packageName) : onPick(item.packageName))}
              accessibilityState={multi ? {checked: on} : {selected: on}}
              right={
                on ? (
                  // Where the order matters, show it.
                  <Text style={styles.check}>
                    {max ? picked.indexOf(item.packageName) + 1 : '✓'}
                  </Text>
                ) : null
              }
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

const styles = StyleSheet.create({
  search: {
    minHeight: 48,
    borderWidth: 2,
    borderColor: '#141414',
    borderRadius: 14,
    paddingHorizontal: 16,
    fontSize: 16,
    color: '#141414',
    marginVertical: 8,
  },
  check: {color: '#141414', fontSize: 18, fontWeight: '700'},
  empty: {color: '#5C5C5C', fontSize: 15, paddingVertical: 24, textAlign: 'center'},
  done: {
    marginTop: 16,
    minHeight: 52,
    borderRadius: 999,
    backgroundColor: '#141414',
    alignItems: 'center',
    justifyContent: 'center',
  },
  doneText: {color: '#FFFFFF', fontSize: 16, fontWeight: '700'},
});
