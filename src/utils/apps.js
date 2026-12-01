import {launchApp, launchProfileApp} from './nativeApi';

// Opens an app from the list, in its own profile (personal or work).
export const openApp = app =>
  app.work
    ? launchProfileApp(app.packageName, app.className, app.user)
    : launchApp(app.packageName);

// A work-profile copy of an app has the same package, so lists key by profile too.
export const appKey = app => (app.work ? `${app.packageName}@${app.user}` : app.packageName);
