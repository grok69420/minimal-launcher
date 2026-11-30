# Firebase Test Lab stress test: findings log

## Run 1 (2026-11-30)

- Workflow run: https://github.com/grok69420/minimal-launcher/actions/runs/46378651325
- Test matrix: https://console.firebase.google.com/project/phone-5a4fc/testlab/histories/bh.fa42f16d1da6012c/matrices/5795952567833367274
- Build: release APK from `claude/project-thread-s4nnw4` (redesign + Sentry, PR #2 merged)
- Test: Robo crawl, 5 minutes per device, 10 virtual devices

| Device | API | Locale / orientation | Outcome |
|---|---|---|---|
| SmallPhone.arm | 26 | en, portrait | Passed |
| SmallPhone.arm | 35 | en, portrait | Passed |
| MediumPhone.arm | 26 | en, portrait | Passed |
| MediumPhone.arm | 36 | ar (right-to-left), portrait | Passed |
| MediumPhone_ps16k.arm | 36 | en, portrait | Passed |
| MediumPhone_ps16k.arm | 37 | en, portrait | Passed |
| MediumPhone_ps16k_backcompat.arm | 36 | en, portrait | Passed |
| MediumTablet.arm | 26 | en, portrait | Passed |
| MediumTablet.arm | 35 | en, landscape | Passed |
| AndroidTablet270dpi.arm | 30 | en, portrait | Passed |

### Crashes and errors
- No crashes, ANRs, native crashes or React Native JS errors in any device's logcat.
- Error-level log lines from the app are framework noise, not bugs: `ReactModalHost` dialog messages (React Native logs these at error level when a bottom sheet opens), clipboard access denied while unfocused (Robo's clipboard probing), IME animation time-outs (emulator).
- Cold start: main screen shown in 146 to 800 ms on the devices that log it (API 26 to 30).

### Bugs found
1. **Home screen cut off on small phones (fixed).** On 720x1280 phones (360x640 dp) the clock took so much height that only one or two shortcuts showed and the All apps / Blocklist / Setup links were pushed off screen. Fix: clock size and number of shortcuts now follow the window height (`src/utils/homeLayout.js`, tests in `__tests__/homeLayout.test.js`).
2. **Top of the clock digits clipped (fixed).** Line height (150) was smaller than font size (168), which clips glyph tops on Android; most visible on the landscape tablet. Line height now equals font size.

### Not covered / notes
- Robo cannot grant Usage Access, Display over other apps or Accessibility, so the blocking overlay and blocker service were not exercised. Covering them needs an instrumented test that grants permissions with `adb shell appops`.
- Right-to-left: layout mirrors correctly; app text is English only (no translations yet).

### Test setup fixes found along the way
- Creating a results bucket needs billing, which the free Firebase plan lacks; the workflow now uses Test Lab's default bucket.
- An empty results path made the copy step copy from `/` and hang; the step now runs only when a bucket is known.
- The second run the same day hit `TEST_QUOTA_EXCEEDED` (free plan daily device limit) but the job still showed green; it now fails visibly. To save quota the workflow runs on app-code pushes to the main branch and on manual dispatch, not on every pull request.
