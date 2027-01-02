#!/usr/bin/env bash
# Virtual-phone test. Any crash, freeze, blank screen or wrong message fails the run, and nothing is published.
set -uo pipefail
PART=${1:-all}; part() { [ "$PART" = all ] || [ "$PART" = "$1" ]; }   # two phones share the work
PKG=com.abhi.politico; DBG=$PKG.debug; OUT=test-shots; mkdir -p "$OUT/ui"; : > "$OUT/report.txt"
pip install -q pillow >/dev/null 2>&1
log()  { echo "$*" | tee -a "$OUT/report.txt"; }
fail() { log "FAILED: $1"; adb exec-out screencap -p > "$OUT/failed.png"; adb logcat -d > "$OUT/logcat.txt"; python3 tests/ui.py dump | head -30; grep -E "Politico|AndroidRuntime|FATAL" "$OUT/logcat.txt" | tail -30; exit 1; }
ui()   { python3 tests/ui.py "$@"; }
# The emulator's own home screen sometimes freezes and covers the app. A freeze of our app is still caught by ok().
calm() { ui has "Pixel Launcher isn't responding" && { log "  (the emulator's home screen froze; its message was closed)"; ui tap "Wait"; sleep 2; }; return 0; }
has()  { for _ in 1 2 3 4 5 6 7 8; do ui has "$1" && return 0; calm; sleep 2; done; ui dump | tee -a "$OUT/report.txt"; return 1; }
tap()  { has "$1" && ui tap "$1" && sleep 2 || fail "could not find '$1'"; }
ok()   { adb shell pidof $PKG >/dev/null || fail "not running after $1"; adb logcat -d -b crash | grep -q "$PKG" && { adb logcat -d -b crash | tail -40 | tee -a "$OUT/report.txt"; fail "crash during $1"; }; adb logcat -d | grep -q "ANR in $PKG" && fail "freeze during $1"; return 0; }
shot() { adb shell cmd statusbar collapse; sleep 1; adb exec-out screencap -p > "$OUT/$1.png"; python3 - "$OUT/$1.png" <<'PY' || fail "$1 is blank"
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert('L'); w, h = im.size
px = list(im.crop((0, int(h*.06), w, int(h*.93))).resize((200, 400)).getdata())
common = max(set(px), key=px.count); sys.exit(0 if sum(abs(p-common) > 30 for p in px)/len(px) > .01 else 1)
PY
}
launch() {
  local r t; r=$(adb shell am start -W -n $PKG/.MainActivity | tr -d '\r'); t=$(echo "$r" | awk -F': ' '/^TotalTime/{print $2}')
  log "  opened in ${t:-?} ms"; if echo "$r" | grep -q "LaunchState: COLD"; then [ "${t:-0}" -le 4500 ] || fail "slow start: $t ms"; fi; sleep 5; calm; ok launch
}
adb shell settings put global hide_error_dialogs 1; sleep 15; calm; adb logcat -c

if part walk; then
log "1. Read the whole app (test build, made-up stories)"
adb install -r app-debug.apk >/dev/null || fail "install test build"; adb install -r app-debug-androidTest.apk >/dev/null || fail "install test"
adb shell am instrument -w -r -e class $PKG.AppFlowTest $DBG.test/androidx.test.runner.AndroidJUnitRunner > "$OUT/ui-test.txt" 2>&1
adb exec-out run-as $DBG tar -cf - files/shots 2>/dev/null | tar -xf - -C "$OUT/ui" 2>/dev/null
grep -qE '^OK \(' "$OUT/ui-test.txt" || { grep -E 'Error|Exception|at com.abhi|Caused' "$OUT/ui-test.txt" | head -30 | tee -a "$OUT/report.txt"; fail "app walk failed"; }
log "  $(ls "$OUT/ui/files/shots" | wc -l) screens"
adb uninstall $DBG.test >/dev/null; adb uninstall $DBG >/dev/null

fi
if part release; then
log "2. Released build, over the one phones have now"
if [ -f previous.apk ]; then adb install previous.apk >/dev/null || fail "install previous"; adb shell am start -n $PKG/.MainActivity >/dev/null; sleep 6; adb shell am force-stop $PKG; fi
adb install -r PoliticoDecoded.apk > "$OUT/install.txt" 2>&1 || { cat "$OUT/install.txt"; fail "will not install over the current build"; }
adb shell dumpsys package $PKG | grep -q DEBUGGABLE && fail "released build is debuggable"
adb logcat -c; launch; has "Enter your reader code" || fail "no code screen"; shot release-code
tap "Reader code"; adb shell input text "ABC"; adb shell input keyevent KEYCODE_ENTER; sleep 1; has "The code has 25 letters and numbers. This has 3." || fail "short code not caught"

log "3. Offline, rotation, big text, night"
adb shell svc wifi disable; adb shell svc data disable; adb shell am force-stop $PKG; launch; shot release-offline
adb shell svc wifi enable; adb shell svc data enable
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 3; ok rotate; shot release-sideways; adb shell settings put system user_rotation 0
adb shell settings put system font_scale 2.0; adb shell cmd uimode night yes >/dev/null; sleep 3; ok "big text"; shot release-big-night
adb shell settings put system font_scale 1.0; adb shell cmd uimode night no >/dev/null

fi
if part walk; then
log "4. 2000 random taps on the test build with news on screen"
adb install -r app-debug.apk >/dev/null || fail "install test build again"
adb shell am start -n $DBG/$PKG.MainActivity --es sample_code yes >/dev/null; sleep 6
adb shell monkey -p $DBG --pct-syskeys 0 --pct-appswitch 2 --throttle 40 -s "${GITHUB_RUN_NUMBER:-7}" 2000 > "$OUT/monkey.txt" 2>&1
grep -qE 'CRASH|NOT RESPONDING' "$OUT/monkey.txt" && { grep -A15 -E 'CRASH|NOT RESPONDING' "$OUT/monkey.txt" | head -30 | tee -a "$OUT/report.txt"; fail "random taps broke the app"; }
fi
adb logcat -d > "$OUT/logcat.txt"
log "ALL PHONE TESTS PASSED ($PART)"
