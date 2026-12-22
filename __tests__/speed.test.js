import React from 'react';
import {Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import App from '../App';
import AppDrawerScreen from '../src/screens/AppDrawerScreen';
import * as layout from '../src/utils/homeLayout';
import {knownApps, knownBlocked, loadApps, loadBlocked, saveBlocked} from '../src/utils/appList';
import {getInstalledApps, getTempBlocks, setBlockedApps} from '../src/utils/nativeApi';

jest.mock('react-native-safe-area-context', () => ({
  SafeAreaProvider: ({children}) => children,
  useSafeAreaInsets: () => ({top: 0, bottom: 0, left: 0, right: 0}),
}));
// Like the phone, each call returns a new array.
jest.mock('../src/utils/nativeApi', () => ({
  getSetting: jest.fn(() => Promise.resolve('{}')),
  setSetting: jest.fn(() => Promise.resolve(true)),
  setRotation: jest.fn(() => Promise.resolve(true)),
  getFocusState: jest.fn(() => Promise.resolve({focusUntil: 0})),
  getUsageToday: jest.fn(() => Promise.resolve({})),
  getTempBlocks: jest.fn(() => Promise.resolve({})),
  getInstalledApps: jest.fn(() => Promise.resolve([{packageName: 'a.notes', appName: 'Notes'}])),
  getBlockedApps: jest.fn(() => Promise.resolve(['a.old'])),
  setBlockedApps: jest.fn(() => Promise.resolve()),
  isBlockingEnabled: jest.fn(() => Promise.resolve(true)),
  getPermissionStatus: jest.fn(() => Promise.resolve({usageStats: true, overlay: true})),
  startBlockerService: jest.fn(() => Promise.resolve()),
}));

const flush = () => act(() => new Promise(r => setImmediate(r)));
let tree;
const drawer = () => tree.root.findByType(AppDrawerScreen);
const texts = node => node.findAllByType(Text).map(t => t.props.children);

afterEach(async () => {
  if (tree) await act(async () => tree.unmount());
  tree = null;
  jest.restoreAllMocks();
});

test('reading the same apps again keeps the same list, so nothing redraws', async () => {
  const first = await loadApps();
  expect(await loadApps()).toBe(first);
  expect(knownApps()).toBe(first);
  getInstalledApps.mockResolvedValueOnce([{packageName: 'a.notes', appName: 'Notes 2'}]);
  expect((await loadApps())[0].appName).toBe('Notes 2');
});

test('a refused blocklist change is not remembered', async () => {
  await loadBlocked();
  await saveBlocked(['a.notes']);
  expect(knownBlocked()).toEqual(['a.notes']);
  setBlockedApps.mockRejectedValueOnce(new Error('strict'));
  await expect(saveBlocked([])).rejects.toThrow('strict');
  expect(knownBlocked()).toEqual(['a.notes']);
});

test('opening the app list does not redraw the home screen', async () => {
  await act(async () => {
    tree = renderer.create(<App />);
  });
  await flush();
  const homeDraws = jest.spyOn(layout, 'homeLayout');
  await act(async () => drawer().props.navigate('drawer'));
  await flush();
  expect(drawer().props.visible).toBe(true);
  expect(homeDraws).not.toHaveBeenCalled();
});

test('a timed block counts down while the app list stays open', async () => {
  jest.useFakeTimers({doNotFake: ['setImmediate', 'queueMicrotask']});
  try {
    getTempBlocks.mockResolvedValue({'a.notes': Date.now() + 5 * 60000});
    await act(async () => {
      tree = renderer.create(<App />);
    });
    await act(async () => drawer().props.navigate('drawer'));
    await flush();
    expect(texts(drawer())).toContain('5 min');
    await act(async () => jest.advanceTimersByTime(2 * 60000 + 100));
    expect(texts(drawer())).toContain('3 min');
  } finally {
    jest.useRealTimers();
  }
});
