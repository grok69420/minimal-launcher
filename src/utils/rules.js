import {Alert} from 'react-native';
import {duration} from './usage';

// Per-app rules, saved in settings.appRules and read by the blocker service.
export const RULES = {
  delay: {label: 'Pause before opening', steps: [0, 5, 10, 20], unit: 's'},
  timer: {label: 'Time reminder', steps: [0, 5, 10, 15, 30], unit: 'min'},
  exitBlock: {label: 'Block after I leave', steps: [0, 5, 15, 30, 60], unit: 'min'},
  daily: {label: 'Daily limit', steps: [0, 15, 30, 45, 60, 90, 120, 180], unit: 'min'},
};
// The rules a tap steps through. The daily limit has too many steps for that,
// so it gets a list.
export const RULE_ORDER = ['delay', 'timer', 'exitBlock'];

export const BLOCK_FOR = [
  {minutes: 5, label: '5 minutes'},
  {minutes: 30, label: '30 minutes'},
  {minutes: 60, label: '1 hour'},
  {minutes: 120, label: '2 hours'},
];

export const ruleLabel = (key, value) => {
  if (!value) return 'Off';
  return key === 'daily' ? duration(value * 60000) : `${value} ${RULES[key].unit}`;
};

// The next step after value, wrapping round to Off.
export function nextStep(key, value) {
  const steps = RULES[key].steps;
  const i = steps.indexOf(value || 0);
  return steps[(i + 1) % steps.length];
}

// New appRules with one value changed; empty rules are dropped.
export function setRule(appRules, pkg, key, value) {
  const rule = {...(appRules[pkg] || {}), [key]: value};
  Object.keys(rule).forEach(k => {
    if (!rule[k]) delete rule[k];
  });
  const next = {...appRules};
  if (Object.keys(rule).length) next[pkg] = rule;
  else delete next[pkg];
  return next;
}

export const STRICT_CHOICES = [
  {value: 'off', label: 'Off', modes: []},
  {value: 'focus', label: 'During focus hours', modes: ['focus']},
  {value: 'focusSleep', label: 'During focus and sleep hours', modes: ['focus', 'sleep']},
];

export function strictChoice(modes = []) {
  const key = [...modes].sort().join(',');
  const hit = STRICT_CHOICES.find(c => [...c.modes].sort().join(',') === key);
  return hit ? hit.value : 'off';
}

export const minutesLeft = (until, now = Date.now()) =>
  Math.max(1, Math.ceil((until - now) / 60000));

export const isStrictError = e => !!e && e.code === 'ERR_STRICT';

// Shows why a strict-mode change was refused. Returns true if it was one.
export function explainStrict(e) {
  if (!isStrictError(e)) return false;
  Alert.alert('Strict mode', e.message || 'Blocking can’t be loosened right now.');
  return true;
}
