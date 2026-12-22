import React from 'react';
import {Text, StyleSheet} from 'react-native';
import BottomSheet, {SheetRow} from './BottomSheet';
import {useSheetStyles} from '../utils/sheetTheme';

// Pick one value from a short list.
export default function ChoiceSheet({visible, title, subtitle, options, value, onPick, onClose}) {
  const styles = useSheetStyles(makeStyles);
  return (
    <BottomSheet visible={visible} onClose={onClose} title={title} subtitle={subtitle}>
      {options.map(o => (
        <SheetRow
          key={String(o.value)}
          label={o.label}
          onPress={() => onPick(o.value)}
          accessibilityState={{selected: o.value === value}}
          right={o.value === value ? <Text style={styles.check}>✓</Text> : null}
        />
      ))}
    </BottomSheet>
  );
}

const makeStyles = c => StyleSheet.create({
  check: {color: c.ink, fontSize: 18, fontWeight: '700'},
});
