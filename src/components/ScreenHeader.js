import React from 'react';
import {View, Text, StyleSheet, useWindowDimensions} from 'react-native';
import PressScale from './PressScale';
import {colors, GUTTER, TITLE_FONT, TITLE_MAX_SCALE} from '../theme';

// The top of a full screen: a back button, then the title on a line of its own.
// Sideways there is little height, so they share one line.
export default function ScreenHeader({title, onBack, backLabel = 'Back'}) {
  const {width, height} = useWindowDimensions();
  const wide = width > height && width >= 480;
  return (
    <View style={[styles.header, wide && styles.headerWide]}>
      <PressScale
        onPress={onBack}
        accessibilityRole="button"
        accessibilityLabel={backLabel}
        style={styles.back}>
        <Text style={styles.backText} allowFontScaling={false}>‹</Text>
      </PressScale>
      <Text
        style={[styles.title, wide && styles.titleWide]}
        maxFontSizeMultiplier={TITLE_MAX_SCALE}
        accessibilityRole="header">
        {title}
      </Text>
    </View>
  );
}

const styles = StyleSheet.create({
  header: {paddingTop: 12, paddingBottom: 20},
  headerWide: {flexDirection: 'row', alignItems: 'center', paddingBottom: 8},
  // The arrow lines up with the title below it.
  back: {width: 48, height: 48, marginLeft: 8, alignItems: 'center', justifyContent: 'center'},
  backText: {color: colors.gold, fontSize: 34, lineHeight: 36},
  title: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 34, paddingHorizontal: GUTTER, marginTop: 4},
  titleWide: {paddingHorizontal: 4, marginTop: 0, fontSize: 28},
});
