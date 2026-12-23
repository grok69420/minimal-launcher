import React, {useState, useEffect, useMemo} from 'react';
import {View, Text, ScrollView, StyleSheet, AppState, Alert} from 'react-native';
import PressScale from '../components/PressScale';
import {
  getInstalledApps,
  HELPER_FEATURES,
  isAccessibilityEnabled,
  isNotificationAccessEnabled,
  getFilteredNotifications,
  clearFilteredNotifications,
  canSetGrayscale,
  setGrayscale,
} from '../utils/nativeApi';
import {reportTo} from '../utils/report';
import ModeScheduleSheet from '../components/ModeScheduleSheet';
import {askAccessibility, askNotificationAccess} from '../utils/disclosures';
import ChoiceSheet from '../components/ChoiceSheet';
import AppPickerSheet from '../components/AppPickerSheet';
import {
  DEFAULT_SETTINGS,
  MAX_HOME_APPS,
  SWIPE_UP,
  THEMES,
  THEME_ORDER,
  FONTS,
  FONT_ORDER,
  TEXT_SCALES,
  ROTATION,
  withNames,
  NOTIF_FILTERS,
  GRAYSCALE,
  GRAYSCALE_ADB,
  defaultAllowed,
} from '../utils/settings';
import UsageSheet from '../components/UsageSheet';
import NotificationsSheet from '../components/NotificationsSheet';
import {STRICT_CHOICES, strictChoice} from '../utils/rules';

const noop = () => {};
const labelOf = (options, value) => (options.find(o => o.value === value) || {}).label;

export default function SettingsScreen({
  navigate,
  mode,
  settings = DEFAULT_SETTINGS,
  updateSettings = noop,
}) {
  const [apps, setApps] = useState([]);
  const [open, setOpen] = useState(null);
  const [helperOn, setHelperOn] = useState(false);

  const [notifAccess, setNotifAccess] = useState(false);
  const [hiddenNotifs, setHiddenNotifs] = useState([]);
  const [grayAllowed, setGrayAllowed] = useState(false);

  const checkHelper = () =>
    Promise.resolve()
      .then(() =>
        Promise.all([
          isAccessibilityEnabled(),
          isNotificationAccessEnabled(),
          getFilteredNotifications(),
          canSetGrayscale(),
        ]),
      )
      .then(([a11y, notif, list, gray]) => {
        setHelperOn(!!a11y);
        setNotifAccess(!!notif);
        setHiddenNotifs(list || []);
        setGrayAllowed(!!gray);
      })
      .catch(reportTo('settings.status'));
  useEffect(() => {
    checkHelper();
    const sub = AppState.addEventListener('change', s => s === 'active' && checkHelper());
    return () => sub.remove();
  }, []);

  // Turning on a helper feature sends the user to switch the helper on first.
  const toggleHelper = key => {
    const on = !settings[key];
    updateSettings({[key]: on});
    if (on && !helperOn) askAccessibility('settings.a11y');
  };

  useEffect(() => {
    getInstalledApps()
      // Pickers work by package, so one entry per app.
      .then(list => setApps(list.filter(a => !a.work)))
      .catch(reportTo('settings.apps'));
  }, []);

  const named = useMemo(() => withNames(apps, settings.names), [apps, settings.names]);
  const appName = pkg => {
    const a = named.find(x => x.packageName === pkg);
    return a ? a.appName : 'System default';
  };

  const themes = THEME_ORDER.map(k => ({value: k, label: THEMES[k].label}));
  const fonts = FONT_ORDER.map(k => ({value: k, label: FONTS[k].label}));

  const choices = {
    swipeUp: {title: 'Swipe up opens', options: SWIPE_UP},
    theme: {
      title: 'Colours',
      subtitle: 'Change with the mode, or keep one colour all day.',
      options: themes,
    },
    font: {title: 'Font', options: fonts},
    textScale: {title: 'Text size', options: TEXT_SCALES},
    rotation: {
      title: 'Screen rotation',
      subtitle: 'Turn the phone sideways for a two-column home screen.',
      options: ROTATION,
    },
    notifFilter: {
      title: 'Notification filter',
      subtitle:
        'Hides notifications from apps you didn’t allow. Calls and alarms always come through.',
      options: NOTIF_FILTERS,
    },
    grayscale: {
      title: 'Grayscale',
      subtitle: 'Turns the screen black and white, so apps are less tempting.',
      options: GRAYSCALE,
    },
    strict: {
      title: 'Strict mode',
      subtitle:
        'While it runs, blocking can’t be paused, apps can’t be unblocked, and a focus timer can’t be stopped early.',
      options: STRICT_CHOICES,
    },
  };
  const roles = {
    clockApp: {title: 'Clock app', subtitle: 'Opens when you tap the clock.'},
    phoneApp: {
      title: 'Phone app',
      subtitle: 'Opens when you swipe right on the home screen.',
    },
    cameraApp: {
      title: 'Camera app',
      subtitle: 'Opens when you swipe left on the home screen.',
    },
  };

  const fg = {color: mode.panelFg};

  const pick = (key, value) => {
    if (key === 'notifFilter') {
      const patch = {notifFilter: value};
      if (value !== 'off' && !settings.notifAllowed.length)
        patch.notifAllowed = defaultAllowed(apps);
      updateSettings(patch);
      if (value !== 'off' && !notifAccess) {
        askNotificationAccess('settings.notif');
      }
    } else if (key === 'grayscale') {
      updateSettings({grayscale: value});
      if (value !== 'off' && !grayAllowed) {
        Alert.alert(
          'One step on a computer',
          `Android only lets a computer allow grayscale. Connect the phone with USB debugging on and run:\n\n${GRAYSCALE_ADB}\n\nYou only need to do this once.`,
        );
      } else if (grayAllowed && value !== 'apps') {
        setGrayscale(value === 'always').catch(reportTo('settings.gray'));
      }
    } else if (key === 'strict') {
      const c = STRICT_CHOICES.find(x => x.value === value);
      updateSettings({strictModes: c ? c.modes : []});
    } else updateSettings({[key]: value});
    setOpen(null);
  };

  const choice = open && choices[open];
  const role = open && roles[open];

  return (
    <View style={[styles.container, {backgroundColor: mode.panel}]}>
      <View style={styles.header}>
        <PressScale
          onPress={() => navigate('home')}
          accessibilityRole="button"
          accessibilityLabel="Back to home"
          style={styles.back}>
          <Text style={[styles.backText, fg]} allowFontScaling={false}>‹</Text>
        </PressScale>
        <Text style={[styles.title, fg]} accessibilityRole="header">Settings</Text>
      </View>
      <ScrollView contentContainerStyle={styles.body}>
        <SettingSection fg={mode.panelFg} title="Gestures" />
        <SettingRow
          fg={mode.panelFg}
          label="Swipe up"
          value={labelOf(SWIPE_UP, settings.swipeUp)}
          onPress={() => setOpen('swipeUp')}
        />
        <Text style={[styles.note, fg]}>
          Swipe right for the phone, swipe left for the camera, and tap the clock for alarms.
        </Text>

        {HELPER_FEATURES ? (
          <>
            <SettingRow
              fg={mode.panelFg}
              label="Double-tap to lock"
              value={settings.doubleTapLock ? 'On' : 'Off'}
              onPress={() => toggleHelper('doubleTapLock')}
            />

            <SettingSection fg={mode.panelFg} title="Focus helper" />
            <SettingRow
              fg={mode.panelFg}
              label="Block short videos"
              value={settings.blockShorts ? 'On' : 'Off'}
              onPress={() => toggleHelper('blockShorts')}
            />
            <SettingRow
              fg={mode.panelFg}
              label="Block websites of blocked apps"
              value={settings.blockSites ? 'On' : 'Off'}
              onPress={() => toggleHelper('blockSites')}
            />
            <SettingRow
              fg={mode.panelFg}
              label="Accessibility helper"
              value={helperOn ? 'On' : 'Off, tap to turn on'}
              onPress={() => askAccessibility('settings.a11y')}
            />
            <Text style={[styles.note, {color: mode.panelFg}]}>
              Double-tap to lock and these two blockers need the helper. Short videos: YouTube Shorts
              and Instagram Reels. Websites: Chrome, Firefox, Brave, Edge, Samsung Internet and
              DuckDuckGo.
            </Text>
          </>
        ) : (
          <Text style={[styles.note, {color: mode.panelFg}]}>
            Double-tap to lock, short-video and website blocking, and the notification filter are
            in the full build. Play Protect blocks browser installs of apps that use accessibility
            or notification access, so this build leaves them out.
          </Text>
        )}

        <SettingSection fg={mode.panelFg} title="Apps" />
        <SettingRow
          fg={mode.panelFg}
          label="Home screen apps"
          value={settings.homeApps ? `${settings.homeApps.length} chosen` : 'Automatic'}
          onPress={() => setOpen('homeApps')}
        />
        {settings.homeApps ? (
          <SettingRow
            fg={mode.panelFg}
            label="Pick home apps automatically"
            onPress={() => pick('homeApps', null)}
          />
        ) : null}
        <SettingRow
          fg={mode.panelFg}
          label="Clock app"
          value={appName(settings.clockApp)}
          onPress={() => setOpen('clockApp')}
        />
        <SettingRow
          fg={mode.panelFg}
          label="Phone app"
          value={appName(settings.phoneApp)}
          onPress={() => setOpen('phoneApp')}
        />
        <SettingRow
          fg={mode.panelFg}
          label="Camera app"
          value={appName(settings.cameraApp)}
          onPress={() => setOpen('cameraApp')}
        />
        <SettingRow
          fg={mode.panelFg}
          label="Hidden apps"
          value={String(settings.hidden.length)}
          onPress={() => setOpen('hidden')}
        />

        <SettingSection fg={mode.panelFg} title="Distractions" />
        <SettingRow fg={mode.panelFg} label="Time today" onPress={() => setOpen('usage')} />
        {HELPER_FEATURES ? (
          <>
            <SettingRow
              fg={mode.panelFg}
              label="Notification filter"
              value={labelOf(NOTIF_FILTERS, settings.notifFilter)}
              onPress={() => setOpen('notifFilter')}
            />
            {settings.notifFilter !== 'off' ? (
              <>
                <SettingRow
                  fg={mode.panelFg}
                  label="Apps that can notify"
                  value={String(settings.notifAllowed.length)}
                  onPress={() => setOpen('notifAllowed')}
                />
                <SettingRow
                  fg={mode.panelFg}
                  label="Hidden notifications"
                  value={String(hiddenNotifs.length)}
                  onPress={() => setOpen('hiddenNotifs')}
                />
                {!notifAccess ? (
                  <SettingRow
                    fg={mode.panelFg}
                    label="Notification access"
                    value="Off, tap to turn on"
                    onPress={() => askNotificationAccess('settings.notif')}
                  />
                ) : null}
          </>
        ) : null}
          </>
        ) : null}
        <SettingRow
          fg={mode.panelFg}
          label="Grayscale"
          value={labelOf(GRAYSCALE, settings.grayscale)}
          onPress={() => setOpen('grayscale')}
        />
        {settings.grayscale === 'apps' ? (
          <SettingRow
            fg={mode.panelFg}
            label="Grayscale apps"
            value={String(settings.grayApps.length)}
            onPress={() => setOpen('grayApps')}
          />
        ) : null}
        {settings.grayscale !== 'off' && !grayAllowed ? (
          <Text style={[styles.note, {color: mode.panelFg}]} selectable>
            Grayscale needs a one-time step on a computer. With USB debugging on, run:{'\n'}
            {GRAYSCALE_ADB}
          </Text>
        ) : null}

        <SettingSection fg={mode.panelFg} title="Look" />
        <SettingRow
          fg={mode.panelFg}
          label="Colours"
          value={labelOf(themes, settings.theme)}
          onPress={() => setOpen('theme')}
        />
        <SettingRow
          fg={mode.panelFg}
          label="Font"
          value={labelOf(fonts, settings.font)}
          onPress={() => setOpen('font')}
        />
        <SettingRow
          fg={mode.panelFg}
          label="Text size"
          value={labelOf(TEXT_SCALES, settings.textScale)}
          onPress={() => setOpen('textScale')}
        />
        <SettingRow
          fg={mode.panelFg}
          label="12-hour clock"
          value={settings.clock12 ? 'On' : 'Off'}
          onPress={() => updateSettings({clock12: !settings.clock12})}
        />
        <SettingRow
          fg={mode.panelFg}
          label="Screen rotation"
          value={labelOf(ROTATION, settings.rotation)}
          onPress={() => setOpen('rotation')}
        />

        <SettingSection fg={mode.panelFg} title="Blocking" />
        <SettingRow fg={mode.panelFg} label="Mode schedule" onPress={() => setOpen('schedule')} />
        <SettingRow
          fg={mode.panelFg}
          label="Strict mode"
          value={labelOf(STRICT_CHOICES, strictChoice(settings.strictModes))}
          onPress={() => setOpen('strict')}
        />
        <SettingRow
          fg={mode.panelFg}
          label="Essential apps only"
          value={settings.essentialOnly ? 'On' : 'Off'}
          onPress={() => navigate('blocked')}
        />
        <SettingRow fg={mode.panelFg} label="Blocklist" onPress={() => navigate('blocked')} />
        <SettingRow
          fg={mode.panelFg}
          label="Permissions and setup"
          onPress={() => navigate('permissions')}
        />
        <SettingRow fg={mode.panelFg} label="Setup guide" onPress={() => navigate('guide')} />
      </ScrollView>

      {open === 'schedule' ? (
        <ModeScheduleSheet
          schedule={settings.modeSchedule}
          h12={settings.clock12}
          onClose={() => setOpen(null)}
          onSave={async modeSchedule => {
            if (await updateSettings({modeSchedule, pickedMode: null})) setOpen(null);
          }}
        />
      ) : null}
      <UsageSheet visible={open === 'usage'} apps={named} navigate={navigate} onClose={() => setOpen(null)} />
      <ChoiceSheet
        visible={!!choice}
        title={choice ? choice.title : ''}
        subtitle={choice ? choice.subtitle : undefined}
        options={choice ? choice.options : []}
        value={
          open === 'strict' ? strictChoice(settings.strictModes) : open ? settings[open] : null
        }
        onPick={v => pick(open, v)}
        onClose={() => setOpen(null)}
      />
      <AppPickerSheet
        visible={!!role}
        title={role ? role.title : ''}
        subtitle={role ? role.subtitle : undefined}
        apps={named}
        selected={role && settings[open] ? [settings[open]] : []}
        noneLabel="System default"
        onPick={v => pick(open, v)}
        onClose={() => setOpen(null)}
      />
      <AppPickerSheet
        visible={open === 'homeApps'}
        title="Home screen apps"
        subtitle={`Up to ${MAX_HOME_APPS}, in the order you tick them. A small screen may show fewer.`}
        apps={named}
        multi
        saveOnClose
        max={MAX_HOME_APPS}
        selected={settings.homeApps || []}
        onPick={v => pick('homeApps', v.length ? v : null)}
        onClose={() => setOpen(null)}
      />
      <AppPickerSheet
        visible={open === 'hidden'}
        title="Hidden apps"
        subtitle="Hidden apps stay installed. They are left out of the app list and search."
        apps={named}
        multi
        saveOnClose
        selected={settings.hidden}
        onPick={v => pick('hidden', v)}
        onClose={() => setOpen(null)}
      />
      <AppPickerSheet
        visible={open === 'notifAllowed'}
        title="Apps that can notify"
        subtitle="Everything else is hidden while the filter is on."
        apps={named}
        multi
        saveOnClose
        selected={settings.notifAllowed}
        onPick={v => pick('notifAllowed', v)}
        onClose={() => setOpen(null)}
      />
      <AppPickerSheet
        visible={open === 'grayApps'}
        title="Grayscale apps"
        subtitle="The screen turns black and white while one of these is open."
        apps={named}
        multi
        saveOnClose
        selected={settings.grayApps}
        onPick={v => pick('grayApps', v)}
        onClose={() => setOpen(null)}
      />
      <NotificationsSheet
        visible={open === 'hiddenNotifs'}
        items={hiddenNotifs}
        h12={settings.clock12}
        appName={pkg => (named.find(x => x.packageName === pkg) || {appName: pkg}).appName}
        onClear={() =>
          clearFilteredNotifications()
            .then(() => setHiddenNotifs([]))
            .catch(reportTo('settings.clearNotifs'))
        }
        onClose={() => setOpen(null)}
      />
    </View>
  );
}

function SettingRow({label, value, onPress, fg}) {
  const color = {color: fg};
  return (
    <PressScale
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={value ? `${label}: ${value}` : label}
      style={[styles.row, {borderBottomColor: fg}]}>
      <Text style={[styles.rowLabel, color]}>{label}</Text>
      {value ? <Text style={[styles.rowValue, color]}>{value}</Text> : null}
    </PressScale>
  );
}

function SettingSection({title, fg}) {
  return (
    <Text style={[styles.section, {color: fg}]} accessibilityRole="header">
      {title}
    </Text>
  );
}

const styles = StyleSheet.create({
  container: {flex: 1, paddingTop: 16},
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 12,
    gap: 4,
  },
  back: {
    width: 48,
    height: 48,
    alignItems: 'center',
    justifyContent: 'center',
  },
  backText: {fontSize: 34, lineHeight: 36},
  title: {fontSize: 28, fontWeight: '700'},
  body: {paddingHorizontal: 28, paddingBottom: 40},
  section: {
    marginTop: 28,
    marginBottom: 4,
    fontSize: 12,
    fontWeight: '700',
    letterSpacing: 1.5,
    textTransform: 'uppercase',
    opacity: 0.88,
  },
  row: {
    minHeight: 56,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    borderBottomWidth: StyleSheet.hairlineWidth,
    gap: 12,
  },
  rowLabel: {fontSize: 17, fontWeight: '500', flex: 1},
  rowValue: {
    fontSize: 15,
    fontWeight: '700',
    opacity: 0.88,
    maxWidth: '55%',
    textAlign: 'right',
  },
  note: {fontSize: 13, marginTop: 10, opacity: 0.88, lineHeight: 18},
});
