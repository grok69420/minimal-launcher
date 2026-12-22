import {createContext, useContext, useMemo} from 'react';
import {mix} from '../theme';

// Sheets are white by day. In Sleep mode, or with the black theme, they take
// the mode's dark panel colours, so opening one at night doesn't glare.
export const LIGHT_SHEET = {
  paper: '#FFFFFF',
  ink: '#141414',
  dim: '#5C5C5C',
  line: '#E6E6E6',
  handle: '#C9C9C9',
  // A switch that is off: at least 3 to 1 on the sheet.
  off: '#8A8A8A',
  error: '#9B2118',
};

export function sheetColors(mode) {
  if (mode.key !== 'sleep' && mode.bg !== '#000000') return LIGHT_SHEET;
  const {panel, panelFg} = mode;
  return {
    paper: mix(panelFg, panel, 0.08),
    ink: panelFg,
    dim: mix(panelFg, panel, 0.75),
    line: mix(panelFg, panel, 0.22),
    handle: mix(panelFg, panel, 0.4),
    off: mix(panelFg, panel, 0.55),
    error: '#FFB4A9',
  };
}

export const SheetColors = createContext(LIGHT_SHEET);
export const useSheetColors = () => useContext(SheetColors);

export function useSheetStyles(makeStyles) {
  const colors = useSheetColors();
  return useMemo(() => makeStyles(colors), [makeStyles, colors]);
}
