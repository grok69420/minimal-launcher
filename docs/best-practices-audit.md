# Best-practices audit (2026-11-30)

Scope: UI/UX and accessibility, app code, native Android side, testing,
CI/CD, security, privacy and release. Each item says what was found and
whether it is fixed. An independent review by Gemini 4 Hydrogen (thinking
level medium) now runs on every pull request (`.github/workflows/gemini-review.yml`).
The blocker-service change was also reviewed in the Gemini app (Hydrogen, Medium).

## Fixed in this change

| Area | Finding | Fix |
| --- | --- | --- |
| Security | PIN stored as unsalted SHA-256; all 10,000 PINs reversible instantly | Salted PBKDF2 (120k rounds); old PINs upgraded on next correct entry |
| Security | Unlimited PIN guesses | Lock after 5 misses: 30 s, doubling to 15 min, timed on the uptime clock so changing the phone clock doesn't end it |
| Accessibility | Switches, Grant, Cancel, Back and PIN keys had no TalkBack label or role | Labels and roles on every control; test fails if one is missing |
| Accessibility | Grant and back buttons under the 48dp touch target | `minHeight: 48` and `hitSlop` |
| Accessibility | Wrong-PIN error not announced | `accessibilityLiveRegion` |
| CI | Node 18 is end-of-life | Node 20 |
| CI | Workflows used the repository's default token scope | `permissions: contents: read` |
| CI | Kotlin code only built on the main branch, never on PRs | PR job runs Android unit tests and builds a debug APK |
| CI | Superseded runs kept running | `concurrency` with cancel |
| Supply chain | Actions never updated | Dependabot for GitHub Actions |
| Battery | Blocker polled usage events every 400 ms, even with the screen off | Polls only while the screen is on (still on the lock screen, where apps can show) |
| Reliability | One exception in a blocker tick stopped blocking until restart | Each tick is guarded and the next one is always scheduled |
| Accessibility | Block screen's Return Home was not announced as a button | Announced as a button, 48dp target |

## Checked and fine

- **Release signing**: EAS builds sign with an EAS-managed keystore ("Using remote Android credentials (Expo server)", checked on the EAS build page for d341f7d). The debug keystore in `android/app/build.gradle` is only used by local and Test Lab builds, which are not distributed. EAS APK links expire after 13 days.

## Open: needs a decision or more work

| Priority | Area | Finding | Suggested next step |
| --- | --- | --- | --- |
| High | Platform | React Native 0.73 is out of support; `npm audit` lists 16 advisories, in packages pulled in by the React Native CLI and Metro (build and dev-server tooling), not in the app's own runtime code | Planned upgrade to a supported React Native version, as its own PR with a Test Lab run |
| Medium | Build | R8/ProGuard off for release, so the APK is larger and easier to read | Turn on `minifyEnabled` with keep rules, verified with a Test Lab run |
| Medium | Privacy | `QUERY_ALL_PACKAGES` is broad; fine for sideloading, blocks a Play listing | Keep while APK-only; revisit if publishing on Play |
| Low | UX | Block overlay colours are hard-coded and do not follow the Bold colour modes | Pass the mode colour to the service |
