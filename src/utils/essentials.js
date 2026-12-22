import {ESSENTIALS} from './favourites';
import {withNames} from './settings';

// "Essential apps only": the user picks the apps they need and every other
// app is hidden here and blocked by the native service (EssentialApps.kt).
// Native marks the apps that always stay (calls, alarms, settings).
export const isLeftOut = (app, settings) =>
  !!settings.essentialOnly &&
  !app.always &&
  !settings.essentialApps.includes(app.packageName);

// Apps the picker offers: one entry per package (a work-only app counts),
// without those that always stay or that the blocklist blocks anyway.
export function pickable(apps, blocked, names) {
  const seen = new Set(blocked);
  const list = apps.filter(a => {
    if (a.always || seen.has(a.packageName)) return false;
    seen.add(a.packageName);
    return true;
  });
  return withNames(list, names);
}

// What is ticked the first time: home screen apps, messages, camera, maps.
export function suggestEssentials(apps, homeApps) {
  const offered = new Set(apps.map(a => a.packageName));
  return [...new Set([...(homeApps || []), ...ESSENTIALS.flat()])].filter(p => offered.has(p));
}
