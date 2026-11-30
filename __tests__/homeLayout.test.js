import {homeLayout} from '../src/utils/homeLayout';

const total = (h, warn) => {
  const {clockLine, favCount} = homeLayout(h, warn);
  return 52 + 44 + clockLine * 2 + 34 + (warn ? 72 : 0) + 60 + 28 + favCount * 48;
};

test('keeps the full layout on a normal phone', () => {
  expect(homeLayout(915, true)).toEqual({clockSize: 156, clockLine: 156, favCount: 4});
});

test('fits everything on a small 640dp phone with the setup warning', () => {
  const {favCount} = homeLayout(640, true);
  expect(favCount).toBeGreaterThanOrEqual(1);
  expect(total(640, true)).toBeLessThanOrEqual(640);
});

test('fits a landscape tablet (short window)', () => {
  expect(total(800, true)).toBeLessThanOrEqual(800);
});

test('caps the clock on very tall screens and survives bad input', () => {
  expect(homeLayout(3000, false).clockSize).toBe(168);
  expect(homeLayout(undefined, false).favCount).toBe(1);
});
