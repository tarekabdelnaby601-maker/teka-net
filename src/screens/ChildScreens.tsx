import React, { useMemo, useState } from 'react';
import {
  Activity,
  BarChart3,
  BatteryCharging,
  Bell,
  Gauge,
  Home,
  LayoutGrid,
  Lock,
  Search,
  Settings,
  Shield,
  ShieldAlert,
  Smartphone,
  Wifi,
  WifiOff,
} from 'lucide-react';
import { useApp } from '../store/AppContext';
import {
  AppAvatar,
  BottomBar,
  ConfirmModal,
  DashSection,
  DividerLine,
  EmptyPanel,
  ListRow,
  NoticeCard,
  Panel,
  PrimaryButton,
  ProgressBar,
  ScreenScaffold,
  SecondaryButton,
  StatePill,
  SwitchControl,
  SwitchRow,
} from '../components/ui';
import { RingGauge, UsageBarChart } from '../components/Charts';
import {
  DailyQuota,
  UsageRangeKind,
  buildDayBars,
  buildMonthBars,
  dateKey,
  dayMonthLabel,
  formatRelative,
  formatSize,
  formatSpeedMbps,
  isEnforcingNow,
  pluralMeasuredDays,
  rangeStartOf,
  splitSize,
  topAppsFromDays,
} from '../domain';
import { APP_VERSION, BYTES_PER_MB } from '../types/models';

export type ChildRoute =
  | { name: 'home' }
  | { name: 'apps' }
  | { name: 'appDetail'; packageName: string }
  | { name: 'usage' }
  | { name: 'permissions' }
  | { name: 'settings' }
  | { name: 'selfTest' };

export const ChildHomeScreen: React.FC<{
  isPreview: boolean;
  onExitPreview: () => void;
  onNavigate: (route: ChildRoute) => void;
}> = ({ isPreview, onExitPreview, onNavigate }) => {
  const { childDevice, getDeviceToday, getDeviceMonth, getDeviceApps, state } = useApp();
  const [confirmExit, setConfirmExit] = useState(false);

  if (!childDevice) {
    return (
      <ScreenScaffold title="Teka net">
        <EmptyPanel
          icon={<Smartphone className="w-9 h-9" />}
          title="مفيش جهاز مربوط"
          body="اربط الجهاز ده بكود من الجهاز الرئيسي."
        />
      </ScreenScaffold>
    );
  }

  const today = getDeviceToday(childDevice.deviceId);
  const month = getDeviceMonth(childDevice.deviceId);
  const appsMeta = getDeviceApps(childDevice.deviceId);
  const limitMb = DailyQuota.monthLimitMb(childDevice.settings);
  const dailyMb = childDevice.settings.wifiDailyQuotaMb + DailyQuota.dayExtraMb(childDevice.settings);
  const refBytes = dailyMb > 0 ? dailyMb * BYTES_PER_MB : limitMb > 0 ? limitMb * BYTES_PER_MB : 0;
  const usedForRef = dailyMb > 0 ? today.bytes : month.bytes;
  const remainingBytes = refBytes > 0 ? Math.max(0, refBytes - usedForRef) : null;
  const progress = refBytes > 0 ? usedForRef / refBytes : 0;
  const heroClass = progress >= 1 ? 'hero-danger' : progress >= 0.8 ? 'hero-warning' : 'hero-calm';

  const todayTop = today.day?.apps.slice(0, 5) ?? [];
  const topApp = todayTop[0] ?? null;
  const isManualCut = childDevice.settings.cutMode === 'manual' && childDevice.settings.cutInternet;
  const enforce = isEnforcingNow(childDevice.settings, childDevice.childBlockedApps ?? [], month.measured ? month.bytes : null);

  const missingPerms = [
    !childDevice.usageAccessGranted,
    !childDevice.vpnConsent,
    !childDevice.notificationsGranted,
    !childDevice.batteryOk,
  ].filter(Boolean).length;

  const splitToday = splitSize(today.bytes);

  return (
    <ScreenScaffold
      title={childDevice.displayName}
      subtitle="عرض استهلاك الواي فاي على جهازك، وإيقاف التطبيقات اللي تحب توفر باقتها."
      bottomBar={
        <BottomBar
          selected="home"
          onSelect={(id) => {
            if (id === 'apps') onNavigate({ name: 'apps' });
            if (id === 'settings') onNavigate({ name: 'settings' });
          }}
          items={[
            { id: 'apps', label: 'التطبيقات', icon: <LayoutGrid className="w-5 h-5" /> },
            { id: 'home', label: 'الرئيسية', icon: <Home className="w-5 h-5" /> },
            { id: 'settings', label: 'الإعدادات', icon: <Settings className="w-5 h-5" /> },
          ]}
        />
      }
    >
      {isPreview && (
        <NoticeCard
          tone="info"
          text="دي معاينة لشاشة الطفل — بتشوف نفس اللي ظاهرله دلوقتي."
          action={
            <SecondaryButton onClick={() => setConfirmExit(true)}>
              رجوع للجهاز الرئيسي
            </SecondaryButton>
          }
        />
      )}

      <div className={`${heroClass} rounded-[24px] p-5 text-white flex flex-col items-center gap-3`}>
        <div className="text-[13px] text-white/85">استهلاك النهاردة (واي فاي)</div>
        <RingGauge progress={today.fresh ? (refBytes > 0 ? progress : 0.25) : 0} size={184}>
          {today.fresh ? (
            <>
              <div className="text-[36px] font-extrabold leading-none ltr-nums">{splitToday.value}</div>
              <div className="text-[14px] text-white/85 mt-1">{splitToday.unit}</div>
            </>
          ) : (
            <>
              <div className="text-[36px] font-extrabold leading-none">—</div>
              <div className="text-[12.5px] text-white/85 mt-1">مش متقاس</div>
            </>
          )}
        </RingGauge>
        <div className="text-[12.5px] text-white/85">
          {refBytes > 0
            ? `من ${formatSize(refBytes)} (${dailyMb > 0 ? 'اليوم' : 'الشهر'})`
            : month.measured
              ? `الشهر ده: ${formatSize(month.bytes)}`
              : 'مفيش حصة محددة'}
        </div>
      </div>

      <div className="grid grid-cols-2 gap-2.5">
        <Panel>
          <span className="text-[12px] text-[var(--text-secondary)]">فاضل</span>
          <span className="text-[19px] font-extrabold text-[var(--text-primary)] ltr-nums">
            {remainingBytes !== null && today.fresh ? formatSize(remainingBytes) : '—'}
          </span>
        </Panel>
        <Panel>
          <span className="text-[12px] text-[var(--text-secondary)]">أكبر مستهلك</span>
          <span className="text-[15.5px] font-bold text-[var(--text-primary)] truncate">
            {topApp ? topApp.label : '—'}
          </span>
        </Panel>
      </div>

      <SecondaryButton onClick={() => onNavigate({ name: 'usage' })} className="w-full">
        <BarChart3 className="w-4 h-4" />
        تفاصيل الاستهلاك
      </SecondaryButton>

      <DashSection title="أعلى 5 تطبيقات النهاردة">
        <Panel>
          {!today.fresh || todayTop.length === 0 ? (
            <div className="text-[13px] text-[var(--text-tertiary)]">
              مفيش استهلاك متقاس النهاردة.
            </div>
          ) : (
            <div className="flex flex-col gap-2">
              {todayTop.map((app) => {
                const meta = appsMeta.find((a) => a.packageName === app.packageName);
                return (
                  <button
                    key={app.packageName}
                    type="button"
                    onClick={() => onNavigate({ name: 'appDetail', packageName: app.packageName })}
                    className="flex items-center gap-3 py-1 hover:bg-[var(--sunken)]/50 rounded-[10px] px-1 cursor-pointer text-right"
                  >
                    <AppAvatar
                      initials={meta?.initials ?? app.label.slice(0, 2).toUpperCase()}
                      color={meta?.color ?? '#0E5F52'}
                      size={34}
                    />
                    <span className="flex-1 text-[14px] font-semibold text-[var(--text-primary)] truncate">
                      {app.label}
                    </span>
                    <span className="text-[13px] text-[var(--text-secondary)] ltr-nums">
                      {formatSize(app.wifiBytes)}
                    </span>
                  </button>
                );
              })}
            </div>
          )}
        </Panel>
      </DashSection>

      <DashSection title="حالة الجهاز">
        <Panel>
          <div className="flex items-center justify-between text-[13.5px]">
            <span className="text-[var(--text-secondary)]">النت</span>
            <span className="font-semibold text-[var(--text-primary)]">
              {isManualCut
                ? 'مقطوع من الجهاز الرئيسي'
                : enforce.plan.reason === 'quota'
                  ? 'الحصة خلصت'
                  : !childDevice.onWifi
                    ? 'مش متصل بواي فاي'
                    : 'النت شغال'}
            </span>
          </div>
          <DividerLine />
          <div className="flex items-center justify-between text-[13.5px]">
            <span className="text-[var(--text-secondary)]">الأذونات</span>
            <button
              type="button"
              onClick={() => onNavigate({ name: 'permissions' })}
              className="font-semibold text-[var(--accent)] cursor-pointer"
            >
              {missingPerms === 0 ? 'كلها تمام' : `ناقص ${missingPerms}`}
            </button>
          </div>
          <DividerLine />
          <div className="flex items-center justify-between text-[13.5px]">
            <span className="text-[var(--text-secondary)]">آخر مزامنة</span>
            <span className="font-semibold text-[var(--text-primary)]">
              {formatRelative(state.lastSyncAt)}
            </span>
          </div>
        </Panel>
      </DashSection>

      <ConfirmModal
        open={confirmExit}
        title="رجوع للجهاز الرئيسي؟"
        body="هتخرج من معاينة شاشة الطفل وترجع للوحة التحكم."
        confirmLabel="رجوع"
        onConfirm={() => {
          setConfirmExit(false);
          onExitPreview();
        }}
        onCancel={() => setConfirmExit(false)}
      />
    </ScreenScaffold>
  );
};

export const ChildAppsScreen: React.FC<{
  onBack: () => void;
  onNavigate: (route: ChildRoute) => void;
}> = ({ onBack, onNavigate }) => {
  const { childDevice, getDeviceApps, getDeviceMonth, setChildAppBlock } = useApp();
  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<'all' | 'blocked' | 'allowed'>('all');

  if (!childDevice) return null;

  const apps = getDeviceApps(childDevice.deviceId);
  const month = getDeviceMonth(childDevice.deviceId);
  const parentBlocked = new Set(childDevice.settings.blockedApps);
  const childBlocked = new Set(childDevice.childBlockedApps ?? []);
  const enforce = isEnforcingNow(
    childDevice.settings,
    childDevice.childBlockedApps ?? [],
    month.measured ? month.bytes : null,
  );

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return apps.filter((a) => {
      if (q && !a.label.toLowerCase().includes(q) && !a.packageName.toLowerCase().includes(q)) return false;
      const isBlocked = parentBlocked.has(a.packageName) || childBlocked.has(a.packageName);
      if (filter === 'blocked') return isBlocked;
      if (filter === 'allowed') return !isBlocked;
      return true;
    });
  }, [apps, query, filter, parentBlocked, childBlocked]);

  return (
    <ScreenScaffold
      title="التطبيقات"
      subtitle="تقدر توقف أي تطبيق بنفسك عشان توفر الباقة. التطبيقات المقفولة من الجهاز الرئيسي مينفعش تفكها من هنا."
      onBack={onBack}
      bottomBar={
        <BottomBar
          selected="apps"
          onSelect={(id) => {
            if (id === 'home') onNavigate({ name: 'home' });
            if (id === 'settings') onNavigate({ name: 'settings' });
          }}
          items={[
            { id: 'apps', label: 'التطبيقات', icon: <LayoutGrid className="w-5 h-5" /> },
            { id: 'home', label: 'الرئيسية', icon: <Home className="w-5 h-5" /> },
            { id: 'settings', label: 'الإعدادات', icon: <Settings className="w-5 h-5" /> },
          ]}
        />
      }
    >
      {enforce.enforcing && (!childDevice.vpnConsent || !childDevice.onWifi) && (
        <NoticeCard
          tone="warning"
          text={
            !childDevice.onWifi
              ? 'أنت مش متصل بواي فاي دلوقتي — الحجب بيشتغل على الواي فاي بس.'
              : 'إذن VPN مش مفعّل فالحجب مش هيطبق فعلياً على الجهاز.'
          }
          action={
            <SecondaryButton onClick={() => onNavigate({ name: 'permissions' })}>
              افتح الأذونات
            </SecondaryButton>
          }
        />
      )}

      <div className="relative">
        <Search className="w-4 h-4 text-[var(--text-tertiary)] absolute right-3 top-1/2 -translate-y-1/2" />
        <input
          type="text"
          placeholder="دوّر على تطبيق..."
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          className="w-full h-11 pr-9 pl-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--raised)] text-[14px] text-[var(--text-primary)]"
        />
      </div>

      <div className="flex gap-2">
        {([
          { id: 'all' as const, label: 'الكل' },
          { id: 'blocked' as const, label: 'المحجوب' },
          { id: 'allowed' as const, label: 'المسموح' },
        ]).map((c) => (
          <button
            key={c.id}
            type="button"
            onClick={() => setFilter(c.id)}
            className={`px-3.5 py-1.5 rounded-full text-[13px] font-semibold border cursor-pointer ${
              filter === c.id
                ? 'bg-[var(--accent)] text-[var(--on-accent)] border-[var(--accent)]'
                : 'bg-[var(--raised)] text-[var(--text-secondary)] border-[var(--hairline)]'
            }`}
          >
            {c.label}
          </button>
        ))}
      </div>

      <Panel>
        {filtered.length === 0 ? (
          <div className="text-[13px] text-[var(--text-tertiary)] text-center py-4">
            مفيش تطبيقات مطابقة للبحث.
          </div>
        ) : (
          filtered.map((app, idx) => {
            const byParent = parentBlocked.has(app.packageName);
            const byChild = childBlocked.has(app.packageName);
            return (
              <div key={app.packageName} className="flex flex-col gap-2">
                {idx > 0 && <DividerLine />}
                <div className="flex items-center gap-3 py-1">
                  <button
                    type="button"
                    onClick={() => onNavigate({ name: 'appDetail', packageName: app.packageName })}
                    className="flex items-center gap-3 flex-1 min-w-0 text-right cursor-pointer"
                  >
                    <AppAvatar initials={app.initials} color={app.color} size={36} />
                    <div className="flex-1 min-w-0">
                      <div className="text-[14.5px] font-semibold text-[var(--text-primary)] truncate">
                        {app.label}
                      </div>
                      <div className="text-[12px] text-[var(--text-tertiary)]">
                        {byParent ? 'محجوب من الجهاز الرئيسي' : byChild ? 'أنت وقفته مؤقتاً' : 'مسموح'}
                      </div>
                    </div>
                  </button>
                  {byParent ? (
                    <StatePill text="مقفول" tone="blocked" />
                  ) : (
                    <SwitchControl
                      checked={byChild}
                      onChange={(on) => setChildAppBlock(childDevice.deviceId, app.packageName, on)}
                      label={`إيقاف ${app.label}`}
                    />
                  )}
                </div>
              </div>
            );
          })
        )}
      </Panel>
    </ScreenScaffold>
  );
};

export const ChildAppDetailScreen: React.FC<{
  packageName: string;
  onBack: () => void;
}> = ({ packageName, onBack }) => {
  const { childDevice, getDeviceApps, getDeviceUsageDays, setChildAppBlock } = useApp();
  const [range, setRange] = useState<'week' | 'month' | 'year'>('week');

  if (!childDevice) return null;

  const meta = getDeviceApps(childDevice.deviceId).find((a) => a.packageName === packageName);
  const allDays = getDeviceUsageDays(childDevice.deviceId);
  const byParent = childDevice.settings.blockedApps.includes(packageName);
  const byChild = (childDevice.childBlockedApps ?? []).includes(packageName);

  const chartBars = useMemo(() => {
    const today = new Date();
    const start = rangeStartOf(range, today);
    if (range === 'year') {
      const byMonth = new Map<string, number>();
      for (const d of allDays) {
        const hit = d.apps.find((a) => a.packageName === packageName);
        if (!hit) continue;
        const mk = d.date.slice(0, 7);
        byMonth.set(mk, (byMonth.get(mk) ?? 0) + hit.wifiBytes);
      }
      return buildMonthBars(today.getFullYear(), today, byMonth);
    }
    const stored = new Map<string, number>();
    for (const d of allDays) {
      const hit = d.apps.find((a) => a.packageName === packageName);
      if (hit) stored.set(d.date, hit.wifiBytes);
    }
    return buildDayBars(start, today, stored);
  }, [allDays, packageName, range]);

  const totalBytes = chartBars.reduce((s, b) => s + (b.measured ? b.bytes : 0), 0);

  return (
    <ScreenScaffold title={meta?.label ?? packageName} onBack={onBack}>
      <Panel className="items-center text-center">
        <AppAvatar initials={meta?.initials ?? packageName.slice(0, 2).toUpperCase()} color={meta?.color ?? '#0E5F52'} size={56} />
        <div className="text-[17px] font-bold text-[var(--text-primary)]">{meta?.label ?? packageName}</div>
        <div className="text-[12px] text-[var(--text-tertiary)] ltr-nums">{packageName}</div>
      </Panel>

      {byParent ? (
        <NoticeCard
          tone="error"
          text="التطبيق ده مقفول من الجهاز الرئيسي. مينفعش تشغله من الجهاز ده."
        />
      ) : (
        <Panel>
          <SwitchRow
            title="إيقاف النت عن التطبيق ده"
            subtitle="اختياري — تقدر تشغله تاني في أي وقت"
            checked={byChild}
            onChange={(on) => setChildAppBlock(childDevice.deviceId, packageName, on)}
          />
        </Panel>
      )}

      <div className="flex gap-2">
        {([
          { id: 'week' as const, label: 'الأسبوع' },
          { id: 'month' as const, label: 'الشهر' },
          { id: 'year' as const, label: 'السنة' },
        ]).map((c) => (
          <button
            key={c.id}
            type="button"
            onClick={() => setRange(c.id)}
            className={`px-4 py-1.5 rounded-full text-[13px] font-semibold border cursor-pointer ${
              range === c.id
                ? 'bg-[var(--accent)] text-[var(--on-accent)] border-[var(--accent)]'
                : 'bg-[var(--raised)] text-[var(--text-secondary)] border-[var(--hairline)]'
            }`}
          >
            {c.label}
          </button>
        ))}
      </div>

      <Panel>
        <div className="flex items-center justify-between">
          <span className="text-[13px] text-[var(--text-secondary)]">الإجمالي</span>
          <span className="text-[18px] font-bold text-[var(--accent)] ltr-nums">{formatSize(totalBytes)}</span>
        </div>
        <UsageBarChart
          bars={chartBars.map((b) => ({ label: b.label, value: b.bytes, measured: b.measured, fullDate: b.date }))}
        />
      </Panel>
    </ScreenScaffold>
  );
};

export const UsagePanelScreen: React.FC<{ onBack: () => void }> = ({ onBack }) => {
  const { childDevice, getDeviceUsageDays, getDeviceApps } = useApp();
  const todayK = dateKey();
  const [range, setRange] = useState<UsageRangeKind>('week');
  const [fromDate, setFromDate] = useState(dateKey(rangeStartOf('month', new Date())));
  const [futureErr, setFutureErr] = useState(false);

  if (!childDevice) return null;

  const allDays = getDeviceUsageDays(childDevice.deviceId);
  const appsMeta = getDeviceApps(childDevice.deviceId);

  const today = new Date();
  const start = rangeStartOf(range, today, fromDate);
  const startK = dateKey(start);
  const inRangeDays = allDays.filter((d) => d.date >= startK && d.date <= todayK);

  const chartBars = useMemo(() => {
    if (range === 'year') {
      const byMonth = new Map<string, number>();
      for (const d of inRangeDays) {
        const mk = d.date.slice(0, 7);
        byMonth.set(mk, (byMonth.get(mk) ?? 0) + d.wifiBytes);
      }
      return buildMonthBars(today.getFullYear(), today, byMonth);
    }
    const stored = new Map<string, number>();
    for (const d of inRangeDays) stored.set(d.date, d.wifiBytes);
    return buildDayBars(start, today, stored);
  }, [range, inRangeDays, start]);

  const totalBytes = inRangeDays.reduce((s, d) => s + d.wifiBytes, 0);
  const topApps = topAppsFromDays(inRangeDays, 8);

  return (
    <ScreenScaffold title="تفاصيل الاستهلاك" onBack={onBack}>
      <div className="flex flex-wrap gap-1.5">
        {([
          { id: 'day' as UsageRangeKind, label: 'اليوم' },
          { id: 'week' as UsageRangeKind, label: 'الأسبوع' },
          { id: 'month' as UsageRangeKind, label: 'الشهر' },
          { id: 'year' as UsageRangeKind, label: 'السنة' },
          { id: 'from' as UsageRangeKind, label: 'من تاريخ' },
        ]).map((c) => (
          <button
            key={c.id}
            type="button"
            onClick={() => setRange(c.id)}
            className={`px-3.5 py-1.5 rounded-full text-[13px] font-semibold border cursor-pointer ${
              range === c.id
                ? 'bg-[var(--accent)] text-[var(--on-accent)] border-[var(--accent)]'
                : 'bg-[var(--raised)] text-[var(--text-secondary)] border-[var(--hairline)]'
            }`}
          >
            {c.label}
          </button>
        ))}
      </div>

      {range === 'from' && (
        <Panel>
          <label className="flex items-center justify-between gap-3">
            <span className="text-[13.5px] font-semibold text-[var(--text-primary)]">بداية الفترة</span>
            <input
              type="date"
              max={todayK}
              value={fromDate}
              onChange={(e) => {
                const v = e.target.value;
                if (v > todayK) {
                  setFutureErr(true);
                  return;
                }
                setFutureErr(false);
                setFromDate(v);
              }}
              className="h-10 px-3 rounded-[10px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[13px] ltr-nums text-[var(--text-primary)]"
            />
          </label>
          {futureErr && <div className="text-[12px] text-[var(--danger)]">مينفعش تختار تاريخ في المستقبل.</div>}
        </Panel>
      )}

      <Panel>
        <div className="text-[12.5px] text-[var(--text-secondary)]">إجمالي الاستهلاك (واي فاي)</div>
        <div className="text-[30px] font-extrabold text-[var(--text-primary)] ltr-nums">
          {inRangeDays.length > 0 ? formatSize(totalBytes) : '—'}
        </div>
        <div className="text-[12px] text-[var(--text-tertiary)]">
          {pluralMeasuredDays(inRangeDays.length)}
          {range === 'day' ? ` · ${dayMonthLabel(todayK)}` : ''}
        </div>
        <UsageBarChart
          bars={chartBars.map((b) => ({ label: b.label, value: b.bytes, measured: b.measured, fullDate: b.date }))}
        />
      </Panel>

      <DashSection title="حسب التطبيق">
        <Panel>
          {topApps.length === 0 ? (
            <div className="text-[13px] text-[var(--text-tertiary)]">مفيش استهلاك متقاس في الفترة دي.</div>
          ) : (
            <div className="flex flex-col gap-2.5">
              {topApps.map((app) => {
                const meta = appsMeta.find((a) => a.packageName === app.packageName);
                const maxB = Math.max(1, topApps[0].wifiBytes);
                return (
                  <div key={app.packageName} className="flex items-center gap-3">
                    <AppAvatar
                      initials={meta?.initials ?? app.label.slice(0, 2).toUpperCase()}
                      color={meta?.color ?? '#0E5F52'}
                      size={32}
                    />
                    <div className="flex-1 min-w-0 flex flex-col gap-1">
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-[13.5px] font-semibold text-[var(--text-primary)] truncate">
                          {app.label}
                        </span>
                        <span className="text-[12.5px] text-[var(--text-secondary)] ltr-nums">
                          {formatSize(app.wifiBytes)}
                        </span>
                      </div>
                      <ProgressBar fraction={app.wifiBytes / maxB} color={meta?.color ?? 'var(--accent)'} height={6} />
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </Panel>
      </DashSection>
    </ScreenScaffold>
  );
};

export const ChildPermissionsScreen: React.FC<{ onBack: () => void }> = ({ onBack }) => {
  const { childDevice, toggleDevicePermission } = useApp();
  if (!childDevice) return null;

  const items: {
    field: 'usageAccessGranted' | 'vpnConsent' | 'notificationsGranted' | 'batteryOk' | 'onWifi';
    title: string;
    subtitle: string;
    icon: React.ReactNode;
    value: boolean;
  }[] = [
    {
      field: 'usageAccessGranted',
      title: 'إذن قراءة الاستهلاك',
      subtitle: 'عشان نعرف كل تطبيق سحب كام على الواي فاي',
      icon: <BarChart3 className="w-[18px] h-[18px]" />,
      value: childDevice.usageAccessGranted,
    },
    {
      field: 'vpnConsent',
      title: 'إذن VPN المحلي',
      subtitle: 'بيشغّل الحجب على الجهاز من غير ما يبعت بياناتك بره',
      icon: <Shield className="w-[18px] h-[18px]" />,
      value: childDevice.vpnConsent,
    },
    {
      field: 'notificationsGranted',
      title: 'الإشعارات',
      subtitle: 'لتنبيهات الحصة وحالة المتابعة',
      icon: <Bell className="w-[18px] h-[18px]" />,
      value: childDevice.notificationsGranted,
    },
    {
      field: 'batteryOk',
      title: 'إعفاء البطارية',
      subtitle: 'يخلي المتابعة تفضل شغالة في الخلفية',
      icon: <BatteryCharging className="w-[18px] h-[18px]" />,
      value: childDevice.batteryOk,
    },
    {
      field: 'onWifi',
      title: 'متصل بواي فاي',
      subtitle: 'الحساب والحجب بيشتغلوا على الواي فاي فقط',
      icon: childDevice.onWifi ? <Wifi className="w-[18px] h-[18px]" /> : <WifiOff className="w-[18px] h-[18px]" />,
      value: childDevice.onWifi,
    },
  ];

  return (
    <ScreenScaffold title="الأذونات" onBack={onBack}>
      <NoticeCard
        tone="info"
        text="في نسخة المتصفح مفيش وصول لإعدادات أندرويد. تقدر تغيّر المفاتيح دي عشان تجرب أثر كل إذن على واجهة التطبيق."
      />
      <Panel>
        {items.map((item, idx) => (
          <div key={item.field} className="flex flex-col gap-2">
            {idx > 0 && <DividerLine />}
            <div className="flex items-center gap-3 py-1">
              <div className="w-9 h-9 rounded-[10px] bg-[var(--accent)]/12 text-[var(--accent)] flex items-center justify-center shrink-0">
                {item.icon}
              </div>
              <div className="flex-1 min-w-0">
                <div className="text-[14.5px] font-semibold text-[var(--text-primary)]">{item.title}</div>
                <div className="text-[12px] text-[var(--text-tertiary)]">{item.subtitle}</div>
              </div>
              <SwitchControl
                checked={item.value}
                onChange={(v) => toggleDevicePermission(childDevice.deviceId, item.field, v)}
                label={item.title}
              />
            </div>
          </div>
        ))}
      </Panel>
    </ScreenScaffold>
  );
};

export const ChildSettingsScreen: React.FC<{
  onBack: () => void;
  onNavigate: (route: ChildRoute) => void;
}> = ({ onBack, onNavigate }) => {
  const {
    state,
    childDevice,
    setCurrentSsid,
    setChildDataNotices,
  } = useApp();
  const [speedResult, setSpeedResult] = useState<number | null>(null);
  const [testingSpeed, setTestingSpeed] = useState(false);

  if (!childDevice) return null;

  const homeSsid = childDevice.settings.homeSsid.trim();
  const matchesHome = homeSsid && state.currentSsid.trim().toLowerCase() === homeSsid.toLowerCase();

  const runSpeedTest = () => {
    setTestingSpeed(true);
    setSpeedResult(null);
    window.setTimeout(() => {
      const sampleBytesPerSec = (1.8 + Math.random() * 5.2) * BYTES_PER_MB;
      setSpeedResult(sampleBytesPerSec);
      setTestingSpeed(false);
    }, 1100);
  };

  return (
    <ScreenScaffold
      title="إعدادات الجهاز"
      onBack={onBack}
      bottomBar={
        <BottomBar
          selected="settings"
          onSelect={(id) => {
            if (id === 'home') onNavigate({ name: 'home' });
            if (id === 'apps') onNavigate({ name: 'apps' });
          }}
          items={[
            { id: 'apps', label: 'التطبيقات', icon: <LayoutGrid className="w-5 h-5" /> },
            { id: 'home', label: 'الرئيسية', icon: <Home className="w-5 h-5" /> },
            { id: 'settings', label: 'الإعدادات', icon: <Settings className="w-5 h-5" /> },
          ]}
        />
      }
    >
      <Panel>
        <ListRow
          icon={<ShieldAlert className="w-[18px] h-[18px]" />}
          title="الأذونات"
          meta="فحص إذن الاستهلاك والـ VPN والإشعارات والبطارية"
          onClick={() => onNavigate({ name: 'permissions' })}
        />
        <DividerLine />
        <ListRow
          icon={<LayoutGrid className="w-[18px] h-[18px]" />}
          title="التطبيقات"
          meta="عرض أو إيقاف التطبيقات مؤقتاً"
          onClick={() => onNavigate({ name: 'apps' })}
        />
        <DividerLine />
        <ListRow
          icon={<Activity className="w-[18px] h-[18px]" />}
          title="فحص التطبيق"
          meta="عرض حالة الفحوصات وقرار الحجب"
          onClick={() => onNavigate({ name: 'selfTest' })}
        />
      </Panel>

      <DashSection title="شبكة البيت (SSID)">
        <Panel>
          <div className="flex items-center justify-between gap-2">
            <span className="text-[13.5px] text-[var(--text-secondary)]">الشبكة المحددة</span>
            <StatePill
              text={!homeSsid ? 'كل الشبكات' : matchesHome ? 'شبكة البيت' : 'شبكة تانية'}
              tone={!homeSsid ? 'neutral' : matchesHome ? 'allowed' : 'warning'}
            />
          </div>
          <label className="flex flex-col gap-1">
            <span className="text-[12px] text-[var(--text-tertiary)]">اسم الشبكة المتصلة حالياً (محاكاة)</span>
            <input
              type="text"
              dir="ltr"
              value={state.currentSsid}
              onChange={(e) => setCurrentSsid(e.target.value)}
              className="h-10 px-3 rounded-[10px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[13.5px] text-[var(--text-primary)]"
            />
          </label>
          {homeSsid && (
            <div className="text-[12px] text-[var(--text-secondary)]">
              شبكة البيت المطلوبة: <strong dir="ltr">{homeSsid}</strong>
            </div>
          )}
        </Panel>
      </DashSection>

      <DashSection title="اختبار السرعة (يدوي فقط)">
        <Panel>
          <div className="text-[12.5px] text-[var(--text-tertiary)] leading-[1.5]">
            بيتم بطلبك بس للقياس — محاكاة في نسخة المتصفح.
          </div>
          {speedResult !== null && (
            <div className="text-[24px] font-extrabold text-[var(--accent)] ltr-nums flex items-center gap-2">
              <Gauge className="w-5 h-5" />
              {formatSpeedMbps(speedResult)} MB/s
            </div>
          )}
          <PrimaryButton onClick={runSpeedTest} disabled={testingSpeed} className="w-full">
            {testingSpeed ? 'جاري القياس...' : 'اختبر السرعة دلوقتي'}
          </PrimaryButton>
        </Panel>
      </DashSection>

      <Panel>
        <SwitchRow
          title="تنبيهات الحصة"
          subtitle="إشعار لما الاستهلاك يقرب من الحد"
          checked={state.childDataNotices}
          onChange={setChildDataNotices}
        />
        <DividerLine />
        <div className="flex items-center justify-between text-[13px] text-[var(--text-tertiary)]">
          <span className="flex items-center gap-1.5">
            <Lock className="w-3.5 h-3.5" />
            نسخة التطبيق
          </span>
          <span className="ltr-nums">{APP_VERSION}</span>
        </div>
      </Panel>
    </ScreenScaffold>
  );
};
