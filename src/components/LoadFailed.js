import React from 'react';
import {Text, StyleSheet, View} from 'react-native';
import PressScale from './PressScale';
import {colors, GUTTER} from '../theme';

// Stands in for a list of apps that couldn't be read, so it doesn't look as if
// the phone had none. inset: the side margin, where the list has none itself.
export default function LoadFailed({onRetry, inset = GUTTER}) {
  return (
    <View style={[styles.box, {paddingHorizontal: inset}]}>
      <Text style={styles.text}>Couldn’t load your apps</Text>
      <PressScale onPress={onRetry} accessibilityRole="button" style={styles.retry}>
        <Text style={styles.retryText}>Try again</Text>
      </PressScale>
    </View>
  );
}

const styles = StyleSheet.create({
  box: {paddingVertical: 28, alignItems: 'flex-start'},
  text: {color: colors.dim, fontSize: 16},
  retry: {minHeight: 48, justifyContent: 'center'},
  retryText: {color: colors.gold, fontSize: 16},
});
