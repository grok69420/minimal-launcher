import React, {useEffect} from 'react';
import Animated, {
  useSharedValue,
  useAnimatedStyle,
  withTiming,
  Easing,
} from 'react-native-reanimated';

// Subtle fade + rise on screen mount, run on the UI thread.
export default function FadeInView({children, style, offset = 12, duration = 220}) {
  const shown = useSharedValue(0);

  useEffect(() => {
    shown.value = withTiming(1, {duration, easing: Easing.out(Easing.cubic)});
  }, [shown, duration]);

  const animated = useAnimatedStyle(() => ({
    opacity: shown.value,
    transform: [{translateY: (1 - shown.value) * offset}],
  }));

  return <Animated.View style={[style, animated]}>{children}</Animated.View>;
}
