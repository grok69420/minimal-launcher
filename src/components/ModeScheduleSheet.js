import React, {useState} from 'react';
import {View, Text, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import {pickTime} from '../utils/nativeApi';
import {reportTo} from '../utils/report';
import BottomSheet, {SheetRow} from './BottomSheet';
import {
  DEFAULT_SCHEDULE,
  MODES,
  SCHEDULE_MODES,
  WEEKDAYS,
  formatScheduleTime,
  parseScheduleTime,
  timeText,
} from '../utils/modes';
import {button, buttonText, colors, radius} from '../theme';

function editableDay(schedule, day) {
  return Object.fromEntries(SCHEDULE_MODES.map(key => {
    const slot = schedule[day][key];
    return [key, {
      enabled: !!slot,
      start: slot ? formatScheduleTime(slot[0]) : '',
      end: slot ? formatScheduleTime(slot[1]) : '',
    }];
  }));
}

export default function ModeScheduleSheet({schedule, onSave, onClose, h12 = false}) {
  const [day, setDay] = useState(() => new Date().getDay());
  const [draft, setDraft] = useState(() => schedule.map((_, index) => editableDay(schedule, index)));
  const [error, setError] = useState(null);
  const [saving, setSaving] = useState(false);

  const shownTime = text => (text ? timeText(parseScheduleTime(text), h12) : '');

  const update = (key, patch) => {
    setError(null);
    setDraft(previous => previous.map((value, index) =>
      index === day ? {...value, [key]: {...value[key], ...patch}} : value,
    ));
  };

  const save = async () => {
    if (saving) return;
    const result = [];
    for (const [index, slots] of draft.entries()) {
      const dayResult = {};
      for (const key of SCHEDULE_MODES) {
        const slot = slots[key];
        const start = parseScheduleTime(slot.start);
        const end = parseScheduleTime(slot.end);
        if (slot.enabled && (start === null || end === null || start === end)) {
          setDay(index);
          setError(`Choose different start and end times for ${MODES[key].name}.`);
          return;
        }
        dayResult[key] = slot.enabled ? [start, end] : null;
      }
      result.push(dayResult);
    }
    setSaving(true);
    try {
      await onSave(result);
    } finally {
      setSaving(false);
    }
  };

  return (
    <BottomSheet
      visible
      onClose={onClose}
      title="Mode schedule"
      subtitle="An end time before the start means the next day. Where modes overlap, Sleep wins, then Evening.">
      <View style={styles.days}>
        {WEEKDAYS.map((name, index) => (
          <PressScale
            key={name}
            style={[styles.day, index === day && styles.selectedDay]}
            accessibilityRole="button"
            accessibilityLabel={name}
            accessibilityState={{selected: index === day}}
            onPress={() => { setDay(index); setError(null); }}>
            <Text
              style={[styles.dayText, index === day && styles.selectedDayText]}
              maxFontSizeMultiplier={1.2}>
              {name.slice(0, 3)}
            </Text>
          </PressScale>
        ))}
      </View>
      {SCHEDULE_MODES.map(key => {
        const slot = draft[day][key];
        const name = MODES[key].name;
        return (
          <View key={key} style={styles.slot}>
            <SheetRow
              label={name}
              accessibilityState={{checked: slot.enabled}}
              right={<Text style={styles.text}>{slot.enabled ? 'On' : 'Off'}</Text>}
              onPress={() => update(key, {enabled: !slot.enabled})}
            />
            {slot.enabled ? (
              <View style={styles.times}>
                {['start', 'end'].map(field => (
                  <PressScale
                    key={field}
                    style={styles.time}
                    accessibilityRole="button"
                    accessibilityLabel={`${name} ${field} time: ${shownTime(slot[field]) || 'not set'}`}
                    onPress={() =>
                      pickTime(parseScheduleTime(slot[field]) ?? 0, h12)
                        .then(
                          minute =>
                            minute >= 0 && update(key, {[field]: formatScheduleTime(minute)}),
                        )
                        .catch(reportTo('schedule.time'))
                    }>
                    <Text style={styles.timeLabel}>{field === 'start' ? 'Starts' : 'Ends'}</Text>
                    <Text style={styles.timeText}>{shownTime(slot[field]) || 'Set time'}</Text>
                  </PressScale>
                ))}
              </View>
            ) : null}
          </View>
        );
      })}
      {error ? <Text style={styles.error} accessibilityLiveRegion="polite">{error}</Text> : null}
      <SheetRow label="Reset this day to defaults" onPress={() => {
        setError(null);
        setDraft(previous => previous.map((value, index) =>
          index === day ? editableDay(DEFAULT_SCHEDULE, day) : value,
        ));
      }} />
      <PressScale onPress={save} disabled={saving} accessibilityRole="button" style={styles.save}>
        <Text style={styles.saveText}>{saving ? 'Saving schedule…' : 'Save schedule'}</Text>
      </PressScale>
    </BottomSheet>
  );
}

const styles = StyleSheet.create({
  days: {flexDirection: 'row', marginVertical: 20, marginHorizontal: -6},
  day: {flex: 1, minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: radius.pill},
  selectedDay: {backgroundColor: colors.gold},
  selectedDayText: {color: colors.onGold},
  dayText: {color: colors.text, fontSize: 14},
  slot: {marginBottom: 8},
  text: {color: colors.gold, fontSize: 15},
  times: {flexDirection: 'row', gap: 12, paddingBottom: 12},
  time: {
    flex: 1,
    minHeight: 64,
    justifyContent: 'center',
    borderRadius: radius.md,
    backgroundColor: colors.bg,
    paddingHorizontal: 18,
    paddingVertical: 8,
  },
  timeLabel: {color: colors.dim, fontSize: 13},
  timeText: {color: colors.text, fontSize: 18, marginTop: 2},
  save: {...button, marginTop: 20},
  saveText: buttonText,
  error: {color: colors.error, marginVertical: 8},
});
