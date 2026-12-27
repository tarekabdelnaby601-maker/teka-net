import React, { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { Copy, Check, RefreshCw, Share2, Smartphone, KeyRound, Plus } from 'lucide-react';
import { useApp } from '../store/AppContext';
import {
  NoticeCard,
  Panel,
  PrimaryButton,
  ScreenScaffold,
  SecondaryButton,
  StatePill,
} from '../components/ui';
import { formatCountdown, formatRelative, groupPairingCode } from '../domain';
import { PairingCode } from '../types/models';

export const JoinFamilyScreen: React.FC<{
  onCreateFamily: () => void;
  onJoined: () => void;
}> = ({ onCreateFamily, onJoined }) => {
  const { joinWithCode, state } = useApp();
  const [code, setCode] = useState('');
  const [deviceName, setDeviceName] = useState('');
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    const res = joinWithCode(code, deviceName || 'جهاز جديد');
    if (!res.ok) {
      setError(res.error ?? 'حصلت مشكلة. جرّب تاني.');
      return;
    }
    onJoined();
  };

  return (
    <ScreenScaffold title="Teka net">
      <div className="pt-4 pb-2">
        <h2 className="text-[22px] font-bold text-[var(--text-primary)]">ربط التليفون</h2>
        <p className="text-[14px] text-[var(--text-secondary)] mt-1 leading-[1.6]">
          اكتب الكود اللي ظاهر على الجهاز الرئيسي.
        </p>
      </div>

      {error && <NoticeCard text={error} tone="error" />}

      <form onSubmit={handleSubmit} className="flex flex-col gap-3.5">
        <Panel>
          <label className="flex flex-col gap-1.5">
            <span className="text-[13px] font-semibold text-[var(--text-secondary)]">كود الربط (8 أرقام)</span>
            <input
              type="text"
              inputMode="numeric"
              maxLength={9}
              placeholder="12345678"
              value={code}
              onChange={(e) => {
                setCode(e.target.value.replace(/[^\d]/g, '').slice(0, 8));
                setError(null);
              }}
              className="h-12 px-3.5 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-center text-[22px] tracking-[0.22em] font-bold text-[var(--text-primary)] ltr-nums focus:outline-2 focus:outline-[var(--accent)]"
            />
          </label>

          <label className="flex flex-col gap-1.5">
            <span className="text-[13px] font-semibold text-[var(--text-secondary)]">اسم الجهاز</span>
            <input
              type="text"
              placeholder="مثلاً: موبايل عمر"
              value={deviceName}
              onChange={(e) => setDeviceName(e.target.value)}
              className="h-11 px-3.5 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
            />
          </label>

          <div className="flex gap-2 pt-1">
            <PrimaryButton type="submit" className="flex-1" disabled={code.length !== 8}>
              <KeyRound className="w-4 h-4" />
              ربط
            </PrimaryButton>
            {code && (
              <SecondaryButton onClick={() => setCode('')}>امسح الكود</SecondaryButton>
            )}
          </div>
          <p className="text-[12px] text-[var(--text-tertiary)] leading-[1.55]">
            بعد الربط، التليفون ده بيتبع الجهاز الرئيسي، ومش هينفع يبقى هو الرئيسي.
          </p>
        </Panel>
      </form>

      {state.pairingCodes.some((c) => !c.used && c.expiresAt > Date.now()) && (
        <NoticeCard
          tone="info"
          text={`فيه كود ربط ساري محلياً للتجربة: ${state.pairingCodes.find((c) => !c.used && c.expiresAt > Date.now())?.code}`}
        />
      )}

      <div className="pt-2">
        <SecondaryButton onClick={onCreateFamily} className="w-full">
          <Plus className="w-4 h-4" />
          مفيش كود؟ اعمل عيلة جديدة
        </SecondaryButton>
      </div>
    </ScreenScaffold>
  );
};

export const CreateFamilyScreen: React.FC<{
  onBack: () => void;
  onCreated: () => void;
}> = ({ onBack, onCreated }) => {
  const { createFamily } = useApp();
  const [familyName, setFamilyName] = useState('');
  const [deviceName, setDeviceName] = useState('');
  const [pin, setPin] = useState('');
  const [pinConfirm, setPinConfirm] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    if (familyName.trim().length < 2) {
      setError('اكتب اسم العيلة (حرفين على الأقل).');
      return;
    }
    if (!deviceName.trim()) {
      setError('اكتب اسم للتليفون.');
      return;
    }
    if (pin.trim().length > 0) {
      if (!/^\d{4,6}$/.test(pin.trim())) {
        setError('الكود لازم يكون من 4 لـ 6 أرقام.');
        return;
      }
      if (pin.trim() !== pinConfirm.trim()) {
        setError('الكودين مش زي بعض.');
        return;
      }
    }
    setBusy(true);
    await createFamily(familyName.trim(), deviceName.trim(), pin.trim() || undefined);
    setBusy(false);
    onCreated();
  };

  return (
    <ScreenScaffold title="عيلة جديدة" onBack={onBack}>
      <p className="text-[14px] text-[var(--text-secondary)] leading-[1.6]">
        اسم العيلة، واسم التليفون، وكود التحكم اختياري لو عايز تقفل لوحة التحكم.
      </p>

      {error && <NoticeCard text={error} tone="error" />}

      <form onSubmit={handleSubmit} className="flex flex-col gap-3.5">
        <Panel>
          <label className="flex flex-col gap-1.5">
            <span className="text-[13px] font-semibold text-[var(--text-secondary)]">اسم العيلة</span>
            <input
              type="text"
              placeholder="مثلاً: عيلة حسني"
              value={familyName}
              onChange={(e) => setFamilyName(e.target.value)}
              className="h-11 px-3.5 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
            />
          </label>

          <label className="flex flex-col gap-1.5">
            <span className="text-[13px] font-semibold text-[var(--text-secondary)]">اسم التليفون ده</span>
            <input
              type="text"
              placeholder="مثلاً: موبايل طارق"
              value={deviceName}
              onChange={(e) => setDeviceName(e.target.value)}
              className="h-11 px-3.5 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[15px] text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
            />
          </label>
        </Panel>

        <Panel>
          <label className="flex flex-col gap-1.5">
            <span className="text-[13px] font-semibold text-[var(--text-secondary)]">كود التحكم (اختياري)</span>
            <input
              type="password"
              inputMode="numeric"
              maxLength={6}
              placeholder="من 4 لـ 6 أرقام"
              value={pin}
              onChange={(e) => setPin(e.target.value.replace(/[^\d]/g, '').slice(0, 6))}
              className="h-11 px-3.5 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[16px] tracking-[0.2em] text-center ltr-nums text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
            />
          </label>
          <label className="flex flex-col gap-1.5">
            <span className="text-[13px] font-semibold text-[var(--text-secondary)]">تأكيد الكود (لو حطيته)</span>
            <input
              type="password"
              inputMode="numeric"
              maxLength={6}
              placeholder="عيد نفس الكود"
              value={pinConfirm}
              onChange={(e) => setPinConfirm(e.target.value.replace(/[^\d]/g, '').slice(0, 6))}
              className="h-11 px-3.5 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[16px] tracking-[0.2em] text-center ltr-nums text-[var(--text-primary)] focus:outline-2 focus:outline-[var(--accent)]"
            />
          </label>
          <p className="text-[12px] text-[var(--text-tertiary)] leading-[1.55]">
            اختياري. سيبه فاضي لو مش عايز قفل، وتقدر تفعّله أو تشيله بعدين من الإعدادات.
          </p>
        </Panel>

        <PrimaryButton type="submit" disabled={busy} className="w-full">
          إنشاء العيلة
        </PrimaryButton>
      </form>
    </ScreenScaffold>
  );
};

export const PairingScreen: React.FC<{ onDone: () => void }> = ({ onDone }) => {
  const { state, watchedDevices, generatePairingCode } = useApp();
  const [active, setActive] = useState<PairingCode | null>(null);
  const [qrUrl, setQrUrl] = useState<string>('');
  const [now, setNow] = useState(Date.now());
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    const existing = state.pairingCodes.find((c) => !c.used && c.expiresAt > Date.now());
    setActive(existing ?? generatePairingCode());
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  useEffect(() => {
    if (!active) return;
    const link = `tekanet://pair?code=${active.code}`;
    QRCode.toDataURL(link, {
      width: 210,
      margin: 2,
      color: { dark: '#0E5F52', light: '#FFFFFF' },
    })
      .then(setQrUrl)
      .catch(() => setQrUrl(''));
  }, [active]);

  const remaining = active ? active.expiresAt - now : 0;
  const expired = remaining <= 0;

  const handleCopy = () => {
    if (!active) return;
    navigator.clipboard?.writeText(active.code).catch(() => {});
    setCopied(true);
    setTimeout(() => setCopied(false), 1800);
  };

  const handleShare = () => {
    if (!active) return;
    const family = state.family?.name ?? '';
    const text = `كود ربط ${family} على \u2066Teka net\u2069: ${active.code}. صالح 10 دقايق.`;
    if (navigator.share) {
      navigator.share({ text }).catch(() => {});
    } else {
      navigator.clipboard?.writeText(text).catch(() => {});
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    }
  };

  return (
    <ScreenScaffold title="كود الربط" onBack={onDone}>
      <p className="text-[14px] text-[var(--text-secondary)] leading-[1.6]">
        على التليفون التاني: افتح التطبيق، اختار «ربط التليفون»، واكتب الكود ده. الكود صالح 10 دقايق، وبيتستخدم مرة واحدة.
      </p>

      <Panel className="items-center text-center py-6">
        {active && !expired ? (
          <>
            <div className="text-[38px] font-extrabold tracking-[0.14em] text-[var(--accent)] ltr-nums">
              {groupPairingCode(active.code)}
            </div>
            <div className="text-[13px] font-semibold text-[var(--text-secondary)] ltr-nums">
              فاضل {formatCountdown(remaining)}
            </div>

            {qrUrl && (
              <div className="mt-2 p-3 rounded-[16px] bg-white border border-[var(--hairline)] inline-flex">
                <img src={qrUrl} alt="QR كود الربط" className="w-[180px] h-[180px]" />
              </div>
            )}
            <p className="text-[12px] text-[var(--text-tertiary)] max-w-xs leading-[1.5]">
              أو صوّر الكود بكاميرا التليفون التاني، وهيفتح التطبيق والكود جاهز فيه.
            </p>
            <div className="flex flex-wrap items-center justify-center gap-2 mt-2 w-full">
              <SecondaryButton onClick={handleCopy} className="flex-1">
                {copied ? <Check className="w-4 h-4 text-[var(--positive)]" /> : <Copy className="w-4 h-4" />}
                {copied ? 'اتنسخ' : 'نسخ الكود'}
              </SecondaryButton>
              <SecondaryButton onClick={handleShare} className="flex-1">
                <Share2 className="w-4 h-4" />
                مشاركة
              </SecondaryButton>
            </div>
            <SecondaryButton onClick={() => setActive(generatePairingCode())} className="w-full">
              <RefreshCw className="w-4 h-4" />
              كود جديد
            </SecondaryButton>
          </>
        ) : (
          <>
            <div className="text-[17px] font-bold text-[var(--danger)]">انتهت صلاحية الكود</div>
            <p className="text-[13px] text-[var(--text-secondary)]">اعمل كود جديد واستخدمه بدل القديم.</p>
            <PrimaryButton onClick={() => setActive(generatePairingCode())}>
              <RefreshCw className="w-4 h-4" />
              كود جديد
            </PrimaryButton>
          </>
        )}
      </Panel>

      <p className="text-[12px] text-[var(--text-tertiary)] text-center">
        الكود بيقف شغّال أول ما جهاز يستخدمه.
      </p>

      <Panel>
        <div className="text-[14px] font-semibold text-[var(--text-primary)]">الأجهزة المربوطة</div>
        {watchedDevices.length === 0 ? (
          <div className="text-[13px] text-[var(--text-tertiary)]">لسه مفيش أجهزة تانية مربوطة.</div>
        ) : (
          <div className="flex flex-col gap-2">
            {watchedDevices.map((d) => (
              <div key={d.deviceId} className="flex items-center gap-3 py-1">
                <Smartphone className="w-4 h-4 text-[var(--accent)] shrink-0" />
                <div className="flex-1 min-w-0">
                  <div className="text-[14px] font-semibold text-[var(--text-primary)] truncate">{d.displayName}</div>
                  <div className="text-[11.5px] text-[var(--text-tertiary)]">
                    {d.online ? 'متصل' : `آخر ظهور ${formatRelative(d.lastSeenAt)}`}
                  </div>
                </div>
                <StatePill text={d.online ? 'متصل' : 'مش متصل'} tone={d.online ? 'allowed' : 'neutral'} />
              </div>
            ))}
          </div>
        )}
      </Panel>

      <PrimaryButton onClick={onDone} className="w-full">
        تمام
      </PrimaryButton>
    </ScreenScaffold>
  );
};
