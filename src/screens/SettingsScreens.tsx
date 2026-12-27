import React, { useState } from 'react';
import {
  Activity,
  Check,
  Download,
  KeyRound,
  Lock,
  Mail,
  ShieldCheck,
  Sliders,
  Trash2,
  Upload,
} from 'lucide-react';
import { useApp } from '../store/AppContext';
import {
  ConfirmModal,
  DashSection,
  DividerLine,
  ListRow,
  NoticeCard,
  Panel,
  PrimaryButton,
  ProgressBar,
  ScreenScaffold,
  SecondaryButton,
  StatePill,
  SwitchRow,
} from '../components/ui';
import { formatSize, formatTimeClock, verifySecret } from '../domain';
import { APP_VERSION, APP_VERSION_CODE, PIN_MAX_LENGTH, PIN_MIN_LENGTH } from '../types/models';
import { ParentRoute } from './ParentHomeScreen';

export const SettingsScreen: React.FC<{
  onBack: () => void;
  onNavigate: (route: ParentRoute) => void;
}> = ({ onBack, onNavigate }) => {
  const {
    state,
    watchedDevices,
    linkEmail,
    confirmPendingEmail,
    cancelPendingEmail,
    setAppPassword,
    clearAppPassword,
    setAppBiometric,
    resetPairing,
    resetAllData,
    setChildDataNotices,
  } = useApp();

  const [emailInput, setEmailInput] = useState('');
  const [emailError, setEmailError] = useState<string | null>(null);
  const [newAppPass, setNewAppPass] = useState('');
  const [appPassSaved, setAppPassSaved] = useState(false);
  const [appPassError, setAppPassError] = useState<string | null>(null);
  const [confirmUnlink, setConfirmUnlink] = useState(false);
  const [confirmReset, setConfirmReset] = useState(false);

  const handleLinkEmail = (e: React.FormEvent) => {
    e.preventDefault();
    const cleaned = emailInput.trim();
    if (!cleaned || !cleaned.includes('@')) {
      setEmailError('اكتب إيميل صحيح.');
      return;
    }
    setEmailError(null);
    linkEmail(cleaned);
    setEmailInput('');
  };

  const handleSaveAppPass = async (e: React.FormEvent) => {
    e.preventDefault();
    if (newAppPass.trim().length < 4) {
      setAppPassError('الباسورد لازم يكون 4 حروف أو أرقام على الأقل.');
      return;
    }
    setAppPassError(null);
    await setAppPassword(newAppPass.trim());
    setNewAppPass('');
    setAppPassSaved(true);
    window.setTimeout(() => setAppPassSaved(false), 2000);
  };

  return (
    <ScreenScaffold
      title="إعدادات التطبيق"
      subtitle="ربط الإيميل، قفل التطبيق المنفصل عن كود التحكم، وإدارة الربط."
      onBack={onBack}
    >
      <DashSection title="ربط الحساب بالإيميل">
        <Panel>
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-[14.5px] font-semibold text-[var(--text-primary)]">
              <Mail className="w-4 h-4 text-[var(--accent)]" />
              الإيميل
            </div>
            <StatePill
              text={state.linkedEmail ? 'مربوط' : state.pendingEmail ? 'في انتظار التأكيد' : 'مش مربوط'}
              tone={state.linkedEmail ? 'allowed' : state.pendingEmail ? 'warning' : 'neutral'}
            />
          </div>

          {state.linkedEmail ? (
            <div className="text-[13.5px] text-[var(--text-secondary)] ltr-nums text-left">
              {state.linkedEmail}
            </div>
          ) : state.pendingEmail ? (
            <div className="flex flex-col gap-2">
              <NoticeCard
                tone="info"
                text={`بعتنا رابط تأكيد (محاكاة محلية في المتصفح) على ${state.pendingEmail}.`}
              />
              <div className="flex gap-2">
                <PrimaryButton onClick={confirmPendingEmail} className="flex-1">
                  تأكيد الإيميل
                </PrimaryButton>
                <SecondaryButton onClick={cancelPendingEmail}>إلغاء</SecondaryButton>
              </div>
            </div>
          ) : (
            <form onSubmit={handleLinkEmail} className="flex flex-col gap-2">
              <div className="text-[12.5px] text-[var(--text-tertiary)] leading-[1.5]">
                اختياري — بيساعدك تسترجع حساب الجهاز الرئيسي. في نسخة الويب مفيش إرسال إيميل فعلي.
              </div>
              <div className="flex gap-2">
                <input
                  type="email"
                  dir="ltr"
                  placeholder="name@example.com"
                  value={emailInput}
                  onChange={(e) => {
                    setEmailInput(e.target.value);
                    setEmailError(null);
                  }}
                  className="flex-1 h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[14px] text-[var(--text-primary)]"
                />
                <SecondaryButton type="submit">ربط</SecondaryButton>
              </div>
              {emailError && <div className="text-[12px] text-[var(--danger)]">{emailError}</div>}
            </form>
          )}
        </Panel>
      </DashSection>

      <DashSection title="كود التحكم (للجهاز الرئيسي)">
        <Panel>
          <ListRow
            icon={<KeyRound className="w-[18px] h-[18px]" />}
            title="كود التحكم"
            meta={state.session.hasPin ? 'مفعّل — مطلوب قبل تعديل القواعد' : 'اختياري ومقفول دلوقتي'}
            pill={{ text: state.session.hasPin ? 'شغال' : 'مش مفعّل', tone: state.session.hasPin ? 'allowed' : 'neutral' }}
            onClick={() => onNavigate({ name: 'controlCode' })}
          />
        </Panel>
      </DashSection>

      <DashSection title="باسورد قفل التطبيق (منفصل)">
        <Panel>
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-2 text-[14.5px] font-semibold text-[var(--text-primary)]">
              <Lock className="w-4 h-4 text-[var(--accent-alt)]" />
              قفل فتح التطبيق
            </div>
            <StatePill
              text={state.appLock.enabled ? 'مفعّل' : 'مقفول'}
              tone={state.appLock.enabled ? 'allowed' : 'neutral'}
            />
          </div>
          <div className="text-[12.5px] text-[var(--text-tertiary)] leading-[1.5]">
            ده قفل مستقل عن كود التحكم: بيحمي فتح التطبيق نفسه.
          </div>

          <form onSubmit={handleSaveAppPass} className="flex gap-2">
            <input
              type="password"
              placeholder={state.appLock.enabled ? 'باسورد جديد' : 'اكتب باسورد (4+ حروف)'}
              value={newAppPass}
              onChange={(e) => {
                setNewAppPass(e.target.value);
                setAppPassError(null);
              }}
              className="flex-1 h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[14px] text-[var(--text-primary)]"
            />
            <PrimaryButton type="submit">{state.appLock.enabled ? 'تغيير' : 'تفعيل'}</PrimaryButton>
          </form>
          {appPassError && <div className="text-[12px] text-[var(--danger)]">{appPassError}</div>}
          {appPassSaved && <div className="text-[12px] text-[var(--positive)]">الباسورد اتحفظ.</div>}

          {state.appLock.enabled && (
            <>
              <DividerLine />
              <SwitchRow
                title="فتح بالبصمة"
                subtitle="محاكاة زر بصمة في نسخة الويب"
                checked={state.appLock.biometricEnabled}
                onChange={setAppBiometric}
              />
              <SecondaryButton danger onClick={clearAppPassword}>
                إلغاء باسورد التطبيق
              </SecondaryButton>
            </>
          )}
        </Panel>
      </DashSection>

      <DashSection title="الأجهزة والتشخيص">
        <Panel>
          <SwitchRow
            title="إشعارات الحصة للأجهزة"
            subtitle="السماح بعرض تنبيهات الاستهلاك على شاشات الأطفال"
            checked={state.childDataNotices}
            onChange={setChildDataNotices}
          />
          <DividerLine />
          <ListRow
            icon={<Activity className="w-[18px] h-[18px]" />}
            title="فحص التطبيق"
            meta="14 فحص وقرار الحجب الحالي"
            onClick={() => onNavigate({ name: 'selfTest' })}
          />
          {watchedDevices[0] && (
            <>
              <DividerLine />
              <ListRow
                icon={<Sliders className="w-[18px] h-[18px]" />}
                title="إدارة الميزات"
                meta={`تخصيص الميزات على ${watchedDevices[0].displayName}`}
                onClick={() => onNavigate({ name: 'features', deviceId: watchedDevices[0].deviceId })}
              />
            </>
          )}
          <DividerLine />
          <ListRow
            icon={<Upload className="w-[18px] h-[18px]" />}
            title="نشر تحديث للتطبيق"
            meta={`النسخة الحالية ${APP_VERSION} (${APP_VERSION_CODE})`}
            onClick={() => onNavigate({ name: 'update' })}
          />
        </Panel>
      </DashSection>

      <DashSection title="الربط والبيانات" accent="var(--danger)">
        <Panel>
          <SecondaryButton onClick={() => setConfirmUnlink(true)}>
            <Trash2 className="w-4 h-4" />
            امسح الربط وابدأ من الأول
          </SecondaryButton>
          <SecondaryButton danger onClick={() => setConfirmReset(true)}>
            مسح كل البيانات وإرجاع التجربة
          </SecondaryButton>
        </Panel>
      </DashSection>

      <ConfirmModal
        open={confirmUnlink}
        title="امسح الربط؟"
        body="هيرجعك لشاشة إنشاء العيلة أو الربط بكود جديد. تقدر تربط الجهاز تاني بعدين."
        confirmLabel="امسح الربط"
        danger
        onConfirm={() => {
          setConfirmUnlink(false);
          resetPairing();
        }}
        onCancel={() => setConfirmUnlink(false)}
      />

      <ConfirmModal
        open={confirmReset}
        title="إرجاع البيانات الافتراضية؟"
        body="كل التعديلات المحلية في المتصفح هتتمسح وهيرجع مثال عيلة حسني."
        confirmLabel="إرجاع"
        danger
        onConfirm={() => {
          setConfirmReset(false);
          resetAllData();
        }}
        onCancel={() => setConfirmReset(false)}
      />
    </ScreenScaffold>
  );
};

export const ControlCodeScreen: React.FC<{ onBack: () => void }> = ({ onBack }) => {
  const { state, setParentPin, clearParentPin } = useApp();
  const [currentPin, setCurrentPin] = useState('');
  const [newPin, setNewPin] = useState('');
  const [confirmPin, setConfirmPin] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [savedMsg, setSavedMsg] = useState<string | null>(null);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setSavedMsg(null);
    if (state.session.hasPin && state.pinLock) {
      const ok = await verifySecret(currentPin, state.pinLock.hash, state.pinLock.salt);
      if (!ok) {
        setError('الكود الحالي غلط.');
        return;
      }
    }
    const clean = newPin.trim();
    if (!new RegExp(`^\\d{${PIN_MIN_LENGTH},${PIN_MAX_LENGTH}}$`).test(clean)) {
      setError(`الكود لازم يكون من ${PIN_MIN_LENGTH} لـ ${PIN_MAX_LENGTH} أرقام.`);
      return;
    }
    if (clean !== confirmPin.trim()) {
      setError('التأكيد مش مطابق.');
      return;
    }
    await setParentPin(clean);
    setCurrentPin('');
    setNewPin('');
    setConfirmPin('');
    setSavedMsg('كود التحكم اتفعل.');
  };

  const handleClear = async () => {
    setError(null);
    setSavedMsg(null);
    if (state.session.hasPin && state.pinLock) {
      const ok = await verifySecret(currentPin, state.pinLock.hash, state.pinLock.salt);
      if (!ok) {
        setError('اكتب الكود الحالي الأول عشان تقدر تلغيه.');
        return;
      }
    }
    clearParentPin();
    setCurrentPin('');
    setSavedMsg('كود التحكم اتلغى.');
  };

  return (
    <ScreenScaffold
      title="كود التحكم"
      subtitle="كود اختياري (مقفول افتراضياً) لحماية إعدادات الجهاز الرئيسي."
      onBack={onBack}
    >
      <Panel>
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-[15px] font-semibold text-[var(--text-primary)]">
            <ShieldCheck className="w-5 h-5 text-[var(--accent)]" />
            حالة الكود
          </div>
          <StatePill
            text={state.session.hasPin ? 'مفعّل' : 'اختياري (مقفول)'}
            tone={state.session.hasPin ? 'allowed' : 'neutral'}
          />
        </div>
        <div className="text-[13px] text-[var(--text-secondary)] leading-[1.6]">
          الكود اختياري. لما تفعّله هيطلب منك عند فتح الجهاز الرئيسي أو تعديل القواعد.
        </div>
      </Panel>

      {error && <NoticeCard tone="error" text={error} />}
      {savedMsg && <NoticeCard tone="info" text={savedMsg} />}

      <form onSubmit={handleSave}>
        <Panel>
          {state.session.hasPin && (
            <label className="flex flex-col gap-1">
              <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">الكود الحالي</span>
              <input
                type="password"
                inputMode="numeric"
                maxLength={PIN_MAX_LENGTH}
                value={currentPin}
                onChange={(e) => setCurrentPin(e.target.value.replace(/[^\d]/g, ''))}
                className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[16px] tracking-widest text-center ltr-nums text-[var(--text-primary)]"
              />
            </label>
          )}
          <label className="flex flex-col gap-1">
            <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">
              {state.session.hasPin ? 'الكود الجديد' : 'كود من 4 إلى 6 أرقام'}
            </span>
            <input
              type="password"
              inputMode="numeric"
              maxLength={PIN_MAX_LENGTH}
              value={newPin}
              onChange={(e) => setNewPin(e.target.value.replace(/[^\d]/g, ''))}
              className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[16px] tracking-widest text-center ltr-nums text-[var(--text-primary)]"
            />
          </label>
          <label className="flex flex-col gap-1">
            <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">تأكيد الكود</span>
            <input
              type="password"
              inputMode="numeric"
              maxLength={PIN_MAX_LENGTH}
              value={confirmPin}
              onChange={(e) => setConfirmPin(e.target.value.replace(/[^\d]/g, ''))}
              className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[16px] tracking-widest text-center ltr-nums text-[var(--text-primary)]"
            />
          </label>
          <PrimaryButton type="submit" className="w-full mt-1">
            <Check className="w-4 h-4" />
            {state.session.hasPin ? 'تغيير الكود' : 'تفعيل الكود'}
          </PrimaryButton>
          {state.session.hasPin && (
            <SecondaryButton danger onClick={handleClear} className="w-full">
              إلغاء كود التحكم
            </SecondaryButton>
          )}
        </Panel>
      </form>
    </ScreenScaffold>
  );
};

export const UpdateScreen: React.FC<{ onBack: () => void }> = ({ onBack }) => {
  const { state, publishUpdate, toggleForcedUpdate } = useApp();
  const [versionName, setVersionName] = useState('0.9.130');
  const [versionCode, setVersionCode] = useState(String(APP_VERSION_CODE + 1));
  const [forced, setForced] = useState(false);
  const [selectedFile, setSelectedFile] = useState<{ name: string; size: number } | null>(null);
  const [downloading, setDownloading] = useState<number | null>(null);

  const handlePublish = (e: React.FormEvent) => {
    e.preventDefault();
    const code = Number(versionCode) || APP_VERSION_CODE + 1;
    publishUpdate({
      versionName: versionName.trim() || '0.9.130',
      versionCode: code,
      fileName: selectedFile?.name ?? `teka-net-${versionName.trim() || '0.9.130'}.apk`,
      sizeBytes: selectedFile?.size ?? 14_200_000,
      forced,
      packageName: 'com.tarek.tekanet',
    });
  };

  const simulateDownload = () => {
    setDownloading(10);
    const id = window.setInterval(() => {
      setDownloading((prev) => {
        if (prev === null) return null;
        if (prev >= 100) {
          window.clearInterval(id);
          return 100;
        }
        return Math.min(100, prev + 18);
      });
    }, 280);
  };

  return (
    <ScreenScaffold
      title="تحديثات التطبيق"
      subtitle="نشر نسخة APK للأجهزة (محاكاة في نسخة الويب — التثبيت الفعلي للأندرويد فقط)."
      onBack={onBack}
    >
      <NoticeCard
        tone="warning"
        text="في نسخة المتصفح مفيش رفع لـ Firebase Storage أو تثبيت APK فعلي. الشاشة دي بتعرض نموذج نشر التحديث وتتحقق من بيانات الملف محلياً."
      />

      <Panel>
        <div className="flex items-center justify-between">
          <span className="text-[14px] text-[var(--text-secondary)]">النسخة الحالية</span>
          <span className="text-[14px] font-bold text-[var(--text-primary)] ltr-nums">
            {APP_VERSION} ({APP_VERSION_CODE})
          </span>
        </div>
      </Panel>

      {state.publishedUpdate && (
        <DashSection title="آخر نسخة منشورة">
          <Panel>
            <div className="flex items-center justify-between gap-2">
              <span className="text-[15px] font-bold text-[var(--text-primary)] ltr-nums">
                v{state.publishedUpdate.versionName} ({state.publishedUpdate.versionCode})
              </span>
              <StatePill
                text={state.publishedUpdate.forced ? 'إجباري' : 'اختياري'}
                tone={state.publishedUpdate.forced ? 'warning' : 'allowed'}
              />
            </div>
            <div className="text-[12.5px] text-[var(--text-secondary)]">
              {state.publishedUpdate.fileName} · {formatSize(state.publishedUpdate.sizeBytes)} ·{' '}
              {formatTimeClock(state.publishedUpdate.publishedAt)}
            </div>
            <SwitchRow
              title="تحديث إجباري"
              subtitle="يطلب من الأجهزة التحديث قبل المتابعة"
              checked={state.publishedUpdate.forced}
              onChange={toggleForcedUpdate}
            />
            {downloading !== null && (
              <div className="flex flex-col gap-1">
                <ProgressBar fraction={downloading / 100} color="var(--accent)" />
                <div className="text-[12px] text-[var(--text-secondary)] ltr-nums">
                  {downloading >= 100 ? 'اكتملت المحاكاة.' : `جاري التحميل... ${downloading}%`}
                </div>
              </div>
            )}
            <SecondaryButton onClick={simulateDownload}>
              <Download className="w-4 h-4" />
              تجربة تنزيل التحديث
            </SecondaryButton>
          </Panel>
        </DashSection>
      )}

      <DashSection title="نشر نسخة جديدة">
        <form onSubmit={handlePublish}>
          <Panel>
            <label className="flex flex-col gap-1">
              <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">رقم النسخة (Name)</span>
              <input
                type="text"
                dir="ltr"
                value={versionName}
                onChange={(e) => setVersionName(e.target.value)}
                className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[14px] text-[var(--text-primary)]"
              />
            </label>
            <label className="flex flex-col gap-1">
              <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">كود النسخة (Code)</span>
              <input
                type="number"
                dir="ltr"
                value={versionCode}
                onChange={(e) => setVersionCode(e.target.value)}
                className="h-11 px-3 rounded-[12px] border border-[var(--hairline)] bg-[var(--sunken)]/40 text-[14px] text-[var(--text-primary)]"
              />
            </label>
            <label className="flex flex-col gap-1">
              <span className="text-[12.5px] font-semibold text-[var(--text-secondary)]">اختار ملف APK (اختياري)</span>
              <input
                type="file"
                accept=".apk,application/vnd.android.package-archive"
                onChange={(e) => {
                  const f = e.target.files?.[0];
                  setSelectedFile(f ? { name: f.name, size: f.size } : null);
                }}
                className="text-[12.5px] text-[var(--text-secondary)]"
              />
            </label>
            <SwitchRow
              title="إجباري على كل الأجهزة"
              checked={forced}
              onChange={setForced}
            />
            <PrimaryButton type="submit" className="w-full">
              <Upload className="w-4 h-4" />
              نشر التحديث
            </PrimaryButton>
          </Panel>
        </form>
      </DashSection>
    </ScreenScaffold>
  );
};
