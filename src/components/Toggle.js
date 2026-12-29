import React from 'react';
import {Switch, View} from 'react-native';
import {colors} from '../theme';

const TRACK = {true: colors.line, false: colors.line};

// Every on/off switch in the app looks like this one.
export const switchColors = on => ({trackColor: TRACK, thumbColor: on ? colors.gold : colors.off});

// Only shows the state: the row around it takes the tap and tells TalkBack.
export default function Toggle({on}) {
  return (
    <View pointerEvents="none" importantForAccessibility="no-hide-descendants">
      <Switch accessible={false} value={!!on} {...switchColors(on)} />
    </View>
  );
}
