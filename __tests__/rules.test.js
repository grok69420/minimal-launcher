import {nextStep, setRule, strictChoice, ruleLabel, minutesLeft, isStrictError} from '../src/utils/rules';
import {parseSettings} from '../src/utils/settings';

test('rule values step round to Off', () => {
  expect(nextStep('delay', 0)).toBe(5);
  expect(nextStep('delay', 20)).toBe(0);
  expect(nextStep('timer', undefined)).toBe(5);
  expect(ruleLabel('timer', 15)).toBe('15 min');
  expect(ruleLabel('delay', 0)).toBe('Off');
  expect(ruleLabel('daily', 0)).toBe('Off');
  expect(ruleLabel('daily', 90)).toBe('1 h 30 min');
});

test('empty rules are dropped so the service sees no rule', () => {
  let rules = setRule({}, 'a', 'delay', 10);
  expect(rules).toEqual({a: {delay: 10}});
  rules = setRule(rules, 'a', 'exitBlock', 5);
  expect(rules).toEqual({a: {delay: 10, exitBlock: 5}});
  rules = setRule(rules, 'a', 'delay', 0);
  rules = setRule(rules, 'a', 'exitBlock', 0);
  expect(rules).toEqual({});
});

test('strict choice reads back from the saved modes', () => {
  expect(strictChoice([])).toBe('off');
  expect(strictChoice(['focus'])).toBe('focus');
  expect(strictChoice(['sleep', 'focus'])).toBe('focusSleep');
  expect(strictChoice(['evening'])).toBe('off');
});

test('old saved settings get the new blocking defaults', () => {
  const s = parseSettings('{"font":"mono"}');
  expect(s.appRules).toEqual({});
  expect(s.strictModes).toEqual([]);
});

test('minutes left rounds up and never shows 0', () => {
  expect(minutesLeft(1000 + 61000, 1000)).toBe(2);
  expect(minutesLeft(1000, 2000)).toBe(1);
  expect(isStrictError({code: 'ERR_STRICT'})).toBe(true);
  expect(isStrictError(new Error('x'))).toBe(false);
});

test('turning the notification filter on keeps calls, messages and the clock', () => {
  const {defaultAllowed} = require('../src/utils/settings');
  const apps = [
    {packageName: 'com.google.android.dialer'},
    {packageName: 'com.google.android.apps.messaging'},
    {packageName: 'com.whatsapp'},
    {packageName: 'com.instagram.android'},
    {packageName: 'com.google.android.deskclock'},
  ].map(a => ({...a, appName: a.packageName}));
  expect(defaultAllowed(apps)).toEqual([
    'com.google.android.dialer',
    'com.google.android.apps.messaging',
    'com.whatsapp',
    'com.google.android.deskclock',
  ]);
});
