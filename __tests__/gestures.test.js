import {swipeDownIntent} from '../src/utils/gestures';
import {shouldFinish} from '../src/utils/motion';

test('a downward swipe closes the app list only at the top of the list or from the top of the screen', () => {
  // List scrolled down, swipe starts lower down: the list scrolls instead.
  expect(swipeDownIntent(0, 30, false, false)).toBe('pass');
  // List at its top: the swipe closes it.
  expect(swipeDownIntent(0, 30, false, true)).toBe('close');
  // Started in the top part of the screen: closes even when scrolled.
  expect(swipeDownIntent(0, 30, true, false)).toBe('close');
  // Upward and sideways swipes are left to the list.
  expect(swipeDownIntent(0, -30, true, true)).toBe('pass');
  expect(swipeDownIntent(40, 20, true, true)).toBe('pass');
  // Too small to tell yet.
  expect(swipeDownIntent(2, 4, true, true)).toBeNull();
});

test('a released drag finishes past a share of the panel or on a fling, else springs back', () => {
  expect(shouldFinish(300, 0, 800)).toBe(true);
  expect(shouldFinish(100, 0, 800)).toBe(false);
  expect(shouldFinish(40, 1500, 800)).toBe(true);
  expect(shouldFinish(400, -1500, 800)).toBe(false);
});
