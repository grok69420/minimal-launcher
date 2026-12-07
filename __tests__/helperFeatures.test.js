import React from 'react';
import {Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import SettingsScreen from '../src/screens/SettingsScreen';
import {DEFAULT_SETTINGS} from '../src/utils/settings';
import {MODES} from '../src/utils/modes';

// The main build has no accessibility helper or notification filter (Play
// Protect blocks browser installs of apps that declare them). Settings must
// hide those rows there and show them in the full build.
let mockHelper = false;
jest.mock('../src/utils/nativeApi', () => ({
  get HELPER_FEATURES() {
    return mockHelper;
  },
  getInstalledApps: jest.fn(() => Promise.resolve([])),
  isAccessibilityEnabled: jest.fn(() => Promise.resolve(false)),
  isNotificationAccessEnabled: jest.fn(() => Promise.resolve(false)),
  getFilteredNotifications: jest.fn(() => Promise.resolve([])),
  canSetGrayscale: jest.fn(() => Promise.resolve(false)),
}));

const renderSettings = async helper => {
  mockHelper = helper;
  let tree;
  act(() => {
    tree = renderer.create(
      <SettingsScreen navigate={jest.fn()} mode={MODES.evening} settings={DEFAULT_SETTINGS} />,
    );
  });
  await act(() => new Promise(r => setImmediate(r)));
  const t = tree.root.findAllByType(Text).map(n => [].concat(n.props.children).join(''));
  act(() => tree.unmount());
  return t;
};

const HELPER_ROWS = ['Double-tap to lock', 'Block short videos', 'Accessibility helper', 'Notification filter'];

test('main build hides the helper and notification filter settings', async () => {
  const t = await renderSettings(false);
  HELPER_ROWS.forEach(row => expect(t).not.toContain(row));
  expect(t.some(s => s.includes('in the full build'))).toBe(true);
});

test('full build shows the helper and notification filter settings', async () => {
  const t = await renderSettings(true);
  HELPER_ROWS.forEach(row => expect(t).toContain(row));
  expect(t.some(s => s.includes('in the full build'))).toBe(false);
});
