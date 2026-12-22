import {currentMode} from './modes';
import {RULE_ORDER} from './rules';

// The apps blocked while a mode is on: the main list plus that mode's own.
export const blockedIn = (blocked, settings, modeKey) =>
  new Set([...blocked, ...(settings.modeBlocks?.[modeKey] || [])]);

export function setModeBlock(modeBlocks, modeKey, pkg, on) {
  const list = (modeBlocks[modeKey] || []).filter(p => p !== pkg);
  return {...modeBlocks, [modeKey]: on ? [...list, pkg] : list};
}

const dropsAny = (old = [], next = []) => old.some(p => !next.includes(p));

function weakerRule(was, now = {}) {
  return RULE_ORDER.some(key => {
    const a = was[key] || 0;
    const b = now[key] || 0;
    // A time reminder gets weaker as it moves later; the others as they shrink.
    return key === 'timer' ? a > 0 && (b === 0 || b > a) : b < a;
  });
}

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
