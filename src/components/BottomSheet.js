import React from 'react';
import {
  Modal,
  View,
  Pressable,
  Text,
  ScrollView,
  StyleSheet,
  useWindowDimensions,
} from 'react-native';

// Plain bottom sheet used for blocking and mode choice, instead of system
// pop-up dialogs.
export default function BottomSheet({visible, onClose, title, subtitle, children, scroll = false}) {
  const {height} = useWindowDimensions();
  return (
    <Modal
      visible={visible}
      transparent
      animationType="slide"
      statusBarTranslucent
      onRequestClose={onClose}>
      <View style={styles.backdrop}>
        <Pressable
          style={styles.dismiss}
          onPress={onClose}
          accessibilityRole="button"
          accessibilityLabel="Close"
        />
        <View style={styles.sheet}>
          <View style={styles.handle} />
          {title ? <Text style={styles.title}>{title}</Text> : null}
          {subtitle ? <Text style={styles.subtitle}>{subtitle}</Text> : null}
          {scroll ? (
            <ScrollView style={{maxHeight: height * 0.6}} keyboardShouldPersistTaps="handled">
              {children}
            </ScrollView>
          ) : (
            children
          )}
        </View>
      </View>
    </Modal>
  );
}

export function SheetRow({label, onPress, right, accessibilityState}) {
  return (
    <Pressable
      onPress={onPress}
      accessibilityRole="button"
      accessibilityState={accessibilityState}
      style={({pressed}) => [styles.row, pressed && styles.rowPressed]}>
      <Text style={styles.rowLabel}>{label}</Text>
      {right}
    </Pressable>
  );
}

export function Toggle({on}) {
  return (
    <View style={[styles.track, on ? styles.trackOn : styles.trackOff]}>
      <View style={styles.knob} />
    </View>
  );
}

const styles = StyleSheet.create({
  backdrop: {flex: 1, backgroundColor: 'rgba(0,0,0,0.45)', justifyContent: 'flex-end'},
  dismiss: {flex: 1},
  sheet: {
    backgroundColor: '#FFFFFF',
    borderTopLeftRadius: 28,
    borderTopRightRadius: 28,
    paddingHorizontal: 24,
    paddingTop: 12,
    paddingBottom: 32,
  },
  handle: {
    alignSelf: 'center',
    width: 40,
    height: 4,
    borderRadius: 2,
    backgroundColor: '#C9C9C9',
    marginBottom: 18,
  },
  title: {color: '#141414', fontSize: 28, fontWeight: '700'},
  subtitle: {color: '#5C5C5C', fontSize: 14, marginTop: 4, marginBottom: 8},
  row: {
    minHeight: 56,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    borderBottomWidth: 1,
    borderBottomColor: '#E6E6E6',
  },
  rowPressed: {opacity: 0.6},
  rowLabel: {color: '#141414', fontSize: 16, fontWeight: '500', flex: 1},
  track: {
    width: 48,
    height: 28,
    borderRadius: 14,
    paddingHorizontal: 3,
    justifyContent: 'center',
  },
  trackOn: {backgroundColor: '#141414', alignItems: 'flex-end'},
  trackOff: {backgroundColor: '#C9C9C9', alignItems: 'flex-start'},
  knob: {width: 22, height: 22, borderRadius: 11, backgroundColor: '#FFFFFF'},
});
