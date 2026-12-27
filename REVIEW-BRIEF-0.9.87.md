# Teka Net: review brief

Read this file first. It exists so the review costs as little as possible and lands on what matters.

Source reviewed: GitHub `tarekabdelnaby601-maker/teka-net`, branch `main`, commit `a759ebd` (0.9.87, versionCode 987). The zip next to this file is that tree.

## What the app is

Teka Net is a family internet-control app for Android, in Arabic (Egyptian dialect), built for one household: one main device and one or more child devices.

- The main device is the parent. It sees every child device, what each app used, and can block apps per device or set a monthly Wi-Fi data quota.
- A child device runs a local VPN (`VpnService`) that drops Wi-Fi traffic for the apps it is told to block. There is no remote server and no external filtering service: the block is a local routing decision.
- Usage is measured per app per day from Android's `UsageStats`, stored locally in Room, and synced to Firestore so the parent can see it.
- Family state (devices, roles, blocks, limits, settings, commands, alerts) lives in Firestore under one family document. Firebase Auth identifies a device.
- The app ships with an in-app self test and a guided live run, so a non-developer can report what is broken without a debugger.

The owner is not a developer. He tests by installing an APK and pressing a button. Everything should therefore fail loudly and explain itself in one Arabic sentence.

## How to review this cheaply

These rules are the point of this document. Follow them.

1. One pass. Do not read the whole tree. It is 197 Kotlin files and about 35,000 lines. Reading it all is the failure mode this brief exists to prevent.
2. Read only the files in the list below, in that order, and open a file only when a finding needs it.
3. Never print a file back and never quote more than five lines. Reference `file:line` instead.
4. Output at most 12 findings, ranked by severity. Each finding is at most four lines: `file:line`, what is wrong, why it matters in this app, the smallest fix.
5. No rewrites, no refactors, no renames, no new dependencies, no formatting suggestions. The smallest fix that removes the defect.
6. Do not ask for more files before you have delivered your findings. If something is unclear, write "unclear" and move on.
7. Do not build and do not run tests. The project has a JVM unit test suite of 171 tests that passes on both flavors.
8. If you only have budget for three files, read `VpnPolicy.kt`, `VpnController.kt` and `MonitoringService.kt` and review those alone.

## Files that matter most, in this order

Paths are relative to `app/src/main/java/com/tarek/tekanet/`.

1. `service/vpn/VpnPolicy.kt`: the single decision. What is blocked, what is excluded, whether everything is cut, and whether the tunnel needs to be up at all (`plan(...).active`).
2. `service/vpn/VpnController.kt`: starts and stops the tunnel, and everything that can restart it.
3. `service/vpn/SavingModeVpnService.kt`: the `VpnService` itself, packet handling, saving mode.
4. `service/MonitoringService.kt`: foreground service, foreground-app detection, per-app timing. Largest file; read it in chunks.
5. `service/Enforcement.kt` and `service/vpn/EnforcementNow.kt`: how a decision becomes an action, and the single "is anything enforcing right now" answer both child screens use.
6. `domain/AppLimits.kt` and `domain/LimitMonitor.kt`: monthly quota and per-app caps, and the cut that follows.
7. `data/remote/FamilyRepository.kt`: family creation, device registration, roles, pairing codes, the Firestore transactions.
8. `data/remote/AuthRepository.kt`: authentication.
9. `data/usage/UsageCollector.kt` and `domain/BucketSeam.kt`: reads `UsageStats`, computes deltas, and decides which day the midnight bucket belongs to.
10. `data/repository/SyncManager.kt`: what goes to Firestore, when, and how often.
11. `firestore.rules` and `storage.rules` (repo root): the security boundary.
12. `app/build.gradle.kts`: build configuration and the two flavors.

## Architecture

- One Android app module. Kotlin, Jetpack Compose, Material 3, Hilt, Room, DataStore, WorkManager, Firebase (Auth, Firestore, Storage, Messaging). `minSdk 26`, `targetSdk 34`, `compileSdk 34`, Java 17, Compose BOM 2024.06.00.
- Two product flavors from one source tree: `parent` and `child`. Same code, different application id, label and Firebase client. The child package is a full app: the child sees their own usage and can stop a block they set themselves.
- Local storage: Room (`usage_days` per device per day, `app_usage` per app per day, devices), plus a DataStore/`AppPreferences` settings store.
- Remote state: one Firestore family document with subcollections for devices, usage, commands and alerts, plus a Storage bucket that carries a new APK to child devices.
- Enforcement: the local `VpnService` routes only the blocked apps. A foreground monitoring service detects the foreground app, times it, and triggers enforcement and alerts. WorkManager jobs sync usage and push parent alerts.
- Distribution: signed APKs to the owner's own devices, not Google Play. No analytics, no third-party SDKs beyond Firebase and zxing (QR for pairing).

### Package map

- `core/` (11 files): clock (`TrustedClock`), formatters, error mapping, deep-link relay, QR encoding, locale and bidi helpers.
- `data/local/` and `data/local/db/` (8): Room entities, DAOs, database, preferences, PIN hashing, settings codec.
- `data/model/` (6): settings, usage, activity, app info, update info.
- `data/remote/` (4): auth, family repository, Firestore paths, update repository.
- `data/repository/` (21): settings, usage, sync, sessions, PIN, child blocks, commands, alerts, APK publishing, picker hold, unlock state.
- `data/usage/` (6): `UsageCollector`, app catalog, icon renderer, permissions, speed test, Wi-Fi time tracker.
- `domain/` (22): limits, monitor, month coverage, range math, summary periods, analytics, bucket seam, feature flags, self check.
- `service/` (4 + `service/vpn/` 4): monitoring service, enforcement, scheduler, boot receiver; VPN policy, controller, service, enforcement-now.
- `sync/` (4): usage sync worker, parent alert worker, package change receiver.
- `ui/` (79 files): `parent/` (30 screens and view models), `child/` (13), `components/` (11, the shared 3D/liquid-glass material and charts), plus `onboarding/` (4), `pairing/` (2), `join/` (2), `lock/` (2), `settings/` (2), `features/` (2), `selfcheck/` (4), `update/` (1), `navigation/` (1), `theme/` (4).
- `widget/`, `update/`, `notifications/`, `messaging/`, `di/`: home-screen widget, in-app updater, notifications, FCM service, Hilt module.
- Tests: `app/src/test/...` 19 files, 171 `@Test` cases. No instrumentation tests.

## Flavors and signing

- Parent: `com.tarek.tekanet`, label "تكا نت".
- Child: `com.tarek.tekanet.child`, label "تكا نت - الطفل".
- Both signed with the same key. Certificate SHA-256 `bf9c182c9d07dca6966d428ee7e0f2eae08a9806cbef6afb1b2ec5265cfbd6bb` (CN=Teka Net, O=Teka, C=EG). The key never changes, so every build installs over the previous one.
- The keystore and its passwords are not in this archive. They exist only as GitHub Actions secrets.
- `app/google-services.json` is in the repo on purpose and is included here. It carries both Firebase clients, one per flavor. An Android Firebase config is not a secret; the rules are what protect the data.
- The build applies the Google services plugin only when `google-services.json` exists, and a release build fails if the file is missing (a release without it installs and looks healthy but cannot pair or sync).

## Firestore and Storage rules

- `firestore.rules` (453 lines) scopes every read and write to the caller's own family: `families/{familyId}` plus `devices`, `usage`, `commands` and `alerts` subcollections, and `pairingCodes/{code}`. A child can never change its role or its own settings. Only the parent writes settings, commands and device documents. Alerts are filtered by an allowlist of alert kinds. Pairing codes are live for ten minutes from the server timestamp, not the phone's clock.
- `storage.rules` (39 lines) scopes `families/{familyId}/updates/{file}`: any family member may `get` a published build (not list), only the parent may write, and writes must be an APK under 200 MB. Everything else is denied.
- Both files are the only thing standing between a family's data and a device that has the app installed with a different family id. They are worth a hard look.

## The GitHub workflow

`.github/workflows/build-release.yml` runs on every push to `main` and on manual dispatch:

- Builds `assembleParentRelease` and `assembleChildRelease`.
- Decodes the keystore from `KEYSTORE_BASE64`, aligns with `zipalign`, signs each flavor with `apksigner`.
- Verifies each APK: certificate SHA-256 must equal the expected value above, and the package name must be the expected one, or the run fails.
- Uploads both APKs as artifacts (allowed to fail, so artifact quota cannot block delivery) and publishes one GitHub release tagged `build-<run>` with both files and a table of package, certificate, size and md5.
- `concurrency` cancels a run in flight when a new push lands, so two runs never race for the same tag.
- It runs no tests. A green run means it compiled and signed, not that the tests passed.

## Important decisions and why

- **The tunnel only runs while there is something to enforce.** `EnforcementNow.isEnforcing` feeds `VpnPolicy.plan(...)`: a spent monthly quota, a parent block on an installed app, a reached per-app cap. When nothing needs enforcing, the tunnel closes. The owner asked for no VPN running when nothing is being blocked, for battery and because he does not want a VPN up while using bank apps. Both child screens read this one answer; they used to compute it separately and disagree.
- **A stored "today" row older than three hours is not a measurement.** `isCurrentToday` (`data/local/db/UsageEntities.kt`, rule constant in `data/model/Usage.kt`) treats a today-row written more than three hours ago as stale, and the screen shows "not measured" instead of a number that is no longer today's usage. Rows written before the field existed carry 0 and are taken at face value.
- **Old days show "not measured", never zero.** A missing day is missing data. Writing zero would under-report the month, make the quota look safer than it is, and hide a real gap in collection.
- **Cutting is both manual and automatic.** The parent blocks apps by hand, per device. The app also cuts by itself when the monthly quota or a per-app cap is reached. The child's own "stop" is a per-app block the child can lift; it cannot lift a block the parent set.
- **The control code (PIN) is optional and off by default.** The owner wanted the app to open without a password, with the lock available in settings for whoever wants it. With no code set, the lock screen does not appear at all. The lock has an escalating lockout and a "forgot code" path through the device credential.
- **Wi-Fi only.** The app measures and cuts Wi-Fi traffic. Mobile data is deliberately out of scope: off Wi-Fi the app does nothing.
- **Sizes are decimal** (1000-based), never binary.
- **No time-based features.** Daily time limits, sleep times, study mode and cut-on-screen-off were built and then removed at the owner's request. Do not propose them.
- **No location.** Location was considered and dropped.
- **One family per install.** A second install can create its own family and become a second main device. It is behind a confirmation that names the risk, not structurally prevented.

## Known problems, open at 0.9.87

1. **The tunnel sometimes stays up after blocking is lifted.** Under diagnosis. The app is `targetSdk 34` while the owner's test phone now runs Android 17 (SDK 37), so part of this may be platform behavior around foreground services and VPN lifecycle rather than app code. Not confirmed on a real device.
2. **A possible crash on the lock screen.** Reported by the owner when entering his code. Not reproduced. 0.9.87 removes one path by not showing the lock screen at all when no code is set.
3. **The workflow runs no tests**, so CI green does not mean the tests pass.
4. **Child device updates through Firebase Storage need the paid Blaze plan**, which is not enabled, so updates are manual today.
5. **No instrumentation tests.** Everything is a JVM unit test. Nothing has run on an emulator, and the only real device so far is the owner's own phone.
6. **No account recovery.** With no email linked, wiping the app loses the family for good.
7. **Documentation drift.** `README.md` still describes 0.9.62 and a debug workflow file that no longer exists, and the `REVIEW-BRIEF.md` in the repo was the 0.9.57 one and is replaced by this file. Trust the code and `app/build.gradle.kts`, not the README.

## What the owner wants an opinion on

- Are the Firestore and Storage rules actually safe? What is the first thing someone with the APK installed would try?
- Is the usage measurement accurate enough to trust for a shared data bundle? Where would it over- or under-count, and what does the midnight bucket do?
- Battery: is anything in the monitoring or sync loop wasteful, especially with the screen off?
- VPN lifecycle on Android 14 and later: what will the platform stop, and how should the app handle it?
- Test quality: what is missing from a JVM-only suite for this kind of app?

## What the review should find

In this order of value:

1. Correctness bugs that would show a wrong number, block the wrong app, or show the wrong device role.
2. Data-integrity risks, especially two devices writing to the same Firestore family document, or Room disagreeing with the cloud.
3. Battery and data waste: wakeups, polling loops, repeated Firestore reads, listeners left attached, work that runs with the screen off.
4. Android 14, 15, 16 and 17 background restrictions that would silently stop the monitoring service or the tunnel.
5. Failure paths that leave the app in a state it cannot explain to a non-developer.

## Rules of this project, non-negotiable

- Arabic UI, Egyptian dialect, in `res/values/strings.xml`. No English strings shown to the user.
- Wi-Fi only. Nothing scheduled by the clock. No location permission or location use.
- Decimal sizes.
- The signing key never changes.
- No new third-party dependencies.
- Do not change signing, secrets, `.github/workflows/`, `firestore.rules` or `storage.rules` in a proposed fix. Flag the problem and describe the fix in words.

## How to build it

- Gradle wrapper included. Java 17. `./gradlew assembleParentRelease` and `./gradlew assembleChildRelease`. Debug variants exist for both flavors.
- Unit tests: `./gradlew testParentReleaseUnitTest testChildReleaseUnitTest` (171 tests).
- A release build needs a signing config, which is not in this archive; build a debug variant or review by reading.
- The release build needs `app/google-services.json` (included).
- GitHub Actions secrets the workflow expects, by name only: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. No values are included anywhere in this package.
