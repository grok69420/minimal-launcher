// The colours of the darker screens (blocklist, permissions, PIN), taken
// from the mode's panel colours so they match the app list and settings.
const channels = hex => [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16));

// share of colour a over colour b, as a solid colour.
export function mix(a, b, share) {
  const x = channels(a);
  const y = channels(b);
  return `#${x
    .map((v, i) => Math.round(v * share + y[i] * (1 - share)).toString(16).padStart(2, '0'))
    .join('')}`.toUpperCase();
}

export function panelColors({panel, panelFg}) {
  return {
    bg: panel,
    card: mix(panelFg, panel, 0.08),
    border: mix(panelFg, panel, 0.3),
    text: panelFg,
    textDim: mix(panelFg, panel, 0.82),
    // Filled buttons and notices: the same two colours swapped.
    accent: panelFg,
    switchOn: mix(panelFg, panel, 0.5),
    thumbOff: mix(panelFg, panel, 0.6),
    onAccent: panel,
  };
}

export const radius = {
  sm: 10,
  md: 14,
  lg: 20,
  pill: 999,
};
