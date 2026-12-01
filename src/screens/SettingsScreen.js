import React, {useState, useEffect, useMemo} from 'react';
import {View, Text, Pressable, ScrollView, StyleSheet, AppState} from 'react-native';
import {
  getInstalledApps,
  isAccessibilityEnabled,
  openAccessibilitySettings,
} from '../utils/nativeApi';
import {reportTo} from '../utils/report';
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
  withNames,
} from '../utils/settings';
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

  const checkHelper = () =>
    Promise.resolve()
      .then(() => isAccessibilityEnabled())
      .then(v => setHelperOn(!!v))
      .catch(reportTo('settings.a11y'));
  useEffect(() => {
    checkHelper();
    const sub = AppState.addEventListener('change', s => s === 'active' && checkHelper());
    return () => sub.remove();
  }, []);

  // Turning on a helper feature sends the user to switch the helper on first.
  const toggleHelper = key => {
    const on = !settings[key];
    updateSettings({[key]: on});
    if (on && !helperOn) openAccessibilitySettings().catch(reportTo('settings.a11y'));
  };

  useEffect(() => {
    getInstalledApps()
      .then(list => setApps(list))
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
    if (key === 'strict') {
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
        <Pressable
          onPress={() => navigate('home')}
          accessibilityRole="button"
          accessibilityLabel="Back to home"
          style={styles.back}>
          <Text style={[styles.backText, fg]}>‹</Text>
        </Pressable>
        <Text style={[styles.title, fg]}>Settings</Text>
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
          onPress={() => openAccessibilitySettings().catch(reportTo('settings.a11y'))}
        />
        <Text style={[styles.note, {color: mode.panelFg}]}>
          Double-tap to lock and these two blockers need the helper. Short videos: YouTube Shorts
          and Instagram Reels. Websites: Chrome, Firefox, Brave, Edge, Samsung Internet and
          DuckDuckGo.
        </Text>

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

        <SettingSection fg={mode.panelFg} title="Blocking" />
        <SettingRow
          fg={mode.panelFg}
          label="Strict mode"
          value={labelOf(STRICT_CHOICES, strictChoice(settings.strictModes))}
          onPress={() => setOpen('strict')}
        />
        <SettingRow fg={mode.panelFg} label="Blocklist" onPress={() => navigate('blocked')} />
        <SettingRow
          fg={mode.panelFg}
          label="Permissions and setup"
          onPress={() => navigate('permissions')}
        />
      </ScrollView>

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
        subtitle={`Up to ${MAX_HOME_APPS}, in the order you tick them.`}
        apps={named}
        multi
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
        selected={settings.hidden}
        onPick={v => pick('hidden', v)}
        onClose={() => setOpen(null)}
      />
    </View>
  );
}

function SettingRow({label, value, onPress, fg}) {
  const color = {color: fg};
  return (
    <Pressable
      onPress={onPress}
      accessibilityRole="button"
      accessibilityLabel={value ? `${label}: ${value}` : label}
      style={({pressed}) => [styles.row, {borderBottomColor: fg}, pressed && styles.pressed]}>
      <Text style={[styles.rowLabel, color]}>{label}</Text>
      {value ? <Text style={[styles.rowValue, color]}>{value}</Text> : null}
    </Pressable>
  );
}

function SettingSection({title, fg}) {
  return <Text style={[styles.section, {color: fg}]}>{title}</Text>;
}

const styles = StyleSheet.create({
  container: {flex: 1, paddingTop: 48},
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: 12,
    gap: 4,
  },
  back: {
    width: 44,
    height: 44,
    alignItems: 'center',
    justifyContent: 'center',
  },
  backText: {fontSize: 34, lineHeight: 36},
  title: {fontSize: 28, fontWeight: '700'},
  body: {paddingHorizontal: 24, paddingBottom: 40},
  section: {
    marginTop: 28,
    marginBottom: 4,
    fontSize: 12,
    fontWeight: '700',
    letterSpacing: 1.5,
    textTransform: 'uppercase',
    opacity: 0.8,
  },
  row: {
    minHeight: 56,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    borderBottomWidth: StyleSheet.hairlineWidth,
    gap: 12,
  },
  pressed: {opacity: 0.6},
  rowLabel: {fontSize: 17, fontWeight: '500', flexShrink: 1},
  rowValue: {
    fontSize: 15,
    fontWeight: '700',
    opacity: 0.85,
    flexShrink: 1,
    textAlign: 'right',
  },
  note: {fontSize: 13, marginTop: 10, opacity: 0.8, lineHeight: 18},
});
