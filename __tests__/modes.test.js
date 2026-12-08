import {scheduledMode, scheduledEnd, clockParts, MODES, MODE_ORDER, DEFAULT_SCHEDULE,
  normalizeSchedule, parseScheduleTime} from '../src/utils/modes';

// 2026-11-30 is a Monday, 2026-11-29 a Sunday.
const at = (day, h, m = 0) => new Date(2026, 10, day, h, m);

test.each([
  [30, 6, 59, 'sleep'],
  [30, 7, 0, 'free'],
  [30, 9, 0, 'focus'],
  [30, 17, 59, 'focus'],
  [30, 18, 0, 'evening'],
  [30, 22, 29, 'evening'],
  [30, 22, 30, 'sleep'],
  [29, 10, 0, 'free'], // Sunday: no focus block
  [29, 19, 0, 'evening'],
])('day %i %i:%i is %s', (day, h, m, mode) => {
  expect(scheduledMode(at(day, h, m))).toBe(mode);
});

test('free time has no end, scheduled modes do', () => {
  expect(scheduledEnd(at(30, 8), 'free')).toBeNull();
  expect(scheduledEnd(at(30, 9), 'focus')).toBe('18:00');
});

test('clock is zero padded', () => {
  expect(clockParts(at(30, 7, 5))).toEqual({hh: '07', mm: '05'});
});

test('every mode in the order exists with readable colours', () => {
  MODE_ORDER.forEach(k => {
    expect(MODES[k]).toBeDefined();
    expect(MODES[k].bg).not.toBe(MODES[k].fg);
  });
});

test('a custom overnight slot belongs to the day it starts and takes priority until it ends', () => {
  const schedule = DEFAULT_SCHEDULE.map((day, i) => {
    if (i === 0) return {...day, sleep: [1_320, 600]};
    if (i === 1) return {...day, focus: [480, 660]};
    return day;
  });
  expect(scheduledMode(at(30, 9, 59), schedule)).toBe('sleep');
  expect(scheduledEnd(at(30, 9, 59), 'sleep', schedule)).toBe('10:00');
  expect(scheduledMode(at(30, 10), schedule)).toBe('focus');
  expect(scheduledMode(at(30, 11), schedule)).toBe('free');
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
