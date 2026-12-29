import React, {useState, useEffect, useMemo} from 'react';
import {View, Text, ScrollView, StyleSheet, AppState, Alert, BackHandler} from 'react-native';
import PressScale from '../components/PressScale';
import ScreenHeader from '../components/ScreenHeader';
import Toggle from '../components/Toggle';
import {colors, GUTTER} from '../theme';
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

// Settings opens on a short list; each entry with a page opens its options.
const PAGES = {
  blocking: {title: 'Blocking', hint: 'Schedule, strict mode, essential apps'},
  home: {title: 'Home screen', hint: 'Apps, gestures, hidden apps'},
  look: {title: 'Look', hint: 'Font, text size, clock, rotation'},
  calm: {title: 'Distractions', hint: 'Time today, grayscale'},
};
const labelOf = (options, value) => (options.find(o => o.value === value) || {}).label;

export default function SettingsScreen({
  navigate,
  settings = DEFAULT_SETTINGS,
  updateSettings = noop,
}) {
  const [apps, setApps] = useState([]);
  const [open, setOpen] = useState(null);
  const [page, setPage] = useState(null);
  // Back leaves a page for the list; from the list the app takes it.
  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      if (!page) return false;
      setPage(null);
      return true;
    });
    return () => sub.remove();
  }, [page]);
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

  const fonts = FONT_ORDER.map(k => ({value: k, label: FONTS[k].label}));

  const choices = {
    swipeUp: {title: 'Swipe up opens', options: SWIPE_UP},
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

  const pages = {
    blocking: (
      <>
        <SettingRow label="Mode schedule" onPress={() => setOpen('schedule')} />
        <SettingRow
          label="Strict mode"
          value={labelOf(STRICT_CHOICES, strictChoice(settings.strictModes))}
          onPress={() => setOpen('strict')}
        />
        <SettingRow
          label="Essential apps only"
          value={settings.essentialOnly ? 'On' : 'Off'}
          onPress={() => navigate('blocked')}
        />
        {HELPER_FEATURES ? (
          <>
            <SettingRow
              label="Block short videos"
              on={settings.blockShorts}
              onPress={() => toggleHelper('blockShorts')}
            />
            <SettingRow
              label="Block websites of blocked apps"
              on={settings.blockSites}
              onPress={() => toggleHelper('blockSites')}
            />
            <SettingRow
              label="Accessibility helper"
              value={helperOn ? 'On' : 'Off, tap to turn on'}
              onPress={() => askAccessibility('settings.a11y')}
            />
            <Text style={styles.note}>
              The two blockers above need the helper. Short videos: YouTube Shorts and Instagram
              Reels. Websites: Chrome, Firefox, Brave, Edge, Samsung Internet and DuckDuckGo.
            </Text>
          </>
        ) : (
          <Text style={styles.note}>
            Short-video and website blocking, double-tap to lock and the notification filter are in
            the full build. Play Protect blocks browser installs of apps that use accessibility or
            notification access, so this build leaves them out.
          </Text>
        )}
      </>
    ),
    home: (
      <>
        <SettingRow
          label="Home screen apps"
          value={settings.homeApps ? `${settings.homeApps.length} chosen` : 'Automatic'}
          onPress={() => setOpen('homeApps')}
        />
        {settings.homeApps ? (
          <SettingRow label="Pick home apps automatically" onPress={() => pick('homeApps', null)} />
        ) : null}
        <SettingRow
          label="Hidden apps"
          value={String(settings.hidden.length)}
          onPress={() => setOpen('hidden')}
        />
        <SettingRow
          label="Swipe up"
          value={labelOf(SWIPE_UP, settings.swipeUp)}
          onPress={() => setOpen('swipeUp')}
        />
        {HELPER_FEATURES ? (
          <SettingRow
            label="Double-tap to lock"
            on={settings.doubleTapLock}
            onPress={() => toggleHelper('doubleTapLock')}
          />
        ) : null}
        <SettingRow
          label="Clock app"
          value={appName(settings.clockApp)}
          onPress={() => setOpen('clockApp')}
        />
        <SettingRow
          label="Phone app"
          value={appName(settings.phoneApp)}
          onPress={() => setOpen('phoneApp')}
        />
        <SettingRow
          label="Camera app"
          value={appName(settings.cameraApp)}
          onPress={() => setOpen('cameraApp')}
        />
        <Text style={styles.note}>
          Swipe right for the phone, swipe left for the camera, and tap the clock for alarms.
        </Text>
      </>
    ),
    look: (
      <>
        <SettingRow
          label="Font"
          value={labelOf(fonts, settings.font)}
          onPress={() => setOpen('font')}
        />
        <SettingRow
          label="Text size"
          value={labelOf(TEXT_SCALES, settings.textScale)}
          onPress={() => setOpen('textScale')}
        />
        <SettingRow
          label="12-hour clock"
          on={settings.clock12}
          onPress={() => updateSettings({clock12: !settings.clock12})}
        />
        <SettingRow
          label="Screen rotation"
          value={labelOf(ROTATION, settings.rotation)}
          onPress={() => setOpen('rotation')}
        />
      </>
    ),
    calm: (
      <>
        <SettingRow label="Time today" onPress={() => setOpen('usage')} />
        {HELPER_FEATURES ? (
          <>
            <SettingRow
              label="Notification filter"
              value={labelOf(NOTIF_FILTERS, settings.notifFilter)}
              onPress={() => setOpen('notifFilter')}
            />
            {settings.notifFilter !== 'off' ? (
              <>
                <SettingRow
                  label="Apps that can notify"
                  value={String(settings.notifAllowed.length)}
                  onPress={() => setOpen('notifAllowed')}
                />
                <SettingRow
                  label="Hidden notifications"
                  value={String(hiddenNotifs.length)}
                  onPress={() => setOpen('hiddenNotifs')}
                />
                {!notifAccess ? (
                  <SettingRow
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
          label="Grayscale"
          value={labelOf(GRAYSCALE, settings.grayscale)}
          onPress={() => setOpen('grayscale')}
        />
        {settings.grayscale === 'apps' ? (
          <SettingRow
            label="Grayscale apps"
            value={String(settings.grayApps.length)}
            onPress={() => setOpen('grayApps')}
          />
        ) : null}
        {settings.grayscale !== 'off' && !grayAllowed ? (
          <Text style={styles.note} selectable>
            Grayscale needs a one-time step on a computer. With USB debugging on, run:{'\n'}
            {GRAYSCALE_ADB}
          </Text>
        ) : null}
      </>
    ),
  };
  const pageRow = key => (
    <SettingRow label={PAGES[key].title} hint={PAGES[key].hint} onPress={() => setPage(key)} />
  );

  return (
    <View style={styles.container}>
      <ScreenHeader
        title={page ? PAGES[page].title : 'Settings'}
        backLabel={page ? 'Back to settings' : 'Back to home'}
        onBack={() => (page ? setPage(null) : navigate('home'))}
      />
      <ScrollView key={page || 'list'} contentContainerStyle={styles.body}>
        {page ? (
          pages[page]
        ) : (
          <>
            <SettingRow
              label="Blocklist"
              hint="The apps you want to stay away from"
              onPress={() => navigate('blocked')}
            />
            {pageRow('blocking')}
            {pageRow('home')}
            {pageRow('look')}
            {pageRow('calm')}
            <SettingRow
              label="Permissions and setup"
              hint="Check that blocking works"
              onPress={() => navigate('permissions')}
            />
            <SettingRow
              label="Setup guide"
              hint="Go through the first steps again"
              onPress={() => navigate('guide')}
            />
          </>
        )}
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

// on: for a row that is a switch itself. value: what the page or sheet it opens is set to.
function SettingRow({label, value, hint, on, onPress}) {
  const isSwitch = on !== undefined;
  return (
    <PressScale
      onPress={onPress}
      accessibilityRole={isSwitch ? 'switch' : 'button'}
      accessibilityState={isSwitch ? {checked: !!on} : undefined}
      accessibilityLabel={value ? `${label}: ${value}` : label}
      accessibilityHint={hint}
      style={styles.row}>
      <View style={styles.rowText}>
        <Text style={styles.rowLabel}>{label}</Text>
        {hint ? <Text style={styles.rowHint}>{hint}</Text> : null}
      </View>
      {value ? <Text style={styles.rowValue}>{value}</Text> : null}
      {isSwitch ? <Toggle on={on} /> : null}
    </PressScale>
  );
}

const styles = StyleSheet.create({
  container: {flex: 1, backgroundColor: colors.bg},
  body: {paddingHorizontal: GUTTER, paddingBottom: 48},
  row: {
    minHeight: 64,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingVertical: 12,
    gap: 20,
  },
  rowText: {flex: 1},
  rowLabel: {color: colors.text, fontSize: 18},
  rowHint: {color: colors.dim, fontSize: 14, lineHeight: 20, marginTop: 4},
  rowValue: {color: colors.gold, fontSize: 15, maxWidth: '50%', textAlign: 'right'},
  note: {color: colors.dim, fontSize: 14, marginTop: 20, lineHeight: 21},
});
