import {loadApps, loadBlocked} from '../src/utils/appList';
import {pickFavourites} from '../src/utils/favourites';
import {moveToFolder, removeFolder, updateFolder} from '../src/utils/folders';
import {parseScheduleTime, timeOfDay} from '../src/utils/modes';
import {getBlockedApps, getInstalledApps} from '../src/utils/nativeApi';
import {explainStrict} from '../src/utils/rules';
import {parseSettings} from '../src/utils/settings';
import {duration} from '../src/utils/usage';

jest.mock('../src/utils/nativeApi', () => ({
  getInstalledApps: jest.fn(),
  getBlockedApps: jest.fn(),
}));

// Each of these let a fault put into the code on purpose go unnoticed.

test('the app list is replaced when anything about an app changes, and only then', async () => {
  const app = {packageName: 'a', appName: 'A', className: 'Main', user: 0, work: false, always: false};
  const load = list => {
    getInstalledApps.mockResolvedValue(list);
    return loadApps();
  };
  let shown = await load([app]);
  expect(await load([{...app}])).toBe(shown);
  const changes = [{packageName: 'b'}, {appName: 'B'}, {className: 'Other'}, {user: 10}, {work: true}, {always: true}];
  for (const change of changes) {
    const next = [{...app, ...change}];
    expect(await load(next)).toBe(next);
    shown = await load([app]);
  }
  const second = {...app, packageName: 'z'};
  await load([app, second]);
  const renamed = [app, {...second, appName: 'Z'}];
  expect(await load(renamed)).toBe(renamed);
});

test('the blocklist keeps its array until it changes', async () => {
  getBlockedApps.mockResolvedValueOnce(['a']).mockResolvedValueOnce(['a']).mockResolvedValueOnce(['b']);
  const first = await loadBlocked();
  expect(await loadBlocked()).toBe(first);
  expect(await loadBlocked()).toEqual(['b']);
});

test('changing one folder leaves the others alone', () => {
  const folders = [{id: '1', name: 'One', apps: ['a', 'b']}, {id: '2', name: 'Two', apps: ['c']}];
  expect(moveToFolder(folders, 'a', '2').map(f => f.apps)).toEqual([['b'], ['c', 'a']]);
  expect(updateFolder(folders, '2', {name: 'New'}).map(f => f.name)).toEqual(['One', 'New']);
  expect(removeFolder(folders, '1')).toEqual([folders[1]]);
});

test('home never gets more favourites than asked for', () => {
  const apps = ['com.android.dialer', 'com.android.mms', 'x'].map(packageName => ({packageName}));
  expect(pickFavourites(apps, new Set(), 1)).toEqual([apps[0]]);
  expect(pickFavourites(apps, new Set(), 2)).toEqual([apps[0], apps[1]]);
});

test('times are read and shown to the minute', () => {
  expect(timeOfDay(new Date(2026, 10, 30, 18, 5), true)).toBe('6:05 PM');
  expect(parseScheduleTime('23:59')).toBe(1439);
  expect(parseScheduleTime(' 05:09 ')).toBe(309);
  expect(parseScheduleTime('105:09')).toBeNull();
  expect(parseScheduleTime('05:091')).toBeNull();
  expect(duration(60000)).toBe('1 min');
});

test('a picked mode that is not whole is dropped, "none" for an app is kept', () => {
  expect(parseSettings('{"pickedMode":{"mode":"focus"}}').pickedMode).toBeNull();
  expect(parseSettings('{"pickedMode":{"mode":5,"until":0}}').pickedMode).toBeNull();
  expect(parseSettings('{"homeApps":[],"clockApp":5,"font":null}')).toMatchObject({homeApps: [], clockApp: null, font: parseSettings(null).font});
});

test('only a strict mode refusal is explained as one', () => {
  expect(explainStrict(new Error('disk full'))).toBe(false);
  expect(explainStrict(null)).toBe(false);
});
