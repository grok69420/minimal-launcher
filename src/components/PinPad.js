import React, {useState, useEffect, useCallback} from 'react';
import {View, Text, StyleSheet, useWindowDimensions} from 'react-native';
import PressScale from './PressScale';
import Animated, {
  useAnimatedStyle,
  useSharedValue,
  withSequence,
  withTiming,
} from 'react-native-reanimated';
import {haptic} from '../utils/nativeApi';
import {colors, TITLE_FONT, TITLE_MAX_SCALE} from '../theme';

const DELETE = 'Delete';
const KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '', '0', DELETE];
const PIN_LENGTH = 4;
const SHAKE = {duration: 50};

export default function PinPad({
  title,
  subtitle,
  error,
  onComplete,
  resetSignal,
}) {
  // Sideways, the keys sit beside the text. Keys shrink to fit short screens
  // but stay big enough to tap.
  const {width, height} = useWindowDimensions();
  const wide = width > height && width >= 480;
  const keyHeight = Math.round(Math.min(72, Math.max(48, (height - (wide ? 150 : 400)) / 4)));
  const [digits, setDigits] = useState('');
  const shake = useSharedValue(0);
  const shakeStyle = useAnimatedStyle(() => ({transform: [{translateX: shake.value}]}));

  // Clear the entry whenever the parent bumps resetSignal (e.g. wrong PIN).
  useEffect(() => {
    setDigits('');
  }, [resetSignal]);

  useEffect(() => {
    if (error) {
      haptic('reject');
      shake.value = withSequence(
        withTiming(10, SHAKE),
        withTiming(-10, SHAKE),
        withTiming(6, SHAKE),
        withTiming(0, SHAKE),
      );
    }
  }, [error, shake, resetSignal]);

  const press = useCallback(
    key => {
      if (key === DELETE) {
        setDigits(d => d.slice(0, -1));
        return;
      }
      if (key === '') return;
      setDigits(d => {
        if (d.length >= PIN_LENGTH) return d;
        const next = d + key;
        if (next.length === PIN_LENGTH) {
          // Defer so the last dot renders before the parent reacts.
          setTimeout(() => onComplete(next), 80);
        }
        return next;
      });
    },
    [onComplete],
  );

  return (
    <View style={[styles.wrap, wide && styles.wrapWide]}>
      <View style={[styles.head, wide && styles.headWide]}>
        <Text style={styles.title} maxFontSizeMultiplier={TITLE_MAX_SCALE} accessibilityRole="header">
          {title}
        </Text>
        {subtitle ? <Text style={styles.subtitle}>{subtitle}</Text> : null}

        <Animated.View
          accessible
          accessibilityLabel={`${digits.length} of ${PIN_LENGTH} digits entered`}
          accessibilityLiveRegion="polite"
          style={[styles.dots, shakeStyle]}>
          {Array.from({length: PIN_LENGTH}).map((_, i) => (
            <View
              key={i}
              style={[styles.dot, i < digits.length && styles.dotFilled, error && styles.dotError]}
            />
          ))}
        </Animated.View>

        <Text style={styles.error} accessibilityLiveRegion="polite">
          {error || ' '}
        </Text>
      </View>

      <View style={styles.pad}>
        {KEYS.map((key, i) =>
          key ? (
            <PressScale
              key={i}
              style={[styles.key, {height: keyHeight}]}
              accessibilityRole="button"
              accessibilityLabel={key}
              onPress={() => press(key)}>
              <Text style={key === DELETE ? styles.deleteText : styles.keyText} maxFontSizeMultiplier={1.4}>
                {key}
              </Text>
            </PressScale>
          ) : (
            <View
              key={i}
              style={[styles.key, {height: keyHeight}]}
              importantForAccessibility="no"
            />
          ),
        )}
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  wrap: {alignItems: 'center', width: '100%'},
  wrapWide: {flexDirection: 'row', justifyContent: 'center', gap: 32},
  head: {alignItems: 'center', paddingHorizontal: 28},
  headWide: {flexShrink: 1, maxWidth: 320},
  title: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 28, textAlign: 'center'},
  subtitle: {color: colors.dim, fontSize: 15, lineHeight: 21, marginTop: 10, textAlign: 'center'},
  dots: {flexDirection: 'row', marginTop: 36},
  dot: {
    width: 14,
    height: 14,
    borderRadius: 7,
    borderWidth: 1,
    borderColor: colors.dim,
    marginHorizontal: 12,
  },
  dotFilled: {backgroundColor: colors.gold, borderColor: colors.gold},
  dotError: {borderColor: colors.error},
  error: {
    color: colors.error,
    fontSize: 15,
    marginTop: 16,
    minHeight: 20,
    textAlign: 'center',
  },
  pad: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    width: 288,
    justifyContent: 'space-between',
    marginTop: 16,
  },
  key: {width: 80, alignItems: 'center', justifyContent: 'center'},
  // Not the title font: its zero looks like the empty dots above.
  keyText: {color: colors.text, fontSize: 28, fontWeight: '300'},
  deleteText: {color: colors.gold, fontSize: 16},
});
