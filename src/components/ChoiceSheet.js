import React from 'react';
import {Text, StyleSheet} from 'react-native';
import BottomSheet, {SheetRow} from './BottomSheet';
import {colors} from '../theme';

// Pick one value from a short list.
export default function ChoiceSheet({visible, title, subtitle, options, value, onPick, onClose}) {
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

const styles = StyleSheet.create({
  check: {color: colors.gold, fontSize: 18},
});
