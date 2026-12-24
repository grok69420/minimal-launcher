import React from 'react';
import {View, Text, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import {colors, TITLE_FONT} from '../theme';

// The top of a full screen: a back button, then the title on a line of its own.
export default function ScreenHeader({title, onBack, backLabel = 'Back'}) {
  return (
    <View style={styles.header}>
      <PressScale
        onPress={onBack}
        accessibilityRole="button"
        accessibilityLabel={backLabel}
        style={styles.back}>
        <Text style={styles.backText} allowFontScaling={false}>‹</Text>
      </PressScale>
      <Text style={styles.title} accessibilityRole="header">{title}</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  header: {paddingTop: 12, paddingBottom: 20},
  // The arrow lines up with the title below it.
  back: {width: 48, height: 48, marginLeft: 16, alignItems: 'center', justifyContent: 'center'},
  backText: {color: colors.gold, fontSize: 34, lineHeight: 36},
  title: {color: colors.text, fontFamily: TITLE_FONT, fontSize: 34, paddingHorizontal: 28, marginTop: 4},
});
