import * as Sentry from '@sentry/react-native';
import {scrubText, scrubEvent, initTelemetry, captureError} from '../src/utils/telemetry';

test('package names never leave the device', () => {
  expect(scrubText('No activity for com.instagram.android found')).toBe(
    'No activity for [app] found',
  );
  expect(scrubText('App not found: com.discord')).toBe('App not found: [app]');
  expect(scrubText('plain message. Next one')).toBe('plain message. Next one');
});

test('events lose package names, breadcrumbs and user data', () => {
  const event = scrubEvent({
    message: 'launch com.zhiliaoapp.musically failed',
    exception: {values: [{value: 'blocked: com.google.android.youtube'}]},
    breadcrumbs: [{message: 'x'}],
    user: {id: '1'},
  });
  expect(event.message).toBe('launch [app] failed');
  expect(event.exception.values[0].value).toBe('blocked: [app]');
  expect(event.breadcrumbs).toBeUndefined();
  expect(event.user).toBeUndefined();
});

test('starts Sentry once, with PII off and the scrubber installed', () => {
  expect(initTelemetry()).toBe(true);
  expect(initTelemetry()).toBe(false);
  expect(Sentry.init).toHaveBeenCalledTimes(1);
  const opts = Sentry.init.mock.calls[0][0];
  expect(opts.sendDefaultPii).toBe(false);
  expect(opts.beforeSend).toBe(scrubEvent);
  // maxBreadcrumbs: 0 segfaults the native SDK on Android; never set it.
  expect(opts.maxBreadcrumbs).toBeUndefined();
  expect(opts.beforeBreadcrumb({message: 'x'})).toBeNull();
  captureError(new Error('boom'), 'home');
  expect(Sentry.captureException).toHaveBeenCalled();
});
