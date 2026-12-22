import {useSharedValue, withSpring} from 'react-native-reanimated';
import {scheduleOnRN} from 'react-native-worklets';
import {usePanGesture, GestureStateManager} from 'react-native-gesture-handler';
import {PANEL_SPRING, shouldFinish} from './motion';

// Movement (points) before a touch counts as a swipe one way or the other.
const SLOP = 10;

// Which way a touch that moved dx, dy should go: 'close' (a downward swipe
// that may close the panel), 'pass' (leave it to the list or the taps under
// it) or null (not sure yet). Exported for tests.
export function swipeDownIntent(dx, dy, inTopZone, atTop) {
  'worklet';
  if (Math.abs(dx) > SLOP && Math.abs(dx) > Math.abs(dy)) return 'pass';
  if (dy < -SLOP) return 'pass';
  if (dy > SLOP) return inTopZone || atTop ? 'close' : 'pass';
  return null;
}

// Swipe down to close a panel. The panel follows the finger (translate is
// how far it has moved down, in points). Letting go past a fifth of the
// panel, or with a fling, slides it away and then calls onClose; otherwise
// it springs back. A swipe only takes over when the list inside is at its
// top (scrollY <= 0) or the finger started in the top topZone points of the
// screen; any other swipe is left to the list. dragging (optional) reads
// 'list' from the first movement until the panel has settled.
export function useSwipeDownToClose({translate, size, onClose, scrollY, topZone = 0, dragging}) {
  const startX = useSharedValue(0);
  const startY = useSharedValue(0);
  const fromTop = useSharedValue(false);
  return usePanGesture({
    manualActivation: true,
    onTouchesDown: e => {
      'worklet';
      const t = e.allTouches[0];
      if (!t) return;
      startX.value = t.absoluteX;
      startY.value = t.absoluteY;
      fromTop.value = t.absoluteY < topZone;
    },
    onTouchesMove: e => {
      'worklet';
      const t = e.allTouches[0];
      if (!t) return;
      const atTop = !scrollY || scrollY.value <= 0;
      const intent = swipeDownIntent(
        t.absoluteX - startX.value,
        t.absoluteY - startY.value,
        fromTop.value,
        atTop,
      );
      if (intent === 'close') GestureStateManager.activate(e.handlerTag);
      else if (intent === 'pass') GestureStateManager.fail(e.handlerTag);
    },
    onUpdate: e => {
      'worklet';
      translate.value = Math.max(0, e.translationY - SLOP);
      if (dragging) dragging.value = 'list';
    },
    onDeactivate: e => {
      'worklet';
      const full = typeof size === 'number' ? size : size.value;
      const spring = {...PANEL_SPRING, velocity: e.velocityY};
      if (!e.canceled && shouldFinish(translate.value, e.velocityY, full)) {
        translate.value = withSpring(full, spring, done => {
          if (dragging) dragging.value = null;
          if (done) scheduleOnRN(onClose);
        });
      } else {
        translate.value = withSpring(0, spring, () => {
          if (dragging) dragging.value = null;
        });
      }
    },
  });
}
