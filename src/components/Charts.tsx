import React from 'react';
import { formatSize } from '../domain';

export interface ChartBarItem {
  label: string;
  value: number;
  measured?: boolean;
  fullDate?: string;
}

export const RingGauge: React.FC<{
  progress: number;
  size?: number;
  strokeWidth?: number;
  trackColor?: string;
  progressColor?: string;
  children: React.ReactNode;
}> = ({
  progress,
  size = 188,
  strokeWidth = 12,
  trackColor = 'rgba(255,255,255,0.24)',
  progressColor = '#FFFFFF',
  children,
}) => {
  const clamped = Math.max(0, Math.min(1, Number.isFinite(progress) ? progress : 0));
  const r = (size - strokeWidth) / 2;
  const circ = 2 * Math.PI * r;
  const offset = circ * (1 - clamped);
  return (
    <div className="relative inline-flex items-center justify-center" style={{ width: size, height: size }}>
      <svg width={size} height={size} className="-rotate-90">
        <circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          stroke={trackColor}
          strokeWidth={strokeWidth}
        />
        <circle
          cx={size / 2}
          cy={size / 2}
          r={r}
          fill="none"
          stroke={progressColor}
          strokeWidth={strokeWidth}
          strokeLinecap="round"
          strokeDasharray={circ}
          strokeDashoffset={offset}
          className="transition-all duration-700 ease-out"
        />
      </svg>
      <div className="absolute inset-0 flex flex-col items-center justify-center text-center px-4">
        {children}
      </div>
    </div>
  );
};

export const UsageBarChart: React.FC<{
  bars: ChartBarItem[];
  height?: number;
  color?: string;
  showLegend?: boolean;
}> = ({ bars, height = 160, color = 'var(--accent)', showLegend = true }) => {
  if (bars.length === 0) return null;
  const maxValue = Math.max(1, ...bars.map((b) => (b.measured === false ? 0 : b.value)));
  const stride = bars.length > 14 ? Math.max(1, Math.floor(bars.length / 6)) : 1;
  const gap = bars.length > 20 ? 'gap-[2px]' : bars.length > 10 ? 'gap-1' : 'gap-2';

  return (
    <div className="w-full flex flex-col gap-2">
      <div
        className={`w-full flex items-end ${gap} px-1`}
        style={{ height }}
      >
        {bars.map((bar, idx) => {
          const isMeasured = bar.measured !== false;
          const pct = isMeasured ? Math.max(0, Math.min(100, (bar.value / maxValue) * 100)) : 0;
          const tip = isMeasured
            ? `${bar.fullDate || bar.label}: ${formatSize(bar.value)}`
            : `${bar.fullDate || bar.label}: مش متقاس`;
          return (
            <div
              key={`${bar.label}-${idx}`}
              title={tip}
              className="flex-1 h-full flex items-end justify-center group relative"
            >
              {isMeasured ? (
                bar.value > 0 ? (
                  <div
                    className="w-[68%] rounded-t-[6px] transition-all duration-500 ease-out group-hover:brightness-110"
                    style={{
                      height: `${Math.max(4, pct)}%`,
                      background: `linear-gradient(180deg, ${color} 0%, color-mix(in srgb, ${color} 68%, #0A2E28) 100%)`,
                    }}
                  />
                ) : (
                  <div className="w-[68%] h-[2px] rounded-full opacity-40" style={{ backgroundColor: color }} />
                )
              ) : (
                <div
                  className="w-[68%] h-[3px] border-b-2 border-dashed opacity-45"
                  style={{ borderColor: color }}
                />
              )}
            </div>
          );
        })}
      </div>

      <div className={`w-full flex items-center ${gap} px-1`}>
        {bars.map((bar, idx) => (
          <div
            key={`lbl-${bar.label}-${idx}`}
            className="flex-1 text-center text-[10.5px] text-[var(--text-tertiary)] truncate ltr-nums"
          >
            {idx % stride === 0 || idx === bars.length - 1 ? bar.label : ''}
          </div>
        ))}
      </div>

      {showLegend && (
        <div className="flex items-center gap-4 pt-1 text-[12px] text-[var(--text-secondary)]">
          <div className="flex items-center gap-1.5">
            <span className="w-2.5 h-2.5 rounded-[3px]" style={{ backgroundColor: color }} />
            <span>واي فاي</span>
          </div>
          <div className="flex items-center gap-1.5">
            <span className="w-4 h-[2px] border-b-2 border-dashed opacity-60" style={{ borderColor: color }} />
            <span>مش متقاس</span>
          </div>
        </div>
      )}
    </div>
  );
};
