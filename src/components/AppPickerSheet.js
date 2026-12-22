import React, {useState, useEffect} from 'react';
import {Text, TextInput, FlatList, StyleSheet, useWindowDimensions} from 'react-native';
import PressScale from './PressScale';
import BottomSheet, {SheetRow} from './BottomSheet';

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
  const {height} = useWindowDimensions();
  useEffect(() => {
    if (visible) {
      setPicked(selected);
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
    <BottomSheet visible={visible} onClose={onClose} title={title} subtitle={subtitle}>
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
      {noneLabel && !multi ? (
        <SheetRow
          label={noneLabel}
          onPress={() => onPick(null)}
          right={selected.length === 0 ? <Text style={styles.check}>✓</Text> : null}
        />
      ) : null}
      <FlatList
        style={{maxHeight: height * 0.45}}
        data={shown}
        keyExtractor={a => a.packageName}
        keyboardShouldPersistTaps="handled"
        renderItem={({item}) => {
          const on = multi
            ? picked.includes(item.packageName)
            : selected.includes(item.packageName);
          return (
            <SheetRow
              label={item.appName}
              onPress={() => (multi ? toggle(item.packageName) : onPick(item.packageName))}
              accessibilityState={multi ? {checked: on} : {selected: on}}
              right={on ? <Text style={styles.check}>✓</Text> : null}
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
