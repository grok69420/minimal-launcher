import React from 'react';
import {View, Text, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet, {SheetRow} from './BottomSheet';
import {MODES, MODE_ORDER, DEFAULT_SCHEDULE, clockParts, formatScheduleTime} from '../utils/modes';

export const TIMER_LENGTHS = [25, 50];

export default function ModeSheet({
  visible,
  current,
  scheduled,
  onPick,
  onClose,
  focusUntil = 0,
  onStartTimer,
  onStopTimer,
  preferredMinutes = 25,
  today = DEFAULT_SCHEDULE[new Date().getDay()],
}) {
  const lengths = preferredMinutes === 50 ? [50, 25] : TIMER_LENGTHS;
  const running = focusUntil > Date.now();
  const end = running ? clockParts(new Date(focusUntil)) : null;
  return (
    <BottomSheet
      visible={visible}
      onClose={onClose}
      title="Focus mode"
      subtitle={
        running
          ? 'Focus stays on until the timer ends.'
          : 'Each mode has its own colour. Modes follow the schedule unless you pick one.'
      }>
      <View style={styles.list}>
        {MODE_ORDER.map(key => {
          const m = MODES[key];
          const selected = key === current;
          const slot = today[key];
          return (
            <PressScale
              key={key}
              onPress={() => onPick(key)}
              // The timer keeps Focus on, so a pick would do nothing.
              disabled={running}
              accessibilityRole="button"
              accessibilityState={{selected, disabled: running}}
              style={[styles.option, selected && styles.optionOn, running && !selected && styles.off]}>
              <View style={[styles.swatch, {backgroundColor: m.bg}]} />
              <View style={styles.text}>
                <Text style={styles.name}>
                  {m.name}
                  {key === scheduled ? '  ·  now by schedule' : ''}
                </Text>
                <Text style={styles.schedule}>
                  {slot
                    ? `${formatScheduleTime(slot[0])}–${formatScheduleTime(slot[1])}${slot[0] > slot[1] ? ' next day' : ''}`
                    : key === 'free' ? 'Outside scheduled hours' : 'No start scheduled today'}
                </Text>

              </View>
            </PressScale>
          );
        })}
      </View>
      {onStartTimer ? (
        <View style={styles.timer}>
          <Text style={styles.timerTitle}>Focus timer</Text>
          <Text style={styles.schedule}>
            {running
              ? `Focus mode and blocking stay on until ${end.hh}:${end.mm}.`
              : 'Turns on focus mode and blocking, then tells you to take a break.'}
          </Text>
          {running ? (
            <SheetRow label="Stop the timer early" onPress={onStopTimer} />
          ) : (
            lengths.map(m => (
              <SheetRow
                key={m}
                label={`Focus for ${m} minutes`}
                onPress={() => onStartTimer(m)}
                right={m === preferredMinutes ? <Text style={styles.schedule}>Preferred</Text> : null}
              />
            ))
          )}
        </View>
      ) : null}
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
  off: {borderStyle: 'dashed'},
  optionOn: {borderColor: '#141414'},
  swatch: {width: 36, height: 36, borderRadius: 10, marginRight: 14},
  text: {flex: 1},
  name: {color: '#141414', fontSize: 17, fontWeight: '600'},
  schedule: {color: '#5C5C5C', fontSize: 13, marginTop: 2},
  timer: {marginTop: 20},
  timerTitle: {color: '#141414', fontSize: 17, fontWeight: '700'},
});
