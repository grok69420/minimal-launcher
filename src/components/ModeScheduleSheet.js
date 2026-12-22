import React, {useState} from 'react';
import {View, Text, TextInput, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet, {SheetRow} from './BottomSheet';
import {
  DEFAULT_SCHEDULE,
  MODES,
  SCHEDULE_MODES,
  WEEKDAYS,
  formatScheduleTime,
  parseScheduleTime,
} from '../utils/modes';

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

export default function ModeScheduleSheet({schedule, onSave, onClose}) {
  const [day, setDay] = useState(() => new Date().getDay());
  const [draft, setDraft] = useState(() => schedule.map((_, index) => editableDay(schedule, index)));
  const [error, setError] = useState(null);
  const [saving, setSaving] = useState(false);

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
          setError(`Enter different start and end times for ${MODES[key].name} in 24-hour format.`);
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
      subtitle="Set start and end times for each day. An earlier end time means the next day. If modes overlap, Sleep takes priority, then Evening, then Focus.">
      <View style={styles.days}>
        {WEEKDAYS.map((name, index) => (
          <PressScale
            key={name}
            style={[styles.day, index === day && styles.selectedDay]}
            accessibilityRole="button"
            accessibilityLabel={name}
            accessibilityState={{selected: index === day}}
            onPress={() => { setDay(index); setError(null); }}>
            <Text style={[styles.dayText, index === day && styles.selectedDayText]}>{name.slice(0, 3)}</Text>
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
                  <TextInput
                    key={field}
                    style={styles.input}
                    accessibilityLabel={`${name} ${field} time`}
                    placeholder={field === 'start' ? 'Start HHMM' : 'End HHMM'}
                    placeholderTextColor="#5C5C5C"
                    keyboardType="number-pad"
                    maxLength={5}
                    value={slot[field]}
                    onChangeText={value => update(key, {[field]: value.replace(/[^\d:]/g, '')})}
                  />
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
  days: {flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginVertical: 12},
  day: {minWidth: 44, minHeight: 44, alignItems: 'center', justifyContent: 'center', borderRadius: 12},
  selectedDay: {backgroundColor: '#141414'},
  selectedDayText: {color: '#FFFFFF'},
  dayText: {color: '#141414', fontWeight: '700'},
  slot: {marginBottom: 6},
  text: {color: '#141414'},
  times: {flexDirection: 'row', gap: 10, paddingVertical: 8},
  input: {flex: 1, minHeight: 48, color: '#141414', borderWidth: 1, borderColor: '#777', borderRadius: 10, paddingHorizontal: 12},
  save: {
    marginTop: 16,
    minHeight: 52,
    borderRadius: 999,
    backgroundColor: '#141414',
    alignItems: 'center',
    justifyContent: 'center',
  },
  saveText: {color: '#FFFFFF', fontSize: 16, fontWeight: '700'},
  error: {color: '#9B2118', marginVertical: 8},
});
