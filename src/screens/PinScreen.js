import React, {useState, useCallback, useRef} from 'react';
import {View, Text, StyleSheet} from 'react-native';
import PressScale from '../components/PressScale';
import PinPad from '../components/PinPad';
import {reportTo} from '../utils/report';
import {colors} from '../theme';
import {verifyPin, setPin} from '../utils/nativeApi';

// The native side rejects with ERR_PIN_LOCKED and the wait in ms after
// too many wrong PINs.
export function lockoutMessage(err) {
  if (!err || err.code !== 'ERR_PIN_LOCKED') return null;
  const secs = Math.max(1, Math.ceil(Number(err.message) / 1000) || 30);
  const wait = secs >= 60 ? `${Math.ceil(secs / 60)} min` : `${secs} s`;
  return `Too many wrong PINs. Try again in ${wait}.`;
}

/**
 * mode = 'verify'  -> confirm the existing PIN, then onSuccess()
 * mode = 'set'     -> choose + confirm a new PIN, store it, then onSuccess()
 */
export default function PinScreen({mode, onSuccess, onCancel}) {
  const [error, setError] = useState('');
  const [reset, setReset] = useState(0);
  const [firstEntry, setFirstEntry] = useState(null); // for 'set' confirm step

  const bump = () => setReset(r => r + 1);
  // Checking a PIN takes a moment (slow hash); ignore entries meanwhile so
  // one attempt can never count twice.
  const busy = useRef(false);

  const handleVerify = useCallback(
    async pin => {
      if (busy.current) return;
      busy.current = true;
      let ok = false;
      let message = 'Incorrect PIN';
      try {
        ok = await verifyPin(pin);
      } catch (err) {
        message = lockoutMessage(err) || message;
        if (!lockoutMessage(err)) reportTo('pin.verify')(err);
      } finally {
        busy.current = false;
      }
      if (ok) {
        setError('');
        onSuccess();
      } else {
        setError(message);
        bump();
      }
    },
    [onSuccess],
  );

  const handleSet = useCallback(
    async pin => {
      if (firstEntry === null) {
        setFirstEntry(pin);
        setError('');
        bump();
        return;
      }
      if (pin !== firstEntry) {
        setError('PINs did not match');
        setFirstEntry(null);
        bump();
        return;
      }
      if (busy.current) return;
      busy.current = true;
      await setPin(pin).catch(reportTo('pin'));
      busy.current = false;
      setError('');
      onSuccess();
    },
    [firstEntry, onSuccess],
  );

  let title;
  let subtitle;
  if (mode === 'set') {
    title = firstEntry === null ? 'Create a PIN' : 'Confirm your PIN';
    subtitle =
      firstEntry === null
        ? 'This protects your blocklist from impulsive changes.'
        : 'Enter the same 4 digits again.';
  } else {
    title = 'Enter your PIN';
    subtitle = 'Unlock to manage blocked apps.';
  }

  return (
    <View style={styles.container}>
      <View style={styles.center}>
        <Text style={styles.lock} importantForAccessibility="no">
          🔒
        </Text>
        <PinPad
          title={title}
          subtitle={subtitle}
          error={error}
          resetSignal={reset}
          onComplete={mode === 'set' ? handleSet : handleVerify}
        />
      </View>

      {onCancel ? (
        <PressScale
          style={styles.cancel}
          onPress={onCancel}
          accessibilityRole="button">
          <Text style={styles.cancelText}>Cancel</Text>
        </PressScale>
      ) : null}
    </View>
  );
}

const styles = StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg, paddingTop: 60, paddingBottom: 30},
  center: {flex: 1, alignItems: 'center', justifyContent: 'center'},
  lock: {fontSize: 40, marginBottom: 12},
  cancel: {alignItems: 'center', padding: 16},
  cancelText: {color: colors.textDim, fontSize: 15},
});
