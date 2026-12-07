import {Alert} from 'react-native';
import {openAccessibilitySettings, openNotificationAccessSettings} from './nativeApi';
import {reportTo} from './report';

// Google Play requires a prominent disclosure and an explicit "Agree" before
// sending the user to switch on an accessibility service or notification access.
// Every entry point to those settings goes through these two functions.

export const ACCESSIBILITY_DISCLOSURE =
  'Minimal Launcher uses the Accessibility service for three things you switch on yourself: ' +
  'double-tap to lock the screen, blocking YouTube Shorts and Instagram Reels, and blocking ' +
  'websites you chose in Chrome, Firefox, Brave, Edge, Samsung Internet and DuckDuckGo.\n\n' +
  'It only looks at those apps. It reads the screen ids that show a short video and the web ' +
  "address in the browser's address bar, and then goes back, goes home or locks the screen. " +
  'Nothing it reads is stored, sent off your phone or shared.';

export const NOTIFICATION_DISCLOSURE =
  'Minimal Launcher uses notification access to hide notifications from apps you did not allow ' +
  'while a focus mode is on.\n\n' +
  'It reads the app, title and text of each hidden notification so you can see them later in ' +
  'Settings. They stay on your phone, are never sent or shared, and you can clear them at any time.';

const ask = (title, message, onAgree) =>
  Alert.alert(title, message, [
    {text: 'Not now', style: 'cancel'},
    {text: 'Agree', onPress: onAgree},
  ]);

export const askAccessibility = where =>
  ask('Accessibility helper', ACCESSIBILITY_DISCLOSURE, () =>
    openAccessibilitySettings().catch(reportTo(where)),
  );

export const askNotificationAccess = where =>
  ask('Notification access', NOTIFICATION_DISCLOSURE, () =>
    openNotificationAccessSettings().catch(reportTo(where)),
  );
