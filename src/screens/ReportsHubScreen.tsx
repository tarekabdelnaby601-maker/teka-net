import React, { useMemo, useState } from 'react';
import {
  BarChart3,
  Calendar,
  Check,
  Copy,
  Download,
  Gauge,
  GitCompare,
  Layers,
} from 'lucide-react';
import { useApp } from '../store/AppContext';
import {
  AppAvatar,
  DashSection,
  DividerLine,
  EmptyPanel,
  NoticeCard,
  Panel,
  ProgressBar,
  ScreenScaffold,
  SecondaryButton,
} from '../components/ui';
import {
  ARABIC_MONTHS,
  CATEGORY_LABELS,
  addDays,
  byCategoryFromDays,
  dateKey,
  daysAgoKey,
  dayMonthLabel,
  formatSize,
  formatSpeedMbps,
  monthKey,
  monthLabelFromKey,
  parseDateKey,
  pluralMeasuredDays,
  pluralMissingDays,
  topAppsFromDays,
} from '../domain';
import { UsageDay } from '../types/models';

type HubTab = 0 | 1 | 2;
type SummaryKind = 'today' | 'week' | 'month' | 'day' | 'customMonth';

interface PeriodBounds {
  startKey: string;
  endKey: string;
  totalDays: number;
  label: string;
}

function daysBetweenInclusive(start: Date, end: Date): number {
  const s = new Date(start.getFullYear(), start.getMonth(), start.getDate());
  const e = new Date(end.getFullYear(), end.getMonth(), end.getDate());
  if (e < s) return 0;
  return Math.round((e.getTime() - s.getTime()) / 86_400_000) + 1;
}

function boundsForSummary(kind: SummaryKind, chosenDay: string, chosenMonth: string): PeriodBounds {
  const today = new Date();
  const todayK = dateKey(today);
  switch (kind) {
    case 'today':
      return { startKey: todayK, endKey: todayK, totalDays: 1, label: `النهاردة (${dayMonthLabel(todayK)})` };
    case 'week': {
      const start = addDays(today, -6);
      const startK = dateKey(start);
      return { startKey: startK, endKey: todayK, totalDays: 7, label: 'آخر 7 أيام' };
    }
    case 'month': {
      const start = new Date(today.getFullYear(), today.getMonth(), 1);
      const startK = dateKey(start);
      return {
        startKey: startK,
        endKey: todayK,
        totalDays: daysBetweenInclusive(start, today),
        label: `شهر ${ARABIC_MONTHS[today.getMonth()]}`,
      };
    }
    case 'day': {
      const safe = chosenDay && chosenDay <= todayK ? chosenDay : todayK;
      return { startKey: safe, endKey: safe, totalDays: 1, label: dayMonthLabel(safe) };
    }
    case 'customMonth': {
      const [yStr, mStr] = (chosenMonth || monthKey(today)).split('-');
      const y = Number(yStr) || today.getFullYear();
      const m = Number(mStr) || today.getMonth() + 1;
      const start = new Date(y, m - 1, 1);
      const monthEnd = new Date(y, m, 0);
      const end = monthEnd > today ? today : monthEnd;
      const startK = dateKey(start);
      const endK = dateKey(end);
      return {
        startKey: startK,
        endKey: endK,
        totalDays: Math.max(1, daysBetweenInclusive(start, end)),
        label: `${monthLabelFromKey(`${y}-${String(m).padStart(2, '0')}`)} ${y}`,
      };
    }
  }
}

export const ReportsHubScreen: React.FC<{
  initialTab?: HubTab;
  onBack: () => void;
}> = ({ initialTab = 0, onBack }) => {
  const [tab, setTab] = useState<HubTab>(initialTab);

  const headerTabs = (
    <div className="grid grid-cols-3 gap-1.5 bg-[var(--sunken)]/70 p-1 rounded-[12px]">
      {([
        { id: 0 as HubTab, label: 'الأسبوع' },
        { id: 1 as HubTab, label: 'الملخص' },
        { id: 2 as HubTab, label: 'السرعة' },
      ]).map((t) => (
        <button
          key={t.id}
          type="button"
          onClick={() => setTab(t.id)}
          className={`h-9 rounded-[9px] text-[13px] font-semibold transition-colors cursor-pointer ${
            tab === t.id
              ? 'bg-[var(--raised)] text-[var(--accent)] shadow-sm'
              : 'text-[var(--text-secondary)] hover:text-[var(--text-primary)]'
          }`}
        >
          {t.label}
        </button>
      ))}
    </div>
  );

  return (
    <ScreenScaffold
      title="التقارير"
      subtitle="تقارير أسبوعية وملخصات باليوم أو الشهر ومقارنة فترتين ومتوسط السرعة (للعرض فقط بدون تقييد سرعة)."
      onBack={onBack}
      headerTabs={headerTabs}
    >
      {tab === 0 && <WeeklyReportTab />}
      {tab === 1 && <SummaryTab />}
      {tab === 2 && <AverageSpeedTab />}
    </ScreenScaffold>
  );
};

const WeeklyReportTab: React.FC = () => {
  const { watchedDevices, getDeviceUsageDays, getDeviceApps, state } = useApp();
  const [copied, setCopied] = useState(false);

  const thisStart = daysAgoKey(6);
  const thisEnd = dateKey();
  const prevStart = daysAgoKey(13);
  const prevEnd = daysAgoKey(7);

  const report = useMemo(() => {
    const perDevice = watchedDevices.map((dev) => {
      const all = getDeviceUsageDays(dev.deviceId);
      const thisDays = all.filter((d) => d.date >= thisStart && d.date <= thisEnd);
      const prevDays = all.filter((d) => d.date >= prevStart && d.date <= prevEnd);
      const thisBytes = thisDays.reduce((s, d) => s + d.wifiBytes, 0);
      const prevBytes = prevDays.reduce((s, d) => s + d.wifiBytes, 0);
      return {
        device: dev,
        thisDays,
        prevDays,
        thisBytes,
        prevBytes,
        measuredThis: thisDays.length > 0,
        measuredPrev: prevDays.length > 0,
      };
    });

    const totalThis = perDevice.reduce((s, r) => s + r.thisBytes, 0);
    const totalPrev = perDevice.reduce((s, r) => s + r.prevBytes, 0);
    const allThisDays: UsageDay[] = perDevice.flatMap((r) => r.thisDays);
    const topApps = topAppsFromDays(allThisDays, 5);
    const diffPct = totalPrev > 0 ? Math.round(((totalThis - totalPrev) / totalPrev) * 100) : null;
    const anyThisMeasured = perDevice.some((r) => r.measuredThis);
    const anyPrevMeasured = perDevice.some((r) => r.measuredPrev);
    return { perDevice, totalThis, totalPrev, topApps, diffPct, anyThisMeasured, anyPrevMeasured };
  }, [watchedDevices, getDeviceUsageDays, thisStart, thisEnd, prevStart, prevEnd]);

  const metaByPkg = useMemo(() => {
    const map = new Map<string, { color: string; initials: string }>();
    for (const d of watchedDevices) {
      for (const a of getDeviceApps(d.deviceId)) {
        if (!map.has(a.packageName)) map.set(a.packageName, { color: a.color, initials: a.initials });
      }
    }
    return map;
  }, [watchedDevices, getDeviceApps]);

  const buildPlainText = () => {
    const lines = [
      `تقرير أسبوعي — ${state.family?.name ?? 'Teka net'}`,
      `الفترة: ${thisStart} إلى ${thisEnd}`,
      `الأسبوع ده: ${report.anyThisMeasured ? formatSize(report.totalThis) : 'مش متقاس'}`,
      `الأسبوع اللي فات: ${report.anyPrevMeasured ? formatSize(report.totalPrev) : 'مش متقاس'}`,
      '',
      'الأجهزة:',
      ...report.perDevice.map(
        (r) =>
          `- ${r.device.displayName}: ${r.measuredThis ? formatSize(r.thisBytes) : 'مش متقاس'} (الأسبوع اللي فات: ${
            r.measuredPrev ? formatSize(r.prevBytes) : 'مش متقاس'
          })`,
      ),
      '',
      'أكثر التطبيقات:',
      ...report.topApps.map((a, i) => `${i + 1}. ${a.label}: ${formatSize(a.wifiBytes)}`),
    ];
    return lines.join('\n');
  };

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(buildPlainText());
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } catch {
      setCopied(false);
    }
  };

  const handleExportPng = () => {
    const canvas = document.createElement('canvas');
    const width = 900;
    const height = 640 + report.perDevice.length * 64;
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    ctx.direction = 'rtl';
    ctx.fillStyle = '#F3F5F9';
    ctx.fillRect(0, 0, width, height);

    const grad = ctx.createLinearGradient(0, 0, width, 180);
    grad.addColorStop(0, '#0E5F52');
    grad.addColorStop(1, '#1546B0');
    ctx.fillStyle = grad;
    ctx.fillRect(0, 0, width, 180);

    ctx.fillStyle = '#FFFFFF';
    ctx.font = 'bold 34px Cairo, sans-serif';
    ctx.textAlign = 'right';
    ctx.fillText(`تقرير أسبوعي — ${state.family?.name ?? 'Teka net'}`, width - 48, 72);
    ctx.font = '22px Cairo, sans-serif';
    ctx.fillStyle = 'rgba(255,255,255,0.88)';
    ctx.fillText(`الأسبوع ده: ${report.anyThisMeasured ? formatSize(report.totalThis) : 'مش متقاس'}`, width - 48, 120);
    ctx.fillText(`الأسبوع اللي فات: ${report.anyPrevMeasured ? formatSize(report.totalPrev) : 'مش متقاس'}`, width - 48, 154);

    let y = 236;
    ctx.fillStyle = '#111A2E';
    ctx.font = 'bold 26px Cairo, sans-serif';
    ctx.fillText('الأجهزة', width - 48, y);
    y += 20;

    for (const r of report.perDevice) {
      y += 50;
      ctx.fillStyle = '#FFFFFF';
      ctx.fillRect(40, y - 34, width - 80, 48);
      ctx.fillStyle = '#111A2E';
      ctx.font = 'bold 21px Cairo, sans-serif';
      ctx.textAlign = 'right';
      ctx.fillText(r.device.displayName, width - 64, y - 2);
      ctx.textAlign = 'left';
      ctx.fillStyle = '#0E5F52';
      ctx.fillText(r.measuredThis ? formatSize(r.thisBytes) : 'مش متقاس', 64, y - 2);
    }

    y += 66;
    ctx.textAlign = 'right';
    ctx.fillStyle = '#111A2E';
    ctx.font = 'bold 26px Cairo, sans-serif';
    ctx.fillText('أكثر التطبيقات استهلاكاً', width - 48, y);
    y += 16;

    for (const app of report.topApps) {
      y += 46;
      ctx.fillStyle = '#FFFFFF';
      ctx.fillRect(40, y - 30, width - 80, 40);
      ctx.fillStyle = '#111A2E';
      ctx.font = '20px Cairo, sans-serif';
      ctx.textAlign = 'right';
      ctx.fillText(app.label, width - 64, y - 3);
      ctx.textAlign = 'left';
      ctx.fillStyle = '#1546B0';
      ctx.fillText(formatSize(app.wifiBytes), 64, y - 3);
    }

    const link = document.createElement('a');
    link.download = `teka-net-weekly-${thisEnd}.png`;
    link.href = canvas.toDataURL('image/png');
    link.click();
  };

  if (watchedDevices.length === 0) {
    return (
      <EmptyPanel
        icon={<BarChart3 className="w-9 h-9" />}
        title="مفيش أجهزة مربوطة"
        body="اربط جهاز عشان يظهرلك التقرير الأسبوعي."
      />
    );
  }

  return (
    <>
      <div className="hero-calm rounded-[20px] p-5 text-white flex flex-col gap-3">
        <div className="text-[13px] text-white/80">استهلاك الأسبوع ده (واي فاي)</div>
        <div className="text-[32px] font-extrabold ltr-nums">
          {report.anyThisMeasured ? formatSize(report.totalThis) : '—'}
        </div>
        <div className="flex items-center justify-between text-[13px] text-white/85 gap-2">
          <span>
            الأسبوع اللي فات:{' '}
            <strong className="ltr-nums">
              {report.anyPrevMeasured ? formatSize(report.totalPrev) : 'مش متقاس'}
            </strong>
          </span>
          {report.diffPct !== null && report.anyThisMeasured && (
            <span className="rounded-full bg-white/18 px-2.5 py-0.5 font-semibold ltr-nums">
              {report.diffPct > 0 ? `+${report.diffPct}%` : `${report.diffPct}%`}
            </span>
          )}
        </div>
      </div>

      <div className="grid grid-cols-2 gap-2.5">
        <SecondaryButton onClick={handleCopy}>
          {copied ? <Check className="w-4 h-4 text-[var(--positive)]" /> : <Copy className="w-4 h-4" />}
          {copied ? 'اتنسخ' : 'نسخ التقرير'}
        </SecondaryButton>
        <SecondaryButton onClick={handleExportPng}>
          <Download className="w-4 h-4" />
          حفظ كصورة PNG
        </SecondaryButton>
      </div>

      <DashSection title="مقارنة الأجهزة">
        <Panel>
          {report.perDevice.map((r, idx) => {
            const maxB = Math.max(1, r.thisBytes, r.prevBytes);
            return (
              <div key={r.device.deviceId} className="flex flex-col gap-2">
                {idx > 0 && <DividerLine />}
                <div className="flex items-center justify-between gap-2 pt-1">
                  <span className="text-[15px] font-semibold text-[var(--text-primary)] truncate">
                    {r.device.displayName}
                  </span>
                  <span className="text-[13.5px] font-bold text-[var(--accent)] ltr-nums">
                    {r.measuredThis ? formatSize(r.thisBytes) : 'مش متقاس'}
                  </span>
                </div>
                <div className="flex flex-col gap-1">
                  <div className="flex items-center gap-2 text-[11.5px] text-[var(--text-secondary)]">
                    <span className="w-20 shrink-0">الأسبوع ده</span>
                    <ProgressBar fraction={r.thisBytes / maxB} color="var(--accent)" height={7} />
                  </div>
                  <div className="flex items-center gap-2 text-[11.5px] text-[var(--text-tertiary)]">
                    <span className="w-20 shrink-0">اللي فات</span>
                    <ProgressBar fraction={r.prevBytes / maxB} color="var(--accent-alt)" height={7} />
                    <span className="ltr-nums shrink-0">
                      {r.measuredPrev ? formatSize(r.prevBytes) : '—'}
                    </span>
                  </div>
                </div>
              </div>
            );
          })}
        </Panel>
      </DashSection>

      <DashSection title="أعلى 5 تطبيقات الأسبوع ده">
        <Panel>
          {report.topApps.length === 0 ? (
            <div className="text-[13px] text-[var(--text-tertiary)]">مفيش استهلاك متقاس في الأسبوع ده.</div>
          ) : (
            <div className="flex flex-col gap-2.5">
              {report.topApps.map((app) => {
                const maxB = Math.max(1, report.topApps[0].wifiBytes);
                const meta = metaByPkg.get(app.packageName);
                return (
                  <div key={app.packageName} className="flex items-center gap-3">
                    <AppAvatar
                      initials={meta?.initials ?? app.label.slice(0, 2).toUpperCase()}
                      color={meta?.color ?? '#0E5F52'}
                      size={34}
                    />
                    <div className="flex-1 min-w-0 flex flex-col gap-1">
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-[14px] font-semibold text-[var(--text-primary)] truncate">
                          {app.label}
                        </span>
                        <span className="text-[12.5px] text-[var(--text-secondary)] ltr-nums shrink-0">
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
    </>
  );
};

const SummaryTab: React.FC = () => {
  const { watchedDevices, getDeviceUsageDays, getDeviceApps } = useApp();
  const todayK = dateKey();
  const thisMonthK = monthKey();

  const [kind, setKind] = useState<SummaryKind>('week');
  const [chosenDay, setChosenDay] = useState(todayK);
  const [chosenMonth, setChosenMonth] = useState(thisMonthK);
  const [compareOpen, setCompareOpen] = useState(false);
  const [periodA, setPeriodA] = useState(daysAgoKey(7));
  const [periodB, setPeriodB] = useState(todayK);

  const bounds = useMemo(
    () => boundsForSummary(kind, chosenDay, chosenMonth),
    [kind, chosenDay, chosenMonth],
  );

  const summary = useMemo(() => {
    const perDevice = watchedDevices.map((dev) => {
      const days = getDeviceUsageDays(dev.deviceId).filter(
        (d) => d.date >= bounds.startKey && d.date <= bounds.endKey,
      );
      return {
        device: dev,
        days,
        bytes: days.reduce((s, d) => s + d.wifiBytes, 0),
        measuredDays: days.length,
      };
    });
    const allDays = perDevice.flatMap((r) => r.days);
    const totalBytes = perDevice.reduce((s, r) => s + r.bytes, 0);
    const distinctMeasured = new Set(allDays.map((d) => d.date)).size;
    const missingDays = Math.max(0, bounds.totalDays - distinctMeasured);
    const topApps = topAppsFromDays(allDays, 6);
    const byCat = byCategoryFromDays(allDays);
    return { perDevice, totalBytes, distinctMeasured, missingDays, topApps, byCat };
  }, [watchedDevices, getDeviceUsageDays, bounds]);

  const compare = useMemo(() => {
    const totalForDay = (dk: string) =>
      watchedDevices.reduce((sum, dev) => {
        const match = getDeviceUsageDays(dev.deviceId).find((d) => d.date === dk);
        return sum + (match ? match.wifiBytes : 0);
      }, 0);
    const measuredForDay = (dk: string) =>
      watchedDevices.some((dev) => getDeviceUsageDays(dev.deviceId).some((d) => d.date === dk));

    const a = totalForDay(periodA);
    const b = totalForDay(periodB);
    return { a, b, aMeasured: measuredForDay(periodA), bMeasured: measuredForDay(periodB) };
  }, [watchedDevices, getDeviceUsageDays, periodA, periodB]);

  const metaByPkg = useMemo(() => {
    const map = new Map<string, { color: string; initials: string }>();
    for (const d of watchedDevices) {
      for (const a of getDeviceApps(d.deviceId)) {
        if (!map.has(a.packageName)) map.set(a.packageName, { color: a.color, initials: a.initials });
      }
    }
    return map;
  }, [watchedDevices, getDeviceApps]);

  const catEntries = Object.entries(summary.byCat).filter(([, v]) => v > 0).sort((a, b) => b[1] - a[1]);

  return (
    <>
      <div className="flex flex-wrap gap-1.5">
        {([
          { id: 'today' as SummaryKind, label: 'النهارده' },
          { id: 'week' as SummaryKind, label: 'الأسبوع' },
          { id: 'month' as SummaryKind, label: 'الشهر' },
          { id: 'day' as SummaryKind, label: 'يوم معين' },
          { id: 'customMonth' as SummaryKind, label: 'شهر معين' },
        ]).map((chip) => (
          <button
            key={chip.id}
            type="button"
            onClick={() => setKind(chip.id)}
            className={`px-3.5 py-2 rounded-full text-[13px] font-semibold border cursor-pointer transition-colors ${
              kind === chip.id
                ? 'bg-[var(--accent)] text-[var(--on-accent)] border-[var(--accent)]'
                : 'bg-[var(--raised)] text-[var(--text-secondary)] border-[var(--hairline)]'
            }`}
          >
            {chip.label}
          </button>
        ))}
      </div>

      {kind === 'day' && (
        <Panel>
          <label className="flex items-center justify-between gap-3">
            <span className="text-[13.5px] font-semibold text-[var(--text-primary)] flex items-center gap-2">
              <Calendar className="w-4 h-4 text-[var(--accent)]" />
              اختار اليوم
            </span>
            <input
              type="date"
              max={todayK}
              value={chosenDay}
              onChange={(e) => setChosenDay(e.target.value)}
              className="h-10 px-3 rounded-[10px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[13px] ltr-nums text-[var(--text-primary)]"
            />
          </label>
        </Panel>
      )}

      {kind === 'customMonth' && (
        <Panel>
          <label className="flex items-center justify-between gap-3">
            <span className="text-[13.5px] font-semibold text-[var(--text-primary)] flex items-center gap-2">
              <Calendar className="w-4 h-4 text-[var(--accent)]" />
              اختار الشهر
            </span>
            <input
              type="month"
              max={thisMonthK}
              value={chosenMonth}
              onChange={(e) => setChosenMonth(e.target.value)}
              className="h-10 px-3 rounded-[10px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[13px] ltr-nums text-[var(--text-primary)]"
            />
          </label>
        </Panel>
      )}

      <Panel>
        <div className="text-[12.5px] text-[var(--text-secondary)]">{bounds.label}</div>
        <div className="text-[30px] font-extrabold text-[var(--text-primary)] ltr-nums">
          {summary.distinctMeasured > 0 ? formatSize(summary.totalBytes) : '—'}
        </div>
        <div className="flex flex-wrap gap-3 text-[12px] text-[var(--text-tertiary)]">
          <span>{pluralMeasuredDays(summary.distinctMeasured)}</span>
          {bounds.totalDays > 1 && <span>· {pluralMissingDays(summary.missingDays)}</span>}
        </div>
      </Panel>

      <DashSection title="حصة كل جهاز">
        <Panel>
          {summary.perDevice.length === 0 ? (
            <div className="text-[13px] text-[var(--text-tertiary)]">مفيش أجهزة مربوطة.</div>
          ) : (
            summary.perDevice.map((r, idx) => {
              const frac = summary.totalBytes > 0 ? r.bytes / summary.totalBytes : 0;
              return (
                <div key={r.device.deviceId} className="flex flex-col gap-1.5">
                  {idx > 0 && <DividerLine />}
                  <div className="flex items-center justify-between pt-1">
                    <span className="text-[14.5px] font-semibold text-[var(--text-primary)]">
                      {r.device.displayName}
                    </span>
                    <span className="text-[13px] font-bold text-[var(--accent)] ltr-nums">
                      {r.measuredDays > 0 ? formatSize(r.bytes) : 'مش متقاس'}
                    </span>
                  </div>
                  <ProgressBar fraction={frac} color="var(--accent)" height={7} />
                </div>
              );
            })
          )}
        </Panel>
      </DashSection>

      {catEntries.length > 0 && (
        <DashSection title="حسب الفئة">
          <Panel>
            <div className="flex flex-col gap-2">
              {catEntries.map(([cat, bytes]) => {
                const frac = summary.totalBytes > 0 ? bytes / summary.totalBytes : 0;
                return (
                  <div key={cat} className="flex items-center gap-3">
                    <Layers className="w-4 h-4 text-[var(--accent-alt)] shrink-0" />
                    <span className="w-16 text-[13.5px] font-semibold text-[var(--text-primary)]">
                      {CATEGORY_LABELS[cat as keyof typeof CATEGORY_LABELS] ?? cat}
                    </span>
                    <ProgressBar fraction={frac} color="var(--accent-alt)" height={7} />
                    <span className="text-[12.5px] text-[var(--text-secondary)] ltr-nums shrink-0">
                      {formatSize(bytes)}
                    </span>
                  </div>
                );
              })}
            </div>
          </Panel>
        </DashSection>
      )}

      <DashSection title="أعلى التطبيقات في الفترة">
        <Panel>
          {summary.topApps.length === 0 ? (
            <div className="text-[13px] text-[var(--text-tertiary)]">مفيش استهلاك متقاس في الفترة دي.</div>
          ) : (
            <div className="flex flex-col gap-2.5">
              {summary.topApps.map((app) => {
                const meta = metaByPkg.get(app.packageName);
                return (
                  <div key={app.packageName} className="flex items-center gap-3">
                    <AppAvatar
                      initials={meta?.initials ?? app.label.slice(0, 2).toUpperCase()}
                      color={meta?.color ?? '#0E5F52'}
                      size={32}
                    />
                    <span className="flex-1 text-[14px] font-semibold text-[var(--text-primary)] truncate">
                      {app.label}
                    </span>
                    <span className="text-[12.5px] text-[var(--text-secondary)] ltr-nums">
                      {formatSize(app.wifiBytes)}
                    </span>
                  </div>
                );
              })}
            </div>
          )}
        </Panel>
      </DashSection>

      <SecondaryButton onClick={() => setCompareOpen((v) => !v)} className="w-full">
        <GitCompare className="w-4 h-4" />
        {compareOpen ? 'إخفاء المقارنة' : 'قارن بين فترتين'}
      </SecondaryButton>

      {compareOpen && (
        <Panel>
          <div className="grid grid-cols-2 gap-3">
            <label className="flex flex-col gap-1">
              <span className="text-[12px] text-[var(--text-secondary)]">اليوم الأول</span>
              <input
                type="date"
                max={todayK}
                value={periodA}
                onChange={(e) => setPeriodA(e.target.value)}
                className="h-10 px-2 rounded-[10px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[12.5px] ltr-nums text-[var(--text-primary)]"
              />
              <span className="text-[16px] font-bold text-[var(--text-primary)] ltr-nums mt-1">
                {compare.aMeasured ? formatSize(compare.a) : 'مش متقاس'}
              </span>
            </label>
            <label className="flex flex-col gap-1">
              <span className="text-[12px] text-[var(--text-secondary)]">اليوم التاني</span>
              <input
                type="date"
                max={todayK}
                value={periodB}
                onChange={(e) => setPeriodB(e.target.value)}
                className="h-10 px-2 rounded-[10px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[12.5px] ltr-nums text-[var(--text-primary)]"
              />
              <span className="text-[16px] font-bold text-[var(--accent)] ltr-nums mt-1">
                {compare.bMeasured ? formatSize(compare.b) : 'مش متقاس'}
              </span>
            </label>
          </div>
          {compare.aMeasured && compare.bMeasured && (
            <div className="text-[12.5px] text-[var(--text-secondary)] pt-1 border-t border-[var(--hairline)]">
              الفرق:{' '}
              <strong className="ltr-nums">
                {compare.b >= compare.a ? '+' : '−'}
                {formatSize(Math.abs(compare.b - compare.a))}
              </strong>
              {parseDateKey(periodA) && parseDateKey(periodB) && ` (${dayMonthLabel(periodA)} مقابل ${dayMonthLabel(periodB)})`}
            </div>
          )}
        </Panel>
      )}
    </>
  );
};

const AverageSpeedTab: React.FC = () => {
  const { watchedDevices, getDeviceUsageDays, getDeviceApps } = useApp();
  const [period, setPeriod] = useState<'today' | 'week' | 'month'>('week');

  const startKey = useMemo(() => {
    const today = new Date();
    if (period === 'today') return dateKey(today);
    if (period === 'week') return daysAgoKey(6, today);
    return dateKey(new Date(today.getFullYear(), today.getMonth(), 1));
  }, [period]);

  const data = useMemo(() => {
    let totalBytes = 0;
    let totalSec = 0;
    const perDevice = watchedDevices.map((dev) => {
      const days = getDeviceUsageDays(dev.deviceId).filter((d) => d.date >= startKey);
      const b = days.reduce((s, d) => s + d.wifiBytes, 0);
      const s = days.reduce((acc, d) => acc + d.connectedSeconds, 0);
      totalBytes += b;
      totalSec += s;
      return {
        device: dev,
        bytes: b,
        seconds: s,
        bps: s > 0 ? b / s : 0,
      };
    });
    const appTotals = new Map<string, { label: string; bytes: number; sec: number }>();
    for (const dev of watchedDevices) {
      const days = getDeviceUsageDays(dev.deviceId).filter((d) => d.date >= startKey);
      for (const day of days) {
        const dayTotal = Math.max(1, day.wifiBytes);
        for (const app of day.apps) {
          const estSec = (app.wifiBytes / dayTotal) * day.connectedSeconds;
          const prev = appTotals.get(app.packageName);
          if (prev) {
            prev.bytes += app.wifiBytes;
            prev.sec += estSec;
          } else {
            appTotals.set(app.packageName, { label: app.label, bytes: app.wifiBytes, sec: estSec });
          }
        }
      }
    }
    const perApp = Array.from(appTotals.entries())
      .map(([pkg, v]) => ({ pkg, label: v.label, bps: v.sec > 0 ? v.bytes / v.sec : 0, bytes: v.bytes }))
      .sort((a, b) => b.bytes - a.bytes)
      .slice(0, 6);

    return {
      totalBps: totalSec > 0 ? totalBytes / totalSec : 0,
      measured: totalSec > 0,
      perDevice,
      perApp,
    };
  }, [watchedDevices, getDeviceUsageDays, startKey]);

  const metaByPkg = useMemo(() => {
    const map = new Map<string, { color: string; initials: string }>();
    for (const d of watchedDevices) {
      for (const a of getDeviceApps(d.deviceId)) {
        if (!map.has(a.packageName)) map.set(a.packageName, { color: a.color, initials: a.initials });
      }
    }
    return map;
  }, [watchedDevices, getDeviceApps]);

  return (
    <>
      <NoticeCard
        tone="info"
        text="متوسط السرعة للعرض فقط ومش بيحدد أو يبطّأ سرعة النت على أي جهاز. بيتحسب من حجم الاستهلاك ÷ وقت الاتصال بالواي فاي."
      />

      <div className="flex gap-2">
        {([
          { id: 'today' as const, label: 'النهارده' },
          { id: 'week' as const, label: 'الأسبوع' },
          { id: 'month' as const, label: 'الشهر' },
        ]).map((p) => (
          <button
            key={p.id}
            type="button"
            onClick={() => setPeriod(p.id)}
            className={`px-4 py-2 rounded-full text-[13px] font-semibold border cursor-pointer ${
              period === p.id
                ? 'bg-[var(--accent)] text-[var(--on-accent)] border-[var(--accent)]'
                : 'bg-[var(--raised)] text-[var(--text-secondary)] border-[var(--hairline)]'
            }`}
          >
            {p.label}
          </button>
        ))}
      </div>

      <Panel className="items-center text-center py-6">
        <div className="w-12 h-12 rounded-full bg-[var(--accent)]/12 text-[var(--accent)] flex items-center justify-center">
          <Gauge className="w-6 h-6" />
        </div>
        <div className="text-[13px] text-[var(--text-secondary)]">متوسط استهلاك العيلة</div>
        <div className="text-[32px] font-extrabold text-[var(--text-primary)] ltr-nums">
          {data.measured ? `${formatSpeedMbps(data.totalBps)} MB/s` : '—'}
        </div>
      </Panel>

      <DashSection title="لكل جهاز">
        <Panel>
          {data.perDevice.map((r, idx) => (
            <div key={r.device.deviceId} className="flex flex-col gap-1.5">
              {idx > 0 && <DividerLine />}
              <div className="flex items-center justify-between py-1">
                <span className="text-[14.5px] font-semibold text-[var(--text-primary)]">
                  {r.device.displayName}
                </span>
                <span className="text-[13.5px] font-bold text-[var(--accent)] ltr-nums">
                  {r.seconds > 0 ? `${formatSpeedMbps(r.bps)} MB/s` : 'مش متقاس'}
                </span>
              </div>
            </div>
          ))}
        </Panel>
      </DashSection>

      <DashSection title="حسب التطبيق (تقديري)">
        <Panel>
          {data.perApp.length === 0 ? (
            <div className="text-[13px] text-[var(--text-tertiary)]">مفيش بيانات سرعة للفترة دي.</div>
          ) : (
            <div className="flex flex-col gap-2.5">
              {data.perApp.map((a) => {
                const meta = metaByPkg.get(a.pkg);
                return (
                  <div key={a.pkg} className="flex items-center gap-3">
                    <AppAvatar
                      initials={meta?.initials ?? a.label.slice(0, 2).toUpperCase()}
                      color={meta?.color ?? '#1546B0'}
                      size={32}
                    />
                    <span className="flex-1 text-[14px] font-semibold text-[var(--text-primary)] truncate">
                      {a.label}
                    </span>
                    <span className="text-[12.5px] font-semibold text-[var(--text-secondary)] ltr-nums">
                      {a.bps > 0 ? `${formatSpeedMbps(a.bps)} MB/s` : '—'}
                    </span>
                  </div>
                );
              })}
            </div>
          )}
        </Panel>
      </DashSection>
    </>
  );
};
