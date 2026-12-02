import React from 'react';
import {Text, TextInput} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import HomeScreen from '../src/screens/HomeScreen';
import AppDrawerScreen from '../src/screens/AppDrawerScreen';
import {MODES} from '../src/utils/modes';

jest.mock('../src/utils/nativeApi', () => ({
  getInstalledApps: jest.fn(() =>
    Promise.resolve([
      {packageName: 'com.google.android.dialer', appName: 'Phone'},
      {packageName: 'x.social', appName: 'Social'},
      {packageName: 'a.notes', appName: 'Notes'},
    ]),
  ),
  getBlockedApps: jest.fn(() => Promise.resolve(['x.social'])),
  setBlockedApps: jest.fn(() => Promise.resolve()),
  isBlockingEnabled: jest.fn(() => Promise.resolve(true)),
  getPermissionStatus: jest.fn(() => Promise.resolve({usageStats: true, overlay: true})),
  startBlockerService: jest.fn(() => Promise.resolve()),
  launchApp: jest.fn(() => Promise.resolve()),
}));

const texts = tree =>
  tree.root.findAllByType(Text).map(t => [].concat(t.props.children).join(''));
const flush = () => act(() => new Promise(r => setImmediate(r)));

test('home shows the mode, the stacked clock and unblocked favourites only', async () => {
  let tree;
  act(() => {
    tree = renderer.create(
      <HomeScreen
        navigate={jest.fn()}
        mode={MODES.focus}
        scheduledKey="focus"
        now={new Date(2026, 10, 30, 9, 5)}
        onPickMode={jest.fn()}
      />,
    );
  });
  await flush();
  const t = texts(tree);
  expect(t).toEqual(expect.arrayContaining(['Focus · until 18:00', '09', '05', 'Active · 1 blocked']));
  expect(t).toEqual(expect.arrayContaining(['Phone', 'Notes']));
  expect(t).not.toContain('Social');
  act(() => tree.unmount());
});

test('drawer marks blocked apps and filters by search', async () => {
  let tree;
  act(() => {
    tree = renderer.create(<AppDrawerScreen navigate={jest.fn()} mode={MODES.evening} />);
  });
  await flush();
  expect(texts(tree)).toEqual(expect.arrayContaining(['Social', 'Blocked', '3 apps']));
  act(() => tree.root.findByType(TextInput).props.onChangeText('no'));
  expect(texts(tree)).toEqual(expect.arrayContaining(['Notes', '1 app']));
  expect(texts(tree)).not.toContain('Phone');
  act(() => tree.unmount());
});
