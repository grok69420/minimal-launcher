import {scheduledMode, modeEndsAt, clockParts, MODES, MODE_ORDER} from '../src/utils/modes';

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
  expect(modeEndsAt('free')).toBeNull();
  expect(modeEndsAt('focus')).toBe('18:00');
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
