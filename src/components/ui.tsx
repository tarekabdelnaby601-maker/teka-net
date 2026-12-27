import React, { useState } from 'react';
import {
  AlertTriangle,
  ArrowRight,
  ChevronLeft,
  HelpCircle,
  Info,
  Moon,
  RefreshCw,
  Sun,
  Wifi,
  WifiOff,
  XCircle,
} from 'lucide-react';
import { useApp } from '../store/AppContext';

export type PillTone = 'allowed' | 'blocked' | 'limit' | 'neutral' | 'warning';
export type NoticeTone = 'info' | 'warning' | 'error';

export const Panel: React.FC<{
  children: React.ReactNode;
  className?: string;
  onClick?: () => void;
}> = ({ children, className = '', onClick }) => {
  const base =
    'w-full rounded-[16px] bg-[var(--raised)] border border-[var(--hairline)] p-4 flex flex-col gap-2.5 text-right';
  if (onClick) {
    return (
      <button
        type="button"
        onClick={onClick}
        className={`${base} press-sink cursor-pointer hover:border-[var(--accent)]/40 transition-colors focus-visible:outline-2 focus-visible:outline-[var(--accent)] ${className}`}
      >
        {children}
      </button>
    );
  }
  return <div className={`${base} ${className}`}>{children}</div>;
};

export const StatePill: React.FC<{ text: string; tone: PillTone }> = ({ text, tone }) => {
  const styles: Record<PillTone, string> = {
    allowed: 'bg-[var(--positive)]/15 text-[var(--positive)]',
    blocked: 'bg-[var(--danger)]/15 text-[var(--danger)]',
    limit: 'bg-[var(--accent-alt)]/15 text-[var(--accent-alt)]',
    warning: 'bg-[var(--warning)]/15 text-[var(--warning)]',
    neutral: 'bg-[var(--text-secondary)]/12 text-[var(--text-secondary)]',
  };
  return (
    <span
      className={`inline-flex items-center rounded-full px-3 py-1 text-[12px] font-semibold whitespace-nowrap shrink-0 ${styles[tone]}`}
    >
      {text}
    </span>
  );
};

export const IconTile: React.FC<{
  icon: React.ReactNode;
  color?: string;
  size?: 'sm' | 'md';
}> = ({ icon, color = 'var(--accent)', size = 'md' }) => {
  const dims = size === 'sm' ? 'w-8 h-8' : 'w-9 h-9';
  return (
    <div
      className={`${dims} rounded-[10px] flex items-center justify-center shrink-0`}
      style={{ backgroundColor: `color-mix(in srgb, ${color} 14%, transparent)`, color }}
    >
      {icon}
    </div>
  );
};

export const ListRow: React.FC<{
  icon?: React.ReactNode;
  iconColor?: string;
  title: string;
  meta?: string | null;
  pill?: { text: string; tone: PillTone };
  trailing?: React.ReactNode;
  onClick?: () => void;
  disabled?: boolean;
}> = ({ icon, iconColor, title, meta, pill, trailing, onClick, disabled }) => {
  const interactive = Boolean(onClick) && !disabled;
  const content = (
    <div
      className={`flex items-center gap-3 w-full py-2 px-1 rounded-[12px] transition-colors ${
        interactive ? 'hover:bg-[var(--accent)]/6 active:bg-[var(--accent)]/10 cursor-pointer' : ''
      } ${disabled ? 'opacity-60' : ''}`}
    >
      {icon && <IconTile icon={icon} color={iconColor} />}
      <div className="flex-1 min-w-0 text-right">
        <div className="text-[15px] font-semibold text-[var(--text-primary)] truncate">{title}</div>
        {meta && (
          <div className="text-[12.5px] text-[var(--text-tertiary)] line-clamp-2 leading-[1.45]">
            {meta}
          </div>
        )}
      </div>
      {pill && <StatePill text={pill.text} tone={pill.tone} />}
      {trailing}
      {interactive && !trailing && (
        <ChevronLeft className="w-[18px] h-[18px] text-[var(--text-tertiary)] shrink-0" />
      )}
    </div>
  );
  if (interactive) {
    return (
      <button type="button" onClick={onClick} className="w-full text-right focus-visible:outline-2 focus-visible:outline-[var(--accent)] rounded-[12px]">
        {content}
      </button>
    );
  }
  return content;
};

export const DividerLine: React.FC = () => (
  <div className="w-full h-px bg-[var(--hairline)]" />
);

export const SectionStrip: React.FC<{ title: string; accent?: string }> = ({
  title,
  accent = 'var(--accent)',
}) => (
  <h3 className="text-[13px] font-semibold px-1" style={{ color: accent }}>
    {title}
  </h3>
);

export const DashSection: React.FC<{
  title: string;
  accent?: string;
  children: React.ReactNode;
}> = ({ title, accent, children }) => (
  <section className="flex flex-col gap-2">
    <SectionStrip title={title} accent={accent} />
    {children}
  </section>
);

export const NoticeCard: React.FC<{
  text: string;
  tone?: NoticeTone;
  action?: React.ReactNode;
}> = ({ text, tone = 'info', action }) => {
  const styles: Record<NoticeTone, { wrap: string; icon: React.ReactNode }> = {
    info: {
      wrap: 'bg-[var(--accent)]/10 border-[var(--accent)]/25 text-[var(--text-primary)]',
      icon: <Info className="w-4 h-4 text-[var(--accent)] shrink-0 mt-0.5" />,
    },
    warning: {
      wrap: 'bg-[var(--warning)]/12 border-[var(--warning)]/30 text-[var(--text-primary)]',
      icon: <AlertTriangle className="w-4 h-4 text-[var(--warning)] shrink-0 mt-0.5" />,
    },
    error: {
      wrap: 'bg-[var(--danger)]/12 border-[var(--danger)]/30 text-[var(--text-primary)]',
      icon: <XCircle className="w-4 h-4 text-[var(--danger)] shrink-0 mt-0.5" />,
    },
  };
  return (
    <div className={`w-full rounded-[12px] border px-3.5 py-2.5 flex items-start gap-2.5 text-[13px] leading-[1.55] ${styles[tone].wrap}`}>
      {styles[tone].icon}
      <div className="flex-1 min-w-0">
        <div>{text}</div>
        {action && <div className="mt-2">{action}</div>}
      </div>
    </div>
  );
};

export const PrimaryButton: React.FC<{
  children: React.ReactNode;
  onClick?: () => void;
  type?: 'button' | 'submit';
  disabled?: boolean;
  danger?: boolean;
  className?: string;
}> = ({ children, onClick, type = 'button', disabled, danger, className = '' }) => (
  <button
    type={type}
    onClick={onClick}
    disabled={disabled}
    className={`press-sink min-h-[44px] px-5 py-2.5 rounded-[12px] text-[14px] font-semibold flex items-center justify-center gap-2 transition-colors whitespace-nowrap shrink-0 cursor-pointer disabled:opacity-45 disabled:cursor-not-allowed ${
      danger
        ? 'bg-[var(--danger)] text-white hover:brightness-110'
        : 'bg-[var(--accent)] text-[var(--on-accent)] hover:brightness-110'
    } ${className}`}
  >
    {children}
  </button>
);

export const SecondaryButton: React.FC<{
  children: React.ReactNode;
  onClick?: () => void;
  type?: 'button' | 'submit';
  disabled?: boolean;
  danger?: boolean;
  className?: string;
}> = ({ children, onClick, type = 'button', disabled, danger, className = '' }) => (
  <button
    type={type}
    onClick={onClick}
    disabled={disabled}
    className={`press-sink min-h-[44px] px-4 py-2 rounded-[12px] text-[14px] font-semibold flex items-center justify-center gap-2 border transition-colors whitespace-nowrap shrink-0 cursor-pointer disabled:opacity-45 disabled:cursor-not-allowed ${
      danger
        ? 'border-[var(--danger)]/40 text-[var(--danger)] bg-transparent hover:bg-[var(--danger)]/8'
        : 'border-[var(--hairline)] text-[var(--text-primary)] bg-[var(--raised)] hover:bg-[var(--sunken)]'
    } ${className}`}
  >
    {children}
  </button>
);

export const SwitchControl: React.FC<{
  checked: boolean;
  onChange: (checked: boolean) => void;
  disabled?: boolean;
  label?: string;
}> = ({ checked, onChange, disabled, label }) => (
  <button
    type="button"
    role="switch"
    aria-checked={checked}
    aria-label={label}
    disabled={disabled}
    onClick={(e) => {
      e.stopPropagation();
      if (!disabled) onChange(!checked);
    }}
    className={`relative inline-flex h-[28px] w-[50px] shrink-0 items-center rounded-full p-0.5 transition-colors cursor-pointer disabled:opacity-45 disabled:cursor-not-allowed ${
      checked ? 'bg-[var(--accent)]' : 'bg-[var(--sunken)] border border-[var(--hairline)]'
    }`}
  >
    <span
      className={`inline-block h-[22px] w-[22px] transform rounded-full bg-white shadow transition-transform ${
        checked ? '-translate-x-[22px]' : 'translate-x-0'
      }`}
    />
  </button>
);

export const SwitchRow: React.FC<{
  title: string;
  subtitle?: string;
  checked: boolean;
  onChange: (checked: boolean) => void;
  disabled?: boolean;
}> = ({ title, subtitle, checked, onChange, disabled }) => (
  <div className="flex items-center justify-between gap-3 py-1">
    <div className="flex-1 min-w-0">
      <div className="text-[14.5px] font-semibold text-[var(--text-primary)]">{title}</div>
      {subtitle && (
        <div className="text-[12.5px] text-[var(--text-tertiary)] leading-[1.45]">{subtitle}</div>
      )}
    </div>
    <SwitchControl checked={checked} onChange={onChange} disabled={disabled} label={title} />
  </div>
);

export const AppAvatar: React.FC<{
  initials: string;
  color: string;
  size?: number;
}> = ({ initials, color, size = 38 }) => (
  <div
    className="rounded-[10px] flex items-center justify-center text-white font-bold shrink-0 select-none ltr-nums"
    style={{ width: size, height: size, backgroundColor: color, fontSize: size * 0.34 }}
  >
    {initials}
  </div>
);

export const ProgressBar: React.FC<{
  fraction: number;
  color?: string;
  trackColor?: string;
  height?: number;
}> = ({ fraction, color = 'var(--accent)', trackColor = 'var(--track)', height = 8 }) => {
  const pct = Math.max(0, Math.min(1, Number.isFinite(fraction) ? fraction : 0)) * 100;
  return (
    <div
      className="w-full rounded-full overflow-hidden"
      style={{ height, backgroundColor: trackColor }}
    >
      <div
        className="h-full rounded-full transition-all duration-500"
        style={{ width: `${pct}%`, backgroundColor: color }}
      />
    </div>
  );
};

export const NumberStepper: React.FC<{
  value: number;
  onChange: (value: number) => void;
  step?: number;
  min?: number;
  max?: number;
  label: string;
}> = ({ value, onChange, step = 10, min = 0, max = 2000, label }) => (
  <div className="flex flex-col gap-1.5">
    <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">{label}</span>
    <div className="flex items-center gap-2">
      <button
        type="button"
        onClick={() => onChange(Math.max(min, value - step))}
        className="w-11 h-11 rounded-[12px] border border-[var(--hairline)] bg-[var(--raised)] text-[var(--text-primary)] font-bold text-lg hover:bg-[var(--sunken)] cursor-pointer"
      >
        −
      </button>
      <input
        type="number"
        value={value}
        onChange={(e) => {
          const n = Number(e.target.value);
          if (!Number.isNaN(n)) onChange(Math.max(min, Math.min(max, Math.round(n))));
        }}
        className="flex-1 h-11 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-center text-[16px] font-bold text-[var(--text-primary)] ltr-nums focus:outline-2 focus:outline-[var(--accent)]"
      />
      <button
        type="button"
        onClick={() => onChange(Math.min(max, value + step))}
        className="w-11 h-11 rounded-[12px] border border-[var(--hairline)] bg-[var(--raised)] text-[var(--text-primary)] font-bold text-lg hover:bg-[var(--sunken)] cursor-pointer"
      >
        +
      </button>
    </div>
  </div>
);

export const EmptyPanel: React.FC<{
  icon: React.ReactNode;
  title: string;
  body: string;
  action?: React.ReactNode;
}> = ({ icon, title, body, action }) => (
  <div className="flex flex-col items-center justify-center text-center py-12 px-6 gap-3">
    <div className="w-20 h-20 rounded-full bg-[var(--accent)]/12 text-[var(--accent)] flex items-center justify-center">
      {icon}
    </div>
    <div className="text-[16px] font-semibold text-[var(--text-primary)]">{title}</div>
    <div className="text-[14px] text-[var(--text-tertiary)] max-w-xs leading-[1.6]">{body}</div>
    {action && <div className="mt-1">{action}</div>}
  </div>
);

export const ChildCard: React.FC<{
  initial: string;
  name: string;
  today: string;
  stateLabel: string;
  stateTone: PillTone;
  online: boolean;
  accent: string;
  detail?: string | null;
  cut: boolean;
  onClick: () => void;
  onToggleCut: () => void;
}> = ({ initial, name, today, stateLabel, stateTone, online, accent, detail, cut, onClick, onToggleCut }) => (
  <div className="rounded-[16px] bg-[var(--raised)] border border-[var(--hairline)] p-3.5 flex flex-col gap-2.5">
    <div className="flex items-center gap-3">
      <button
        type="button"
        onClick={onClick}
        className="flex items-center gap-3 flex-1 min-w-0 text-right cursor-pointer"
      >
        <div className="relative shrink-0">
          <div
            className="w-11 h-11 rounded-[12px] flex items-center justify-center text-white font-bold text-[17px]"
            style={{ backgroundColor: accent }}
          >
            {initial}
          </div>
          <span
            className={`absolute -bottom-0.5 -left-0.5 w-3.5 h-3.5 rounded-full border-2 border-[var(--raised)] ${
              online ? 'bg-[var(--positive)]' : 'bg-[var(--text-tertiary)]'
            }`}
            title={online ? 'متصل' : 'مش متصل'}
          />
        </div>
        <div className="flex-1 min-w-0">
          <div className="flex items-center gap-2">
            <span className="text-[15.5px] font-semibold text-[var(--text-primary)] truncate">{name}</span>
            <StatePill text={stateLabel} tone={stateTone} />
          </div>
          <div className="text-[13px] text-[var(--text-secondary)] truncate">{today}</div>
          {detail && (
            <div className="text-[11.5px] text-[var(--text-tertiary)] truncate">{detail}</div>
          )}
        </div>
      </button>
      <button
        type="button"
        onClick={(e) => {
          e.stopPropagation();
          onToggleCut();
        }}
        title={cut ? 'رجّع النت' : 'اقطع النت'}
        aria-label={cut ? 'رجّع النت' : 'اقطع النت'}
        className={`w-10 h-10 rounded-[11px] flex items-center justify-center shrink-0 transition-colors cursor-pointer ${
          cut
            ? 'bg-[var(--danger)]/15 text-[var(--danger)] hover:bg-[var(--danger)]/25'
            : 'bg-[var(--positive)]/14 text-[var(--positive)] hover:bg-[var(--positive)]/22'
        }`}
      >
        {cut ? <WifiOff className="w-[18px] h-[18px]" /> : <Wifi className="w-[18px] h-[18px]" />}
      </button>
    </div>
  </div>
);

export const ConfirmModal: React.FC<{
  open: boolean;
  title: string;
  body: string;
  confirmLabel: string;
  cancelLabel?: string;
  danger?: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}> = ({ open, title, body, confirmLabel, cancelLabel = 'إلغاء', danger, onConfirm, onCancel }) => {
  if (!open) return null;
  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-[2px]"
      onClick={onCancel}
    >
      <div
        className="w-full max-w-sm rounded-[20px] bg-[var(--raised)] border border-[var(--hairline)] p-5 flex flex-col gap-3 shadow-xl"
        onClick={(e) => e.stopPropagation()}
      >
        <h3 className="text-[17px] font-bold text-[var(--text-primary)]">{title}</h3>
        <p className="text-[14px] text-[var(--text-secondary)] leading-[1.6]">{body}</p>
        <div className="flex items-center justify-end gap-2 mt-2">
          <SecondaryButton onClick={onCancel}>{cancelLabel}</SecondaryButton>
          <PrimaryButton danger={danger} onClick={onConfirm}>
            {confirmLabel}
          </PrimaryButton>
        </div>
      </div>
    </div>
  );
};

export interface BottomBarItem {
  id: string;
  label: string;
  icon: React.ReactNode;
}

export const BottomBar: React.FC<{
  items: BottomBarItem[];
  selected: string;
  onSelect: (id: string) => void;
  centerId?: string;
}> = ({ items, selected, onSelect, centerId }) => (
  <div className="fixed bottom-0 inset-x-0 z-30 flex justify-center pointer-events-none px-3 pb-2.5">
    <nav
      aria-label="التنقل الرئيسي"
      className="pointer-events-auto relative w-full max-w-[480px] rounded-[28px] bg-[var(--raised)] border border-[var(--hairline)] shadow-[0_8px_24px_rgba(17,26,46,0.12)] flex items-center justify-around py-1.5 px-1"
    >
      {items.map((item) => {
        const active = item.id === selected;
        if (item.id === centerId) {
          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelect(item.id)}
              aria-label={item.label}
              className="relative -mt-6 w-[56px] h-[56px] rounded-full flex items-center justify-center text-white shadow-lg press-sink cursor-pointer shrink-0 transition-transform"
              style={{
                background: 'linear-gradient(135deg, #0E5F52 0%, #1546B0 100%)',
                outline: active ? '3px solid color-mix(in srgb, var(--accent) 35%, transparent)' : 'none',
              }}
            >
              {item.icon}
            </button>
          );
        }
        return (
          <button
            key={item.id}
            type="button"
            onClick={() => onSelect(item.id)}
            className={`flex-1 flex flex-col items-center justify-center py-1 gap-0.5 cursor-pointer transition-colors min-w-0 ${
              active ? 'text-[var(--accent)]' : 'text-[var(--text-tertiary)] hover:text-[var(--text-secondary)]'
            }`}
          >
            {item.icon}
            <span className="text-[11px] font-semibold whitespace-nowrap truncate max-w-full">
              {item.label}
            </span>
          </button>
        );
      })}
    </nav>
  </div>
);

export const ScreenScaffold: React.FC<{
  title?: string;
  subtitle?: string | null;
  onBack?: () => void;
  onRefresh?: () => void;
  headerTabs?: React.ReactNode;
  bottomBar?: React.ReactNode;
  children: React.ReactNode;
  className?: string;
}> = ({ title, subtitle, onBack, onRefresh, headerTabs, bottomBar, children, className = '' }) => {
  const { state, toggleTheme } = useApp();
  const [showHelp, setShowHelp] = useState(false);

  return (
    <div className="min-h-dvh bg-[var(--base)] flex flex-col">
      <header className="sticky top-0 z-20 bg-[var(--base)]/95 backdrop-blur border-b border-[var(--hairline)]/60">
        <div className="max-w-[560px] mx-auto px-4 py-2.5 flex items-center gap-2">
          {onBack && (
            <button
              type="button"
              onClick={onBack}
              aria-label="رجوع"
              className="w-9 h-9 rounded-full flex items-center justify-center text-[var(--text-primary)] hover:bg-[var(--sunken)] cursor-pointer shrink-0"
            >
              <ArrowRight className="w-5 h-5" />
            </button>
          )}
          <div className="flex-1 min-w-0 flex items-center gap-2">
            {title && (
              <h1 className="text-[18px] font-extrabold text-[var(--text-primary)] truncate">
                {title}
              </h1>
            )}
            {subtitle && (
              <button
                type="button"
                onClick={() => setShowHelp((v) => !v)}
                aria-label="معلومات"
                className="w-7 h-7 rounded-full flex items-center justify-center text-[var(--text-tertiary)] hover:text-[var(--accent)] hover:bg-[var(--sunken)] cursor-pointer shrink-0"
              >
                <HelpCircle className="w-4 h-4" />
              </button>
            )}
          </div>
          <div className="flex items-center gap-1 shrink-0">
            {onRefresh && (
              <button
                type="button"
                onClick={onRefresh}
                aria-label="تحديث"
                title="تحديث البيانات"
                className="w-9 h-9 rounded-full flex items-center justify-center text-[var(--text-secondary)] hover:bg-[var(--sunken)] cursor-pointer"
              >
                <RefreshCw className="w-[18px] h-[18px]" />
              </button>
            )}
            <button
              type="button"
              onClick={toggleTheme}
              aria-label={state.theme === 'dark' ? 'وضع نهاري' : 'وضع ليلي'}
              title={state.theme === 'dark' ? 'وضع نهاري' : 'وضع ليلي'}
              className="w-9 h-9 rounded-full flex items-center justify-center text-[var(--text-secondary)] hover:bg-[var(--sunken)] cursor-pointer"
            >
              {state.theme === 'dark' ? <Sun className="w-[18px] h-[18px]" /> : <Moon className="w-[18px] h-[18px]" />}
            </button>
          </div>
        </div>
        {showHelp && subtitle && (
          <div className="max-w-[560px] mx-auto px-4 pb-2.5">
            <div className="text-[12.5px] text-[var(--text-secondary)] bg-[var(--raised)] border border-[var(--hairline)] rounded-[10px] px-3 py-2 leading-[1.5]">
              {subtitle}
            </div>
          </div>
        )}
        {headerTabs && <div className="max-w-[560px] mx-auto px-4 pb-2">{headerTabs}</div>}
      </header>

      <main
        className={`flex-1 w-full max-w-[560px] mx-auto px-4 pt-4 flex flex-col gap-3.5 ${
          bottomBar ? 'pb-24' : 'pb-10'
        } ${className}`}
      >
        {children}
      </main>

      {bottomBar}
    </div>
  );
};
