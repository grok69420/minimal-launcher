import React from 'react';
import {BackHandler, DeviceEventEmitter, Modal, Text, TextInput} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import App from '../App';
import AppDrawerScreen from '../src/screens/AppDrawerScreen';
import HomeScreen from '../src/screens/HomeScreen';
import BottomSheet from '../src/components/BottomSheet';
import {MODES} from '../src/utils/modes';
import {backTarget, HOME_PRESSED_EVENT} from '../src/utils/navigation';

jest.mock('react-native-safe-area-context', () => ({
  SafeAreaProvider: ({children}) => children,
  useSafeAreaInsets: () => ({top: 0, bottom: 0, left: 0, right: 0}),
}));

jest.mock('../src/utils/nativeApi', () => ({
  getSetting: jest.fn(() => Promise.resolve(null)),
  getFocusState: jest.fn(() => Promise.resolve({focusUntil: 0, strict: false})),
  setSetting: jest.fn(() => Promise.resolve(true)),
  getInstalledApps: jest.fn(() => Promise.resolve([{packageName: 'a.notes', appName: 'Notes'}])),
  getBlockedApps: jest.fn(() => Promise.resolve([])),
  setBlockedApps: jest.fn(() => Promise.resolve()),
  isBlockingEnabled: jest.fn(() => Promise.resolve(true)),
  getPermissionStatus: jest.fn(() => Promise.resolve({usageStats: true, overlay: true})),
  startBlockerService: jest.fn(() => Promise.resolve()),
  launchApp: jest.fn(() => Promise.resolve()),
  hasPin: jest.fn(() => Promise.resolve(false)),
}));

const flush = () => act(() => new Promise(r => setImmediate(r)));

// Collect Back handlers so the test can press Back like the phone does:
// the newest handler runs first, and Back is handled if any returns true.
let backHandlers = [];
beforeEach(() => {
  backHandlers = [];
  jest.spyOn(BackHandler, 'addEventListener').mockImplementation((_, fn) => {
    backHandlers.push(fn);
    return {remove: () => (backHandlers = backHandlers.filter(h => h !== fn))};
  });
});
let mounted = [];
afterEach(() => {
  act(() => mounted.forEach(t => t.unmount()));
  mounted = [];
  jest.restoreAllMocks();
});
const mount = el => {
  let tree;
  act(() => {
    tree = renderer.create(el);
  });
  mounted.push(tree);
  return tree;
};

const pressBack = () => {
  let handled = false;
  act(() => {
    handled = [...backHandlers].reverse().some(h => h());
  });
  return handled;
};
const pressButton = (tree, label) =>
  act(() =>
    tree.root
      .findAll(n => n.props.onPress && n.findAllByType(Text).some(t => t.props.children === label))[0]
      .props.onPress(),
  );
// The app list stays mounted under home; it is open when visible.
const onDrawer = tree => tree.root.findByType(AppDrawerScreen).props.visible;

test('Back target for every screen: home never exits, PIN setup returns to the blocklist', () => {
  expect(backTarget('home')).toBeNull();
  expect(backTarget('drawer')).toBe('home');
  expect(backTarget('blocked')).toBe('home');
  expect(backTarget('permissions')).toBe('home');
  expect(backTarget('pinVerify')).toBe('home');
  expect(backTarget('pinSet')).toBe('blocked');
});

test('the drawer search does not open the keyboard by itself, so Back is not swallowed', async () => {
  const tree = mount(<App />);
  await flush();
  await pressButton(tree, 'All apps');
  await flush();
  expect(onDrawer(tree)).toBe(true);
  expect(tree.root.findByType(TextInput).props.autoFocus).toBeFalsy();
});

test('one Back press in the app drawer returns home, and Back on home is kept', async () => {
  const tree = mount(<App />);
  await flush();
  await pressButton(tree, 'All apps');
  await flush();
  expect(onDrawer(tree)).toBe(true);

  expect(pressBack()).toBe(true);
  await flush();
  expect(onDrawer(tree)).toBe(false);

  // On home, Back is still consumed so the launcher never closes.
  expect(pressBack()).toBe(true);
});

test('the Home button returns to the home screen from the drawer', async () => {
  const tree = mount(<App />);
  await flush();
  await pressButton(tree, 'All apps');
  await flush();
  expect(onDrawer(tree)).toBe(true);

  act(() => DeviceEventEmitter.emit(HOME_PRESSED_EVENT));
  await flush();
  expect(onDrawer(tree)).toBe(false);
});

test('the Home button closes the focus mode sheet', async () => {
  const props = {
    navigate: jest.fn(),
    mode: MODES.focus,
    scheduledKey: 'focus',
    now: new Date(2026, 10, 30, 9, 5),
    onPickMode: jest.fn(),
  };
  const tree = mount(<HomeScreen {...props} homePresses={0} />);
  await flush();
  act(() =>
    tree.root
      .findByProps({accessibilityLabel: `Focus mode: ${MODES.focus.name}. Change mode`})
      .props.onPress(),
  );
  expect(tree.root.findByType(Modal).props.visible).toBe(true);
  expect(tree.root.findByType(BottomSheet).props.visible).toBe(true);

  // The sheet slides out first, then the Modal goes away.
  act(() => tree.update(<HomeScreen {...props} homePresses={1} />));
  expect(tree.root.findByType(BottomSheet).props.visible).toBe(false);
});
