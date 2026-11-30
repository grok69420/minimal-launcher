import {TELEMETRY} from '../config';

// Keeps the most recent errors in memory so failures are no longer silent.
// When telemetry is switched on, this is the single place that forwards them.
const buffer = [];

export function reportError(error, context = 'unknown') {
  const entry = {
    context,
    message: error && error.message ? error.message : String(error),
    at: Date.now(),
  };
  buffer.push(entry);
  if (buffer.length > TELEMETRY.maxBufferedErrors) buffer.shift();
  if (__DEV__) {
    console.warn(`[${context}]`, entry.message);
  }
  return entry;
}

// Convenience for promise chains: .catch(reportTo('home.refresh'))
export const reportTo = context => error => reportError(error, context);

export const getRecentErrors = () => buffer.slice();
export const clearRecentErrors = () => {
  buffer.length = 0;
};
