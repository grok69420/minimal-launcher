# APK builds on GitHub

The "GitHub APK build" workflow builds both APKs on every push to the default
branch and puts them on the `launcher-latest` release:

- Main (installs from the browser): https://github.com/grok69420/minimal-launcher/releases/download/launcher-latest/MinimalLauncher.apk
- Full, with the focus helper and notification filter (`adb install`): https://github.com/grok69420/minimal-launcher/releases/download/launcher-latest/MinimalLauncher-full.apk

They're signed with the same key as the Expo builds, so they install over an
Expo-built app and keep its settings.

## One-time setup: add the signing key

1. On a computer, in this repo, run `npx eas-cli credentials -p android`.
   Pick the `preview` build profile, then **Keystore: Manage everything needed to build your project**,
   then **Download existing keystore**. It saves a `.jks` file and prints the
   keystore password, key alias and key password.
2. Turn the file into text: `base64 -w0 your-file.jks` (on a Mac: `base64 -i your-file.jks`).
3. In GitHub, go to Settings → Secrets and variables → Actions and add:
   - `RELEASE_KEYSTORE_BASE64`: the text from step 2
   - `RELEASE_KEYSTORE_PASSWORD`
   - `RELEASE_KEY_ALIAS`
   - `RELEASE_KEY_PASSWORD`
4. Delete the downloaded `.jks` file, and run the workflow from the Actions tab.
