import React from 'react';
import {View, Text, Pressable, StyleSheet} from 'react-native';
import BottomSheet from './BottomSheet';
import {MODES, MODE_ORDER} from '../utils/modes';

export default function ModeSheet({visible, current, scheduled, onPick, onClose}) {
  return (
    <BottomSheet
      visible={visible}
      onClose={onClose}
      title="Focus mode"
      subtitle="Each mode has its own colour. Modes follow the schedule unless you pick one.">
      <View style={styles.list}>
        {MODE_ORDER.map(key => {
          const m = MODES[key];
          const selected = key === current;
          return (
            <Pressable
              key={key}
              onPress={() => onPick(key)}
              accessibilityRole="button"
              accessibilityState={{selected}}
              style={[styles.option, selected && styles.optionOn]}>
              <View style={[styles.swatch, {backgroundColor: m.bg}]} />
              <View style={styles.text}>
                <Text style={styles.name}>
                  {m.name}
                  {key === scheduled ? '  ·  now by schedule' : ''}
                </Text>
                <Text style={styles.schedule}>{m.schedule}</Text>
              </View>
            </Pressable>
          );
        })}
      </View>
    </BottomSheet>
  );
}

const styles = StyleSheet.create({
  list: {marginTop: 12, gap: 10},
  option: {
    minHeight: 64,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 16,
    borderRadius: 16,
    borderWidth: 2,
    borderColor: '#E6E6E6',
  },
  optionOn: {borderColor: '#141414'},
  swatch: {width: 36, height: 36, borderRadius: 10, marginRight: 14},
  text: {flex: 1},
  name: {color: '#141414', fontSize: 17, fontWeight: '600'},
  schedule: {color: '#5C5C5C', fontSize: 13, marginTop: 2},
});
