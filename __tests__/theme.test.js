import {MODES} from '../src/utils/modes';
import {THEMES} from '../src/utils/settings';
import {mix, panelColors} from '../src/theme';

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

test.each(palettes)('%s: every text colour is readable', (_, m) => {
  const c = panelColors(m);
  expect(contrast(m.fg, m.bg)).toBeGreaterThanOrEqual(4.5);
  expect(contrast(c.text, c.card)).toBeGreaterThanOrEqual(4.5);
  expect(contrast(c.onAccent, c.accent)).toBeGreaterThanOrEqual(4.5);
  // Dimmed text, on a card.
  expect(contrast(c.textDim, c.card)).toBeGreaterThanOrEqual(3.5);
  // Blocked apps in the app list are drawn at 75%.
  expect(contrast(mix(m.panelFg, m.panel, 0.75), m.panel)).toBeGreaterThanOrEqual(3.5);
});
