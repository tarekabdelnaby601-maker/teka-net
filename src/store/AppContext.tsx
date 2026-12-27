import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import {
  AppDataState,
  CutMode,
  DeviceAlert,
  DeviceDoc,
  DeviceSettings,
  FeatureId,
  InstalledApp,
  PairingCode,
  UpdateRelease,
  UsageDay,
  APP_VERSION,
  BYTES_PER_MB,
  PAIRING_CODE_LENGTH,
  PAIRING_TTL_MILLIS,
  defaultSettings,
} from '../types/models';
import {
  FeatureFlags,
  dateKey,
  evaluateVpnPolicy,
  hashSecret,
  isCurrentToday,
  monthKey,
  UPDATE_PACKAGES,
} from '../domain';
import { APP_CATALOG, clearStoredState, createSeedState, loadState, saveState } from './seedData';

interface AppContextValue {
  state: AppDataState;
  parentDevice: DeviceDoc | null;
  watchedDevices: DeviceDoc[];
  childDevice: DeviceDoc | null;
  packageMb: number;
  measuredMonthBytes: number;
  monthMeasured: boolean;
  parentUnlocked: boolean;
  appUnlocked: boolean;
  unlockParent: () => void;
  lockParent: () => void;
  unlockApp: () => void;
  lockApp: () => void;
  toggleTheme: () => void;
  refreshNow: () => void;
  // Family & Pairing
  createFamily: (familyName: string, deviceName: string, pin?: string) => Promise<void>;
  generatePairingCode: () => PairingCode;
  joinWithCode: (code: string, deviceName: string) => { ok: boolean; error?: string };
  resetPairing: () => void;
  resetAllData: () => void;
  // Package & Router
  setPackageMb: (mb: number) => void;
  setRouterBalance: (leftGb: string, renewalDay: string) => void;
  // Device management
  updateDeviceSettings: (deviceId: string, patch: Partial<DeviceSettings>) => void;
  applySettingsToAll: (patch: Partial<DeviceSettings>) => { updated: number; skippedNames: string[] };
  setDeviceCut: (deviceId: string, cut: boolean) => void;
  setAllCut: (cut: boolean) => { done: number; total: number };
  setParentAppBlock: (deviceId: string, packageName: string, blocked: boolean) => void;
  setChildAppBlock: (deviceId: string, packageName: string, blocked: boolean) => void;
  setAppAlwaysAllowed: (deviceId: string, packageName: string, allowed: boolean) => void;
  setAppDailyLimit: (deviceId: string, packageName: string, limitMb: number) => void;
  setBlockUpdates: (deviceId: string, block: boolean) => void;
  toggleFeature: (deviceId: string, featureId: FeatureId, on: boolean) => void;
  renameDevice: (deviceId: string, name: string) => void;
  removeDevice: (deviceId: string) => void;
  toggleDevicePermission: (deviceId: string, field: 'usageAccessGranted' | 'vpnConsent' | 'notificationsGranted' | 'batteryOk' | 'onWifi' | 'deviceAdminEnabled', value: boolean) => void;
  addTempQuota: (deviceId: string, kind: 'month' | 'day', mb: number) => void;
  // Locks & Email
  setParentPin: (pin: string) => Promise<void>;
  clearParentPin: () => void;
  recordPinFailure: (nextFailed: number, nextLockedUntil: number, nextLockoutCount: number) => void;
  resetPinFailures: () => void;
  setAppPassword: (password: string) => Promise<void>;
  clearAppPassword: () => void;
  setAppBiometric: (enabled: boolean) => void;
  recordAppLockFailure: (nextFailed: number, nextLockedUntil: number, nextLockoutCount: number) => void;
  resetAppLockFailures: () => void;
  linkEmail: (email: string) => void;
  confirmPendingEmail: () => void;
  cancelPendingEmail: () => void;
  // Preview & Misc
  setPreviewChild: (on: boolean) => void;
  setChildDataNotices: (on: boolean) => void;
  setCurrentSsid: (ssid: string) => void;
  publishUpdate: (release: Omit<UpdateRelease, 'publishedAt'>) => void;
  toggleForcedUpdate: (forced: boolean) => void;
  clearAlert: (alertId: string) => void;
  addAlert: (alert: Omit<DeviceAlert, 'id' | 'createdAt'>) => void;
  // Helpers
  getDeviceUsageDays: (deviceId: string) => UsageDay[];
  getDeviceApps: (deviceId: string) => InstalledApp[];
  getDeviceToday: (deviceId: string) => { day: UsageDay | null; fresh: boolean; bytes: number };
  getDeviceMonth: (deviceId: string) => { bytes: number; measured: boolean; daysCount: number };
}

const AppContext = createContext<AppContextValue | null>(null);

function generateCode(): string {
  const digits = new Uint32Array(PAIRING_CODE_LENGTH);
  crypto.getRandomValues(digits);
  let out = '';
  for (let i = 0; i < PAIRING_CODE_LENGTH; i++) {
    out += String(digits[i] % 10);
  }
  return out;
}

export const AppProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const [state, setState] = useState<AppDataState>(() => loadState());
  const [parentUnlocked, setParentUnlocked] = useState<boolean>(() => !loadState().session.hasPin);
  const [appUnlocked, setAppUnlocked] = useState<boolean>(() => !loadState().appLock.enabled);

  useEffect(() => {
    saveState(state);
  }, [state]);

  useEffect(() => {
    const root = document.documentElement;
    if (state.theme === 'dark') {
      root.classList.add('dark');
    } else {
      root.classList.remove('dark');
    }
  }, [state.theme]);

  const parentDevice = useMemo(
    () => state.devices.find((d) => d.role === 'parent') ?? null,
    [state.devices],
  );

  const watchedDevices = useMemo(
    () => state.devices.filter((d) => d.role === 'child'),
    [state.devices],
  );

  const childDevice = useMemo(() => {
    if (state.previewChild && state.previewDeviceId) {
      return state.devices.find((d) => d.deviceId === state.previewDeviceId) ?? watchedDevices[0] ?? null;
    }
    if (state.session.role === 'child') {
      return state.devices.find((d) => d.deviceId === state.session.deviceId) ?? null;
    }
    return watchedDevices[0] ?? null;
  }, [state.devices, state.previewChild, state.previewDeviceId, state.session, watchedDevices]);

  const packageMb = parentDevice?.settings.packageMb ?? 0;

  const currentMonth = monthKey();
  const getDeviceUsageDays = useCallback(
    (deviceId: string) => state.usageDays[deviceId] ?? [],
    [state.usageDays],
  );

  const getDeviceApps = useCallback(
    (deviceId: string) => state.installedApps[deviceId] ?? [],
    [state.installedApps],
  );

  const getDeviceToday = useCallback(
    (deviceId: string) => {
      const todayKey = dateKey();
      const days = state.usageDays[deviceId] ?? [];
      const row = days.find((d) => d.date === todayKey) ?? null;
      const fresh = isCurrentToday(row);
      return { day: row, fresh, bytes: fresh && row ? row.wifiBytes : 0 };
    },
    [state.usageDays],
  );

  const getDeviceMonth = useCallback(
    (deviceId: string) => {
      const days = state.usageDays[deviceId] ?? [];
      const inMonth = days.filter((d) => d.date.startsWith(currentMonth));
      if (inMonth.length === 0) {
        return { bytes: 0, measured: false, daysCount: 0 };
      }
      return {
        bytes: inMonth.reduce((sum, d) => sum + d.wifiBytes, 0),
        measured: true,
        daysCount: inMonth.length,
      };
    },
    [state.usageDays, currentMonth],
  );

  const { measuredMonthBytes, monthMeasured } = useMemo(() => {
    let total = 0;
    let any = false;
    for (const d of state.devices) {
      if (!d.usageAccessGranted) continue;
      const m = getDeviceMonth(d.deviceId);
      if (m.measured) {
        any = true;
        total += m.bytes;
      }
    }
    return { measuredMonthBytes: total, monthMeasured: any };
  }, [state.devices, getDeviceMonth]);

  const updateDecision = (prev: AppDataState, deviceId: string, reason: string): AppDataState['lastDecision'] => {
    const dev = prev.devices.find((d) => d.deviceId === deviceId);
    if (!dev) return prev.lastDecision;
    const plan = evaluateVpnPolicy(dev.settings, dev.childBlockedApps ?? [], {
      onWifi: dev.onWifi,
      foregroundPackage: 'com.google.android.youtube',
      quotaExhausted: false,
      nowMillis: Date.now(),
    });
    return {
      at: Date.now(),
      reason,
      active: dev.onWifi && plan.active,
      cutAll: plan.cutAll,
      restricted: plan.restricted,
      blockedCount: plan.blocked.length,
      excludedCount: plan.excluded.length,
      foregroundPackage: 'com.google.android.youtube',
      quotaExhausted: false,
      nothingInFront: false,
      onWifi: dev.onWifi,
    };
  };

  const toggleTheme = useCallback(() => {
    setState((prev) => ({ ...prev, theme: prev.theme === 'dark' ? 'light' : 'dark' }));
  }, []);

  const refreshNow = useCallback(() => {
    setState((prev) => ({
      ...prev,
      lastSyncAt: Date.now(),
      devices: prev.devices.map((d) => (d.online ? { ...d, lastSeenAt: Date.now() } : d)),
    }));
  }, []);

  const createFamily = useCallback(async (familyName: string, deviceName: string, pin?: string) => {
    const now = Date.now();
    const familyId = `fam-${now.toString(36)}`;
    const deviceId = `dev-${now.toString(36)}`;
    let pinLock = null;
    const cleanPin = pin?.trim() ?? '';
    if (cleanPin.length >= 4) {
      const { hash, salt } = await hashSecret(cleanPin);
      pinLock = { hash, salt, failedAttempts: 0, lockedUntil: 0, lockoutCount: 0 };
    }
    const newDev: DeviceDoc = {
      deviceId,
      familyId,
      familyName,
      role: 'parent',
      ownerUid: 'uid-parent',
      displayName: deviceName,
      deviceModel: 'Web Browser',
      manufacturer: 'Browser',
      androidVersion: 34,
      androidRelease: '14',
      appVersion: APP_VERSION,
      pairedAt: now,
      lastSeenAt: now,
      online: true,
      monitoringActive: true,
      vpnActive: false,
      usageAccessGranted: true,
      onWifi: true,
      monthBytes: 0,
      monthKey: monthKey(),
      vpnConsent: true,
      notificationsGranted: true,
      batteryOk: true,
      monthDays: 0,
      lastCheckAt: now,
      settings: { ...defaultSettings(), packageMb: 150_000, updatedAt: now },
    };
    setState((prev) => ({
      ...prev,
      family: { id: familyId, name: familyName, parentUid: 'uid-parent', parentDeviceId: deviceId, createdAt: now },
      session: {
        deviceId,
        deviceLabel: deviceName,
        role: 'parent',
        familyId,
        familyName,
        hasPin: Boolean(pinLock),
      },
      devices: [newDev],
      installedApps: { [deviceId]: APP_CATALOG.slice(0, 8) },
      usageDays: { [deviceId]: [] },
      alerts: [],
      pairingCodes: [],
      pinLock,
      previewChild: false,
      lastSyncAt: now,
    }));
    setParentUnlocked(true);
  }, []);

  const generatePairingCode = useCallback((): PairingCode => {
    const now = Date.now();
    const code: PairingCode = {
      code: generateCode(),
      familyId: state.family?.id ?? 'fam-local',
      familyName: state.family?.name ?? 'عيلة جديدة',
      createdAt: now,
      expiresAt: now + PAIRING_TTL_MILLIS,
      used: false,
    };
    setState((prev) => ({
      ...prev,
      pairingCodes: [code, ...prev.pairingCodes.filter((c) => !c.used && c.expiresAt > now)],
    }));
    return code;
  }, [state.family]);

  const joinWithCode = useCallback((rawCode: string, deviceName: string): { ok: boolean; error?: string } => {
    const code = rawCode.replace(/\s+/g, '');
    if (!/^\d{8}$/.test(code)) {
      return { ok: false, error: 'الكود بيتكون من 8 أرقام.' };
    }
    const now = Date.now();
    const found = state.pairingCodes.find((c) => c.code === code);
    if (!found) {
      return { ok: false, error: 'الكود مش موجود. اتأكد من الأرقام.' };
    }
    if (found.used) {
      return { ok: false, error: 'الكود ده اتستخدم قبل كده. اطلب كود جديد.' };
    }
    if (now > found.expiresAt) {
      return { ok: false, error: 'انتهت صلاحية الكود. اطلب كود جديد من الجهاز الرئيسي.' };
    }
    const deviceId = `dev-${now.toString(36)}`;
    const childDev: DeviceDoc = {
      deviceId,
      familyId: found.familyId,
      familyName: found.familyName,
      role: 'child',
      ownerUid: `uid-${deviceId}`,
      displayName: deviceName.trim() || 'جهاز جديد',
      deviceModel: 'Web Client',
      manufacturer: 'Browser',
      androidVersion: 34,
      androidRelease: '14',
      appVersion: APP_VERSION,
      pairedAt: now,
      lastSeenAt: now,
      online: true,
      monitoringActive: true,
      vpnActive: false,
      usageAccessGranted: true,
      onWifi: true,
      monthBytes: 0,
      monthKey: monthKey(),
      vpnConsent: true,
      notificationsGranted: true,
      batteryOk: true,
      monthDays: 0,
      lastCheckAt: now,
      childBlockedApps: [],
      settings: defaultSettings(),
    };
    setState((prev) => ({
      ...prev,
      session: {
        deviceId,
        deviceLabel: childDev.displayName,
        role: 'child',
        familyId: found.familyId,
        familyName: found.familyName,
        hasPin: false,
      },
      devices: [...prev.devices, childDev],
      installedApps: { ...prev.installedApps, [deviceId]: APP_CATALOG.slice(0, 10) },
      usageDays: { ...prev.usageDays, [deviceId]: [] },
      pairingCodes: prev.pairingCodes.map((c) =>
        c.code === code ? { ...c, used: true, usedByDeviceId: deviceId } : c,
      ),
      previewChild: false,
      lastSyncAt: now,
    }));
    return { ok: true };
  }, [state.pairingCodes]);

  const resetPairing = useCallback(() => {
    setState((prev) => ({
      ...prev,
      session: {
        deviceId: '',
        deviceLabel: '',
        role: null,
        familyId: null,
        familyName: null,
        hasPin: false,
      },
      pinLock: null,
      previewChild: false,
    }));
    setParentUnlocked(true);
  }, []);

  const resetAllData = useCallback(() => {
    clearStoredState();
    const fresh = createSeedState();
    setState(fresh);
    setParentUnlocked(true);
    setAppUnlocked(true);
  }, []);

  const setPackageMb = useCallback((mb: number) => {
    const safe = Math.max(0, Math.round(mb));
    setState((prev) => ({
      ...prev,
      devices: prev.devices.map((d) =>
        d.role === 'parent' ? { ...d, settings: { ...d.settings, packageMb: safe, updatedAt: Date.now() } } : d,
      ),
    }));
  }, []);

  const setRouterBalance = useCallback((leftGb: string, renewalDay: string) => {
    setState((prev) => ({ ...prev, routerBalance: { leftGb, renewalDay } }));
  }, []);

  const updateDeviceSettings = useCallback((deviceId: string, patch: Partial<DeviceSettings>) => {
    setState((prev) => {
      const devices = prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const nextSettings: DeviceSettings = { ...d.settings, ...patch, updatedAt: Date.now() };
        const plan = evaluateVpnPolicy(nextSettings, d.childBlockedApps ?? [], {
          onWifi: d.onWifi,
          foregroundPackage: null,
          nothingInFront: true,
          quotaExhausted: false,
          nowMillis: Date.now(),
        });
        return { ...d, settings: nextSettings, vpnActive: d.onWifi && plan.active };
      });
      const next = { ...prev, devices };
      return { ...next, lastDecision: updateDecision(next, deviceId, 'SETTINGS') };
    });
  }, []);

  const applySettingsToAll = useCallback((patch: Partial<DeviceSettings>) => {
    const skippedNames: string[] = [];
    let updated = 0;
    setState((prev) => {
      const devices = prev.devices.map((d) => {
        if (d.role !== 'child') return d;
        const apps = prev.installedApps[d.deviceId] ?? [];
        const safePatch = { ...patch };
        if (apps.length === 0) {
          delete safePatch.blockedApps;
          delete safePatch.whitelist;
          skippedNames.push(d.displayName);
        }
        updated++;
        return { ...d, settings: { ...d.settings, ...safePatch, updatedAt: Date.now() } };
      });
      return { ...prev, devices };
    });
    return { updated, skippedNames };
  }, []);

  const setDeviceCut = useCallback((deviceId: string, cut: boolean) => {
    setState((prev) => {
      const target = prev.devices.find((d) => d.deviceId === deviceId);
      const devices = prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const nextSettings: DeviceSettings = {
          ...d.settings,
          cutMode: cut ? ('manual' as CutMode) : ('auto' as CutMode),
          cutInternet: cut,
          updatedAt: Date.now(),
        };
        return { ...d, settings: nextSettings, vpnActive: cut && d.onWifi };
      });
      const nextLog = target
        ? [{ id: `log-${Date.now()}`, timestamp: Date.now(), target: target.displayName, cut }, ...prev.cutLog].slice(0, 30)
        : prev.cutLog;
      const next = { ...prev, devices, cutLog: nextLog };
      return { ...next, lastDecision: updateDecision(next, deviceId, 'COMMAND') };
    });
  }, []);

  const setAllCut = useCallback((cut: boolean) => {
    let total = 0;
    setState((prev) => {
      const devices = prev.devices.map((d) => {
        if (d.role !== 'child') return d;
        total++;
        const nextSettings: DeviceSettings = {
          ...d.settings,
          cutMode: cut ? 'manual' : 'auto',
          cutInternet: cut,
          updatedAt: Date.now(),
        };
        return { ...d, settings: nextSettings, vpnActive: cut && d.onWifi };
      });
      const nextLog = [{ id: `log-${Date.now()}`, timestamp: Date.now(), target: 'كل الأجهزة', cut }, ...prev.cutLog].slice(0, 30);
      return { ...prev, devices, cutLog: nextLog };
    });
    return { done: total, total };
  }, []);

  const setParentAppBlock = useCallback((deviceId: string, packageName: string, blocked: boolean) => {
    setState((prev) => {
      const devices = prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const set = new Set(d.settings.blockedApps);
        if (blocked) set.add(packageName);
        else set.delete(packageName);
        const nextSettings = { ...d.settings, blockedApps: Array.from(set), updatedAt: Date.now() };
        const plan = evaluateVpnPolicy(nextSettings, d.childBlockedApps ?? [], {
          onWifi: d.onWifi,
          foregroundPackage: null,
          nothingInFront: true,
          quotaExhausted: false,
          nowMillis: Date.now(),
        });
        return { ...d, settings: nextSettings, vpnActive: d.onWifi && plan.active };
      });
      const next = { ...prev, devices };
      return { ...next, lastDecision: updateDecision(next, deviceId, 'SETTINGS') };
    });
  }, []);

  const setChildAppBlock = useCallback((deviceId: string, packageName: string, blocked: boolean) => {
    setState((prev) => {
      const devices = prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const set = new Set(d.childBlockedApps ?? []);
        if (blocked) set.add(packageName);
        else set.delete(packageName);
        const nextChildBlocked = Array.from(set);
        const plan = evaluateVpnPolicy(d.settings, nextChildBlocked, {
          onWifi: d.onWifi,
          foregroundPackage: null,
          nothingInFront: true,
          quotaExhausted: false,
          nowMillis: Date.now(),
        });
        return { ...d, childBlockedApps: nextChildBlocked, vpnActive: d.onWifi && plan.active };
      });
      const next = { ...prev, devices };
      return { ...next, lastDecision: updateDecision(next, deviceId, 'CHILD_BLOCKS') };
    });
  }, []);

  const setAppAlwaysAllowed = useCallback((deviceId: string, packageName: string, allowed: boolean) => {
    setState((prev) => ({
      ...prev,
      devices: prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const set = new Set(d.settings.whitelist);
        if (allowed) set.add(packageName);
        else set.delete(packageName);
        return { ...d, settings: { ...d.settings, whitelist: Array.from(set), updatedAt: Date.now() } };
      }),
    }));
  }, []);

  const setAppDailyLimit = useCallback((deviceId: string, packageName: string, limitMb: number) => {
    setState((prev) => ({
      ...prev,
      devices: prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const nextMap = { ...d.settings.perAppDataLimitsMb };
        if (limitMb > 0) nextMap[packageName] = Math.round(limitMb);
        else delete nextMap[packageName];
        return {
          ...d,
          settings: {
            ...d.settings,
            perAppDataLimitsEnabled: Object.keys(nextMap).length > 0 ? true : d.settings.perAppDataLimitsEnabled,
            perAppDataLimitsMb: nextMap,
            updatedAt: Date.now(),
          },
        };
      }),
    }));
  }, []);

  const setBlockUpdates = useCallback((deviceId: string, block: boolean) => {
    setState((prev) => ({
      ...prev,
      devices: prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const set = new Set(d.settings.blockedApps);
        for (const pkg of UPDATE_PACKAGES) {
          if (block) set.add(pkg);
          else set.delete(pkg);
        }
        return { ...d, settings: { ...d.settings, blockedApps: Array.from(set), updatedAt: Date.now() } };
      }),
    }));
  }, []);

  const toggleFeature = useCallback((deviceId: string, featureId: FeatureId, on: boolean) => {
    setState((prev) => {
      const devices = prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const nextSettings = FeatureFlags.withSwitch(d.settings, featureId, on);
        return { ...d, settings: { ...nextSettings, updatedAt: Date.now() } };
      });
      const next = { ...prev, devices };
      return { ...next, lastDecision: updateDecision(next, deviceId, 'SETTINGS') };
    });
  }, []);

  const renameDevice = useCallback((deviceId: string, name: string) => {
    const clean = name.trim();
    if (!clean) return;
    setState((prev) => ({
      ...prev,
      devices: prev.devices.map((d) => (d.deviceId === deviceId ? { ...d, displayName: clean } : d)),
    }));
  }, []);

  const removeDevice = useCallback((deviceId: string) => {
    setState((prev) => {
      const nextDevices = prev.devices.filter((d) => d.deviceId !== deviceId);
      const nextUsage = { ...prev.usageDays };
      delete nextUsage[deviceId];
      const nextApps = { ...prev.installedApps };
      delete nextApps[deviceId];
      return {
        ...prev,
        devices: nextDevices,
        usageDays: nextUsage,
        installedApps: nextApps,
        alerts: prev.alerts.filter((a) => a.deviceId !== deviceId),
      };
    });
  }, []);

  const toggleDevicePermission = useCallback(
    (
      deviceId: string,
      field: 'usageAccessGranted' | 'vpnConsent' | 'notificationsGranted' | 'batteryOk' | 'onWifi' | 'deviceAdminEnabled',
      value: boolean,
    ) => {
      setState((prev) => ({
        ...prev,
        devices: prev.devices.map((d) => {
          if (d.deviceId !== deviceId) return d;
          const updated = { ...d, [field]: value };
          if (field === 'onWifi' && !value) updated.vpnActive = false;
          if (field === 'vpnConsent' && !value) updated.vpnActive = false;
          return updated;
        }),
      }));
    },
    [],
  );

  const addTempQuota = useCallback((deviceId: string, kind: 'month' | 'day', mb: number) => {
    const nowMonth = monthKey();
    const nowDay = dateKey();
    setState((prev) => ({
      ...prev,
      devices: prev.devices.map((d) => {
        if (d.deviceId !== deviceId) return d;
        const s = { ...d.settings, updatedAt: Date.now() };
        if (kind === 'month') {
          if (mb === 0) {
            s.quotaExtraMb = 0;
            s.quotaExtraMonth = '';
          } else {
            const base = s.quotaExtraMonth === nowMonth ? s.quotaExtraMb : 0;
            s.quotaExtraMb = base + mb;
            s.quotaExtraMonth = nowMonth;
          }
        } else {
          if (mb === 0) {
            s.dailyExtraMb = 0;
            s.dailyExtraDay = '';
          } else {
            const base = s.dailyExtraDay === nowDay ? s.dailyExtraMb : 0;
            s.dailyExtraMb = base + mb;
            s.dailyExtraDay = nowDay;
          }
        }
        return { ...d, settings: s };
      }),
    }));
  }, []);

  const setParentPin = useCallback(async (pin: string) => {
    const { hash, salt } = await hashSecret(pin);
    setState((prev) => ({
      ...prev,
      session: { ...prev.session, hasPin: true },
      pinLock: { hash, salt, failedAttempts: 0, lockedUntil: 0, lockoutCount: 0 },
    }));
  }, []);

  const clearParentPin = useCallback(() => {
    setState((prev) => ({
      ...prev,
      session: { ...prev.session, hasPin: false },
      pinLock: null,
    }));
    setParentUnlocked(true);
  }, []);

  const recordPinFailure = useCallback((nextFailed: number, nextLockedUntil: number, nextLockoutCount: number) => {
    setState((prev) =>
      prev.pinLock
        ? {
            ...prev,
            pinLock: {
              ...prev.pinLock,
              failedAttempts: nextFailed,
              lockedUntil: nextLockedUntil,
              lockoutCount: nextLockoutCount,
            },
          }
        : prev,
    );
  }, []);

  const resetPinFailures = useCallback(() => {
    setState((prev) =>
      prev.pinLock
        ? { ...prev, pinLock: { ...prev.pinLock, failedAttempts: 0, lockedUntil: 0, lockoutCount: 0 } }
        : prev,
    );
  }, []);

  const setAppPassword = useCallback(async (password: string) => {
    const { hash, salt } = await hashSecret(password);
    setState((prev) => ({
      ...prev,
      appLock: {
        ...prev.appLock,
        enabled: true,
        hash,
        salt,
        failedAttempts: 0,
        lockedUntil: 0,
        lockoutCount: 0,
      },
    }));
    setAppUnlocked(true);
  }, []);

  const clearAppPassword = useCallback(() => {
    setState((prev) => ({
      ...prev,
      appLock: {
        enabled: false,
        hash: '',
        salt: '',
        failedAttempts: 0,
        lockedUntil: 0,
        lockoutCount: 0,
        biometricEnabled: false,
      },
    }));
    setAppUnlocked(true);
  }, []);

  const setAppBiometric = useCallback((enabled: boolean) => {
    setState((prev) => ({ ...prev, appLock: { ...prev.appLock, biometricEnabled: enabled } }));
  }, []);

  const recordAppLockFailure = useCallback((nextFailed: number, nextLockedUntil: number, nextLockoutCount: number) => {
    setState((prev) => ({
      ...prev,
      appLock: {
        ...prev.appLock,
        failedAttempts: nextFailed,
        lockedUntil: nextLockedUntil,
        lockoutCount: nextLockoutCount,
      },
    }));
  }, []);

  const resetAppLockFailures = useCallback(() => {
    setState((prev) => ({
      ...prev,
      appLock: { ...prev.appLock, failedAttempts: 0, lockedUntil: 0, lockoutCount: 0 },
    }));
  }, []);

  const linkEmail = useCallback((email: string) => {
    setState((prev) => ({ ...prev, pendingEmail: email.trim() }));
  }, []);

  const confirmPendingEmail = useCallback(() => {
    setState((prev) =>
      prev.pendingEmail
        ? { ...prev, linkedEmail: prev.pendingEmail, pendingEmail: null }
        : prev,
    );
  }, []);

  const cancelPendingEmail = useCallback(() => {
    setState((prev) => ({ ...prev, pendingEmail: null }));
  }, []);

  const setPreviewChild = useCallback((on: boolean) => {
    setState((prev) => ({
      ...prev,
      previewChild: on,
      previewDeviceId: on ? prev.devices.find((d) => d.role === 'child')?.deviceId ?? null : prev.previewDeviceId,
    }));
  }, []);

  const setChildDataNotices = useCallback((on: boolean) => {
    setState((prev) => ({ ...prev, childDataNotices: on }));
  }, []);

  const setCurrentSsid = useCallback((ssid: string) => {
    setState((prev) => ({ ...prev, currentSsid: ssid }));
  }, []);

  const publishUpdate = useCallback((release: Omit<UpdateRelease, 'publishedAt'>) => {
    setState((prev) => ({
      ...prev,
      publishedUpdate: { ...release, publishedAt: Date.now() },
    }));
  }, []);

  const toggleForcedUpdate = useCallback((forced: boolean) => {
    setState((prev) =>
      prev.publishedUpdate
        ? { ...prev, publishedUpdate: { ...prev.publishedUpdate, forced } }
        : prev,
    );
  }, []);

  const clearAlert = useCallback((alertId: string) => {
    setState((prev) => ({ ...prev, alerts: prev.alerts.filter((a) => a.id !== alertId) }));
  }, []);

  const addAlert = useCallback((alert: Omit<DeviceAlert, 'id' | 'createdAt'>) => {
    setState((prev) => ({
      ...prev,
      alerts: [{ ...alert, id: `alert-${Date.now()}`, createdAt: Date.now() }, ...prev.alerts],
    }));
  }, []);

  const value: AppContextValue = {
    state,
    parentDevice,
    watchedDevices,
    childDevice,
    packageMb,
    measuredMonthBytes,
    monthMeasured,
    parentUnlocked,
    appUnlocked,
    unlockParent: () => setParentUnlocked(true),
    lockParent: () => setParentUnlocked(false),
    unlockApp: () => setAppUnlocked(true),
    lockApp: () => setAppUnlocked(false),
    toggleTheme,
    refreshNow,
    createFamily,
    generatePairingCode,
    joinWithCode,
    resetPairing,
    resetAllData,
    setPackageMb,
    setRouterBalance,
    updateDeviceSettings,
    applySettingsToAll,
    setDeviceCut,
    setAllCut,
    setParentAppBlock,
    setChildAppBlock,
    setAppAlwaysAllowed,
    setAppDailyLimit,
    setBlockUpdates,
    toggleFeature,
    renameDevice,
    removeDevice,
    toggleDevicePermission,
    addTempQuota,
    setParentPin,
    clearParentPin,
    recordPinFailure,
    resetPinFailures,
    setAppPassword,
    clearAppPassword,
    setAppBiometric,
    recordAppLockFailure,
    resetAppLockFailures,
    linkEmail,
    confirmPendingEmail,
    cancelPendingEmail,
    setPreviewChild,
    setChildDataNotices,
    setCurrentSsid,
    publishUpdate,
    toggleForcedUpdate,
    clearAlert,
    addAlert,
    getDeviceUsageDays,
    getDeviceApps,
    getDeviceToday,
    getDeviceMonth,
  };

  return <AppContext.Provider value={value}>{children}</AppContext.Provider>;
};

export function useApp(): AppContextValue {
  const ctx = useContext(AppContext);
  if (!ctx) throw new Error('useApp must be used inside AppProvider');
  return ctx;
}
