// The one colour scheme: deep emerald, warm ivory and a little antique gold.
// Gold marks what is chosen or asks for a tap; everything else is ivory.
// Palette.kt holds the same colours for the block screen, and colors.xml for
// the window behind the app.
export const colors = {
  bg: '#0B1F19',
  // Sheets, cards and text fields.
  raised: '#14302A',
  line: '#2F4D43',
  text: '#F4EDE1',
  dim: '#AEBCB3',
  gold: '#CDAE6E',
  onGold: '#0B1F19',
  // Switches that are off, field outlines, the dots beside an app.
  off: '#76907F',
  error: '#F0A79B',
};

// Marcellus, in android/app/src/main/assets/fonts. It has one weight.
export const TITLE_FONT = 'Marcellus';
// Titles are large already: with double-size text, long words would break.
export const TITLE_MAX_SCALE = 1.3;

// The space between a screen's edge and its content.
export const GUTTER = 28;

export const radius = {
  md: 16,
  lg: 28,
  pill: 999,
};

// The parts that look the same on every screen and sheet.
export const button = {
  minHeight: 54,
  borderRadius: radius.pill,
  backgroundColor: colors.gold,
  alignItems: 'center',
  justifyContent: 'center',
};
export const buttonText = {color: colors.onGold, fontSize: 16, fontWeight: '600'};
export const field = {
  minHeight: 52,
  borderWidth: 1,
  borderColor: colors.off,
  borderRadius: radius.md,
  paddingHorizontal: 18,
  fontSize: 16,
  color: colors.text,
};
