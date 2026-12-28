import {
  folderOf,
  moveToFolder,
  addFolder,
  updateFolder,
  removeFolder,
  blocklistForFolder,
  addedByFolder,
} from '../src/utils/folders';
import {appKey} from '../src/utils/apps';

test('an app is in one folder at most', () => {
  let {folders, id} = addFolder([], ' Social ', 1);
  expect(folders).toEqual([{id, name: 'Social', apps: [], blocked: false}]);
  const second = addFolder(folders, '', 2);
  folders = second.folders;
  folders = moveToFolder(folders, 'x', id);
  expect(folderOf(folders, 'x').id).toBe(id);
  folders = moveToFolder(folders, 'x', second.id);
  expect(folderOf(folders, 'x').name).toBe('Folder');
  expect(folders[0].apps).toEqual([]);
  folders = moveToFolder(folders, 'x', null);
  expect(folderOf(folders, 'x')).toBeNull();
});

test('blocking a folder blocks its apps, unblocking takes them off', () => {
  const folder = {id: 'f', name: 'F', apps: ['a', 'b'], blocked: false};
  const on = blocklistForFolder(new Set(['z']), folder, true);
  expect([...on].sort()).toEqual(['a', 'b', 'z']);
  expect([...blocklistForFolder(on, folder, false)]).toEqual(['z']);
});

test('unblocking a folder leaves apps that were blocked before it', () => {
  const folder = {id: 'f', name: 'F', apps: ['a', 'b'], blocked: false};
  const before = new Set(['a']);
  const added = addedByFolder(before, folder);
  expect(added).toEqual(['b']);
  const on = blocklistForFolder(before, folder, true);
  expect([...blocklistForFolder(on, {...folder, added}, false)]).toEqual(['a']);
});

test('folders can be renamed and removed', () => {
  const folders = [{id: 'f', name: 'F', apps: [], blocked: false}];
  expect(updateFolder(folders, 'f', {name: 'G'})[0].name).toBe('G');
  expect(removeFolder(folders, 'f')).toEqual([]);
});

test('work apps get their own list key', () => {
  expect(appKey({packageName: 'a'})).toBe('a');
  expect(appKey({packageName: 'a', work: true, user: 10})).toBe('a@10');
});
