// App-wide configuration.
//
// Crash reporting stays off until a Sentry DSN is supplied. When it is,
// SENTRY_DSN is read from the build environment and the Sentry SDK is wired in
// src/utils/report.js. Nothing is ever sent while TELEMETRY.enabled is false.
export const SENTRY_DSN = process.env.SENTRY_DSN || '';

export const TELEMETRY = {
  enabled: false,
  // Never send these: installed or blocked package names, app labels, PINs.
  maxBufferedErrors: 50,
};
