import {scheduledEnd, clockParts, MODES, MODE_ORDER, DEFAULT_SCHEDULE,
  normalizeSchedule, parseScheduleTime} from '../src/utils/modes';

// 2026-11-30 is a Monday, 2026-11-29 a Sunday.
const at = (day, h, m = 0) => new Date(2026, 10, day, h, m);

// Which mode is on when: shared/blocking-cases.json.
test('free time has no end, scheduled modes do', () => {
  expect(scheduledEnd(at(30, 8), 'free')).toBeNull();
  expect(scheduledEnd(at(30, 9), 'focus')).toBe('18:00');
});

test('clock is zero padded', () => {
  expect(clockParts(at(30, 7, 5))).toEqual({hh: '07', mm: '05'});
});

test('every mode in the order exists and has a name', () => {
  MODE_ORDER.forEach(k => {
    expect(MODES[k]).toBeDefined();
    expect(MODES[k].name).toBeTruthy();
  });
});

test('a night that runs into the next day ends at its own time', () => {
  const schedule = DEFAULT_SCHEDULE.map((day, i) => (i === 0 ? {...day, sleep: [1_320, 600]} : day));
  expect(scheduledEnd(at(30, 9, 59), 'sleep', schedule)).toBe('10:00');
});

test('schedule parsing preserves explicit off days and repairs invalid slots', () => {
  const schedule = [...DEFAULT_SCHEDULE];
  schedule[1] = {focus: null, evening: [0, '45'], sleep: [60, 60]};
  expect(normalizeSchedule(schedule)[1]).toEqual({
    focus: null, evening: DEFAULT_SCHEDULE[1].evening, sleep: DEFAULT_SCHEDULE[1].sleep,
  });
  expect(parseScheduleTime('05:09')).toBe(309);
  expect(parseScheduleTime('0509')).toBe(309);
  expect(parseScheduleTime('24:00')).toBeNull();
  expect(parseScheduleTime('11:60')).toBeNull();
});
