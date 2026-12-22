import React from 'react';
import {View, Text, StyleSheet} from 'react-native';
import PressScale from './PressScale';
import BottomSheet from './BottomSheet';
import {clockParts} from '../utils/modes';

// Notifications the filter hid, newest first.
export default function NotificationsSheet({visible, items, appName, onClear, onClose}) {
  return (
    <BottomSheet
      scroll
      visible={visible}
      onClose={onClose}
      title="Hidden notifications"
      subtitle={items.length ? `${items.length} kept here, newest first` : 'Nothing hidden yet'}>
      {items.map((n, i) => {
        const t = clockParts(new Date(n.time || 0));
        return (
          <View key={`${n.time}-${i}`} style={styles.item}>
            <Text style={styles.app}>
              {appName(n.pkg)} · {t.hh}:{t.mm}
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

const styles = StyleSheet.create({
  item: {paddingVertical: 12, borderBottomWidth: 1, borderBottomColor: '#E6E6E6'},
  app: {color: '#5C5C5C', fontSize: 12, fontWeight: '700', letterSpacing: 0.5},
  title: {color: '#141414', fontSize: 16, fontWeight: '600', marginTop: 2},
  text: {color: '#141414', fontSize: 14, marginTop: 2},
  clear: {
    marginTop: 16,
    minHeight: 52,
    borderRadius: 999,
    backgroundColor: '#141414',
    alignItems: 'center',
    justifyContent: 'center',
  },
  clearText: {color: '#FFFFFF', fontSize: 16, fontWeight: '700'},
});
