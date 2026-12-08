import {Easing} from 'react-native-reanimated';

// One motion language for the whole app. Every animation here runs on the
// UI thread (Reanimated), so a busy JS thread can't make it stutter.

// Panels that follow the finger settle with a critically damped spring:
// no bounce, and a fling keeps its speed into the spring.
export const PANEL_SPRING = {damping: 32, stiffness: 320, mass: 1, overshootClamping: true};

// Small fades and rises (screen changes, backdrops).
export const FADE = {duration: 220, easing: Easing.out(Easing.cubic)};

// How far (as a share of the screen) or how fast (points per second) a
// drag must go before letting go opens or closes a panel.
export const DISTANCE_SHARE = 0.22;
export const FLING_SPEED = 900;

// Whether a released drag should finish (true) or spring back (false).
// moved and speed are positive in the direction that finishes the drag.
export function shouldFinish(moved, speed, size) {
  'worklet';
  if (speed > FLING_SPEED) return true;
  if (speed < -FLING_SPEED) return false;
  return moved > size * DISTANCE_SHARE;
}

// The top part of the screen where a downward swipe always closes the app
// list, even when the list isn't scrolled to the top.
export const TOP_ZONE_SHARE = 0.25;
