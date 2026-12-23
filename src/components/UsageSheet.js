import React, {useEffect, useState} from 'react';
import {View, Text, StyleSheet} from 'react-native';
import BottomSheet, {SheetRow} from './BottomSheet';
import {getUsageToday, hasUsageStatsPermission} from '../utils/nativeApi';
import {reportTo} from '../utils/report';
import {useSheetStyles} from '../utils/sheetTheme';
import {duration, usageRows} from '../utils/usage';

// Time spent in each app since midnight, longest first.
export default function UsageSheet({visible, apps, navigate, onClose}) {
  const styles = useSheetStyles(makeStyles);
  const [allowed, setAllowed] = useState(true);
  const [usage, setUsage] = useState(null);
  useEffect(() => {
    if (!visible) return;
    Promise.all([hasUsageStatsPermission(), getUsageToday()])
      .then(([ok, today]) => {
        setAllowed(ok);
        setUsage(today || {});
      })
      .catch(reportTo('usage'));
  }, [visible]);

  const rows = usage ? usageRows(usage, apps) : [];
  const total = rows.reduce((sum, r) => sum + r.ms, 0);
  let subtitle = 'Checking…';
  if (!allowed) subtitle = 'Needs usage access, the same permission blocking uses.';
  else if (usage) subtitle = rows.length ? `${duration(total)} in apps so far` : 'Nothing over a minute yet';
  return (
    <BottomSheet visible={visible} onClose={onClose} title="Time today" subtitle={subtitle}>
      {!allowed ? (
        <SheetRow
          label="Allow usage access"
          onPress={() => {
            onClose();
            // That screen also helps when Android refuses the access.
            navigate('permissions');
          }}
        />
      ) : null}
      {rows.map(r => (
        <View key={r.packageName} style={styles.row} accessible>
          <Text style={styles.name}>{r.appName}</Text>
          <Text style={styles.time}>{duration(r.ms)}</Text>
        </View>
      ))}
    </BottomSheet>
  );
}

const makeStyles = c =>
  StyleSheet.create({
    row: {
      minHeight: 48,
      flexDirection: 'row',
      alignItems: 'center',
      borderBottomWidth: 1,
      borderBottomColor: c.line,
    },
    name: {color: c.ink, fontSize: 16, flex: 1, paddingVertical: 8, marginRight: 12},
    time: {color: c.ink, fontSize: 15, fontWeight: '700'},
  });
