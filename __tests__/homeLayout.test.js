import {homeLayout} from '../src/utils/homeLayout';

const total = (h, warn) => {
  const {clockLine, favCount} = homeLayout(h, warn);
  return 52 + 44 + clockLine * 2 + 34 + (warn ? 72 : 0) + 60 + 28 + favCount * 48;
};

test('keeps the full layout on a normal phone', () => {
  expect(homeLayout(915, true)).toMatchObject({wide: false, clockSize: 156, clockLine: 156, favCount: 4});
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

test('uses two columns on a landscape phone and fits both', () => {
  // Pixel-size phone turned sideways, after the system bars.
  const l = homeLayout(380, true, 820);
  expect(l.wide).toBe(true);
  // One-line clock fits half the width, and the left column fits the height.
  expect(l.clockSize * 2.7).toBeLessThanOrEqual((820 - 56) / 2);
  expect(20 + 44 + l.clockLine + 34 + 72 + 20).toBeLessThanOrEqual(380);
  // Apps plus links fit the right column.
  expect(20 + l.favCount * 48 + 60 + 20).toBeLessThanOrEqual(380);
  expect(l.favCount).toBeGreaterThanOrEqual(1);
});

test('a narrow or square window keeps the stacked layout', () => {
  expect(homeLayout(640, false, 360).wide).toBe(false);
  expect(homeLayout(400, false, 420).wide).toBe(false);
});
