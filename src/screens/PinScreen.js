import React, {useState, useCallback, useEffect, useMemo, useRef} from 'react';
import {Alert, ScrollView, Text, StyleSheet, View} from 'react-native';
import PressScale from '../components/PressScale';
import PinPad from '../components/PinPad';
import {reportTo} from '../utils/report';
import {panelColors} from '../theme';
import {MODES} from '../utils/modes';
import {verifyPin, setPin, getPinReset, startPinReset, finishPinReset} from '../utils/nativeApi';

// The native side rejects with ERR_PIN_LOCKED and the wait in ms after
// too many wrong PINs.
export function lockoutMessage(err) {
  if (!err || err.code !== 'ERR_PIN_LOCKED') return null;
  const secs = Math.max(1, Math.ceil(Number(err.message) / 1000) || 30);
  const wait = secs >= 60 ? `${Math.ceil(secs / 60)} min` : `${secs} s`;
  return `Too many wrong PINs. Try again in ${wait}.`;
}

export function resetLabel(wait) {
  if (wait === null) return 'Forgot PIN?';
  if (wait === 0) return 'Remove the PIN';
  const hours = Math.ceil(wait / 3600000);
  return hours > 1
    ? `Can be removed in ${hours} hours`
    : `Can be removed in ${Math.ceil(wait / 60000)} min`;
}

/**
 * mode = 'verify'  -> confirm the existing PIN, then onSuccess()
 * mode = 'set'     -> choose + confirm a new PIN, store it, then onSuccess()
 */
export default function PinScreen({mode, onSuccess, onCancel, colourMode = MODES.focus}) {
  const colors = useMemo(() => panelColors(colourMode), [colourMode]);
  const styles = useMemo(() => makeStyles(colors), [colors]);
  const [error, setError] = useState('');
  const [reset, setReset] = useState(0);
  const [firstEntry, setFirstEntry] = useState(null); // for 'set' confirm step

  // Forgotten PIN: ms left until it can be removed, or null if nobody asked.
  const [wait, setWait] = useState(null);
  useEffect(() => {
    if (mode !== 'verify') return undefined;
    let live = true;
    const load = () =>
      Promise.resolve()
        .then(() => getPinReset())
        .then(ms => live && setWait(ms >= 0 ? ms : null))
        .catch(reportTo('pin.reset'));
    load();
    const t = setInterval(load, 30000);
    return () => {
      live = false;
      clearInterval(t);
    };
  }, [mode]);
  const forgot = () => {
    if (wait === null) {
      Alert.alert(
        'Forgot your PIN?',
        'You can remove it after a 24-hour wait. Blocking stays on meanwhile, and entering the right PIN cancels the wait.',
        [
          {text: 'Cancel', style: 'cancel'},
          {
            text: 'Start the wait',
            onPress: () => startPinReset().then(setWait).catch(reportTo('pin.reset')),
          },
        ],
      );
    } else if (wait === 0) {
      finishPinReset()
        .then(onSuccess)
        .catch(reportTo('pin.reset'));
    }
  };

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
      try {
        await setPin(pin);
        setError('');
        onSuccess();
      } catch (e) {
        // Never leave the user thinking the blocklist is protected.
        reportTo('pin')(e);
        setError('Couldn’t save the PIN. Try again.');
        setFirstEntry(null);
        bump();
      } finally {
        busy.current = false;
      }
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
    subtitle = 'It protects your blocking settings.';
  }

  return (
    <View style={styles.container}>
      <ScrollView contentContainerStyle={styles.center}>
        <PinPad
          colors={colors}
          title={title}
          subtitle={subtitle}
          error={error}
          resetSignal={reset}
          onComplete={mode === 'set' ? handleSet : handleVerify}
        />
      </ScrollView>

      <View style={styles.actions}>
        {onCancel ? (
          <PressScale style={styles.cancel} onPress={onCancel} accessibilityRole="button">
            <Text style={styles.cancelText}>Cancel</Text>
          </PressScale>
        ) : null}
        {mode === 'verify' ? (
          <PressScale
            style={styles.cancel}
            onPress={forgot}
            disabled={wait > 0}
            accessibilityRole="button">
            <Text style={styles.cancelText}>{resetLabel(wait)}</Text>
          </PressScale>
        ) : null}
      </View>
    </View>
  );
}

const makeStyles = colors => StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg, paddingTop: 12, paddingBottom: 8},
  center: {flexGrow: 1, alignItems: 'center', justifyContent: 'center'},
  actions: {flexDirection: 'row', flexWrap: 'wrap', justifyContent: 'center'},
  cancel: {minHeight: 48, justifyContent: 'center', paddingHorizontal: 24},
  cancelText: {color: colors.textDim, fontSize: 16, fontWeight: '600'},
});
