import {getInstalledApps, getBlockedApps, setBlockedApps} from './nativeApi';

// The last app list and blocklist read from the phone. Native code sends new
// arrays each time, even when nothing changed. These keep the same array until
// something does, so screens can skip redrawing, and a screen that opens again
// can start with what was there instead of an empty list.
// Treat the arrays as read-only: every screen shares them.
let apps = [];
let blocked = [];

const sameApp = (a, b) =>
  a.packageName === b.packageName &&
  a.appName === b.appName &&
  a.className === b.className &&
  a.user === b.user &&
  !!a.work === !!b.work &&
  !!a.always === !!b.always;
const sameList = (a, b, same) => a.length === b.length && a.every((x, i) => same(x, b[i]));

export const knownApps = () => apps;
export const knownBlocked = () => blocked;

export const loadApps = () =>
  getInstalledApps().then(list => {
    if (!sameList(list, apps, sameApp)) apps = list;
    return apps;
  });

const keepBlocked = list => {
  if (!sameList(list, blocked, Object.is)) blocked = list;
  return blocked;
};
export const loadBlocked = () => getBlockedApps().then(keepBlocked);

// Rejects, like setBlockedApps, when strict mode refuses the change.
export const saveBlocked = list => setBlockedApps(list).then(() => keepBlocked(list));
