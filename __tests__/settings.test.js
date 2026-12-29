import React from 'react';
import AppPickerSheet from '../src/components/AppPickerSheet';
import PressScale from '../src/components/PressScale';
import {Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import {
  DEFAULT_SETTINGS,
  parseSettings,
  withNames,
  textStyle,
} from '../src/utils/settings';
import {swipeDirection} from '../src/screens/HomeScreen';
import HomeScreen from '../src/screens/HomeScreen';
import SettingsScreen from '../src/screens/SettingsScreen';
import ModeScheduleSheet from '../src/components/ModeScheduleSheet';
import ModeSheet from '../src/components/ModeSheet';
import {SheetRow} from '../src/components/BottomSheet';
import {MODES} from '../src/utils/modes';
import {launchApp, openDefault, pickTime} from '../src/utils/nativeApi';

jest.mock('../src/utils/nativeApi', () => ({
  getInstalledApps: jest.fn(() =>
    Promise.resolve([
      {packageName: 'a.notes', appName: 'Notes'},
      {packageName: 'b.mail', appName: 'Mail'},
      {packageName: 'c.maps', appName: 'Maps'},
    ]),
  ),
  getBlockedApps: jest.fn(() => Promise.resolve([])),
  isBlockingEnabled: jest.fn(() => Promise.resolve(true)),
  getPermissionStatus: jest.fn(() => Promise.resolve({usageStats: true, overlay: true})),
  startBlockerService: jest.fn(() => Promise.resolve()),
  launchApp: jest.fn(() => Promise.resolve()),
  pickTime: jest.fn(),
  openDefault: jest.fn(() => Promise.resolve()),
  isAccessibilityEnabled: jest.fn(() => Promise.resolve(false)),
  isNotificationAccessEnabled: jest.fn(() => Promise.resolve(false)),
  getFilteredNotifications: jest.fn(() => Promise.resolve([])),
  canSetGrayscale: jest.fn(() => Promise.resolve(false)),
}));

const texts = tree => tree.root.findAllByType(Text).map(t => [].concat(t.props.children).join(''));
const flush = () => act(() => new Promise(r => setImmediate(r)));

test('bad or missing saved settings fall back to the defaults', () => {
  expect(parseSettings(null)).toEqual(DEFAULT_SETTINGS);
  expect(parseSettings('not json')).toEqual(DEFAULT_SETTINGS);
  expect(parseSettings('[1]')).toEqual(DEFAULT_SETTINGS);
  expect(parseSettings('{"font":"serif"}').font).toBe('serif');
});

test('settings of the wrong type fall back one by one instead of crashing every start', () => {
  const raw = {hidden: null, names: 'x', homeApps: 3, folders: {}, clockApp: 7, font: 'mono', textScale: '2'};
  expect(parseSettings(JSON.stringify(raw))).toEqual({...DEFAULT_SETTINGS, font: 'mono', guideDone: true});
  expect(parseSettings('{"homeApps":["a"],"clockApp":"c"}')).toMatchObject({homeApps: ['a'], clockApp: 'c'});
});

test('the app picker drops uninstalled apps, which could never be unticked', async () => {
  const onPick = jest.fn();
  const apps = [{packageName: 'a', appName: 'Alpha'}];
  const picker = visible => (
    <AppPickerSheet visible={visible} multi max={2} apps={apps} selected={['gone', 'a']} onPick={onPick} />
  );
  let tree;
  await act(async () => {
    tree = renderer.create(picker(true));
  });
  const done = () => tree.root.findAllByType(PressScale).slice(-1)[0];
  act(() => done().props.onPress());
  expect(onPick).toHaveBeenCalledWith(['a']);
  // Closing keeps the content until the sheet has slid away.
  act(() => tree.update(<AppPickerSheet visible={false} title="" apps={[]} />));
  expect(texts(tree)).toContain('Alpha');
  act(() => tree.unmount());
});

test('renamed apps use the new name and sort by it', () => {
  const apps = [
    {packageName: 'a', appName: 'Alpha'},
    {packageName: 'b', appName: 'Beta'},
  ];
  expect(withNames(apps, {b: 'Aardvark'}).map(a => a.appName)).toEqual(['Aardvark', 'Alpha']);
});

test('text style applies the font and size', () => {
  expect(textStyle({font: 'serif', textScale: 1.3}, 20)).toEqual({
    fontSize: 26,
    fontFamily: 'serif',
  });
  expect(textStyle(DEFAULT_SETTINGS, 20)).toEqual({fontSize: 20, fontFamily: 'Marcellus'});
});

test('swipes are read by their main direction', () => {
  expect(swipeDirection(0, -100)).toBe('up');
  expect(swipeDirection(120, 10)).toBe('right');
  expect(swipeDirection(-120, 10)).toBe('left');
  expect(swipeDirection(30, 20)).toBeNull();
  expect(swipeDirection(0, 100)).toBeNull();
});

test('home shows chosen apps by their new names, and the clock opens the clock app', async () => {
  const settings = {
    ...DEFAULT_SETTINGS,
    homeApps: ['c.maps', 'a.notes'],
    names: {'c.maps': 'Directions'},
    clockApp: 'x.clock',
  };
  let tree;
  act(() => {
    tree = renderer.create(
      <HomeScreen
        navigate={jest.fn()}
        mode={MODES.focus}
        scheduledKey="focus"
        now={new Date(2026, 11, 1, 9, 5)}
        onPickMode={jest.fn()}
        settings={settings}
      />,
    );
  });
  await flush();
  const t = texts(tree);
  expect(t).toEqual(expect.arrayContaining(['Directions', 'Notes', 'Settings']));
  expect(t).not.toContain('Mail');
  const clock = tree.root.findAll(n => n.props.accessibilityHint === 'Opens the clock app')[0];
  await act(async () => clock.props.onPress());
  expect(launchApp).toHaveBeenCalledWith('x.clock');
  expect(openDefault).not.toHaveBeenCalled();
  act(() => tree.unmount());
});

test('settings opens on a short list, and each page shows its options', async () => {
  let tree;
  act(() => {
    tree = renderer.create(<SettingsScreen navigate={jest.fn()} settings={DEFAULT_SETTINGS} />);
  });
  await flush();
  const press = label =>
    act(() =>
      tree.root.findAll(n => n.type === PressScale && n.props.accessibilityLabel === label)[0].props.onPress(),
    );
  const pages = {
    Blocking: ['Mode schedule', 'Strict mode', 'Essential apps only'],
    'Home screen': ['Home screen apps', 'Automatic', 'Swipe up', 'All apps', 'Clock app', 'System default', 'Hidden apps'],
    Look: ['Font', 'Royal', 'Text size', 'Default', '12-hour clock', 'Screen rotation'],
    Distractions: ['Time today', 'Grayscale'],
  };
  expect(texts(tree)).toEqual(
    expect.arrayContaining(['Blocklist', ...Object.keys(pages), 'Permissions and setup', 'Setup guide']),
  );
  Object.entries(pages).forEach(([page, rows]) => {
    press(page);
    expect(texts(tree)).toEqual(expect.arrayContaining(rows));
    expect(texts(tree)).not.toContain('Setup guide');
    press('Back to settings');
  });
  expect(texts(tree)).toContain('Setup guide');
  // A row that is a switch says so, and whether it is on, to TalkBack.
  press('Look');
  const clock = tree.root.findAll(n => n.type === PressScale && n.props.accessibilityLabel === '12-hour clock')[0];
  expect(clock.props).toMatchObject({accessibilityRole: 'switch', accessibilityState: {checked: false}});
  act(() => tree.unmount());
});

test('the schedule editor saves the selected day and preserves the other days', async () => {
  const schedule = DEFAULT_SETTINGS.modeSchedule;
  const onSave = jest.fn();
  let tree;
  await act(async () => {
    tree = renderer.create(<ModeScheduleSheet schedule={schedule} onSave={onSave} onClose={jest.fn()} />);
  });
  const control = (label, handler) => tree.root.findAll(node =>
    node.props.accessibilityLabel === label && typeof node.props[handler] === 'function',
  )[0];
  act(() => control('Monday', 'onPress').props.onPress());
  pickTime.mockResolvedValueOnce(510);
  await act(async () => control('Focus start time: 09:00', 'onPress').props.onPress());
  // Cancelling the picker keeps the time.
  pickTime.mockResolvedValueOnce(-1);
  await act(async () => control('Focus end time: 18:00', 'onPress').props.onPress());
  const save = tree.root
    .findAllByType(PressScale)
    .find(b => b.findAllByType(Text).some(t => t.props.children === 'Save schedule'));
  await act(async () => save.props.onPress());
  expect(onSave).toHaveBeenCalledWith(schedule.map((day, i) =>
    i === 1 ? {...day, focus: [510, 1080]} : day,
  ));
  act(() => tree.unmount());
});

test('the last successful focus duration is the first timer choice', async () => {
  const {focusMinutes} = parseSettings('{"focusMinutes":50}');
  const onStartTimer = jest.fn();
  let tree;
  await act(async () => {
    tree = renderer.create(
      <ModeSheet visible current="focus" scheduled="focus" preferredMinutes={focusMinutes} onStartTimer={onStartTimer} />,
    );
  });
  const rows = tree.root.findAllByType(SheetRow);
  expect(rows.map(row => row.props.label)).toEqual(['Focus for 50 minutes', 'Focus for 25 minutes']);
  act(() => rows[0].props.onPress());
  expect(onStartTimer).toHaveBeenCalledWith(50);
  act(() => tree.unmount());
});
