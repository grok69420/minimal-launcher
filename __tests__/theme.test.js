import {MODES} from '../src/utils/modes';
import {THEMES} from '../src/utils/settings';
import {mix, panelColors} from '../src/theme';
import {sheetColors} from '../src/utils/sheetTheme';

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
const palettes = [
  ...Object.entries(MODES),
  ...Object.entries(THEMES)
    .filter(([, t]) => t.colors)
    .map(([k, t]) => [`theme ${k}`, t.colors]),
];

const FAINT = 0.88; // small text on the home screen, app list and settings

test.each(palettes)('%s: every text colour is readable', (_, m) => {
  const c = panelColors(m);
  expect(contrast(m.fg, m.bg)).toBeGreaterThanOrEqual(4.5);
  expect(contrast(c.text, c.card)).toBeGreaterThanOrEqual(4.5);
  expect(contrast(c.onAccent, c.accent)).toBeGreaterThanOrEqual(4.5);
  // Dimmed text, on a card.
  expect(contrast(c.textDim, c.card)).toBeGreaterThanOrEqual(4.5);
  // Blocked apps in the app list are drawn at 86%, their small tag too.
  expect(contrast(mix(m.panelFg, m.panel, 0.86), m.panel)).toBeGreaterThanOrEqual(4.5);
  expect(contrast(mix(m.panelFg, m.panel, FAINT), m.panel)).toBeGreaterThanOrEqual(4.5);
  expect(contrast(mix(m.fg, m.bg, FAINT), m.bg)).toBeGreaterThanOrEqual(4.5);
  // The warning card on the home screen swaps the two colours.
  expect(contrast(mix(m.bg, m.fg, FAINT), m.fg)).toBeGreaterThanOrEqual(4.5);
  // Switches that are off, on a card and on a sheet.
  expect(contrast(c.thumbOff, c.card)).toBeGreaterThanOrEqual(3);
  const sheet = sheetColors(m);
  expect(contrast(sheet.off, sheet.paper)).toBeGreaterThanOrEqual(3);
});
