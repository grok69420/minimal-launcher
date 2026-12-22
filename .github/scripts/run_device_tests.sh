#!/usr/bin/env bash
# Runs on a booted emulator (emulator.yml): waits for the APKs of the build job,
# runs the tests in $ARGS and fails on a failed test or a crash or freeze of the
# app. TESTS is set when a run was started by hand for some tests only.
set -uo pipefail

# A slow emulator can show "Pixel Launcher isn't responding" over the app.
adb shell settings put global hide_error_dialogs 1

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
adb install -r -g "$(find apks -name "app-$BT.apk")"
adb install -r "$(find apks -name "app-$BT-androidTest.apk")"
adb logcat -c || true
adb logcat -s AppBlockerService:I BlockScreenTest:I ScreenTourTest:I ActivityTaskManager:I ReactNativeJS:W > blocker.txt 2>&1 &
logs=$!
# shellcheck disable=SC2086  # ARGS holds several words
adb shell am instrument -w -r $ARGS com.minimallauncher.test/androidx.test.runner.AndroidJUnitRunner | tee result.txt
if [ -n "$TESTS" ]; then
  adb shell monkey -p com.minimallauncher -s 42 --throttle 60 --pct-syskeys 0 \
    --ignore-security-exceptions --ignore-crashes -v 8000 > monkey.txt 2>&1 || true
fi
adb logcat -d -b crash > crash.txt || true
adb logcat -d -b events -s am_anr > anr.txt || true
kill "$logs" || true
adb pull /sdcard/Android/data/com.minimallauncher/files/qa qa || true

failed=0
if grep "Process: com.minimallauncher" crash.txt; then echo "::error::The app crashed."; failed=1; fi
if grep "com.minimallauncher" anr.txt; then echo "::error::The app froze."; failed=1; fi
if grep -q "FAILURES!!!" result.txt || ! grep -q "OK (" result.txt; then failed=1; fi
exit $failed
