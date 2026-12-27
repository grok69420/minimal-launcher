import React from 'react';
import {Alert, Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import App from '../App';
import AppPickerSheet from '../src/components/AppPickerSheet';
import AppSheet from '../src/components/AppSheet';
import BottomSheet, {SheetRow} from '../src/components/BottomSheet';
import PressScale from '../src/components/PressScale';
import GuideScreen from '../src/screens/GuideScreen';
import HomeScreen from '../src/screens/HomeScreen';
import PinScreen, {resetLabel} from '../src/screens/PinScreen';
import SettingsScreen from '../src/screens/SettingsScreen';
import {blockedIn, needsPin, setModeBlock} from '../src/utils/blocks';
import {MODES, currentMode, pickMode, timeText} from '../src/utils/modes';
import {DEFAULT_SETTINGS, parseSettings} from '../src/utils/settings';
import {duration, usageRows} from '../src/utils/usage';
import * as api from '../src/utils/nativeApi';

jest.mock('../src/utils/nativeApi', () => ({
  getSetting: jest.fn(),
  setSetting: jest.fn(() => Promise.resolve(true)),
  getFocusState: jest.fn(() => Promise.resolve({focusUntil: 0})),
  getInstalledApps: jest.fn(() =>
    Promise.resolve([
      {packageName: 'com.instagram.android', appName: 'Instagram'},
      {packageName: 'a.notes', appName: 'Notes'},
    ]),
  ),
  getBlockedApps: jest.fn(() => Promise.resolve([])),
  setBlockedApps: jest.fn(() => Promise.resolve()),
  isBlockingEnabled: jest.fn(() => Promise.resolve(true)),
  getPermissionStatus: jest.fn(() => Promise.resolve({usageStats: true, overlay: true})),
  startBlockerService: jest.fn(() => Promise.resolve()),
  hasPin: jest.fn(() => Promise.resolve(false)),
  verifyPin: jest.fn(() => Promise.resolve(true)),
  getPinReset: jest.fn(() => Promise.resolve(-1)),
  finishPinReset: jest.fn(() => Promise.resolve(true)),
  getUsageToday: jest.fn(() => Promise.resolve({})),
  isAccessibilityEnabled: jest.fn(() => Promise.resolve(false)),
  isNotificationAccessEnabled: jest.fn(() => Promise.resolve(false)),
  getFilteredNotifications: jest.fn(() => Promise.resolve([])),
  canSetGrayscale: jest.fn(() => Promise.resolve(false)),
  setRotation: jest.fn(() => Promise.resolve(true)),
}));

const flush = () => act(() => new Promise(r => setImmediate(r)));
const texts = tree =>
  tree.root.findAllByType(Text).map(t => [].concat(t.props.children).flat().join(''));
const press = (tree, label) =>
  act(async () => {
    const hit = tree.root
      .findAllByType(PressScale)
      .find(p => p.findAllByType(Text).some(t => t.props.children === label));
    await hit.props.onPress();
  });
let tree;
const mount = async el => {
  act(() => {
    tree = renderer.create(el);
  });
  await flush();
};
afterEach(() => {
  if (tree) act(() => tree.unmount());
  tree = null;
  jest.restoreAllMocks();
});

// Monday 30 Nov 2026.
const at = (h, m = 0) => new Date(2026, 10, 30, h, m);
const withSettings = patch => ({...DEFAULT_SETTINGS, ...patch});

test('a picked mode lasts until the schedule next changes, also after a restart', () => {
  const pickedMode = pickMode('free', at(10));
  expect(pickedMode).toEqual({mode: 'free', until: at(18).getTime()});
  const restored = parseSettings(JSON.stringify(withSettings({pickedMode})));
  expect(currentMode(restored, at(17, 59))).toBe('free');
  expect(currentMode(restored, at(18))).toBe('evening');
  expect(pickMode('focus', at(10))).toBeNull();
  expect(parseSettings('{"pickedMode":{"mode":"free"}}').pickedMode).toBeNull();
});

test('each mode adds its own apps to the blocklist', () => {
  const modeBlocks = setModeBlock({}, 'focus', 'x', true);
  expect([...blockedIn(['a'], {modeBlocks}, 'focus')]).toEqual(['a', 'x']);
  expect([...blockedIn(['a'], {modeBlocks}, 'free')]).toEqual(['a']);
  expect(setModeBlock(modeBlocks, 'focus', 'x', false)).toEqual({focus: []});
  expect(parseSettings('{"modeBlocks":{"focus":["x",3],"nope":["y"],"free":7}}').modeBlocks).toEqual({
    focus: ['x'],
  });
});

test('the PIN is asked for only when blocking gets weaker', () => {
  const old = withSettings({
    strictModes: ['focus'],
    modeBlocks: {focus: ['x']},
    appRules: {x: {delay: 10, timer: 5}},
    blockShorts: true,
  });
  const asks = patch => needsPin(old, patch, at(10));
  expect(asks({strictModes: []})).toBe(true);
  expect(asks({modeSchedule: []})).toBe(true);
  expect(asks({blockShorts: false})).toBe(true);
  expect(asks({appRules: {x: {delay: 5, timer: 5}}})).toBe(true);
  expect(asks({appRules: {x: {delay: 10, timer: 10}}})).toBe(true);
  expect(asks({pickedMode: pickMode('free', at(10))})).toBe(true);
  expect(asks({appRules: {x: {delay: 20, timer: 5}, y: {delay: 5}}})).toBe(false);
  const limited = withSettings({appRules: {x: {daily: 30}}});
  expect(needsPin(limited, {appRules: {x: {daily: 45}}}, at(10))).toBe(true);
  expect(needsPin(limited, {appRules: {}}, at(10))).toBe(true);
  expect(needsPin(limited, {appRules: {x: {daily: 15}}}, at(10))).toBe(false);
  expect(asks({font: 'mono', blockSites: true})).toBe(false);
});

test('the app sheet sets a daily limit and says when it is used up', async () => {
  const onRuleChange = jest.fn();
  const app = {packageName: 'a.notes', appName: 'Notes'};
  const sheet = usedToday => (
    <AppSheet app={app} rule={{daily: 30}} usedToday={usedToday} onRuleChange={onRuleChange} onClose={jest.fn()} />
  );
  const row = label => tree.root.findAllByType(SheetRow).find(r => r.props.label.trim() === label);
  await mount(sheet(29 * 60000));
  expect(texts(tree).join()).toContain('Not blocked');
  expect(row('1 h 30 min')).toBeUndefined();
  act(() => row('Daily limit').props.onPress());
  act(() => row('1 h 30 min').props.onPress());
  expect(onRuleChange).toHaveBeenCalledWith('daily', 90);
  act(() => tree.update(sheet(30 * 60000)));
  expect(texts(tree).join()).toContain('Daily limit used up');
});

test('turning strict mode off in Settings waits for the PIN', async () => {
  api.getSetting.mockResolvedValue('{"strictModes":["focus"]}');
  api.hasPin.mockResolvedValue(true);
  await mount(<App />);
  await act(async () => tree.root.findByType(HomeScreen).props.navigate('settings'));
  api.setSetting.mockClear();
  await act(async () => tree.root.findByType(SettingsScreen).props.updateSettings({strictModes: []}));
  await flush();
  expect(api.setSetting).not.toHaveBeenCalled();
  await act(async () => tree.root.findByType(PinScreen).props.onSuccess());
  await flush();
  expect(JSON.parse(api.setSetting.mock.calls[0][1]).strictModes).toEqual([]);
  expect(tree.root.findAllByType(SettingsScreen)).toHaveLength(1);
  api.hasPin.mockResolvedValue(false);
});

test('a forgotten PIN can be removed only after the wait', async () => {
  expect(resetLabel(null)).toBe('Forgot PIN?');
  expect(resetLabel(23.5 * 3600000)).toBe('Can be removed in 24 hours');
  expect(resetLabel(90000)).toBe('Can be removed in 2 min');
  const done = jest.fn();
  api.getPinReset.mockResolvedValueOnce(0);
  await mount(<PinScreen mode="verify" onSuccess={done} />);
  await press(tree, 'Remove the PIN');
  expect(api.finishPinReset).toHaveBeenCalled();
  expect(done).toHaveBeenCalled();
});

test('a new install starts with the guide, which blocks the picked apps', async () => {
  api.getSetting.mockResolvedValue(null);
  await mount(<App />);
  await flush();
  expect(tree.root.findAllByType(GuideScreen)).toHaveLength(1);
  await press(tree, 'Set up blocking');
  await press(tree, 'Choose apps to block');
  expect(texts(tree)).toContain('Instagram');
  await press(tree, 'Set as home app');
  expect(api.setBlockedApps).toHaveBeenCalledWith(['com.instagram.android']);
  await press(tree, 'Finish setup');
  await flush();
  expect(tree.root.findAllByType(GuideScreen)).toHaveLength(0);
  expect(JSON.parse(api.setSetting.mock.calls.pop()[1]).guideDone).toBe(true);
});

test('someone already set up never sees the guide', async () => {
  api.getSetting.mockResolvedValue('{"font":"serif"}');
  await mount(<App />);
  await flush();
  expect(tree.root.findAllByType(GuideScreen)).toHaveLength(0);
});

test('picking a strict mode by hand warns first', async () => {
  const alert = jest.spyOn(Alert, 'alert').mockImplementation(() => {});
  // Strict in every mode, so whichever mode is on now, no warning; then only in one that is not on.
  const today = currentMode(DEFAULT_SETTINGS, new Date());
  const other = today === 'focus' ? 'sleep' : 'focus';
  api.getSetting.mockResolvedValue(JSON.stringify({strictModes: [other]}));
  await mount(<App />);
  api.setSetting.mockClear();
  await act(async () => tree.root.findByType(HomeScreen).props.onPickMode(other));
  expect(alert.mock.calls[0][0]).toContain('strict mode');
  expect(api.setSetting).not.toHaveBeenCalled();
  await act(async () => alert.mock.calls[0][2][1].onPress());
  await flush();
  expect(JSON.parse(api.setSetting.mock.calls[0][1]).pickedMode.mode).toBe(other);
});

test('closing a picker keeps the ticks', async () => {
  const onPick = jest.fn();
  const onClose = jest.fn();
  const apps = [{packageName: 'a', appName: 'Alpha'}];
  await mount(
    <AppPickerSheet visible multi saveOnClose apps={apps} selected={[]} onPick={onPick} onClose={onClose} />,
  );
  act(() => tree.root.findByType(BottomSheet).props.onClose());
  expect(onClose).toHaveBeenCalledTimes(1);
  act(() => tree.root.findByType(SheetRow).props.onPress());
  act(() => tree.root.findByType(BottomSheet).props.onClose());
  expect(onPick).toHaveBeenCalledWith(['a']);
});

test('times follow the chosen clock', async () => {
  expect([0, 545, 720, 1085].map(m => timeText(m, true))).toEqual([
    '12:00 AM',
    '9:05 AM',
    '12:00 PM',
    '6:05 PM',
  ]);
  expect(timeText(1085)).toBe('18:05');
  await mount(
    <HomeScreen
      navigate={jest.fn()}
      mode={MODES.focus}
      scheduledKey="focus"
      now={at(15, 5)}
      settings={withSettings({clock12: true})}
    />,
  );
  expect(texts(tree)).toEqual(expect.arrayContaining(['Focus · until 6:00 PM', '3:05']));
  expect(texts(tree).some(t => t.startsWith('PM · '))).toBe(true);
});

test('time today is listed longest first', () => {
  expect([30000, 45 * 60000, 125 * 60000, 120 * 60000].map(duration)).toEqual([
    'under 1 min',
    '45 min',
    '2 h 5 min',
    '2 h',
  ]);
  const apps = [{packageName: 'a'}, {packageName: 'b'}, {packageName: 'c'}];
  const rows = usageRows({a: 60000, b: 900000, c: 1000, system: 9e6}, apps);
  expect(rows.map(r => r.packageName)).toEqual(['b', 'a']);
});
