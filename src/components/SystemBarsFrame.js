import React from 'react';
import {StyleSheet, View} from 'react-native';
import {useSafeAreaInsets} from 'react-native-safe-area-context';

// Android 15+ draws every app edge to edge: the status and navigation bars
// sit on top of the app and StatusBar backgroundColor does nothing. This
// frame pads the app by the bar sizes and paints the area behind the bars,
// so screens lay out as they did before.
export default function SystemBarsFrame({color, children}) {
  const insets = useSafeAreaInsets();
  return (
    <View
      testID="system-bars-frame"
      style={[
        styles.frame,
        {
          backgroundColor: color,
          paddingTop: insets.top,
          paddingBottom: insets.bottom,
          paddingLeft: insets.left,
          paddingRight: insets.right,
        },
      ]}>
      {children}
    </View>
  );
}

const styles = StyleSheet.create({frame: {flex: 1}});
