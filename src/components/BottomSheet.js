import React, {useEffect, useState} from 'react';
import {Modal, View, Pressable, Text, StyleSheet, useWindowDimensions} from 'react-native';
import Animated, {
  useSharedValue,
  useAnimatedStyle,
  withSpring,
  withTiming,
  Easing,
} from 'react-native-reanimated';
import {scheduleOnRN} from 'react-native-worklets';
import {GestureHandlerRootView, GestureDetector, ScrollView} from 'react-native-gesture-handler';
import {PANEL_SPRING} from '../utils/motion';
import {useSwipeDownToClose} from '../utils/gestures';

const CLOSE = {duration: 200, easing: Easing.in(Easing.cubic)};

// Bottom sheet used for blocking and mode choice, instead of system pop-up
// dialogs. The backdrop fades while the sheet slides, both on the UI thread,
// and the sheet can be swiped down to close.
export default function BottomSheet({visible, onClose, title, subtitle, children, scroll = false}) {
  const {height} = useWindowDimensions();
  const [mounted, setMounted] = useState(visible);
  // shown: 0 hidden, 1 open. drag: how far a swipe has pulled it down.
  const shown = useSharedValue(0);
  const drag = useSharedValue(0);
  const sheetHeight = useSharedValue(height);
  const scrollY = useSharedValue(0);

  useEffect(() => {
    if (visible) {
      setMounted(true);
      drag.value = 0;
      shown.value = withSpring(1, PANEL_SPRING);
    } else {
      shown.value = withTiming(0, CLOSE, done => {
        if (done) scheduleOnRN(setMounted, false);
      });
    }
  }, [visible, shown, drag]);

  const swipe = useSwipeDownToClose({
    translate: drag,
    size: sheetHeight,
    scrollY,
    onClose,
  });

  const sheetStyle = useAnimatedStyle(() => ({
    transform: [{translateY: (1 - shown.value) * sheetHeight.value + drag.value}],
  }));
  const backdropStyle = useAnimatedStyle(() => ({
    opacity: shown.value * Math.max(0, 1 - drag.value / sheetHeight.value),
  }));

  return (
    <Modal
      visible={mounted}
      transparent
      animationType="none"
      statusBarTranslucent
      onRequestClose={onClose}>
      <GestureHandlerRootView style={styles.root}>
        <Animated.View style={[StyleSheet.absoluteFill, styles.backdrop, backdropStyle]} />
        <Pressable
          style={styles.dismiss}
          onPress={onClose}
          accessibilityRole="button"
          accessibilityLabel="Close"
        />
        <GestureDetector gesture={swipe}>
          <Animated.View
            style={[styles.sheet, sheetStyle]}
            onLayout={e => {
              sheetHeight.value = e.nativeEvent.layout.height;
            }}>
            <View style={styles.handle} />
            {title ? <Text style={styles.title}>{title}</Text> : null}
            {subtitle ? <Text style={styles.subtitle}>{subtitle}</Text> : null}
            {scroll ? (
              <ScrollView
                style={{maxHeight: height * 0.6}}
                keyboardShouldPersistTaps="handled"
                requireToFail={swipe}
                scrollEventThrottle={16}
                onScroll={e => {
                  scrollY.value = e.nativeEvent.contentOffset.y;
                }}>
                {children}
              </ScrollView>
            ) : (
              children
            )}
          </Animated.View>
        </GestureDetector>
      </GestureHandlerRootView>
    </Modal>
  );
}

export function SheetRow({label, onPress, right, accessibilityState}) {
  return (
    <Pressable
      onPress={onPress}
      accessibilityRole="button"
      accessibilityState={accessibilityState}
      style={({pressed}) => [styles.row, pressed && styles.rowPressed]}>
      <Text style={styles.rowLabel}>{label}</Text>
      {right}
    </Pressable>
  );
}

export function Toggle({on}) {
  return (
    <View style={[styles.track, on ? styles.trackOn : styles.trackOff]}>
      <View style={styles.knob} />
    </View>
  );
}

const styles = StyleSheet.create({
  root: {flex: 1, justifyContent: 'flex-end'},
  backdrop: {backgroundColor: 'rgba(0,0,0,0.45)'},
  dismiss: {flex: 1},
  sheet: {
    // On a landscape or large screen the sheet stays a readable width.
    width: '100%',
    maxWidth: 560,
    alignSelf: 'center',
    backgroundColor: '#FFFFFF',
    borderTopLeftRadius: 28,
    borderTopRightRadius: 28,
    paddingHorizontal: 24,
    paddingTop: 12,
    paddingBottom: 32,
  },
  handle: {
    alignSelf: 'center',
    width: 40,
    height: 4,
    borderRadius: 2,
    backgroundColor: '#C9C9C9',
    marginBottom: 18,
  },
  title: {color: '#141414', fontSize: 28, fontWeight: '700'},
  subtitle: {color: '#5C5C5C', fontSize: 14, marginTop: 4, marginBottom: 8},
  row: {
    minHeight: 56,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    borderBottomWidth: 1,
    borderBottomColor: '#E6E6E6',
  },
  rowPressed: {opacity: 0.6},
  rowLabel: {color: '#141414', fontSize: 16, fontWeight: '500', flex: 1},
  track: {
    width: 48,
    height: 28,
    borderRadius: 14,
    paddingHorizontal: 3,
    justifyContent: 'center',
  },
  trackOn: {backgroundColor: '#141414', alignItems: 'flex-end'},
  trackOff: {backgroundColor: '#C9C9C9', alignItems: 'flex-start'},
  knob: {width: 22, height: 22, borderRadius: 11, backgroundColor: '#FFFFFF'},
});
