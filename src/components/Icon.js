import React from 'react';
import {StyleSheet, View} from 'react-native';
import {colors} from '../theme';

// The app's few marks, drawn with plain views: text characters change shape
// with the phone's font. Decorative: the row around it carries the label.
const TURN = {right: '-45deg', left: '135deg', down: '45deg', check: '45deg'};

const Icon = ({name, size = 18, color = colors.gold, style}) => {
  if (name === 'more') {
    const dot = {width: 4, height: 4, borderRadius: 2, backgroundColor: color};
    return (
      <View style={[styles.more, style]}>
        <View style={dot} />
        <View style={dot} />
        <View style={dot} />
      </View>
    );
  }
  const check = name === 'check';
  return (
    <View style={[styles.box, {width: size, height: size}, style]}>
      <View
        style={{
          width: size * (check ? 0.36 : 0.5),
          height: size * (check ? 0.68 : 0.5),
          marginBottom: check ? size * 0.16 : 0,
          borderColor: color,
          borderRightWidth: 2,
          borderBottomWidth: 2,
          transform: [{rotate: TURN[name]}],
        }}
      />
    </View>
  );
};

export default Icon;

const styles = StyleSheet.create({
  box: {alignItems: 'center', justifyContent: 'center'},
  more: {flexDirection: 'row', gap: 4},
});
