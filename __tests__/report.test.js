import {
  reportError,
  reportTo,
  getRecentErrors,
  clearRecentErrors,
} from '../src/utils/report';
import {TELEMETRY} from '../src/config';

beforeEach(() => {
  clearRecentErrors();
  jest.spyOn(console, 'warn').mockImplementation(() => {});
});
afterEach(() => jest.restoreAllMocks());

test('records errors with their context instead of dropping them', () => {
  reportError(new Error('boom'), 'home.refresh');
  expect(getRecentErrors()).toEqual([
    expect.objectContaining({context: 'home.refresh', message: 'boom'}),
  ]);
});

test('reportTo works as a promise catch handler', async () => {
  await Promise.reject(new Error('no permission')).catch(reportTo('drawer'));
  expect(getRecentErrors()[0]).toMatchObject({
    context: 'drawer',
    message: 'no permission',
  });
});

test('keeps only the most recent errors', () => {
  for (let i = 0; i < TELEMETRY.maxBufferedErrors + 5; i++) {
    reportError(new Error(`e${i}`), 'loop');
  }
  const errs = getRecentErrors();
  expect(errs).toHaveLength(TELEMETRY.maxBufferedErrors);
  expect(errs[0].message).toBe('e5');
});

test('usage stats stay off until the user opts in', () => {
  expect(TELEMETRY.usageStats).toBe(false);
});
