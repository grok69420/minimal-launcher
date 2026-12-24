import React from 'react';
import {View, Text, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet, {SheetRow} from './BottomSheet';
import {MODES, MODE_ORDER, DEFAULT_SCHEDULE, timeOfDay, timeText} from '../utils/modes';
import {colors, TITLE_FONT} from '../theme';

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
  h12 = false,
  today = DEFAULT_SCHEDULE[new Date().getDay()],
}) {
  const lengths = preferredMinutes === 50 ? [50, 25] : TIMER_LENGTHS;
  const running = focusUntil > Date.now();
  const end = running ? timeOfDay(new Date(focusUntil), h12) : null;
  return (
    <BottomSheet
      visible={visible}
      onClose={onClose}
      title="Focus mode"
      subtitle={
        running
          ? 'Focus stays on until the timer ends.'
          : 'A mode you pick lasts until the schedule next changes.'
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
              style={[styles.option, running && !selected && styles.off]}>
              <View style={styles.text}>
                <Text style={[styles.name, selected && styles.nameOn]}>
                  {m.name}
                  {key === scheduled ? '  ·  now by schedule' : ''}
                </Text>
                <Text style={styles.schedule}>
                  {slot
                    ? `${timeText(slot[0], h12)}–${timeText(slot[1], h12)}${slot[0] > slot[1] ? ' next day' : ''}`
                    : key === 'free' ? 'Outside scheduled hours' : 'No start scheduled today'}
                </Text>
              </View>
              {selected ? <Text style={styles.check}>✓</Text> : null}
            </PressScale>
          );
        })}
      </View>
      {onStartTimer ? (
        <View style={styles.timer}>
          <Text style={styles.timerTitle} accessibilityRole="header">Focus timer</Text>
          <Text style={styles.schedule}>
            {running
              ? `Focus mode and blocking stay on until ${end}.`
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
  list: {marginTop: 12},
  option: {
    minHeight: 68,
    flexDirection: 'row',
    alignItems: 'center',
    paddingVertical: 8,
  },
  // The timer keeps Focus on: the other modes can't be picked.
  off: {opacity: 0.5},
  text: {flex: 1},
  name: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 22},
  nameOn: {color: colors.gold},
  schedule: {color: colors.dim, fontSize: 14, lineHeight: 20, marginTop: 2},
  check: {color: colors.gold, fontSize: 18},
  timer: {marginTop: 28},
  timerTitle: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 22, marginBottom: 4},
});
