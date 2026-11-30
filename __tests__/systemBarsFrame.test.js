import React from 'react';
import {Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import SystemBarsFrame from '../src/components/SystemBarsFrame';

jest.mock('react-native-safe-area-context', () => ({
  useSafeAreaInsets: () => ({top: 41, bottom: 48, left: 0, right: 12}),
}));

test('pads the app by the system bar insets and paints behind them', () => {
  let tree;
  act(() => {
    tree = renderer.create(
      <SystemBarsFrame color="#123456">
        <Text>hi</Text>
      </SystemBarsFrame>,
    );
  });
  const frame = tree.root.findByProps({testID: 'system-bars-frame'});
  const style = Object.assign({}, ...[].concat(frame.props.style));
  expect(style).toMatchObject({
    flex: 1,
    backgroundColor: '#123456',
    paddingTop: 41,
    paddingBottom: 48,
    paddingLeft: 0,
    paddingRight: 12,
  });
  expect(tree.root.findByType(Text).props.children).toBe('hi');
});
