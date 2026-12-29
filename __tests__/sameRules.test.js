import cases from './shared/blocking-cases.json';
import {blockedIn, needsPin} from '../src/utils/blocks';
import {currentMode} from '../src/utils/modes';
import {parseSettings} from '../src/utils/settings';

// The same cases as SameRulesTest.kt, which runs them on the blocker.
const time = ([y, mo, d, h, mi]) => new Date(y, mo - 1, d, h, mi);
const settings = (value = {}) => {
  const picked = value.pickedMode;
  const until = picked && Array.isArray(picked.until) ? time(picked.until).getTime() : picked?.until;
  return parseSettings(JSON.stringify(picked ? {...value, pickedMode: {...picked, until}} : value));
};

test.each(cases.modes)('mode: $name', c => {
  expect(currentMode(settings(c.settings), time(c.at))).toBe(c.mode);
});

test.each(cases.blocks)('blocks: $name', c => {
  const s = settings(c.settings);
  const at = time(c.at);
  const shown = c.timer ? 'focus' : currentMode(s, at);
  expect([...blockedIn([], s, shown, at)].sort()).toEqual(c.blocked);
});

// Monday 10:00, so the mode is Focus unless one is picked.
test.each(cases.loosens)('loosens: $name', c => {
  expect(needsPin(settings(c.from), settings({...c.from, ...c.patch}), time([2026, 11, 30, 10, 0]))).toBe(c.loosens);
});
