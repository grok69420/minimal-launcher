import React from 'react';
import {Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import PinScreen, {lockoutMessage} from '../src/screens/PinScreen';
import PinPad from '../src/components/PinPad';
import {haptic, verifyPin} from '../src/utils/nativeApi';

jest.mock('../src/utils/nativeApi', () => ({
  haptic: jest.fn(),
  verifyPin: jest.fn(),
  getPinReset: jest.fn(() => Promise.resolve(-1)),
  setPin: jest.fn(() => Promise.resolve(true)),
}));

const locked = ms => Object.assign(new Error(String(ms)), {code: 'ERR_PIN_LOCKED'});

test('lockout message rounds the wait for people', () => {
  expect(lockoutMessage(locked(30000))).toBe('Too many wrong PINs. Try again in 30 s.');
  expect(lockoutMessage(locked(120000))).toBe('Too many wrong PINs. Try again in 2 min.');
  expect(lockoutMessage(new Error('other'))).toBeNull();
});

const enter = async (tree, pin) => {
  await act(async () => {
    await tree.root.findByType(PinPad).props.onComplete(pin);
  });
};
const shown = tree => tree.root.findAllByType(Text).map(t => [].concat(t.props.children).join(''));

test('a locked PIN shows the wait instead of "Incorrect PIN"', async () => {
  const onSuccess = jest.fn();
  let tree;
  act(() => {
    tree = renderer.create(<PinScreen mode="verify" onSuccess={onSuccess} />);
  });
  verifyPin.mockResolvedValueOnce(false);
  await enter(tree, '1111');
  expect(shown(tree)).toContain('Incorrect PIN');
  expect(haptic).toHaveBeenCalledTimes(1);
  expect(haptic).toHaveBeenCalledWith('reject');

  verifyPin.mockRejectedValueOnce(locked(30000));
  await enter(tree, '1111');
  expect(shown(tree)).toContain('Too many wrong PINs. Try again in 30 s.');
  expect(haptic).toHaveBeenCalledTimes(2);

  verifyPin.mockResolvedValueOnce(true);
  await enter(tree, '1234');
  expect(haptic).toHaveBeenCalledTimes(2);
  expect(onSuccess).toHaveBeenCalled();
  act(() => tree.unmount());
});

test('a second entry while the first PIN is being checked is ignored', async () => {
  let finish;
  verifyPin.mockReset();
  verifyPin.mockImplementationOnce(() => new Promise(r => (finish = r)));
  let tree;
  act(() => {
    tree = renderer.create(<PinScreen mode="verify" onSuccess={jest.fn()} />);
  });
  const pad = tree.root.findByType(PinPad);
  let first;
  await act(async () => {
    first = pad.props.onComplete('1111');
    await pad.props.onComplete('2222');
  });
  expect(verifyPin).toHaveBeenCalledTimes(1);
  await act(async () => {
    finish(false);
    await first;
  });
  act(() => tree.unmount());
});
