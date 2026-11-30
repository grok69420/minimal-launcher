// Sizes the home screen to the window so nothing is cut off on small
// phones or in landscape (found by Firebase Test Lab on 360x640dp phones).
const PAD_TOP = 52;
const PAD_BOTTOM = 28;
const CHIP = 44;
const DATE = 34;
const WARN = 72;
const BOTTOM_ROW = 60;
const FAV_ROW = 48;
const MAX_FAVS = 4;

export function homeLayout(height, showWarning) {
  const h = Math.max(0, height || 0);
  // Two stacked clock lines. Line height matches the font size: a smaller
  // one clips the top of the digits on Android.
  const clockSize = Math.round(Math.min(168, Math.max(56, h * 0.17)));
  const clockLine = clockSize;
  const used =
    PAD_TOP + CHIP + clockLine * 2 + DATE + (showWarning ? WARN : 0) + BOTTOM_ROW + PAD_BOTTOM;
  const favCount = Math.min(MAX_FAVS, Math.max(1, Math.floor((h - used) / FAV_ROW)));
  return {clockSize, clockLine, favCount};
}
