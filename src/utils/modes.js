// Focus modes. Each mode recolours the whole home screen. The mode follows
// the schedule below unless the user picks one by hand.
export const MODES = {
  focus: {
    key: 'focus',
    name: 'Focus',
    bg: '#FF5A1F',
    fg: '#141414',
    panel: '#141414',
    panelFg: '#FF5A1F',
    schedule: 'Weekdays 9:00 to 18:00',
  },
  evening: {
    key: 'evening',
    name: 'Evening',
    bg: '#2B4BFF',
    fg: '#FFFFFF',
    panel: '#0E1A66',
    panelFg: '#FFFFFF',
    schedule: 'Every day 18:00 to 22:30',
  },
  sleep: {
    key: 'sleep',
    name: 'Sleep',
    bg: '#1E1030',
    fg: '#D9CFFF',
    panel: '#0F0819',
    panelFg: '#D9CFFF',
    schedule: 'Every night 22:30 to 7:00',
  },
  free: {
    key: 'free',
    name: 'Free time',
    bg: '#F2EFE6',
    fg: '#141414',
    panel: '#141414',
    panelFg: '#F2EFE6',
    schedule: 'Any time outside the others',
  },
};

export const MODE_ORDER = ['focus', 'evening', 'sleep', 'free'];

const minutes = date => date.getHours() * 60 + date.getMinutes();

// Which mode the schedule says applies at `date`.
export function scheduledMode(date) {
  const m = minutes(date);
  const day = date.getDay(); // 0 = Sunday
  const weekday = day >= 1 && day <= 5;
  if (m >= 22 * 60 + 30 || m < 7 * 60) return 'sleep';
  if (m >= 18 * 60) return 'evening';
  if (weekday && m >= 9 * 60) return 'focus';
  return 'free';
}

const pad = n => String(n).padStart(2, '0');

// When the scheduled mode ends, as "HH:MM", or null for free time.
export function modeEndsAt(key) {
  if (key === 'focus') return '18:00';
  if (key === 'evening') return '22:30';
  if (key === 'sleep') return '7:00';
  return null;
}

export const clockParts = date => ({
  hh: pad(date.getHours()),
  mm: pad(date.getMinutes()),
});
