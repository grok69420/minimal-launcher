import {TITLE_FONT} from '../theme';
import {getSetting, setSetting} from './nativeApi';
import {DEFAULT_SCHEDULE, MODE_ORDER, normalizeSchedule} from './modes';

// Launcher preferences, saved as one JSON string on the device.
export const DEFAULT_SETTINGS = {
  swipeUp: 'apps', // 'apps' | 'search' | 'web'
  clockApp: null, // package, or null for the system clock
  phoneApp: null,
  cameraApp: null,
  homeApps: null, // list of packages, or null to pick automatically
  names: {}, // package -> name the user chose
  hidden: [], // packages left out of the app list
  essentialOnly: false, // hide and block every app not in essentialApps
  essentialApps: [], // see utils/essentials.js
  font: 'system',
  textScale: 1,
  modeSchedule: DEFAULT_SCHEDULE,
  focusMinutes: 25,
  appRules: {}, // package -> {delay, timer, exitBlock, daily}; see utils/rules.js
  strictModes: [], // modes during which blocking can't be loosened
  doubleTapLock: false,
  blockShorts: false, // YouTube Shorts and Instagram Reels
  blockSites: false, // websites of blocked apps, in browsers
  notifFilter: 'off', // 'off' | 'always' | 'focus'
  notifAllowed: [], // apps whose notifications still show
  grayscale: 'off', // 'off' | 'always' | 'apps'
  grayApps: [],
  folders: [], // see utils/folders.js
  rotation: 'phone', // 'phone' | 'always' | 'portrait'
  pickedMode: null, // {mode, until}: a mode picked by hand; see utils/modes.js
  modeBlocks: {}, // mode -> packages also blocked while that mode is on
  clock12: false,
  guideDone: false, // the first-run guide was finished or skipped
};

export const NOTIF_FILTERS = [
  {value: 'off', label: 'Off'},
  {value: 'always', label: 'Always'},
  {value: 'focus', label: 'During focus and sleep hours'},
];

export const ROTATION = [
  {value: 'phone', label: 'Follow phone setting'},
  {value: 'always', label: 'Always turn'},
  {value: 'portrait', label: 'Portrait only'},
];

export const GRAYSCALE = [
  {value: 'off', label: 'Off'},
  {value: 'always', label: 'Always'},
  {value: 'apps', label: 'Only in chosen apps'},
];

export const GRAYSCALE_ADB =
  'adb shell pm grant com.minimallauncher android.permission.WRITE_SECURE_SETTINGS';

// Apps that should keep notifying when the filter is first turned on.
const KEEP_NOTIFYING = [
  'dialer',
  'messaging',
  'mms',
  'contacts',
  'calendar',
  'deskclock',
  'clock',
  'whatsapp',
  'telegram',
  'signal',
];
export function defaultAllowed(apps) {
  return apps
    .map(a => a.packageName)
    .filter(p => KEEP_NOTIFYING.some(word => p.toLowerCase().includes(word)));
}

const KEY = 'launcher';
export const MAX_HOME_APPS = 7;

export function parseSettings(raw) {
  let value = {};
  try {
    value = raw ? JSON.parse(raw) : {};
  } catch (e) {
    value = null;
  }
  const saved = !!value && typeof value === 'object' && !Array.isArray(value) && !!raw;
  if (!saved) value = {};
  // A value of the wrong type would crash the home screen on every start.
  const kind = v => (Array.isArray(v) ? 'array' : typeof v);
  const usable = Object.entries(value).filter(([k, v]) => {
    const base = DEFAULT_SETTINGS[k];
    if (k === 'pickedMode') return !!v && typeof v.mode === 'string' && Number.isFinite(v.until);
    if (k === 'homeApps') return v === null || Array.isArray(v);
    if (k.endsWith('App')) return v === null || typeof v === 'string';
    return v !== null && (base === undefined || kind(v) === kind(base));
  });
  value = Object.fromEntries(usable);
  return {
    ...DEFAULT_SETTINGS,
    ...value,
    modeSchedule: normalizeSchedule(value.modeSchedule),
    modeBlocks: Object.fromEntries(
      MODE_ORDER.filter(m => Array.isArray(value.modeBlocks?.[m])).map(m => [
        m,
        value.modeBlocks[m].filter(p => typeof p === 'string'),
      ]),
    ),
    // Settings saved before the guide existed belong to someone already set up.
    guideDone: value.guideDone ?? saved,
    focusMinutes: value.focusMinutes === 50 ? 50 : 25,
  };
}

export const loadSettings = () =>
  Promise.resolve()
    .then(() => getSetting(KEY))
    .then(parseSettings);
export const saveSettings = settings => setSetting(KEY, JSON.stringify(settings));

// Apps with the user's names, sorted by the name shown.
export function withNames(apps, names = {}) {
  return apps
    .map(a => (names[a.packageName] ? {...a, appName: names[a.packageName]} : a))
    .sort((a, b) => a.appName.localeCompare(b.appName));
}

export const SWIPE_UP = [
  {value: 'apps', label: 'All apps'},
  {value: 'search', label: 'Search apps'},
  {value: 'web', label: 'Web search'},
];

// Marcellus comes with the app; every Android phone ships the others. The
// default's key is 'system' because saved settings hold that for everyone who
// never chose a font.
export const FONTS = {
  system: {label: 'Royal', family: TITLE_FONT},
  plain: {label: 'Plain', family: 'sans-serif'},
  light: {label: 'Light', family: 'sans-serif-light'},
  condensed: {label: 'Condensed', family: 'sans-serif-condensed'},
  serif: {label: 'Serif', family: 'serif'},
  mono: {label: 'Mono', family: 'monospace'},
};
export const FONT_ORDER = ['system', 'plain', 'light', 'condensed', 'serif', 'mono'];

export const TEXT_SCALES = [
  {value: 0.85, label: 'Small'},
  {value: 1, label: 'Default'},
  {value: 1.15, label: 'Large'},
  {value: 1.3, label: 'Extra large'},
];

// Text style for a base size, with the user's font and size.
export function textStyle(settings, size) {
  return {
    fontSize: Math.round(size * (settings.textScale || 1)),
    fontFamily: (FONTS[settings.font] || FONTS.system).family,
  };
}
