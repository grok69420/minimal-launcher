// How long apps were used today, in words: 45 min, 2 h 5 min.
export function duration(ms) {
  const minutes = Math.floor(ms / 60000);
  if (minutes < 1) return 'under 1 min';
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  if (!h) return `${m} min`;
  return m ? `${h} h ${m} min` : `${h} h`;
}

// Apps used for at least a minute, longest first. Apps that aren't in the
// list (system screens) are left out.
export const usageRows = (usage, apps) =>
  apps
    .filter(a => usage[a.packageName] >= 60000)
    .map(a => ({...a, ms: usage[a.packageName]}))
    .sort((a, b) => b.ms - a.ms);
