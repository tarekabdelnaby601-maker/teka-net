# Teka Net — review brief

Read this whole file first. It exists so the review costs as little as possible.

## What the app is

Teka Net is a family internet-control app for Android, in Arabic (Egyptian dialect), built for one household: one parent device and one or more child devices.

- The parent device is the main device. It sees every child device, what each app used, and can block apps per device or set daily limits.
- A child device runs a local VPN (`VpnService`) that drops traffic for the apps it is told to block. There is no remote server: the block is a local DNS/route decision.
- Usage is measured per app per day from Android's `UsageStats`, stored locally in Room and synced to Firestore so the parent can see it.
- Family state (devices, roles, blocks, limits, settings) lives in Firestore. Firebase Auth identifies a device.
- There is an in-app self test and a guided live run so a non-developer can tell what is broken without a debugger.

The owner is not a developer. He tests by installing an APK and pressing a button. Everything must therefore fail loudly and explain itself in one Arabic sentence.

## How to review this, cheaply

Follow these rules. They are the point of this document.

1. **One pass.** Do not read the whole tree. It is 154 Kotlin files, about 26,000 lines. Reading it all is the failure mode this brief exists to prevent.
2. **Read at most the files in the list below**, in that order. Read a file only if a finding needs it.
3. **Never print a file back and never quote more than five lines.** Reference `file:line` instead.
4. **Output at most 12 findings, ranked by severity.** Each finding is at most four lines: `file:line` — what is wrong — why it matters in this app — the smallest fix.
5. **No rewrites, no refactors, no renames, no new dependencies, no formatting suggestions.** The smallest fix that removes the defect.
6. **Do not ask to see more files before you have delivered the 12 findings.** If something is unclear, write "unclear" and move on.
7. **Do not build, do not run tests, do not propose test suites.** The project already has 58 JVM unit tests and they pass.
8. If you only have budget for three files, read `VpnPolicy.kt`, `VpnController.kt` and `MonitoringService.kt` and review those alone.

## Files that matter most, in this order

1. `app/src/main/java/com/tarek/tekanet/service/vpn/VpnPolicy.kt` — the single decision: what is blocked, what is excluded, whether everything is cut.
2. `app/src/main/java/com/tarek/tekanet/service/vpn/VpnController.kt` — starts and stops the tunnel, and everything that can restart it.
3. `app/src/main/java/com/tarek/tekanet/service/vpn/SavingModeVpnService.kt` — the `VpnService` itself, packet handling, saving mode.
4. `app/src/main/java/com/tarek/tekanet/service/MonitoringService.kt` — foreground service, foreground-app detection, per-app timing. Largest file (1,135 lines); read it in chunks, not at once.
5. `app/src/main/java/com/tarek/tekanet/service/Enforcement.kt` — how a decision becomes an action.
6. `app/src/main/java/com/tarek/tekanet/domain/AppLimits.kt` and `domain/LimitMonitor.kt` — daily limits and the cut that follows.
7. `app/src/main/java/com/tarek/tekanet/data/remote/FamilyRepository.kt` — family creation, device registration, roles, pairing codes, the Firestore transactions.
8. `app/src/main/java/com/tarek/tekanet/data/remote/AuthRepository.kt` — authentication. Today it has password forms; passwordless email is being added.
9. `app/src/main/java/com/tarek/tekanet/data/usage/UsageCollector.kt` — reads `UsageStats` and computes deltas.
10. `app/src/main/java/com/tarek/tekanet/data/repository/SyncManager.kt` — what goes to Firestore, when, and how often.
11. `app/src/main/java/com/tarek/tekanet/domain/selfcheck/SelfCheck.kt` — the in-app self test.
12. `app/build.gradle.kts` — build configuration.

## What is already verified

- Compiles clean. 58 JVM unit tests pass: AppLimits, LimitMonitor, MonthCoverage, VpnPolicy, VpnStop.
- Runs on the owner's phone: Xiaomi 2510ERA8BG, Android 16 (SDK 36).
- On-device self test: 11 pass, 1 state (email not linked, by his choice), 1 skipped (widget not placed).
- Nothing has ever been tested on an emulator or in instrumentation tests.

## Known problems — do not report these back

1. A second install can create its own family and become a second main device. It is now behind a confirmation that names the risk, but it is not structurally prevented.
2. No account recovery: with no email linked, wiping the app loses the family for good.
3. The child device's "stop" is a per-app block. If the parent also blocks the same app, the child cannot lift it. That is by design and the row now says so.
4. No instrumentation tests; all tests are JVM unit tests.
5. Release has `isMinifyEnabled = false` and the APK is about 16.5 MB. Single-ABI and R8 are planned.
6. Usage accuracy depends on `UsageStats` deltas. A day with no data is reported as "not measured", deliberately.

## What the review should find

In this order of value:

1. **Correctness bugs** that would show a wrong number, block the wrong app, or show the wrong device role.
2. **Data-integrity risks**: anything that can corrupt the Firestore family document or the local Room database, especially across two devices writing at once.
3. **Battery and data waste**: wakeups, polling loops, repeated Firestore reads, listeners left attached, work that runs with the screen off.
4. **Android 14/15/16 background restrictions** that would silently stop the monitoring service or the tunnel.
5. **Failure paths that leave the app in a state it cannot explain** to a non-developer.

## Rules of this project — non-negotiable

- Arabic UI, Egyptian dialect, in `res/values/strings.xml`. No English strings shown to the user.
- Wi-Fi only for the data side; nothing time-based or scheduled by clock; no location permission or location use.
- Sizes are decimal (1000-based), never binary.
- The signing key never changes: every build must install over the previous one.
- No new third-party dependencies.
- Do not touch signing, secrets, `.github/workflows/`, or `firestore.rules`.

## Project facts

- Package `com.tarek.tekanet`. Kotlin, Jetpack Compose, Hilt, Room, Firebase (Firestore, Auth, Messaging).
- `minSdk 26`, `targetSdk 34`, `compileSdk 34`, Java 17.
- Firestore security rules are at `firestore.rules` in the repo root.
- The app is distributed as signed APKs to the owner's own devices, not through Google Play.
