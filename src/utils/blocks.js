import {currentMode} from './modes';
import {RULES} from './rules';

// The apps blocked while a mode is on: the main list plus that mode's own. A
// focus timer (modeKey is then 'focus') adds to the mode it runs in, so that
// mode's apps stay blocked too. LauncherConfig.modeBlocksNow does the same.
export const blockedIn = (blocked, settings, modeKey, date = new Date()) =>
  new Set([
    ...blocked,
    ...(settings.modeBlocks?.[modeKey] || []),
    ...(settings.modeBlocks?.[currentMode(settings, date)] || []),
  ]);

export function setModeBlock(modeBlocks, modeKey, pkg, on) {
  const list = (modeBlocks[modeKey] || []).filter(p => p !== pkg);
  return {...modeBlocks, [modeKey]: on ? [...list, pkg] : list};
}

const dropsAny = (old = [], next = []) => old.some(p => !next.includes(p));

function weakerRule(was, now = {}) {
  return Object.keys(RULES).some(key => {
    const a = was[key] || 0;
    const b = now[key] || 0;
    // Time reminders and daily limits get weaker as they grow; the others as they shrink.
    return key === 'timer' || key === 'daily' ? a > 0 && (b === 0 || b > a) : b < a;
  });
}

// Whether ending a focus timer early opens anything: apps only Focus blocks, or
// everything when blocking was paused before. That asks for the PIN too.
export const stopNeedsPin = (settings, enabled, date = new Date()) =>
  !enabled ||
  dropsAny(settings.modeBlocks.focus, settings.modeBlocks[currentMode(settings, date)]);

// Whether saving patch over old should ask for the PIN first: any change to
// strict mode or the schedule, and anything that blocks less than before.
export function needsPin(old, patch, date = new Date()) {
  const next = {...old, ...patch};
  const changed = key => JSON.stringify(old[key]) !== JSON.stringify(next[key]);
  if (changed('strictModes') || changed('modeSchedule')) return true;
  if ((old.blockShorts && !next.blockShorts) || (old.blockSites && !next.blockSites)) return true;
  if (
    Object.entries(old.appRules || {}).some(([pkg, rule]) =>
      weakerRule(rule, (next.appRules || {})[pkg]),
    )
  )
    return true;
  const from = currentMode(old, date);
  const to = currentMode(next, date);
  return from !== to && dropsAny(old.modeBlocks[from], next.modeBlocks[to]);
}
