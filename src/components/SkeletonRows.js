import React from 'react';
import {StyleSheet, View} from 'react-native';
import {colors, GUTTER, radius} from '../theme';

const WIDTHS = ['52%', '38%', '61%', '45%', '56%', '34%', '49%', '41%'];

// The one loading state for every app list: rows as tall as the real ones, so
// nothing moves when the apps arrive. The list may add its own side padding.
export default function SkeletonRows({inset = GUTTER}) {
  return (
    <View
      accessible
      accessibilityRole="progressbar"
      accessibilityLabel="Loading apps"
      style={{paddingHorizontal: inset}}>
      {WIDTHS.map(width => (
        <View key={width} style={styles.row}>
          <View style={[styles.bar, {width}]} />
        </View>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  row: {minHeight: 60, justifyContent: 'center'},
  bar: {height: 14, borderRadius: radius.pill, backgroundColor: colors.raised},
});
