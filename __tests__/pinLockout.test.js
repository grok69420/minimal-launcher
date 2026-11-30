import React from 'react';
import {Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import PinScreen, {lockoutMessage} from '../src/screens/PinScreen';
import PinPad from '../src/components/PinPad';
import {verifyPin} from '../src/utils/nativeApi';

jest.mock('../src/utils/nativeApi', () => ({
  verifyPin: jest.fn(),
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

  verifyPin.mockRejectedValueOnce(locked(30000));
  await enter(tree, '1111');
  expect(shown(tree)).toContain('Too many wrong PINs. Try again in 30 s.');

  verifyPin.mockResolvedValueOnce(true);
  await enter(tree, '1234');
  expect(onSuccess).toHaveBeenCalled();
  act(() => tree.unmount());
});
