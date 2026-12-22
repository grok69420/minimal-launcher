/* eslint-env jest */
jest.mock('@sentry/react-native', () => ({
  init: jest.fn(),
  captureException: jest.fn(),
  withScope: jest.fn(fn => fn({setTag: jest.fn()})),
}));
require('react-native-gesture-handler/jestSetup');
require('react-native-reanimated').setUpTests();
jest.mock('react-native-safe-area-context', () => ({
  SafeAreaProvider: ({children}) => children,
  useSafeAreaInsets: () => ({top: 0, bottom: 0, left: 0, right: 0}),
}));
