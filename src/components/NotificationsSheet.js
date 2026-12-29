import React from 'react';
import {View, Text, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet from './BottomSheet';
import {timeOfDay} from '../utils/modes';
import {button, buttonText, colors} from '../theme';

// Notifications the filter hid, newest first.
export default function NotificationsSheet({visible, items, appName, onClear, onClose, h12 = false}) {
  return (
    <BottomSheet
      visible={visible}
      onClose={onClose}
      title="Hidden notifications"
      subtitle={items.length ? `${items.length} kept here, newest first` : 'Nothing hidden yet'}>
      {items.map((n, i) => {
        return (
          <View key={`${n.time}-${i}`} style={styles.item}>
            <View style={styles.from}>
              <Text style={[styles.app, styles.appName]}>{appName(n.pkg)}</Text>
              <Text style={styles.app}>{timeOfDay(new Date(n.time || 0), h12)}</Text>
            </View>
            {n.title ? <Text style={styles.title}>{n.title}</Text> : null}
            {n.text ? (
              <Text style={styles.text} numberOfLines={3}>
                {n.text}
              </Text>
            ) : null}
          </View>
        );
      })}
      {items.length ? (
        <PressScale onPress={onClear} accessibilityRole="button" style={styles.clear}>
          <Text style={styles.clearText}>Clear all</Text>
        </PressScale>
      ) : null}
    </BottomSheet>
  );
}

const styles = StyleSheet.create({
  item: {paddingVertical: 14},
  from: {flexDirection: 'row', gap: 16},
  app: {color: colors.dim, fontSize: 13, fontVariant: ['tabular-nums']},
  appName: {flex: 1},
  title: {color: colors.text, fontSize: 16, marginTop: 4},
  text: {color: colors.dim, fontSize: 14, lineHeight: 20, marginTop: 4},
  clear: {...button, marginTop: 20},
  clearText: buttonText,
});
