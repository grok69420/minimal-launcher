import React from 'react';
import {View, Text, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet from './BottomSheet';
import {timeOfDay} from '../utils/modes';
import {useSheetStyles} from '../utils/sheetTheme';

// Notifications the filter hid, newest first.
export default function NotificationsSheet({visible, items, appName, onClear, onClose, h12 = false}) {
  const styles = useSheetStyles(makeStyles);
  return (
    <BottomSheet
      visible={visible}
      onClose={onClose}
      title="Hidden notifications"
      subtitle={items.length ? `${items.length} kept here, newest first` : 'Nothing hidden yet'}>
      {items.map((n, i) => {
        return (
          <View key={`${n.time}-${i}`} style={styles.item}>
            <Text style={styles.app}>
              {appName(n.pkg)} · {timeOfDay(new Date(n.time || 0), h12)}
            </Text>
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

const makeStyles = c => StyleSheet.create({
  item: {paddingVertical: 12, borderBottomWidth: 1, borderBottomColor: c.line},
  app: {color: c.dim, fontSize: 12, fontWeight: '700', letterSpacing: 0.5},
  title: {color: c.ink, fontSize: 16, fontWeight: '600', marginTop: 2},
  text: {color: c.ink, fontSize: 14, marginTop: 2},
  clear: {
    marginTop: 16,
    minHeight: 52,
    borderRadius: 999,
    backgroundColor: c.ink,
    alignItems: 'center',
    justifyContent: 'center',
  },
  clearText: {color: c.paper, fontSize: 16, fontWeight: '700'},
});
