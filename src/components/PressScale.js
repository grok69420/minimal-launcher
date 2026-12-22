import React from 'react';
import {Pressable} from 'react-native';
import Animated, {
  useAnimatedStyle,
  useReducedMotion,
  useSharedValue,
  withTiming,
} from 'react-native-reanimated';
import {PRESS, PRESS_OPACITY, PRESS_SCALE} from '../utils/motion';

const AnimatedPressable = Animated.createAnimatedComponent(Pressable);

// A button that shrinks and dims slightly while a finger is on it. With
// Android's "Remove animations" on, it only dims.
// style must be an object or array, not Pressable's function form.
export default function PressScale({style, ...props}) {
  const pressed = useSharedValue(0);
  const reduced = useReducedMotion();

  const feedback = useAnimatedStyle(() => ({
    opacity: 1 - pressed.value * (1 - PRESS_OPACITY),
    transform: [{scale: reduced ? 1 : 1 - pressed.value * (1 - PRESS_SCALE)}],
  }));

  return (
    <AnimatedPressable
      {...props}
      onPressIn={() => {
        pressed.value = withTiming(1, PRESS);
      }}
      onPressOut={() => {
        pressed.value = withTiming(0, PRESS);
      }}
      style={[style, feedback]}
    />
  );
}
