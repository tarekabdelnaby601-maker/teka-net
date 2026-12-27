# Teka net (تكا نت) — Complete Visual & Feature Upgrade Handoff for Android (APK Build)

> **Purpose of this file**: Give this file directly to Claude along with the Android repository (`tarekabdelnaby601-maker/teka-net`, baseline `v0.9.129` / `versionCode 1029`). It documents **every visual upgrade, custom component, interactive chart, screen layout, calculation formula, Arabic copy rule, bug fix, and strict product constraint** completed in the React prototype so Claude can implement them cleanly in **Kotlin + Jetpack Compose + Material 3**, verify, and build the APK.

---

## 0. Mandatory Product Rules (DO NOT VIOLATE)

1. **Language & Direction**: Strictly **Egyptian Arabic RTL** (`LayoutDirection.Rtl`). Bundle local **`Cairo`** font (`regular` 400, `semibold` 600, `bold` 700/800) with OFL license.
2. **Terminology**: **NEVER** use `الأب` / `father` / `والد` anywhere in UI text. Always say **`الجهاز الرئيسي`** (and **`جهاز مربوط`** / **`جهاز الطفل`** only where matching preview context).
3. **Units**: Base-1000 decimal units everywhere (`1 KB = 1,000 B`, `1 MB = 1,000,000 B`, `1 GB = 1,000,000,000 B`). Arabic unit labels: `بايت`, `كيلو`, `ميجا`, `جيجا`, `تيرا`. Isolate numbers/units with LTR/tabular formatting (`tnum`).
4. **Unmeasured Days != Zero**: Never plot or compute missing days as `0`. Always render **`—`** / **`مش متقاس`** with **dashed outlines / dashed baselines**.
5. **Freshness Rule**: Today's reading is stale if `now - updatedAt > 3 hours` (`STALE_AFTER_MILLIS = 3 * 60 * 60 * 1000`).
6. **Wi-Fi Only**: Do not track/limit mobile data.
7. **NO Forbidden Features**:
   - NO speed limiting / throttling
   - NO ad blocking
   - NO time-based rules / schedules
   - NO location tracking
   - NO single global toggle for all devices on Home (keep per-device toggles + explicit separate controls where already present in Android)
   - NO custom avatar photos or custom color pickers per child (keep deterministic accent/initial badges)
8. **Two Separate Locks (Independent)**:
   - Optional **كود التحكم** (Parent Control Code, 4–6 digit PIN)
   - Optional **باسورد فتح التطبيق** (App Lock Password + optional biometric)
   - Lockout ladder: failures 1–2 wait `0s`, then doubling `5s, 10s, 20s, 40s, 60s`; lockout after 5 attempts doubles `30s -> 60s -> 120s -> 240s -> 480s`.
9. **Security Reminder**: Never hardcode secrets or commit private credentials. If `app/google-services.json` exists in git history, keep the repo **private**.
10. **What-If Simulator Disclaimer**: Display-only projection; explicitly state `حساب تقديري للعرض فقط بدون أي تقييد سرعة.`

---

## 1. Visual Design System & Tokens

Implement light and dark palettes as custom Compose theme tokens (`TekaColors`), honoring system/user theme switch persisted in DataStore/SharedPreferences.

### Light Palette
| Token | Hex | Usage |
|---|---|---|
| `base` | `#F3F5F9` | Screen background |
| `raised` | `#FFFFFF` | Cards, panels |
| `raisedHigh` | `#FFFFFF` | Elevated sheets/modals |
| `sunken` | `#E6E9F0` | Sub-containers, inactive pills, tracks |
| `hairline` | `#DDE1E8` | 1dp subtle card/list dividers |
| `textPrimary` | `#111A2E` | Headings, primary values |
| `textSecondary` | `#566078` | Descriptions, secondary values |
| `textTertiary` | `#6B748A` | Captions, hints, unmeasured labels |
| `accent` | `#0E5F52` | Primary brand teal-green |
| `onAccent` | `#FFFFFF` | Text/icon on `accent` |
| `accentAlt` | `#1546B0` | Secondary brand blue (comparisons, updates radar, extra quota) |
| `positive` | `#12663F` | Online, safe pace, allowed |
| `warning` | `#8A4B00` | Approaching limit (75–89% / 80–99%), spike alerts |
| `danger` | `#A3201D` | Over limit / blocked / cut / failed checks |
| `tileData` | `#1546B0` | Icon tile tint |
| `tilePackage` | `#0A463C` | Icon tile tint |
| `tileDevices` | `#2F5BB8` | Icon tile tint |
| `tileAlerts` | `#8A4B00` | Icon tile tint |
| `tileChart` | `#12663F` | Icon tile tint |
| `tileTools` | `#44506B` | Icon tile tint |
| `tileLock` | `#A3201D` | Icon tile tint |
| `track` | `#E6E9F0` | Progress/ring track |

### Dark Palette
| Token | Hex |
|---|---|
| `base` | `#0F1417` |
| `raised` | `#192024` |
| `raisedHigh` | `#212A2F` |
| `sunken` | `#273136` |
| `hairline` | `#2E393F` |
| `textPrimary` | `#E8EEF0` |
| `textSecondary` | `#B4C0C6` |
| `textTertiary` | `#8C9AA2` |
| `accent` | `#5CCBB0` |
| `onAccent` | `#00201A` |
| `accentAlt` | `#8FB0FF` |
| `positive` | `#2E9B68` |
| `warning` | `#F0A855` |
| `danger` | `#E0605C` |
| `track` | `#273136` |

### Flagship Hero Gradient Surfaces (`24dp` corner radius)
All major hero cards use a layered **radial glow + diagonal linear gradient + subtle white dot-matrix texture overlay** masked toward the top-start corner (`alpha ~0.14`, spacing `18dp`, dot radius `1dp`):
- **`heroCalm`** (healthy / <75–80%): linear `#0E5F52 -> #115284 (55%) -> #1546B0`, top-right radial glow `rgba(92,203,176,0.28)`, bottom-left radial glow `rgba(21,70,176,0.50)`.
- **`heroWarning`** (75–89% / 80–99% / minor issues): linear `#8A4B00 -> #B45F06`, top-right radial glow `rgba(255,200,112,0.24)`.
- **`heroDanger`** (≥90–100% / cut / failed checks): linear `#A3201D -> #6E1210`, top-right radial glow `rgba(255,130,125,0.22)`.

### Elevation, Motion & Chrome
- **Cards (`Panel`)**: `18dp` radius, `1dp` hairline border (`85%` alpha), soft ambient elevation shadow in light mode; subtle top inner highlight (`white 4%`) in dark mode.
- **Floating Bottom Bar (`glassBar`)**: Rounded pill (`28dp` radius), semi-transparent raised surface with subtle blur/border, raised center FAB button (`56dp` circle, `-24dp` top offset, `#0E5F52 -> #1546B0` gradient, subtle glow ring when active).
- **Sticky Top Bar (`ScreenScaffold`)**:
  - Back arrow on the right (RTL) on sub-screens; optional `BrandMark` (28–30dp rounded-square `#0E5F52 -> #1546B0` with geometric two-arc Wi-Fi waves + white dot).
  - Help `?` toggle button if screen has a subtitle (expands subtle info card below header).
  - **Refresh button** with `animate-spin` rotation (~620ms feedback).
  - **Theme toggle button (Sun / Moon)** next to Refresh on **every** screen for instant light/dark switching.
- **Press feedback**: Slight scale down (`0.985f`) + subtle alpha dim on press (`140ms`).
- **Online indicator dot**: `14dp` green dot with `2dp` card-colored ring and gentle pulsing halo (`2.2s` infinite).
- **Respect reduced motion**: Check `ValueAnimator.areAnimatorsEnabled()` / accessibility settings.

---

## 2. Reusable Compose Components

### Core UI (`ui/components/TekaUi.kt`)
1. **`BrandMark(size)`**: Geometric Wi-Fi shield emblem (outer white arc, inner `#5CCBB0` arc, white center dot on `#0E5F52 -> #1546B0` rounded square `9dp`).
2. **`AppAvatar(initials, color, size)`**: Glossy rounded-square (`12dp`) with vertical 3-stop gradient (`lighten(color, 15%) -> color -> darken(color, 22%)`), inner top highlight, and colored soft shadow.
3. **`ProgressBar(fraction, color, trackColor, height, extraFraction, extraColor)`**: Rounded pill track. Supports **`extraFraction`** (`accentAlt` at `30%` alpha) behind the fill bar to visualize **temporary monthly/daily quota boosts** (`quotaExtraMb` / `dailyExtraMb`).
4. **`StatePill(text, tone)`**: Capsule pill for `allowed`, `blocked`, `limit`, `warning`, `neutral`.
5. **`ChildCard(...)`**: Device row card with glossy avatar, pulsing online status dot, status pill, today usage, optional detail line, and per-device Wi-Fi cut/restore button (green `Wifi` vs red `WifiOff`).
6. **`EmptyPanel(icon, title, body, action)`**: Double concentric soft teal rings wrapping centered icon, bold title, concise helper copy, optional CTA.
7. **`NumberStepper(value, onChange, step, min, max, label)`**: `−` / editable numeric field / `+` (`44dp` min touch target).
8. **`SwitchRow(title, subtitle, checked, onChange)`**: Custom animated pill switch (`50×28dp`, knob `22dp`).
9. **`ConfirmModal`**: Centered rounded dialog (`20dp`) with dimmed backdrop.

### Interactive Charts (`ui/components/TekaCharts.kt`)
Build all 6 with Compose `Canvas` + pointer tap/drag interaction:

1. **`RingGauge(progress, size, strokeWidth, trackColor, progressColor, content)`**
   - Circular progress arc starting at `-90°` with `StrokeCap.Round`, animated sweep (`700ms` ease-out), subtle white glow.
   - Default on hero cards: white progress over `white 22%` track.
2. **`MiniSparkBars(bars, height, interactive)`**
   - Embedded 7-day sparkline inside hero cards.
   - Tapping/dragging a bar highlights it in solid white with glow and updates top row label (`<fullDate>` and `<formatSize>` or `مش متقاس`).
   - **Unmeasured days**: dashed horizontal white baseline (`white 50%`, `2dp` height) — never zero!
   - Weekday short labels underneath; today & selected day bold white.
3. **`CategoryDonut(slices, size, strokeWidth)`**
   - Interactive donut chart for categories: `فيديو`, `سوشيال`, `ألعاب`, `تعليم`, `تاني`.
   - Gap (`3dp`) between segments when `nonZero.size > 1`; `StrokeCap.Round`.
   - Tapping a slice OR legend row expands the slice (`+4dp`), dims others (`0.35f`), and updates center readout (label, `%`, formatted size).
4. **`UsageBarChart(bars, height, color, showLegend)`**
   - Top info strip: shows selected bar date + value (`مش متقاس` if unmeasured), otherwise prompt `اضغط على أي عمود لعرض التفاصيل` + `المتوسط <value>`.
   - Horizontal dashed average line (`accentAlt 55%`).
   - Gradient vertical bars (`color -> darkened color`); selected bar highlights with `accentAlt` gradient.
   - Unmeasured days render as dashed baseline.
   - Legend: `واي فاي`, `المتوسط`, `مش متقاس`.
5. **`MonthHeatmap(days, year, monthIndex)`**
   - 7-column calendar grid (`ح`, `ن`, `ث`, `ر`, `خ`, `ج`, `س`).
   - Intensity scale relative to month's max day: `<25%` (`accent 18%`), `25–54%` (`accent 38%`), `55–81%` (`accent 68%`), `≥82%` (`accent 100%`).
   - Future days muted; **unmeasured past/today days have dashed `hairline` border**; today has subtle `accentAlt` ring.
   - Tapping any day shows detail card below with:
     - Date + formatted size (or `مش متقاس` with explanation `مفيش قياس اتسجل لليوم ده، عشان كده مش محسوب كصفر.`).
     - **Smart Spike / Calm Badge** when `|diffPct| >= 18%` vs monthly average:
       - Higher: `يوم عالي — أعلى من متوسط الشهر بـ X% (بقيادة <topApp>)`
       - Lower: `يوم هادي — أقل من متوسط الشهر بـ X%`
     - Optional `الأكتر سحباً: <topDevice>` and `أعلى تطبيق: <topApp>`.
   - Footer legend: `أقل` → 4 intensity swatches → `أكثر`, dashed swatch `مش متقاس`, count `متقاس N يوم`.
6. **`MonthCompareChart(points, currentLabel, prevLabel, height)`**
   - Horizontally scrollable side-by-side paired daily bars (day 1..31): previous month (`accentAlt 55%`) vs current month (`accent`).
   - Unmeasured days for either month render as individual dashed baselines (preserving independence).
   - Tap any day to show exact readout + delta percentage pill (`+X%` warning / `-X%` positive).

---

## 3. Screen-by-Screen Specification

### A. Global Persistent Child Preview Banner (in Root Scaffold / NavHost)
Whenever `role == parent && previewChild == true`:
- Show a **sticky top bar** in `accent` background with `onAccent` text across **every single child preview screen** (not only child home!):
  - Right (RTL start): `Eye` icon + `معاينة: <selectedDevice.displayName>`
  - Left (RTL end): pill button `رجوع للجهاز الرئيسي` with `ArrowRight` icon. Clicking exits preview mode and resets child navigation stack to home.

### B. `ControlCodeDialog` (Entering / Exiting Preview Mode)
- Accepts optional `devices` list (`deviceId`, `displayName`, `online`).
- When `entering == true && devices.size > 1`: render a **2-column selectable device picker grid** showing online status dot + device name. Selected device highlighted in `accent` fill.
- If `hasPin == true`: show numeric password input (4–6 digits) verified against stored salted SHA-256 hash; show `الكود مش صح.` on error.
- Confirm button calls `onConfirm(selectedDeviceId)` so preview opens directly on the chosen child device.
- **Critical Bug Fix (from React audit)**: Keep `ControlCodeDialog` mounted at the **root** of `ParentHomeScreen`, NOT nested inside a single tab conditional (`settings`), so the Home tab's `معاينة طفل` quick action works properly!

### C. `ParentHomeScreen` (5-Tab Control Center)
Tabs: `family`, `health`, `home` (center elevated FAB), `alerts`, `settings` (More).

1. **`home` Tab**:
   - **Flagship Hero Card** (`heroCalm`/`heroWarning`/`heroDanger` depending on `usageFraction >= 1` / `>= 0.8`), tappable to open `PackageScreen`:
     - `RingGauge` with monthly used size / quota %.
     - Right/side summary: family name, status label, measured days count, package total.
     - Embedded interactive 7-day **`MiniSparkBars`**.
   - **4-Column Quick Actions Row**:
     - `التقارير` (`BarChart3` → Reports hub)
     - `الباقة` (`Package` → Package screen)
     - `كود ربط` (`KeyRound` → Pairing screen)
     - `معاينة طفل` (`SwitchCamera` → opens `ControlCodeDialog` with device picker)
   - Warning banner if `needsAttentionCount > 0` with shortcut link to `health` tab.
   - **2×2 Live Devices Strip**: compact live tiles showing online pulsing dot, device name, today's usage (`—` if stale/unmeasured), quick cut status; tap opens `DeviceDetailScreen`.
   - **Category Breakdown Card**: interactive **`CategoryDonut`** aggregating measured Wi-Fi usage across apps.
2. **`family` Tab**:
   - List of `ChildCard`s with pulsing online indicator, per-device cut/restore button, and quota `ProgressBar` supporting **`extraFraction`** for temporary quota boosts.
   - Add device / pairing button.
3. **`health` Tab**:
   - **Health Score Hero Card** (`RingGauge` showing % of passed checks across permissions + online status across watched devices; `heroCalm` ≥85%, `heroWarning` 60–84%, `heroDanger` <60%).
   - **ملخص آخر 24 ساعة** (3-column summary strip):
     - `متصل الآن`: `onlineCount / totalCount` (`positive`)
     - `موقوف ذاتياً`: sum of `childBlockedApps.size` (`warning`)
     - `سحب اليوم`: sum of fresh today Wi-Fi bytes, or `—` if none fresh (`accent`)
   - Per-device health checklist rows showing `سليم` / `تحذير` / `واقع`.
4. **`alerts` Tab**:
   - Filter chips: `الكل` (`all`), `عاجل` (`urgent`), `الباقة` (`quota`).
   - Clearable alert cards using exact Egyptian Arabic `describeAlert()` strings.
5. **`settings` (More) Tab**:
   - Links to Settings, Control Code, Reports, Package, Pairing, Self Test, Update, Preview Child (`ControlCodeDialog`).

### D. `PackageScreen`
1. **Flagship Hero Budget Card**: `RingGauge` with monthly %, hero tone switches at `75%` (`warning`) and `90%` (`danger`), shows consumed, remaining, total package (`base-1000`), and renewal countdown.
2. **Daily Safe Budget Calculator**:
   - Remaining days until renewal (or end of month).
   - Safe daily allowance (`remaining / daysRemaining`).
   - Visual comparison bars: `المسموح يومياً عشان تكفي` vs `متوسط السحب الفعلي (آخر N أيام)` (dashed empty bar + `مش متقاس` if unmeasured).
3. **Interactive What-If Quota Saver Simulator (`محاكي: لو خفّفنا شوية`)**:
   - Display-only disclaimer: `حساب تقديري للعرض فقط بدون أي تقييد سرعة.`
   - Category chips: `فيديو`, `سوشيال`, `ألعاب`, `الكل`.
   - Slider `0%` to `50%` (step `5%`).
   - Formula from last 7 measured distinct days (`distinctDays`):
     ```
     dailyTotal = totalWeekBytes / distinctDays
     targetDaily = if (target == all) dailyTotal else categoryBytes[target] / distinctDays
     savedPerDay = targetDaily * (cutPct / 100.0)
     newDaily = max(1.0, dailyTotal - savedPerDay)
     basisRemaining = remainingRouterBytes ?: remainingPackageBytes
     extraDays = max(0.0, (basisRemaining / newDaily) - (basisRemaining / dailyTotal))
     savedInRemaining = savedPerDay * daysRemaining
     ```
   - 2 result tiles: `توفير في باقي الشهر` and `أيام زيادة تقريباً (+X)`.
4. **Calendar `MonthHeatmap`**: family-wide daily intensity with spike insights & dashed unmeasured days.
5. **Router Balance Card**: manual remaining GB & renewal day input (optional helper).
6. **Device Breakdown List**: each device with share badge (`X%`), monthly bytes, `ProgressBar` with **`extraFraction`** highlighting temporary monthly boost (`quotaExtraMb` when `quotaExtraMonth == currentMonth`).

### E. `ReportsHubScreen`
1. **Weekly Report Tab**:
   - **Flagship Weekly Hero** (`heroCalm`) with total Wi-Fi, diff vs previous week, measured days.
   - **Full-Width Gradient CTA**: Opens **4-Slide Fullscreen Interactive Weekly Story Cards Modal** (story progress indicators at top, prev/next/close buttons):
     - Slide 0: `إجمالي الواي فاي` + % diff vs last week (`—` if unmeasured).
     - Slide 1: `أكتر يوم سحباً` (peak day size + Arabic date).
     - Slide 2: `نجم الاستهلاك` (top app avatar initials, name, total, % share of week).
     - Slide 3: `توزيع الفئات` (animated white bar breakdown per category).
   - **Action Row (2 columns)**:
     - `حفظ صورة للمشاركة`: Renders high-DPI **`1080px` wide PNG** using Android `Canvas` + `Bitmap` (share via `FileProvider` / `Intent.ACTION_SEND`):
       - Light `#F3F5F9` background, rounded hero header (`#0E5F52 -> #115284 -> #1546B0`) with radial glow and geometric brand mark.
       - White rounded cards (`24px` radius) with soft shadow & `#E6E9F0` border for: **مقارنة الأجهزة**, **stacked category color bar**, and **top apps list**.
     - `طباعة / حفظ PDF`: Triggers Android `PrintManager` / PDF export.
   - **WhatsApp Copy Templates (`قوالب جاهزة للواتساب`)**:
     - Segmented selector: **`مختصر`** (`short`), **`مفصّل`** (`full`), **`تذكير`** (`reminder`).
     - Live preview box + `نسخ الرسالة` button with copied confirmation.
   - **Background Updates Radar (`رادار تحديثات الخلفية`)**:
     - Sums weekly Wi-Fi bytes for system/store/backup packages (`UPDATE_PACKAGES`):
       - `com.android.vending`
       - `com.google.android.apps.photos`
       - `com.google.android.apps.docs`
       - `com.miui.cloudbackup`
     - Shows total bytes, `%` of weekly total, and horizontal bar per update package.
   - Category stacked bar + device comparison list.
2. **Summary Tab**:
   - Interactive **`MonthCompareChart`** (current month vs previous month daily comparison preserving unmeasured days).
   - Expandable **Device-to-Device Comparison (`قارن بين جهازين`)** panel.
3. **Average Speed Tab**:
   - Flagship hero card (`heroCalm`) summarizing average speed cleanly.

### F. `DeviceDetailScreen` & Sub-Screens
1. **Device Hero Card** (`heroCalm`/`heroWarning`/`heroDanger`): device info, online pulse, cut state, today bytes, embedded 7-day **`MiniSparkBars`**.
2. **Smart Habit Insight Card (`قراءة سريعة لعادة الجهاز`)**:
   - Compares fresh today usage against average of previous measured days (`prevAvgBytes`).
   - Shows status pill: `أعلى بـ X%` (`warning`), `أهدى بـ X%` (`allowed`), or `معتاد` (`neutral`), naming today's top app.
   - Handles missing today reading (`مش متقاس`) or insufficient history gracefully.
3. **Quick Action Row**: `كل التطبيقات`, `الإحصائيات`, plus full-width **`معاينة شاشة [اسم الجهاز]`** button launching preview directly on that `deviceId`.
4. **Today's Top 5 Apps**: each app shows `AppAvatar`, label, bytes, `%` of today's total, and relative share bar.
5. **`DeviceAppsScreen`**: live app count badges (total / blocked / limited) + per-app daily usage progress bar against per-app limit.
6. **`DeviceStatsScreen`**: hero card with `RingGauge` + per-device **`MonthHeatmap`**.
7. **`AppDetailScreen`**: branded app gradient hero (`radial glow + linear gradient from app brandColor -> #111A2E`), average & peak day stats, per-app block toggle, whitelist toggle, daily MB limit stepper.

### G. `ChildScreens` (Shown to Child & in Preview Mode)
1. **`ChildHomeScreen`**: dynamic tone hero card with `RingGauge` (progress against daily/monthly reference quota, or `0` if today isn't fresh) + embedded interactive 7-day **`MiniSparkBars`**.
2. **`UsagePanelScreen`**: hero card + interactive **`MonthHeatmap`**.
3. **`ChildAppDetailScreen`**: branded app gradient hero matching parent app detail.
4. **`ChildPermissionsScreen`**: readiness `RingGauge` hero (`heroCalm` all granted, `heroWarning` ≥3 granted, `heroDanger` <3 granted).
5. **`ChildAppsScreen`** & **`ChildSettingsScreen`**: self-pause toggles (`childBlockedApps`) and self-test shortcut.

### H. Onboarding, Locks, Settings & Self-Test
- **`JoinFamilyScreen` / `CreateFamilyScreen` / `PairingScreen`**: `heroCalm` header cards with `BrandMark`; 8-digit pairing code (10-minute TTL, grouped `XXXX XXXX`) + QR display.
- **`ParentLockScreen` & `AppLockOverlay`**: centered `heroCalm` lock card with distinct copy explaining **كود التحكم** vs **باسورد فتح التطبيق**, enforcing doubling lockout ladder.
- **`SettingsScreen`**: **Security Overview Hero** (`heroCalm`) showing `X / 3` active pill and 3 independent status tiles: `الإيميل`, `كود التحكم`, `قفل التطبيق` (`مفعّل` / `اختياري`). Note explicitly that the two locks are completely separate.
- **`UpdateScreen`**: flagship version hero card showing current version vs published release.
- **`SelfTestScreen`**: hero card with `RingGauge` summarizing pass/warn/fail counts (`heroDanger` if any fail, `heroWarning` if >3 warnings, `heroCalm` otherwise).

---

## 4. Core Domain Formulas Reference (Must Match Android)

- **Base-1000 Formatting (`formatSize`)**:
  - `< 1000` → `N بايت`
  - Divide by `1000` while `round(value * 10) / 10 >= 999.5`
  - Display 0 decimals if `>= 100`, otherwise 1 decimal.
- **Temporary Quota Boost (`DailyQuota`)**:
  - `monthExtraMb`: active only if `quotaExtraMonth == currentMonthKey` (`yyyy-MM`).
  - `dayExtraMb`: active only if `dailyExtraDay == currentDateKey` (`yyyy-MM-dd`).
  - `allowanceBytes = daily * 1e6 + carried + dayExtraMb * 1e6` where `carried = max(0, daily - yesterdayBytes)` if `wifiCarryOver` is on.
- **VPN Decision Engine (`evaluateVpnPolicy`)**:
  - `blocked = union(parentBlockedIfEnabled, childBlocked)`
  - `whitelisted = whitelistIfEnabled.filterNot { it in blocked }`
  - `cutAll = manualCut || (restricted && allowed.isEmpty())`
  - `reason` priority: `parent` (manual) > `quota` > `rules` > `none`.
- **Renewal Cycle (`renewalDays`)**: clamp target day to target month's max day (`28..31`).

---

## 5. Verification Checklist for Claude Before Generating APK

1. Verify `Cairo` TTF fonts are in `res/font/` and bound to Typography with `fontFeatureSettings = "tnum"` on numeric displays.
2. Verify RTL mirroring globally (`android:supportsRtl="true"`) and bidi isolation on numbers/units/percentages.
3. Search entire project strings for `الأب` or `father` — confirm **0 hits** (replace any with `الجهاز الرئيسي`).
4. Confirm unmeasured days render dashed outlines / `—` / `مش متقاس` across `MiniSparkBars`, `UsageBarChart`, `MonthHeatmap`, and `MonthCompareChart`.
5. Confirm **both** preview entry points work (`Home` quick action opening `ControlCodeDialog` with device picker, and `DeviceDetailScreen` direct button) and the **persistent top preview exit banner** stays visible across all child preview destinations.
6. Confirm theme toggle (Sun/Moon) works smoothly in top bar across all screens and persists across restarts.
7. Confirm PNG share card exports cleanly at `1080px` width in Arabic RTL using `Cairo` typeface + `FileProvider`, and PDF/Print flow launches cleanly.
8. Confirm zero forbidden features exist (no speed limiting, no ad blocking, no time rules, no location tracking, no custom child avatar photos/colors).
9. Run `./gradlew testDebugUnitTest assembleDebug` (or signed release if keystore is provided) and verify clean build + output APK path.