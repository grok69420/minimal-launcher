# Handover: minimal-launcher (2026-12-02 → Sunday 2026-12-06)

For: the AI coding agent continuing work until Sunday. Owner (abhi, GitHub `grok69420`) reviews your work on Sunday. Facts below were checked on 2026-12-02 against the repo and project notes. "UNKNOWN" means not verified; check it before relying on it.

## 1. Goal
Android home-screen launcher with app blocking, for sideloaded APK use (no Play Store for now). Owner decisions: "Bold colour" design (solid colour per focus mode: Focus/Evening/Sleep, oversized clock, few text shortcuts); Sentry crash reporting on by default, usage stats opt-in; never send package names or app labels in telemetry.

Current headline goal: the block-screen test (PR 13) must pass on **all 10 virtual phones** in Firebase Test Lab.

## 2. Architecture
- React Native **0.88.1**, React 19.3, plain JS. Entry `index.js` → `App.js`.
- `src/screens/` Home, AppDrawer, BlockedApps, Permissions, Pin. `src/components/` sheets, PinPad, ErrorBoundary, SystemBarsFrame. `src/utils/` modes, favourites, homeLayout, navigation, nativeApi (JS ↔ native bridge), telemetry/report (Sentry). `src/config.js` holds the public Sentry DSN (safe to commit).
- Kotlin, `android/app/src/main/java/com/minimallauncher/`:
  - `modules/` AppBlockerModule, InstalledAppsModule (+ packages).
  - `service/` AppBlockerService (foreground service; polls usage events while screen is on, shows block overlay), BlockerPolicy, BootReceiver.
  - `security/` PinSecurity (salted PBKDF2, lockout after 5 misses).
- Package id: `com.minimallauncher`.
- Tests: Jest in `__tests__/`; Kotlin unit tests run via `testDebugUnitTest`; instrumented `BlockScreenTest` in `android/app/src/androidTest` (only on PR 13's branch).

## 3. Branches (important)
- **There is no `main`.** Default/base branch is `claude/festive-knuth-hdck3r`. Treat it as main.
- Open PRs on 2026-12-02:

| PR | Branch | State | What to do |
|---|---|---|---|
| 13 | `claude/project-thread-nr5pin` | draft; CI/lint/unit green; `test-lab` failing | Block-screen instrumented test + 3 blocker fixes (already-open blocked app stayed usable; returning via Recents; screen-copy bug on Android 9+). Last full result before latest fix: 3/10 (all Android 8 passed). Latest fix has **no phone results yet**. Android 16 (Arabic/RTL) showed overlay window present but not drawn within 20 s. **Do not merge without a 10/10 pass.** |
| 15 | `claude/project-thread-l8zn3q` | ready; all checks green | All 19 launcher features (settings, gestures, block-for-a-while, pause-before-open, time reminder, strict mode, focus timer, accessibility "focus helper", notification filter, grayscale, folders, work profile). Not tested on a real device. **Will conflict with PR 13 in `AppBlockerService.kt`.** Owner must say "merge" before merging. |
| 6–10 | dependabot/* | open | GitHub Actions version bumps. Low priority; merge only if CI is green and the owner agrees. |

Merged recently: #2 redesign+Sentry, #3 Test Lab, #4 best-practices, #5 RN 0.88.1, #12 Back/Home fix, #14 logo (two white lines on Focus orange `#FF5A1F`, masters in `assets/logo/`).

## 4. Build, test, release
Local (needs Node 22, JDK 17, Android SDK):
```
npm ci
npx eslint App.js index.js jest.setup.js src __tests__
npx jest --ci
cd android && ./gradlew testDebugUnitTest assembleDebug     # debug APK
cd android && ./gradlew assembleRelease                     # release APK (debug keystore; local/Test Lab only)
```
CI (`.github/workflows/`):
- `ci.yml`: lint + Jest + Kotlin unit tests + debug APK, on PRs and pushes to the base branch.
- `gemini-review.yml`: Gemini review on PRs (secret `GEMINI_API_KEY`; free tier ~20 req/day; 429 is skipped, not failed).
- `test-lab.yml`: Firebase Test Lab, manual dispatch. Inputs: `max_devices` (10), `timeout` (5m), `account`, and on PR 13's branch `test_type: robo|blocker`. Auth is keyless (Workload Identity Federation), no secrets. Accounts on PR 13's branch: `primary, second, third, fourth, fifth, sixth, seventh` (each = separate free project, ~10 device tests/day, resets ~08:00 UTC). The base branch only has `primary, second`.
- `eas-build.yml`: **release APK**, manual dispatch → `eas build --platform android --profile preview`. Signed with an EAS-managed keystore (Expo account `grok69420`, project `minimallauncher`). Uses repo secret `EXPO_TOKEN`. APK links expire after 13 days.

Run a workflow: `gh workflow run test-lab.yml --ref claude/project-thread-nr5pin -f account=primary -f test_type=blocker`.

## 5. Tasks until Sunday (in order)
1. **Get PR 13 to 10/10.** After 08:00 UTC each day, dispatch `test-lab.yml` (`test_type=blocker`) on PR 13's branch, trying accounts in turn when one is rejected or out of quota. On 2026-12-01 Test Lab **rejected every run on all projects, even an unchanged older build** ("failed during validation"); cause believed Google-side. If it keeps failing on every account, stop and record it in the report; don't burn days on it. Creating/signing into new Google projects (accounts therealabhinav, abhinavkenway) is **the owner's step**, not yours.
2. Fix any phone that fails (start with the Android 16 RTL "overlay not drawn" case). One small commit per fix on PR 13's branch, then re-run.
3. Once PR 13 is 10/10, prepare PR 15 for merge after it: rebase/merge PR 15 onto the updated base and resolve the `AppBlockerService.kt` conflict, CI green. Do not merge either PR yourself unless the owner says so.
4. Optional, only if 1–3 are blocked: open items from `docs/best-practices-audit.md` (R8/minify with keep rules + Test Lab run; block-overlay colours follow the mode). Note: that audit's "RN 0.73" item is already done (RN 0.88.1).

## 6. Rules
- Small, focused PRs, one topic each. Draft first. Describe what you tested and what you didn't.
- Never force-push or rewrite history on the base branch or on anyone else's branch. No direct pushes to the base branch.
- **Don't merge PR 13 without a 10/10 Test Lab blocker pass.** Don't merge anything without the owner's explicit go.
- Never skip, disable or weaken a test to get green.
- Keep commits attributed to you (e.g. `Co-Authored-By:` line naming your agent); don't impersonate the owner or Claude.
- Changes to the blocking service, permissions or PIN need the owner's review.
- Never put package names or app labels into telemetry. Never commit secrets.
- APK only; no Play Store work.

## 7. Known pitfalls
- Default branch name is `claude/festive-knuth-hdck3r`, not `main`.
- Robo tests can't grant Usage Access / Display over other apps / Accessibility, so only the `blocker` test exercises blocking.
- Free Test Lab: can't create GCS buckets (no billing); uses default bucket. `TEST_QUOTA_EXCEEDED` after ~10 devices/project/day.
- Sentry: `maxBreadcrumbs: 0` segfaults the native Android SDK; use `beforeBreadcrumb: () => null`. Source maps are not uploaded.
- Android clips glyph tops if lineHeight < fontSize (clock).
- Small phones (360×640 dp): home layout scales via `src/utils/homeLayout.js`.
- PR 15 grayscale needs `adb shell pm grant com.minimallauncher android.permission.WRITE_SECURE_SETTINGS`. Shorts/Reels view IDs are unverified.
- Work-profile apps may not be caught by blocking (usage events may not cross profiles).
- A daily Claude routine ("Daily crash auto-fix": Sentry → fix → PR → merge) exists on the owner's side; its 2026-12-01 run failed. **You don't have it.** If you have Sentry access, check project `mle-gc/minimal-launcher` for new crashes; otherwise skip.

## 8. Report for Sunday (fill in, save as `docs/REPORT-2026-12-06.md` in a PR)
```
## Summary (3 lines max)

## PRs
| PR | Title | Status (draft/ready/merged) | CI | Notes |

## Test Lab results
| Date | Run URL | Account | Branch/commit | Type | Passed/10 | Failing devices + reason |

## Changes made (per PR: files, why)

## Not done / blocked (with the exact error)

## Open issues and risks

## What the owner must do (sign-ins, merges, decisions)
```
