import React from 'react';
import {Text, Switch} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import HomeScreen from '../src/screens/HomeScreen';
import AppDrawerScreen from '../src/screens/AppDrawerScreen';
import BlockedAppsScreen from '../src/screens/BlockedAppsScreen';
import AppPickerSheet from '../src/components/AppPickerSheet';
import {MODES} from '../src/utils/modes';
import {DEFAULT_SETTINGS} from '../src/utils/settings';
import {isLeftOut, pickable, suggestEssentials} from '../src/utils/essentials';
import {setBlockingEnabled} from '../src/utils/nativeApi';

const mockApps = [
  {packageName: 'x.dialer', appName: 'Phone', always: true},
  {packageName: 'com.google.android.apps.maps', appName: 'Maps'},
  {packageName: 'a.notes', appName: 'Notes'},
  {packageName: 'x.social', appName: 'Social'},
  {packageName: 'w.mail', appName: 'Work mail', work: true, user: 10},
  {packageName: 'a.notes', appName: 'Notes', work: true, user: 10},
];

jest.mock('../src/utils/nativeApi', () => ({
  getInstalledApps: jest.fn(() => Promise.resolve([...mockApps])),
  getBlockedApps: jest.fn(() => Promise.resolve(['x.social'])),
  setBlockedApps: jest.fn(() => Promise.resolve()),
  isBlockingEnabled: jest.fn(() => Promise.resolve(false)),
  setBlockingEnabled: jest.fn(() => Promise.resolve()),
  getPermissionStatus: jest.fn(() => Promise.resolve({usageStats: true, overlay: true})),
  startBlockerService: jest.fn(() => Promise.resolve()),
  hasPin: jest.fn(() => Promise.resolve(false)),
}));

const on = {...DEFAULT_SETTINGS, essentialOnly: true, essentialApps: ['a.notes']};
const texts = tree => tree.root.findAllByType(Text).map(t => [].concat(t.props.children).join(''));
const flush = () => act(() => new Promise(r => setImmediate(r)));
const mounted = [];
const render = async el => {
  let tree;
  act(() => {
    tree = renderer.create(el);
  });
  mounted.push(tree);
  await flush();
  return tree;
};
afterEach(() => act(() => mounted.splice(0).forEach(t => t.unmount())));

test('only picked apps and the ones that always stay are kept', () => {
  const kept = settings => mockApps.filter(a => !isLeftOut(a, settings)).map(a => a.appName);
  expect(kept(on)).toEqual(['Phone', 'Notes', 'Notes']);
  expect(kept({...on, essentialOnly: false})).toHaveLength(mockApps.length);
});

test('the picker offers each app once, without fixed or blocklisted ones', () => {
  const offered = pickable(mockApps, ['x.social'], {});
  expect(offered.map(a => a.appName)).toEqual(['Maps', 'Notes', 'Work mail']);
  expect(suggestEssentials(offered, ['a.notes', 'x.social'])).toEqual([
    'a.notes',
    'com.google.android.apps.maps',
  ]);
});

test('the app list and search leave out everything else', async () => {
  const tree = await render(
    <AppDrawerScreen navigate={jest.fn()} mode={MODES.focus} settings={on} />,
  );
  const t = texts(tree);
  expect(t).toEqual(expect.arrayContaining(['Phone', 'Notes']));
  ['Maps', 'Social', 'Work mail'].forEach(name => expect(t).not.toContain(name));
});

test('home drops a chosen home app that is not essential', async () => {
  const tree = await render(
    <HomeScreen
      navigate={jest.fn()}
      mode={MODES.focus}
      scheduledKey="focus"
      now={new Date(2026, 11, 22, 9, 5)}
      onPickMode={jest.fn()}
      settings={{...on, homeApps: ['com.google.android.apps.maps', 'a.notes']}}
    />,
  );
  expect(texts(tree)).toContain('Notes');
  expect(texts(tree)).not.toContain('Maps');
});

test('switching it on asks for the apps first, then saves and starts blocking', async () => {
  const updateSettings = jest.fn(() => Promise.resolve(true));
  const tree = await render(
    <BlockedAppsScreen navigate={jest.fn()} updateSettings={updateSettings} />,
  );
  const toggle = tree.root
    .findAllByType(Switch)
    .find(s => s.props.accessibilityLabel === 'Essential apps only');
  act(() => toggle.props.onValueChange(true));
  expect(updateSettings).not.toHaveBeenCalled();
  const picker = tree.root.findByType(AppPickerSheet);
  expect(picker.props.visible).toBe(true);
  await act(async () => picker.props.onPick(['a.notes']));
  expect(updateSettings).toHaveBeenCalledWith({essentialOnly: true, essentialApps: ['a.notes']});
  expect(setBlockingEnabled).toHaveBeenCalledWith(true);
});

test('while on, the blocklist screen says how many apps are left out and can turn it off', async () => {
  const updateSettings = jest.fn(() => Promise.resolve(true));
  const tree = await render(
    <BlockedAppsScreen navigate={jest.fn()} settings={on} updateSettings={updateSettings} />,
  );
  expect(texts(tree)).toEqual(
    expect.arrayContaining(['1 other app is hidden and blocked', 'Change essential apps']),
  );
  const toggle = tree.root
    .findAllByType(Switch)
    .find(s => s.props.accessibilityLabel === 'Essential apps only');
  act(() => toggle.props.onValueChange(false));
  expect(updateSettings).toHaveBeenCalledWith({essentialOnly: false});
});
