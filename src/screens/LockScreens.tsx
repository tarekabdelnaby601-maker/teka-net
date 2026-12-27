import React, { useEffect, useState } from 'react';
import { Lock, ShieldCheck } from 'lucide-react';
import { useApp } from '../store/AppContext';
import {
  ConfirmModal,
  NoticeCard,
  Panel,
  PrimaryButton,
  ScreenScaffold,
  SecondaryButton,
} from '../components/ui';
import { Lockout, verifySecret } from '../domain';

export const ParentLockScreen: React.FC<{ onUnlocked: () => void }> = ({ onUnlocked }) => {
  const {
    state,
    unlockParent,
    clearParentPin,
    recordPinFailure,
    resetPinFailures,
  } = useApp();
  const [pin, setPin] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [forgotOpen, setForgotOpen] = useState(false);
  const [now, setNow] = useState(Date.now());

  const lockedUntil = state.pinLock?.lockedUntil ?? 0;
  const remainingSec = Math.max(0, Math.ceil((lockedUntil - now) / 1000));

  useEffect(() => {
    if (remainingSec <= 0) return;
    const t = window.setInterval(() => setNow(Date.now()), 500);
    return () => window.clearInterval(t);
  }, [remainingSec]);

  const handleUnlock = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!state.pinLock || remainingSec > 0) return;
    const ok = await verifySecret(pin, state.pinLock.hash, state.pinLock.salt);
    if (ok) {
      resetPinFailures();
      unlockParent();
      onUnlocked();
      return;
    }
    const nextFailed = state.pinLock.failedAttempts + 1;
    let nextLockoutCount = state.pinLock.lockoutCount;
    let nextLockedUntil = 0;
    if (nextFailed >= Lockout.MAX_ATTEMPTS) {
      nextLockoutCount += 1;
      nextLockedUntil = Date.now() + Lockout.lockoutSeconds(nextLockoutCount) * 1000;
    } else {
      const wait = Lockout.waitMillis(nextFailed);
      if (wait > 0) nextLockedUntil = Date.now() + wait;
    }
    recordPinFailure(nextFailed, nextLockedUntil, nextLockoutCount);
    setPin('');
    setNow(Date.now());
    setError('الكود غلط. جرّب تاني.');
  };

  return (
    <ScreenScaffold title="لوحة التحكم مقفولة">
      <div className="pt-8 flex flex-col items-center text-center gap-2">
        <div className="w-16 h-16 rounded-full bg-[var(--accent)]/12 text-[var(--accent)] flex items-center justify-center">
          <Lock className="w-8 h-8" />
        </div>
        <h2 className="text-[20px] font-bold text-[var(--text-primary)]">اكتب كود التحكم</h2>
        <p className="text-[14px] text-[var(--text-secondary)]">اكتب كود التحكم عشان تكمل.</p>
      </div>

      {remainingSec > 0 && (
        <NoticeCard tone="warning" text={`استنى ${remainingSec} ثانية وحاول تاني.`} />
      )}
      {error && remainingSec <= 0 && <NoticeCard tone="error" text={error} />}

      <form onSubmit={handleUnlock}>
        <Panel>
          <input
            type="password"
            inputMode="numeric"
            maxLength={6}
            value={pin}
            disabled={remainingSec > 0}
            onChange={(e) => {
              setPin(e.target.value.replace(/[^\d]/g, '').slice(0, 6));
              setError(null);
            }}
            placeholder="••••"
            className="h-12 px-4 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-center text-[24px] tracking-[0.35em] ltr-nums text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
          />
          <PrimaryButton type="submit" disabled={remainingSec > 0 || pin.length < 4} className="w-full">
            فتح
          </PrimaryButton>
          <button
            type="button"
            onClick={() => setForgotOpen(true)}
            className="text-[13px] font-semibold text-[var(--accent)] hover:underline py-1 cursor-pointer"
          >
            نسيت الكود؟
          </button>
        </Panel>
      </form>

      <ConfirmModal
        open={forgotOpen}
        title="نسيت كود التحكم"
        body="مفيش طريقة نرجّع بيها الكود. لو مسحت الكود، لوحة التحكم هتفتح لأي حد شايل الجهاز لحد ما تحط كود جديد من الإعدادات."
        confirmLabel="امسح الكود وافتح"
        danger
        onCancel={() => setForgotOpen(false)}
        onConfirm={() => {
          setForgotOpen(false);
          clearParentPin();
          onUnlocked();
        }}
      />
    </ScreenScaffold>
  );
};

export const AppLockOverlay: React.FC = () => {
  const {
    state,
    appUnlocked,
    unlockApp,
    clearAppPassword,
    recordAppLockFailure,
    resetAppLockFailures,
  } = useApp();
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [showForgot, setShowForgot] = useState(false);
  const [recoverySent, setRecoverySent] = useState(false);
  const [now, setNow] = useState(Date.now());

  const lockedUntil = state.appLock.lockedUntil;
  const remainingSec = Math.max(0, Math.ceil((lockedUntil - now) / 1000));

  useEffect(() => {
    if (!state.appLock.enabled || appUnlocked || remainingSec <= 0) return;
    const t = window.setInterval(() => setNow(Date.now()), 500);
    return () => window.clearInterval(t);
  }, [state.appLock.enabled, appUnlocked, remainingSec]);

  if (!state.appLock.enabled || appUnlocked) return null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (remainingSec > 0) return;
    const ok = await verifySecret(password, state.appLock.hash, state.appLock.salt);
    if (ok) {
      resetAppLockFailures();
      setPassword('');
      unlockApp();
      return;
    }
    const nextFailed = state.appLock.failedAttempts + 1;
    let nextLockoutCount = state.appLock.lockoutCount;
    let nextLockedUntil = 0;
    if (nextFailed >= Lockout.MAX_ATTEMPTS) {
      nextLockoutCount += 1;
      nextLockedUntil = Date.now() + Lockout.lockoutSeconds(nextLockoutCount) * 1000;
    } else {
      const wait = Lockout.waitMillis(nextFailed);
      if (wait > 0) nextLockedUntil = Date.now() + wait;
    }
    recordAppLockFailure(nextFailed, nextLockedUntil, nextLockoutCount);
    setPassword('');
    setNow(Date.now());
    setError('الباسورد غلط.');
  };

  return (
    <div className="fixed inset-0 z-50 bg-[var(--base)] flex flex-col items-center justify-center p-4">
      <div className="w-full max-w-sm flex flex-col gap-4">
        <div className="flex flex-col items-center text-center gap-2">
          <div className="w-16 h-16 rounded-full bg-[var(--accent)]/12 text-[var(--accent)] flex items-center justify-center">
            <ShieldCheck className="w-8 h-8" />
          </div>
          <h2 className="text-[20px] font-bold text-[var(--text-primary)]">التطبيق مقفول</h2>
          <p className="text-[14px] text-[var(--text-secondary)]">اكتب الباسورد اللي ظبطته في الإعدادات.</p>
        </div>

        {remainingSec > 0 && (
          <NoticeCard tone="warning" text={`استنى ${remainingSec} ثانية وحاول تاني.`} />
        )}
        {error && remainingSec <= 0 && <NoticeCard tone="error" text={error} />}

        {!showForgot ? (
          <form onSubmit={handleSubmit}>
            <Panel>
              <input
                type="password"
                value={password}
                disabled={remainingSec > 0}
                onChange={(e) => {
                  setPassword(e.target.value);
                  setError(null);
                }}
                placeholder="الباسورد"
                className="h-12 px-4 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
              />
              <PrimaryButton type="submit" disabled={remainingSec > 0 || !password} className="w-full">
                افتح
              </PrimaryButton>
              <button
                type="button"
                onClick={() => setShowForgot(true)}
                className="text-[13px] font-semibold text-[var(--accent)] hover:underline py-1 cursor-pointer"
              >
                نسيت الباسورد
              </button>
            </Panel>
          </form>
        ) : (
          <Panel>
            {state.linkedEmail ? (
              <>
                <p className="text-[13.5px] text-[var(--text-secondary)] leading-[1.6]">
                  هنبعتلك رسالة على <span className="ltr-nums font-semibold">{state.linkedEmail}</span>. افتحها من نفس الجهاز، والقفل هيتشال.
                </p>
                {recoverySent ? (
                  <>
                    <NoticeCard tone="info" text="الرسالة اتبعتت (محلياً للتجربة). دوس تحت لإزالة القفل." />
                    <PrimaryButton onClick={() => { clearAppPassword(); setShowForgot(false); }} className="w-full">
                      إزالة القفل
                    </PrimaryButton>
                  </>
                ) : (
                  <PrimaryButton onClick={() => setRecoverySent(true)} className="w-full">
                    ابعت الرسالة
                  </PrimaryButton>
                )}
              </>
            ) : (
              <p className="text-[13.5px] text-[var(--text-secondary)] leading-[1.6]">
                مفيش إيميل مربوط، فمفيش طريق رجوع من هنا. الطريق الوحيد مسح بيانات التطبيق والبدء من الأول.
              </p>
            )}
            <SecondaryButton onClick={() => setShowForgot(false)} className="w-full">
              رجوع
            </SecondaryButton>
          </Panel>
        )}
      </div>
    </div>
  );
};

export const ControlCodeDialog: React.FC<{
  open: boolean;
  entering: boolean;
  onConfirm: () => void;
  onCancel: () => void;
}> = ({ open, entering, onConfirm, onCancel }) => {
  const { state } = useApp();
  const [code, setCode] = useState('');
  const [wrong, setWrong] = useState(false);

  if (!open) return null;

  const handleConfirm = async () => {
    if (!state.pinLock) {
      onConfirm();
      setCode('');
      setWrong(false);
      return;
    }
    const ok = await verifySecret(code, state.pinLock.hash, state.pinLock.salt);
    if (ok) {
      setCode('');
      setWrong(false);
      onConfirm();
    } else {
      setWrong(true);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 p-4 backdrop-blur-[2px]"
      onClick={onCancel}
    >
      <div
        className="w-full max-w-sm rounded-[20px] bg-[var(--raised)] border border-[var(--hairline)] p-5 flex flex-col gap-3 shadow-xl"
        onClick={(e) => e.stopPropagation()}
      >
        <h3 className="text-[17px] font-bold text-[var(--text-primary)]">
          {entering ? 'وضع الطفل للتجربة' : 'رجوع لوضع الجهاز الرئيسي'}
        </h3>
        <p className="text-[13.5px] text-[var(--text-secondary)] leading-[1.6]">
          {entering
            ? 'هيتعرض التطبيق بوضع الطفل على الجهاز ده بس. العيلة وبيانات وضع الجهاز الرئيسي مش هتتغير، والرجوع في أي وقت.'
            : 'هترجع لوضع الجهاز الرئيسي، وكل حاجة زي ما كانت.'}
        </p>
        {state.pinLock && (
          <label className="flex flex-col gap-1">
            <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">كود التحكم</span>
            <input
              type="password"
              inputMode="numeric"
              maxLength={6}
              value={code}
              onChange={(e) => {
                setCode(e.target.value.replace(/[^\d]/g, '').slice(0, 6));
                setWrong(false);
              }}
              className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-center text-[18px] tracking-[0.25em] ltr-nums text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
            />
            {wrong && <span className="text-[12px] text-[var(--danger)]">الكود مش صح.</span>}
          </label>
        )}
        <div className="flex items-center justify-end gap-2 mt-1">
          <SecondaryButton onClick={() => { setCode(''); setWrong(false); onCancel(); }}>
            إلغاء
          </SecondaryButton>
          <PrimaryButton onClick={handleConfirm} disabled={Boolean(state.pinLock && !code)}>
            تمام
          </PrimaryButton>
        </div>
      </div>
    </div>
  );
};
