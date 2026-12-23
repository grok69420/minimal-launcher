import {NativeModules} from 'react-native';

const {InstalledAppsModule, AppBlockerModule} = NativeModules;

// Only the "full" build has the accessibility helper and notification filter.
// The main build leaves them out so Play Protect doesn't block browser installs.
const constants = AppBlockerModule?.getConstants ? AppBlockerModule.getConstants() : AppBlockerModule;
export const HELPER_FEATURES = constants?.helperFeatures === true;

// ---- Apps -----------------------------------------------------------------
export const getInstalledApps = () => InstalledAppsModule.getInstalledApps();
export const launchApp = packageName => AppBlockerModule.launchApp(packageName);

// ---- Touch feedback -------------------------------------------------------
// kind: 'reject' (wrong PIN) | 'longPress'. Follows the phone's own touch
// vibration setting, and does nothing on phones without a vibrator.
export const haptic = kind => AppBlockerModule?.haptic?.(kind);

// ---- Blocklist ------------------------------------------------------------
export const getBlockedApps = () => AppBlockerModule.getBlockedApps();
export const setBlockedApps = packages => AppBlockerModule.setBlockedApps(packages);
export const isBlockingEnabled = () => AppBlockerModule.isBlockingEnabled();
export const setBlockingEnabled = enabled => AppBlockerModule.setBlockingEnabled(enabled);
export const startBlockerService = () => AppBlockerModule.startBlockerService();

// ---- Permissions ----------------------------------------------------------
export const getPermissionStatus = () => AppBlockerModule.getPermissionStatus();

export const hasUsageStatsPermission = () => AppBlockerModule.hasUsageStatsPermission();
export const openUsageStatsSettings = () => AppBlockerModule.openUsageStatsSettings();

export const hasOverlayPermission = () => AppBlockerModule.hasOverlayPermission();
export const openOverlaySettings = () => AppBlockerModule.openOverlaySettings();

// App info, where Android 15+ keeps "Allow restricted settings".
export const openAppInfo = () => AppBlockerModule.openAppInfo();

export const hasNotificationPermission = () => AppBlockerModule.hasNotificationPermission();
export const requestNotificationPermission = () => AppBlockerModule.requestNotificationPermission();

export const isBatteryOptimizationIgnored = () => AppBlockerModule.isBatteryOptimizationIgnored();
export const requestIgnoreBatteryOptimization = () =>
  AppBlockerModule.requestIgnoreBatteryOptimization();

export const isDefaultLauncher = () => AppBlockerModule.isDefaultLauncher();
export const openHomeSettings = () => AppBlockerModule.openHomeSettings();

// ---- Security PIN ---------------------------------------------------------
export const hasPin = () => AppBlockerModule.hasPin();
export const setPin = pin => AppBlockerModule.setPin(pin);
export const verifyPin = pin => AppBlockerModule.verifyPin(pin);
export const clearPin = () => AppBlockerModule.clearPin();
// Forgotten PIN: it can be removed a day after asking. getPinReset resolves
// the wait left in ms (0 = can be removed now), or -1 if nobody asked.
export const getPinReset = () => AppBlockerModule.getPinReset();
export const startPinReset = () => AppBlockerModule.startPinReset();
export const finishPinReset = () => AppBlockerModule.finishPinReset();

// ---- Launcher settings (one JSON string per key) --------------------------
export const getSetting = key => AppBlockerModule.getSetting(key);
export const setSetting = (key, value) => AppBlockerModule.setSetting(key, value);

// ---- System apps and shortcuts ---------------------------------------------
// kind: 'clock' | 'phone' | 'camera' | 'websearch'
export const openDefault = kind => AppBlockerModule.openDefault(kind);
export const getShortcuts = packageName => InstalledAppsModule.getShortcuts(packageName);
export const startShortcut = (packageName, id) =>
  InstalledAppsModule.startShortcut(packageName, id);

// ---- Timed blocks and the focus timer --------------------------------------
export const blockFor = (packageName, minutes) => AppBlockerModule.blockFor(packageName, minutes);
export const clearTempBlock = packageName => AppBlockerModule.clearTempBlock(packageName);
export const getTempBlocks = () => AppBlockerModule.getTempBlocks();
export const startFocusTimer = minutes => AppBlockerModule.startFocusTimer(minutes);
export const stopFocusTimer = () => AppBlockerModule.stopFocusTimer();
export const getFocusState = () => AppBlockerModule.getFocusState();

// ---- Accessibility helper (double-tap lock, shorts, websites) ------------
export const isAccessibilityEnabled = () => AppBlockerModule.isAccessibilityEnabled();
export const openAccessibilitySettings = () => AppBlockerModule.openAccessibilitySettings();
export const lockScreen = () => AppBlockerModule.lockScreen();
export const setRotation = value => AppBlockerModule.setRotation(value);

// ---- Notification filter and grayscale -------------------------------------
export const isNotificationAccessEnabled = () => AppBlockerModule.isNotificationAccessEnabled();
export const openNotificationAccessSettings = () =>
  AppBlockerModule.openNotificationAccessSettings();
export const getFilteredNotifications = () =>
  AppBlockerModule.getFilteredNotifications().then(raw => {
    try {
      const list = JSON.parse(raw || '[]');
      return Array.isArray(list) ? list : [];
    } catch (e) {
      return [];
    }
  });
export const clearFilteredNotifications = () => AppBlockerModule.clearFilteredNotifications();
export const canSetGrayscale = () => AppBlockerModule.canSetGrayscale();
export const setGrayscale = on => AppBlockerModule.setGrayscale(on);

// The phone's time picker. Takes and resolves minutes after midnight; -1 if
// the user cancels.
export const pickTime = (minute, h12 = false) => AppBlockerModule.pickTime(minute, h12);

// ---- Time spent in apps today ---------------------------------------------
// Resolves {package: ms} since midnight; empty without usage access.
export const getUsageToday = () => AppBlockerModule.getUsageToday();

// ---- Work profile -----------------------------------------------------------
export const launchProfileApp = (packageName, className, user) =>
  InstalledAppsModule.launchProfileApp(packageName, className, user);
