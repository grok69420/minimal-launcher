# Minimal Launcher

An Android home screen that keeps the phone calm: a big clock, a few apps by name, and blocking for distracting apps. Built with React Native 0.88 and Kotlin.

## Features

**Home and apps**
- Focus modes (Focus, Evening, Sleep, Free time) on a schedule, each with its own colour.
- Gestures: swipe up for all apps, app search or web search (your choice), swipe right for the phone, swipe left for the camera, tap the clock for alarms, and double-tap to lock (needs the focus helper).
- Choose up to 7 home screen apps, and which clock, phone and camera apps to use.
- Rename and hide apps, folders, app shortcuts, and work-profile apps.
- Colours, font and text size.

**Blocking**
- Blocklist with an optional PIN, and a full-screen block screen.
- Block an app for 5 minutes to 2 hours, or for a while after you leave it.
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

## Installing

Install from the Play Store internal testing link. In India and some other countries, Google Play Protect blocks any app that has an accessibility service or notification access when it is installed from a browser, chat app or file manager, so the APK from the expo.dev build page gets blocked there. Installs from the Play Store are not blocked, and updates arrive on their own. The `Play Store — internal testing` workflow builds and uploads every push once `PLAY_INTERNAL=true` is set (see the comment at the top of that workflow). For development, `adb install` still works.

Privacy policy: [docs/privacy-policy.md](docs/privacy-policy.md).

## Development

```sh
npm ci
npx jest            # JS tests
npx eslint App.js index.js jest.setup.js src __tests__
cd android && ./gradlew testDebugUnitTest assembleDebug   # Kotlin tests and a debug APK
```

CI runs all of this on every pull request and uploads an installable release APK (`app-release-apk`) to each run. `.github/workflows/test-lab.yml` runs the app and the block screen test on 10 virtual phones in Firebase Test Lab. Results are in `docs/test-lab-findings.md`.
