# Minimal Launcher

An Android home screen that keeps the phone calm: a big clock, a few apps by name, and blocking for distracting apps. Built with React Native 0.88 and Kotlin.

## Features

**Home and apps**
- Focus modes (Focus, Evening, Sleep, Free time) on a schedule, each with its own blocklist if you want.
- Gestures: swipe up for all apps, app search or web search (your choice), swipe right for the phone, swipe left for the camera, tap the clock for alarms, and double-tap to lock (needs the focus helper).
- Choose up to 7 home screen apps, and which clock, phone and camera apps to use.
- Rename and hide apps, folders, app shortcuts, and work-profile apps.
- One colour scheme (emerald, ivory and gold, in `src/theme.js`), with a choice of font and text size.

**Blocking**
- Blocklist with an optional PIN, and a full-screen block screen that says when a block ends. A forgotten PIN can be removed after 24 hours.
- First-run setup guide, time spent per app today, and an optional 12-hour clock.
- Essential apps only: pick the apps you need, and every other app is hidden and blocked, including ones you install later. Phone, clock and Android settings always stay.
- Block an app for 5 minutes to 2 hours, or for a while after you leave it.
- Daily limit per app, from 15 minutes to 3 hours: once it's used up, the app is blocked until midnight.
- Pause before opening: a short "take a breath" screen.
- Time reminder: a thin bar fills at the top, then a "time's up" screen appears.
- Block every app in a folder.
- Strict mode: blocking can't be loosened during focus hours (and, if you choose, sleep hours).
- Focus timer: 25 or 50 minutes of Focus mode, with a notification at the end.

**Focus helper** (optional, in Android's Accessibility settings)
- Leaves YouTube Shorts and Instagram Reels.
- Leaves the websites of blocked apps in Chrome, Firefox, Brave, Edge, Samsung Internet and DuckDuckGo.

**Distractions**
- Notification filter (always, or during focus and sleep hours) with a list of what was hidden. Calls and alarms always come through.
- Grayscale for the whole phone or only for chosen apps. It needs a one-time grant from a computer:
  `adb shell pm grant com.minimallauncher android.permission.WRITE_SECURE_SETTINGS`

## Permissions

Blocking needs usage access and "display over other apps". Notification access, the accessibility helper and the grayscale grant are only needed for the features above that use them.

Android 15 and newer refuse both blocking permissions ("App was denied access") to apps installed from a browser or file. After Android has refused once, open Settings > Apps > Minimal Launcher, tap ⋮ and choose "Allow restricted settings", then grant them again. The permission screens in the app show these steps. If your phone has no such option, a computer can lift the lock:

```sh
adb shell appops set com.minimallauncher ACCESS_RESTRICTED_SETTINGS allow
```

## Installing

There are two builds of the same app:

- **Main** (`preview` on EAS, `assembleRelease`): everything except the focus helper and the notification filter. Installs straight from the browser.
- **Full** (`preview-full` on EAS, `assembleFull`): adds the accessibility focus helper (double-tap to lock, Shorts/Reels and website blocking) and the notification filter. In India and some other countries, Google Play Protect blocks browser, chat and file-manager installs of any app that declares those two services, so install it with `adb install -r app-full.apk`. It installs over the main build and keeps your settings.

Every push to the default branch builds the main APK. Build the full APK from Actions > "EAS Build — Android APK" > Run workflow > `preview-full`. The `Play Store — internal testing` workflow (off until `PLAY_INTERNAL=true`) is the other way to ship the full build without the block.

Privacy policy: [docs/privacy-policy.md](docs/privacy-policy.md).

## Development

```sh
npm ci
npx jest            # JS tests
npx eslint App.js index.js jest.setup.js src __tests__
cd android && ./gradlew testDebugUnitTest assembleDebug   # Kotlin tests and a debug APK
```

CI runs all of this on every pull request and uploads an installable release APK (`app-release-apk`) to each run. `.github/workflows/test-lab.yml` runs the app and the block screen test on 10 virtual phones in Firebase Test Lab. Results are in `docs/test-lab-findings.md`.
