// Home-screen shortcuts. Until favourites can be edited, prefer everyday
// essentials if installed, then fill with other unblocked apps.
export const ESSENTIALS = [
  ['com.google.android.dialer', 'com.android.dialer', 'com.samsung.android.dialer'],
  [
    'com.google.android.apps.messaging',
    'com.samsung.android.messaging',
    'com.android.mms',
  ],
  [
    'com.google.android.GoogleCamera',
    'com.sec.android.app.camera',
    'com.android.camera',
    'com.android.camera2',
  ],
  ['com.google.android.apps.maps'],
];

export function pickFavourites(apps, blocked, count = 4) {
  const byPkg = new Map(apps.map(a => [a.packageName, a]));
  const chosen = [];
  ESSENTIALS.forEach(group => {
    const hit = group.find(p => byPkg.has(p) && !blocked.has(p));
    if (hit && chosen.length < count) chosen.push(byPkg.get(hit));
  });
  for (const a of apps) {
    if (chosen.length >= count) break;
    if (!blocked.has(a.packageName) && !chosen.includes(a)) chosen.push(a);
  }
  return chosen;
}
