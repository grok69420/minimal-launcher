#!/usr/bin/env bash
# Virtual-phone test run in GitHub Actions before any build reaches a real phone.
# Harsh by design: any crash, ANR, blank or wrong screen, stale bundled library, slow cold start
# or memory blow-up fails the run, and nothing is published.
set -uo pipefail
# Two phones share the work, so it takes half the time: "walk" (every screen, animations, random taps, memory) and
# "release" (update, offline, rotation, big text). Without a name everything runs on one phone.
PART=${1:-all}
part() { [ "$PART" = all ] || [ "$PART" = "$1" ]; }
PKG=com.abhi.startuplaw
DBG=com.abhi.startuplaw.debug
OUT=test-shots
MAX_COLD_MS=${MAX_COLD_MS:-4500}   # CI emulator measured 1.4–2.2 s; >2x that is a regression
MAX_PSS_MB=${MAX_PSS_MB:-400}
mkdir -p "$OUT"
: > "$OUT/report.txt"
pip install -q pillow >/dev/null 2>&1

log()     { echo "$*" | tee -a "$OUT/report.txt"; }
fail()    { log "FAILED: $1"; adb logcat -d > "$OUT/logcat.txt"; exit 1; }
quiet()   { adb shell cmd statusbar collapse >/dev/null 2>&1; }
shot()    { quiet; sleep 1; adb exec-out screencap -p > "$OUT/$1.png"; log "  screenshot $1"; }
alive()   { adb shell pidof "$PKG" >/dev/null || fail "app not running after $1"; }
nocrash() {
  if adb logcat -d -b crash | grep -qE "$PKG"; then adb logcat -d -b crash > "$OUT/crash.txt"; fail "app crashed during $1"; fi
  if adb logcat -d | grep -qE "ANR in $PKG|Process: $PKG, PID"; then adb logcat -d > "$OUT/anr.txt"; fail "ANR or fatal error during $1"; fi
  return 0
}
ui()      { python3 tests/ui.py "$@"; }
tap()     { for i in 1 2 3 4 5; do ui tap "$1" && { sleep 2; return 0; }; sleep 2; done; ui dump > "$OUT/ui-missing.txt"; fail "could not find '$1' on screen"; }
has()     { for i in 1 2 3 4 5 6; do ui has "$1" && return 0; sleep 2; done; return 1; }
# Cold launch; fails if the app takes longer than MAX_COLD_MS to show its first frame.
launch()  {
  local r t
  r=$(adb shell am start -W -n "$PKG/.MainActivity"); echo "$r" >> "$OUT/report.txt"
  t=$(echo "$r" | tr -d '\r' | awk -F': ' '/^TotalTime/{print $2}')
  if echo "$r" | grep -q "LaunchState: COLD" && [ -n "$t" ]; then
    log "  cold start ${t} ms"
    [ "$t" -le "$MAX_COLD_MS" ] || fail "cold start ${t} ms is slower than ${MAX_COLD_MS} ms"
  fi
}
# content = varied picture (not blank / not a single flat colour); ice = the app's night-ice theme fills the screen.
img()     { python3 - "$OUT/$2.png" "$1" <<'PY'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert('RGB')
w, h = im.size
im = im.crop((0, int(h * 0.06), w, int(h * 0.93)))
px = [im.getpixel((x, y)) for y in range(0, im.size[1], 3) for x in range(0, im.size[0], 3)]
if sys.argv[2] == 'content':
    # Real screens measured 188-408 colour buckets; a blank or half-drawn screen has far fewer.
    sys.exit(0 if len({(r//8, g//8, b//8) for r, g, b in px}) > 120 else 1)
# Night background and frosted cards, or the deep-ice blue of Home's lead card (which fills most of a sideways screen).
dark = sum(1 for r, g, b in px if (r < 40 and g < 50 and b < 60 and b >= r) or (r < 30 and g < 70 and b < 95 and b > r + 20)) / len(px)
# Real screens measured 0.53-0.93; a white/system/error screen is far below.
sys.exit(0 if dark > 0.50 else 1)
PY
}
# Two screenshots must differ (proves a tap really changed the screen).
differ()  { python3 - "$OUT/$1.png" "$OUT/$2.png" <<'PY'
import sys
from PIL import Image, ImageChops
a, b = [Image.open(p).convert('L').resize((108, 240)) for p in sys.argv[1:3]]
diff = sum(1 for v in ImageChops.difference(a, b).getdata() if v > 24) / (108 * 240)
sys.exit(0 if diff > 0.03 else 1)
PY
}
anims()   { for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k "$1"; done; }
front()   { adb shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity" | grep -q "$PKG"; }
check_shot() { shot "$1"; img content "$1" || fail "$1 is blank"; front || fail "$1: app is not in front"; img ice "$1" || fail "$1 does not show the app"; }
applog()  { adb logcat -d -s StartupLaw:* > "$OUT/applog.txt"; }
pss_mb()  { adb shell dumpsys meminfo "$PKG" | tr -d '\r' | awk '/TOTAL PSS:/{print int($3/1024); exit} /^ *TOTAL /{print int($2/1024); exit}'; }
instrument() { # class, outfile
  adb shell am instrument -w -r -e class "$1" "$DBG.test/androidx.test.runner.AndroidJUnitRunner" > "$OUT/$2" 2>&1
  grep -qE "^OK \([0-9]+ tests?\)" "$OUT/$2" && ! grep -qE "FAILURES!!!|Process crashed|INSTRUMENTATION_FAILED" "$OUT/$2"
}

# The Compose test tool sometimes draws from its own thread while the main thread draws too, and stops with
# "Detected multithreaded access". The app only ever draws on the main thread. True when that is the only failure.
collided() { # outfile
  local s; s=$(grep "^INSTRUMENTATION_STATUS: stack=" "$OUT/$1") || return 1
  ! echo "$s" | grep -qv "Detected multithreaded access" && ! echo "$s" | grep "did not open" | grep -qv "did not open (1):"
}
# Runs a UI test; only after such a collision it starts over with clean data, at most twice.
ui_test() { # class, outfile
  local n
  for n in 1 2 3; do
    instrument "$1" "$2" && return 0
    [ $n = 3 ] && return 1
    collided "$2" || return 1
    log "  the test tool drew from two threads at once; starting this test over ($n)"
    mv "$OUT/$2" "$OUT/collision-$n-$2"; adb logcat -d > "$OUT/collision-$n-logcat.txt" 2>/dev/null
    adb logcat -c; adb shell pm clear "$DBG" >/dev/null
  done
}

# Let the freshly booted phone settle.
adb shell settings put global hide_error_dialogs 1 >/dev/null 2>&1
for i in $(seq 1 24); do [ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = "1" ] && break; sleep 5; done
sleep 20; quiet; adb shell input keyevent KEYCODE_HOME
adb logcat -c
log "Device: $(adb shell getprop ro.product.model) / Android $(adb shell getprop ro.build.version.release)"

if part walk; then
log "1. Walk every screen (instrumented UI tests, debug build)"
adb install -r app-debug.apk >/dev/null || fail "install debug build"
adb install -r app-debug-androidTest.apk >/dev/null || fail "install UI test"
mkdir -p "$OUT/ui"
if ! ui_test com.abhi.startuplaw.AppFlowTest ui-test.txt; then
  grep -E "Error|Exception|at com.abhi|FAILURES|Tests run" "$OUT/ui-test.txt" | head -40 | tee -a "$OUT/report.txt"
  adb exec-out run-as "$DBG" tar -cf - files/shots 2>/dev/null | tar -xf - -C "$OUT/ui" 2>/dev/null
  fail "UI test failed (see ui-test.txt)"
fi
adb exec-out run-as "$DBG" tar -cf - files/shots 2>/dev/null | tar -xf - -C "$OUT/ui" 2>/dev/null
log "  $(grep -oE '^OK \([0-9]+ tests?\)' "$OUT/ui-test.txt"); $(ls "$OUT/ui/files/shots" 2>/dev/null | wc -l) step screenshots"
nocrash "UI test"

log "1b. Animations play (instrumented motion test with the phone's animations ON)"
anims 1
ok=1; ui_test com.abhi.startuplaw.MotionTest motion-test.txt || ok=0
anims 0
adb exec-out run-as "$DBG" tar -cf - files/shots 2>/dev/null | tar -xf - -C "$OUT/ui" 2>/dev/null
log "  $(ls "$OUT/ui/files/shots" 2>/dev/null | grep -c '^m') mid-animation frames"
if [ $ok = 0 ]; then
  grep -E "Error|Exception|at com.abhi|AssertionError" "$OUT/motion-test.txt" | head -30 | tee -a "$OUT/report.txt"
  fail "motion test failed (see motion-test.txt)"
fi
log "  motion test passed"
adb uninstall "$DBG.test" >/dev/null 2>&1; adb uninstall "$DBG" >/dev/null 2>&1
adb logcat -c
fi

if part release; then
log "2. Install over the build phones have now"
if [ -f previous.apk ]; then
  adb install previous.apk >/dev/null || fail "install previous build"
  log "  previous: $(adb shell dumpsys package $PKG | grep -m1 versionName | tr -d ' ')"
  adb shell am start -n "$PKG/.MainActivity" >/dev/null 2>&1; sleep 8
  adb shell am force-stop "$PKG"
  adb install -r StartupLawLibrary.apk > "$OUT/upgrade.txt" 2>&1 || { cat "$OUT/upgrade.txt" | tee -a "$OUT/report.txt"; fail "new build will not install over the current one"; }
  log "  upgraded in place"
else
  adb install -r StartupLawLibrary.apk >/dev/null || fail "install"
fi
log "  now: $(adb shell dumpsys package $PKG | grep -m1 versionName | tr -d ' ')"
adb shell dumpsys package $PKG | grep -qE "versionName=.*debug|DEBUGGABLE" && fail "release APK is debuggable"

log "3. Release build opens after the upgrade"
launch; sleep 6
alive "launch"; nocrash "launch"
check_shot release-upgraded
applog; grep -q "loaded" "$OUT/applog.txt" || fail "library did not load after upgrade"
log "  $(grep -m1 loaded "$OUT/applog.txt" | sed 's/.*StartupLaw: //')"

log "3b. Fresh install (no saved data): bundled library must be the published one"
adb shell am force-stop "$PKG"; adb shell pm clear "$PKG" >/dev/null || fail "could not clear app data"
adb logcat -c
launch; sleep 6
alive "fresh launch"; nocrash "fresh launch"
check_shot release-home
applog
grep -qE "loaded Bundled rev=[0-9]+ lessons=[1-9][0-9]*" "$OUT/applog.txt" || fail "fresh install did not load the bundled library"
log "  $(grep -m1 loaded "$OUT/applog.txt" | sed 's/.*StartupLaw: //')"

log "4. Online sync"
for i in $(seq 1 20); do adb logcat -d -s StartupLaw:* | grep -qE "sync: |sync failed|sync rejected" && break; sleep 2; done
applog
grep -E "sync" "$OUT/applog.txt" | sed 's/.*StartupLaw: /  /' | tee -a "$OUT/report.txt"
grep -q "signature does not match" "$OUT/applog.txt" && fail "published library is not signed with the app key"
grep -qE "did not validate|sync rejected" "$OUT/applog.txt" && fail "published library was rejected"
grep -qE "sync: " "$OUT/applog.txt" || fail "app never finished a sync while online"
if grep -q "sync: installed" "$OUT/applog.txt"; then
  fail "bundled library is older than the published one (rule: bundled rev == published rev). If content was published during this run, re-run."
fi
grep -q "sync: up to date" "$OUT/applog.txt" || fail "sync did not confirm the bundled library is current"

log "5. Every tab on the release build (each must be a different screen)"
for t in Cases Playbook Practice Progress Library; do tap "$t"; alive "$t"; nocrash "$t"; check_shot "release-$t"; done
for a in Cases Playbook Practice Progress; do
  differ "release-$a" release-Library || fail "tab $a looks the same as Library (tap did nothing?)"
  for b in Cases Playbook Practice Progress; do [ "$a" \< "$b" ] && { differ "release-$a" "release-$b" || fail "tabs $a and $b look identical"; }; done
done
tap "Loopholes"; check_shot release-loopholes; differ release-loopholes release-Library || fail "Loopholes did not open"
adb shell input keyevent KEYCODE_BACK; sleep 2
tap "Tutor"; check_shot release-tutor; differ release-tutor release-Library || fail "Tutor did not open"
adb shell input keyevent KEYCODE_BACK; sleep 2
check_shot after-back; differ after-back release-tutor || fail "Back did not leave the Tutor"

log "6. Offline"
adb shell svc wifi disable; adb shell svc data disable; sleep 5
adb shell am force-stop "$PKG"; launch; sleep 5
alive "offline launch"; nocrash "offline launch"
check_shot offline-home
has "Offline. Open sync settings" || fail "offline state not shown"
tap "Cases"; check_shot offline-cases
tap "Practice"; check_shot offline-practice
tap "Library"
log "  works offline"
adb logcat -c
adb shell svc wifi enable; adb shell svc data enable
for i in $(seq 1 20); do ui has "Online. Open sync settings" && break; sleep 3; done
has "Online. Open sync settings" || fail "did not notice the connection coming back"
shot back-online
log "  noticed the connection returning"

log "6b. Flaky network: connection drops 6 times in 30 s"
for i in 1 2 3 4 5 6; do adb shell svc wifi disable; adb shell svc data disable; sleep 2; adb shell svc wifi enable; adb shell svc data enable; sleep 3; done
sleep 4; alive "network flapping"; nocrash "network flapping"; check_shot after-flapping

log "7. Rotate, background, resume, process death"
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 1; sleep 3; alive "rotate"; check_shot landscape
for i in 1 2 3 4; do adb shell settings put system user_rotation $((i % 2)); sleep 1; done
adb shell settings put system user_rotation 0; sleep 3; alive "rapid rotation"; nocrash "rapid rotation"
adb shell input keyevent KEYCODE_HOME; sleep 3
launch; sleep 3; alive "resume"; nocrash "resume"; check_shot resumed
# Android kills background apps to free memory; coming back must restore cleanly.
tap "Cases"; adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell am kill "$PKG"; sleep 2
adb shell pidof "$PKG" >/dev/null && fail "app could not be killed in the background"
launch; sleep 4; alive "restore after process death"; nocrash "restore after process death"; check_shot after-process-death
# Back from the top level leaves the app without crashing.
for i in 1 2 3 4 5 6; do adb shell input keyevent KEYCODE_BACK; sleep 0.5; done
sleep 2; nocrash "back-button exhaustion"
front && fail "Back from the top level did not leave the app"

log "7b. Largest text size (accessibility) and dark/light system theme"
adb shell settings put system font_scale 2.0; adb shell cmd uimode night yes >/dev/null 2>&1
adb shell am force-stop "$PKG"; launch; sleep 5; alive "big text"; nocrash "big text"; check_shot big-text-home
for t in Cases Playbook Practice Progress; do tap "$t"; alive "big text $t"; nocrash "big text $t"; check_shot "big-text-$t"; done
tap "Library"
adb shell settings put system font_scale 1.0; adb shell cmd uimode night no >/dev/null 2>&1; sleep 3
alive "text size reset"; nocrash "text size reset"
fi

if part walk; then
# A new seed for every build finds more over time than the same taps again; repeat one with SEED=<number>.
SEED=${SEED:-${GITHUB_RUN_NUMBER:-4242}}
log "8. Random taps, swipes and rotations with animations ON (3000, seed $SEED)"
if [ "$PART" = walk ]; then adb install -r StartupLawLibrary.apk >/dev/null || fail "install"; launch; sleep 5; alive "launch"; fi
anims 1
adb shell monkey -p "$PKG" --pct-syskeys 0 --pct-appswitch 2 --pct-rotation 3 --throttle 40 -s "$SEED" -v 3000 > "$OUT/monkey.txt" 2>&1
grep -qE "CRASH|ANR in|NOT RESPONDING" "$OUT/monkey.txt" && { grep -A20 -E "CRASH|ANR|NOT RESPONDING" "$OUT/monkey.txt" | head -40 | tee -a "$OUT/report.txt"; fail "random taps (seed $SEED) found a crash or freeze"; }
grep -q "Monkey finished" "$OUT/monkey.txt" || fail "random taps (seed $SEED) did not finish"
nocrash "random taps, seed $SEED"
adb shell settings put system user_rotation 0
launch; sleep 2; alive "after monkey"; check_shot after-monkey

log "9. Memory after heavy use"
mb=$(pss_mb)
log "  total PSS ${mb:-?} MB (limit ${MAX_PSS_MB} MB)"
[ -n "$mb" ] || fail "could not read memory use"
[ "$mb" -le "$MAX_PSS_MB" ] || fail "app uses ${mb} MB after heavy use (limit ${MAX_PSS_MB} MB): possible leak"
fi

adb logcat -d > "$OUT/logcat.txt"
# Any warning/error from the app that is not a plain network failure (expected in the offline steps) is a bug.
grep -E " [EW] StartupLaw" "$OUT/logcat.txt" | grep -vE "UnknownHost|Unable to resolve|Connect|Timeout|Socket|SSL|Network|unreachable|EOF|IOException|Interrupted|CancellationException" | head -5 > "$OUT/app-errors.txt"
[ -s "$OUT/app-errors.txt" ] && { cat "$OUT/app-errors.txt" | tee -a "$OUT/report.txt"; fail "the app logged unexpected errors"; }
log "ALL PHONE TESTS PASSED ($PART)"
