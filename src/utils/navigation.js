// The screens opened on the way here, oldest first; the last one is showing.
// Back returns to the one before it. A launcher's home screen must never
// exit, so the list always starts with 'home'.
export const HOME_ONLY = ['home'];

export function openScreen(stack, target) {
  if (target === 'home') return HOME_ONLY;
  // Already open further back: return to it instead of stacking a second one.
  const at = stack.indexOf(target);
  return at >= 0 ? stack.slice(0, at + 1) : [...stack, target];
}

export const goBack = stack => (stack.length > 1 ? stack.slice(0, -1) : HOME_ONLY);

// Sent by MainActivity when the Home button is pressed while the launcher
// is already open.
export const HOME_PRESSED_EVENT = 'launcherHomePressed';
