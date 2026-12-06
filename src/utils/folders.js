// Folders in the app list: settings.folders = [{id, name, apps: [package], blocked}].

export const folderOf = (folders, pkg) => folders.find(f => f.apps.includes(pkg)) || null;

// Takes the app out of any folder, then puts it in folderId (null: none).
export function moveToFolder(folders, pkg, folderId) {
  return folders.map(f => {
    const apps = f.apps.filter(p => p !== pkg);
    if (f.id === folderId) apps.push(pkg);
    return {...f, apps};
  });
}

export function addFolder(folders, name, now = Date.now()) {
  const id = `f${now.toString(36)}`;
  return {folders: [...folders, {id, name: name.trim() || 'Folder', apps: [], blocked: false}], id};
}

export const updateFolder = (folders, id, patch) =>
  folders.map(f => (f.id === id ? {...f, ...patch} : f));

export const removeFolder = (folders, id) => folders.filter(f => f.id !== id);

// The blocklist after blocking (on) or unblocking (off) every app in a folder.
export function blocklistForFolder(blocked, folder, on) {
  const next = new Set(blocked);
  folder.apps.forEach(p => (on ? next.add(p) : next.delete(p)));
  return next;
}
