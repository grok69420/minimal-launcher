import React from 'react';
import {Alert, Switch, Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import AppDrawerScreen from '../src/screens/AppDrawerScreen';
import BlockedAppsScreen from '../src/screens/BlockedAppsScreen';
import HomeScreen from '../src/screens/HomeScreen';
import {loadApps} from '../src/utils/appList';
import {MODES} from '../src/utils/modes';
import {DEFAULT_SETTINGS} from '../src/utils/settings';
import * as api from '../src/utils/nativeApi';

jest.mock('../src/utils/report', () => ({reportTo: () => jest.fn()}));
jest.mock('../src/utils/nativeApi', () => ({
  getInstalledApps: jest.fn(),
  getBlockedApps: jest.fn(),
  setBlockedApps: jest.fn(),
  isBlockingEnabled: jest.fn(() => Promise.resolve(true)),
  getPermissionStatus: jest.fn(() => Promise.resolve({usageStats: true, overlay: true})),
  startBlockerService: jest.fn(() => Promise.resolve()),
  hasPin: jest.fn(() => Promise.resolve(false)),
  launchApp: jest.fn(),
}));

const APPS = [
  {packageName: 'a.notes', appName: 'Notes'},
  {packageName: 'b.maps', appName: 'Maps'},
];
const flush = () => act(() => new Promise(r => setImmediate(r)));
const texts = () => tree.root.findAllByType(Text).map(t => [].concat(t.props.children).join(''));
const press = label =>
  act(async () =>
    tree.root
      .findAll(n => n.props.onPress && n.findAllByType(Text).some(t => t.props.children === label))[0]
      .props.onPress(),
  );
let tree;
const mount = async el => {
  act(() => {
    tree = renderer.create(el);
  });
  await flush();
};
const home = props => (
  <HomeScreen
    navigate={jest.fn()}
    mode={MODES.focus}
    scheduledKey="focus"
    now={new Date(2026, 10, 30, 9, 5)}
    settings={DEFAULT_SETTINGS}
    {...props}
  />
);
const drawer = <AppDrawerScreen navigate={jest.fn()} mode={MODES.free} />;

beforeEach(() => {
  jest.spyOn(Alert, 'alert').mockImplementation(() => {});
  api.getInstalledApps.mockResolvedValue(APPS);
  api.getBlockedApps.mockResolvedValue([]);
  api.setBlockedApps.mockResolvedValue(null);
});
afterEach(() => {
  act(() => tree.unmount());
  jest.clearAllMocks();
});

test.each([
  ['blocklist', <BlockedAppsScreen navigate={jest.fn()} />],
  ['app list', drawer],
])('the %s says when the apps can’t be read, and tries again', async (name, screen) => {
  api.getInstalledApps.mockRejectedValue(new Error('no list'));
  await mount(screen);
  expect(texts()).toContain('Couldn’t load your apps');
  expect(texts()).not.toContain('No apps to show');
  api.getInstalledApps.mockResolvedValue([{packageName: 'n', appName: name}]);
  await press('Try again');
  await flush();
  expect(texts()).toContain(name);
  expect(texts()).not.toContain('Couldn’t load your apps');
  // Forget them again: the next screen starts with the last list read.
  api.getInstalledApps.mockResolvedValue([]);
  await loadApps();
});

test.each([
  ['home', home()],
  ['the app list', drawer],
])('an app that won’t open from %s says so', async (_, screen) => {
  api.launchApp.mockRejectedValue(new Error('App not found'));
  await mount(screen);
  await press('Notes');
  expect(Alert.alert).toHaveBeenCalledWith('Couldn’t open Notes', expect.any(String));
});

const toggle = name => tree.root.findByProps({accessibilityLabel: `Block ${name}`}).props.onValueChange;

test('switching two apps quickly on the blocklist keeps both', async () => {
  await mount(<BlockedAppsScreen navigate={jest.fn()} />);
  const both = [toggle('Notes'), toggle('Maps')];
  await act(async () => both.forEach(f => f(true)));
  expect(api.setBlockedApps).toHaveBeenLastCalledWith(['a.notes', 'b.maps']);
});

test('a refused change is undone without undoing the one after it', async () => {
  api.getBlockedApps.mockResolvedValue(['a.notes']);
  await mount(<BlockedAppsScreen navigate={jest.fn()} />);
  let refuse;
  api.setBlockedApps.mockReturnValueOnce(new Promise((_, no) => (refuse = no)));
  const both = [toggle('Notes'), toggle('Maps')];
  await act(async () => both.forEach(f => f()));
  await act(async () => refuse(Object.assign(new Error('Strict'), {code: 'ERR_STRICT'})));
  const on = tree.root.findAllByType(Switch).filter(s => s.props.value).map(s => s.props.accessibilityLabel);
  expect(on).toEqual(expect.arrayContaining(['Block Notes', 'Block Maps']));
  expect(Alert.alert).toHaveBeenCalledWith('Strict mode', 'Strict');
});

test('distracting apps that could not be blocked go back, an app switched meanwhile stays', async () => {
  api.getInstalledApps.mockResolvedValue([...APPS, {packageName: 'com.instagram.android', appName: 'Instagram'}]);
  await mount(<BlockedAppsScreen navigate={jest.fn()} />);
  let refuse;
  api.setBlockedApps.mockReturnValueOnce(new Promise((_, no) => (refuse = no)));
  const add = tree.root.findAll(n => n.props.onPress
    && n.findAllByType(Text).some(t => t.props.children === 'Block common distracting apps')).pop();
  // Not awaited inside: it only ends when saving does.
  await act(async () => {
    add.props.onPress();
  });
  await act(async () => toggle('Notes')());
  await act(async () => refuse(new Error('disk full')));
  const on = tree.root.findAllByType(Switch).filter(s => s.props.value).map(s => s.props.accessibilityLabel);
  expect([...new Set(on)]).toEqual(['Blocking enabled', 'Block Notes']);
});

test('during a focus timer, home follows the mode underneath', async () => {
  // Evening turns into Sleep at 22:30 while the timer keeps showing Focus.
  const settings = {...DEFAULT_SETTINGS, modeBlocks: {sleep: ['a.notes']}};
  await mount(home({settings, now: new Date(2026, 10, 30, 22, 0)}));
  expect(texts()).toContain('Notes');
  act(() => tree.update(home({settings, now: new Date(2026, 10, 30, 22, 30)})));
  expect(texts()).not.toContain('Notes');
});
