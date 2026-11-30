// App-wide configuration.
//
// The Sentry DSN only allows sending events to this project, so it is safe
// to ship inside the app. SENTRY_DSN in the build environment overrides it.
export const SENTRY_DSN =
  process.env.SENTRY_DSN ||
  'https://22ab06fd5ecd5bc5494d00315ada3cc3@o4512518894649344.ingest.de.sentry.io/4512519047741520';

export const TELEMETRY = {
  // Crash reports are on by default (the agreed consent model). Usage stats
  // stay off until an opt-in switch exists.
  crashReports: !!SENTRY_DSN,
  usageStats: false,
  // Never send: installed or blocked package names, app labels, PINs.
  maxBufferedErrors: 50,
};
