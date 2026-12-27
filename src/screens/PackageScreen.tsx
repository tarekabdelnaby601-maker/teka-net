import React, { useState } from 'react';
import { useApp } from '../store/AppContext';
import {
  DividerLine,
  NoticeCard,
  NumberStepper,
  Panel,
  ScreenScaffold,
  SecondaryButton,
} from '../components/ui';
import { RingGauge } from '../components/Charts';
import { formatSize, renewalDays } from '../domain';
import { BYTES_PER_GB, BYTES_PER_MB } from '../types/models';

export const PackageScreen: React.FC<{ onBack: () => void }> = ({ onBack }) => {
  const {
    state,
    parentDevice,
    packageMb,
    measuredMonthBytes,
    monthMeasured,
    setPackageMb,
    setRouterBalance,
    getDeviceMonth,
  } = useApp();

  const [draftGb, setDraftGb] = useState<number>(Math.round(packageMb / 1000));
  const [savedNotice, setSavedNotice] = useState(false);

  const measuredMb = measuredMonthBytes / BYTES_PER_MB;
  const totalBytes = packageMb * BYTES_PER_MB;
  const pct = packageMb > 0 ? Math.min(100, Math.round((measuredMb / packageMb) * 100)) : 0;

  // Router balance calculation (RouterCard.kt)
  const leftNum = Number(state.routerBalance.leftGb);
  const renewalNum = Number(state.routerBalance.renewalDay);
  const remainingRouterBytes =
    state.routerBalance.leftGb.trim() !== '' && Number.isFinite(leftNum) && leftNum >= 0
      ? leftNum * BYTES_PER_GB
      : null;

  let othersBytes = 0;
  let routerEnough: boolean | null = null;
  let daysUntilRenewal = 0;
  if (remainingRouterBytes !== null && totalBytes > 0 && remainingRouterBytes <= totalBytes) {
    const usedFromRouter = totalBytes - remainingRouterBytes;
    othersBytes = Math.max(0, usedFromRouter - measuredMonthBytes);
    if (Number.isFinite(renewalNum) && renewalNum >= 1 && renewalNum <= 31) {
      const { elapsed, until } = renewalDays(Math.round(renewalNum));
      daysUntilRenewal = until;
      const daily = usedFromRouter / Math.max(1, elapsed);
      routerEnough = daily * until <= remainingRouterBytes;
    }
  }

  return (
    <ScreenScaffold
      title="الباقة"
      subtitle="الاستهلاك مقابل حجم الباقة، وجهاز جهاز"
      onBack={onBack}
    >
      <Panel>
        <div className="text-[15.5px] font-semibold text-[var(--text-primary)]">باقة الراوتر</div>
        <div className="grid grid-cols-2 gap-3">
          <label className="flex flex-col gap-1">
            <span className="text-[12px] text-[var(--text-secondary)]">الباقي من شركة النت (جيجا)</span>
            <input
              type="number"
              inputMode="numeric"
              value={state.routerBalance.leftGb}
              onChange={(e) => setRouterBalance(e.target.value, state.routerBalance.renewalDay)}
              placeholder="112"
              className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] ltr-nums text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
            />
          </label>
          <label className="flex flex-col gap-1">
            <span className="text-[12px] text-[var(--text-secondary)]">يوم التجديد في الشهر</span>
            <input
              type="number"
              inputMode="numeric"
              min={1}
              max={31}
              value={state.routerBalance.renewalDay}
              onChange={(e) => setRouterBalance(state.routerBalance.leftGb, e.target.value)}
              placeholder="15"
              className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] ltr-nums text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
            />
          </label>
        </div>

        {remainingRouterBytes !== null && totalBytes > 0 && remainingRouterBytes <= totalBytes && (
          <>
            <div className="text-[13.5px] text-[var(--text-secondary)]">
              أجهزة تانية غير المتابَعة: حوالي <span className="font-semibold ltr-nums">{formatSize(othersBytes)}</span>
            </div>
            {routerEnough !== null && (
              <NoticeCard
                tone={routerEnough && daysUntilRenewal > 3 ? 'info' : 'warning'}
                text={
                  routerEnough
                    ? `بالمعدل ده الباقة هتكفي. فاضل ${daysUntilRenewal} يوم على التجديد.`
                    : `بالمعدل ده الباقة مش هتكفي. فاضل ${daysUntilRenewal} يوم على التجديد.`
                }
              />
            )}
          </>
        )}
      </Panel>

      <Panel>
        <div className="flex items-center gap-4">
          <div className="flex-1 min-w-0 flex flex-col gap-1">
            <span className="text-[12px] text-[var(--text-secondary)]">اللي اتقاس الشهر ده</span>
            <span className="text-[28px] font-extrabold text-[var(--text-primary)] ltr-nums">
              {monthMeasured ? formatSize(measuredMonthBytes) : 'مفيش رقم للشهر ده لسه.'}
            </span>
            <span className="text-[13px] text-[var(--text-secondary)]">
              {packageMb > 0
                ? `من ${formatSize(totalBytes)} · فاضل ${formatSize(Math.max(0, totalBytes - measuredMonthBytes))}`
                : 'حجم الباقة مش متحدد. حدده من هنا.'}
            </span>
          </div>
          {packageMb > 0 && (
            <RingGauge
              progress={measuredMb / packageMb}
              size={104}
              strokeWidth={10}
              trackColor="var(--track)"
              progressColor={pct >= 90 ? 'var(--danger)' : pct >= 75 ? 'var(--warning)' : 'var(--accent)'}
            >
              <span className="text-[20px] font-extrabold text-[var(--text-primary)] ltr-nums">{pct}</span>
              <span className="text-[11px] text-[var(--text-tertiary)]">%</span>
            </RingGauge>
          )}
        </div>
        <p className="text-[12px] text-[var(--text-tertiary)] leading-[1.55]">
          الاستهلاك ده اللي التليفونات قاسته على الواي فاي. حجم الباقة رقم إنت كتبته، والتطبيق مش بيقفل عليه حاجة.
        </p>
        {parentDevice && !parentDevice.usageAccessGranted && (
          <p className="text-[12px] text-[var(--danger)]">
            الإجمالي ده مش فيه تليفونك: مفيش إذن استخدام بيانات عليه، فالرقم أقل من الحقيقة.
          </p>
        )}
      </Panel>

      <Panel>
        <div className="text-[15.5px] font-semibold text-[var(--text-primary)]">الباقة</div>
        <p className="text-[12px] text-[var(--text-tertiary)] leading-[1.5]">
          حجم الباقة اللي عندك، للعرض بس. مفيش حاجة بتتقطع عليه: كل جهاز ليه حصته اللي بتتقطع عليها.
        </p>
        <NumberStepper
          label="حجم الباقة (جيجا)"
          value={draftGb}
          onChange={(v) => {
            setDraftGb(v);
            setSavedNotice(false);
          }}
          step={10}
          max={2000}
        />
        <SecondaryButton
          disabled={draftGb * 1000 === packageMb}
          onClick={() => {
            setPackageMb(draftGb * 1000);
            setSavedNotice(true);
          }}
        >
          احفظ حجم الباقة
        </SecondaryButton>
        {savedNotice && <NoticeCard tone="info" text="اتحفظ" />}
      </Panel>

      <Panel>
        <div className="text-[15.5px] font-semibold text-[var(--text-primary)]">الأجهزة</div>
        {state.devices.map((d, idx) => {
          const m = getDeviceMonth(d.deviceId);
          const isParent = d.role === 'parent';
          const quotaMb = d.settings.wifiQuotaMb;
          const quotaOn = d.settings.wifiQuotaEnabled && quotaMb > 0;
          const quotaBytes = quotaMb * BYTES_PER_MB;
          const overQuota = quotaOn && m.bytes >= quotaBytes;

          return (
            <React.Fragment key={d.deviceId}>
              {idx > 0 && <DividerLine />}
              <div className="flex flex-col gap-0.5 py-1">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <div className="text-[15px] font-semibold text-[var(--text-primary)]">{d.displayName}</div>
                    <div className="text-[12px] text-[var(--text-tertiary)]">
                      استهلك {m.measured ? formatSize(m.bytes) : '—'} الشهر ده
                    </div>
                  </div>
                  <div
                    className={`text-[12.5px] font-semibold ${
                      overQuota && m.measured ? 'text-[var(--danger)]' : 'text-[var(--text-secondary)]'
                    }`}
                  >
                    {!m.measured
                      ? 'مش متسجل'
                      : quotaOn
                        ? `فاضل ${formatSize(Math.max(0, quotaBytes - m.bytes))}`
                        : 'مفيش حصة'}
                  </div>
                </div>
                {quotaOn && (
                  <div className="text-[11.5px] text-[var(--text-tertiary)]">
                    حصته {formatSize(quotaBytes)}
                  </div>
                )}
                {isParent && (
                  <div className="text-[11.5px] text-[var(--text-tertiary)]">
                    تليفونك: استهلاكه بيتحسب في الإجمالي، ومش بيتقفل ومفيش عليه حصة.
                  </div>
                )}
                {!d.usageAccessGranted && (
                  <div className="text-[11.5px] text-[var(--danger)]">
                    مفيش إذن استخدام بيانات على الجهاز ده، فأرقامه مش محسوبة.
                  </div>
                )}
              </div>
            </React.Fragment>
          );
        })}
      </Panel>
    </ScreenScaffold>
  );
};
