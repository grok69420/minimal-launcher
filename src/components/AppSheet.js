import React from 'react';
import {Text, StyleSheet} from 'react-native';
import BottomSheet, {SheetRow, Toggle} from './BottomSheet';

// Per-app actions: open, block / unblock.
export default function AppSheet({app, blocked, onOpen, onToggleBlock, onClose}) {
  if (!app) return null;
  return (
    <BottomSheet
      visible={!!app}
      onClose={onClose}
      title={app.appName}
      subtitle={blocked ? 'Blocked. Opening it shows the block screen.' : 'Not blocked'}>
      {!blocked ? <SheetRow label="Open" onPress={onOpen} /> : null}
      <SheetRow
        label="Block this app"
        onPress={onToggleBlock}
        accessibilityState={{checked: blocked}}
        right={<Toggle on={blocked} />}
      />
      <Text style={styles.note}>
        Daily time limits and category blocking are coming next.
      </Text>
    </BottomSheet>
  );
}

const styles = StyleSheet.create({
  note: {color: '#5C5C5C', fontSize: 13, marginTop: 16},
});
