#!/usr/bin/env bash
# Runs on a booted emulator (emulator.yml): waits for the APKs of the build job,
# runs the tests in $ARGS and fails on a failed test or a crash or freeze of the
# app. TESTS is set when a run was started by hand for some tests only.
set -uo pipefail

# A slow emulator can show "Pixel Launcher isn't responding" over the app.
adb shell settings put global hide_error_dialogs 1
# Android explains full screen once, in a window that covers the app and takes its taps.
adb shell settings put secure immersive_mode_confirmations confirmed

runs="repos/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID"
id=
for _ in $(seq 100); do
  id=$(gh api "$runs/artifacts?name=emulator-apks" --jq '.artifacts[0].id // empty') && [ -n "$id" ] && break
  id=
  built=$(gh api "$runs/jobs?per_page=50" --jq '.jobs[] | select(.name == "build") | .conclusion // empty') || built=
  if [ -n "$built" ] && [ "$built" != success ]; then echo "::error::The build did not succeed ($built)."; exit 1; fi
  sleep 12
done
[ -n "$id" ] || { echo "::error::The APKs never arrived."; exit 1; }

# Right after the upload, GitHub can still answer "not found" for the download.
for try in 1 2 3 4 5 6; do
  gh api "repos/$GITHUB_REPOSITORY/actions/artifacts/$id/zip" > apks.zip && unzip -qo apks.zip -d apks && break
  if [ "$try" = 6 ]; then echo "::error::The APKs could not be downloaded."; exit 1; fi
  sleep 10
done

set -e
apk=$(find apks -name "app-$BT.apk")
# The permission tests answer Android's own questions, so nothing is granted for
# them. Every other test grants what it needs.
grant=-g
if [ "$PART" = permissions ] || [[ "$TESTS" == *PermissionFlowTest* ]]; then grant=; fi
# shellcheck disable=SC2086  # empty when nothing is granted
adb install -r $grant "$apk"
adb install -r "$(find apks -name "app-$BT-androidTest.apk")"
# The setting above can't take away a pop-up that came before it. Stopping the
# app it is about does.
adb logcat -d -b events -s am_anr | grep -o 'am_anr.*' | cut -d, -f3 | sort -u | while read -r frozen; do
  echo "Froze before the tests, stopping it: $frozen"
  adb shell am force-stop "$frozen" < /dev/null
done || true
adb logcat -c || true
adb logcat -s AppBlockerService:I BlockScreenTest:I ScreenTourTest:I ActivityTaskManager:I ReactNativeJS:W TestRunner:I > blocker.txt 2>&1 &
logs=$!
# shellcheck disable=SC2086  # ARGS holds several words
adb shell am instrument -w -r $ARGS com.minimallauncher.test/androidx.test.runner.AndroidJUnitRunner | tee result.txt

# Where the time went, slowest test first.
awk '/TestRunner: started: /  { split($2, t, ":"); from = t[1] * 3600 + t[2] * 60 + t[3] }
     /TestRunner: finished: / { split($2, t, ":"); name = $0; sub(/.*finished: /, "", name); sub(/\(.*/, "", name)
                               # + 86400: a test can run past midnight.
                               printf "%4d s  %s\n", (t[1] * 3600 + t[2] * 60 + t[3] - from + 86400) % 86400, name }' blocker.txt |
  sort -rn | tee times.txt

blocker_running() {
  adb shell dumpsys activity services com.minimallauncher | grep "isForeground=true" > /dev/null
}
wait_for_blocker() {
  for _ in $(seq 30); do blocker_running && return; sleep 2; done
  return 1
}
updated=ok
if [ "$PART" = permissions ]; then
  # Updating kills the app, so this can't be a test inside it. Nothing opens the
  # launcher after the update: blocking has to come back by itself.
  adb shell am start -W -n com.minimallauncher/.MainActivity
  wait_for_blocker || updated="The blocker was not running before the update."
  before=$(adb shell pidof com.minimallauncher || true)
  adb shell input keyevent KEYCODE_HOME
  adb install -r "$apk"
  if [ "$updated" = ok ]; then
    wait_for_blocker || updated="Blocking did not restart after an app update."
  fi
  after=$(adb shell pidof com.minimallauncher || true)
  if [ "$updated" = ok ] && [ "$before" = "$after" ]; then updated="The update did not stop the app, so nothing was tested."; fi
  echo "After an update: $updated (process $before, then $after)" | tee -a result.txt
fi

# Android 15 locks usage access for apps from a browser. The app tells people to
# unlock it once, so it must stay unlocked when an update comes from a browser.
sources=ok
check_source() {
  adb shell am instrument -w -r -e installSource "$1" \
    -e class com.minimallauncher.ui.PermissionFlowTest#unlockSurvivesBrowserUpdates \
    com.minimallauncher.test/androidx.test.runner.AndroidJUnitRunner > source.txt
  if ! grep -q "OK (1 test)" source.txt; then sources="Usage access after a $1 install was not as expected."; cat source.txt; fi
  echo "Installed from: $1, $(grep -E "^OK|^Tests run" source.txt || echo "no result")" | tee -a result.txt
}
if [ "$PART" = permissions ] && [ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -ge 35 ]; then
  # 4 is PackageInstaller's PACKAGE_SOURCE_DOWNLOADED_FILE, which Android's own
  # installer sets for a file from a browser.
  adb pull /sdcard/Android/data/com.minimallauncher/files/qa qa || true
  adb uninstall com.minimallauncher
  adb install -i com.android.settings --package-source 4 "$apk"
  check_source browser
  adb shell appops set com.minimallauncher ACCESS_RESTRICTED_SETTINGS allow
  adb install -r -i com.android.settings --package-source 4 "$apk"
  check_source unlocked
fi

if [ -n "$TESTS" ]; then
  adb shell monkey -p com.minimallauncher -s 42 --throttle 60 --pct-syskeys 0 \
    --ignore-security-exceptions --ignore-crashes -v 8000 > monkey.txt 2>&1 || true
fi
adb logcat -d -b crash > crash.txt || true
adb logcat -d -b events -s am_anr > anr.txt || true
kill "$logs" || true
adb pull /sdcard/Android/data/com.minimallauncher/files/qa qa || true

failed=0
if [ "$updated" != ok ]; then echo "::error::$updated"; failed=1; fi
if [ "$sources" != ok ]; then echo "::error::$sources"; failed=1; fi
if grep "Process: com.minimallauncher" crash.txt; then echo "::error::The app crashed."; failed=1; fi
if grep "com.minimallauncher" anr.txt; then echo "::error::The app froze."; failed=1; fi
if grep -q "FAILURES!!!" result.txt || ! grep -q "OK (" result.txt; then failed=1; fi
exit $failed
