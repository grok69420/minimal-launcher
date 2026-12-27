import {homeLayout, PAD_SIDE} from '../src/utils/homeLayout';

// Everything on the upright home screen, top to bottom.
const used = (l, {warn = false, ts = 1} = {}) =>
  l.padTop +
  44 +
  l.clockTop +
  l.clockLine +
  Math.ceil(34 * ts) +
  (warn ? Math.ceil(54 + 40 * ts) : 0) +
  l.favCount * l.favRow +
  72 +
  l.padBottom;

test('a normal phone gets roomy rows and space left over', () => {
  const l = homeLayout(840, false, 412);
  expect(l).toMatchObject({wide: false, favCount: 4, favRow: 60, clockTop: 36});
  expect(used(l)).toBeLessThan(840 - 150);
});

test('fits everything on a small 640dp phone with the setup warning', () => {
  const l = homeLayout(640, true, 360);
  expect(l.favCount).toBeGreaterThanOrEqual(3);
  expect(used(l, {warn: true})).toBeLessThanOrEqual(640);
});

test('the widest time fits the width, and bad input is survived', () => {
  [320, 360, 412].forEach(w => expect(homeLayout(840, false, w).clockSize * 3.46).toBeLessThanOrEqual(w - 2 * PAD_SIDE));
  expect(homeLayout(3000, false, 1200).clockSize).toBe(132);
  expect(homeLayout(undefined, false).favCount).toBe(1);
});

test('uses two columns on a landscape phone and fits both', () => {
  // Pixel-size phone turned sideways, after the system bars.
  const l = homeLayout(380, true, 820);
  expect(l.wide).toBe(true);
  expect(l.clockSize * 3.46).toBeLessThanOrEqual((820 - 64) / 2);
  expect(20 + 44 + l.clockTop + l.clockLine + 34 + 94 + 20).toBeLessThanOrEqual(380);
  // The mode, then apps plus links in the right column.
  expect(20 + 44 + l.favCount * l.favRow + 72 + 20).toBeLessThanOrEqual(380);
  expect(l.favCount).toBeGreaterThanOrEqual(3);
});

test('a narrow or square window keeps one column', () => {
  expect(homeLayout(640, false, 360).wide).toBe(false);
  expect(homeLayout(400, false, 420).wide).toBe(false);
});

test('large system text leaves fewer, taller app rows so the links still fit', () => {
  const normal = homeLayout(640, false, 360, 1);
  const large = homeLayout(640, false, 360, 1.3);
  expect(large.favCount).toBeLessThanOrEqual(normal.favCount);
  expect(used(large, {ts: 1.3})).toBeLessThanOrEqual(640);
});

test('shows all seven chosen apps, closing the rows up only on a small phone', () => {
  const tall = homeLayout(840, false, 400, 1, 7);
  expect(tall.favCount).toBe(7);
  expect(tall.favRow).toBeGreaterThan(55);
  expect(used(tall)).toBeLessThanOrEqual(840);
  const small = homeLayout(640, false, 360, 1, 7);
  expect(small.favCount).toBe(7);
  expect(used(small)).toBeLessThanOrEqual(640);
});

test('double-size text with the setup warning still leaves the links on a small phone', () => {
  // 360x640dp less the system bars, as on the Android 10 test phone.
  const l = homeLayout(568, true, 360, 2);
  expect(l.favCount).toBe(1);
  expect(used(l, {warn: true, ts: 2})).toBeLessThanOrEqual(568);
});
