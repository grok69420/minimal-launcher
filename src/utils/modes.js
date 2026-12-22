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
  },
  evening: {
    key: 'evening',
    name: 'Evening',
    bg: '#2B4BFF',
    fg: '#FFFFFF',
    panel: '#0E1A66',
    panelFg: '#FFFFFF',
  },
  sleep: {
    key: 'sleep',
    name: 'Sleep',
    bg: '#1E1030',
    fg: '#D9CFFF',
    panel: '#0F0819',
    panelFg: '#D9CFFF',
  },
  free: {
    key: 'free',
    name: 'Free time',
    bg: '#F2EFE6',
    fg: '#141414',
    panel: '#141414',
    panelFg: '#F2EFE6',
  },
};

export const MODE_ORDER = ['focus', 'evening', 'sleep', 'free'];

export const SCHEDULE_MODES = ['focus', 'evening', 'sleep'];
export const WEEKDAYS = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday'];

export const DEFAULT_SCHEDULE = WEEKDAYS.map((_, day) => ({
  focus: day >= 1 && day <= 5 ? [9 * 60, 18 * 60] : null,
  evening: [18 * 60, 22 * 60 + 30],
  sleep: [22 * 60 + 30, 7 * 60],
}));

const dayMinutes = 24 * 60;
const pad = n => String(n).padStart(2, '0');
const validMinute = n => Number.isInteger(n) && n >= 0 && n < dayMinutes;

export function normalizeSchedule(value) {
  if (!Array.isArray(value) || value.length !== 7) return DEFAULT_SCHEDULE;
  return DEFAULT_SCHEDULE.map((defaults, day) => Object.fromEntries(
    SCHEDULE_MODES.map(key => {
      const slot = value[day]?.[key];
      const valid = Array.isArray(slot) && slot.length === 2 && slot.every(validMinute) && slot[0] !== slot[1];
      return [key, slot === null || valid ? slot : defaults[key]];
    }),
  ));
}

// Times shown to the user, in the clock style they chose: 18:05 or 6:05 PM.
export function timeText(minute, h12 = false) {
  if (!h12) return formatScheduleTime(minute);
  const h = Math.floor(minute / 60);
  return `${h % 12 || 12}:${pad(minute % 60)} ${h < 12 ? 'AM' : 'PM'}`;
}
export const timeOfDay = (date, h12) => timeText(date.getHours() * 60 + date.getMinutes(), h12);

export function formatScheduleTime(minute) {
  return `${pad(Math.floor(minute / 60))}:${pad(minute % 60)}`;
}

export function parseScheduleTime(text) {
  const match = /^(\d{2}):?(\d{2})$/.exec(text.trim());
  if (!match || Number(match[1]) > 23 || Number(match[2]) > 59) return null;
  return Number(match[1]) * 60 + Number(match[2]);
}

// The day owns the start of a slot. Overnight slots may still be active
// on the following day, even if that day has the mode switched off.
export function scheduledMode(date, schedule = DEFAULT_SCHEDULE) {
  const minute = date.getHours() * 60 + date.getMinutes();
  const day = date.getDay();
  const today = schedule[day];
  const yesterday = schedule[(day + 6) % 7];
  for (const key of ['sleep', 'evening', 'focus']) {
    const slot = today[key];
    const previous = yesterday[key];
    if (slot && minute >= slot[0] && (slot[0] > slot[1] || minute < slot[1])) return key;
    if (previous && previous[0] > previous[1] && minute < previous[1]) return key;
  }
  return 'free';
}

// When the schedule next moves to another mode, or null if it never does.
// Scan actual instants so a spring clock jump or a repeated fall hour is
// evaluated the same way as the mode displayed when the clock reaches it.
export function scheduledChange(date, schedule = DEFAULT_SCHEDULE) {
  const key = scheduledMode(date, schedule);
  const next = new Date(Math.floor(date.getTime() / 60_000) * 60_000);
  const end = next.getTime() + 8 * dayMinutes * 60_000;
  while (next.getTime() < end) {
    next.setTime(next.getTime() + 60_000);
    if (scheduledMode(next, schedule) !== key) return next;
  }
  return null;
}

export function scheduledEnd(date, key, schedule = DEFAULT_SCHEDULE, h12 = false) {
  if (key === 'free' || scheduledMode(date, schedule) !== key) return null;
  const end = scheduledChange(date, schedule);
  return end ? timeOfDay(end, h12) : null;
}

// A mode picked by hand lasts until the schedule next changes (until: 0 if it
// never does). LauncherConfig.currentMode in the blocker follows the same rule.
export const pickedNow = (picked, now) =>
  picked && MODES[picked.mode] && (picked.until === 0 || now < picked.until) ? picked.mode : null;

export function pickMode(key, date, schedule = DEFAULT_SCHEDULE) {
  if (key === scheduledMode(date, schedule)) return null;
  const end = scheduledChange(date, schedule);
  return {mode: key, until: end ? end.getTime() : 0};
}

export const currentMode = (settings, date) =>
  pickedNow(settings.pickedMode, date.getTime()) || scheduledMode(date, settings.modeSchedule);

export const clockParts = (date, h12 = false) => ({
  hh: h12 ? String(date.getHours() % 12 || 12) : pad(date.getHours()),
  mm: pad(date.getMinutes()),
});
