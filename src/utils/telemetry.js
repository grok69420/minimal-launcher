import * as Sentry from '@sentry/react-native';
import {SENTRY_DSN, TELEMETRY} from '../config';

let started = false;

// Android package names look like com.example.app or com.example. Replace any such token
// so no installed or blocked app ever leaves the device.
const PACKAGE_RE = /\b[a-zA-Z][\w]*(?:\.[a-zA-Z_][\w]*)+\b/g;
export const scrubText = text =>
  typeof text === 'string' ? text.replace(PACKAGE_RE, '[app]') : text;

export function scrubEvent(event) {
  if (event.message) event.message = scrubText(event.message);
  const values = (event.exception && event.exception.values) || [];
  values.forEach(v => {
    v.value = scrubText(v.value);
  });
  // Breadcrumbs can carry console output, which may name apps: drop them.
  delete event.breadcrumbs;
  delete event.user;
  if (event.request) delete event.request;
  return event;
}

export function initTelemetry() {
  if (started || !TELEMETRY.crashReports) return false;
  Sentry.init({
    dsn: SENTRY_DSN,
    sendDefaultPii: false,
    tracesSampleRate: 0,
    enableAutoSessionTracking: false,
    // Keep the default ring buffer size: maxBreadcrumbs 0 crashes the
    // native NDK layer (segfault in sentry_add_breadcrumb). Drop them instead.
    beforeBreadcrumb: () => null,
    beforeSend: scrubEvent,
  });
  started = true;
  return true;
}

export function captureError(error, context) {
  if (!started) return;
  Sentry.withScope(scope => {
    scope.setTag('context', context);
    Sentry.captureException(error);
  });
}
