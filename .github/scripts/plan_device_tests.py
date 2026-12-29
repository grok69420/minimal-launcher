"""Picks the device tests a run needs and splits them over emulators.

Reads the changed files of a pull request, one per line, on stdin and prints the
matrix for emulator.yml. Files that no rule below knows run everything.
TESTS and PHONES come from a run started by hand.
"""
import json
import os
import sys
from fnmatch import fnmatch

PHONES = [
    {"api": 29, "profile": "Nexus 5"},
    {"api": 31, "profile": "pixel_4"},
    {"api": 33, "profile": "pixel_6"},
    {"api": 34, "profile": "pixel_7_pro"},
    {"api": 35, "profile": "pixel_8"},
]
SERVICE = "com.minimallauncher.service"
TOUR = "com.minimallauncher.ui.ScreenTourTest"
BLOCKING = f"{SERVICE}.BlockScreenTest,{SERVICE}.FocusPromptTest,{SERVICE}.HelperFeaturesTest"
# These walk through every screen. They are about layout, not the Android version,
# so each runs once: large text where Android scales it most (up to 13), the
# others where the app draws behind the system bars. What fits there also fits at
# normal size, so that tour only runs for changed colours.
TOURS = {29: {"large-text": "doubleSizeText"}, 35: {"small": "smallPhone", "landscape": "landscape"}}
# Has its own emulators, because it needs the app installed without permissions.
# The oldest phone, the first that asks for notifications, and the first that
# restricts usage access.
PERMISSIONS = "com.minimallauncher.ui.PermissionFlowTest"
PERMISSION_PHONES = (29, 33, 35)

TESTS_DIR = "android/app/src/androidTest/java/com/minimallauncher"
ALL = {"blocking", "screens", "permissions"}
# The first match counts. Besides the names in ALL:
# "one-phone": every part, on the newest phone only.
# "layout": the screens, on the oldest and newest phone only.
# "colours": the screens at normal size, on the newest phone only. That the
# colours match and can be read is checked by __tests__/theme.test.js.
# "block-colours": the block screen, on the newest phone only.
RULES = [
    ("*.md", set()),
    ("__tests__/*", set()),
    ("jest.setup.js", set()),
    ("android/app/src/test/*", set()),
    (".github/workflows/emulator.yml", {"one-phone"}),
    (".github/scripts/run_device_tests.sh", {"one-phone"}),
    (".github/scripts/plan_device_tests.py", {"one-phone"}),
    (".github/*", set()),
    # The app's icon is not on any screen of the app.
    ("assets/logo/*", set()),
    ("android/app/src/main/res/mipmap-*", set()),
    ("android/app/src/main/res/drawable/ic_launcher*", set()),
    ("android/app/src/main/res/values/colors.xml", {"colours"}),
    ("android/app/src/main/java/com/minimallauncher/service/Palette.kt", {"block-colours"}),
    # Colours, but also sizes and spacing.
    ("src/theme.js", {"layout"}),
    ("src/utils/homeLayout.js", {"layout"}),
    (f"{TESTS_DIR}/service/DeviceTestObservations.kt", ALL),
    (f"{TESTS_DIR}/service/*", {"blocking"}),
    (f"{TESTS_DIR}/ui/PermissionFlowTest.kt", {"permissions"}),
    (f"{TESTS_DIR}/ui/*", {"screens"}),
    ("android/app/src/main/java/com/minimallauncher/service/BootReceiver.kt", {"permissions"}),
    ("android/app/src/main/java/com/minimallauncher/service/*", {"blocking"}),
    # Double tap to lock is tested with the blocker.
    ("src/screens/HomeScreen.js", ALL),
    ("src/screens/PermissionsScreen.js", {"layout", "permissions"}),
    ("src/screens/*", {"layout"}),
    ("src/components/*", {"layout"}),
]


def groups_for(path):
    return next((groups for pattern, groups in RULES if fnmatch(path, pattern)), ALL)


def parts(api, newest, groups):
    if newest and "one-phone" in groups:
        groups = ALL
    if "blocking" in groups or newest and "block-colours" in groups:
        yield "blocking", f"-e class {BLOCKING}"
    if "screens" in groups or api in TOURS and "layout" in groups:
        # Takes every test the other parts don't name, so new tests always run.
        named = ["normal"] + [test for tours in TOURS.values() for test in tours.values()]
        skipped = ",".join([BLOCKING, PERMISSIONS] + [f"{TOUR}#{test}" for test in named])
        yield "rest", f"-e notClass {skipped}"
        for name, test in TOURS.get(api, {}).items():
            yield name, f"-e class {TOUR}#{test}"
    elif newest and "colours" in groups:
        yield "colours", f"-e class {TOUR}#normal"
    if "permissions" in groups and api in PERMISSION_PHONES:
        yield "permissions", f"-e class {PERMISSIONS}"


def plan(files, tests="", phones=None):
    phones = phones or PHONES
    if tests:
        return [{**phone, "part": "chosen", "args": f"-e class {tests}"} for phone in phones]
    groups = set().union(*map(groups_for, files)) if files else ALL
    return [
        {**phone, "part": part, "args": args}
        for phone in phones
        for part, args in parts(phone["api"], phone is phones[-1], groups)
    ]


if __name__ == "__main__":
    changed = sys.stdin.read().split("\n")
    print(json.dumps(plan(
        [path for path in changed if path],
        os.environ.get("TESTS", ""),
        json.loads(os.environ.get("PHONES") or "null"),
    )))
