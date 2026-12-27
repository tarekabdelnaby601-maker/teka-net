import {
  AppDataState,
  DeviceDoc,
  InstalledApp,
  UsageDay,
  APP_VERSION,
  BYTES_PER_MB,
  defaultSettings,
} from '../types/models';
import { addDays, dateKey, monthKey } from '../domain';

const STORAGE_KEY = 'teka_net_state_v1';

const APP_CATALOG: InstalledApp[] = [
  { packageName: 'com.google.android.youtube', label: 'YouTube', category: 'video', color: '#C62828', initials: 'YT' },
  { packageName: 'com.zhiliaoapp.musically', label: 'TikTok', category: 'video', color: '#111827', initials: 'TT' },
  { packageName: 'com.whatsapp', label: 'WhatsApp', category: 'social', color: '#15803D', initials: 'WA' },
  { packageName: 'com.instagram.android', label: 'Instagram', category: 'social', color: '#9D174D', initials: 'IG' },
  { packageName: 'com.facebook.katana', label: 'Facebook', category: 'social', color: '#1D4ED8', initials: 'FB' },
  { packageName: 'com.pubg.imobile', label: 'PUBG Mobile', category: 'games', color: '#B45309', initials: 'PB' },
  { packageName: 'com.roblox.client', label: 'Roblox', category: 'games', color: '#334155', initials: 'RB' },
  { packageName: 'com.android.chrome', label: 'Chrome', category: 'other', color: '#0E5F52', initials: 'CH' },
  { packageName: 'com.google.android.apps.classroom', label: 'Classroom', category: 'study', color: '#047857', initials: 'CR' },
  { packageName: 'org.telegram.messenger', label: 'Telegram', category: 'social', color: '#0369A1', initials: 'TG' },
  { packageName: 'com.netflix.mediaclient', label: 'Netflix', category: 'video', color: '#991B1B', initials: 'NF' },
  { packageName: 'com.supercell.clashroyale', label: 'Clash Royale', category: 'games', color: '#1E40AF', initials: 'CL' },
  { packageName: 'com.android.vending', label: 'Google Play', category: 'other', color: '#0F766E', initials: 'GP' },
  { packageName: 'com.google.android.apps.photos', label: 'Google Photos', category: 'other', color: '#D97706', initials: 'PH' },
  { packageName: 'com.google.android.apps.docs', label: 'Google Drive', category: 'study', color: '#2563EB', initials: 'DR' },
  { packageName: 'com.duolingo', label: 'Duolingo', category: 'study', color: '#16A34A', initials: 'DL' },
];

function seededRand(seed: number): () => number {
  let s = seed >>> 0;
  return () => {
    s = (Math.imul(1664525, s) + 1013904223) >>> 0;
    return s / 4294967296;
  };
}

function generateUsageDays(
  deviceId: string,
  apps: InstalledApp[],
  seed: number,
  dailyScaleMb: number,
  daysCount: number,
  now: Date,
  nowMs: number,
): UsageDay[] {
  const rand = seededRand(seed);
  const days: UsageDay[] = [];
  for (let i = daysCount - 1; i >= 0; i--) {
    // Occasional unmeasured day to faithfully showcase "مش متقاس" behavior
    if (i > 2 && i < daysCount - 2 && rand() < 0.08) continue;
    const d = addDays(now, -i);
    const key = dateKey(d);
    const isToday = i === 0;
    const dayFactor = isToday ? 0.68 : 0.6 + rand() * 0.9;

    const appRows = apps.map((app) => {
      const weight =
        app.packageName.includes('youtube') ? 0.28 :
        app.packageName.includes('musically') ? 0.22 :
        app.packageName.includes('netflix') ? 0.14 :
        app.packageName.includes('pubg') ? 0.11 :
        app.packageName.includes('instagram') ? 0.09 :
        app.packageName.includes('roblox') ? 0.08 :
        app.packageName.includes('facebook') ? 0.07 :
        app.packageName.includes('chrome') ? 0.06 :
        app.packageName.includes('whatsapp') ? 0.03 :
        app.packageName.includes('classroom') ? 0.025 :
        0.015;
      const noise = 0.55 + rand() * 1.05;
      const mb = Math.max(0, Math.round(dailyScaleMb * dayFactor * weight * noise * 10) / 10);
      const bytes = Math.round(mb * BYTES_PER_MB);
      return {
        packageName: app.packageName,
        label: app.label,
        category: app.category,
        wifiBytes: bytes,
        mobileBytes: 0,
        foregroundMillis: Math.round((mb / 4) * 60_000),
      };
    }).filter((a) => a.wifiBytes > 0 || isToday);

    const wifiBytes = appRows.reduce((sum, a) => sum + a.wifiBytes, 0);
    const connectedSeconds = Math.round((3.5 + rand() * 6.5) * 3600 * (isToday ? 0.6 : 1));
    // Slight overhead (~2%) for Android system whole-device total comparison
    const deviceBytes = Math.round(wifiBytes * (1.02 + rand() * 0.03));

    days.push({
      date: key,
      deviceId,
      wifiBytes,
      mobileBytes: 0,
      deviceBytes,
      connectedSeconds,
      updatedAt: isToday ? nowMs - 8 * 60_000 : d.getTime() + 23 * 3600_000,
      apps: appRows.sort((a, b) => b.wifiBytes - a.wifiBytes),
    });
  }
  return days;
}

export function createSeedState(): AppDataState {
  const now = new Date();
  const nowMs = now.getTime();
  const currentMonth = monthKey(now);
  const familyId = 'fam-hosny-main';
  const familyName = 'عيلة حسني';

  const parentApps = APP_CATALOG.filter((a) =>
    ['com.whatsapp', 'com.android.chrome', 'com.google.android.youtube', 'com.facebook.katana', 'com.google.android.apps.docs', 'com.google.android.apps.photos', 'com.android.vending'].includes(a.packageName),
  );
  const omarApps = APP_CATALOG.filter((a) =>
    ['com.google.android.youtube', 'com.zhiliaoapp.musically', 'com.pubg.imobile', 'com.whatsapp', 'com.instagram.android', 'com.google.android.apps.classroom', 'com.android.chrome', 'com.android.vending', 'com.google.android.apps.photos', 'org.telegram.messenger'].includes(a.packageName),
  );
  const salmaApps = APP_CATALOG.filter((a) =>
    ['com.google.android.youtube', 'com.roblox.client', 'com.netflix.mediaclient', 'com.instagram.android', 'com.whatsapp', 'com.duolingo', 'com.google.android.apps.classroom', 'com.supercell.clashroyale', 'com.android.vending', 'com.android.chrome'].includes(a.packageName),
  );

  const parentDays = generateUsageDays('dev-parent', parentApps, 101, 1400, 90, now, nowMs);
  const omarDays = generateUsageDays('dev-omar', omarApps, 202, 2600, 120, now, nowMs);
  const salmaDays = generateUsageDays('dev-salma', salmaApps, 303, 1950, 120, now, nowMs);

  const sumMonth = (days: UsageDay[]) => {
    const inMonth = days.filter((d) => d.date.startsWith(currentMonth));
    return {
      bytes: inMonth.reduce((s, d) => s + d.wifiBytes, 0),
      count: inMonth.length,
    };
  };

  const pMonth = sumMonth(parentDays);
  const oMonth = sumMonth(omarDays);
  const sMonth = sumMonth(salmaDays);

  const devices: DeviceDoc[] = [
    {
      deviceId: 'dev-parent',
      familyId,
      familyName,
      role: 'parent',
      ownerUid: 'uid-parent',
      displayName: 'موبايل طارق',
      deviceModel: 'Redmi Note 13 Pro',
      manufacturer: 'Xiaomi',
      androidVersion: 34,
      androidRelease: '14',
      appVersion: APP_VERSION,
      pairedAt: nowMs - 45 * 86_400_000,
      lastSeenAt: nowMs - 2 * 60_000,
      online: true,
      monitoringActive: true,
      vpnActive: false,
      usageAccessGranted: true,
      onWifi: true,
      monthBytes: pMonth.bytes,
      monthKey: currentMonth,
      vpnConsent: true,
      notificationsGranted: true,
      batteryOk: true,
      monthDays: pMonth.count,
      lastCheckAt: nowMs - 5 * 60_000,
      settings: {
        ...defaultSettings(),
        packageMb: 200_000, // 200 GB family Wi-Fi package
        updatedAt: nowMs - 3600_000,
      },
    },
    {
      deviceId: 'dev-omar',
      familyId,
      familyName,
      role: 'child',
      ownerUid: 'uid-omar',
      displayName: 'موبايل عمر',
      deviceModel: 'Galaxy A54',
      manufacturer: 'Samsung',
      androidVersion: 34,
      androidRelease: '14',
      appVersion: APP_VERSION,
      pairedAt: nowMs - 38 * 86_400_000,
      lastSeenAt: nowMs - 4 * 60_000,
      online: true,
      monitoringActive: true,
      vpnActive: true,
      usageAccessGranted: true,
      onWifi: true,
      monthBytes: oMonth.bytes,
      monthKey: currentMonth,
      vpnConsent: true,
      notificationsGranted: true,
      batteryOk: true,
      monthDays: oMonth.count,
      lastCheckAt: nowMs - 6 * 60_000,
      deviceAdminEnabled: true,
      childBlockedApps: ['com.supercell.clashroyale'],
      settings: {
        ...defaultSettings(),
        wifiQuotaEnabled: true,
        wifiQuotaMb: 60_000, // 60 GB
        wifiDailyQuotaMb: 2500, // 2.5 GB/day
        wifiCarryOver: true,
        wifiQuotaAction: 'blockAll',
        whitelist: ['com.whatsapp', 'com.google.android.apps.classroom'],
        blockedApps: ['com.zhiliaoapp.musically'],
        perAppDataLimitsEnabled: true,
        perAppDataLimitsMb: {
          'com.google.android.youtube': 800,
          'com.pubg.imobile': 450,
        },
        updatedAt: nowMs - 7200_000,
      },
    },
    {
      deviceId: 'dev-salma',
      familyId,
      familyName,
      role: 'child',
      ownerUid: 'uid-salma',
      displayName: 'موبايل سلمى',
      deviceModel: 'Realme 11',
      manufacturer: 'realme',
      androidVersion: 33,
      androidRelease: '13',
      appVersion: APP_VERSION,
      pairedAt: nowMs - 25 * 86_400_000,
      lastSeenAt: nowMs - 37 * 60_000,
      online: false,
      monitoringActive: true,
      vpnActive: false,
      usageAccessGranted: true,
      onWifi: true,
      monthBytes: sMonth.bytes,
      monthKey: currentMonth,
      vpnConsent: true,
      notificationsGranted: false,
      batteryOk: false,
      monthDays: sMonth.count,
      lastCheckAt: nowMs - 40 * 60_000,
      deviceAdminEnabled: false,
      childBlockedApps: [],
      settings: {
        ...defaultSettings(),
        wifiQuotaEnabled: true,
        wifiQuotaMb: 45_000, // 45 GB
        wifiQuotaAction: 'alert',
        whitelist: ['com.whatsapp', 'com.duolingo'],
        blockedApps: [],
        updatedAt: nowMs - 86_400_000,
      },
    },
  ];

  return {
    theme: 'light',
    session: {
      deviceId: 'dev-parent',
      deviceLabel: 'موبايل طارق',
      role: 'parent',
      familyId,
      familyName,
      hasPin: false, // Optional by default per Dec 26 decision
    },
    family: {
      id: familyId,
      name: familyName,
      parentUid: 'uid-parent',
      parentDeviceId: 'dev-parent',
      createdAt: nowMs - 45 * 86_400_000,
    },
    devices,
    installedApps: {
      'dev-parent': parentApps,
      'dev-omar': omarApps,
      'dev-salma': salmaApps,
    },
    usageDays: {
      'dev-parent': parentDays,
      'dev-omar': omarDays,
      'dev-salma': salmaDays,
    },
    alerts: [
      {
        id: 'alert-1',
        deviceId: 'dev-omar',
        deviceName: 'موبايل عمر',
        ownerUid: 'uid-omar',
        kind: 'limitHalf',
        detail: `${Math.round(oMonth.bytes / BYTES_PER_MB / 100) / 10} جيجا`,
        createdAt: nowMs - 42 * 60_000,
      },
      {
        id: 'alert-2',
        deviceId: 'dev-omar',
        deviceName: 'موبايل عمر',
        ownerUid: 'uid-omar',
        kind: 'appLimitReached',
        detail: 'YouTube',
        createdAt: nowMs - 5 * 3600_000,
      },
      {
        id: 'alert-3',
        deviceId: 'dev-salma',
        deviceName: 'موبايل سلمى',
        ownerUid: 'uid-salma',
        kind: 'limitQuarter',
        detail: `${Math.round(sMonth.bytes / BYTES_PER_MB / 100) / 10} جيجا`,
        createdAt: nowMs - 26 * 3600_000,
      },
    ],
    pairingCodes: [],
    pinLock: null,
    appLock: {
      enabled: false,
      hash: '',
      salt: '',
      failedAttempts: 0,
      lockedUntil: 0,
      lockoutCount: 0,
      biometricEnabled: false,
    },
    linkedEmail: null,
    pendingEmail: null,
    routerBalance: {
      leftGb: '112',
      renewalDay: '15',
    },
    cutLog: [
      {
        id: 'log-1',
        timestamp: nowMs - 3 * 3600_000,
        target: 'موبايل عمر',
        cut: true,
      },
      {
        id: 'log-2',
        timestamp: nowMs - 2 * 3600_000,
        target: 'موبايل عمر',
        cut: false,
      },
    ],
    previewChild: false,
    previewDeviceId: 'dev-omar',
    childDataNotices: true,
    lastSyncAt: nowMs - 4 * 60_000,
    currentSsid: 'Hosny_Home_5G',
    publishedUpdate: {
      versionName: APP_VERSION,
      versionCode: 1029,
      fileName: `tekanet-child-${APP_VERSION}.apk`,
      sizeBytes: 18_400_000,
      forced: false,
      publishedAt: nowMs - 2 * 86_400_000,
      packageName: 'com.tarek.tekanet.child',
    },
    lastDecision: {
      at: nowMs - 3 * 60_000,
      reason: 'SETTINGS',
      active: true,
      cutAll: false,
      restricted: false,
      blockedCount: 1,
      excludedCount: 0,
      foregroundPackage: 'com.google.android.youtube',
      quotaExhausted: false,
      nothingInFront: false,
      onWifi: true,
    },
  };
}

export function loadState(): AppDataState {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (!raw) return createSeedState();
    const parsed = JSON.parse(raw) as AppDataState;
    if (!parsed || !parsed.session || !Array.isArray(parsed.devices)) {
      return createSeedState();
    }
    return parsed;
  } catch {
    return createSeedState();
  }
}

export function saveState(state: AppDataState): void {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // ignore quota errors
  }
}

export function clearStoredState(): void {
  try {
    localStorage.removeItem(STORAGE_KEY);
  } catch {
    // ignore
  }
}

export { APP_CATALOG };
