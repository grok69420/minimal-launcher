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
// Unblocking leaves the apps that were blocked before the folder was: added
// lists the others (folders blocked by older versions don't have it).
export function blocklistForFolder(blocked, folder, on) {
  const next = new Set(blocked);
  folder.apps.forEach(p => {
    if (on) next.add(p);
    else if (!folder.added || folder.added.includes(p)) next.delete(p);
  });
  return next;
}
export const addedByFolder = (blocked, folder) => folder.apps.filter(p => !blocked.has(p));
