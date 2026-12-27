# Teka Net — Project Reference

A complete technical account of the Android app **Teka Net (تكا نت)**, built for the owner
between 20 and 26 December 2026. Written for an independent reviewer: it records what the
product is, what was asked for, how it is built, what went wrong, and what is still open.
Nothing here is a secret: no keys, no credentials, no project identifiers.

---

## 1. The product

### 1.1 What it is

Teka Net is a family Wi-Fi control app for Android. One phone is the **main device** (the
parent's), and the rest of the family's phones join as **child devices**. The main device can
see what each phone used, set a family data package, block apps or all internet on a device,
and cut a phone's Wi-Fi outright.

- Package: `com.tarek.tekanet` (parent flavor), `com.tarek.tekanet.child` (child flavor).
  Two APKs from one codebase, one flavor dimension called `app`.
- Minimum SDK 26, compile/target SDK 34, Kotlin, Jetpack Compose, Hilt, Room, DataStore,
  Firebase (Auth, Firestore, Storage, Messaging), WorkManager.
- The UI is Arabic in Egyptian dialect, always, whatever the phone's language is (the locale
  is forced in `TekaNetApp.attachBaseContext` and `MainActivity.attachBaseContext`, so Arabic
  plural rules apply to resources too). Latin digits are used inside numbers and sizes.

### 1.2 Who it is for and why

Built for one family: the owner's own phone as the main device, his wife's and children's phones
as child devices. The purpose is concrete and financial: the household shares one Wi-Fi
package, and the app exists to make that package last — to see where the bytes go, to stop
one phone from eating the bundle, and to keep the counters honest.

The three words he used for the bar are **security, smoothness, accuracy**: "اهم حاجه الامان
لانه شخصي والسلاسه والدقة", and later "واهم حاجه قياس الاستخدام بشكل دقيق" — the usage
measurement has to be exact.

### 1.3 Product rules that constrain everything

- **Wi-Fi only.** "انا مش عايز الداتا خالص" — mobile data is never measured, never cut,
  never touched. Everything the app does happens on Wi-Fi.
- **No ad blocking.** That is a separate product (`teka-adblocker`). This app blocks
  *internet*, not ads.
- **No time rules.** No daily time limits, no sleep times, no study mode, no cut on
  screen-off. All of it was removed on 23 December.
- **No speed limiting.** Proposed, then dropped.
- **No location tracking.** Proposed, then dropped: "اركن حوار الموقع نهائي".
- **Never say "father" / "الأب"** anywhere in the UI. The controlling phone is
  **الجهاز الرئيسي** (the main device).
- **The VPN runs only while there is something to enforce.** No always-on tunnel, no
  slowdown of the phone or the network. Counters are read when a screen needs them.
- **Any Android brand**, not only Xiaomi. No OEM-specific assumptions.
- **A card is a title plus one short line at most.** Longer explanations live on a details
  screen. This is a hard design rule: explanatory paragraphs under cards are what make the
  app look machine-made to him.
- **Nothing may look like it works when it does not.** A control that is visible must be
  wired; a control that cannot act must say why on screen.

---

## 2. Requirements, decisions, removals

### 2.1 Requirements stated over the project

| Area | Requirement |
| --- | --- |
| Family model | The phone that creates the family is the main device; others join with a pairing code |
| Pairing | 8-digit code, valid 10 minutes, single use |
| Package | The family package size, total used, and what is left, per device, on the main screen |
| Usage | Per-device and per-app usage, accurate, Wi-Fi only |
| Apps | One "apps and usage" screen: only apps installed on that device, search by any part of the name, sorted by usage, block button per app |
| Blocking | Main device blocks apps on a device, or cuts its internet entirely |
| Child's own control | The child may stop an app himself, and lift his own stop; a parent's block cannot be lifted from the child's phone |
| Limits | A monthly family quota with an action when it is spent; per-app daily data caps |
| Charts | Usage over day, week, month, year, and an arbitrary date range |
| Summary | A day/week/month summary panel, replacing a daily report |
| Speed | Average speed per app and per device, display only; a speed test only when a button is pressed |
| Updates | A forced-update panel inside the app plus a notification; the main device publishes APKs |
| Self test | A self-check and a guided live run inside the app, with a report that can be copied and sent |
| Lock | A start screen with no password; a code that can be turned on in settings |
| Email | An email linked to the account, so uninstalling does not lose the family |
| Look | A live, turquoise dashboard: "رقم واحد وخلي اللوحات والازرار حيه وحلوه" |

### 2.2 Decisions

- **Turquoise design direction** (chosen from two mocks on 20 December) with live panels and
  buttons, a ring for the main number, cards for the rest.
- **Design tokens are the authority**: type sizes 46/28/13.5/12.5/11/10/9.5/15, spacing
  4/8/10/14/16/20/24 dp, radii 9/16/22/999 dp. Arabic clipping is fixed with
  `LineHeightStyle(Trim.None)` and adequate line height, not with bigger type.
- **The lock is optional.** The code can be set at family creation or later in settings, and
  it can be cleared. With no code set, no lock screen appears at all (this was decided on
  26 December; before that a parent without a code was forced onto a "set a code" screen).
- **Two locks exist and they are different things**: the *app password* (`AppLockScreen`,
  drawn as an overlay above the whole navigation graph) and the *parent code*
  (`ParentLockScreen`, a navigation destination that guards the parent's screens). Turning
  one off never touches the other.
- **The child's own stops and the parent's blocks are separate sets** that both feed the
  tunnel. `AppBlockState.childBlocked` + `AppBlockState.parentBlocked`; the child may change
  only his own.
- **Feature switches are per device** (`disabledFeatures` in the settings document), one per
  area: monitoring, blocking, per-app cap, quota, foreground-only, whitelist, alerts, usage
  sync, forced update, widget. A switch that is off is off *in the tunnel too*, not only on
  the screen.
- **The VPN decides in one place** (`VpnPolicy`, pure Kotlin, no Android types) and the
  screens ask the same policy whether anything needs enforcing, so a screen and the tunnel
  cannot disagree.

### 2.3 Removed, and why

- **All time features** (daily time limits, sleep times, study mode, cut on screen-off),
  removed 23 December: the family's problem is data, not hours, and every time rule needed a
  clock the app could not trust.
- **Speed limiting**, removed: throttling on a phone is unreliable across vendors and the
  user wanted a display, not a shaper.
- **Location tracking**, dropped 23 December: "اركن حوار الموقع نهائي" — try the app first,
  develop later if ever.
- **The mandatory code at family creation**, removed 26 December: the code is optional and
  off by default.

---

## 3. Architecture

### 3.1 Layers

```
app/src/main/java/com/tarek/tekanet/
  core/            formatting, UiText, TrustedClock, FirebaseProvider, AppLocale, constants
  domain/          pure Kotlin: rules, arithmetic, no Android types
  domain/features/ the per-device feature switches
  domain/selfcheck/ the self-test model (rows, groups, report)
  data/model/      DeviceSettings, UsageDay, AppUsage, LocalSession, DeviceDoc
  data/local/      DataStore (AppPreferences), Room (db/), PinHasher, SettingsCodec
  data/remote/     Firebase: AuthRepository, FamilyRepository, FirestorePaths
  data/repository/ settings, usage, session, commands, alerts, publishing, sync
  data/usage/      UsageCollector (UsageStatsManager), AppCatalog, DevicePermissions
  service/         MonitoringService, MonitoringScheduler
  service/vpn/     SavingModeVpnService, VpnController, VpnPolicy, EnforcementNow
  sync/            WorkManager workers
  messaging/       FamilyMessagingService (FCM)
  notifications/   channels and notices
  widget/          home-screen widget provider
  ui/              Compose screens, navigation, theme, components
```

Rules of the codebase: `domain/` holds decisions that must be testable without a phone;
screens never compute a rule that the service also computes; every shared rule exists once
(role check, switch check, day floor, tunnel decision, date names, UI text).

### 3.2 Local storage

**Room** (`TekaNetDatabase`, version 4, `exportSchema = false`):

| Table | Key | Holds |
| --- | --- | --- |
| `usage_days` | (deviceId, date) | Wi-Fi bytes, mobile bytes, device-wide bytes, updatedAt |
| `app_usage` | (deviceId, date, packageName) | per-app Wi-Fi/mobile bytes, foreground millis, label, category |
| `devices` | deviceId | cached device facts |
| `settings_cache` | deviceId | the last settings document seen, as JSON, so the VPN can decide offline |
| `app_icons` | (deviceId, packageName) | a small PNG per app, base64, sent by the phone that has the app |

Retention, and this asymmetry matters for the whole feature set:

- **`usage_days` keeps 31 days** (`RangeMath.STORED_DAYS`, pruned in `UsageRepository.write`
  to `daysAgoKey(30)`).
- **`app_usage` keeps 366 days** (pruned to `daysAgoKey(366)`), with at most 200 apps per day
  (`UsageCollector.MAX_APPS`).

**DataStore** (`AppPreferences`): the session (deviceId, role, familyId, familyName), the
parent code as PBKDF2 hash + salt, the app password as hash + salt, string markers
(`pinFailedAttempts`, `pinLockedUntil`, `pinLockoutCount`, `lastSyncAt`, and per-day keys),
the child's own blocked set, the per-app blocked set, and UI preferences.

`TrustedClock` keeps the newest server time the phone has seen, so lockouts and day keys do
not follow a phone whose date was moved.

### 3.3 Firestore shape

```
families/{familyId}                                  the family, owned by one parent uid
families/{familyId}/devices/{deviceId}               one document per phone
families/{familyId}/devices/{deviceId}/usage/{date}  one document per day
families/{familyId}/devices/{deviceId}/commands/{id} parent -> device commands
families/{familyId}/devices/{deviceId}/inventory/…   installed apps and icons
families/{familyId}/alerts/{id}                      device-reported alerts
families/{familyId}/reports/…                        weekly reports
families/{familyId}/updates/{fileName}               published APKs (Storage)
pairingCodes/{code}                                  8-digit code, 10 minutes
```

A device document carries the device facts (`deviceId`, `familyId`, `familyName`, `role`,
`ownerUid`, `displayName`, `deviceModel`, `manufacturer`, `androidVersion`, `androidRelease`,
`appVersion`, `pairedWithCode`, `pairedAt`, `lastSeenAt`, `online`, `schemaVersion`) **and**,
once the parent writes it, a `settings` map (`DeviceSettings`: monitoringEnabled,
syncEnabled, whitelist, blockedApps, foregroundOnly, wifiQuotaEnabled/Mb/Action, packageMb,
cutMode, cutInternet, perAppDataLimitsEnabled, perAppDataLimitsMb, disabledFeatures,
updatedAt).

A usage document is `UsageDay`: `date`, `deviceId`, `wifiBytes`, `mobileBytes`, `deviceBytes`
(Android's own whole-device total), `connectedSeconds`, `updatedAt`, and the per-app rows.

**Storage**: `families/{familyId}/updates/{fileName}` — the main device uploads an APK, child
phones download it. Serving those downloads needs Firebase's paid plan; that is not set up.

### 3.4 The VPN service and how it decides

Two classes:

- **`SavingModeVpnService`** — the Android `VpnService`. It builds the tunnel from a config,
  publishes what it really installed (`VpnState.applied`), and can close the tunnel on its
  own (an idle block with no installed app, `onDestroy`, a failed establish).
- **`VpnController`** — the only thing that asks for a derive. Every caller goes through one
  mutex (`rederive`, `rederiveSoon` with a reason: SETTINGS, CHILD_BLOCKS, TICK, NETWORK,
  COMMAND, BOOT, FOREGROUND), so two triggers cannot build two tunnels.

The decision itself is pure: `VpnPolicy(settings, extraBlocked).plan(environment)` returns a
`VpnPlan(blocked, excluded, cutAll, reason, restricted)`.

- `blocked` — the parent's blocks (only while the BLOCKING switch is on) plus the phone's own
  blocks and spent caps.
- `excluded` — the allowed set: the always-allowed list, and the foreground app when
  foreground-only is on.
- `cutAll` — a manual cut, or a rule that leaves nothing allowed.
- `restricted` — a rule is on right now: a spent BLOCK_ALL quota, or foreground-only.
- `active = cutAll || restricted || blocked.isNotEmpty()` — whether a tunnel is needed at all.
  A non-empty always-allowed list is **not** a reason: with nothing blocked and no rule on,
  the tunnel stays down, which is what keeps his rule "no VPN while I use the bank" true.

Other invariants:

- **Wi-Fi only**: `VpnPolicy.mayEnforce(environment) = environment.onWifi`. Off Wi-Fi the
  tunnel is closed and nothing is enforced.
- **Fail open, never fail closed**: an unknown foreground package is not "nothing allowed";
  it returns the always-allowed list rather than cutting the phone.
- **A failed settings read is not "every rule is off"**: `VpnController` returns UNKNOWN and
  keeps whatever the tunnel already holds.
- **Nothing is enforced, nothing runs**: when `!plan.active` the controller stops the tunnel
  and confirms it (`stopAndConfirm`), and the monitoring notice stops claiming protection.
- **The decision is published** (`VpnState.decision`): time, reason, active, cutAll,
  restricted, blocked count, excluded count, foreground package, quota/screen/Wi-Fi flags.
  The self test prints it, with the API level, because a tunnel that stays up needs a reason
  that can be read off a phone in the field.

`MonitoringService` is the foreground service that keeps the app alive: it posts the ongoing
notice ("holding N apps"), re-derives on a 15-minute tick, samples the foreground app on a
5-second loop while foreground-only is on, and stops itself when nothing is enforced.

### 3.5 WorkManager

- `UsageSyncWorker` — collects the day's usage and pushes it to Firestore.
- `ParentAlertWorker` — the parent's phone watches new device alerts.
- `WeeklyReportWorker` — builds and delivers the weekly report.

### 3.6 Security rules

`firestore.rules` in one line: **a phone reads and writes only its own data; a child can
never change its role or its own settings; only the parent writes settings, commands and the
device documents.** Pairing codes are keyed by code, live 10 minutes on the server's clock,
and are single use. `storage.rules` scopes `families/{familyId}/updates/{fileName}` to the
family's members.

Two consequences that shaped the code:

- A child phone creates its own device document when it pairs, but **cannot write the
  `settings` map** — only the parent can. A freshly paired child therefore has a readable
  document with no settings, which is a legitimate state, not a failure (see §6.2).
- A child may read its own device document but not the family's list of devices, so any
  screen that listed devices on a child phone showed a red row on every child device.

---

## 4. Screens

### 4.1 Entry and locks

- **Gate** (`GateScreen`) — decides where a launch lands, from the stored session, the unlock
  flag and whether a code is set: onboarding (no family), the parent's dashboard, the parent
  lock, or the child's home. A session that cannot be read is treated as a first run.
- **Parent lock** (`ParentLockScreen`) — the parent code, with a lockout ladder (30 s doubling
  to 8 minutes, persisted), and a forgotten-code path that goes through the phone's own
  screen lock (device PIN, pattern, fingerprint) before the code is dropped. With no code set
  the screen does not appear at all.
- **App lock** (`AppLockScreen`) — the app's own password, drawn as an overlay above the
  whole navigation graph so the graph underneath stays alive (a file picker or a permission
  dialog keeps working). Recovery is a link mail to the account's address, never a second
  password. Locked again on every pause.

### 4.2 Main device

- **Dashboard** (`ParentHomeScreen`) — the family's devices, a ring for the month's usage
  against the package, per-device cards, a 7/30-day chart, and the top consumers.
- **Device hub** (`ChildDetailScreen`, `DeviceSectionScreen`) — one device's sections:
  settings, apps, stats, features.
- **Device stats** (`DeviceStatsScreen`), **apps** (`DeviceAppsScreen`), **app detail**
  (`AppDetailScreen`) — per-device usage, the installed apps with their block state, one
  app's history.
- **Per-device features** (`FeatureControlScreen`, `PerFeatureScreen`) — the switch per area,
  with the reason a switch cannot be turned on.
- **Package** (`PackageScreen`) — the family package size and what is left.
- **Summary** (`SummaryScreen`) — day, week, month, chosen day, chosen month.
- **Report** (`ReportScreen`, `ReportExporter`, `ReportImageRenderer`) — the weekly report,
  shareable as text and as an image.
- **Speed panel** (`SpeedPanelScreen`) — the measured average and a speed test on demand.
- **Control code** (`ControlCodeScreen`), **update** (`UpdateScreen`), **settings index**
  (`SettingsScreen`), **self test** (`SelfTestScreen`).

### 4.3 Child device

- **Home** (`ChildHomeScreen`) — the ring with today's number and its share of the quota, two
  small cards (left, top consumer), the top ten apps, one short card that opens the usage
  panel, and three plain status lines (is the internet on and if not why, the filter, the
  last sync).
- **Apps** (`ChildAppsScreen`) — every installed app, heaviest first, search, a block button
  per app, and the filter warning when something needs enforcing and the tunnel is down.
- **App detail** (`ChildAppDetailScreen`) — one app's history and its block.
- **Usage panel** (`UsagePanelScreen`, new on 26 December) — the ranges day, week, month,
  year and from-date; the range's total and how many days it was measured over; for a day, a
  horizontal bar per app; for a week, a month or a range, daily columns plus the split by app;
  for a year, twelve monthly columns. The home no longer carries any range control.
- **Permissions** (`ChildPermissionsScreen`) — usage access, the VPN consent, notifications,
  battery exemption, each with the reason.
- **Settings** (`ChildSettingsScreen`).

### 4.4 Self test

`SelfTestScreen` runs 14 checks in order (version, account, database, family, settings
document, VPN consent, usage access, notifications, the tunnel, the tunnel's decision,
collector, markers, pairing, widget), then the per-feature checks. Each row is green, red, or
skipped, with a sentence. The report that can be copied carries the build facts, the tunnel's
decision (active/cutAll/restricted/blocked/excluded/foreground/last computed time/reason/quota/
screen/Wi-Fi/API level), every row, and the general settings card. There is also a guided live
run that measures real bytes across steps the person performs.

---

## 5. The arithmetic

- **`RangeMath`** — `startOf(kind, today, fromDate)` (day, week = last 7 days, month = the
  1st, year = 1 January, from-date clamped to the last 366 days), `bars(start, today, stored)`
  (one bar per calendar day, with `measured` false when no row exists, hard stop at
  `MAX_BARS = 400`), `monthBars(year, today, byMonth)` (twelve bars, future months omitted),
  `measuredDays`, `total`, `quotaShare` (the month's quota spread over the month's days,
  multiplied by the measured days in the window), `warning` (none/high/critical).
- **`RangeTotals`** — one number per day from two tables: the day's own row if it exists,
  otherwise the sum of its per-app rows. The day row wins because it counts bytes the per-app
  table dropped when a day had more than 200 apps. This is what makes a year answerable at
  all, since only the per-app table keeps 366 days.
- **`EnforcementNow.isEnforcing(settings, rules, monthBytes?, now)`** — the same decision the
  tunnel makes, from the same policy, for the two screens that must say whether the filter is
  needed. `rules` is the child's own stops plus the caps the phone actually recorded, and the
  caps count only while the APP_CAP switch is on — a limit that has not run out is not a
  block. An unread month is not a spent month (`monthBytes = null`).
- **The three-hour rule** (`DaySettle`, `isCurrentToday`) — a row for today written more than
  three hours ago is *history*, not this morning's number. Screens show "—" and the words
  «مش متقاس» for it, and the tunnel never builds today's cut from it. This exists because a
  phone that stopped collecting left a number that looked live.
- **Quotas** — a monthly family quota with an action when it is spent (`ALERT` or
  `BLOCK_ALL`); per-app daily caps (`perAppDataLimitsMb`) that the phone enforces once the app
  crosses its own limit, and that expire at the day boundary (`DaySettle`, `DayFloor`).
- **Why an unmeasured day is not a zero** — a zero and "nobody wrote it down" are different
  facts, and the difference is the whole product: bars for unmeasured days are dashed, the
  digits become "—", the count of measured days is stated, and a quota that is off is a
  caption rather than a zero figure.
- Supporting pure modules with tests: `BucketSeam` (the bucket that straddles midnight),
  `MonthCoverage` (which days of a month exist), `LimitMonitor` (when a cap is crossed),
  `LiveBaseline` (the guided run's baseline), `Lockout` (the guessing ladder), `AppLimits`,
  `FilterRule` (when the filter starts by itself), `DateNames` (Arabic day and month names
  from resources, installed at startup, so unit tests read real labels).

---

## 6. Defects found in review, by kind

This is the most useful section for a new reviewer: these are the *shapes* of mistake that
keep appearing. Each item was found by review and fixed.

### 6.1 Compile breaks

- A missing import on an extension (`isCurrentToday`, `ensureActive`, `CutReason`,
  `kotlinx.coroutines.launch`).
- A suspend call inside a block that is not a coroutine (`pinRepository.hasPin()` inside a
  `LifecycleResumeEffect`).
- Two DAO functions with the same name and parameter types, differing only in return type
  (conflicting overloads).
- A nullable result passed where a non-null was expected (`monthBytes: Long?` into a `Long`).
- A version number that was not bumped, so a new build replaced the installed one silently.

### 6.2 A message that does not match the state

The single most common family of defect.

- The self test said «مقدرتش أقرا مستند الجهاز» on a child phone whose document existed and
  simply had no settings yet — a legitimate state reported as a failure.
- The settings card showed defaults as if they were the phone's real settings.
- The child's app screen said «الفلتر مش شغال، فأي حجب بتعمله مش هيتنفذ» on a phone with zero
  blocks, where the tunnel is down *by design*.
- The same warning was shown off Wi-Fi, where no tunnel can exist at all, with a button that
  could not do anything.
- A spent per-app cap was reported with the *blocking* sentence, when the cap is the reason.
- The tunnel row went red on a phone whose only setting was an always-allowed list, which the
  app itself says is not a block.
- The status line said «النت شغال» while the tunnel was cut, because it read a snapshot field
  that was still at its default.

### 6.3 Controls that look live and are not

- A block button on the child's screen that had no handler at all (a stop button was added).
- The child's own "start the filter" button only re-derived; it never asked for the VPN
  consent, so on a phone that had never consented the tap did nothing visible.
- The same button was offered in the parent's *preview* of a child's phone, where nothing may
  be started — and it raised a VPN consent dialog on the parent's own device.
- A retry button whose tap changed nothing on screen (no feedback either way).
- A "forgot the code" button labelled as if it cleared the code, on the one phone where that
  is impossible.

### 6.4 Duplicated rules that drifted apart

- The role check (`isReallyChild` / `isReallyParent`) existed in several places with different
  answers.
- The switch check (`FeatureFlags.isOn` / `quotaOn`) was read in the tunnel but not on the
  screen, so a switched-off area still counted as protection.
- The day floor (`DaySettle`) and the "is this row today's" rule existed in two forms; the
  widget and the child's home called the model's rule on the entity type and got a different
  answer.
- "Is anything being enforced" was computed three ways: the policy in the tunnel, a hand count
  of blocked apps on the child's app list, and a list of apps with limits on the home. They
  disagreed, and the disagreement is what produced the false warnings above. It is now one
  function (`EnforcementNow`).
- The tunnel decision was published only as booleans; the screens re-derived their own version
  of it.

### 6.5 Stale data presented as live

- The settings snapshot was announced to collectors *before* the cache was written, so a
  re-derive read the previous document and kept a block the parent had just lifted. (Fixed by
  writing the cache and announcing it under one lock.)
- The panel showed an old row for today as today's number while the home showed "—" for the
  same phone. (Fixed by applying the same staleness rule to both tables.)
- The per-app list under a "nothing measured" line still had numbers in it.
- A slow answer for a previous range landed under a range that had already replaced it.
- A cancelled load still wrote an empty result, flashing «مفيش حاجة متخزنة».

### 6.6 Crash and lifecycle

- Marker writes in a coroutine without `runCatching` on the path that is supposed to *open*
  the app.
- `!!` on a nullable field in two screens.
- An async lock inside a scope that `onDestroy` cancels, so leaving the app by the back button
  could leave the dashboard unlocked.
- `popUpTo(navController.graph.id) { inclusive = true }`, which pops the start destination and
  can leave the graph with an empty back stack (still the leading suspect for an unresolved
  crash on unlock — see §7).

### 6.7 Ordering, races and cancellation

- Two snapshots arriving together could write the cache in the wrong order.
- A `runCatching` around a DAO call swallows `CancellationException`, so a cancelled load went
  on to write a result.
- The `onPause` lock read a local copy of a flag that could be a resume behind.

### 6.8 Authority and honesty of the diagnostics

- The tunnel decision line mixed two moments: the stop copy kept `cutAll/blocked` from the plan
  it had just torn down, so it read "stopped, 2 blocked".
- `+STOP` accumulated into `+STOP+STOP` and could be stuck onto an old reason.
- A tunnel closed by the service itself (idle block, `onDestroy`, failed establish) was not
  recorded at all, so the line said "active" over a closed tunnel.
- Derives that returned UNKNOWN (`+NO_SESSION`, `+NO_SETTINGS`) published nothing, so the last
  decision looked like the last thing that happened.

---

## 7. Open problems

1. **The app closes when the parent types his code and taps «فتح».** Not reproduced here; no
   crash log is written by the app. Ranked candidates: the empty-back-stack
   `popUpTo(graph.id) { inclusive = true }` in the nav host; an exception from the marker
   writes on the success path (now wrapped); two lock layers overlapping. The one question that
   splits them: does it also close on a *wrong* code?
2. **"The VPN does not stop after I lift a block"** (customer report). The code path is
   correct on inspection — the child's lift writes the reduced set, re-derives, and
   `!plan.active` stops the tunnel — so the cause is still unknown. The published decision
   line exists to answer it from the phone; a self-test report from the customer has not
   arrived yet.
3. **Android 17 on the test phone** (SDK 37) against `targetSdk 34`. Foreground-service and
   VPN lifecycle rules changed; part of the "tunnel stays up" or "app closes" behaviour may be
   the platform, not the code.
4. **The child build is often tested in a second space on the parent's own phone**, not on a
   real child phone. Success there is not proof of the real environment.
5. **Year data is partly derived.** Day totals exist for 31 days; the year is summed from
   per-app rows (366 days, 200 apps per day). A day with more than 200 apps using data would
   under-count by the tail.
6. **Child APK updates need Firebase's paid plan** for Storage egress; not enabled.
7. **No crash logging.** A release build that crashes leaves nothing behind, which is why the
   self-test report carries so much state.

---

## 8. Questions for the reviewer

1. Is `VpnPlan.active = cutAll || restricted || blocked.isNotEmpty()` the right rule, or should
   foreground-only keep a tunnel up even when nothing is blocked?
2. The app password is an overlay above the navigation graph (so the graph stays alive under
   it). Is that the right shape, or should it be a navigation destination with the graph
   paused?
3. Is a single published "last decision" enough for field diagnosis, or does the app need a
   small rolling log of decisions (say the last 20) in the report?
4. Should the year range read Firestore history as a fallback, or stay strictly local?
5. Is three hours the right staleness threshold for "today's number"?
6. Is an optional parent code defensible when the family's recovery depends on the linked
   email? What happens on a phone with no code, no email and a reinstall?
7. The child's block list, the parent's block list and the spent-cap list are three sets that
   all become `blocked`. Should they be one set with an owner tag?

---

## 9. Building and testing

```bash
# flavours
./gradlew :app:assembleParentDebug
./gradlew :app:assembleChildRelease

# the two checks that catch the most breakage
./gradlew :app:compileDebugKotlin
./gradlew :app:compileDebugUnitTestKotlin

# unit tests
./gradlew :app:testDebugUnitTest
```

- Two flavors, one dimension: `parent` (`com.tarek.tekanet`, label «تكا نت») and `child`
  (`com.tarek.tekanet.child`, label «تكا نت - الطفل»). Each declares the other's package as
  `SIBLING_PACKAGE` so the update publisher knows which package an APK may be.
- `isMinifyEnabled = false` in both build types, deliberately: no shrinker between the code
  and the phone while the account-removal and email cards were being verified.
- Signing keys live in the repository's secrets; the GitHub workflow builds, signs and
  publishes both APKs as release assets.
- `versionCode`/`versionName` are bumped for every delivered cut (0.9.x). The delivery rule
  the user set: **three clean review rounds and a green build before an APK goes to him.**
- 19 unit test files, all pure JVM: `domain/` (AppLimits, BucketSeam, DayFloor, DaySettle,
  FilterRule, Format, LimitMonitor, LiveBaseline, Lockout, MonthCoverage, RangeBars, RangeMath,
  RangePanel, SummaryPeriod), `gate/GateDestinationTest`, `service/vpn/` (VpnPolicyTest,
  VpnStopTest, EnforcementNowTest), `data/SettingsWriteTest`.
- Static checks used while working on the tree (they caught real breakage):
  brace/paren balance over every `.kt` file with strings and comments stripped; every
  `R.string.*` / `R.plurals.*` reference resolved against `strings.xml`; unused-string sweep;
  and an import/scope checker that flags a kotlinx symbol used without its import and a
  `suspend` call inside a `LifecycleResumeEffect` block.

### Release history in brief

`0.9.55` → `0.9.87` over 20–26 December 2026, delivered as zips and CI builds. The 0.9.76 and
0.9.77 cuts added the self-test's tunnel decision line and the three-state settings read;
0.9.78–0.9.87 added the usage panel, made the parent code optional, unified "is anything being
enforced" on the policy, and closed a long list of review findings. The 0.9.87 source is the
current state of this document.
