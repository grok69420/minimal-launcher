import fs from 'fs';
import path from 'path';
import {colors} from '../src/theme';

const luminance = hex => {
  const [r, g, b] = [1, 3, 5]
    .map(i => parseInt(hex.slice(i, i + 2), 16) / 255)
    .map(v => (v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const contrast = (a, b) => {
  const [x, y] = [luminance(a), luminance(b)].sort((p, q) => q - p);
  return (x + 0.05) / (y + 0.05);
};

test.each(['bg', 'raised'])('every text colour is readable on %s', surface => {
  ['text', 'dim', 'gold', 'error'].forEach(k =>
    expect(contrast(colors[k], colors[surface])).toBeGreaterThanOrEqual(4.5),
  );
  // Field outlines, switches that are off and the dots beside an app.
  expect(contrast(colors.off, colors[surface])).toBeGreaterThanOrEqual(3);
});

test('text on gold buttons is readable', () => {
  expect(contrast(colors.onGold, colors.gold)).toBeGreaterThanOrEqual(4.5);
});

test('the block screen and the window behind the app use the same colours', () => {
  const main = path.join(__dirname, '../android/app/src/main');
  const kotlin = fs.readFileSync(
    path.join(main, 'java/com/minimallauncher/service/Palette.kt'),
    'utf8',
  );
  const native = Object.fromEntries(
    [...kotlin.matchAll(/val (\w+) = "(#\w{6})"/g)].map(([, name, hex]) => [name.toLowerCase(), hex]),
  );
  const {bg, text, dim, gold} = colors;
  expect(native).toEqual({bg, text, dim, gold});
  const xml = fs.readFileSync(path.join(main, 'res/values/colors.xml'), 'utf8');
  expect(xml).toContain(`<color name="launcher_bg">${bg}</color>`);
  expect(xml).toContain(`<color name="launcher_accent">${gold}</color>`);
  expect(xml).toContain(`<color name="launcher_raised">${colors.raised}</color>`);
  expect(xml).toContain(`<color name="launcher_text">${text}</color>`);
});
