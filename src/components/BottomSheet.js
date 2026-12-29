import React, {createContext, useContext, useEffect, useRef, useState} from 'react';
import {Modal, View, Pressable, Text, StyleSheet, useWindowDimensions} from 'react-native';
import PressScale from './PressScale';
import Toggle from './Toggle';
import Animated, {
  useSharedValue,
  useAnimatedStyle,
  withSpring,
  withTiming,
} from 'react-native-reanimated';
import {scheduleOnRN} from 'react-native-worklets';
import {
  GestureHandlerRootView,
  GestureDetector,
  ScrollView,
  FlatList,
} from 'react-native-gesture-handler';
import {useSafeAreaInsets} from 'react-native-safe-area-context';
import {PANEL_CLOSE, PANEL_SPRING} from '../utils/motion';
import {useSwipeDownToClose} from '../utils/gestures';
import {colors, GUTTER, radius, TITLE_FONT, TITLE_MAX_SCALE} from '../theme';

// Bottom sheet used for blocking and mode choice, instead of system pop-up
// dialogs. The backdrop fades while the sheet slides, both on the UI thread,
// and the sheet can be swiped down to close. The content scrolls when it is
// taller than the screen; with scroll={false}, the sheet holds a SheetList
// that scrolls instead. tall fills the height, so a text field right under
// the title stays above the keyboard, which covers the lower half.
export default function BottomSheet({visible, onClose, title, subtitle, children, scroll = true, tall = false}) {
  const {height} = useWindowDimensions();
  const insets = useSafeAreaInsets();
  // Callers clear their data as they close the sheet. Keep showing what was
  // there until it has slid away, or it would empty and shrink on the way.
  const last = useRef({});
  if (visible) last.current = {title, subtitle, children, tall};
  const shownContent = last.current;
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
      scrollY.value = 0;
      shown.value = withSpring(1, PANEL_SPRING);
    } else {
      shown.value = withTiming(0, PANEL_CLOSE, done => {
        if (done) scheduleOnRN(setMounted, false);
      });
    }
  }, [visible, shown, drag, scrollY]);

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

  const onScroll = e => {
    scrollY.value = e.nativeEvent.contentOffset.y;
  };
  // A sideways phone has little height: the list needs it more.
  const short = height < 480;
  const heading = (
    <>
      {shownContent.title ? (
        <Text
          style={[styles.title, short && styles.titleShort]}
          maxFontSizeMultiplier={TITLE_MAX_SCALE}
          accessibilityRole="header">
          {shownContent.title}
        </Text>
      ) : null}
      {shownContent.subtitle && (scroll || !short) ? (
        <Text style={styles.subtitle}>{shownContent.subtitle}</Text>
      ) : null}
    </>
  );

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
            style={[
              styles.sheet,
              {
                maxHeight: height - insets.top - 16,
                paddingBottom: Math.max(short ? 12 : 32, insets.bottom + 12),
              },
              shownContent.tall && {height: height - insets.top - 16},
              sheetStyle,
            ]}
            onLayout={e => {
              sheetHeight.value = e.nativeEvent.layout.height;
            }}>
            <View style={styles.handle} />
            {scroll ? (
              <ScrollView
                style={styles.scroll}
                contentContainerStyle={styles.scrollContent}
                keyboardShouldPersistTaps="handled"
                requireToFail={swipe}
                scrollEventThrottle={16}
                onScroll={onScroll}>
                {heading}
                {shownContent.children}
              </ScrollView>
            ) : (
              <SheetScroll.Provider value={{requireToFail: swipe, onScroll}}>
                {heading}
                {shownContent.children}
              </SheetScroll.Provider>
            )}
          </Animated.View>
        </GestureDetector>
      </GestureHandlerRootView>
    </Modal>
  );
}

const SheetScroll = createContext({});

// A long list inside a sheet. It tells the sheet how far it is scrolled, so
// swiping down scrolls back up first and only closes the sheet from the top.
export function SheetList(props) {
  const sheet = useContext(SheetScroll);
  return (
    <FlatList
      style={styles.scroll}
      contentContainerStyle={styles.scrollContent}
      keyboardShouldPersistTaps="handled"
      scrollEventThrottle={16}
      {...sheet}
      {...props}
    />
  );
}

// indent: a row that belongs to the one above it. on: for a row that is a switch.
export function SheetRow({label, onPress, right, accessibilityState, indent = false, on}) {
  const isSwitch = on !== undefined;
  return (
    <PressScale
      onPress={onPress}
      accessibilityRole={isSwitch ? 'switch' : 'button'}
      accessibilityState={isSwitch ? {checked: !!on} : accessibilityState}
      style={indent ? [styles.row, styles.indent] : styles.row}>
      <Text style={styles.rowLabel}>{label}</Text>
      {isSwitch ? <Toggle on={on} /> : right}
    </PressScale>
  );
}

const styles = StyleSheet.create({
  root: {flex: 1, justifyContent: 'flex-end'},
  backdrop: {backgroundColor: 'rgba(0,0,0,0.6)'},
  dismiss: {flex: 1},
  sheet: {
    // On a landscape or large screen the sheet stays a readable width.
    width: '100%',
    maxWidth: 560,
    alignSelf: 'center',
    backgroundColor: colors.raised,
    borderTopLeftRadius: radius.lg,
    borderTopRightRadius: radius.lg,
    paddingHorizontal: GUTTER,
    paddingTop: 12,
  },
  handle: {
    alignSelf: 'center',
    width: 36,
    height: 4,
    borderRadius: 2,
    backgroundColor: colors.line,
    marginBottom: 24,
  },
  // As wide as the sheet, so the scrollbar is at its edge and not over the rows.
  scroll: {flexGrow: 0, flexShrink: 1, marginHorizontal: -GUTTER},
  scrollContent: {paddingHorizontal: GUTTER},
  title: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 28},
  titleShort: {fontSize: 22},
  subtitle: {color: colors.dim, fontSize: 15, lineHeight: 21, marginTop: 8, marginBottom: 12},
  row: {
    minHeight: 60,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    gap: 16,
  },
  indent: {paddingLeft: 20},
  rowLabel: {color: colors.text, fontSize: 16, flex: 1, paddingVertical: 8},
});
