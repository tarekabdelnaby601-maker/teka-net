import React, { useMemo, useState } from 'react';
import {
  Activity,
  BarChart3,
  Bell,
  HeartPulse,
  Home,
  Plus,
  RotateCcw,
  Settings,
  ShieldCheck,
  Sliders,
  Smartphone,
  SwitchCamera,
  Upload,
} from 'lucide-react';
import { useApp } from '../store/AppContext';
import {
  AppAvatar,
  BottomBar,
  ChildCard,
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
} from '../components/ui';
import {
  daysAgoKey,
  describeAlert,
  forecastDepletionDate,
  formatRelative,
  formatSize,
  formatTimeClock,
  topAppsFromDays,
} from '../domain';
import { BYTES_PER_MB } from '../types/models';
import { ControlCodeDialog } from './LockScreens';

export type ParentRoute =
  | { name: 'home' }
  | { name: 'pairing' }
  | { name: 'package' }
  | { name: 'device'; deviceId: string }
  | { name: 'deviceStats'; deviceId: string }
  | { name: 'deviceApps'; deviceId: string }
  | { name: 'deviceSection'; deviceId: string; section: 'quota' | 'blocking' | 'permissions' }
  | { name: 'appDetail'; deviceId: string; packageName: string }
  | { name: 'features'; deviceId: string }
  | { name: 'reports'; tab: 0 | 1 | 2 }
  | { name: 'settings' }
  | { name: 'selfTest' }
  | { name: 'update' }
  | { name: 'controlCode' };

export const ParentHomeScreen: React.FC<{
  onNavigate: (route: ParentRoute) => void;
  tab: 'family' | 'health' | 'home' | 'alerts' | 'settings';
  onTabChange: (tab: 'family' | 'health' | 'home' | 'alerts' | 'settings') => void;
}> = ({ onNavigate, tab, onTabChange }) => {
  const {
    state,
    watchedDevices,
    packageMb,
    measuredMonthBytes,
    monthMeasured,
    refreshNow,
    setDeviceCut,
    setAllCut,
    setPreviewChild,
    getDeviceUsageDays,
    getDeviceApps,
    getDeviceToday,
    getDeviceMonth,
    resetAllData,
    clearAlert,
  } = useApp();

  const [confirmCutAll, setConfirmCutAll] = useState(false);
  const [confirmReset, setConfirmReset] = useState(false);
  const [previewDialog, setPreviewDialog] = useState(false);
  const [allCutResult, setAllCutResult] = useState<{ done: number; total: number } | null>(null);

  const totalPackageBytes = packageMb * BYTES_PER_MB;
  const usageFraction = totalPackageBytes > 0 ? measuredMonthBytes / totalPackageBytes : 0;
  const heroClass =
    usageFraction >= 1 ? 'hero-danger' : usageFraction >= 0.8 ? 'hero-warning' : 'hero-calm';

  // Last 7 days top apps across all devices
  const homeTopApps = useMemo(() => {
    const floor = daysAgoKey(6);
    const items: { app: { packageName: string; label: string; wifiBytes: number }; deviceName: string; color: string; initials: string }[] = [];
    for (const dev of watchedDevices) {
      const days = getDeviceUsageDays(dev.deviceId).filter((d) => d.date >= floor);
      const appsMeta = getDeviceApps(dev.deviceId);
      const top = topAppsFromDays(days, 3);
      for (const t of top) {
        const meta = appsMeta.find((a) => a.packageName === t.packageName);
        items.push({
          app: { packageName: t.packageName, label: t.label, wifiBytes: t.wifiBytes },
          deviceName: dev.displayName,
          color: meta?.color ?? '#0E5F52',
          initials: meta?.initials ?? t.label.slice(0, 2).toUpperCase(),
        });
      }
    }
    return items.sort((a, b) => b.app.wifiBytes - a.app.wifiBytes).slice(0, 6);
  }, [watchedDevices, getDeviceUsageDays, getDeviceApps]);

  // Forecast depletion date from average daily usage in current month
  const forecastDate = useMemo(() => {
    if (packageMb <= 0 || !monthMeasured) return null;
    const elapsedDays = Math.max(1, new Date().getDate());
    const usedMb = measuredMonthBytes / BYTES_PER_MB;
    return forecastDepletionDate(packageMb, usedMb, usedMb / elapsedDays);
  }, [packageMb, monthMeasured, measuredMonthBytes]);

  // Today spike detection across watched devices
  const spikeInfo = useMemo(() => {
    const map = new Map<string, number>();
    for (const dev of watchedDevices) {
      for (const d of getDeviceUsageDays(dev.deviceId).slice(-8)) {
        map.set(d.date, (map.get(d.date) ?? 0) + d.wifiBytes);
      }
    }
    const keys = Array.from(map.keys()).sort();
    if (keys.length < 4) return null;
    const todayTotal = map.get(keys[keys.length - 1]) ?? 0;
    const prev = keys.slice(0, -1).map((k) => map.get(k) ?? 0);
    const avg = prev.reduce((a, b) => a + b, 0) / prev.length;
    if (todayTotal > 500 * BYTES_PER_MB && todayTotal > avg * 2) {
      return todayTotal;
    }
    return null;
  }, [watchedDevices, getDeviceUsageDays]);

  const deviceIssuesLine = (d: (typeof watchedDevices)[number]): string | null => {
    const missing: string[] = [];
    if (!d.usageAccessGranted) missing.push('إذن الاستخدام مقفول');
    if (!d.vpnConsent) missing.push('إذن الفلتر ناقص');
    if (!d.notificationsGranted) missing.push('التنبيهات مقفولة');
    if (missing.length === 0 && d.online) return null;
    const seen = d.lastSeenAt > 0 ? `آخر مرة ${formatRelative(d.lastSeenAt)}` : 'لسه ما اتصلش';
    return [...missing, seen].join(' · ');
  };

  const healthChecked = useMemo(() => {
    return watchedDevices
      .map((d) => {
        const issues: string[] = [];
        if (!d.usageAccessGranted) issues.push('إذن الاستخدام مقفول');
        if (!d.vpnConsent) issues.push('إذن الـ VPN مش متوافق عليه');
        if (!d.notificationsGranted) issues.push('الإشعارات مقفولة');
        const level =
          !d.usageAccessGranted || !d.vpnConsent ? 2 : issues.length > 0 || !d.online ? 1 : 0;
        return { device: d, level, issues: issues.join('، ') };
      })
      .sort((a, b) => b.level - a.level);
  }, [watchedDevices]);

  const accents = ['var(--accent)', 'var(--accent-alt)', 'var(--tile-data)', 'var(--tile-devices)'];

  return (
    <ScreenScaffold
      title="Teka net"
      subtitle={tab === 'settings' && state.family ? state.family.name : undefined}
      onRefresh={refreshNow}
      bottomBar={
        <BottomBar
          selected={tab}
          centerId="home"
          onSelect={(id) => onTabChange(id as typeof tab)}
          items={[
            { id: 'family', label: 'الأجهزة', icon: <Smartphone className="w-[21px] h-[21px]" /> },
            { id: 'health', label: 'الصحة', icon: <HeartPulse className="w-[21px] h-[21px]" /> },
            { id: 'home', label: 'الرئيسية', icon: <Home className="w-[26px] h-[26px]" /> },
            { id: 'alerts', label: 'التنبيهات', icon: <Bell className="w-[21px] h-[21px]" /> },
            { id: 'settings', label: 'الإعدادات', icon: <Settings className="w-[21px] h-[21px]" /> },
          ]}
        />
      }
    >
      {tab === 'home' && (
        <>
          <button
            type="button"
            onClick={() => onNavigate({ name: 'package' })}
            className={`${heroClass} w-full rounded-[16px] p-5 text-white flex flex-col items-center gap-2.5 press-sink cursor-pointer text-center shadow-sm`}
          >
            <span className="text-[13px] font-semibold text-white/90">المستهلك الشهر ده</span>
            <span className="text-[40px] leading-[1.15] font-extrabold ltr-nums">
              {monthMeasured ? formatSize(measuredMonthBytes) : '—'}
            </span>
            {totalPackageBytes > 0 ? (
              <>
                <div className="w-full h-2 rounded-full bg-white/25 overflow-hidden mt-1">
                  <div
                    className="h-full rounded-full bg-white transition-all duration-700"
                    style={{ width: `${Math.min(100, Math.max(0, usageFraction * 100))}%` }}
                  />
                </div>
                <div className="w-full flex items-center justify-between text-[12.5px] font-semibold text-white/95">
                  <span>الباقة {formatSize(totalPackageBytes)}</span>
                  {monthMeasured && (
                    <span>فاضل {formatSize(Math.max(0, totalPackageBytes - measuredMonthBytes))}</span>
                  )}
                </div>
              </>
            ) : (
              <span className="text-[13px] font-semibold underline underline-offset-4">حدد باقة</span>
            )}
          </button>

          <div className="grid grid-cols-2 gap-3">
            <Panel onClick={() => onTabChange('family')}>
              <span className="text-[11.5px] text-[var(--text-secondary)]">أجهزة متصلة</span>
              <span className="text-[20px] font-bold text-[var(--text-primary)] ltr-nums">
                {watchedDevices.filter((d) => d.online).length} / {watchedDevices.length}
              </span>
            </Panel>
            <Panel onClick={() => onTabChange('alerts')}>
              <span className="text-[11.5px] text-[var(--text-secondary)]">التنبيهات</span>
              <span className="text-[20px] font-bold text-[var(--text-primary)] ltr-nums">
                {state.alerts.length}
              </span>
            </Panel>
          </div>

          {homeTopApps.length > 0 && (
            <Panel>
              <div className="text-[15.5px] font-semibold text-[var(--text-primary)]">
                أعلى التطبيقات آخر 7 أيام
              </div>
              <div className="flex flex-col gap-2.5 mt-1">
                {homeTopApps.map((item, idx) => (
                  <div key={`${item.deviceName}-${item.app.packageName}-${idx}`} className="flex items-center gap-3">
                    <AppAvatar initials={item.initials} color={item.color} size={36} />
                    <div className="flex-1 min-w-0">
                      <div className="text-[14px] font-semibold text-[var(--text-primary)] truncate">
                        {item.app.label}
                      </div>
                      <div className="text-[11.5px] text-[var(--text-tertiary)] truncate">
                        {item.deviceName}
                      </div>
                    </div>
                    <span className="text-[13px] font-semibold text-[var(--text-secondary)] ltr-nums whitespace-nowrap">
                      {formatSize(item.app.wifiBytes)}
                    </span>
                  </div>
                ))}
              </div>
            </Panel>
          )}
        </>
      )}

      {tab === 'family' && (
        <>
          {forecastDate && (
            <NoticeCard
              tone="warning"
              text={`على المعدل ده، الباقة تخلص حوالي ${forecastDate}. ده حساب على اللي التليفونات قاسته، والتطبيق مش بيقفل عليه حاجة.`}
            />
          )}

          {watchedDevices.length === 0 ? (
            <EmptyPanel
              icon={<Smartphone className="w-10 h-10" />}
              title="الأجهزة"
              body="اعمل كود واربط تليفونات العيلة واحد ورا التاني."
              action={
                <PrimaryButton onClick={() => onNavigate({ name: 'pairing' })}>
                  <Plus className="w-4 h-4" />
                  كود ربط جديد
                </PrimaryButton>
              }
            />
          ) : (
            <>
              <div className="flex items-center justify-between">
                <span className="text-[13px] font-semibold text-[var(--text-secondary)]">الأجهزة</span>
                <button
                  type="button"
                  onClick={() => onNavigate({ name: 'pairing' })}
                  className="text-[13px] font-semibold text-[var(--accent)] hover:underline cursor-pointer flex items-center gap-1"
                >
                  <Plus className="w-4 h-4" />
                  كود ربط جديد
                </button>
              </div>

              <div className="flex flex-col gap-3">
                {watchedDevices.map((dev, index) => {
                  const today = getDeviceToday(dev.deviceId);
                  const month = getDeviceMonth(dev.deviceId);
                  const isCut = dev.settings.cutMode === 'manual' && dev.settings.cutInternet;
                  const protectedNow = dev.monitoringActive || dev.vpnActive;
                  const quotaBytes = dev.settings.wifiQuotaMb * BYTES_PER_MB;
                  const fraction = quotaBytes > 0 ? month.bytes / quotaBytes : 0;

                  return (
                    <div key={dev.deviceId} className="flex flex-col gap-1.5">
                      <ChildCard
                        initial={dev.displayName.slice(0, 1)}
                        name={dev.displayName}
                        today={today.fresh ? `النهاردة ${formatSize(today.bytes)}` : 'النهاردة مش متقاس'}
                        stateLabel={isCut ? 'محجوب' : protectedNow ? 'مفعّل' : 'متوقف'}
                        stateTone={isCut ? 'blocked' : protectedNow ? 'allowed' : 'warning'}
                        online={dev.online}
                        accent={accents[index % accents.length]}
                        detail={deviceIssuesLine(dev)}
                        cut={isCut}
                        onClick={() => onNavigate({ name: 'device', deviceId: dev.deviceId })}
                        onToggleCut={() => setDeviceCut(dev.deviceId, !isCut)}
                      />
                      {quotaBytes > 0 && month.measured && (
                        <div className="px-1 flex flex-col gap-1">
                          <div className="text-[12px] text-[var(--text-secondary)]">
                            فاضل {formatSize(Math.max(0, quotaBytes - month.bytes))} من {formatSize(quotaBytes)}
                          </div>
                          <ProgressBar
                            fraction={fraction}
                            color={
                              fraction >= 0.9
                                ? 'var(--danger)'
                                : fraction >= 0.7
                                  ? 'var(--warning)'
                                  : 'var(--positive)'
                            }
                          />
                        </div>
                      )}
                    </div>
                  );
                })}
              </div>

              {spikeInfo && (
                <NoticeCard
                  tone="warning"
                  text={`استهلاك غير معتاد النهارده: ${formatSize(spikeInfo)}`}
                />
              )}

              <div className="grid grid-cols-2 gap-2.5 pt-1">
                <PrimaryButton danger onClick={() => setConfirmCutAll(true)}>
                  اقطع النت عن الكل
                </PrimaryButton>
                <SecondaryButton
                  onClick={() => {
                    const res = setAllCut(false);
                    setAllCutResult(res);
                  }}
                >
                  رجّع النت للكل
                </SecondaryButton>
              </div>

              {allCutResult && (
                <NoticeCard
                  tone="info"
                  text={`الأمر اتبعت لـ ${allCutResult.done} من ${allCutResult.total} جهاز`}
                />
              )}

              {state.cutLog.length > 0 && (
                <Panel>
                  <div className="text-[15px] font-semibold text-[var(--text-primary)]">آخر الأوامر</div>
                  <div className="flex flex-col gap-1">
                    {state.cutLog.slice(0, 5).map((entry) => (
                      <div key={entry.id} className="text-[12.5px] text-[var(--text-secondary)]">
                        <span className="ltr-nums">{formatTimeClock(entry.timestamp)}</span>
                        {' · '}
                        <span>{entry.cut ? 'قطع النت' : 'رجّع النت'}</span>
                        {' · '}
                        <span>{entry.target}</span>
                      </div>
                    ))}
                  </div>
                </Panel>
              )}
            </>
          )}

          <ConfirmModal
            open={confirmCutAll}
            title="اقطع النت عن الكل"
            body="الواي فاي هيتقطع عن كل أجهزة العيلة لحد ما ترجّعه."
            confirmLabel="اقطع النت عن الكل"
            danger
            onCancel={() => setConfirmCutAll(false)}
            onConfirm={() => {
              setConfirmCutAll(false);
              const res = setAllCut(true);
              setAllCutResult(res);
            }}
          />
        </>
      )}

      {tab === 'health' && (
        <>
          {watchedDevices.length === 0 ? (
            <EmptyPanel
              icon={<HeartPulse className="w-10 h-10" />}
              title="صحة الأجهزة"
              body="اعمل كود واربط تليفونات العيلة واحد ورا التاني."
            />
          ) : (
            <>
              {healthChecked.some((h) => h.level > 0) ? (
                <div className="text-[13px] font-semibold text-[var(--text-secondary)] px-1">
                  {healthChecked.filter((h) => h.level > 0).length} محتاج تصرف
                </div>
              ) : (
                <NoticeCard tone="info" text="كل الأجهزة سليمة." />
              )}

              <Panel>
                {healthChecked.map((h, i) => (
                  <React.Fragment key={h.device.deviceId}>
                    {i > 0 && <DividerLine />}
                    <ListRow
                      icon={<Smartphone className="w-4 h-4" />}
                      title={h.device.displayName}
                      meta={
                        h.issues ||
                        (h.level === 0 ? 'كل الصلاحيات شغالة' : deviceIssuesLine(h.device))
                      }
                      pill={{
                        text: h.level === 2 ? 'واقع' : h.level === 1 ? 'تحذير' : 'سليم',
                        tone: h.level === 2 ? 'blocked' : h.level === 1 ? 'warning' : 'allowed',
                      }}
                      onClick={() => onNavigate({ name: 'device', deviceId: h.device.deviceId })}
                    />
                  </React.Fragment>
                ))}
              </Panel>

              {healthChecked.find((h) => h.level > 0) && (
                <PrimaryButton
                  onClick={() =>
                    onNavigate({
                      name: 'deviceSection',
                      deviceId: healthChecked.find((h) => h.level > 0)!.device.deviceId,
                      section: 'permissions',
                    })
                  }
                >
                  إزاي أصلح {healthChecked.find((h) => h.level > 0)!.device.displayName}
                </PrimaryButton>
              )}
            </>
          )}
        </>
      )}

      {tab === 'alerts' && (
        <>
          {state.alerts.length === 0 ? (
            <EmptyPanel
              icon={<Bell className="w-10 h-10" />}
              title="مفيش تنبيهات"
              body="لما يحصل حاجة على أجهزة العيلة هتلاقيها هنا."
            />
          ) : (
            <div className="flex flex-col gap-2.5">
              {state.alerts.slice(0, 30).map((alert) => {
                const isDanger = [
                  'quotaExhausted',
                  'vpnStopped',
                  'usageAccessRevoked',
                  'childBlocksLost',
                  'monitoringRefused',
                ].includes(alert.kind);
                return (
                  <Panel key={alert.id}>
                    <div className="flex items-start gap-3">
                      <Bell
                        className="w-5 h-5 shrink-0 mt-0.5"
                        style={{ color: isDanger ? 'var(--danger)' : 'var(--warning)' }}
                      />
                      <div className="flex-1 min-w-0">
                        <div className="text-[14px] font-medium text-[var(--text-primary)] leading-[1.5]">
                          {describeAlert(alert)}
                        </div>
                        <div className="text-[11.5px] text-[var(--text-tertiary)] mt-0.5">
                          {formatRelative(alert.createdAt)}
                        </div>
                      </div>
                      <button
                        type="button"
                        onClick={() => clearAlert(alert.id)}
                        className="text-[11.5px] text-[var(--text-tertiary)] hover:text-[var(--danger)] cursor-pointer shrink-0"
                      >
                        مسح
                      </button>
                    </div>
                  </Panel>
                );
              })}
            </div>
          )}
        </>
      )}

      {tab === 'settings' && (
        <div className="flex flex-col gap-4">
          <DashSection title="الحساب والأمان" accent="var(--accent)">
            <Panel>
              <ListRow
                icon={<Settings className="w-4 h-4" />}
                title="الإعدادات"
                meta="الإيميل، القفل، الدور، التشخيص"
                onClick={() => onNavigate({ name: 'settings' })}
              />
            </Panel>
          </DashSection>

          <DashSection title="التقارير" accent="var(--tile-package)">
            <Panel>
              <ListRow
                icon={<BarChart3 className="w-4 h-4" />}
                iconColor="var(--tile-package)"
                title="التقارير"
                meta="تقرير الأسبوع، الملخص، متوسط السرعة"
                onClick={() => onNavigate({ name: 'reports', tab: 0 })}
              />
            </Panel>
          </DashSection>

          <DashSection title="الجهاز والتحكم" accent="var(--tile-devices)">
            <Panel>
              <ListRow
                icon={<SwitchCamera className="w-4 h-4" />}
                iconColor="var(--tile-devices)"
                title="وضع الطفل للتجربة"
                meta={
                  state.previewChild
                    ? 'التطبيق دلوقتي على وضع الطفل. اضغط عشان ترجع لوضع الجهاز الرئيسي'
                    : 'جرب التطبيق زي ما التليفون التابع هيشوفه، من غير جهاز تاني'
                }
                onClick={() => setPreviewDialog(true)}
              />
              <DividerLine />
              <ListRow
                icon={<Upload className="w-4 h-4" />}
                iconColor="var(--tile-devices)"
                title="تحديث التطبيق"
                meta={
                  state.publishedUpdate
                    ? `نسخة ${state.publishedUpdate.versionName} منشورة`
                    : 'نشر نسخة جديدة للعيلة'
                }
                onClick={() => onNavigate({ name: 'update' })}
              />
              <DividerLine />
              <ListRow
                icon={<Sliders className="w-4 h-4" />}
                iconColor="var(--tile-devices)"
                title="الميزات"
                meta={
                  watchedDevices.length > 0
                    ? 'مفتاح لكل ميزة تشتغل أو تتقفل'
                    : 'مفيش جهاز متصل'
                }
                disabled={watchedDevices.length === 0}
                onClick={
                  watchedDevices.length > 0
                    ? () => onNavigate({ name: 'features', deviceId: watchedDevices[0].deviceId })
                    : undefined
                }
              />
              <DividerLine />
              <ListRow
                icon={<Activity className="w-4 h-4" />}
                iconColor="var(--tile-devices)"
                title="الباقة"
                meta="حصة الشهر وفاضل منها"
                onClick={() => onNavigate({ name: 'package' })}
              />
            </Panel>
          </DashSection>

          <DashSection title="التشخيص" accent="var(--tile-chart)">
            <Panel>
              <ListRow
                icon={<ShieldCheck className="w-4 h-4" />}
                iconColor="var(--tile-chart)"
                title="تجربة وتشخيص"
                meta="اختبار التطبيق"
                onClick={() => onNavigate({ name: 'selfTest' })}
              />
            </Panel>
          </DashSection>

          <Panel>
            <ListRow
              icon={<RotateCcw className="w-4 h-4" />}
              iconColor="var(--danger)"
              title="إعادة ضبط التطبيق"
              meta="يرجّع بيانات التجربة للحالة الأولى على المتصفح ده"
              onClick={() => setConfirmReset(true)}
            />
          </Panel>

          <ConfirmModal
            open={confirmReset}
            title="إعادة ضبط التطبيق"
            body="هيرجّع بيانات العيلة التجريبية للحالة الأصلية على المتصفح ده."
            confirmLabel="امسح وابدأ من جديد"
            danger
            onCancel={() => setConfirmReset(false)}
            onConfirm={() => {
              setConfirmReset(false);
              resetAllData();
              onTabChange('home');
            }}
          />

          <ControlCodeDialog
            open={previewDialog}
            entering={!state.previewChild}
            onCancel={() => setPreviewDialog(false)}
            onConfirm={() => {
              setPreviewDialog(false);
              setPreviewChild(!state.previewChild);
            }}
          />
        </div>
      )}
    </ScreenScaffold>
  );
};
