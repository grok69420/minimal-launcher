import React from 'react';
import {Switch, Text} from 'react-native';
import PressScale from '../src/components/PressScale';
import renderer, {act} from 'react-test-renderer';
import PinPad from '../src/components/PinPad';
import BlockedAppsScreen from '../src/screens/BlockedAppsScreen';
import PermissionsScreen from '../src/screens/PermissionsScreen';

jest.mock('../src/utils/nativeApi', () => ({
  getInstalledApps: jest.fn(() =>
    Promise.resolve([
      {packageName: 'x.social', appName: 'Social'},
      {packageName: 'a.notes', appName: 'Notes'},
    ]),
  ),
  getBlockedApps: jest.fn(() => Promise.resolve(['x.social'])),
  setBlockedApps: jest.fn(() => Promise.resolve()),
  isBlockingEnabled: jest.fn(() => Promise.resolve(true)),
  setBlockingEnabled: jest.fn(() => Promise.resolve()),
  hasPin: jest.fn(() => Promise.resolve(false)),
  getPermissionStatus: jest.fn(() =>
    Promise.resolve({usageStats: true, overlay: false}),
  ),
  startBlockerService: jest.fn(() => Promise.resolve()),
}));

const flush = () => act(() => new Promise(r => setImmediate(r)));
const mounted = [];
const render = el => {
  let tree;
  act(() => {
    tree = renderer.create(el);
  });
  mounted.push(tree);
  return tree;
};
afterEach(() => act(() => mounted.splice(0).forEach(t => t.unmount())));
// Every button and switch must say what it does to TalkBack.
const unlabelled = tree =>
  [...tree.root.findAllByType(PressScale), ...tree.root.findAllByType(Switch)]
    .filter(n => n.props.accessible !== false)
    .filter(n => {
      if (n.props.accessibilityLabel) return false;
      const texts = n.findAll(c => typeof c.props.children === 'string');
      return texts.length === 0;
    });

// TalkBack jumps between these.
const headings = tree =>
  tree.root
    .findAll(n => n.type === Text && n.props.accessibilityRole === 'header')
    .map(n => n.props.children);

test('PIN pad keys are labelled buttons and the blank cell is not a button', () => {
  const tree = render(<PinPad title="t" onComplete={jest.fn()} resetSignal={0} />);
  const keys = tree.root.findAllByType(PressScale);
  const labels = keys.map(k => k.props.accessibilityLabel);
  expect(labels).toEqual(['1', '2', '3', '4', '5', '6', '7', '8', '9', '0', 'Delete']);
  keys.forEach(k => expect(k.props.accessibilityRole).toBe('button'));
  const dots = tree.root.findByProps({accessibilityLabel: '0 of 4 digits entered'});
  // Read out as each digit goes in.
  expect(dots.props.accessibilityLiveRegion).toBe('polite');
});

test('blocklist switches say which app they block', async () => {
  const tree = render(<BlockedAppsScreen navigate={jest.fn()} />);
  await flush();
  const labels = tree.root.findAllByType(Switch).map(s => s.props.accessibilityLabel);
  expect(labels).toEqual(
    expect.arrayContaining(['Blocking enabled', 'Block Social', 'Block Notes']),
  );
  expect(unlabelled(tree)).toHaveLength(0);
  expect(headings(tree)).toEqual(expect.arrayContaining(['Blocklist', 'When to block']));
});

test('permission buttons name the permission they grant', async () => {
  const tree = render(<PermissionsScreen navigate={jest.fn()} />);
  await flush();
  expect(tree.root.findByProps({accessibilityLabel: 'Grant Display Over Other Apps'})).toBeTruthy();
  expect(tree.root.findByProps({accessibilityLabel: 'Usage Access granted'})).toBeTruthy();
  expect(unlabelled(tree)).toHaveLength(0);
});
