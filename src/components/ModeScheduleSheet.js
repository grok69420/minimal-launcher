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
import {useSheetStyles} from '../utils/sheetTheme';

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
  const styles = useSheetStyles(makeStyles);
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
      subtitle="Set start and end times for each day. An earlier end time means the next day. If modes overlap, Sleep takes priority, then Evening, then Focus.">
      <View style={styles.days}>
        {WEEKDAYS.map((name, index) => (
          <PressScale
            key={name}
            hitSlop={{left: 3, right: 3}}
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

const makeStyles = c => StyleSheet.create({
  days: {flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginVertical: 12},
  day: {minWidth: 44, minHeight: 48, alignItems: 'center', justifyContent: 'center', borderRadius: 12},
  selectedDay: {backgroundColor: c.ink},
  selectedDayText: {color: c.paper},
  dayText: {color: c.ink, fontWeight: '700'},
  slot: {marginBottom: 6},
  text: {color: c.ink},
  times: {flexDirection: 'row', gap: 10, paddingVertical: 8},
  time: {
    flex: 1,
    minHeight: 56,
    justifyContent: 'center',
    borderWidth: 2,
    borderColor: c.ink,
    borderRadius: 14,
    paddingHorizontal: 14,
    paddingVertical: 6,
  },
  timeLabel: {color: c.dim, fontSize: 12, fontWeight: '700'},
  timeText: {color: c.ink, fontSize: 18, fontWeight: '700'},
  save: {
    marginTop: 16,
    minHeight: 52,
    borderRadius: 999,
    backgroundColor: c.ink,
    alignItems: 'center',
    justifyContent: 'center',
  },
  saveText: {color: c.paper, fontSize: 16, fontWeight: '700'},
  error: {color: c.error, marginVertical: 8},
});
