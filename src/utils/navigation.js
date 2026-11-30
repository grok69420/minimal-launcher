// Where the phone's Back button goes from each screen. null means stay put:
// a launcher's home screen must never exit.
const BACK_TARGETS = {
  home: null,
  // Setting a PIN is started from the blocklist, so Back returns there,
  // same as the Cancel button.
  pinSet: 'blocked',
};

export function backTarget(screen) {
  return screen in BACK_TARGETS ? BACK_TARGETS[screen] : 'home';
}

// Sent by MainActivity when the Home button is pressed while the launcher
// is already open.
export const HOME_PRESSED_EVENT = 'launcherHomePressed';
