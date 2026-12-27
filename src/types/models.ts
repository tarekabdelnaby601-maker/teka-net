export const APP_VERSION = '0.9.129';
export const APP_VERSION_CODE = 1029;
export const APP_NAME = 'Teka net';

export const PAIRING_CODE_LENGTH = 8;
export const PAIRING_TTL_MINUTES = 10;
export const PAIRING_TTL_MILLIS = PAIRING_TTL_MINUTES * 60_000;
export const PIN_MIN_LENGTH = 4;
export const PIN_MAX_LENGTH = 6;
export const STALE_AFTER_MILLIS = 3 * 60 * 60 * 1000; // 3 hours
export const BYTES_PER_MB = 1_000_000; // base-1000 matching Android & ISP
export const BYTES_PER_GB = 1_000_000_000;
export const STORED_DAYS = 31;
export const RANGE_DAYS = 366;
export const MAX_BARS = 400;

export type DeviceRole = 'parent' | 'child';
export type QuotaAction = 'alert' | 'blockAll';
export type CutMode = 'auto' | 'manual';
export type AppCategory = 'games' | 'social' | 'video' | 'study' | 'other';
export type CutReason = 'none' | 'parent' | 'quota' | 'rules';

export type FeatureId =
  | 'monitoring'
  | 'blocking'
  | 'appCap'
  | 'quota'
  | 'foregroundOnly'
  | 'whitelist'
  | 'alerts'
  | 'usageSync'
  | 'forcedUpdate'
  | 'widget';

export const SWITCHABLE_FEATURES: FeatureId[] = [
  'monitoring',
  'blocking',
  'appCap',
  'quota',
  'foregroundOnly',
  'whitelist',
  'usageSync',
  'widget',
];

export type AlertKind =
  | 'limitQuarter'
  | 'limitHalf'
  | 'limitThreeQuarters'
  | 'limitNinety'
  | 'appLimitReached'
  | 'quotaExhausted'
  | 'vpnStopped'
  | 'usageAccessRevoked'
  | 'childBlocksLost'
  | 'blockDropped'
  | 'timeRulesRemoved'
  | 'monitoringRefused'
  | 'whitelistLost'
  | 'other';

export interface DeviceSettings {
  monitoringEnabled: boolean;
  syncEnabled: boolean;
  whitelist: string[];
  blockedApps: string[];
  foregroundOnly: boolean;
  backgroundBlocked: string[];
  wifiQuotaEnabled: boolean;
  wifiQuotaMb: number;
  wifiDailyQuotaMb: number;
  wifiCarryOver: boolean;
  wifiQuotaAction: QuotaAction;
  packageMb: number;
  cutMode: CutMode;
  cutInternet: boolean;
  perAppDataLimitsEnabled: boolean;
  perAppDataLimitsMb: Record<string, number>;
  updatedAt: number;
  disabledFeatures: FeatureId[];
  homeSsid: string;
  quotaExtraMb: number;
  quotaExtraMonth: string;
  dailyExtraMb: number;
  dailyExtraDay: string;
}

export function defaultSettings(): DeviceSettings {
  return {
    monitoringEnabled: true,
    syncEnabled: true,
    whitelist: [],
    blockedApps: [],
    foregroundOnly: false,
    backgroundBlocked: [],
    wifiQuotaEnabled: false,
    wifiQuotaMb: 0,
    wifiDailyQuotaMb: 0,
    wifiCarryOver: false,
    wifiQuotaAction: 'alert',
    packageMb: 0,
    cutMode: 'auto',
    cutInternet: false,
    perAppDataLimitsEnabled: false,
    perAppDataLimitsMb: {},
    updatedAt: 0,
    disabledFeatures: [],
    homeSsid: '',
    quotaExtraMb: 0,
    quotaExtraMonth: '',
    dailyExtraMb: 0,
    dailyExtraDay: '',
  };
}

export interface Family {
  id: string;
  name: string;
  parentUid: string;
  parentDeviceId: string;
  createdAt: number;
}

export interface DeviceDoc {
  deviceId: string;
  familyId: string;
  familyName: string;
  role: DeviceRole;
  ownerUid: string;
  displayName: string;
  deviceModel: string;
  manufacturer: string;
  androidVersion: number;
  androidRelease: string;
  appVersion: string;
  pairedAt: number;
  lastSeenAt: number;
  online: boolean;
  settings: DeviceSettings;
  monitoringActive: boolean;
  vpnActive: boolean;
  usageAccessGranted: boolean;
  onWifi: boolean;
  monthBytes: number;
  monthKey: string;
  vpnConsent: boolean;
  notificationsGranted: boolean;
  batteryOk: boolean;
  monthDays: number;
  lastCheckAt: number;
  deviceAdminEnabled?: boolean;
  childBlockedApps?: string[];
}

export interface InstalledApp {
  packageName: string;
  label: string;
  category: AppCategory;
  color: string;
  initials: string;
}

export interface AppUsage {
  packageName: string;
  label: string;
  category: AppCategory;
  wifiBytes: number;
  mobileBytes: number;
  foregroundMillis: number;
}

export interface UsageDay {
  date: string; // yyyy-MM-dd
  deviceId: string;
  wifiBytes: number;
  mobileBytes: number;
  deviceBytes: number;
  connectedSeconds: number;
  updatedAt: number;
  apps: AppUsage[];
}

export interface DeviceAlert {
  id: string;
  deviceId: string;
  deviceName: string;
  ownerUid: string;
  kind: AlertKind;
  detail: string;
  createdAt: number;
}

export interface PairingCode {
  code: string;
  familyId: string;
  familyName: string;
  createdAt: number;
  expiresAt: number;
  used: boolean;
  usedByDeviceId?: string;
}

export interface LocalSession {
  deviceId: string;
  deviceLabel: string;
  role: DeviceRole | null;
  familyId: string | null;
  familyName: string | null;
  hasPin: boolean;
}

export interface PinLockState {
  hash: string;
  salt: string;
  failedAttempts: number;
  lockedUntil: number;
  lockoutCount: number;
}

export interface AppLockState {
  enabled: boolean;
  hash: string;
  salt: string;
  failedAttempts: number;
  lockedUntil: number;
  lockoutCount: number;
  biometricEnabled: boolean;
}

export interface RouterBalance {
  leftGb: string;
  renewalDay: string;
}

export interface CutLogEntry {
  id: string;
  timestamp: number;
  target: string;
  cut: boolean;
}

export interface UpdateRelease {
  versionName: string;
  versionCode: number;
  fileName: string;
  sizeBytes: number;
  forced: boolean;
  publishedAt: number;
  packageName: string;
}

export interface VpnDecision {
  at: number;
  reason: string;
  active: boolean;
  cutAll: boolean;
  restricted: boolean;
  blockedCount: number;
  excludedCount: number;
  foregroundPackage: string | null;
  quotaExhausted: boolean;
  nothingInFront: boolean;
  onWifi: boolean;
}

export interface AppDataState {
  theme: 'light' | 'dark';
  session: LocalSession;
  family: Family | null;
  devices: DeviceDoc[];
  installedApps: Record<string, InstalledApp[]>;
  usageDays: Record<string, UsageDay[]>; // keyed by deviceId
  alerts: DeviceAlert[];
  pairingCodes: PairingCode[];
  pinLock: PinLockState | null;
  appLock: AppLockState;
  linkedEmail: string | null;
  pendingEmail: string | null;
  routerBalance: RouterBalance;
  cutLog: CutLogEntry[];
  previewChild: boolean;
  previewDeviceId: string | null;
  childDataNotices: boolean;
  lastSyncAt: number;
  currentSsid: string;
  publishedUpdate: UpdateRelease | null;
  lastDecision: VpnDecision | null;
}
