import React from 'react';
import {Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import PressScale from '../src/components/PressScale';
import PermissionsScreen, {needsUnlockHelp, PERMISSIONS} from '../src/screens/PermissionsScreen';
import {getPermissionStatus, openAppInfo, openUsageStatsSettings} from '../src/utils/nativeApi';

jest.mock('../src/utils/nativeApi', () => ({
  getPermissionStatus: jest.fn(),
  isBlockingEnabled: jest.fn(() => Promise.resolve(true)),
  startBlockerService: jest.fn(() => Promise.resolve(true)),
  openAppInfo: jest.fn(() => Promise.resolve()),
  openUsageStatsSettings: jest.fn(() => Promise.resolve()),
}));
jest.mock('../src/components/AppPickerSheet', () => () => null);
jest.mock('../src/utils/report', () => ({reportTo: () => jest.fn()}));

const HELP = 'If Android says “App was denied access”';
let tree;
const shows = text => tree.root.findAllByType(Text).some(t => t.props.children === text);
const button = label =>
  tree.root
    .findAllByType(PressScale)
    .find(
      n => n.props.accessibilityLabel === label || n.findAllByType(Text).some(t => t.props.children === label),
    );

async function open(status) {
  getPermissionStatus.mockResolvedValue(status);
  await act(async () => {
    tree = renderer.create(<PermissionsScreen navigate={jest.fn()} />);
  });
}

afterEach(async () => {
  await act(async () => tree?.unmount());
  tree = null;
});

test('a phone that may refuse the permissions shows how to unlock them', async () => {
  await open({mayBeRestricted: true, usageStats: false, overlay: false});
  expect(shows(HELP)).toBe(true);
  await act(async () => button('Open App info').props.onPress());
  expect(openAppInfo).toHaveBeenCalled();
});

test('a store install or older Android never shows the unlock steps', async () => {
  await open({mayBeRestricted: false, usageStats: false, overlay: false});
  await act(async () => button('Grant Usage access').props.onPress());
  expect(openUsageStatsSettings).toHaveBeenCalled();
  expect(shows(HELP)).toBe(false);
});

test('once one is granted, the steps only return for one that was tried', async () => {
  await open({mayBeRestricted: true, usageStats: false, overlay: true});
  expect(shows(HELP)).toBe(false);
  await act(async () => button('Grant Usage access').props.onPress());
  expect(shows(HELP)).toBe(true);
  expect(needsUnlockHelp({mayBeRestricted: true, usageStats: true, overlay: true}, ['usageStats'])).toBe(false);
});

test('only the permission to give next has a filled button', async () => {
  const filled = () =>
    PERMISSIONS.filter(p => button(`Grant ${p.title}`)?.props.style.backgroundColor).map(p => p.key);
  await open({mayBeRestricted: false, usageStats: false, overlay: false});
  expect(filled()).toEqual(['usageStats']);
  await act(async () => tree.unmount());
  await open({mayBeRestricted: false, usageStats: true, overlay: false});
  expect(filled()).toEqual(['overlay']);
});
