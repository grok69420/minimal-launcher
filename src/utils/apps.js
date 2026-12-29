import {Alert} from 'react-native';
import {launchApp, launchProfileApp} from './nativeApi';
import {reportTo} from './report';

// Opens an app from the list, in its own profile (personal or work). Says so if
// it won't open: a tap that does nothing looks like a broken launcher.
export const openApp = (app, context) =>
  (app.work
    ? launchProfileApp(app.packageName, app.className, app.user)
    : launchApp(app.packageName)
  ).catch(error => {
    reportTo(context)(error);
    Alert.alert(`Couldn’t open ${app.appName}`, 'It may have been removed or turned off.');
  });

// A work-profile copy of an app has the same package, so lists key by profile too.
export const appKey = app => (app.work ? `${app.packageName}@${app.user}` : app.packageName);
