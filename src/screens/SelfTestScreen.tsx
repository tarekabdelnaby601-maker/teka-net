import React, { useMemo, useState } from 'react';
import { Check, CheckCircle2, Copy, Play, Shield, XCircle } from 'lucide-react';
import { useApp } from '../store/AppContext';
import {
  DashSection,
  DividerLine,
  NoticeCard,
  Panel,
  PrimaryButton,
  ScreenScaffold,
  SecondaryButton,
  StatePill,
} from '../components/ui';
import { FeatureFlags, evaluateVpnPolicy, formatRelative, formatTimeClock } from '../domain';
import { APP_VERSION, APP_VERSION_CODE, SWITCHABLE_FEATURES } from '../types/models';

interface CheckRow {
  group: string;
  title: string;
  status: 'ok' | 'warn' | 'fail';
  detail: string;
}

const LIVE_STEPS = [
  'افتح شاشة التطبيقات على جهاز الطفل وجرّب إيقاف تطبيق واحد.',
  'اتأكد إن التطبيق ده ظهر في لوحة الجهاز الرئيسي كـ "متوقف من الطفل".',
  'اقطع النت من الجهاز الرئيسي وشوف شاشة الطفل بتتحول لـ "مقطوع".',
  'رجّع النت من الجهاز الرئيسي واتأكد إن سجل القطع سجل العملية.',
  'افتح التقارير -> الأسبوع وراجع إن الاستهلاك والأيام الناقصة ظاهرين بوضوح.',
];

export const SelfTestScreen: React.FC<{ onBack: () => void }> = ({ onBack }) => {
  const { state, parentDevice, watchedDevices, childDevice } = useApp();
  const [copied, setCopied] = useState(false);
  const [liveActive, setLiveActive] = useState(false);
  const [checkedSteps, setCheckedSteps] = useState<number[]>([]);

  const target = state.session.role === 'child' ? childDevice : watchedDevices[0] ?? parentDevice;

  const decision = useMemo(() => {
    if (state.lastDecision) return state.lastDecision;
    if (!target) return null;
    const plan = evaluateVpnPolicy(target.settings, target.childBlockedApps ?? [], {
      onWifi: target.onWifi,
      foregroundPackage: null,
      nothingInFront: true,
      quotaExhausted: false,
      nowMillis: Date.now(),
    });
    return {
      at: Date.now(),
      reason: 'SNAPSHOT',
      active: target.onWifi && plan.active,
      cutAll: plan.cutAll,
      restricted: plan.restricted,
      blockedCount: plan.blocked.length,
      excludedCount: plan.excluded.length,
      foregroundPackage: null,
      quotaExhausted: false,
      nothingInFront: true,
      onWifi: target.onWifi,
    };
  }, [state.lastDecision, target]);

  const checks: CheckRow[] = useMemo(() => {
    const dev = target;
    const enabledCount = dev
      ? SWITCHABLE_FEATURES.filter((f) => FeatureFlags.isOn(dev.settings, f)).length
      : 0;
    const anyOnline = state.devices.some((d) => d.online);
    const allHaveUsage = watchedDevices.length === 0 || watchedDevices.every((d) => d.usageAccessGranted);
    const hasDays = Object.values(state.usageDays).some((arr) => arr.length > 0);
    const missingPerms = dev
      ? [!dev.usageAccessGranted, !dev.vpnConsent, !dev.notificationsGranted, !dev.batteryOk].filter(Boolean).length
      : 0;

    return [
      {
        group: 'النسخة والجهاز',
        title: 'نسخة التطبيق',
        status: 'ok',
        detail: `${APP_VERSION} (${APP_VERSION_CODE}) — Web`,
      },
      {
        group: 'النسخة والجهاز',
        title: 'حالة المتصفح والتخزين',
        status: typeof localStorage !== 'undefined' ? 'ok' : 'fail',
        detail: typeof localStorage !== 'undefined' ? 'localStorage شغال' : 'مش متاح',
      },
      {
        group: 'الحساب والدور',
        title: 'الدور الحالي',
        status: state.session.role ? 'ok' : 'fail',
        detail: state.session.role === 'parent' ? 'الجهاز الرئيسي' : state.session.role === 'child' ? 'جهاز مربوط' : 'مش مربوط',
      },
      {
        group: 'الحساب والدور',
        title: 'كود التحكم',
        status: 'ok',
        detail: state.session.hasPin ? 'مفعّل' : 'اختياري (مقفول)',
      },
      {
        group: 'الأذونات',
        title: 'إذن قراءة الاستهلاك',
        status: allHaveUsage ? 'ok' : 'warn',
        detail: allHaveUsage ? 'مفعّل على الأجهزة' : 'ناقص على جهاز واحد أو أكتر',
      },
      {
        group: 'الأذونات',
        title: 'إذن VPN المحلي',
        status: dev?.vpnConsent ? 'ok' : 'warn',
        detail: dev?.vpnConsent ? 'متاح' : 'مش مفعّل (محاكاة)',
      },
      {
        group: 'الأذونات',
        title: 'الإشعارات والبطارية',
        status: missingPerms === 0 ? 'ok' : 'warn',
        detail: missingPerms === 0 ? 'تمام' : `ناقص ${missingPerms} أذونات`,
      },
      {
        group: 'قاعدة البيانات والربط',
        title: 'العيلة مربوطة',
        status: state.family ? 'ok' : 'fail',
        detail: state.family ? `${state.family.name} (${state.devices.length} أجهزة)` : 'مفيش عيلة',
      },
      {
        group: 'قاعدة البيانات والربط',
        title: 'آخر مزامنة',
        status: anyOnline ? 'ok' : 'warn',
        detail: formatRelative(state.lastSyncAt),
      },
      {
        group: 'الحجب والاستهلاك',
        title: 'بيانات الاستهلاك',
        status: hasDays ? 'ok' : 'warn',
        detail: hasDays ? 'متوفرة محلياً' : 'مفيش أيام متقاسة لسه',
      },
      {
        group: 'الحجب والاستهلاك',
        title: 'محرك قرار الحجب',
        status: decision ? 'ok' : 'warn',
        detail: decision ? `active=${decision.active} · cutAll=${decision.cutAll}` : 'مفيش قرار',
      },
      {
        group: 'الحجب والاستهلاك',
        title: 'الاتصال بالواي فاي',
        status: dev?.onWifi ? 'ok' : 'warn',
        detail: dev?.onWifi ? `متصل (${state.currentSsid || 'Wi-Fi'})` : 'مش على واي فاي',
      },
      {
        group: 'الويدجت',
        title: 'حالة الويدجت',
        status: 'warn',
        detail: 'غير مدعوم في المتصفح (أندرويد فقط)',
      },
      {
        group: 'الميزات',
        title: 'الميزات المفعّلة',
        status: enabledCount > 0 ? 'ok' : 'warn',
        detail: `${enabledCount} من ${SWITCHABLE_FEATURES.length} مفعّلة`,
      },
    ];
  }, [state, target, watchedDevices, decision]);

  const groups = Array.from(new Set(checks.map((c) => c.group)));

  const copyReport = async () => {
    const lines = [
      `Teka net Self Test — ${APP_VERSION} (${APP_VERSION_CODE})`,
      ...checks.map((c) => `[${c.status.toUpperCase()}] ${c.group} / ${c.title}: ${c.detail}`),
      '',
      decision
        ? `Decision: reason=${decision.reason} active=${decision.active} cutAll=${decision.cutAll} restricted=${decision.restricted} blocked=${decision.blockedCount} excluded=${decision.excludedCount} onWifi=${decision.onWifi} fg=${decision.foregroundPackage ?? 'none'}`
        : 'Decision: none',
    ];
    try {
      await navigator.clipboard.writeText(lines.join('\n'));
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopied(false);
    }
  };

  const toggleStep = (i: number) => {
    setCheckedSteps((prev) => (prev.includes(i) ? prev.filter((x) => x !== i) : [...prev, i]));
  };

  return (
    <ScreenScaffold
      title="فحص التطبيق"
      subtitle="14 فحص لحالة الحساب والأذونات والربط ومحرك الحجب."
      onBack={onBack}
    >
      <div className="grid grid-cols-2 gap-2.5">
        <SecondaryButton onClick={copyReport}>
          {copied ? <Check className="w-4 h-4 text-[var(--positive)]" /> : <Copy className="w-4 h-4" />}
          {copied ? 'اتنسخ التقرير' : 'نسخ التقرير'}
        </SecondaryButton>
        <PrimaryButton onClick={() => setLiveActive((v) => !v)}>
          <Play className="w-4 h-4" />
          {liveActive ? 'إخفاء الاختبار' : 'اختبار حي (5 د)'}
        </PrimaryButton>
      </div>

      {liveActive && (
        <Panel>
          <div className="text-[15px] font-bold text-[var(--text-primary)]">خطوات الاختبار الحي</div>
          <div className="flex flex-col gap-2">
            {LIVE_STEPS.map((step, i) => {
              const done = checkedSteps.includes(i);
              return (
                <button
                  key={step}
                  type="button"
                  onClick={() => toggleStep(i)}
                  className="flex items-start gap-2.5 text-right cursor-pointer py-1"
                >
                  <span
                    className={`w-5 h-5 rounded-full flex items-center justify-center shrink-0 mt-0.5 border ${
                      done
                        ? 'bg-[var(--positive)] border-[var(--positive)] text-white'
                        : 'border-[var(--hairline)]'
                    }`}
                  >
                    {done && <Check className="w-3 h-3" />}
                  </span>
                  <span
                    className={`text-[13.5px] leading-[1.5] ${
                      done ? 'line-through text-[var(--text-tertiary)]' : 'text-[var(--text-primary)]'
                    }`}
                  >
                    {step}
                  </span>
                </button>
              );
            })}
          </div>
        </Panel>
      )}

      {decision && (
        <DashSection title="قرار الحجب الحالي">
          <Panel>
            <div className="flex items-center gap-2 text-[14px] font-semibold text-[var(--text-primary)]">
              <Shield className="w-4 h-4 text-[var(--accent)]" />
              آخر تقييم ({formatTimeClock(decision.at)})
            </div>
            <div className="grid grid-cols-2 gap-2 text-[12.5px] ltr-nums text-left bg-[var(--sunken)]/50 rounded-[10px] p-3 font-mono text-[var(--text-secondary)]">
              <div>active: {String(decision.active)}</div>
              <div>cutAll: {String(decision.cutAll)}</div>
              <div>restricted: {String(decision.restricted)}</div>
              <div>blocked: {decision.blockedCount}</div>
              <div>excluded: {decision.excludedCount}</div>
              <div>reason: {decision.reason}</div>
              <div>onWifi: {String(decision.onWifi)}</div>
              <div>fg: {decision.foregroundPackage ?? 'none'}</div>
            </div>
          </Panel>
        </DashSection>
      )}

      {parentDevice && (
        <NoticeCard
          tone="info"
          text={`الجهاز الرئيسي: ${parentDevice.displayName} · عدد الأجهزة المربوطة: ${watchedDevices.length}`}
        />
      )}

      {groups.map((group) => (
        <DashSection key={group} title={group}>
          <Panel>
            {checks
              .filter((c) => c.group === group)
              .map((c, idx) => (
                <div key={c.title} className="flex flex-col gap-2">
                  {idx > 0 && <DividerLine />}
                  <div className="flex items-center justify-between gap-2 py-0.5">
                    <div className="flex items-center gap-2.5 min-w-0">
                      {c.status === 'ok' ? (
                        <CheckCircle2 className="w-4 h-4 text-[var(--positive)] shrink-0" />
                      ) : c.status === 'warn' ? (
                        <Shield className="w-4 h-4 text-[var(--warning)] shrink-0" />
                      ) : (
                        <XCircle className="w-4 h-4 text-[var(--danger)] shrink-0" />
                      )}
                      <div className="min-w-0">
                        <div className="text-[14px] font-semibold text-[var(--text-primary)] truncate">
                          {c.title}
                        </div>
                        <div className="text-[12px] text-[var(--text-tertiary)] truncate">{c.detail}</div>
                      </div>
                    </div>
                    <StatePill
                      text={c.status === 'ok' ? 'تمام' : c.status === 'warn' ? 'تنبيه' : 'مشكلة'}
                      tone={c.status === 'ok' ? 'allowed' : c.status === 'warn' ? 'warning' : 'blocked'}
                    />
                  </div>
                </div>
              ))}
          </Panel>
        </DashSection>
      ))}
    </ScreenScaffold>
  );
};
