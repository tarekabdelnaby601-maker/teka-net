import React, { useMemo, useState } from 'react';
import {
  BarChart3,
  Check,
  Clock,
  Edit3,
  LayoutGrid,
  PieChart,
  Search,
  Shield,
  Sliders,
  Trash2,
  Wifi,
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
import { UsageBarChart } from '../components/Charts';
import {
  DailyQuota,
  FeatureFlags,
  UPDATE_PACKAGES,
  buildDayBars,
  buildMonthBars,
  dayMonthLabel,
  formatRelative,
  formatSize,
  rangeStartOf,
  topAppsFromDays,
} from '../domain';
import { BYTES_PER_MB, FeatureId, SWITCHABLE_FEATURES } from '../types/models';
import { ParentRoute } from './ParentHomeScreen';

// Safe alias for icons that exist in lucide-react
const IconApps = LayoutGrid;
const IconData = PieChart;
const IconTimeline = Clock;

export const ChildDetailScreen: React.FC<{
  deviceId: string;
  onBack: () => void;
  onNavigate: (route: ParentRoute) => void;
}> = ({ deviceId, onBack, onNavigate }) => {
  const {
    state,
    getDeviceToday,
    getDeviceMonth,
    getDeviceApps,
    setDeviceCut,
    renameDevice,
    removeDevice,
    setBlockUpdates,
    updateDeviceSettings,
  } = useApp();

  const device = state.devices.find((d) => d.deviceId === deviceId);
  const [tab, setTab] = useState<'overview' | 'timeline' | 'rules'>('overview');
  const [renameDraft, setRenameDraft] = useState(device?.displayName ?? '');
  const [renameSaved, setRenameSaved] = useState(false);
  const [confirmRemove, setConfirmRemove] = useState(false);
  const [ssidDraft, setSsidDraft] = useState(device?.settings.homeSsid ?? '');
  const [ssidSaved, setSsidSaved] = useState(false);

  if (!device) {
    return (
      <ScreenScaffold title="تفاصيل الجهاز" onBack={onBack}>
        <EmptyPanel
          icon={<Shield className="w-9 h-9" />}
          title="الجهاز مش موجود"
          body="ممكن يكون اتشال من العيلة."
        />
      </ScreenScaffold>
    );
  }

  const today = getDeviceToday(deviceId);
  const month = getDeviceMonth(deviceId);
  const appsMeta = getDeviceApps(deviceId);
  const isCut = device.settings.cutMode === 'manual' && device.settings.cutInternet;
  const quotaMb = DailyQuota.monthLimitMb(device.settings);
  const quotaBytes = quotaMb * BYTES_PER_MB;
  const updatesBlocked = UPDATE_PACKAGES.every((p) => device.settings.blockedApps.includes(p));

  const todayTopApps = today.day?.apps.slice(0, 5) ?? [];

  return (
    <ScreenScaffold
      title={device.displayName}
      subtitle={`${device.deviceModel} · أندرويد ${device.androidRelease} · ${device.appVersion}`}
      onBack={onBack}
      bottomBar={
        <BottomBar
          selected={tab}
          onSelect={(id) => setTab(id as typeof tab)}
          items={[
            { id: 'overview', label: 'نظرة عامة', icon: <IconData className="w-5 h-5" /> },
            { id: 'timeline', label: 'الخط الزمني', icon: <IconTimeline className="w-5 h-5" /> },
            { id: 'rules', label: 'القواعد', icon: <Shield className="w-5 h-5" /> },
          ]}
        />
      }
    >
      {!device.online && (
        <NoticeCard
          tone="warning"
          text="الجهاز مش متصل دلوقتي. اللي شايفه آخر حاجة معروفة عنه، والتعديلات هتوصل أول ما يرجع."
        />
      )}

      {tab === 'overview' && (
        <>
          <PrimaryButton danger={!isCut} onClick={() => setDeviceCut(deviceId, !isCut)} className="w-full">
            <Wifi className="w-4 h-4" />
            {isCut ? 'رجّع النت' : 'اقطع النت'}
          </PrimaryButton>

          <Panel>
            <span className="text-[12px] text-[var(--text-secondary)]">النهاردة</span>
            <div className="flex items-baseline justify-between gap-2">
              <span className="text-[32px] font-extrabold text-[var(--text-primary)] ltr-nums">
                {today.fresh ? formatSize(today.bytes) : '—'}
              </span>
              <StatePill
                text={isCut ? 'محجوب' : device.vpnActive ? 'مفعّل' : 'النت شغال'}
                tone={isCut ? 'blocked' : device.vpnActive ? 'allowed' : 'neutral'}
              />
            </div>
            {quotaBytes > 0 && month.measured && (
              <>
                <div className="text-[12.5px] text-[var(--text-secondary)]">
                  الشهر: {formatSize(month.bytes)} من {formatSize(quotaBytes)}
                </div>
                <ProgressBar
                  fraction={month.bytes / quotaBytes}
                  color={month.bytes / quotaBytes >= 0.9 ? 'var(--danger)' : month.bytes / quotaBytes >= 0.7 ? 'var(--warning)' : 'var(--accent)'}
                />
              </>
            )}
          </Panel>

          <div className="grid grid-cols-2 gap-2.5">
            <SecondaryButton onClick={() => onNavigate({ name: 'deviceApps', deviceId })}>
              <IconApps className="w-4 h-4" />
              كل التطبيقات
            </SecondaryButton>
            <SecondaryButton onClick={() => onNavigate({ name: 'deviceStats', deviceId })}>
              <BarChart3 className="w-4 h-4" />
              الإحصائيات
            </SecondaryButton>
          </div>

          <Panel>
            <div className="text-[15px] font-semibold text-[var(--text-primary)]">أعلى التطبيقات النهاردة</div>
            {todayTopApps.length === 0 ? (
              <div className="text-[13px] text-[var(--text-tertiary)]">مفيش استهلاك متقاس في الفترة دي.</div>
            ) : (
              <div className="flex flex-col gap-2">
                {todayTopApps.map((app) => {
                  const meta = appsMeta.find((a) => a.packageName === app.packageName);
                  return (
                    <button
                      key={app.packageName}
                      type="button"
                      onClick={() => onNavigate({ name: 'appDetail', deviceId, packageName: app.packageName })}
                      className="flex items-center gap-3 py-1 hover:bg-[var(--sunken)]/50 rounded-[10px] px-1 cursor-pointer text-right"
                    >
                      <AppAvatar initials={meta?.initials ?? app.label.slice(0, 2).toUpperCase()} color={meta?.color ?? '#0E5F52'} size={34} />
                      <span className="flex-1 text-[14px] font-semibold text-[var(--text-primary)] truncate">{app.label}</span>
                      <span className="text-[13px] text-[var(--text-secondary)] ltr-nums">{formatSize(app.wifiBytes)}</span>
                    </button>
                  );
                })}
              </div>
            )}
          </Panel>

          <Panel>
            <div className="text-[15px] font-semibold text-[var(--text-primary)] flex items-center gap-2">
              <Edit3 className="w-4 h-4 text-[var(--accent)]" />
              تغيير اسم الجهاز
            </div>
            <div className="flex gap-2">
              <input
                type="text"
                value={renameDraft}
                onChange={(e) => {
                  setRenameDraft(e.target.value);
                  setRenameSaved(false);
                }}
                className="flex-1 h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[14px] text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
              />
              <SecondaryButton
                onClick={() => {
                  renameDevice(deviceId, renameDraft);
                  setRenameSaved(true);
                }}
              >
                حفظ
              </SecondaryButton>
            </div>
            {renameSaved && <div className="text-[12px] text-[var(--positive)]">الاسم اتغير.</div>}
          </Panel>
        </>
      )}

      {tab === 'timeline' && (
        <>
          <Panel>
            <div className="text-[15px] font-semibold text-[var(--text-primary)]">
              التطبيقات المحجوبة على {device.displayName}
            </div>
            {device.settings.blockedApps.length === 0 && (device.childBlockedApps?.length ?? 0) === 0 ? (
              <div className="text-[13px] text-[var(--text-tertiary)]">مفيش حاجة محجوبة النهاردة.</div>
            ) : (
              <div className="flex flex-col gap-2">
                {device.settings.blockedApps.map((pkg) => {
                  const meta = appsMeta.find((a) => a.packageName === pkg);
                  return (
                    <ListRow
                      key={`p-${pkg}`}
                      icon={<AppAvatar initials={meta?.initials ?? pkg.slice(0, 2).toUpperCase()} color={meta?.color ?? '#A3201D'} size={32} />}
                      title={meta?.label ?? pkg}
                      meta="محجوب من الجهاز الرئيسي"
                      pill={{ text: 'محجوب', tone: 'blocked' }}
                      onClick={() => onNavigate({ name: 'appDetail', deviceId, packageName: pkg })}
                    />
                  );
                })}
                {(device.childBlockedApps ?? []).map((pkg) => {
                  const meta = appsMeta.find((a) => a.packageName === pkg);
                  return (
                    <ListRow
                      key={`c-${pkg}`}
                      icon={<AppAvatar initials={meta?.initials ?? pkg.slice(0, 2).toUpperCase()} color={meta?.color ?? '#8A4B00'} size={32} />}
                      title={meta?.label ?? pkg}
                      meta="محجوب على الجهاز ده بنفسه"
                      pill={{ text: 'ذاتي', tone: 'warning' }}
                      onClick={() => onNavigate({ name: 'appDetail', deviceId, packageName: pkg })}
                    />
                  );
                })}
              </div>
            )}
          </Panel>

          <Panel>
            <div className="text-[15px] font-semibold text-[var(--text-primary)]">حالة الجهاز</div>
            <div className="text-[13px] text-[var(--text-secondary)]">
              آخر اتصال: {formatRelative(device.lastSeenAt)}
            </div>
            <div className="text-[13px] text-[var(--text-secondary)]">
              الشبكة: {device.onWifi ? 'متوصل بالواي فاي' : 'مش على الواي فاي'}
            </div>
          </Panel>
        </>
      )}

      {tab === 'rules' && (
        <>
          <div className="grid grid-cols-2 gap-3">
            {[
              {
                title: 'حجب التطبيقات',
                body: 'اختار تطبيقات تتقفل على الجهاز.',
                configured: device.settings.blockedApps.length > 0,
                onClick: () => onNavigate({ name: 'deviceSection', deviceId, section: 'blocking' }),
              },
              {
                title: 'الباقة والحدود',
                body: 'الباقة الشهرية وحد الاستهلاك.',
                configured: FeatureFlags.quotaOn(device.settings),
                onClick: () => onNavigate({ name: 'deviceSection', deviceId, section: 'quota' }),
              },
              {
                title: 'تطبيقات الجهاز',
                body: 'كل التطبيقات وحالتها.',
                configured: true,
                onClick: () => onNavigate({ name: 'deviceApps', deviceId }),
              },
              {
                title: 'الأذونات',
                body: 'وصول الاستخدام والفلتر.',
                configured: device.usageAccessGranted && device.vpnConsent,
                onClick: () => onNavigate({ name: 'deviceSection', deviceId, section: 'permissions' }),
              },
            ].map((card) => (
              <button
                key={card.title}
                type="button"
                onClick={card.onClick}
                className="rounded-[16px] bg-[var(--raised)] border border-[var(--hairline)] p-3.5 flex flex-col gap-1.5 text-right press-sink cursor-pointer hover:border-[var(--accent)]/40"
              >
                <div className="flex items-center justify-between">
                  <span className="text-[14.5px] font-semibold text-[var(--text-primary)]">{card.title}</span>
                  {card.configured && (
                    <span className="w-5 h-5 rounded-full bg-[var(--positive)]/18 text-[var(--positive)] flex items-center justify-center">
                      <Check className="w-3 h-3" />
                    </span>
                  )}
                </div>
                <span className="text-[12px] text-[var(--text-tertiary)] leading-[1.45]">{card.body}</span>
              </button>
            ))}
          </div>

          <Panel>
            <SwitchRow
              title="حجب التحديثات والنسخ الاحتياطي"
              subtitle="المتجر وصور Google وDrive وسحابة شاومي."
              checked={updatesBlocked}
              onChange={(on) => setBlockUpdates(deviceId, on)}
            />
          </Panel>

          <Panel>
            <ListRow
              icon={<Sliders className="w-4 h-4" />}
              title="التحكم في الميزات"
              meta="مفاتيح تشغيل وقفل كل ميزة للجهاز ده"
              onClick={() => onNavigate({ name: 'features', deviceId })}
            />
          </Panel>

          <Panel>
            <div className="text-[14.5px] font-semibold text-[var(--text-primary)]">
              التحكم على شبكة البيت بس
            </div>
            <p className="text-[12px] text-[var(--text-tertiary)] leading-[1.5]">
              اكتب اسم الواي فاي بالظبط. سيبه فاضي عشان يشتغل على أي واي فاي.
            </p>
            <div className="flex gap-2">
              <input
                type="text"
                value={ssidDraft}
                placeholder="مثلاً: Hosny_Home_5G"
                onChange={(e) => {
                  setSsidDraft(e.target.value);
                  setSsidSaved(false);
                }}
                className="flex-1 h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[14px] ltr-nums text-[var(--text-primary)]"
              />
              <SecondaryButton
                onClick={() => {
                  updateDeviceSettings(deviceId, { homeSsid: ssidDraft.trim() });
                  setSsidSaved(true);
                }}
              >
                حفظ
              </SecondaryButton>
            </div>
            {ssidSaved && <div className="text-[12px] text-[var(--positive)]">اتحفظ.</div>}
          </Panel>

          <Panel>
            <ListRow
              icon={<Trash2 className="w-4 h-4" />}
              iconColor="var(--danger)"
              title="إزالة الجهاز"
              meta="الجهاز يخرج من العيلة خالص"
              onClick={() => setConfirmRemove(true)}
            />
          </Panel>

          <ConfirmModal
            open={confirmRemove}
            title="أشيل الجهاز من العيلة؟"
            body={`${device.displayName} هيتشال من العيلة، وأرقامه وتنبيهاته هتختفي من لوحة التحكم.`}
            confirmLabel="إزالة الجهاز"
            danger
            onCancel={() => setConfirmRemove(false)}
            onConfirm={() => {
              setConfirmRemove(false);
              removeDevice(deviceId);
              onBack();
            }}
          />
        </>
      )}
    </ScreenScaffold>
  );
};

export const DeviceSectionScreen: React.FC<{
  deviceId: string;
  section: 'quota' | 'blocking' | 'permissions';
  onBack: () => void;
}> = ({ deviceId, section, onBack }) => {
  const {
    state,
    updateDeviceSettings,
    addTempQuota,
    toggleDevicePermission,
  } = useApp();
  const device = state.devices.find((d) => d.deviceId === deviceId);

  const [quotaEnabled, setQuotaEnabled] = useState(device?.settings.wifiQuotaEnabled ?? false);
  const [quotaMb, setQuotaMb] = useState(device?.settings.wifiQuotaMb ?? 0);
  const [dailyMb, setDailyMb] = useState(device?.settings.wifiDailyQuotaMb ?? 0);
  const [carryOver, setCarryOver] = useState(device?.settings.wifiCarryOver ?? false);
  const [quotaAction, setQuotaAction] = useState<'alert' | 'blockAll'>(device?.settings.wifiQuotaAction ?? 'alert');
  const [foregroundOnly, setForegroundOnly] = useState(device?.settings.foregroundOnly ?? false);
  const [saved, setSaved] = useState(false);

  if (!device) return null;

  const title =
    section === 'quota' ? 'حصة الواي فاي' : section === 'blocking' ? 'الحجب' : 'فحص الإعداد';

  return (
    <ScreenScaffold title={title} subtitle={device.displayName} onBack={onBack}>
      {section === 'quota' && (
        <>
          <Panel>
            <SwitchRow
              title="حصة شهرية"
              checked={quotaEnabled}
              onChange={(v) => {
                setQuotaEnabled(v);
                setSaved(false);
              }}
            />
            <label className="flex flex-col gap-1">
              <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">الحصة بالميجا</span>
              <input
                type="number"
                value={quotaMb}
                onChange={(e) => {
                  setQuotaMb(Math.max(0, Number(e.target.value) || 0));
                  setSaved(false);
                }}
                className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] ltr-nums text-[var(--text-primary)]"
              />
            </label>
            <label className="flex flex-col gap-1">
              <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">
                حصة اليوم بالميجا (0 يعني مفيش)
              </span>
              <input
                type="number"
                value={dailyMb}
                onChange={(e) => {
                  setDailyMb(Math.max(0, Number(e.target.value) || 0));
                  setSaved(false);
                }}
                className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] ltr-nums text-[var(--text-primary)]"
              />
            </label>
            <SwitchRow
              title="رحّل الباقي لبكرة"
              checked={carryOver}
              onChange={(v) => {
                setCarryOver(v);
                setSaved(false);
              }}
            />
            <div className="flex flex-col gap-1.5">
              <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">لما الحصة تخلص</span>
              <div className="grid grid-cols-2 gap-2 p-1 rounded-[12px] bg-[var(--sunken)]">
                <button
                  type="button"
                  onClick={() => { setQuotaAction('alert'); setSaved(false); }}
                  className={`py-2 rounded-[9px] text-[13px] font-semibold cursor-pointer ${
                    quotaAction === 'alert' ? 'bg-[var(--raised)] text-[var(--text-primary)] shadow-sm' : 'text-[var(--text-secondary)]'
                  }`}
                >
                  تنبيه بس
                </button>
                <button
                  type="button"
                  onClick={() => { setQuotaAction('blockAll'); setSaved(false); }}
                  className={`py-2 rounded-[9px] text-[13px] font-semibold cursor-pointer ${
                    quotaAction === 'blockAll' ? 'bg-[var(--raised)] text-[var(--text-primary)] shadow-sm' : 'text-[var(--text-secondary)]'
                  }`}
                >
                  قفل الكل
                </button>
              </div>
            </div>
            <PrimaryButton
              onClick={() => {
                updateDeviceSettings(deviceId, {
                  wifiQuotaEnabled: quotaEnabled,
                  wifiQuotaMb: quotaMb,
                  wifiDailyQuotaMb: dailyMb,
                  wifiCarryOver: carryOver,
                  wifiQuotaAction: quotaAction,
                });
                setSaved(true);
              }}
            >
              حفظ
            </PrimaryButton>
            {saved && <NoticeCard tone="info" text="اتحفظ" />}
          </Panel>

          <Panel>
            <div className="text-[15px] font-semibold text-[var(--text-primary)]">زيادة مؤقتة</div>
            <div className="flex flex-wrap gap-2">
              <SecondaryButton onClick={() => addTempQuota(deviceId, 'day', 500)}>
                زود 500 ميجا للنهارده
              </SecondaryButton>
              <SecondaryButton onClick={() => addTempQuota(deviceId, 'month', 1000)}>
                زود 1000 ميجا للشهر
              </SecondaryButton>
            </div>
            {DailyQuota.dayExtraMb(device.settings) > 0 && (
              <button
                type="button"
                onClick={() => addTempQuota(deviceId, 'day', 0)}
                className="text-[12.5px] text-[var(--accent)] hover:underline text-right cursor-pointer"
              >
                الزيادة الحالية للنهارده {DailyQuota.dayExtraMb(device.settings)} ميجا، دوس للإلغاء
              </button>
            )}
            {DailyQuota.monthExtraMb(device.settings) > 0 && (
              <button
                type="button"
                onClick={() => addTempQuota(deviceId, 'month', 0)}
                className="text-[12.5px] text-[var(--accent)] hover:underline text-right cursor-pointer"
              >
                الزيادة الحالية للشهر {DailyQuota.monthExtraMb(device.settings)} ميجا، دوس للإلغاء
              </button>
            )}
          </Panel>
        </>
      )}

      {section === 'blocking' && (
        <Panel>
          <SwitchRow
            title="إنترنت للتطبيق اللي قدام بس"
            subtitle="لما يتفعّل، الإنترنت بيبقى للتطبيق المفتوح بس، والباقي بيتقفل."
            checked={foregroundOnly}
            onChange={(v) => {
              setForegroundOnly(v);
              updateDeviceSettings(deviceId, { foregroundOnly: v });
            }}
          />
          <DividerLine />
          <SwitchRow
            title="اقطع الواي فاي عن الجهاز ده"
            subtitle="الواي فاي مقطوع لحد ما ترجّعه. الداتا مش بتتأثر."
            checked={device.settings.cutMode === 'manual' && device.settings.cutInternet}
            onChange={(cut) =>
              updateDeviceSettings(deviceId, { cutMode: cut ? 'manual' : 'auto', cutInternet: cut })
            }
          />
        </Panel>
      )}

      {section === 'permissions' && (
        <Panel>
          <NoticeCard
            tone="info"
            text="الأذونات دي بتتفعّل من إعدادات أندرويد على الجهاز نفسه. تقدر تجرّب تأثيرها من المفاتيح تحت."
          />
          <SwitchRow
            title="إذن الاستخدام"
            subtitle="بيقرا استهلاك كل تطبيق على الواي فاي."
            checked={device.usageAccessGranted}
            onChange={(v) => toggleDevicePermission(deviceId, 'usageAccessGranted', v)}
          />
          <DividerLine />
          <SwitchRow
            title="القطع (VPN)"
            subtitle="بيحجب جوه التليفون نفسه، ومفيش ترافيك بيعدي على سيرفر."
            checked={device.vpnConsent}
            onChange={(v) => toggleDevicePermission(deviceId, 'vpnConsent', v)}
          />
          <DividerLine />
          <SwitchRow
            title="الإشعارات"
            subtitle="تنبيه قبل ما الحصة تخلص."
            checked={device.notificationsGranted}
            onChange={(v) => toggleDevicePermission(deviceId, 'notificationsGranted', v)}
          />
          <DividerLine />
          <SwitchRow
            title="استثناء البطارية"
            subtitle="النظام ما يقفلش التطبيق وهو شغال."
            checked={device.batteryOk}
            onChange={(v) => toggleDevicePermission(deviceId, 'batteryOk', v)}
          />
          <DividerLine />
          <SwitchRow
            title="منع مسح التطبيق"
            subtitle="Device Admin"
            checked={Boolean(device.deviceAdminEnabled)}
            onChange={(v) => toggleDevicePermission(deviceId, 'deviceAdminEnabled', v)}
          />
          <DividerLine />
          <SwitchRow
            title="متوصل بالواي فاي"
            subtitle="كل القطع والقياس على الواي فاي بس."
            checked={device.onWifi}
            onChange={(v) => toggleDevicePermission(deviceId, 'onWifi', v)}
          />
        </Panel>
      )}
    </ScreenScaffold>
  );
};

export const DeviceAppsScreen: React.FC<{
  deviceId: string;
  onBack: () => void;
  onOpenApp: (packageName: string) => void;
}> = ({ deviceId, onBack, onOpenApp }) => {
  const { state, getDeviceApps, getDeviceToday, setParentAppBlock } = useApp();
  const device = state.devices.find((d) => d.deviceId === deviceId);
  const [query, setQuery] = useState('');
  const [filter, setFilter] = useState<'all' | 'blocked' | 'open'>('all');

  if (!device) return null;
  const apps = getDeviceApps(deviceId);
  const today = getDeviceToday(deviceId);
  const usageMap = new Map((today.day?.apps ?? []).map((a) => [a.packageName, a.wifiBytes]));

  const rows = apps
    .map((app) => ({
      ...app,
      bytes: usageMap.get(app.packageName) ?? 0,
      blocked: device.settings.blockedApps.includes(app.packageName),
      childBlocked: (device.childBlockedApps ?? []).includes(app.packageName),
      limitMb: device.settings.perAppDataLimitsMb[app.packageName] ?? 0,
    }))
    .filter((r) => {
      if (filter === 'blocked' && !r.blocked && !r.childBlocked) return false;
      if (filter === 'open' && (r.blocked || r.childBlocked)) return false;
      if (query.trim()) {
        const q = query.toLowerCase();
        return r.label.toLowerCase().includes(q) || r.packageName.toLowerCase().includes(q);
      }
      return true;
    })
    .sort((a, b) => b.bytes - a.bytes);

  return (
    <ScreenScaffold title="تطبيقات الجهاز" subtitle={device.displayName} onBack={onBack}>
      <div className="relative">
        <Search className="w-4 h-4 text-[var(--text-tertiary)] absolute right-3.5 top-1/2 -translate-y-1/2" />
        <input
          type="text"
          value={query}
          onChange={(e) => setQuery(e.target.value)}
          placeholder="دوّر على تطبيق"
          className="w-full h-11 pr-10 pl-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--raised)] text-[14px] text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
        />
      </div>

      <div className="flex gap-2">
        {(
          [
            ['all', 'الكل'],
            ['blocked', 'المحجوب'],
            ['open', 'المسموح'],
          ] as const
        ).map(([key, label]) => (
          <button
            key={key}
            type="button"
            onClick={() => setFilter(key)}
            className={`px-4 py-1.5 rounded-full text-[13px] font-semibold border cursor-pointer transition-colors ${
              filter === key
                ? 'bg-[var(--accent)] text-[var(--on-accent)] border-[var(--accent)]'
                : 'bg-[var(--raised)] text-[var(--text-secondary)] border-[var(--hairline)]'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      <Panel>
        {rows.length === 0 ? (
          <div className="text-[13px] text-[var(--text-tertiary)] py-4 text-center">
            مفيش تطبيق بالاسم ده.
          </div>
        ) : (
          rows.map((r, i) => (
            <React.Fragment key={r.packageName}>
              {i > 0 && <DividerLine />}
              <div className="flex items-center gap-3 py-1">
                <button
                  type="button"
                  onClick={() => onOpenApp(r.packageName)}
                  className="flex items-center gap-3 flex-1 min-w-0 text-right cursor-pointer"
                >
                  <AppAvatar initials={r.initials} color={r.color} size={38} />
                  <div className="flex-1 min-w-0">
                    <div className="text-[14.5px] font-semibold text-[var(--text-primary)] truncate">
                      {r.label}
                    </div>
                    <div className="text-[12px] text-[var(--text-tertiary)] truncate">
                      {today.fresh ? (r.bytes > 0 ? formatSize(r.bytes) : 'مفيش استهلاك النهارده') : 'مش متسجل'}
                      {r.limitMb > 0 ? ` · حد ${r.limitMb} ميجا` : ''}
                    </div>
                  </div>
                </button>
                <SwitchControl
                  checked={!r.blocked}
                  onChange={(allowed) => setParentAppBlock(deviceId, r.packageName, !allowed)}
                  label={r.label}
                />
              </div>
            </React.Fragment>
          ))
        )}
      </Panel>
    </ScreenScaffold>
  );
};

export const DeviceStatsScreen: React.FC<{ deviceId: string; onBack: () => void }> = ({
  deviceId,
  onBack,
}) => {
  const { state, getDeviceUsageDays, getDeviceMonth, getDeviceToday } = useApp();
  const device = state.devices.find((d) => d.deviceId === deviceId);
  const [range, setRange] = useState<7 | 30>(7);

  const days = getDeviceUsageDays(deviceId);
  const month = getDeviceMonth(deviceId);
  const today = getDeviceToday(deviceId);

  const bars = useMemo(() => {
    const map = new Map(days.map((d) => [d.date, d.wifiBytes]));
    const now = new Date();
    const start = new Date(now.getFullYear(), now.getMonth(), now.getDate() - (range - 1));
    return buildDayBars(start, now, map).map((b) => ({
      label: b.label,
      value: b.bytes,
      measured: b.measured,
      fullDate: dayMonthLabel(b.date),
    }));
  }, [days, range]);

  if (!device) return null;
  const quotaBytes = DailyQuota.monthLimitMb(device.settings) * BYTES_PER_MB;

  return (
    <ScreenScaffold title="لوحة الإحصاءات" subtitle={device.displayName} onBack={onBack}>
      <Panel>
        <div className="text-[12.5px] text-[var(--text-secondary)]">النهاردة</div>
        <div className="text-[32px] font-extrabold text-[var(--text-primary)] ltr-nums">
          {today.fresh ? formatSize(today.bytes) : '—'}
        </div>
        {quotaBytes > 0 ? (
          <>
            <div className="text-[13px] text-[var(--text-secondary)]">
              {month.measured ? `${formatSize(month.bytes)} من ${formatSize(quotaBytes)}` : 'مفيش رقم للشهر ده لسه.'}
            </div>
            <ProgressBar fraction={month.bytes / quotaBytes} />
          </>
        ) : (
          <div className="text-[12.5px] text-[var(--text-tertiary)]">مفيش حصة متحددة للجهاز ده.</div>
        )}
      </Panel>

      <Panel>
        <div className="flex items-center justify-between">
          <span className="text-[15px] font-semibold text-[var(--text-primary)]">الاستهلاك</span>
          <div className="flex gap-1 p-1 rounded-[10px] bg-[var(--sunken)]">
            {([7, 30] as const).map((r) => (
              <button
                key={r}
                type="button"
                onClick={() => setRange(r)}
                className={`px-3 py-1 rounded-[7px] text-[12px] font-semibold cursor-pointer ${
                  range === r ? 'bg-[var(--raised)] text-[var(--text-primary)] shadow-sm' : 'text-[var(--text-secondary)]'
                }`}
              >
                {r === 7 ? '7 أيام' : '30 يوم'}
              </button>
            ))}
          </div>
        </div>
        <UsageBarChart bars={bars} height={180} />
      </Panel>
    </ScreenScaffold>
  );
};

export const AppDetailScreen: React.FC<{
  deviceId: string;
  packageName: string;
  onBack: () => void;
}> = ({ deviceId, packageName, onBack }) => {
  const {
    state,
    getDeviceApps,
    getDeviceUsageDays,
    setParentAppBlock,
    setAppAlwaysAllowed,
    setAppDailyLimit,
  } = useApp();
  const device = state.devices.find((d) => d.deviceId === deviceId);
  const meta = getDeviceApps(deviceId).find((a) => a.packageName === packageName);
  const [range, setRange] = useState<'week' | 'month' | 'year'>('week');
  const [limitDraft, setLimitDraft] = useState(
    String(device?.settings.perAppDataLimitsMb[packageName] ?? 0),
  );
  const [limitSaved, setLimitSaved] = useState(false);

  const days = getDeviceUsageDays(deviceId);

  const chartBars = useMemo(() => {
    const now = new Date();
    if (range === 'year') {
      const byMonth = new Map<string, number>();
      for (const d of days) {
        const appRow = d.apps.find((a) => a.packageName === packageName);
        if (!appRow) continue;
        const mk = d.date.slice(0, 7);
        byMonth.set(mk, (byMonth.get(mk) ?? 0) + appRow.wifiBytes);
      }
      return buildMonthBars(now.getFullYear(), now, byMonth).map((b) => ({
        label: b.label,
        value: b.bytes,
        measured: b.measured,
      }));
    }
    const map = new Map<string, number>();
    for (const d of days) {
      const appRow = d.apps.find((a) => a.packageName === packageName);
      if (appRow) map.set(d.date, appRow.wifiBytes);
    }
    const start = rangeStartOf(range, now);
    return buildDayBars(start, now, map).map((b) => ({
      label: b.label,
      value: b.bytes,
      measured: b.measured,
      fullDate: dayMonthLabel(b.date),
    }));
  }, [days, packageName, range]);

  if (!device) return null;

  const isBlocked = device.settings.blockedApps.includes(packageName);
  const isWhitelisted = device.settings.whitelist.includes(packageName);
  const totalBytes = chartBars.filter((b) => b.measured).reduce((s, b) => s + b.value, 0);

  return (
    <ScreenScaffold title={meta?.label ?? packageName} subtitle={device.displayName} onBack={onBack}>
      <Panel>
        <div className="flex items-center gap-3">
          <AppAvatar initials={meta?.initials ?? packageName.slice(0, 2).toUpperCase()} color={meta?.color ?? '#0E5F52'} size={48} />
          <div className="flex-1 min-w-0">
            <div className="text-[17px] font-bold text-[var(--text-primary)] truncate">
              {meta?.label ?? packageName}
            </div>
            <div className="text-[12px] text-[var(--text-tertiary)] truncate ltr-nums">{packageName}</div>
          </div>
        </div>
      </Panel>

      <Panel>
        <div className="flex items-center justify-between">
          <span className="text-[15px] font-semibold text-[var(--text-primary)]">الاستهلاك</span>
          <div className="flex gap-1 p-1 rounded-[10px] bg-[var(--sunken)]">
            {(
              [
                ['week', 'أسبوع'],
                ['month', 'شهر'],
                ['year', 'سنة'],
              ] as const
            ).map(([k, lbl]) => (
              <button
                key={k}
                type="button"
                onClick={() => setRange(k)}
                className={`px-3 py-1 rounded-[7px] text-[12px] font-semibold cursor-pointer ${
                  range === k ? 'bg-[var(--raised)] text-[var(--text-primary)] shadow-sm' : 'text-[var(--text-secondary)]'
                }`}
              >
                {lbl}
              </button>
            ))}
          </div>
        </div>
        <div className="text-[24px] font-extrabold text-[var(--text-primary)] ltr-nums">
          {formatSize(totalBytes)}
        </div>
        <UsageBarChart bars={chartBars} height={160} />
      </Panel>

      <Panel>
        <div className="text-[15px] font-semibold text-[var(--text-primary)]">القواعد</div>
        <SwitchRow
          title="منع الإنترنت"
          subtitle={isBlocked ? 'متقفّل دلوقتي. اضغط عشان يرجع يشتغل.' : 'شغال دلوقتي. اضغط عشان يتقفل.'}
          checked={isBlocked}
          onChange={(v) => setParentAppBlock(deviceId, packageName, v)}
        />
        <DividerLine />
        <SwitchRow
          title="مسموح دايماً"
          subtitle="بيستثنى من الحجب، زي واتساب والبنك."
          checked={isWhitelisted}
          disabled={isBlocked}
          onChange={(v) => setAppAlwaysAllowed(deviceId, packageName, v)}
        />
        {isBlocked && isWhitelisted && (
          <NoticeCard tone="warning" text="التطبيق ده متوقف دلوقتي، فالمنع هو اللي شغال." />
        )}
      </Panel>

      <Panel>
        <div className="text-[15px] font-semibold text-[var(--text-primary)]">حدود التطبيق</div>
        <label className="flex flex-col gap-1">
          <span className="text-[12.5px] text-[var(--text-secondary)]">حد النهارده (ميجا)</span>
          <div className="flex gap-2">
            <input
              type="number"
              min={0}
              value={limitDraft}
              onChange={(e) => {
                setLimitDraft(e.target.value);
                setLimitSaved(false);
              }}
              className="flex-1 h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] ltr-nums text-[var(--text-primary)]"
            />
            <SecondaryButton
              onClick={() => {
                setAppDailyLimit(deviceId, packageName, Math.max(0, Number(limitDraft) || 0));
                setLimitSaved(true);
              }}
            >
              حفظ
            </SecondaryButton>
          </div>
        </label>
        <p className="text-[12px] text-[var(--text-tertiary)] leading-[1.5]">
          صفر يعني مفيش حد. الحد بيتصفّر مع بداية اليوم.
        </p>
        {limitSaved && <NoticeCard tone="info" text="اتحفظ" />}
      </Panel>
    </ScreenScaffold>
  );
};

const FEATURE_META: Record<FeatureId, { title: string; hint: string }> = {
  monitoring: { title: 'المتابعة', hint: 'قياس الاستهلاك وتسجيله على الجهاز' },
  blocking: { title: 'الحجب', hint: 'منع التطبيقات المحجوبة من الجهاز الرئيسي' },
  appCap: { title: 'حد البيانات اليومي لكل تطبيق', hint: 'وقف التطبيق لما يوصل لحده اليومي' },
  quota: { title: 'الحصة الشهرية', hint: 'متابعة حصة الواي فاي والإجراء عند النفاد' },
  foregroundOnly: { title: 'التطبيق اللي في المقدمة بس', hint: 'الإنترنت للتطبيق المفتوح فقط' },
  whitelist: { title: 'قايمة المسموح', hint: 'تطبيقات تستثنى من الحجب' },
  alerts: { title: 'التنبيهات', hint: 'إشعارات الحصة والمشاكل' },
  usageSync: { title: 'مزامنة الاستهلاك', hint: 'إرسال أرقام الاستهلاك للجهاز الرئيسي' },
  forcedUpdate: { title: 'التحديث الإجباري', hint: 'منع الفتح قبل التحديث' },
  widget: { title: 'الويدجت', hint: 'عرض استهلاك النهارده على الشاشة الرئيسية' },
};

export const FeatureControlScreen: React.FC<{ deviceId: string; onBack: () => void }> = ({
  deviceId,
  onBack,
}) => {
  const { state, toggleFeature, applySettingsToAll } = useApp();
  const device = state.devices.find((d) => d.deviceId === deviceId);
  const [applyMsg, setApplyMsg] = useState<string | null>(null);

  if (!device) return null;
  const offCount = SWITCHABLE_FEATURES.filter((id) => !FeatureFlags.isOn(device.settings, id)).length;

  return (
    <ScreenScaffold
      title="الميزات"
      subtitle="كل ميزة لوحدها. اقفل اللي عامل مشكلة والتطبيق يكمل بالباقي."
      onBack={onBack}
    >
      <NoticeCard
        tone="info"
        text={
          offCount === 0
            ? 'كل الميزات شغالة. مفيش حاجة مقفولة.'
            : `مقفول ${offCount} من ${SWITCHABLE_FEATURES.length} ميزات.`
        }
      />
      <DashSection title={`المفاتيح · ${device.displayName}`}>
        <Panel>
          {SWITCHABLE_FEATURES.map((id, i) => (
            <React.Fragment key={id}>
              {i > 0 && <DividerLine />}
              <SwitchRow
                title={FEATURE_META[id].title}
                subtitle={FEATURE_META[id].hint}
                checked={FeatureFlags.isOn(device.settings, id)}
                onChange={(on) => {
                  toggleFeature(deviceId, id, on);
                  setApplyMsg(null);
                }}
              />
            </React.Fragment>
          ))}
        </Panel>
      </DashSection>

      <SecondaryButton
        onClick={() => {
          const res = applySettingsToAll({
            disabledFeatures: device.settings.disabledFeatures,
            monitoringEnabled: device.settings.monitoringEnabled,
            syncEnabled: device.settings.syncEnabled,
          });
          setApplyMsg(`اتطبق على ${res.updated} جهاز.`);
        }}
      >
        تطبيق على كل الأجهزة
      </SecondaryButton>
      {applyMsg && <NoticeCard tone="info" text={applyMsg} />}
    </ScreenScaffold>
  );
};
