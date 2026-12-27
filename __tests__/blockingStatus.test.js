import React from 'react';
import {Text} from 'react-native';
import PressScale from '../src/components/PressScale';
import renderer, {act} from 'react-test-renderer';
import AppPickerSheet from '../src/components/AppPickerSheet';
import PermissionsScreen from '../src/screens/PermissionsScreen';
import {
  getPermissionStatus,
  isBlockingEnabled,
  startBlockerService,
  getInstalledApps,
  getBlockedApps,
  getTempBlocks,
  launchApp,
} from '../src/utils/nativeApi';

jest.mock('../src/utils/nativeApi', () => ({
  getPermissionStatus: jest.fn(),
  isBlockingEnabled: jest.fn(),
  startBlockerService: jest.fn(),
  getInstalledApps: jest.fn(),
  getBlockedApps: jest.fn(),
  getTempBlocks: jest.fn(),
  launchApp: jest.fn(),
}));
jest.mock('../src/components/AppPickerSheet', () => () => null);
jest.mock('../src/utils/report', () => ({reportTo: () => jest.fn()}));

let tree;
const texts = () => tree.root.findAllByType(Text).map(t => t.props.children);
const granted = {usageStats: true, overlay: true};

beforeEach(() => {
  jest.clearAllMocks();
  getPermissionStatus.mockResolvedValue(granted);
  isBlockingEnabled.mockResolvedValue(true);
  startBlockerService.mockResolvedValue(true);
});

afterEach(async () => {
  if (tree) await act(async () => tree.unmount());
  tree = null;
});

async function renderPermissions() {
  function Screen() {
    const [step, setStep] = React.useState(null);
    return <PermissionsScreen navigate={jest.fn()} testStep={step} setTestStep={setStep} />;
  }
  await act(async () => {
    tree = renderer.create(<Screen />);
  });
}

test.each([
  ['paused', false, true, 'Blocking paused'],
  ['service start rejected', true, false, 'Blocking couldn’t start'],
  ['active', true, true, 'Blocking active'],
])('Permissions reports %s accurately', async (_, enabled, started, label) => {
  isBlockingEnabled.mockResolvedValue(enabled);
  if (!started) startBlockerService.mockRejectedValue(new Error('Test failure'));
  await renderPermissions();
  expect(texts()).toContain(label);
});

test('a missing permission prevents startup, even if the blocker was enabled', async () => {
  getPermissionStatus.mockResolvedValue({...granted, overlay: false});
  await renderPermissions();
  expect(texts()).toContain('Blocking permissions missing');
  expect(startBlockerService).not.toHaveBeenCalled();
});

test('a running focus timer keeps blocking active while the usual switch is paused', async () => {
  getPermissionStatus.mockResolvedValue({...granted, focusRunning: true});
  isBlockingEnabled.mockResolvedValue(false);
  await renderPermissions();
  expect(texts()).toContain('Blocking active');
});

test('the guided check only offers blocked personal apps and records the answer locally', async () => {
  getInstalledApps.mockResolvedValue([
    {packageName: 'app.a', appName: 'Chosen'},
    {packageName: 'app.b', appName: 'Unblocked'},
    {packageName: 'app.work', appName: 'Work', work: true},
  ]);
  getBlockedApps.mockResolvedValue(['app.a', 'app.work']);
  getTempBlocks.mockResolvedValue({});
  launchApp.mockResolvedValue(null);
  await renderPermissions();

  const button = label => tree.root.findAllByType(PressScale).find(node =>
    node.findAllByType(Text).some(t => t.props.children === label),
  );
  await act(async () => button('Test blocking').props.onPress());
  const picker = tree.root.findByType(AppPickerSheet);
  expect(picker.props.apps).toEqual([{packageName: 'app.a', appName: 'Chosen'}]);
  await act(async () => picker.props.onPick('app.a'));
  expect(launchApp).toHaveBeenCalledWith('app.a');
  expect(texts()).toContain('Did you see the block screen?');
  await act(async () => button('I saw it').props.onPress());
  expect(texts()).toContain('You saw the block screen. The check passed.');
});
