import React from 'react';
import {StyleSheet, Text} from 'react-native';
import {getAnimatedStyle} from 'react-native-reanimated';
import renderer, {act} from 'react-test-renderer';
import PressScale from '../src/components/PressScale';
import {PRESS_OPACITY, PRESS_SCALE} from '../src/utils/motion';

let mockReduced = false;
jest.mock('react-native-reanimated', () => {
  const actual = jest.requireActual('react-native-reanimated');
  return new Proxy(actual, {
    get: (target, key) => (key === 'useReducedMotion' ? () => mockReduced : target[key]),
  });
});

beforeEach(() => jest.useFakeTimers());
afterEach(() => {
  mockReduced = false;
  jest.useRealTimers();
});

const mount = onPress => {
  let tree;
  act(() => {
    tree = renderer.create(
      <PressScale onPress={onPress} accessibilityRole="button" style={{padding: 4}}>
        <Text>Go</Text>
      </PressScale>,
    );
  });
  return tree;
};
// The inner Pressable, which gets the press handlers PressScale adds.
const pressable = tree => tree.root.findAll(n => n.props.onPressIn)[0];
const settle = fn =>
  act(() => {
    fn();
    jest.advanceTimersByTime(500);
  });
const look = tree => {
  const style = getAnimatedStyle(tree.toJSON());
  const {opacity, transform} = StyleSheet.flatten(style);
  return {opacity, scale: transform[0].scale};
};

test('a button shrinks and dims while pressed, then returns', () => {
  const onPress = jest.fn();
  const tree = mount(onPress);
  const button = pressable(tree);
  expect(button.props.accessibilityRole).toBe('button');

  settle(() => button.props.onPressIn());
  expect(look(tree).scale).toBeCloseTo(PRESS_SCALE);
  expect(look(tree).opacity).toBeCloseTo(PRESS_OPACITY);

  settle(() => button.props.onPressOut());
  expect(look(tree)).toEqual({opacity: 1, scale: 1});

  button.props.onPress();
  expect(onPress).toHaveBeenCalledTimes(1);
  act(() => tree.unmount());
});

test('with animations removed a button only dims', () => {
  mockReduced = true;
  const tree = mount(jest.fn());
  settle(() => pressable(tree).props.onPressIn());
  expect(look(tree).scale).toBe(1);
  expect(look(tree).opacity).toBeCloseTo(PRESS_OPACITY);
  act(() => tree.unmount());
});
