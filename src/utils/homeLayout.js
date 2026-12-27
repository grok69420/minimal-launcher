import {GUTTER} from '../theme';

// Sizes the home screen to its frame so nothing is cut off on small phones,
// and switches to a two-column layout when the screen is wider than tall
// (found by Firebase Test Lab on 360x640dp phones).
// The same side margin as every other screen.
export const PAD_SIDE = GUTTER;
const PAD_TOP = 36;
const PAD_TOP_WIDE = 20;
const PAD_BOTTOM = 20;
const PAD_BOTTOM_WIDE = 20;
const CHIP = 44;
// The space above the clock gives way first when the screen is short.
const CLOCK_TOP = 36;
const DATE = 34;
// The setup warning: its margins and padding, then two lines of text.
const WARN_FRAME = 54;
const WARN_TEXT = 40;
const BOTTOM_ROW = 72;
// App rows are roomy, and close up only when they would not fit otherwise.
const FAV_ROW = 60;
const FAV_ROW_MIN = 48;
const MAX_FAVS = 4;
// "00:00", the widest time, is this many times its font size wide.
const CLOCK_WIDTH_EM = 3.5;
const CLOCK_LINE = 1.2;

// textScale: system font scale times the app's text size setting. The clock
// ignores it (it is sized here); the date and app names grow with it.
// wanted: how many apps the user chose. The clock shrinks to make room.
export function homeLayout(height, showWarning, width = 0, textScale = 1, wanted = MAX_FAVS) {
  const h = Math.max(0, height || 0);
  const w = Math.max(0, width || 0);
  const ts = Math.max(1, textScale || 1);
  const minRow = Math.max(FAV_ROW_MIN, Math.ceil(36 * ts));
  const date = Math.ceil(DATE * ts);
  const warn = showWarning ? Math.ceil(WARN_FRAME + WARN_TEXT * ts) : 0;
  const wide = w > h && w >= 480;
  const padTop = wide ? PAD_TOP_WIDE : PAD_TOP;
  const padBottom = wide ? PAD_BOTTOM_WIDE : PAD_BOTTOM;

  // Sideways, the clock has the left column and the apps the right one.
  const clockWidth = wide ? (w - PAD_SIDE * 2) / 2 - 16 : (w || 360) - PAD_SIDE * 2;
  const rows = wide ? 0 : wanted > MAX_FAVS ? wanted : Math.min(1, wanted);
  const others = padTop + CHIP + date + warn + padBottom + (wide ? 12 : BOTTOM_ROW);
  const clockRoom = (h - others - rows * minRow) / CLOCK_LINE;
  const clockSize = Math.floor(
    Math.max(40, Math.min(wide ? 120 : 132, clockWidth / CLOCK_WIDTH_EM, clockRoom)),
  );
  const clockLine = Math.ceil(clockSize * CLOCK_LINE);

  const favRoom = wide
    ? h - padTop - CHIP - padBottom - BOTTOM_ROW
    : h - others - clockLine;
  const favCount = Math.min(wanted, Math.max(1, Math.floor(favRoom / minRow)));
  const spare = wide ? 0 : Math.max(0, favRoom - favCount * minRow);
  const clockTop = Math.floor(Math.min(CLOCK_TOP, spare));
  const favRow = favCount
    ? Math.floor(Math.max(minRow, Math.min(Math.max(FAV_ROW, minRow), (favRoom - clockTop) / favCount)))
    : minRow;
  return {wide, clockSize, clockLine, clockTop, favCount, favRow, padTop, padBottom};
}
