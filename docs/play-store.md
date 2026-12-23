# Installing through Google Play

Android 15 and newer refuse usage access and "display over other apps" ("App
was denied access") to apps installed from a browser or file. Apps installed
from Google Play are not refused, on any phone. The internal testing track is
the quickest way in: up to 100 invited people, and builds usually reach them
within minutes.

## Once

1. Create a developer account at https://play.google.com/console/signup. Google
   charges $25 once and checks your identity.
2. **Create app**: name "Minimal Launcher", type App, Free.
3. **Test and release > Testing > Internal testing > Create new release**. Accept
   Play App Signing, then upload
   [MinimalLauncher.aab](https://github.com/grok69420/minimal-launcher/releases/download/launcher-latest/MinimalLauncher.aab).
4. On the **Testers** tab, add the Google accounts that may install the app,
   and copy the opt-in link.
5. Roll the release out, open the link on each phone and install from Play.

Uninstall the browser version first. Play signs the app with its own key, so
Android won't install it over the browser version, and settings start fresh.

## Later

- New builds: upload the newest `MinimalLauncher.aab` to the same track. Phones
  update by themselves.
- Everyone on Play: a personal account created after November 13, 2023 first
  needs a closed test with 12 testers for 14 days
  ([Google's rules](https://support.google.com/googleplay/android-developer/answer/14151465)).
