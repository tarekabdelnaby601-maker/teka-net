import {
  AlertKind,
  AppCategory,
  AppUsage,
  CutReason,
  DeviceAlert,
  DeviceSettings,
  FeatureId,
  UsageDay,
  BYTES_PER_MB,
  MAX_BARS,
  RANGE_DAYS,
  STALE_AFTER_MILLIS,
} from '../types/models';

export const ARABIC_DAYS = ['الأحد', 'الاثنين', 'الثلاثاء', 'الأربعاء', 'الخميس', 'الجمعة', 'السبت'];
export const ARABIC_MONTHS = [
  'يناير',
  'فبراير',
  'مارس',
  'أبريل',
  'مايو',
  'يونيو',
  'يوليو',
  'أغسطس',
  'سبتمبر',
  'أكتوبر',
  'نوفمبر',
  'ديسمبر',
];

/** Exact base-1000 Arabic size formatting matching Android Analytics.kt */
export function formatSize(bytes: number): string {
  const safe = Math.max(0, Math.floor(bytes));
  const units = ['بايت', 'كيلو', 'ميجا', 'جيجا', 'تيرا'];
  if (safe < 1000) return `${safe} ${units[0]}`;
  let value = safe;
  let index = 0;
  while (index < units.length - 1 && Math.round(value * 10) / 10 >= 999.5) {
    value /= 1000;
    index++;
  }
  const oneDp = Math.round(value * 10) / 10;
  const rounded = oneDp >= 100 ? String(Math.round(oneDp)) : oneDp.toFixed(1);
  return `${rounded} ${units[index]}`;
}

export function splitSize(bytes: number): { value: string; unit: string } {
  const str = formatSize(bytes);
  const idx = str.indexOf(' ');
  return idx > -1 ? { value: str.slice(0, idx), unit: str.slice(idx + 1) } : { value: str, unit: '' };
}

export function formatSpeedMbps(bytesPerSecond: number): string {
  const mb = bytesPerSecond / BYTES_PER_MB;
  return mb >= 10 ? mb.toFixed(0) : mb.toFixed(1);
}

export function formatCountdown(remainingMillis: number): string {
  const safe = Math.max(0, remainingMillis);
  const totalSeconds = Math.floor(safe / 1000);
  const mins = Math.floor(totalSeconds / 60);
  const secs = totalSeconds % 60;
  return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
}

export function groupPairingCode(code: string): string {
  if (code.length === 8) return `${code.slice(0, 4)} ${code.slice(4)}`;
  return code;
}

export function formatRelative(lastSeenMillis: number, nowMillis = Date.now()): string {
  if (!lastSeenMillis) return 'لسه ما اتصلش';
  const diff = Math.max(0, nowMillis - lastSeenMillis);
  if (diff < 60_000) return 'دلوقتي';
  if (diff < 3_600_000) {
    const m = Math.floor(diff / 60_000);
    if (m === 1) return 'من دقيقة';
    if (m === 2) return 'من دقيقتين';
    if (m <= 10) return `من ${m} دقايق`;
    return `من ${m} دقيقة`;
  }
  if (diff < 86_400_000) {
    const h = Math.floor(diff / 3_600_000);
    if (h === 1) return 'من ساعة';
    if (h === 2) return 'من ساعتين';
    if (h <= 10) return `من ${h} ساعات`;
    return `من ${h} ساعة`;
  }
  const d = Math.floor(diff / 86_400_000);
  if (d === 1) return 'من يوم';
  if (d === 2) return 'من يومين';
  if (d <= 10) return `من ${d} أيام`;
  return `من ${d} يوم`;
}

export function pluralMeasuredDays(n: number): string {
  if (n === 0) return 'مفيش يوم متقاس';
  if (n === 1) return 'متقاس من يوم واحد';
  if (n === 2) return 'متقاس من يومين';
  if (n <= 10) return `متقاس من ${n} أيام`;
  return `متقاس من ${n} يوم`;
}

export function pluralMissingDays(n: number): string {
  if (n === 0) return 'مفيش أيام ناقصة';
  if (n === 1) return 'ناقص يوم واحد';
  if (n === 2) return 'ناقص يومين';
  if (n <= 10) return `ناقص ${n} أيام`;
  return `ناقص ${n} يوم`;
}

export function pluralBlockedApps(n: number): string {
  if (n === 0) return 'مفيش تطبيقات مقفولة';
  if (n === 1) return 'تطبيق واحد مقفول';
  if (n === 2) return 'تطبيقين مقفولين';
  if (n <= 10) return `${n} تطبيقات مقفولة`;
  return `${n} تطبيق مقفول`;
}

export function pluralMinutes(s: number): string {
  const m = Math.round(s / 60);
  if (m < 1) return `${s} ثانية`;
  if (m === 1) return 'دقيقة';
  if (m === 2) return 'دقيقتين';
  return `${m} دقيقة`;
}

export function dateKey(d: Date = new Date()): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

export function monthKey(d: Date = new Date()): string {
  return dateKey(d).slice(0, 7);
}

export function parseDateKey(key: string): Date | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(key);
  if (!m) return null;
  const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]));
  return Number.isNaN(d.getTime()) ? null : d;
}

export function addDays(d: Date, days: number): Date {
  const copy = new Date(d.getFullYear(), d.getMonth(), d.getDate());
  copy.setDate(copy.getDate() + days);
  return copy;
}

export function daysAgoKey(days: number, today: Date = new Date()): string {
  return dateKey(addDays(today, -days));
}

export function shortDateLabel(key: string): string {
  const d = parseDateKey(key);
  if (!d) return key;
  return `${ARABIC_DAYS[d.getDay()]} ${d.getDate()}`;
}

export function dayMonthLabel(key: string): string {
  const d = parseDateKey(key);
  if (!d) return key;
  return `${ARABIC_DAYS[d.getDay()]} ${d.getDate()} ${ARABIC_MONTHS[d.getMonth()]}`;
}

export function monthLabelFromKey(key: string): string {
  const m = Number(key.slice(5, 7));
  if (!m || m < 1 || m > 12) return key;
  return ARABIC_MONTHS[m - 1];
}

export function dayOfMonthLabel(key: string): string {
  const p = key.split('-');
  return p[2] ? String(Number(p[2])) : key;
}

export function formatTimeClock(ts: number): string {
  const d = new Date(ts);
  const h24 = d.getHours();
  const h = h24 % 12 || 12;
  const m = String(d.getMinutes()).padStart(2, '0');
  const suffix = h24 >= 12 ? 'م' : 'ص';
  return `${d.getDate()}/${d.getMonth() + 1} ${h}:${m} ${suffix}`;
}

/** Three-hour staleness rule from Usage.kt */
export function isCurrentToday(day: UsageDay | null | undefined, nowMillis = Date.now()): boolean {
  if (!day) return false;
  if (day.date !== dateKey(new Date(nowMillis))) return false;
  if (day.updatedAt <= 0) return true;
  return nowMillis - day.updatedAt <= STALE_AFTER_MILLIS;
}

/** FeatureFlags.kt */
export const FeatureFlags = {
  isOn(settings: DeviceSettings, id: FeatureId): boolean {
    if (id === 'monitoring') return settings.monitoringEnabled;
    if (id === 'usageSync') return settings.syncEnabled;
    return !settings.disabledFeatures.includes(id);
  },
  withSwitch(settings: DeviceSettings, id: FeatureId, on: boolean): DeviceSettings {
    if (id === 'monitoring') return { ...settings, monitoringEnabled: on };
    if (id === 'usageSync') return { ...settings, syncEnabled: on };
    const next = on
      ? settings.disabledFeatures.filter((f) => f !== id)
      : Array.from(new Set([...settings.disabledFeatures, id]));
    return { ...settings, disabledFeatures: next };
  },
  quotaOn(settings: DeviceSettings): boolean {
    return (
      settings.wifiQuotaEnabled &&
      (settings.wifiQuotaMb > 0 || settings.wifiDailyQuotaMb > 0) &&
      FeatureFlags.isOn(settings, 'quota')
    );
  },
};

/** DailyQuota.kt */
export const DailyQuota = {
  monthExtraMb(settings: DeviceSettings, now = new Date()): number {
    return settings.quotaExtraMb > 0 && settings.quotaExtraMonth === monthKey(now)
      ? settings.quotaExtraMb
      : 0;
  },
  dayExtraMb(settings: DeviceSettings, now = new Date()): number {
    return settings.dailyExtraMb > 0 && settings.dailyExtraDay === dateKey(now)
      ? settings.dailyExtraMb
      : 0;
  },
  monthLimitMb(settings: DeviceSettings, now = new Date()): number {
    return settings.wifiQuotaMb <= 0 ? 0 : settings.wifiQuotaMb + DailyQuota.monthExtraMb(settings, now);
  },
  allowanceBytes(settings: DeviceSettings, yesterdayBytes: number | null, now = new Date()): number {
    const daily = settings.wifiDailyQuotaMb * BYTES_PER_MB;
    const carried =
      settings.wifiCarryOver && yesterdayBytes !== null ? Math.max(0, daily - yesterdayBytes) : 0;
    return daily + carried + DailyQuota.dayExtraMb(settings, now) * BYTES_PER_MB;
  },
};

/** VpnPolicy.kt — pure decision engine */
export interface VpnEnvironment {
  onWifi: boolean;
  foregroundPackage: string | null;
  quotaExhausted: boolean;
  nowMillis: number;
  nothingInFront?: boolean;
}

export interface VpnPlan {
  blocked: string[];
  excluded: string[];
  cutAll: boolean;
  reason: CutReason;
  restricted: boolean;
  active: boolean;
}

export function evaluateVpnPolicy(
  settings: DeviceSettings,
  extraBlocked: string[],
  env: VpnEnvironment,
): VpnPlan {
  const blockingOn = FeatureFlags.isOn(settings, 'blocking');
  const whitelistOn = FeatureFlags.isOn(settings, 'whitelist');
  const foregroundOn = FeatureFlags.isOn(settings, 'foregroundOnly');
  const quotaOn = FeatureFlags.isOn(settings, 'quota');

  const parentBlocks = blockingOn ? settings.blockedApps : [];
  const blocked = Array.from(new Set([...parentBlocks, ...extraBlocked]));
  const blockedSet = new Set(blocked);
  const manualCut = settings.cutMode === 'manual' && settings.cutInternet;

  const whitelisted = whitelistOn ? settings.whitelist.filter((p) => !blockedSet.has(p)) : [];
  const quotaBlocking = quotaOn && env.quotaExhausted && settings.wifiQuotaAction === 'blockAll';

  let restricted = false;
  let allowed: string[] = [];

  if (settings.cutMode !== 'manual') {
    if (quotaOn && env.quotaExhausted && settings.wifiQuotaAction !== 'alert') {
      restricted = true;
    } else if (settings.foregroundOnly && foregroundOn && env.nothingInFront) {
      restricted = true;
    } else if (settings.foregroundOnly && foregroundOn && env.foregroundPackage && !env.nothingInFront) {
      restricted = true;
    }

    if (settings.foregroundOnly && foregroundOn) {
      if (quotaBlocking || env.nothingInFront) {
        allowed = whitelisted;
      } else if (env.foregroundPackage) {
        allowed = Array.from(new Set([...whitelisted, env.foregroundPackage])).filter((p) => !blockedSet.has(p));
      } else {
        allowed = [];
      }
    } else if (quotaBlocking) {
      allowed = whitelisted;
    }
  }

  const cutAll = manualCut || (restricted && allowed.length === 0);
  const excluded = cutAll || allowed.length === 0 ? [] : allowed;
  const reason: CutReason = manualCut
    ? 'parent'
    : env.quotaExhausted
      ? 'quota'
      : restricted && allowed.length === 0
        ? 'rules'
        : 'none';

  return {
    blocked,
    excluded,
    cutAll,
    reason,
    restricted,
    active: cutAll || restricted || blocked.length > 0,
  };
}

export function isEnforcingNow(
  settings: DeviceSettings,
  extraBlocked: string[],
  monthBytes: number | null,
  nowMillis = Date.now(),
): { enforcing: boolean; plan: VpnPlan } {
  const limitMb = DailyQuota.monthLimitMb(settings, new Date(nowMillis));
  const quotaBytes = limitMb * BYTES_PER_MB;
  const quotaExhausted =
    monthBytes !== null &&
    FeatureFlags.quotaOn(settings) &&
    settings.wifiQuotaAction === 'blockAll' &&
    quotaBytes > 0 &&
    monthBytes >= quotaBytes;

  const plan = evaluateVpnPolicy(settings, extraBlocked, {
    onWifi: true,
    foregroundPackage: null,
    nothingInFront: true,
    quotaExhausted,
    nowMillis,
  });
  return { enforcing: plan.active, plan };
}

/** Lockout.kt — doubling ladder: 0, 0, 5s, 10s, 20s, 40s, 60s; lockout 30s -> 480s */
export const Lockout = {
  MAX_ATTEMPTS: 5,
  FIRST_SECONDS: 30,
  waitMillis(failures: number): number {
    if (failures <= 2) return 0;
    return Math.min(60_000, 5_000 * Math.pow(2, Math.min(4, failures - 3)));
  },
  lockoutSeconds(count: number): number {
    return Lockout.FIRST_SECONDS * Math.pow(2, Math.min(4, Math.max(0, count - 1)));
  },
};

/** RangeMath.kt */
export type UsageRangeKind = 'day' | 'week' | 'month' | 'year' | 'from';

export interface RangeBar {
  date: string;
  label: string;
  bytes: number;
  measured: boolean;
}

export function rangeStartOf(kind: UsageRangeKind, today: Date, fromDate?: string | null): Date {
  switch (kind) {
    case 'day':
      return new Date(today.getFullYear(), today.getMonth(), today.getDate());
    case 'week':
      return addDays(today, -6);
    case 'month':
      return new Date(today.getFullYear(), today.getMonth(), 1);
    case 'year':
      return new Date(today.getFullYear(), 0, 1);
    case 'from': {
      const parsed = fromDate ? parseDateKey(fromDate) : null;
      const chosen = parsed ?? today;
      const floor = addDays(today, -(RANGE_DAYS - 1));
      return chosen < floor ? floor : chosen;
    }
  }
}

export function buildDayBars(start: Date, today: Date, stored: Map<string, number>): RangeBar[] {
  if (start > today) return [];
  const out: RangeBar[] = [];
  let cursor = new Date(start.getFullYear(), start.getMonth(), start.getDate());
  const end = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  let guard = 0;
  while (cursor <= end && guard < MAX_BARS) {
    const key = dateKey(cursor);
    out.push({
      date: key,
      label: String(cursor.getDate()),
      bytes: stored.get(key) ?? 0,
      measured: stored.has(key),
    });
    cursor = addDays(cursor, 1);
    guard++;
  }
  return out;
}

export function buildMonthBars(year: number, today: Date, byMonth: Map<string, number>): RangeBar[] {
  const out: RangeBar[] = [];
  for (let m = 1; m <= 12; m++) {
    if (year > today.getFullYear() || (year === today.getFullYear() && m > today.getMonth() + 1)) break;
    const key = `${year}-${String(m).padStart(2, '0')}`;
    out.push({
      date: key,
      label: ARABIC_MONTHS[m - 1],
      bytes: byMonth.get(key) ?? 0,
      measured: byMonth.has(key),
    });
  }
  return out;
}

export function forecastDepletionDate(totalQuotaMb: number, usedMb: number, dailyAvgMb: number): string | null {
  if (totalQuotaMb <= 0 || dailyAvgMb <= 0.5) return null;
  const remaining = totalQuotaMb - usedMb;
  if (remaining <= 0) return null;
  const daysLeft = Math.floor(remaining / dailyAvgMb);
  if (daysLeft > 365) return null;
  const target = addDays(new Date(), daysLeft);
  const key = dateKey(target);
  return `${shortDateLabel(key)} ${monthLabelFromKey(key)}`;
}

export function renewalDays(day: number, now: Date = new Date()): { elapsed: number; until: number } {
  const inMonth = (offset: number) => {
    const targetMonth = new Date(now.getFullYear(), now.getMonth() + offset, 1);
    const maxDay = new Date(targetMonth.getFullYear(), targetMonth.getMonth() + 1, 0).getDate();
    return new Date(targetMonth.getFullYear(), targetMonth.getMonth(), Math.min(day, maxDay));
  };
  const thisMonth = inMonth(0);
  const passed = now.getDate() >= thisMonth.getDate();
  const last = passed ? thisMonth : inMonth(-1);
  const next = passed ? inMonth(1) : thisMonth;
  const diffDays = (a: Date, b: Date) => Math.round((b.getTime() - a.getTime()) / 86_400_000);
  return {
    elapsed: Math.max(0, diffDays(last, now)),
    until: Math.max(0, diffDays(now, next)),
  };
}

export function topAppsFromDays(days: UsageDay[], limit = 10): AppUsage[] {
  const map = new Map<string, AppUsage>();
  for (const day of days) {
    for (const app of day.apps) {
      const prev = map.get(app.packageName);
      if (prev) {
        prev.wifiBytes += app.wifiBytes;
        prev.foregroundMillis += app.foregroundMillis;
      } else {
        map.set(app.packageName, { ...app });
      }
    }
  }
  return Array.from(map.values())
    .sort((a, b) => b.wifiBytes - a.wifiBytes)
    .slice(0, limit);
}

export function byCategoryFromDays(days: UsageDay[]): Record<AppCategory, number> {
  const out: Record<AppCategory, number> = {
    games: 0,
    social: 0,
    video: 0,
    study: 0,
    other: 0,
  };
  for (const d of days) {
    for (const a of d.apps) {
      out[a.category] = (out[a.category] ?? 0) + a.wifiBytes;
    }
  }
  return out;
}

export const CATEGORY_LABELS: Record<AppCategory, string> = {
  video: 'فيديو',
  social: 'سوشيال',
  games: 'ألعاب',
  study: 'تعليم',
  other: 'تاني',
};

export function describeAlert(alert: DeviceAlert): string {
  const name = alert.deviceName || 'جهاز';
  const kind: AlertKind = alert.kind;
  switch (kind) {
    case 'quotaExhausted':
      return `${name}: الحصة خلصت`;
    case 'vpnStopped':
      return `الحجب مش شغال على ${name} دلوقتي`;
    case 'usageAccessRevoked':
      return `مقدرتش أقرا استهلاك ${name}. اتأكد إن إذن الاستخدام لسه متفعّل.`;
    case 'childBlocksLost':
      return `التطبيقات اللي كانت متوقفة على ${name} اتلغت بعد التحديث.`;
    case 'blockDropped':
      return `فيه قواعد على ${name} بتشاور على تطبيقات مش متثبتة: ${alert.detail}`;
    case 'monitoringRefused':
      return `${name} مش قادر يشغّل المتابعة في الخلفية.`;
    case 'whitelistLost':
      return `كل التطبيقات المسموحة على ${name} اتشالت، فالنت اتقفل كله على الجهاز.`;
    case 'limitQuarter':
      return `${name} خلص ربع الحصة، استهلك ${alert.detail}`;
    case 'limitHalf':
      return `${name} خلص نص الحصة، استهلك ${alert.detail}`;
    case 'limitThreeQuarters':
      return `${name} خلص 3 أرباع الحصة، استهلك ${alert.detail}`;
    case 'limitNinety':
      return `${name} قرب يخلص الحصة، استهلك ${alert.detail}`;
    case 'appLimitReached':
      return `${name}: ${alert.detail} (حد النهارده)`;
    case 'timeRulesRemoved':
      return `${name}: قواعد الوقت اللي كانت متظبطة اتشالت من النسخة دي.`;
    default:
      return alert.detail ? `${name}: ${alert.detail}` : `تنبيه من ${name}`;
  }
}

export const UPDATE_PACKAGES = [
  'com.android.vending',
  'com.google.android.apps.photos',
  'com.google.android.apps.docs',
  'com.miui.cloudbackup',
];

/** Simple browser SHA-256 hashing helper for PIN & App password (using Web Crypto with fallback) */
export async function hashSecret(secret: string, salt?: string): Promise<{ hash: string; salt: string }> {
  const actualSalt = salt ?? Array.from(crypto.getRandomValues(new Uint8Array(16)))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
  const enc = new TextEncoder();
  const data = enc.encode(`${actualSalt}:${secret}`);
  if (crypto.subtle) {
    const digest = await crypto.subtle.digest('SHA-256', data);
    const hash = Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, '0'))
      .join('');
    return { hash, salt: actualSalt };
  }
  let h = 2166136261;
  for (let i = 0; i < data.length; i++) {
    h ^= data[i];
    h = Math.imul(h, 16777619);
  }
  return { hash: (h >>> 0).toString(16), salt: actualSalt };
}

export async function verifySecret(secret: string, hash: string, salt: string): Promise<boolean> {
  const computed = await hashSecret(secret, salt);
  return computed.hash === hash;
}
