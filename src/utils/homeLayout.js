// Sizes the home screen to its frame so nothing is cut off on small phones,
// and switches to a two-column layout when the screen is wider than tall
// (found by Firebase Test Lab on 360x640dp phones).
const PAD_TOP = 52;
const PAD_TOP_WIDE = 20;
const PAD_BOTTOM = 28;
const PAD_BOTTOM_WIDE = 20;
const PAD_SIDE = 28;
const CHIP = 44;
const DATE = 34;
// The setup warning: its margins and padding, then two lines of text.
const WARN_FRAME = 46;
const WARN_TEXT = 37;
const BOTTOM_ROW = 60;
const FAV_ROW = 48;
const MAX_FAVS = 4;
// A one-line "23:24" in a bold face is about 2.7 times its font size wide.
const CLOCK_WIDTH_EM = 2.7;

// textScale: system font scale times the app's text size setting. The clock
// ignores it (it is sized here); the date and app names grow with it.
// wanted: how many apps the user chose. The clock shrinks to make room.
export function homeLayout(height, showWarning, width = 0, textScale = 1, wanted = MAX_FAVS) {
  const h = Math.max(0, height || 0);
  const ts = Math.max(1, textScale || 1);
  const favRow = Math.max(FAV_ROW, Math.ceil(36 * ts));
  const date = Math.ceil(DATE * ts);
  const warn = showWarning ? Math.ceil(WARN_FRAME + WARN_TEXT * ts) : 0;
  const w = Math.max(0, width || 0);
  const wide = w > h && w >= 480;
  if (wide) {
    // Left column: mode, one-line clock, date, warning. Right column: apps
    // and links, kept to the bottom.
    const column = (w - PAD_SIDE * 2) / 2 - 16;
    const room = h - PAD_TOP_WIDE - PAD_BOTTOM_WIDE - CHIP - date - warn - 12;
    const clockSize = Math.round(
      Math.min(140, Math.max(40, Math.min(room, column / CLOCK_WIDTH_EM))),
    );
    const favRoom = h - PAD_TOP_WIDE - PAD_BOTTOM_WIDE - BOTTOM_ROW;
    const favCount = Math.min(wanted, Math.max(1, Math.floor(favRoom / favRow)));
    return {wide, clockSize, clockLine: clockSize, favCount, padTop: PAD_TOP_WIDE, padBottom: PAD_BOTTOM_WIDE};
  }
  // Two stacked clock lines. Line height matches the font size: a smaller
  // one clips the top of the digits on Android.
  const others = PAD_TOP + CHIP + date + warn + BOTTOM_ROW + PAD_BOTTOM;
  // Keep room for one app at least, or for all the apps the user chose.
  const rows = wanted > MAX_FAVS ? wanted : Math.min(1, wanted);
  const roomPerLine = Math.floor((h - others - rows * favRow) / 2);
  const clockSize = Math.round(Math.max(56, Math.min(168, h * 0.17, roomPerLine)));
  const clockLine = clockSize;
  const favCount = Math.min(wanted, Math.max(1, Math.floor((h - others - clockLine * 2) / favRow)));
  return {wide, clockSize, clockLine, favCount, padTop: PAD_TOP, padBottom: PAD_BOTTOM};
}
