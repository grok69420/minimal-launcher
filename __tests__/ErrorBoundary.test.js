import React from 'react';
import {Text} from 'react-native';
import renderer, {act} from 'react-test-renderer';
import ErrorBoundary from '../src/components/ErrorBoundary';
import {getRecentErrors, clearRecentErrors} from '../src/utils/report';

function Boom() {
  throw new Error('render failed');
}

beforeEach(() => {
  clearRecentErrors();
  jest.spyOn(console, 'error').mockImplementation(() => {});
  jest.spyOn(console, 'warn').mockImplementation(() => {});
});
afterEach(() => jest.restoreAllMocks());

const allText = tree =>
  tree.root.findAllByType(Text).map(t => [].concat(t.props.children).join(''));

test('renders children when nothing fails', () => {
  let tree;
  act(() => {
    tree = renderer.create(
      <ErrorBoundary>
        <Text>home</Text>
      </ErrorBoundary>,
    );
  });
  expect(allText(tree)).toContain('home');
});

test('shows a restart screen and reports the crash instead of going blank', () => {
  const onRestart = jest.fn();
  let tree;
  act(() => {
    tree = renderer.create(
      <ErrorBoundary onRestart={onRestart}>
        <Boom />
      </ErrorBoundary>,
    );
  });
  expect(allText(tree)).toContain('This screen stopped working');
  expect(getRecentErrors()[0]).toMatchObject({
    context: 'render',
    message: 'render failed',
  });
});
