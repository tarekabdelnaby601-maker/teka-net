package com.enterprise.onehandpro;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class EdgeOverlayService extends Service {
    public static volatile EdgeOverlayService instance = null;
    public static final String PROCESS_CALL_TOKEN = java.util.UUID.randomUUID().toString();
    private WindowManager windowManager;
    private final Map<View, WindowManager> viewWmMap = new java.util.IdentityHashMap<>();
    private final List<View> activeViews = new ArrayList<>();
    private View floatingPanelOverlay = null;
    private View dockedBubbleOverlay = null;
    private View dockedTrashOverlay = null;
    private View appContextMenuOverlay = null;
    private View tabQuickEditOverlay = null;
    private View widgetPickerOverlay = null;
    private View widgetZoomPreviewOverlay = null;
    private volatile List<WidgetAppGroup> cachedWidgetGroups = null;
    private final android.util.LruCache<String, Drawable> widgetThumbCache = new android.util.LruCache<>(96);
    private final android.util.LruCache<String, android.graphics.Bitmap> contactPhotoCache = new android.util.LruCache<>(64);
    private int widgetPickerRenderToken = 0;
    private int lastWidgetViewportH = 0;
    private final Map<Integer, android.appwidget.AppWidgetHostView> widgetHostViewCache = new HashMap<>();








    private Runnable onDrawerFavoritesChanged = null;
    private Runnable onDrawerAppsChanged = null;
    private android.content.BroadcastReceiver appChangeReceiver = null;
    private android.appwidget.AppWidgetManager appWidgetManager = null;
    private android.appwidget.AppWidgetHost appWidgetHost = null;
    private static final int APPWIDGET_HOST_ID = 2026;
    private volatile int pendingOpenMasterTabIdx = -1;
    private final boolean[] isDockingAnimRunning = {false};
    private boolean dockedBubbleRight = false;
    private int dockedBubbleY = -1;
    private CurveFeedbackView feedbackView;
    private Vibrator vibrator;
    private boolean torchOn = false;
    private android.hardware.camera2.CameraManager.TorchCallback torchCallback = null;
    private boolean keepScreenOnActive = false;
    private int keepScreenOnMode = 0; // 0=off, 1=10m, 2=30m, 3=unlimited
    private long keepScreenOnEndAt = 0L;
    private Runnable keepScreenOnTimerRunnable = null;
    private View keepAwakeBadgeOverlay = null;
    private Runnable keepAwakeTickRunnable = null;
    private int lastSavedMediaVolume = -1;
    private String popupSearchQuery = "";
    private String drawerContactsQuery = "";
    private Runnable popupImeEnabler = null;
    private Runnable popupImeDisabler = null;
    private Runnable panelImeDisabler = null;
    private Runnable activePopupRefresh = null;
    private volatile boolean overlayImeActive = false;
    private int togglesFilter = 0; // 0=all, 1=active, 2=network, 3=system
    private View touchLockOverlay = null;
    private String pendingConfirmToggleCode = null;
    private long pendingConfirmToggleUntil = 0L;
    public static final String ACTION_ENTER_BANK_MODE = "com.enterprise.onehandpro.ACTION_ENTER_BANK_MODE";
    public static final String ACTION_RESTORE_BANK_MODE = "com.enterprise.onehandpro.ACTION_RESTORE_BANK_MODE";
    public static volatile boolean bankModeActive = false;
    private String bankModeSavedServices = null;
    private String bankModeTargetPkg = null;
    private long bankModeEnteredAt = 0L;
    private boolean bankModeTargetSeenInFg = false;
    private Runnable bankModeWatchRunnable = null;
    private android.content.BroadcastReceiver bankModeUnlockReceiver = null;
    private static final String CHANNEL_ID = "OneHandProEngineChannel";

    private int cfgMinSwipeDp = 35;
    private int cfgLongMs = 360;
    private int cfgHapTouch = 12, cfgHapLong = 40, cfgHapDone = 22;
    private int cfgClipDays = 30;
    private String clipQuery = "";
    private String vaultQuery = "";
    private int clipFilter = 0; // 0=all, 1=pinned, 2=images, 3=links/phones
    private View clipPreviewOverlay = null;
    private int cfgDirPct = 65;
    private int arrowStyle = 0;

    private String lastBuiltCfg = null;
    private boolean handlesBuilt = false;
    private float lastEdgeTouchX = -1f;
    private float lastEdgeTouchY = -1f;

    private volatile List<AppEntry> cachedAllApps = null;
    private int bgImgKey = 0;
    private android.graphics.Bitmap bgImgBmp = null;
    private final Map<String, Drawable> iconMemoryCache = new HashMap<>();
    private final ExecutorService bgExecutor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int gridRenderToken = 0;

    @Override
    public IBinder onBind(Intent intent) { return null; }

    public static void notifyAccessibilityStateChanged() {
        EdgeOverlayService svc = instance;
        if (svc != null) {
            svc.mainHandler.post(() -> {
                if (instance == svc) {
                    svc.handlesBuilt = false;
                    svc.setupHandles();
                }
            });
        }
    }

    public static void reopenDrawerOnTab(final int masterTabIdx) {
        EdgeOverlayService svc = instance;
        if (svc != null) {
            svc.mainHandler.postDelayed(() -> {
                if (instance == svc) {
                    svc.openDrawerTargetingMasterTab(masterTabIdx);
                }
            }, 240);
        }
    }

    /** Display metrics that always follow the CURRENT orientation (service resources can stay stale after rotation). */
    private DisplayMetrics realDm() {
        DisplayMetrics dm = new DisplayMetrics();
        dm.setTo(super.getResources().getDisplayMetrics());
        try {
            DisplayMetrics r = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(r);
            if ((dm.widthPixels > dm.heightPixels) != (r.widthPixels > r.heightPixels)) {
                int t = dm.widthPixels; dm.widthPixels = dm.heightPixels; dm.heightPixels = t;
            }
        } catch (Throwable ignored) {}
        return dm;
    }

    private void openDrawerTargetingMasterTab(int masterTabIdx) {
        pendingOpenMasterTabIdx = masterTabIdx;
        int grav = dockedBubbleRight ? Gravity.RIGHT : Gravity.LEFT;
        if (lastEdgeTouchX >= 0f) {
            DisplayMetrics dm = realDm();
            grav = (lastEdgeTouchX < dm.widthPixels * 0.5f) ? Gravity.LEFT : Gravity.RIGHT;
        }
        showAppsDrawer(grav, true);
    }

    private WindowManager resolveActiveWindowManager() {
        try {
            if (GestureAccessibilityService.instance != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                WindowManager accWm = (WindowManager) GestureAccessibilityService.instance.getSystemService(WINDOW_SERVICE);
                if (accWm != null) return accWm;
            }
        } catch (Throwable ignored) {}
        return windowManager;
    }

    private int resolveOverlayWindowType() {
        if (GestureAccessibilityService.instance != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            return WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY;
        }
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
    }

    private void addOverlayView(View v, WindowManager.LayoutParams lp) {
        if (v == null || lp == null) return;
        lp.type = resolveOverlayWindowType();
        WindowManager wm = resolveActiveWindowManager();
        if (wm == null) return;
        try {
            wm.addView(v, lp);
            viewWmMap.put(v, wm);
        } catch (Throwable t) {
            dlog("addView error " + t);
            if (windowManager != null && wm != windowManager) {
                try {
                    lp.type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE;
                    windowManager.addView(v, lp);
                    viewWmMap.put(v, windowManager);
                } catch (Throwable ignored) {}
            }
        }
    }

    private void updateOverlayView(View v, WindowManager.LayoutParams lp) {
        if (v == null || lp == null) return;
        WindowManager wm = viewWmMap.get(v);
        if (wm == null) wm = resolveActiveWindowManager();
        if (wm != null) {
            try { wm.updateViewLayout(v, lp); } catch (Throwable ignored) {}
        }
    }

    private void removeOverlayView(View v) {
        if (v == null) return;
        WindowManager wm = viewWmMap.remove(v);
        if (wm == null) wm = windowManager;
        if (wm != null) {
            try { wm.removeView(v); } catch (Throwable ignored) {}
        }
    }
    private volatile int cachedHighRefreshModeId = 0;
    private volatile long cachedHighRefreshDimsKey = 0L;

    private int resolveHighestRefreshModeId() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                WindowManager wm = resolveActiveWindowManager();
                if (wm == null) wm = windowManager;
                if (wm != null && wm.getDefaultDisplay() != null) {
                    android.view.Display d = wm.getDefaultDisplay();
                    android.view.Display.Mode cur = d.getMode();
                    long dimsKey = cur != null
                            ? ((((long) cur.getPhysicalWidth()) << 32) ^ (cur.getPhysicalHeight() & 0xffffffffL))
                            : 0L;
                    int cachedId = cachedHighRefreshModeId;
                    if (cachedId != 0 && dimsKey == cachedHighRefreshDimsKey) {
                        return cachedId;
                    }
                    float bestRate = 0f;
                    int bestId = 0;
                    for (android.view.Display.Mode m : d.getSupportedModes()) {
                        if (cur != null && (m.getPhysicalWidth() != cur.getPhysicalWidth() || m.getPhysicalHeight() != cur.getPhysicalHeight())) {
                            continue;
                        }
                        if (m.getRefreshRate() > bestRate) {
                            bestRate = m.getRefreshRate();
                            bestId = m.getModeId();
                        }
                    }
                    if (bestId != 0) {
                        cachedHighRefreshModeId = bestId;
                        cachedHighRefreshDimsKey = dimsKey;
                    }
                    return bestId;
                }
            }
        } catch (Throwable ignored) {}
        return 0;
    }

    private void applyHighRefreshToParams(WindowManager.LayoutParams lp, boolean enableHighRate) {
        if (lp == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        try {
            if (enableHighRate) {
                int modeId = resolveHighestRefreshModeId();
                if (modeId != 0) {
                    lp.preferredDisplayModeId = modeId;
                }
            } else {
                lp.preferredDisplayModeId = 0;
            }
        } catch (Throwable ignored) {}
    }

    private void setTransientHardwareLayer(final View v, final boolean enable) {
        if (v == null) return;
        try {
            v.setLayerType(enable ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE, null);
        } catch (Throwable ignored) {}
    }

    private void startActivityReliably(Intent intent) {
        if (intent == null) return;
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            if (GestureAccessibilityService.instance != null) {
                GestureAccessibilityService.instance.startActivity(intent);
                return;
            }
        } catch (Throwable ignored) {}
        try {
            startActivity(intent);
        } catch (Throwable ignored) {}
    }

    private void purgeUninstalledPackageFromSavedTabs(String removedPkg) {
        if (removedPkg == null || removedPkg.isEmpty()) return;
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            String cfgStr = prefs.getString("config", "");
            if (cfgStr.isEmpty()) return;
            JSONObject cfg = new JSONObject(cfgStr);
            boolean changed = false;

            JSONArray favArr = cfg.optJSONArray("favoriteApps");
            if (favArr != null) {
                JSONArray nextFav = new JSONArray();
                for (int i = 0; i < favArr.length(); i++) {
                    JSONObject o = favArr.optJSONObject(i);
                    if (o != null && removedPkg.equals(o.optString("pkg"))) {
                        changed = true;
                    } else if (o != null) {
                        nextFav.put(o);
                    }
                }
                if (changed) cfg.put("favoriteApps", nextFav);
            }

            JSONArray tabsArr = cfg.optJSONArray("drawerTabs");
            if (tabsArr != null) {
                for (int i = 0; i < tabsArr.length(); i++) {
                    JSONObject t = tabsArr.optJSONObject(i);
                    if (t == null) continue;
                    JSONArray appsArr = t.optJSONArray("apps");
                    if (appsArr != null && appsArr.length() > 0) {
                        JSONArray nextApps = new JSONArray();
                        boolean tabChanged = false;
                        for (int j = 0; j < appsArr.length(); j++) {
                            Object entry = appsArr.opt(j);
                            String p = (entry instanceof JSONObject)
                                    ? ((JSONObject) entry).optString("pkg", "")
                                    : (entry instanceof String ? (String) entry : "");
                            if (removedPkg.equals(p)) {
                                tabChanged = true;
                                changed = true;
                            } else {
                                nextApps.put(entry);
                            }
                        }
                        if (tabChanged) t.put("apps", nextApps);
                    }
                }
            }

            if (changed) {
                String updated = cfg.toString();
                lastBuiltCfg = updated;
                prefs.edit().putString("config", updated).apply();
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void attachBaseContext(Context base) {
        try {
            android.content.res.Configuration c = new android.content.res.Configuration(base.getResources().getConfiguration());
            c.fontScale = 1.0f;
            super.attachBaseContext(base.createConfigurationContext(c));
        } catch (Throwable t) {
            super.attachBaseContext(base);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        CrashGuard.install(this);
        instance = this;
        liveInstance = this;
        startForegroundServiceNotification();
        try {
            ClipStore.purgeExpired(this);
            android.content.ClipboardManager cmL = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cmL != null) {
                clipListener = () -> mainHandler.post(this::onSystemClipChanged);
                cmL.addPrimaryClipChangedListener(clipListener);
            }
        } catch (Throwable ignored) {}
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        prewarmBubbleIcons();
        try {
            appWidgetManager = android.appwidget.AppWidgetManager.getInstance(this);
            appWidgetHost = new android.appwidget.AppWidgetHost(this, APPWIDGET_HOST_ID);
            appWidgetHost.startListening();
        } catch (Throwable ignored) {}

        appChangeReceiver = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null || intent.getData() == null) return;
                final String action = intent.getAction();
                final String pkg = intent.getData().getSchemeSpecificPart();
                final boolean replacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false);
                if (pkg == null || pkg.isEmpty()) return;

                iconMemoryCache.remove(pkg);
                cachedWidgetGroups = null;
                widgetThumbCache.evictAll();
                widgetHostViewCache.clear();
                bgExecutor.execute(() -> {
                    if (Intent.ACTION_PACKAGE_REMOVED.equals(action) && !replacing) {
                        purgeUninstalledPackageFromSavedTabs(pkg);
                    }
                    queryInstalledAppsNow();
                    mainHandler.post(() -> {
                        if (floatingPanelOverlay != null && onDrawerAppsChanged != null) {
                            onDrawerAppsChanged.run();
                        }
                    });
                });
            }
        };
        try {
            android.content.IntentFilter filter = new android.content.IntentFilter();
            filter.addAction(Intent.ACTION_PACKAGE_ADDED);
            filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
            filter.addAction(Intent.ACTION_PACKAGE_REPLACED);
            filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
            filter.addDataScheme("package");
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(appChangeReceiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(appChangeReceiver, filter);
            }
        } catch (Throwable ignored) {}

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                final CameraManager cmTorch = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                if (cmTorch != null) {
                    torchCallback = new CameraManager.TorchCallback() {
                        @Override
                        public void onTorchModeChanged(String cameraId, boolean enabled) {
                            if (torchOn != enabled) {
                                torchOn = enabled;
                                mainHandler.post(() -> {
                                    if (floatingPanelOverlay != null && onDrawerAppsChanged != null) {
                                        onDrawerAppsChanged.run();
                                    }
                                    if (folderPopupCard != null && activePopupRefresh != null) {
                                        activePopupRefresh.run();
                                    }
                                });
                            }
                        }
                    };
                    cmTorch.registerTorchCallback(torchCallback, mainHandler);
                }
            } catch (Throwable ignored) {}
        }

        try {
            bankModeUnlockReceiver = new android.content.BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (!bankModeActive) return;
                    try {
                        SharedPreferences sp = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
                        JSONObject cfg = new JSONObject(sp.getString("config", "{}"));
                        if (cfg.optBoolean("bankAutoRestoreOnUnlock", true) && hasWriteSecureSettingsPerm()) {
                            mainHandler.post(() -> exitBankMode(false));
                        }
                    } catch (Throwable ignored) {}
                }
            };
            android.content.IntentFilter ulFilter = new android.content.IntentFilter();
            ulFilter.addAction(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(bankModeUnlockReceiver, ulFilter, Context.RECEIVER_EXPORTED);
            } else {
                registerReceiver(bankModeUnlockReceiver, ulFilter);
            }
        } catch (Throwable ignored) {}

        setupHandles();
        preloadInstalledAppsAsync();
        preloadWidgetProvidersAsync();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        instance = this;
        if (intent != null) {
            String act = intent.getAction();
            if (ACTION_RESTORE_BANK_MODE.equals(act)) {
                exitBankMode(true);
                return START_STICKY;
            }
            if (ACTION_ENTER_BANK_MODE.equals(act)) {
                String tPkg = intent.getStringExtra("TARGET_PKG");
                enterBankMode(tPkg);
                return START_STICKY;
            }
        }
        startForegroundServiceNotification();
        if (intent != null && intent.hasExtra("OPEN_MASTER_TAB_IDX")) {
            int idx = intent.getIntExtra("OPEN_MASTER_TAB_IDX", -1);
            if (idx >= 0) {
                reopenDrawerOnTab(idx);
            }
        }
        setupHandles();
        if (floatingPanelOverlay != null && onDrawerAppsChanged != null) {
            mainHandler.post(() -> {
                if (floatingPanelOverlay != null && onDrawerAppsChanged != null) {
                    onDrawerAppsChanged.run();
                }
            });
        }
        preloadInstalledAppsAsync();
        return START_STICKY;
    }

    private String parsePkgBase(String pkgKey) {
        if (pkgKey == null) return "";
        int idx = pkgKey.indexOf('#');
        return idx >= 0 ? pkgKey.substring(0, idx) : pkgKey;
    }

    private long parseUserSerial(String pkgKey) {
        if (pkgKey == null) return -1L;
        int idx = pkgKey.indexOf('#');
        if (idx < 0 || idx + 1 >= pkgKey.length()) return -1L;
        try {
            return Long.parseLong(pkgKey.substring(idx + 1).trim());
        } catch (Throwable t) {
            return -1L;
        }
    }

    private boolean isShowDualAppsEnabled() {
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            JSONObject cfg = new JSONObject(prefs.getString("config", "{}"));
            return cfg.optBoolean("showDualApps", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private List<android.os.UserHandle> collectSecondaryProfiles() {
        List<android.os.UserHandle> out = new ArrayList<>();
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return out;
        try {
            android.os.UserHandle myUser = android.os.Process.myUserHandle();
            android.os.UserManager um = (android.os.UserManager) getSystemService(Context.USER_SERVICE);
            if (um != null) {
                List<android.os.UserHandle> profiles = um.getUserProfiles();
                if (profiles != null) {
                    for (android.os.UserHandle uh : profiles) {
                        if (uh != null && !uh.equals(myUser) && !out.contains(uh)) {
                            out.add(uh);
                        }
                    }
                }
            }
            // Xiaomi HyperOS / MIUI XSpace fallback (User ID 999) if hidden from getUserProfiles()
            if (Build.VERSION.SDK_INT >= 24) {
                try {
                    android.os.UserHandle xspace = android.os.UserHandle.getUserHandleForUid(999 * 100000);
                    if (xspace != null && !xspace.equals(myUser) && !out.contains(xspace)) {
                        out.add(xspace);
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private android.os.UserHandle resolveUserHandleBySerial(long serial) {
        if (serial < 0 || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return null;
        try {
            android.os.UserManager um = (android.os.UserManager) getSystemService(Context.USER_SERVICE);
            if (um != null) {
                android.os.UserHandle direct = um.getUserForSerialNumber(serial);
                if (direct != null) return direct;
                for (android.os.UserHandle uh : collectSecondaryProfiles()) {
                    if (um.getSerialNumberForUser(uh) == serial) return uh;
                }
            }
            if (serial == 999L && Build.VERSION.SDK_INT >= 24) {
                return android.os.UserHandle.getUserHandleForUid(999 * 100000);
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private Drawable decorateDualAppIcon(Drawable base) {
        if (base == null) return null;
        try {
            float d = realDm().density;
            int sz = Math.max(72, (int)(48 * d));
            android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(sz, sz, android.graphics.Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            base.setBounds(0, 0, sz, sz);
            base.draw(c);

            float r = sz * 0.21f;
            float cx = sz - r - (sz * 0.03f);
            float cy = sz - r - (sz * 0.03f);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(Color.rgb(245, 158, 11));
            c.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(2f, sz * 0.035f));
            p.setColor(Color.WHITE);
            c.drawCircle(cx, cy, r, p);

            Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);
            tp.setColor(Color.WHITE);
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(r * 1.35f);
            Paint.FontMetrics fm = tp.getFontMetrics();
            float ty = cy - (fm.ascent + fm.descent) / 2f;
            c.drawText("2", cx, ty, tp);
            return new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
        } catch (Throwable t) {
            return base;
        }
    }

    private Drawable resolveAppIconForKey(String pkgKey) {
        if (pkgKey == null || pkgKey.isEmpty()) return getDrawable(android.R.drawable.sym_def_app_icon);
        Drawable cached = iconMemoryCache.get(pkgKey);
        if (cached != null) return cached;
        String basePkg = parsePkgBase(pkgKey);
        long serial = parseUserSerial(pkgKey);
        if (serial >= 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                android.os.UserHandle uh = resolveUserHandleBySerial(serial);
                android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                if (uh != null && la != null) {
                    List<android.content.pm.LauncherActivityInfo> list = la.getActivityList(basePkg, uh);
                    if (list != null && !list.isEmpty()) {
                        Drawable ic = decorateDualAppIcon(list.get(0).getBadgedIcon(0));
                        if (ic != null) {
                            iconMemoryCache.put(pkgKey, ic);
                            return ic;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        try {
            Drawable ic = getPackageManager().getApplicationIcon(basePkg);
            if (serial >= 0) ic = decorateDualAppIcon(ic);
            if (ic != null) {
                iconMemoryCache.put(pkgKey, ic);
                return ic;
            }
        } catch (Throwable ignored) {}
        return getDrawable(android.R.drawable.sym_def_app_icon);
    }

    private String resolveAppLabelForKey(String pkgKey, String fallback) {
        if (fallback != null && !fallback.trim().isEmpty()) return fallback.trim();
        String basePkg = parsePkgBase(pkgKey);
        long serial = parseUserSerial(pkgKey);
        if (serial >= 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                android.os.UserHandle uh = resolveUserHandleBySerial(serial);
                android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                if (uh != null && la != null) {
                    List<android.content.pm.LauncherActivityInfo> list = la.getActivityList(basePkg, uh);
                    if (list != null && !list.isEmpty()) {
                        return list.get(0).getLabel().toString() + " (2)";
                    }
                }
            } catch (Throwable ignored) {}
        }
        try {
            String lbl = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(basePkg, 0)).toString();
            return serial >= 0 ? (lbl + " (2)") : lbl;
        } catch (Throwable ignored) {
            return basePkg;
        }
    }

    private List<AppEntry> queryInstalledAppsNow() {
        try {
            PackageManager pm = getPackageManager();
            Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
            mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);
            List<AppEntry> fresh = new ArrayList<>(resolved.size() + 12);
            java.util.HashSet<String> seenKeys = new java.util.HashSet<>();
            for (ResolveInfo ri : resolved) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName()) || !seenKeys.add(pkg)) continue;
                String label = ri.loadLabel(pm).toString();
                Drawable icon = iconMemoryCache.get(pkg);
                if (icon == null) {
                    icon = ri.loadIcon(pm);
                    iconMemoryCache.put(pkg, icon);
                }
                fresh.add(new AppEntry(label, pkg, icon));
            }
            try {
                Intent homeIntent = new Intent(Intent.ACTION_MAIN, null);
                homeIntent.addCategory(Intent.CATEGORY_HOME);
                for (ResolveInfo ri : pm.queryIntentActivities(homeIntent, 0)) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(getPackageName()) || !seenKeys.add(pkg)) continue;
                    String label = ri.loadLabel(pm).toString();
                    Drawable icon = iconMemoryCache.get(pkg);
                    if (icon == null) {
                        icon = ri.loadIcon(pm);
                        iconMemoryCache.put(pkg, icon);
                    }
                    fresh.add(new AppEntry(label, pkg, icon));
                }
            } catch (Throwable ignored) {}
            try {
                // Fallback matching MainActivity: catch apps missing from CATEGORY_LAUNCHER query
                for (android.content.pm.ApplicationInfo ai : pm.getInstalledApplications(0)) {
                    if (ai == null || ai.packageName == null || ai.packageName.equals(getPackageName())) continue;
                    if (seenKeys.contains(ai.packageName)) continue;
                    if (pm.getLaunchIntentForPackage(ai.packageName) == null) continue;
                    seenKeys.add(ai.packageName);
                    CharSequence lblCs = ai.loadLabel(pm);
                    String label = lblCs != null ? lblCs.toString() : ai.packageName;
                    Drawable icon = iconMemoryCache.get(ai.packageName);
                    if (icon == null) {
                        try { icon = ai.loadIcon(pm); } catch (Throwable ignored) {}
                        if (icon != null) iconMemoryCache.put(ai.packageName, icon);
                    }
                    fresh.add(new AppEntry(label, ai.packageName, icon));
                }
            } catch (Throwable ignored) {}
            try {
                // Ensure recently opened launchable apps are always included in "All"
                for (String rPkg : GestureAccessibilityService.getRecentPackages(this)) {
                    if (rPkg == null || rPkg.isEmpty()) continue;
                    String baseR = parsePkgBase(rPkg);
                    if (baseR.equals(getPackageName()) || seenKeys.contains(rPkg)) continue;
                    if (rPkg.contains("#")) continue; // dual apps handled below
                    try {
                        android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(baseR, 0);
                        if (ai == null) continue;
                        seenKeys.add(baseR);
                        String label = resolveAppLabelForKey(baseR, ai.loadLabel(pm).toString());
                        Drawable icon = resolveAppIconForKey(baseR);
                        fresh.add(new AppEntry(label, baseR, icon));
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
            if (isShowDualAppsEnabled() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                try {
                    android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                    android.os.UserManager um = (android.os.UserManager) getSystemService(Context.USER_SERVICE);
                    if (la != null && um != null) {
                        for (android.os.UserHandle uh : collectSecondaryProfiles()) {
                            try {
                                long serial = um.getSerialNumberForUser(uh);
                                if (serial < 0) serial = 999L;
                                List<android.content.pm.LauncherActivityInfo> dualList = la.getActivityList(null, uh);
                                if (dualList == null) continue;
                                for (android.content.pm.LauncherActivityInfo lai : dualList) {
                                    String rawPkg = lai.getApplicationInfo().packageName;
                                    if (rawPkg == null || rawPkg.equals(getPackageName())) continue;
                                    String dualKey = rawPkg + "#" + serial;
                                    if (!seenKeys.add(dualKey)) continue;
                                    String lbl = lai.getLabel().toString() + " (2)";
                                    Drawable ic = iconMemoryCache.get(dualKey);
                                    if (ic == null) {
                                        ic = decorateDualAppIcon(lai.getBadgedIcon(0));
                                        if (ic != null) iconMemoryCache.put(dualKey, ic);
                                    }
                                    fresh.add(new AppEntry(lbl, dualKey, ic));
                                }
                            } catch (Throwable t) { CrashGuard.log("dualApps:" + uh, t); }
                        }
                    }
                } catch (Throwable ignored) {}
            }
            Collections.sort(fresh, (a, b) -> a.label.compareToIgnoreCase(b.label));
            cachedAllApps = fresh;
            return fresh;
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    private boolean hasWriteSecureSettingsPerm() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true;
        return checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasUsageStatsPerm() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return false;
        try {
            android.app.AppOpsManager ops = (android.app.AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            if (ops == null) return false;
            int mode = Build.VERSION.SDK_INT >= 29
                    ? ops.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName())
                    : ops.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), getPackageName());
            return mode == android.app.AppOpsManager.MODE_ALLOWED;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private String queryForegroundPkgViaUsageStats() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP || !hasUsageStatsPerm()) return "";
        try {
            android.app.usage.UsageStatsManager usm = (android.app.usage.UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return "";
            long end = System.currentTimeMillis();
            long begin = end - 12000L;
            android.app.usage.UsageEvents events = usm.queryEvents(begin, end);
            android.app.usage.UsageEvents.Event ev = new android.app.usage.UsageEvents.Event();
            String lastPkg = "";
            long lastTs = 0L;
            while (events != null && events.hasNextEvent()) {
                events.getNextEvent(ev);
                int et = ev.getEventType();
                if ((et == android.app.usage.UsageEvents.Event.MOVE_TO_FOREGROUND || et == 1) && ev.getTimeStamp() >= lastTs) {
                    String p = ev.getPackageName();
                    if (p != null && !p.isEmpty()) {
                        lastPkg = p;
                        lastTs = ev.getTimeStamp();
                    }
                }
            }
            return lastPkg;
        } catch (Throwable ignored) {
            return "";
        }
    }

    private void stopBankModeWatcher() {
        if (bankModeWatchRunnable != null) {
            mainHandler.removeCallbacks(bankModeWatchRunnable);
            bankModeWatchRunnable = null;
        }
        bankModeTargetPkg = null;
        bankModeTargetSeenInFg = false;
    }

    private void startBankModeExitWatcher(final String targetBasePkg) {
        stopBankModeWatcher();
        if (targetBasePkg == null || targetBasePkg.isEmpty() || !hasUsageStatsPerm()) return;
        bankModeTargetPkg = targetBasePkg;
        bankModeEnteredAt = android.os.SystemClock.uptimeMillis();
        bankModeTargetSeenInFg = false;
        bankModeWatchRunnable = new Runnable() {
            @Override
            public void run() {
                if (!bankModeActive || bankModeTargetPkg == null) {
                    stopBankModeWatcher();
                    return;
                }
                long elapsed = android.os.SystemClock.uptimeMillis() - bankModeEnteredAt;
                if (elapsed > 20L * 60L * 1000L) {
                    stopBankModeWatcher();
                    return;
                }
                String fg = queryForegroundPkgViaUsageStats();
                if (!fg.isEmpty()) {
                    if (fg.equals(bankModeTargetPkg)) {
                        bankModeTargetSeenInFg = true;
                    } else if ((bankModeTargetSeenInFg || elapsed > 5000L)
                            && !fg.equals("android")
                            && !fg.startsWith("com.android.systemui")
                            && !fg.contains("permissioncontroller")
                            && !fg.contains("inputmethod")
                            && !fg.contains("keyboard")) {
                        stopBankModeWatcher();
                        exitBankMode(true);
                        return;
                    }
                }
                mainHandler.postDelayed(this, 1200L);
            }
        };
        mainHandler.postDelayed(bankModeWatchRunnable, 1800L);
    }

    private boolean isBankModeProtectedPkg(String pkgKey) {
        String basePkg = parsePkgBase(pkgKey);
        if (basePkg.isEmpty()) return false;
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            JSONObject cfg = new JSONObject(prefs.getString("config", "{}"));
            JSONArray bankArr = cfg.optJSONArray("bankModeApps");
            if (bankArr != null) {
                for (int i = 0; i < bankArr.length(); i++) {
                    if (basePkg.equals(parsePkgBase(bankArr.optString(i, "")))) return true;
                }
            }
            if (cfg.optBoolean("bankAutoDetectInstapay", true)) {
                String low = basePkg.toLowerCase();
                if (low.contains("instapay")) {
                    JSONArray excl = cfg.optJSONArray("bankModeExcluded");
                    boolean isExcl = false;
                    if (excl != null) {
                        for (int i = 0; i < excl.length(); i++) {
                            if (basePkg.equals(excl.optString(i, ""))) { isExcl = true; break; }
                        }
                    }
                    if (!isExcl) return true;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean toggleBankModeApp(AppEntry app) {
        String basePkg = parsePkgBase(app != null ? app.pkg : "");
        if (basePkg.isEmpty()) return false;
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            JSONObject cfg = new JSONObject(prefs.getString("config", "{}"));
            boolean currentlyProtected = isBankModeProtectedPkg(basePkg);
            JSONArray bankArr = cfg.optJSONArray("bankModeApps");
            if (bankArr == null) bankArr = new JSONArray();
            JSONArray exclArr = cfg.optJSONArray("bankModeExcluded");
            if (exclArr == null) exclArr = new JSONArray();

            JSONArray nextBank = new JSONArray();
            for (int i = 0; i < bankArr.length(); i++) {
                String p = bankArr.optString(i, "");
                if (!p.isEmpty() && !basePkg.equals(parsePkgBase(p))) nextBank.put(p);
            }
            JSONArray nextExcl = new JSONArray();
            for (int i = 0; i < exclArr.length(); i++) {
                String p = exclArr.optString(i, "");
                if (!p.isEmpty() && !basePkg.equals(p)) nextExcl.put(p);
            }

            if (currentlyProtected) {
                if (basePkg.toLowerCase().contains("instapay")) nextExcl.put(basePkg);
                Toast.makeText(this, "تم إلغاء وضع البنوك لتطبيق " + app.label, Toast.LENGTH_SHORT).show();
            } else {
                nextBank.put(basePkg);
                Toast.makeText(this, "🏦 تم تفعيل وضع البنوك التلقائي لـ " + app.label, Toast.LENGTH_SHORT).show();
            }
            cfg.put("bankModeApps", nextBank);
            cfg.put("bankModeExcluded", nextExcl);
            String upd = cfg.toString();
            lastBuiltCfg = upd;
            prefs.edit().putString("config", upd).apply();
            return !currentlyProtected;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void setEdgeHandlesVisibility(int visibility) {
        try {
            for (View v : activeViews) {
                if (v != null && v != feedbackView) {
                    v.setVisibility(visibility);
                }
            }
        } catch (Throwable ignored) {}
    }

    private String ourAccessibilityComponentFull() {
        return getPackageName() + "/" + GestureAccessibilityService.class.getName();
    }

    private String ourAccessibilityComponentShort() {
        return getPackageName() + "/.GestureAccessibilityService";
    }

    private void enterBankMode(final String pendingLaunchPkg) {
        bankModeActive = true;
        closeFloatingQuickPanelImmediate();
        removeDockedBubbleImmediate();
        setEdgeHandlesVisibility(View.GONE);

        boolean disabledViaSecure = false;
        if (hasWriteSecureSettingsPerm()) {
            try {
                String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                bankModeSavedServices = cur == null ? "" : cur;
                List<String> kept = new ArrayList<>();
                if (cur != null && !cur.isEmpty()) {
                    String full = ourAccessibilityComponentFull();
                    String shortN = ourAccessibilityComponentShort();
                    for (String part : cur.split(":")) {
                        String tr = part.trim();
                        if (tr.isEmpty()) continue;
                        if (tr.equals(full) || tr.equals(shortN) || tr.startsWith(getPackageName() + "/")) continue;
                        kept.add(tr);
                    }
                }
                String nextVal = TextUtils.join(":", kept);
                Settings.Secure.putString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, nextVal);
                Settings.Secure.putInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, kept.isEmpty() ? 0 : 1);
                disabledViaSecure = true;
            } catch (Throwable ignored) {}
        }
        if (!disabledViaSecure) {
            try {
                if (GestureAccessibilityService.instance != null && Build.VERSION.SDK_INT >= 24) {
                    GestureAccessibilityService.instance.disableSelf();
                }
            } catch (Throwable ignored) {}
        }

        startForegroundServiceNotification();
        Toast.makeText(this,
                disabledViaSecure
                        ? "🏦 وضع البنوك نشط — اضغط على الإشعار للعودة تلقائياً"
                        : "🏦 وضع البنوك نشط — تم إيقاف إمكانية الوصول مؤقتاً",
                Toast.LENGTH_LONG).show();

        if (pendingLaunchPkg != null && !pendingLaunchPkg.isEmpty()) {
            final String baseTarget = parsePkgBase(pendingLaunchPkg);
            mainHandler.postDelayed(() -> {
                launchPackageDirect(pendingLaunchPkg);
                startBankModeExitWatcher(baseTarget);
            }, 380L);
        }
    }

    private void exitBankMode(boolean openSettingsIfNoPerm) {
        stopBankModeWatcher();
        bankModeActive = false;
        setEdgeHandlesVisibility(View.VISIBLE);

        boolean restoredViaSecure = false;
        if (hasWriteSecureSettingsPerm()) {
            try {
                String cur = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                List<String> list = new ArrayList<>();
                if (cur != null && !cur.isEmpty()) {
                    for (String p : cur.split(":")) {
                        String tr = p.trim();
                        if (!tr.isEmpty() && !list.contains(tr)) list.add(tr);
                    }
                }
                String full = ourAccessibilityComponentFull();
                String shortN = ourAccessibilityComponentShort();
                if (!list.contains(full) && !list.contains(shortN)) {
                    list.add(full);
                }
                Settings.Secure.putString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, TextUtils.join(":", list));
                Settings.Secure.putInt(getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
                restoredViaSecure = true;
            } catch (Throwable ignored) {}
        }

        startForegroundServiceNotification();
        if (restoredViaSecure) {
            Toast.makeText(this, "✅ تم إيقاف وضع البنوك واستعادة Teka Hand تلقائياً", Toast.LENGTH_SHORT).show();
        } else if (openSettingsIfNoPerm) {
            Toast.makeText(this, "✅ تم الخروج من وضع البنوك — فعّل إمكانية الوصول بلمسة", Toast.LENGTH_SHORT).show();
            try {
                Intent i = new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
                i.putExtra("android.intent.extra.COMPONENT_NAME",
                        new android.content.ComponentName(getPackageName(), GestureAccessibilityService.class.getName()).flattenToString());
                startActivityReliably(i);
            } catch (Throwable t) {
                try { startActivityReliably(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable ignored) {}
            }
        }
    }

    private void preloadInstalledAppsAsync() {
        bgExecutor.execute(this::queryInstalledAppsNow);
    }

    private void sortByMostRecent(List<AppEntry> list) {
        List<String> recentPkgs = GestureAccessibilityService.getRecentPackages(this);
        if (recentPkgs.isEmpty()) return;
        Map<String, Integer> rankMap = new HashMap<>(recentPkgs.size());
        for (int i = 0; i < recentPkgs.size(); i++) {
            rankMap.put(recentPkgs.get(i), i);
        }
        Collections.sort(list, (a, b) -> {
            Integer ra = rankMap.get(a.pkg);
            Integer rb = rankMap.get(b.pkg);
            if (ra != null && rb != null) return Integer.compare(ra, rb);
            if (ra != null) return -1;
            if (rb != null) return 1;
            return 0;
        });
    }

    private void startForegroundServiceNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "محرك إيماءات One Hand Pro+",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }

        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? (PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent contentPi;
        String notifTitle;
        String notifText;
        if (bankModeActive) {
            Intent restoreIntent = new Intent(this, EdgeOverlayService.class);
            restoreIntent.setAction(ACTION_RESTORE_BANK_MODE);
            contentPi = PendingIntent.getService(this, 1002, restoreIntent, piFlags);
            notifTitle = "🏦 وضع البنوك نشط (إمكانية الوصول متوقفة مؤقتاً)";
            notifText = "اضغط هنا فور الانتهاء لاستعادة Teka Hand بلمسة واحدة";
        } else {
            Intent notificationIntent = new Intent(this, MainActivity.class);
            contentPi = PendingIntent.getActivity(this, 0, notificationIntent, piFlags);
            notifTitle = "Teka Hand نشط";
            notifText = "إيماءات الحواف وقوائم التطبيقات العائمة مفعلة";
        }

        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        Notification notification = builder
                .setContentTitle(notifTitle)
                .setContentText(notifText)
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setContentIntent(contentPi)
                .setOngoing(true)
                .build();

        int declared = 0;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                declared = getPackageManager().getServiceInfo(new android.content.ComponentName(this, EdgeOverlayService.class), 0).getForegroundServiceType();
            }
        } catch (Throwable ignored) {}
        if (declared != 0) {
            startForeground(1001, notification, declared);
        } else {
            startForeground(1001, notification);
        }
    }

    public void setupHandles() {
        boolean hasOverlayPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(this);
        if (!hasOverlayPerm && GestureAccessibilityService.instance == null) { handlesBuilt = false; return; }
        SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
        String cfgStr = prefs.getString("config", "");
        if (handlesBuilt && cfgStr.equals(lastBuiltCfg)) return;
        removeAllViews();
        lastBuiltCfg = cfgStr;
        handlesBuilt = true;

        DisplayMetrics metrics = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(metrics);
        int screenW = metrics.widthPixels;
        int screenH = metrics.heightPixels;

        try {
            JSONObject cfg = cfgStr.isEmpty() ? new JSONObject() : new JSONObject(cfgStr);
            cfgMinSwipeDp = Math.max(15, Math.min(80, cfg.optInt("gestureMinDp", 35)));
            cfgLongMs = Math.max(200, Math.min(900, cfg.optInt("gestureLongMs", 360)));
            cfgDirPct = Math.max(30, Math.min(100, cfg.optInt("gestureDirPct", 65)));
            cfgHapTouch = Math.max(0, Math.min(80, cfg.optInt("hapTouch", 12)));
            cfgHapLong = Math.max(0, Math.min(120, cfg.optInt("hapLong", 40)));
            cfgHapDone = Math.max(0, Math.min(80, cfg.optInt("hapDone", 22)));
            cfgClipDays = Math.max(0, Math.min(365, cfg.optInt("clipDays", 30)));
            ClipStore.ttlMs = cfgClipDays <= 0 ? 0L : cfgClipDays * 24L * 60 * 60 * 1000;
            arrowStyle = cfg.optInt("arrowStyle", 0);
            if (!cfg.optBoolean("masterEnabled", true)) return;

            feedbackView = new CurveFeedbackView(this, arrowStyle);
            setTransientHardwareLayer(feedbackView, true);
            WindowManager.LayoutParams fbParams = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
            );
            applyHighRefreshToParams(fbParams, true);
            addOverlayView(feedbackView, fbParams);
            activeViews.add(feedbackView);

            JSONObject handles = cfg.optJSONObject("handles");
            if (handles != null) {
                addSideHandle("rightMain", handles.optJSONObject("rightMain"), Gravity.RIGHT, screenW, screenH);
                addSideHandle("leftMain", handles.optJSONObject("leftMain"), Gravity.LEFT, screenW, screenH);
                addSideHandle("rightSub", handles.optJSONObject("rightSub"), Gravity.RIGHT, screenW, screenH);
                addSideHandle("leftSub", handles.optJSONObject("leftSub"), Gravity.LEFT, screenW, screenH);
                addBottomHandle("bottom", handles.optJSONObject("bottom"), screenW, screenH);
            } else {
                addDefaultSideHandle("rightMain", Gravity.RIGHT, screenW, screenH);
                addDefaultSideHandle("leftMain", Gravity.LEFT, screenW, screenH);
            }
        } catch (Exception e) {
            handlesBuilt = false;
            addDefaultSideHandle("rightMain", Gravity.RIGHT, screenW, screenH);
            addDefaultSideHandle("leftMain", Gravity.LEFT, screenW, screenH);
        }
    }

    private void addDefaultSideHandle(String key, int gravity, int screenW, int screenH) {
        int h = (int) (screenH * 0.35);
        int w = (int) (32 * realDm().density);
        int yOffset = (int) (screenH * 0.10);
        createEdgeView(key, gravity, w, h, yOffset, 45, null);
    }

    private void addSideHandle(String key, JSONObject hObj, int gravity, int screenW, int screenH) {
        if (hObj == null || !hObj.optBoolean("enabled", false)) return;
        int posPct = Math.max(5, Math.min(95, hObj.optInt("pos", 60)));
        int sizePct = Math.max(8, Math.min(70, hObj.optInt("size", 35)));
        int widthDp = Math.max(4, Math.min(60, hObj.optInt("width", 28)));
        int alpha = Math.max(0, Math.min(100, hObj.optInt("alpha", 45)));

        int h = (int) (screenH * (sizePct / 100.0));
        int w = Math.max(4, (int) (widthDp * realDm().density));
        int yOffset = (int) (((posPct - 50) / 100.0) * screenH);
        createEdgeView(key, gravity, w, h, yOffset, alpha, hObj.optJSONObject("actions"));
    }

    private void addBottomHandle(String key, JSONObject hObj, int screenW, int screenH) {
        if (hObj == null || !hObj.optBoolean("enabled", false)) return;
        int sizePct = Math.max(8, Math.min(70, hObj.optInt("size", 35)));
        int widthDp = Math.max(4, Math.min(60, hObj.optInt("width", 28)));
        int alpha = Math.max(0, Math.min(100, hObj.optInt("alpha", 45)));

        int w = (int) (screenW * (sizePct / 100.0));
        int h = Math.max(4, (int) (widthDp * realDm().density));
        createEdgeView(key, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, w, h, 0, alpha, hObj.optJSONObject("actions"));
    }

    private void createEdgeView(String key, int gravity, int w, int h, int yOffset, int alphaPct, JSONObject actions) {
        View handle = new View(this) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    float d = realDm().density;
                    int viewH = Math.max(1, bottom - top);
                    int maxExclH = Math.min(viewH, (int)(195 * d));
                    int topExcl = Math.max(0, (viewH - maxExclH) / 2);
                    Rect exclusionRect = new Rect(0, topExcl, right - left, topExcl + maxExclH);
                    setSystemGestureExclusionRects(Collections.singletonList(exclusionRect));
                }
            }
        };

        int alphaInt = (int) ((alphaPct / 100.0) * 220);
        GradientDrawable shape = new GradientDrawable();
        if (alphaInt <= 0) {
            shape.setColor(Color.TRANSPARENT);
            shape.setStroke(0, Color.TRANSPARENT);
        } else {
            shape.setColor(Color.argb(alphaInt, 59, 130, 246));
            int strokeAlpha = Math.min(255, (int) (alphaInt * 1.25f));
            shape.setStroke(2, Color.argb(strokeAlpha, 147, 197, 253));
        }
        float r = 24f;
        int horiz = gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
        if (horiz == Gravity.RIGHT) {
            shape.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
        } else if (horiz == Gravity.LEFT) {
            shape.setCornerRadii(new float[]{0, 0, r, r, r, r, 0, 0});
        } else {
            shape.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        }
        handle.setBackground(shape);

        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                w, h,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );

        if ((gravity & Gravity.BOTTOM) == Gravity.BOTTOM) {
            params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        } else {
            params.gravity = horiz | Gravity.CENTER_VERTICAL;
            params.y = yOffset;
        }

        EdgeGestureListener gestureListener = new EdgeGestureListener(key, gravity, actions);
        handle.setOnTouchListener(gestureListener);
        if (bankModeActive) handle.setVisibility(View.GONE);
        addOverlayView(handle, params);
        activeViews.add(handle);
        activeHandleSlots.add(new ActiveHandleSlot(handle, gestureListener, gravity));
    }

    private static class ActiveHandleSlot {
        final View view;
        final EdgeGestureListener listener;
        final int gravity;
        ActiveHandleSlot(View view, EdgeGestureListener listener, int gravity) {
            this.view = view;
            this.listener = listener;
            this.gravity = gravity;
        }
    }

    private final List<ActiveHandleSlot> activeHandleSlots = new ArrayList<>();

    private void bringFeedbackViewToFront() {
        try {
            if (feedbackView != null) {
                android.view.ViewGroup.LayoutParams rawLp = feedbackView.getLayoutParams();
                if (rawLp instanceof WindowManager.LayoutParams) {
                    WindowManager.LayoutParams lp = (WindowManager.LayoutParams) rawLp;
                    removeOverlayView(feedbackView);
                    addOverlayView(feedbackView, lp);
                }
            }
        } catch (Throwable ignored) {}
    }

    private ActiveHandleSlot matchEdgeSwipeStart(float rawX, float rawY) {
        if (activeHandleSlots.isEmpty()) return null;
        DisplayMetrics dm = realDm();
        int screenW = dm.widthPixels;
        int screenH = dm.heightPixels;
        float stripPx = 24f * dm.density;
        int[] loc = new int[2];
        for (ActiveHandleSlot slot : activeHandleSlots) {
            if (slot == null || slot.view == null) continue;
            try {
                slot.view.getLocationOnScreen(loc);
                int vw = slot.view.getWidth();
                int vh = slot.view.getHeight();
                if (vw <= 0 || vh <= 0) continue;
                if ((slot.gravity & Gravity.BOTTOM) == Gravity.BOTTOM) {
                    if (rawY >= screenH - stripPx && rawX >= loc[0] && rawX <= loc[0] + vw) {
                        return slot;
                    }
                } else {
                    int hz = slot.gravity & Gravity.HORIZONTAL_GRAVITY_MASK;
                    if (hz == Gravity.LEFT && rawX <= stripPx && rawY >= loc[1] && rawY <= loc[1] + vh) {
                        return slot;
                    }
                    if (hz == Gravity.RIGHT && rawX >= screenW - stripPx && rawY >= loc[1] && rawY <= loc[1] + vh) {
                        return slot;
                    }
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private boolean forwardEdgeOverlayTouch(MotionEvent ev, ActiveHandleSlot[] holder) {
        if (ev == null || holder == null) return false;
        int act = ev.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            ActiveHandleSlot matched = matchEdgeSwipeStart(ev.getRawX(), ev.getRawY());
            holder[0] = matched;
            if (matched != null) {
                bringFeedbackViewToFront();
                return matched.listener.onTouch(matched.view, ev);
            }
            return false;
        }
        if (holder[0] != null) {
            ActiveHandleSlot cur = holder[0];
            boolean handled = cur.listener.onTouch(cur.view, ev);
            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                holder[0] = null;
            }
            return handled;
        }
        return false;
    }

    private void hideAllOverlayIme() {
        overlayImeActive = false;
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) {
                if (clipPreviewOverlay != null) {
                    im.hideSoftInputFromWindow(clipPreviewOverlay.getWindowToken(), 0);
                    View fv = clipPreviewOverlay.findFocus();
                    if (fv != null) fv.clearFocus();
                }
                if (appContextMenuOverlay != null) {
                    im.hideSoftInputFromWindow(appContextMenuOverlay.getWindowToken(), 0);
                    View fv = appContextMenuOverlay.findFocus();
                    if (fv != null) fv.clearFocus();
                }
                if (floatingPanelOverlay != null) {
                    im.hideSoftInputFromWindow(floatingPanelOverlay.getWindowToken(), 0);
                    View fv = floatingPanelOverlay.findFocus();
                    if (fv != null) fv.clearFocus();
                }
            }
        } catch (Throwable ignored) {}
        if (popupImeDisabler != null) {
            try { popupImeDisabler.run(); } catch (Throwable ignored) {}
        }
        if (panelImeDisabler != null) {
            try { panelImeDisabler.run(); } catch (Throwable ignored) {}
        }
    }

    private TextView buildHideKeyboardPill(final float d, final View tokenSource) {
        TextView kbBtn = new TextView(this);
        kbBtn.setText("⌨️▼");
        kbBtn.setTextColor(Color.WHITE);
        kbBtn.setTextSize(11f);
        kbBtn.setTypeface(null, Typeface.BOLD);
        kbBtn.setGravity(Gravity.CENTER);
        kbBtn.setPadding((int)(8 * d), (int)(6 * d), (int)(8 * d), (int)(6 * d));
        GradientDrawable kBg = new GradientDrawable();
        kBg.setColor(Color.argb(220, 51, 65, 85));
        kBg.setCornerRadius(10 * d);
        kBg.setStroke((int)(1 * d), Color.argb(185, 148, 163, 184));
        kbBtn.setBackground(kBg);
        kbBtn.setOnClickListener(v -> {
            triggerHaptic(12);
            if (tokenSource != null) hideImeNow(tokenSource);
            hideAllOverlayIme();
        });
        return kbBtn;
    }

    private boolean hasReadContactsPerm() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestContactsPermViaMain() {
        try {
            if (!isPanelPinned) closeFloatingQuickPanel();
            Intent permIntent = new Intent(this, MainActivity.class);
            permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            permIntent.putExtra("REQUEST_CONTACTS_PERM_ONLY", true);
            startActivityReliably(permIntent);
        } catch (Throwable ignored) {}
    }

    private List<DrawerTileItem> queryDeviceContactsByFilter(String qRaw, int fallbackColor, java.util.HashSet<String> excludePhones) {
        List<DrawerTileItem> out = new ArrayList<>();
        if (!hasReadContactsPerm()) return out;
        String qClean = qRaw == null ? "" : qRaw.trim();
        if (qClean.isEmpty()) return out;
        String qLower = qClean.toLowerCase();
        String qDigits = normalizeSearchDigits(qLower);
        android.database.Cursor cur = null;
        try {
            String[] proj = new String[]{
                    android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER
            };
            cur = getContentResolver().query(
                    android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    proj, null, null,
                    android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            );
            if (cur != null) {
                java.util.HashSet<String> seenDigits = new java.util.HashSet<>();
                if (excludePhones != null) seenDigits.addAll(excludePhones);
                while (cur.moveToNext() && out.size() < 30) {
                    String nm = cur.getString(0);
                    String ph = cur.getString(1);
                    if (ph == null || ph.trim().isEmpty()) continue;
                    String cleanPh = ph.trim();
                    String cleanNm = (nm == null || nm.trim().isEmpty()) ? cleanPh : nm.trim();
                    String phDigits = normalizeSearchDigits(cleanPh);
                    String dedupKey = phDigits.length() >= 7 ? phDigits.substring(phDigits.length() - 7) : cleanPh;
                    if (seenDigits.contains(dedupKey)) continue;
                    boolean match = cleanNm.toLowerCase().contains(qLower)
                            || cleanPh.toLowerCase().contains(qLower)
                            || (!qDigits.isEmpty() && phDigits.contains(qDigits));
                    if (match) {
                        seenDigits.add(dedupKey);
                        out.add(new DrawerTileItem("contacts", cleanNm, cleanPh, cleanPh,
                                extractInitials(cleanNm), pickDeterministicTileColor(cleanNm + cleanPh, fallbackColor), -1));
                    }
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cur != null) try { cur.close(); } catch (Throwable ignored) {}
        }
        return out;
    }

    private boolean resolveOpenLeft(int touchGravity, int screenW) {
        if ((touchGravity & Gravity.BOTTOM) != Gravity.BOTTOM) {
            int horiz = touchGravity & Gravity.HORIZONTAL_GRAVITY_MASK;
            if (horiz == Gravity.LEFT) return true;
            if (horiz == Gravity.RIGHT) return false;
        }
        if (lastEdgeTouchX >= 0f && screenW > 0) {
            return lastEdgeTouchX < (screenW * 0.5f);
        }
        SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
        return prefs.getBoolean("lastDrawerLeft", false);
    }




    private final List<FolderItem> curFolders = new ArrayList<>();
    private JSONArray folderMasterTabsRef;
    private android.view.ViewGroup folderSidebarContainerRef;
    private int folderDrawerDirMode = View.LAYOUT_DIRECTION_RTL;
    private boolean folderDrawerOpenLeft = false;
    private Runnable folderSwitchToTabRunnable;
    private int folderSwitchTargetMasterIdx = -1;
    private DrawerLayoutSpec folderSpec;
    private JSONObject folderTabObj;
    private Runnable folderPersist, folderRefresh;
    private android.widget.FrameLayout simpleMenuOverlay;
    private View folderPopupCard;



    private View buildAppCell(AppEntry app, float d, DrawerLayoutSpec spec) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding((int)(2*d), (int)(5*d), (int)(2*d), (int)(5*d));

        GradientDrawable cellBg = new GradientDrawable();
        cellBg.setColor(Color.argb(150, 30, 41, 59));
        cellBg.setCornerRadius(13 * d);
        cellBg.setStroke((int)(1 * d), Color.argb(28, 255, 255, 255));
        cell.setBackground(cellBg);

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(app.icon);
        cell.addView(iv, new LinearLayout.LayoutParams(spec.iconPx, spec.iconPx));

        TextView tv = new TextView(this);
        tv.setText(app.label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(spec.textSp);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, (int)(3*d), 0, 0);
        cell.addView(tv);

        GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
        gp.width = spec.cellW;
        gp.height = GridLayout.LayoutParams.WRAP_CONTENT;
        gp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, spec.cellMargin);
        cell.setLayoutParams(gp);

        cell.setOnClickListener(v -> {
            triggerHaptic(20);
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            launchPackage(app.pkg);
        });
        attachDrag(cell, app);
        return cell;
    }

    private static final String[] DEFAULT_TOGGLE_CODES = new String[]{
            "FLASHLIGHT", "SCREENSHOT", "LOCK_SCREEN", "SPLIT_SCREEN",
            "KEEP_SCREEN_ON", "TOUCH_LOCK", "BANK_MODE", "RINGER_TOGGLE", "VIBRATE_MODE", "VOLUME_PANEL",
            "AUTO_ROTATE", "WIFI_PANEL", "MOBILE_DATA", "HOTSPOT",
            "BT_SETTINGS", "AIRPLANE_MODE", "LOCATION", "DND_MODE",
            "AUTO_BRIGHTNESS", "NIGHT_LIGHT", "DARK_MODE", "BATTERY_SAVER", "ULTRA_BATTERY", "PERFORMANCE_MODE",
            "DATA_SAVER", "NFC", "CAST_SCREEN", "QUICK_SHARE", "SCANNER", "FLOATING_WINDOW",
            "MI_REMOTE", "TV_REMOTE", "DOLBY_ATMOS", "FOCUS_MODE", "SOUND_AMPLIFIER",
            "AI_SUBTITLES", "DEVICE_CONTROLS", "ACTIVE_APPS", "SYSTEM_SETTINGS",
            "MEDIA_PLAY_PAUSE", "MEDIA_NEXT", "MEDIA_PREV", "MEDIA_MUTE", "SCREEN_RECORD",
            "CLOCK_ALARM", "ONE_HANDED", "STORAGE_SETTINGS", "APP_MANAGER",
            "CAMERA_QUICK", "CALCULATOR", "NOTIFICATIONS", "QUICK_SETTINGS",
            "DISPLAY_SETTINGS", "LAST_APP", "HOME", "BACK", "RECENTS", "POWER_MENU"
    };

    private static final String[] V107_HYPEROS_TOGGLES = new String[]{
            "SYSTEM_SETTINGS", "VIBRATE_MODE", "SCANNER", "QUICK_SHARE", "FLOATING_WINDOW",
            "MI_REMOTE", "TV_REMOTE", "PERFORMANCE_MODE", "ULTRA_BATTERY", "FOCUS_MODE",
            "DOLBY_ATMOS", "SOUND_AMPLIFIER", "AI_SUBTITLES", "DEVICE_CONTROLS", "ACTIVE_APPS"
    };

    private static final String[] V104_PRIORITY_TOGGLES = new String[]{
            "KEEP_SCREEN_ON", "TOUCH_LOCK", "BANK_MODE"
    };

    private static final String[] V104_EXTRA_TOGGLES = new String[]{
            "MEDIA_PLAY_PAUSE", "MEDIA_NEXT", "MEDIA_PREV", "MEDIA_MUTE",
            "SCREEN_RECORD", "CLOCK_ALARM", "ONE_HANDED", "STORAGE_SETTINGS", "APP_MANAGER"
    };

    private void ensureV104ConfigMigrated(SharedPreferences prefs, JSONObject cfg) {
        if (prefs == null || cfg == null) return;
        try {
            if (cfg.optBoolean("v107Migrated", false)) return;
            boolean needV104 = !cfg.optBoolean("v104Migrated", false);
            JSONArray dTabs = cfg.optJSONArray("drawerTabs");
            if (dTabs != null) {
                for (int i = 0; i < dTabs.length(); i++) {
                    JSONObject tObj = dTabs.optJSONObject(i);
                    if (tObj == null || !"toggles".equals(tObj.optString("type", ""))) continue;
                    JSONArray tArr = tObj.optJSONArray("toggles");
                    if (tArr != null && tArr.length() > 0) {
                        List<String> merged = new ArrayList<>();
                        for (int k = 0; k < tArr.length(); k++) {
                            String c = tArr.optString(k, "");
                            if (!c.isEmpty() && !merged.contains(c)) merged.add(c);
                        }
                        int insPos = Math.min(4, merged.size());
                        for (String pri : V104_PRIORITY_TOGGLES) {
                            if (!merged.contains(pri)) {
                                merged.add(insPos, pri);
                                insPos++;
                            }
                        }
                        for (String ext : V104_EXTRA_TOGGLES) {
                            if (!merged.contains(ext)) merged.add(ext);
                        }
                        for (String hy : V107_HYPEROS_TOGGLES) {
                            if (!merged.contains(hy)) merged.add(hy);
                        }
                        JSONArray nextArr = new JSONArray();
                        for (String c : merged) nextArr.put(c);
                        tObj.put("toggles", nextArr);
                    }
                }
            }
            if (needV104) cfg.put("toggleSafetyConfirm", false);
            cfg.put("v104Migrated", true);
            cfg.put("v107Migrated", true);
            String s = cfg.toString();
            lastBuiltCfg = s;
            prefs.edit().putString("config", s).apply();
        } catch (Throwable ignored) {}
    }

    private boolean isAutoRotateEnabled() {
        try {
            return Settings.System.getInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, 0) == 1;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isAutoBrightnessEnabled() {
        try {
            return Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, 0)
                    == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isAirplaneModeEnabled() {
        try {
            if (Build.VERSION.SDK_INT >= 17) {
                return Settings.Global.getInt(getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
            }
            return Settings.System.getInt(getContentResolver(), Settings.System.AIRPLANE_MODE_ON, 0) == 1;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isLocationEnabledNow() {
        try {
            android.location.LocationManager lm = (android.location.LocationManager) getSystemService(Context.LOCATION_SERVICE);
            if (lm != null && Build.VERSION.SDK_INT >= 28) {
                return lm.isLocationEnabled();
            }
            return Settings.Secure.getInt(getContentResolver(), Settings.Secure.LOCATION_MODE, 0) != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isDndEnabledNow() {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    int f = nm.getCurrentInterruptionFilter();
                    return f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean isNfcEnabledNow() {
        try {
            android.nfc.NfcAdapter adapter = android.nfc.NfcAdapter.getDefaultAdapter(this);
            return adapter != null && adapter.isEnabled();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isDataSaverEnabledNow() {
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                android.net.ConnectivityManager cm = (android.net.ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
                if (cm != null) {
                    return cm.getRestrictBackgroundStatus() == android.net.ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED;
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private boolean isDarkModeEnabled() {
        try {
            int mode = getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
            return mode == android.content.res.Configuration.UI_MODE_NIGHT_YES;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isBatterySaverEnabled() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
                return pm != null && pm.isPowerSaveMode();
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private void removeKeepAwakeBadgeImmediate() {
        if (keepAwakeTickRunnable != null) {
            mainHandler.removeCallbacks(keepAwakeTickRunnable);
            keepAwakeTickRunnable = null;
        }
        if (keepAwakeBadgeOverlay != null) {
            try { removeOverlayView(keepAwakeBadgeOverlay); } catch (Throwable ignored) {}
            keepAwakeBadgeOverlay = null;
        }
    }

    private void showOrUpdateKeepAwakeBadge() {
        removeKeepAwakeBadgeImmediate();
        if (!keepScreenOnActive || keepScreenOnMode == 0) return;
        try {
            final float d = realDm().density;
            final LinearLayout pill = new LinearLayout(this);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER_VERTICAL);
            pill.setPadding((int)(10 * d), (int)(5 * d), (int)(8 * d), (int)(5 * d));
            GradientDrawable pBg = new GradientDrawable();
            pBg.setColor(Color.argb(225, 15, 23, 42));
            pBg.setCornerRadius(999 * d);
            pBg.setStroke((int)(1.4f * d), Color.rgb(234, 179, 8));
            pill.setBackground(pBg);

            final TextView timerTv = new TextView(this);
            timerTv.setTextColor(Color.rgb(254, 240, 138));
            timerTv.setTextSize(10.5f);
            timerTv.setTypeface(null, Typeface.BOLD);
            timerTv.setOnClickListener(v -> {
                triggerHaptic(14);
                cycleKeepScreenOnTimer();
                if (floatingPanelOverlay != null && onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                if (folderPopupCard != null && activePopupRefresh != null) activePopupRefresh.run();
            });
            pill.addView(timerTv);

            TextView stopTv = new TextView(this);
            stopTv.setText("  ✕");
            stopTv.setTextColor(Color.rgb(248, 113, 113));
            stopTv.setTextSize(11.5f);
            stopTv.setTypeface(null, Typeface.BOLD);
            stopTv.setPadding((int)(6 * d), 0, (int)(2 * d), 0);
            stopTv.setOnClickListener(v -> {
                triggerHaptic(18);
                applyKeepScreenOnFlag(false);
                Toast.makeText(EdgeOverlayService.this, "🌙 تم إيقاف إبقاء الشاشة مضاءة", Toast.LENGTH_SHORT).show();
                if (floatingPanelOverlay != null && onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                if (folderPopupCard != null && activePopupRefresh != null) activePopupRefresh.run();
            });
            pill.addView(stopTv);

            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    resolveOverlayWindowType(),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT
            );
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            lp.y = (int)(32 * d);
            keepAwakeBadgeOverlay = pill;
            addOverlayView(pill, lp);

            final Runnable tick = new Runnable() {
                @Override
                public void run() {
                    if (keepAwakeBadgeOverlay != pill || !keepScreenOnActive) return;
                    if (keepScreenOnMode == 1 || keepScreenOnMode == 2) {
                        long remMs = Math.max(0L, keepScreenOnEndAt - android.os.SystemClock.uptimeMillis());
                        long totalSec = (remMs + 999L) / 1000L;
                        long mm = totalSec / 60L;
                        long ss = totalSec % 60L;
                        timerTv.setText(String.format(java.util.Locale.US, "💡 الشاشة مضاءة %02d:%02d", mm, ss));
                        mainHandler.postDelayed(this, 1000L);
                    } else {
                        timerTv.setText("💡 الشاشة مضاءة (مفتوح ∞)");
                    }
                }
            };
            keepAwakeTickRunnable = tick;
            tick.run();
        } catch (Throwable ignored) {}
    }

    private void applyKeepScreenOnFlag(boolean keepOn) {
        keepScreenOnActive = keepOn;
        if (!keepOn) {
            keepScreenOnMode = 0;
            keepScreenOnEndAt = 0L;
            if (keepScreenOnTimerRunnable != null) {
                mainHandler.removeCallbacks(keepScreenOnTimerRunnable);
                keepScreenOnTimerRunnable = null;
            }
            removeKeepAwakeBadgeImmediate();
        }
        try {
            for (View v : activeViews) {
                if (v == null || v == feedbackView) continue;
                android.view.ViewGroup.LayoutParams rawLp = v.getLayoutParams();
                if (rawLp instanceof WindowManager.LayoutParams) {
                    WindowManager.LayoutParams wlp = (WindowManager.LayoutParams) rawLp;
                    if (keepOn) wlp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                    else wlp.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                    updateOverlayView(v, wlp);
                }
            }
            if (floatingPanelOverlay != null) {
                android.view.ViewGroup.LayoutParams pRaw = floatingPanelOverlay.getLayoutParams();
                if (pRaw instanceof WindowManager.LayoutParams) {
                    WindowManager.LayoutParams plp = (WindowManager.LayoutParams) pRaw;
                    if (keepOn) plp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                    else plp.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                    updateOverlayView(floatingPanelOverlay, plp);
                }
            }
            if (touchLockOverlay != null) {
                android.view.ViewGroup.LayoutParams tRaw = touchLockOverlay.getLayoutParams();
                if (tRaw instanceof WindowManager.LayoutParams) {
                    WindowManager.LayoutParams tlp = (WindowManager.LayoutParams) tRaw;
                    if (keepOn) tlp.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                    else tlp.flags &= ~WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                    updateOverlayView(touchLockOverlay, tlp);
                }
            }
        } catch (Throwable ignored) {}
    }

    private void cycleKeepScreenOnTimer() {
        if (keepScreenOnTimerRunnable != null) {
            mainHandler.removeCallbacks(keepScreenOnTimerRunnable);
            keepScreenOnTimerRunnable = null;
        }
        int nextMode = (keepScreenOnMode + 1) % 4;
        if (nextMode == 0) {
            applyKeepScreenOnFlag(false);
            Toast.makeText(this, "🌙 تم إيقاف إبقاء الشاشة مضاءة", Toast.LENGTH_SHORT).show();
            return;
        }
        keepScreenOnMode = nextMode;
        long durationMs = 0L;
        String msg;
        if (nextMode == 1) {
            durationMs = 10L * 60L * 1000L;
            msg = "💡 إبقاء الشاشة مضاءة لمدة 10 دقائق";
        } else if (nextMode == 2) {
            durationMs = 30L * 60L * 1000L;
            msg = "💡 إبقاء الشاشة مضاءة لمدة 30 دقيقة";
        } else {
            keepScreenOnEndAt = 0L;
            msg = "💡 إبقاء الشاشة مضاءة (مفتوح حتى الإيقاف)";
        }
        if (durationMs > 0L) {
            keepScreenOnEndAt = android.os.SystemClock.uptimeMillis() + durationMs;
            keepScreenOnTimerRunnable = () -> {
                applyKeepScreenOnFlag(false);
                Toast.makeText(EdgeOverlayService.this, "🌙 انتهى مؤقت إبقاء الشاشة مضاءة", Toast.LENGTH_SHORT).show();
                if (floatingPanelOverlay != null && onDrawerAppsChanged != null) {
                    onDrawerAppsChanged.run();
                }
                if (folderPopupCard != null && activePopupRefresh != null) {
                    activePopupRefresh.run();
                }
            };
            mainHandler.postDelayed(keepScreenOnTimerRunnable, durationMs);
        }
        applyKeepScreenOnFlag(true);
        showOrUpdateKeepAwakeBadge();
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private boolean isNetworkToggleCode(String code) {
        return "WIFI_PANEL".equals(code) || "MOBILE_DATA".equals(code)
                || "HOTSPOT".equals(code) || "BT_SETTINGS".equals(code)
                || "AIRPLANE_MODE".equals(code) || "LOCATION".equals(code)
                || "DATA_SAVER".equals(code) || "NFC".equals(code)
                || "CAST_SCREEN".equals(code) || "QUICK_SHARE".equals(code)
                || "DEVICE_CONTROLS".equals(code);
    }

    private boolean matchesTogglesFilter(DrawerTileItem ti, int filterMode) {
        if (ti == null) return false;
        if (filterMode == 1) {
            return ti.subtitle != null && ti.subtitle.startsWith("مُفعّل");
        } else if (filterMode == 2) {
            return isNetworkToggleCode(ti.value);
        } else if (filterMode == 3) {
            return !isNetworkToggleCode(ti.value);
        }
        return true;
    }

    private DrawerTileItem buildSingleToggleTile(String code) {
        if (code == null) return null;
        boolean awaitingConfirm = pendingConfirmToggleCode != null
                && pendingConfirmToggleCode.equals(code)
                && android.os.SystemClock.uptimeMillis() < pendingConfirmToggleUntil;
        if (awaitingConfirm) {
            return new DrawerTileItem(
                    "toggles",
                    "⚠ اضغط للتأكيد",
                    "مُفعّل • اضغط مرة تانية للتنفيذ",
                    code,
                    "⚠️",
                    Color.rgb(239, 68, 68),
                    -1
            );
        }
        switch (code) {
            case "FLASHLIGHT":
                return new DrawerTileItem(
                        "toggles",
                        torchOn ? "الكشاف (شغّال)" : "الكشاف (مطفي)",
                        torchOn ? "مُفعّل الآن • مطوّل للإعدادات" : "مُطفأ • اضغط للتشغيل",
                        "FLASHLIGHT",
                        "🔦",
                        torchOn ? Color.rgb(245, 158, 11) : Color.rgb(120, 83, 22),
                        -1
                );
            case "SCREENSHOT":
                return new DrawerTileItem("toggles", "لقطة شاشة", "التقاط صورة للشاشة", "SCREENSHOT", "📸", Color.rgb(16, 185, 129), -1);
            case "LOCK_SCREEN":
                return new DrawerTileItem("toggles", "قفل الشاشة", "قفل الهاتف فوراً", "LOCK_SCREEN", "🔒", Color.rgb(239, 68, 68), -1);
            case "SPLIT_SCREEN":
                return new DrawerTileItem("toggles", "تقسيم الشاشة", "فتح تطبيقين معاً", "SPLIT_SCREEN", "🪟", Color.rgb(59, 130, 246), -1);
            case "RINGER_TOGGLE": {
                int rMode = android.media.AudioManager.RINGER_MODE_NORMAL;
                try {
                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) rMode = am.getRingerMode();
                } catch (Throwable ignored) {}
                if (rMode == android.media.AudioManager.RINGER_MODE_VIBRATE) {
                    return new DrawerTileItem("toggles", "الصوت: اهتزاز", "مُفعّل • اضغط للتبديل", "RINGER_TOGGLE", "📳", Color.rgb(245, 158, 11), -1);
                } else if (rMode == android.media.AudioManager.RINGER_MODE_SILENT) {
                    return new DrawerTileItem("toggles", "الصوت: صامت", "مُفعّل • اضغط للتبديل", "RINGER_TOGGLE", "🔇", Color.rgb(239, 68, 68), -1);
                } else {
                    return new DrawerTileItem("toggles", "الصوت: رنين", "وضع الرنين العام • اضغط للتبديل", "RINGER_TOGGLE", "🔊", Color.rgb(16, 185, 129), -1);
                }
            }
            case "VOLUME_PANEL":
                return new DrawerTileItem("toggles", "شريط الصوت", "التحكم في مستوى الصوت", "VOLUME_PANEL", "🎚️", Color.rgb(139, 92, 246), -1);
            case "AUTO_ROTATE": {
                boolean rotOn = isAutoRotateEnabled();
                return new DrawerTileItem(
                        "toggles",
                        rotOn ? "التدوير: تلقائي" : "التدوير: مقفول",
                        rotOn ? "مُفعّل الآن • اضغط للقفل" : "مقفول • اضغط للتفعيل",
                        "AUTO_ROTATE",
                        rotOn ? "🔄" : "🔒",
                        rotOn ? Color.rgb(14, 165, 233) : Color.rgb(100, 116, 139),
                        -1
                );
            }
            case "WIFI_PANEL":
                return new DrawerTileItem("toggles", "الواي فاي", "لوحة الإنترنت السريعة", "WIFI_PANEL", "📶", Color.rgb(6, 182, 212), -1);
            case "MOBILE_DATA":
                return new DrawerTileItem("toggles", "بيانات الهاتف", "إعدادات الشبكة والبيانات", "MOBILE_DATA", "📲", Color.rgb(2, 132, 199), -1);
            case "HOTSPOT":
                return new DrawerTileItem("toggles", "نقطة الاتصال", "مشاركة الإنترنت (Hotspot)", "HOTSPOT", "📡", Color.rgb(234, 88, 12), -1);
            case "BT_SETTINGS":
                return new DrawerTileItem("toggles", "البلوتوث", "إعدادات البلوتوث", "BT_SETTINGS", "🔵", Color.rgb(37, 99, 235), -1);
            case "AIRPLANE_MODE": {
                boolean ap = isAirplaneModeEnabled();
                return new DrawerTileItem(
                        "toggles",
                        ap ? "الطيران (مفعّل)" : "وضع الطيران",
                        ap ? "مُفعّل الآن • إعدادات الطيران" : "مُطفأ • إعدادات الطيران",
                        "AIRPLANE_MODE",
                        "✈️",
                        ap ? Color.rgb(245, 158, 11) : Color.rgb(71, 85, 105),
                        -1
                );
            }
            case "LOCATION": {
                boolean loc = isLocationEnabledNow();
                return new DrawerTileItem(
                        "toggles",
                        loc ? "الموقع (مفعّل)" : "الموقع (GPS)",
                        loc ? "مُفعّل الآن • إعدادات الموقع" : "مُطفأ • إعدادات الموقع",
                        "LOCATION",
                        "📍",
                        loc ? Color.rgb(16, 185, 129) : Color.rgb(71, 85, 105),
                        -1
                );
            }
            case "DND_MODE": {
                boolean dnd = isDndEnabledNow();
                return new DrawerTileItem(
                        "toggles",
                        dnd ? "عدم الإزعاج (مفعّل)" : "عدم الإزعاج",
                        dnd ? "مُفعّل الآن • اضغط للإيقاف" : "مُطفأ • اضغط للتفعيل",
                        "DND_MODE",
                        "⛔",
                        dnd ? Color.rgb(168, 85, 247) : Color.rgb(88, 28, 135),
                        -1
                );
            }
            case "AUTO_BRIGHTNESS": {
                boolean ab = isAutoBrightnessEnabled();
                return new DrawerTileItem(
                        "toggles",
                        ab ? "السطوع: تلقائي" : "السطوع: يدوي",
                        ab ? "مُفعّل • اضغط لليدوي" : "يدوي • اضغط للتلقائي",
                        "AUTO_BRIGHTNESS",
                        "🔆",
                        ab ? Color.rgb(245, 158, 11) : Color.rgb(100, 116, 139),
                        -1
                );
            }
            case "NIGHT_LIGHT":
                return new DrawerTileItem("toggles", "حماية العين", "إضاءة الليل ووضع القراءة", "NIGHT_LIGHT", "👁️", Color.rgb(217, 119, 6), -1);
            case "DARK_MODE": {
                boolean dk = isDarkModeEnabled();
                return new DrawerTileItem(
                        "toggles",
                        dk ? "الوضع الليلي (مفعّل)" : "الوضع الليلي",
                        dk ? "مُفعّل • إعدادات العرض" : "نهاري • إعدادات العرض",
                        "DARK_MODE",
                        "🌙",
                        dk ? Color.rgb(99, 102, 241) : Color.rgb(71, 85, 105),
                        -1
                );
            }
            case "BATTERY_SAVER": {
                boolean bs = isBatterySaverEnabled();
                return new DrawerTileItem(
                        "toggles",
                        bs ? "توفير الطاقة (مفعّل)" : "توفير البطارية",
                        bs ? "مُفعّل الآن • إعدادات البطارية" : "إعدادات توفير البطارية",
                        "BATTERY_SAVER",
                        "🔋",
                        bs ? Color.rgb(245, 158, 11) : Color.rgb(34, 197, 94),
                        -1
                );
            }
            case "DATA_SAVER": {
                boolean ds = isDataSaverEnabledNow();
                return new DrawerTileItem(
                        "toggles",
                        ds ? "توفير البيانات (مفعّل)" : "توفير البيانات",
                        ds ? "مُفعّل • إعدادات البيانات" : "إعدادات استهلاك البيانات",
                        "DATA_SAVER",
                        "📉",
                        ds ? Color.rgb(14, 165, 233) : Color.rgb(71, 85, 105),
                        -1
                );
            }
            case "NFC": {
                boolean nfcOn = isNfcEnabledNow();
                return new DrawerTileItem(
                        "toggles",
                        nfcOn ? "NFC (شغّال)" : "NFC الدفع",
                        nfcOn ? "مُفعّل الآن • إعدادات NFC" : "مُطفأ • إعدادات NFC",
                        "NFC",
                        "💳",
                        nfcOn ? Color.rgb(16, 185, 129) : Color.rgb(71, 85, 105),
                        -1
                );
            }
            case "CAST_SCREEN":
                return new DrawerTileItem("toggles", "بث الشاشة", "مشاركة الشاشة لاسلكياً", "CAST_SCREEN", "📺", Color.rgb(79, 70, 229), -1);
            case "KEEP_SCREEN_ON": {
                if (!keepScreenOnActive || keepScreenOnMode == 0) {
                    return new DrawerTileItem(
                            "toggles",
                            "إبقاء الشاشة مضاءة",
                            "مُطفأ • 10د / 30د / مفتوح",
                            "KEEP_SCREEN_ON",
                            "💡",
                            Color.rgb(100, 116, 139),
                            -1
                    );
                }
                String titleTxt;
                String subTxt;
                if (keepScreenOnMode == 1 || keepScreenOnMode == 2) {
                    long remMs = Math.max(0L, keepScreenOnEndAt - android.os.SystemClock.uptimeMillis());
                    int remMins = Math.max(1, (int) Math.ceil(remMs / 60000.0));
                    titleTxt = "الشاشة مضاءة (" + (keepScreenOnMode == 1 ? "10 د" : "30 د") + ")";
                    subTxt = "مُفعّل • متبقي ~" + remMins + " د (اضغط للتبديل)";
                } else {
                    titleTxt = "الشاشة مضاءة (مفتوح)";
                    subTxt = "مُفعّل بدون مؤقت • اضغط للإيقاف";
                }
                return new DrawerTileItem(
                        "toggles",
                        titleTxt,
                        subTxt,
                        "KEEP_SCREEN_ON",
                        "💡",
                        Color.rgb(234, 179, 8),
                        -1
                );
            }
            case "TOUCH_LOCK":
                return new DrawerTileItem(
                        "toggles",
                        "قفل اللمس",
                        "منع اللمس العشوائي أثناء الفيديو",
                        "TOUCH_LOCK",
                        "🛡️",
                        Color.rgb(225, 29, 72),
                        -1
                );
            case "BANK_MODE":
                return new DrawerTileItem(
                        "toggles",
                        bankModeActive ? "وضع البنوك (نشط)" : "وضع البنوك (إنستاباي)",
                        bankModeActive ? "مُفعّل • اضغط للعودة" : "إيقاف مؤقت لإمكانية الوصول",
                        "BANK_MODE",
                        "🏦",
                        Color.rgb(16, 185, 129),
                        -1
                );
            case "MEDIA_PLAY_PAUSE":
                return new DrawerTileItem("toggles", "تشغيل / إيقاف", "تحكم بالموسيقى والفيديو", "MEDIA_PLAY_PAUSE", "⏯️", Color.rgb(16, 185, 129), -1);
            case "MEDIA_NEXT":
                return new DrawerTileItem("toggles", "المقطع التالي", "تخطي للمقطع التالي", "MEDIA_NEXT", "⏭️", Color.rgb(59, 130, 246), -1);
            case "MEDIA_PREV":
                return new DrawerTileItem("toggles", "المقطع السابق", "الرجوع للمقطع السابق", "MEDIA_PREV", "⏮️", Color.rgb(99, 102, 241), -1);
            case "MEDIA_MUTE": {
                boolean muted = false;
                try {
                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) muted = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0;
                } catch (Throwable ignored) {}
                return new DrawerTileItem(
                        "toggles",
                        muted ? "الوسائط (مكتوم)" : "كتم الوسائط",
                        muted ? "مُفعّل • اضغط لإلغاء الكتم" : "الصوت شغال • اضغط للكتم",
                        "MEDIA_MUTE",
                        muted ? "🔇" : "🎵",
                        muted ? Color.rgb(239, 68, 68) : Color.rgb(14, 165, 233),
                        -1
                );
            }
            case "SCREEN_RECORD":
                return new DrawerTileItem("toggles", "تسجيل الشاشة", "بدء مسجل فيديو الشاشة", "SCREEN_RECORD", "🎥", Color.rgb(244, 63, 94), -1);
            case "CLOCK_ALARM":
                return new DrawerTileItem("toggles", "المنبه والساعة", "فتح المنبه والمؤقت", "CLOCK_ALARM", "⏰", Color.rgb(245, 158, 11), -1);
            case "ONE_HANDED":
                return new DrawerTileItem("toggles", "وضع اليد الواحدة", "تصغير الشاشة لليد الواحدة", "ONE_HANDED", "🤏", Color.rgb(168, 85, 247), -1);
            case "STORAGE_SETTINGS":
                return new DrawerTileItem("toggles", "مساحة التخزين", "فحص الذاكرة والملفات", "STORAGE_SETTINGS", "💾", Color.rgb(6, 182, 212), -1);
            case "APP_MANAGER":
                return new DrawerTileItem("toggles", "إدارة التطبيقات", "قائمة التطبيقات المثبتة", "APP_MANAGER", "📦", Color.rgb(139, 92, 246), -1);
            case "SYSTEM_SETTINGS":
                return new DrawerTileItem("toggles", "الإعدادات", "فتح إعدادات الهاتف", "SYSTEM_SETTINGS", "⚙️", Color.rgb(71, 85, 105), -1);
            case "VIBRATE_MODE": {
                boolean vibOn = false;
                try {
                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) vibOn = am.getRingerMode() == android.media.AudioManager.RINGER_MODE_VIBRATE;
                } catch (Throwable ignored) {}
                return new DrawerTileItem(
                        "toggles",
                        vibOn ? "الاهتزاز (مفعّل)" : "الاهتزاز",
                        vibOn ? "مُفعّل الآن • اضغط للرنين" : "مُطفأ • اضغط للاهتزاز",
                        "VIBRATE_MODE",
                        "📳",
                        vibOn ? Color.rgb(245, 158, 11) : Color.rgb(100, 116, 139),
                        -1
                );
            }
            case "SCANNER":
                return new DrawerTileItem("toggles", "الماسح", "مسح QR والمستندات", "SCANNER", "📷", Color.rgb(14, 165, 233), -1);
            case "QUICK_SHARE":
                return new DrawerTileItem("toggles", "Quick Share", "مشاركة الملفات السريعة", "QUICK_SHARE", "📤", Color.rgb(59, 130, 246), -1);
            case "FLOATING_WINDOW":
                return new DrawerTileItem("toggles", "النوافذ المنبثقة", "فتح آخر تطبيق بنافذة عائمة", "FLOATING_WINDOW", "🗔", Color.rgb(99, 102, 241), -1);
            case "MI_REMOTE":
                return new DrawerTileItem("toggles", "ريموت Mi", "التحكم بالأجهزة عبر IR", "MI_REMOTE", "📡", Color.rgb(234, 88, 12), -1);
            case "TV_REMOTE":
                return new DrawerTileItem("toggles", "التحكم بالتلفزيون", "ريموت التلفزيون الذكي", "TV_REMOTE", "📺", Color.rgb(37, 99, 235), -1);
            case "PERFORMANCE_MODE":
                return new DrawerTileItem("toggles", "وضع الأداء", "إعدادات الأداء والبطارية", "PERFORMANCE_MODE", "🚀", Color.rgb(239, 68, 68), -1);
            case "ULTRA_BATTERY":
                return new DrawerTileItem("toggles", "توفير البطارية الفائق", "الوضع الفائق للبطارية", "ULTRA_BATTERY", "⚡", Color.rgb(16, 185, 129), -1);
            case "FOCUS_MODE":
                return new DrawerTileItem("toggles", "التركيز", "وضع التركيز والرفاهية الرقمية", "FOCUS_MODE", "🎯", Color.rgb(168, 85, 247), -1);
            case "DOLBY_ATMOS":
                return new DrawerTileItem("toggles", "Dolby Atmos", "تأثيرات الصوت ودولبي أتموس", "DOLBY_ATMOS", "🎧", Color.rgb(79, 70, 229), -1);
            case "SOUND_AMPLIFIER":
                return new DrawerTileItem("toggles", "مضخّم الصوت", "تحسين وتضخيم الصوت", "SOUND_AMPLIFIER", "👂", Color.rgb(20, 184, 166), -1);
            case "AI_SUBTITLES":
                return new DrawerTileItem("toggles", "ترجمات AI", "الترجمة الفورية للصوت", "AI_SUBTITLES", "💬", Color.rgb(236, 72, 153), -1);
            case "DEVICE_CONTROLS":
                return new DrawerTileItem("toggles", "التحكم بالجهاز", "المنزل الذكي والأجهزة", "DEVICE_CONTROLS", "🏡", Color.rgb(6, 182, 212), -1);
            case "ACTIVE_APPS":
                return new DrawerTileItem("toggles", "التطبيقات النشطة", "التطبيقات قيد التشغيل الآن", "ACTIVE_APPS", "🧩", Color.rgb(249, 115, 22), -1);
            case "CAMERA_QUICK":
                return new DrawerTileItem("toggles", "الكاميرا", "فتح الكاميرا فوراً", "CAMERA_QUICK", "📷", Color.rgb(236, 72, 153), -1);
            case "CALCULATOR":
                return new DrawerTileItem("toggles", "الآلة الحاسبة", "فتح الحاسبة السريعة", "CALCULATOR", "🧮", Color.rgb(20, 184, 166), -1);
            case "NOTIFICATIONS":
                return new DrawerTileItem("toggles", "الإشعارات", "سحب لوحة الإشعارات", "NOTIFICATIONS", "🔔", Color.rgb(236, 72, 153), -1);
            case "QUICK_SETTINGS":
                return new DrawerTileItem("toggles", "مركز التحكم", "الإعدادات السريعة", "QUICK_SETTINGS", "⚙️", Color.rgb(100, 116, 139), -1);
            case "DISPLAY_SETTINGS":
                return new DrawerTileItem("toggles", "السطوع والشاشة", "إعدادات العرض والسطوع", "DISPLAY_SETTINGS", "☀️", Color.rgb(249, 115, 22), -1);
            case "LAST_APP":
                return new DrawerTileItem("toggles", "التطبيق السابق", "تبديل سريع لآخر تطبيق", "LAST_APP", "↩️", Color.rgb(20, 184, 166), -1);
            case "HOME":
                return new DrawerTileItem("toggles", "الشاشة الرئيسية", "العودة للشاشة الرئيسية", "HOME", "🏠", Color.rgb(59, 130, 246), -1);
            case "BACK":
                return new DrawerTileItem("toggles", "رجوع للخلف", "خطوة للخلف", "BACK", "⬅️", Color.rgb(99, 102, 241), -1);
            case "RECENTS":
                return new DrawerTileItem("toggles", "التطبيقات المفتوحة", "عرض التطبيقات الأخيرة", "RECENTS", "🗂️", Color.rgb(139, 92, 246), -1);
            case "POWER_MENU":
                return new DrawerTileItem("toggles", "قائمة الطاقة", "إغلاق أو إعادة تشغيل", "POWER_MENU", "⏻", Color.rgb(225, 29, 72), -1);
            default:
                return null;
        }
    }

    private void addToggleTiles(List<DrawerTileItem> out) {
        for (String code : DEFAULT_TOGGLE_CODES) {
            DrawerTileItem item = buildSingleToggleTile(code);
            if (item != null) out.add(item);
        }
    }

    private boolean folderRuleMatches(String rule, String prefix, String rawPkgKey, PackageManager pm) {
        String pkg = parsePkgBase(rawPkgKey);
        switch (rule) {
            case "meta": return pkg.startsWith("com.facebook.") || pkg.startsWith("com.instagram.") || pkg.startsWith("com.whatsapp");
            case "huawei": return pkg.startsWith("com.huawei.") || pkg.startsWith("com.hihonor.");
            case "oppo": return pkg.startsWith("com.oppo.") || pkg.startsWith("com.coloros.") || pkg.startsWith("com.heytap.") || pkg.startsWith("com.realme.");
            case "samsung": return pkg.startsWith("com.samsung.") || pkg.startsWith("com.sec.");
            case "google": return pkg.startsWith("com.google.") || pkg.equals("com.android.chrome") || pkg.equals("com.android.vending");
            case "xiaomi": return pkg.startsWith("com.miui.") || pkg.startsWith("com.xiaomi.") || pkg.startsWith("com.mi.");
            case "microsoft": return pkg.startsWith("com.microsoft.") || pkg.startsWith("com.skype.");
            case "prefix":
                for (String p : prefix.split("[,\\s]+")) if (!p.isEmpty() && pkg.startsWith(p)) return true;
                return false;
            default:
                try {
                    android.content.pm.ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
                    boolean game = info.category == android.content.pm.ApplicationInfo.CATEGORY_GAME || (info.flags & android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0;
                    boolean soc = info.category == android.content.pm.ApplicationInfo.CATEGORY_SOCIAL;
                    boolean med = info.category == android.content.pm.ApplicationInfo.CATEGORY_AUDIO || info.category == android.content.pm.ApplicationInfo.CATEGORY_VIDEO;
                    boolean tl = info.category == android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY || info.category == android.content.pm.ApplicationInfo.CATEGORY_MAPS;
                    if ("other".equals(rule)) return !game && !soc && !med && !tl;
                    if ("photos".equals(rule)) return info.category == android.content.pm.ApplicationInfo.CATEGORY_IMAGE;
                    if ("news".equals(rule)) return info.category == android.content.pm.ApplicationInfo.CATEGORY_NEWS;
                    if ("maps".equals(rule)) return info.category == android.content.pm.ApplicationInfo.CATEGORY_MAPS;
                    if ("game".equals(rule)) return game;
                    if ("social".equals(rule)) return info.category == android.content.pm.ApplicationInfo.CATEGORY_SOCIAL;
                    if ("media".equals(rule)) return info.category == android.content.pm.ApplicationInfo.CATEGORY_AUDIO || info.category == android.content.pm.ApplicationInfo.CATEGORY_VIDEO;
                    if ("tool".equals(rule)) return info.category == android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY || info.category == android.content.pm.ApplicationInfo.CATEGORY_MAPS;
                } catch (Exception ignored) {}
                return false;
        }
    }

    private View buildFolderIconBox(FolderItem fo, int px, float d) {
        android.widget.FrameLayout wrap = new android.widget.FrameLayout(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        int pad = Math.max(2, px / 10);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        boolean isTabShortcut = fo.masterTabIdx >= 0;
        bg.setColor(Color.argb(isTabShortcut ? 125 : 95, Color.red(fo.color), Color.green(fo.color), Color.blue(fo.color)));
        bg.setCornerRadius(px * 0.28f);
        bg.setStroke((int) Math.max(1, (isTabShortcut ? 1.4f : 1f) * d), Color.argb(220, Color.red(fo.color), Color.green(fo.color), Color.blue(fo.color)));
        box.setBackground(bg);
        if (!fo.emoji.isEmpty()) {
            TextView e = new TextView(this);
            e.setText(fo.emoji);
            e.setGravity(Gravity.CENTER);
            e.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px * 0.50f);
            box.addView(e);
        } else {
            int mini = (px - pad * 2 - 2) / 2;
            for (int r = 0; r < 2; r++) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < 2; c++) {
                    int idx = r * 2 + c;
                    ImageView iv = new ImageView(this);
                    if (idx < fo.apps.size()) iv.setImageDrawable(fo.apps.get(idx).icon);
                    row.addView(iv, new LinearLayout.LayoutParams(mini, mini));
                }
                box.addView(row);
            }
        }
        wrap.addView(box, new android.widget.FrameLayout.LayoutParams(px, px));
        if (isTabShortcut) {
            TextView pinDot = new TextView(this);
            pinDot.setText("↗");
            pinDot.setTextColor(Color.WHITE);
            pinDot.setTextSize(7.5f);
            pinDot.setTypeface(null, Typeface.BOLD);
            pinDot.setGravity(Gravity.CENTER);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setColor(Color.argb(235, Color.red(fo.color), Color.green(fo.color), Color.blue(fo.color)));
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setStroke((int)(1 * d), Color.rgb(15, 23, 42));
            pinDot.setBackground(dotBg);
            int badgeSz = Math.max((int)(12 * d), px / 3);
            android.widget.FrameLayout.LayoutParams blp = new android.widget.FrameLayout.LayoutParams(badgeSz, badgeSz, Gravity.BOTTOM | Gravity.START);
            wrap.addView(pinDot, blp);
        }
        return wrap;
    }

    private View buildFolderCell(final FolderItem fo, float d, DrawerLayoutSpec spec, boolean listMode) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(listMode ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding((int)(2*d), (int)(5*d), (int)(2*d), (int)(5*d));
        boolean isTabShortcut = fo.masterTabIdx >= 0;
        GradientDrawable cellBg = new GradientDrawable();
        cellBg.setColor(isTabShortcut ? Color.argb(175, 24, 35, 54) : Color.argb(150, 30, 41, 59));
        cellBg.setCornerRadius(13 * d);
        cellBg.setStroke((int)(1 * d), isTabShortcut
                ? Color.argb(95, Color.red(fo.color), Color.green(fo.color), Color.blue(fo.color))
                : Color.argb(35, 255, 255, 255));
        cell.setBackground(cellBg);
        int px = listMode ? (int)(36 * d) : spec.iconPx;
        cell.addView(buildFolderIconBox(fo, px, d), new LinearLayout.LayoutParams(px, px));
        TextView tv = new TextView(this);
        tv.setText(fo.name);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(spec.textSp);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(listMode ? (int)(10*d) : 0, listMode ? 0 : (int)(3*d), 0, 0);
        cell.addView(tv);
        if (listMode) {
            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = Math.max((int)(120 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
            gp.height = GridLayout.LayoutParams.WRAP_CONTENT;
            gp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, spec.cellMargin);
            cell.setLayoutParams(gp);
        } else {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(spec.cellW, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, spec.cellMargin, 0, spec.cellMargin);
            cell.setLayoutParams(lp);
        }
        cell.setOnClickListener(v -> {
            triggerHaptic(20);
            if (fo.masterTabIdx >= 0) {
                showPanelPopup(fo, v);
            } else {
                showFolderPopup(fo, v);
            }
        });
        attachDrag(cell, fo);
        return cell;
    }

    /* ===== drag & drop + folder & sidebar helpers ===== */
    private void folderSaveAndRefresh() {
        if (folderPersist != null) folderPersist.run();
        if (folderRefresh != null) folderRefresh.run();
    }

    private JSONObject folderJson(int idx) {
        JSONArray fa = folderTabObj == null ? null : folderTabObj.optJSONArray("folders");
        return (fa == null || idx < 0) ? null : fa.optJSONObject(idx);
    }

    private void addAppToFolder(FolderItem fo, AppEntry app) {
        try {
            JSONObject fj = folderJson(fo.jsonIdx); if (fj == null) return;
            JSONArray apps = fj.optJSONArray("apps");
            if (apps == null) { apps = new JSONArray(); fj.put("apps", apps); }
            for (int i = 0; i < apps.length(); i++) {
                JSONObject o = apps.optJSONObject(i);
                if (o != null && app.pkg.equals(o.optString("pkg"))) { Toast.makeText(this, "موجود بالفعل في " + fo.name, Toast.LENGTH_SHORT).show(); return; }
            }
            JSONObject no = new JSONObject(); no.put("name", app.label); no.put("pkg", app.pkg);
            apps.put(no);
            Toast.makeText(this, "📁 تمت إضافة " + app.label + " إلى " + fo.name, Toast.LENGTH_SHORT).show();
            folderSaveAndRefresh();
        } catch (Throwable ignored) {}
    }

    private void removeAppFromFolder(FolderItem fo, AppEntry app) {
        try {
            JSONObject fj = folderJson(fo.jsonIdx); if (fj == null) return;
            JSONArray apps = fj.optJSONArray("apps");
            JSONArray next = new JSONArray(); boolean found = false;
            if (apps != null) for (int i = 0; i < apps.length(); i++) {
                JSONObject o = apps.optJSONObject(i);
                if (o != null && app.pkg.equals(o.optString("pkg"))) { found = true; continue; }
                next.put(apps.opt(i));
            }
            if (!found) { Toast.makeText(this, "التطبيق ده تلقائي من قاعدة الفولدر", Toast.LENGTH_SHORT).show(); return; }
            fj.put("apps", next);
            folderSaveAndRefresh();
        } catch (Throwable ignored) {}
    }

    private void moveSidebarItem(String fromKey, String toKey) {
        try {
            if (folderTabObj == null || fromKey == null || toKey == null || fromKey.equals(toKey)) return;
            JSONArray ord = folderTabObj.optJSONArray("sidebarOrder");
            List<String> list = new ArrayList<>();
            if (ord != null) {
                for (int i = 0; i < ord.length(); i++) {
                    String k = ord.optString(i, "");
                    if (!k.isEmpty() && !list.contains(k)) list.add(k);
                }
            }
            for (FolderItem item : curFolders) {
                if (item.sidebarKey != null && !item.sidebarKey.isEmpty() && !list.contains(item.sidebarKey)) {
                    list.add(item.sidebarKey);
                }
            }
            int fromIdx = list.indexOf(fromKey);
            int toIdx = list.indexOf(toKey);
            if (fromIdx < 0 || toIdx < 0 || fromIdx == toIdx) return;
            String moved = list.remove(fromIdx);
            list.add(toIdx, moved);
            JSONArray nextOrd = new JSONArray();
            for (String s : list) nextOrd.put(s);
            folderTabObj.put("sidebarOrder", nextOrd);

            // Also keep folders JSON array order aligned with sidebarOrder
            JSONArray fa = folderTabObj.optJSONArray("folders");
            if (fa != null && fa.length() > 1) {
                java.util.Map<String, JSONObject> fMap = new java.util.HashMap<>();
                List<JSONObject> unmapped = new ArrayList<>();
                for (int i = 0; i < fa.length(); i++) {
                    JSONObject fo = fa.optJSONObject(i);
                    if (fo == null) continue;
                    String fid = fo.optString("id", "");
                    if (!fid.isEmpty()) fMap.put("f:" + fid, fo);
                    else unmapped.add(fo);
                }
                JSONArray sortedFa = new JSONArray();
                for (String key : list) {
                    if (fMap.containsKey(key)) {
                        sortedFa.put(fMap.remove(key));
                    }
                }
                for (JSONObject rem : fMap.values()) sortedFa.put(rem);
                for (JSONObject um : unmapped) sortedFa.put(um);
                folderTabObj.put("folders", sortedFa);
            }
            folderSaveAndRefresh();
        } catch (Throwable ignored) {}
    }

    private void moveFolderJson(int from, int to) {
        try {
            JSONArray fa = folderTabObj == null ? null : folderTabObj.optJSONArray("folders");
            if (fa == null || from == to || from < 0 || to < 0 || from >= fa.length() || to >= fa.length()) return;
            List<Object> l = new ArrayList<>();
            for (int i = 0; i < fa.length(); i++) l.add(fa.opt(i));
            Object mv = l.remove(from); l.add(to, mv);
            JSONArray nf = new JSONArray(); for (Object o : l) nf.put(o);
            folderTabObj.put("folders", nf);
            folderSaveAndRefresh();
        } catch (Throwable ignored) {}
    }

    private void deleteFolderJson(int idx) {
        try {
            JSONArray fa = folderTabObj == null ? null : folderTabObj.optJSONArray("folders");
            if (fa == null) return;
            String removedKey = "";
            JSONObject target = fa.optJSONObject(idx);
            if (target != null && !target.optString("id", "").isEmpty()) {
                removedKey = "f:" + target.optString("id", "");
            }
            JSONArray nf = new JSONArray();
            for (int i = 0; i < fa.length(); i++) if (i != idx) nf.put(fa.opt(i));
            folderTabObj.put("folders", nf);
            if (!removedKey.isEmpty()) {
                JSONArray ord = folderTabObj.optJSONArray("sidebarOrder");
                if (ord != null) {
                    JSONArray nextOrd = new JSONArray();
                    for (int i = 0; i < ord.length(); i++) {
                        String k = ord.optString(i, "");
                        if (!removedKey.equals(k)) nextOrd.put(k);
                    }
                    folderTabObj.put("sidebarOrder", nextOrd);
                }
            }
            folderSaveAndRefresh();
        } catch (Throwable ignored) {}
    }

    private void hidePanelShortcutFromSidebar(String tabId) {
        try {
            if (folderTabObj == null || tabId == null || tabId.isEmpty()) return;
            JSONArray hiddenArr = folderTabObj.optJSONArray("hiddenTabShortcuts");
            if (hiddenArr == null) hiddenArr = new JSONArray();
            boolean exists = false;
            for (int i = 0; i < hiddenArr.length(); i++) {
                if (tabId.equals(hiddenArr.optString(i, ""))) { exists = true; break; }
            }
            if (!exists) hiddenArr.put(tabId);
            folderTabObj.put("hiddenTabShortcuts", hiddenArr);

            String tKey = "t:" + tabId;
            JSONArray ord = folderTabObj.optJSONArray("sidebarOrder");
            if (ord != null) {
                JSONArray nextOrd = new JSONArray();
                for (int i = 0; i < ord.length(); i++) {
                    String k = ord.optString(i, "");
                    if (!tKey.equals(k)) nextOrd.put(k);
                }
                folderTabObj.put("sidebarOrder", nextOrd);
            }
            Toast.makeText(this, "تمت إزالة الاختصار من العمود الجانبي", Toast.LENGTH_SHORT).show();
            folderSaveAndRefresh();
        } catch (Throwable ignored) {}
    }

    private void restorePanelShortcutToSidebar(String tabId) {
        try {
            if (folderTabObj == null || tabId == null || tabId.isEmpty()) return;
            JSONArray hiddenArr = folderTabObj.optJSONArray("hiddenTabShortcuts");
            if (hiddenArr != null) {
                JSONArray nextHidden = new JSONArray();
                for (int i = 0; i < hiddenArr.length(); i++) {
                    String id = hiddenArr.optString(i, "");
                    if (!tabId.equals(id)) nextHidden.put(id);
                }
                folderTabObj.put("hiddenTabShortcuts", nextHidden);
            }
            JSONArray ord = folderTabObj.optJSONArray("sidebarOrder");
            if (ord == null) ord = new JSONArray();
            String tKey = "t:" + tabId;
            boolean inOrd = false;
            for (int i = 0; i < ord.length(); i++) {
                if (tKey.equals(ord.optString(i, ""))) { inOrd = true; break; }
            }
            if (!inOrd) ord.put(tKey);
            folderTabObj.put("sidebarOrder", ord);
            Toast.makeText(this, "✅ تمت إضافة الاختصار للعمود الجانبي", Toast.LENGTH_SHORT).show();
            folderSaveAndRefresh();
        } catch (Throwable ignored) {}
    }

    private void showCreateFolderInSidebarDialog() {
        removeSimpleMenu();
        if (resolveActiveWindowManager() == null || folderTabObj == null) return;
        final float d = realDm().density;
        final int screenW = realDm().widthPixels;
        final android.widget.FrameLayout ov = new android.widget.FrameLayout(this);
        ov.setBackgroundColor(Color.argb(120, 0, 0, 0));
        ov.setOnClickListener(v -> removeSimpleMenu());

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int)(14 * d), (int)(12 * d), (int)(14 * d), (int)(12 * d));
        box.setElevation(26 * d);
        if (Build.VERSION.SDK_INT >= 17) box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(252, 15, 23, 42));
        bg.setCornerRadius(20 * d);
        bg.setStroke((int)(1.6f * d), Color.rgb(59, 130, 246));
        box.setBackground(bg);
        box.setOnClickListener(v -> {});

        TextView title = new TextView(this);
        title.setText("📁 فولدر جديد في العمود الجانبي");
        title.setTextColor(Color.WHITE);
        title.setTextSize(13f);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(0, 0, 0, (int)(8 * d));
        box.addView(title);

        final EditText nameIn = clipInput("اسم الفولدر (مثلاً: شغلي، ألعاب)…", false, false, d);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nlp.setMargins(0, 0, 0, (int)(8 * d));
        box.addView(nameIn, nlp);

        final String[] selEmoji = {"📁"};
        final String[] emojis = {"📁", "⭐", "💼", "🎮", "💬", "🛠️", "🏦", "🛒", "🕌", "❤️"};
        LinearLayout emRow = new LinearLayout(this);
        emRow.setOrientation(LinearLayout.HORIZONTAL);
        emRow.setGravity(Gravity.CENTER);
        final List<TextView> emViews = new ArrayList<>();
        for (final String em : emojis) {
            final TextView ev = new TextView(this);
            ev.setText(em);
            ev.setTextSize(14f);
            ev.setGravity(Gravity.CENTER);
            ev.setPadding((int)(4 * d), (int)(4 * d), (int)(4 * d), (int)(4 * d));
            GradientDrawable ebg = new GradientDrawable();
            ebg.setCornerRadius(8 * d);
            ebg.setColor("📁".equals(em) ? Color.argb(140, 59, 130, 246) : Color.argb(45, 255, 255, 255));
            ev.setBackground(ebg);
            ev.setOnClickListener(v -> {
                selEmoji[0] = em;
                triggerHaptic(10);
                for (TextView other : emViews) {
                    if (other.getBackground() instanceof GradientDrawable) {
                        ((GradientDrawable) other.getBackground()).setColor(other == ev ? Color.argb(140, 59, 130, 246) : Color.argb(45, 255, 255, 255));
                    }
                }
            });
            emViews.add(ev);
            emRow.addView(ev, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.setMargins(0, 0, 0, (int)(8 * d));
        box.addView(emRow, elp);

        final String[] selColor = {"#3b82f6"};
        final String[] colors = {"#3b82f6", "#10b981", "#f59e0b", "#ef4444", "#8b5cf6", "#ec4899", "#06b6d4"};
        LinearLayout colRow = new LinearLayout(this);
        colRow.setOrientation(LinearLayout.HORIZONTAL);
        colRow.setGravity(Gravity.CENTER);
        final List<View> colViews = new ArrayList<>();
        for (final String hex : colors) {
            final View cv = new View(this);
            int sz = (int)(24 * d);
            GradientDrawable cbg = new GradientDrawable();
            cbg.setShape(GradientDrawable.OVAL);
            cbg.setColor(Color.parseColor(hex));
            cbg.setStroke((int)(2 * d), "#3b82f6".equals(hex) ? Color.WHITE : Color.TRANSPARENT);
            cv.setBackground(cbg);
            cv.setOnClickListener(v -> {
                selColor[0] = hex;
                triggerHaptic(10);
                for (View other : colViews) {
                    if (other.getBackground() instanceof GradientDrawable) {
                        ((GradientDrawable) other.getBackground()).setStroke((int)(2 * d), other == cv ? Color.WHITE : Color.TRANSPARENT);
                    }
                }
            });
            colViews.add(cv);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(sz, sz);
            clp.setMargins((int)(4 * d), 0, (int)(4 * d), 0);
            colRow.addView(cv, clp);
        }
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        crLp.setMargins(0, 0, 0, (int)(10 * d));
        box.addView(colRow, crLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        TextView createBtn = clipBtn("✅ إنشاء وإضافة للعمود", Color.rgb(16, 185, 129), d, v -> {
            try {
                JSONArray fa = folderTabObj.optJSONArray("folders");
                if (fa == null) fa = new JSONArray();
                String nm = nameIn.getText().toString().trim();
                if (nm.isEmpty()) nm = "فولدر " + (fa.length() + 1);
                String fid = "f_" + System.currentTimeMillis() + "_" + (fa.length() + 1);
                JSONObject nf = new JSONObject();
                nf.put("id", fid);
                nf.put("name", nm);
                nf.put("emoji", selEmoji[0]);
                nf.put("color", selColor[0]);
                nf.put("rule", "manual");
                nf.put("kind", "");
                nf.put("prefix", "");
                nf.put("items", new JSONArray());
                nf.put("apps", new JSONArray());
                fa.put(nf);
                folderTabObj.put("folders", fa);

                JSONArray ord = folderTabObj.optJSONArray("sidebarOrder");
                if (ord == null) ord = new JSONArray();
                ord.put("f:" + fid);
                folderTabObj.put("sidebarOrder", ord);

                hideImeNow(nameIn);
                removeSimpleMenu();
                Toast.makeText(this, "📁 تم إضافة الفولدر للعمود", Toast.LENGTH_SHORT).show();
                folderSaveAndRefresh();
                triggerHaptic(20);
            } catch (Throwable ignored) {}
        });
        TextView cancelBtn = clipBtn("إلغاء", Color.rgb(100, 116, 139), d, v -> {
            hideImeNow(nameIn);
            removeSimpleMenu();
        });
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f);
        b1.setMargins(0, 0, (int)(6 * d), 0);
        btnRow.addView(createBtn, b1);
        btnRow.addView(cancelBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(btnRow);

        int boxW = Math.min((int)(275 * d), screenW - (int)(28 * d));
        ov.addView(box, new android.widget.FrameLayout.LayoutParams(boxW, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        WindowManager.LayoutParams wm = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        wm.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
        simpleMenuOverlay = ov;
        addOverlayView(ov, wm);
    }

    private void showRestoreShortcutDialog() {
        if (folderMasterTabsRef == null || folderTabObj == null) return;
        java.util.HashSet<String> hiddenSet = new java.util.HashSet<>();
        JSONArray ha = folderTabObj.optJSONArray("hiddenTabShortcuts");
        if (ha != null) {
            for (int i = 0; i < ha.length(); i++) hiddenSet.add(ha.optString(i, ""));
        }
        final List<String> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        for (int i = 0; i < folderMasterTabsRef.length(); i++) {
            JSONObject to = folderMasterTabsRef.optJSONObject(i);
            if (to == null || "all".equals(to.optString("type", ""))) continue;
            final String tid = to.optString("id", "");
            if (!tid.isEmpty() && hiddenSet.contains(tid)) {
                labels.add("➕  " + to.optString("name", "لوحة"));
                actions.add(() -> restorePanelShortcutToSidebar(tid));
            }
        }
        if (labels.isEmpty()) {
            Toast.makeText(this, "كل اللوحات موجودة بالفعل في العمود الجانبي", Toast.LENGTH_SHORT).show();
            return;
        }
        View anchor = folderSidebarContainerRef != null ? folderSidebarContainerRef : floatingPanelOverlay;
        if (anchor == null) return;
        showSimpleMenu(anchor, "إضافة اختصار لوحة للعمود", labels.toArray(new String[0]), actions.toArray(new Runnable[0]));
    }

    private void attachDrag(final View cell, final Object model) {
        cell.setTag(model);
        final float[] down = new float[2];
        final boolean[] active = {false}, moved = {false};
        final int slop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        final float d = realDm().density;
        cell.setOnTouchListener((v, ev) -> {
            int a = ev.getActionMasked();
            if (a == android.view.MotionEvent.ACTION_DOWN) { down[0] = ev.getRawX(); down[1] = ev.getRawY(); return false; }
            if (!active[0]) return false;
            if (a == android.view.MotionEvent.ACTION_MOVE) {
                float dx = ev.getRawX() - down[0], dy = ev.getRawY() - down[1];
                if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved[0] = true;
                v.setTranslationX(dx); v.setTranslationY(dy);
                return true;
            }
            if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL) {
                active[0] = false;
                if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                v.animate().translationX(0).translationY(0).scaleX(1f).scaleY(1f).alpha(1f).setDuration(140).start();
                v.setTranslationZ(0);
                if (a == android.view.MotionEvent.ACTION_UP) handleDrop(v, model, ev.getRawX(), ev.getRawY(), moved[0]);
                moved[0] = false;
                return true;
            }
            return false;
        });
        cell.setOnLongClickListener(v -> {
            active[0] = true; moved[0] = false;
            triggerHaptic(28);
            android.view.ViewParent p = v.getParent();
            for (int depth = 0; depth < 4 && p != null; depth++) {
                p.requestDisallowInterceptTouchEvent(true);
                if (p instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) p).setClipChildren(false);
                    ((android.view.ViewGroup) p).setClipToPadding(false);
                }
                p = p.getParent();
            }
            v.setTranslationZ(28 * d);
            v.animate().scaleX(1.12f).scaleY(1.12f).alpha(0.88f).setDuration(120).start();
            return true;
        });
    }

    private void handleDrop(View v, Object model, float rx, float ry, boolean moved) {
        if (!moved) {
            if (model instanceof AppEntry) showAppContextMenu((AppEntry) model, v);
            else if (model instanceof FolderItem) showFolderMenu((FolderItem) model, v);
            return;
        }
        FolderItem target = null;
        if (folderSidebarContainerRef != null) {
            for (int i = 0; i < folderSidebarContainerRef.getChildCount(); i++) {
                View c = folderSidebarContainerRef.getChildAt(i);
                if (c == v || !(c.getTag() instanceof FolderItem)) continue;
                int[] loc = new int[2];
                c.getLocationOnScreen(loc);
                if (rx >= loc[0] && rx <= loc[0] + c.getWidth() && ry >= loc[1] && ry <= loc[1] + c.getHeight()) {
                    target = (FolderItem) c.getTag();
                    break;
                }
            }
            if (target == null && model instanceof FolderItem) {
                int[] sbLoc = new int[2];
                folderSidebarContainerRef.getLocationOnScreen(sbLoc);
                float d = realDm().density;
                if (rx >= sbLoc[0] - 18 * d && rx <= sbLoc[0] + folderSidebarContainerRef.getWidth() + 18 * d) {
                    float bestDist = Float.MAX_VALUE;
                    for (int i = 0; i < folderSidebarContainerRef.getChildCount(); i++) {
                        View c = folderSidebarContainerRef.getChildAt(i);
                        if (c == v || !(c.getTag() instanceof FolderItem)) continue;
                        int[] loc = new int[2];
                        c.getLocationOnScreen(loc);
                        float centerY = loc[1] + (c.getHeight() / 2f);
                        float dist = Math.abs(ry - centerY);
                        if (dist < bestDist) {
                            bestDist = dist;
                            target = (FolderItem) c.getTag();
                        }
                    }
                }
            }
        }
        if (target == null && v.getParent() instanceof android.view.ViewGroup) {
            android.view.ViewGroup parentVg = (android.view.ViewGroup) v.getParent();
            for (int i = 0; i < parentVg.getChildCount(); i++) {
                View c = parentVg.getChildAt(i);
                if (c == v || !(c.getTag() instanceof FolderItem)) continue;
                int[] loc = new int[2];
                c.getLocationOnScreen(loc);
                if (rx >= loc[0] && rx <= loc[0] + c.getWidth() && ry >= loc[1] && ry <= loc[1] + c.getHeight()) {
                    target = (FolderItem) c.getTag();
                    break;
                }
            }
        }
        if (target == null) return;
        if (model instanceof AppEntry && target.masterTabIdx < 0 && target.kind.isEmpty()) {
            addAppToFolder(target, (AppEntry) model);
        } else if (model instanceof FolderItem) {
            FolderItem srcItem = (FolderItem) model;
            if (!srcItem.sidebarKey.isEmpty() && !target.sidebarKey.isEmpty() && !srcItem.sidebarKey.equals(target.sidebarKey)) {
                moveSidebarItem(srcItem.sidebarKey, target.sidebarKey);
            } else if (srcItem.jsonIdx >= 0 && target.jsonIdx >= 0) {
                moveFolderJson(srcItem.jsonIdx, target.jsonIdx);
            }
        }
    }

    private void removeSimpleMenu() {
        if (simpleMenuOverlay != null) {
            try { removeOverlayView(simpleMenuOverlay); } catch (Exception ignored) {}
            simpleMenuOverlay = null;
        }
    }

    private void showSimpleMenu(View anchor, String title, String[] labels, Runnable[] actions) {
        removeSimpleMenu();
        if (resolveActiveWindowManager() == null) return;
        final float d = realDm().density;
        final int screenW = realDm().widthPixels, screenH = realDm().heightPixels;
        final android.widget.FrameLayout ov = new android.widget.FrameLayout(this);
        ov.setOnClickListener(v -> removeSimpleMenu());
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding((int)(10*d), (int)(9*d), (int)(10*d), (int)(9*d));
        menu.setElevation(24 * d);
        if (Build.VERSION.SDK_INT >= 17) menu.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(250, 15, 23, 42)); bg.setCornerRadius(18 * d);
        bg.setStroke((int)(1.5f * d), Color.argb(220, 99, 102, 241));
        menu.setBackground(bg);
        menu.setOnClickListener(v -> {});
        TextView tt = new TextView(this);
        tt.setText(title); tt.setTextColor(Color.WHITE); tt.setTextSize(12f); tt.setTypeface(null, Typeface.BOLD);
        tt.setMaxLines(1); tt.setEllipsize(TextUtils.TruncateAt.END); tt.setPadding((int)(4*d), 0, (int)(4*d), (int)(6*d));
        menu.addView(tt);
        for (int i = 0; i < labels.length; i++) {
            final Runnable act = actions[i];
            TextView b = new TextView(this);
            b.setText(labels[i]); b.setTextColor(Color.WHITE); b.setTextSize(12.5f);
            b.setPadding((int)(8*d), (int)(9*d), (int)(8*d), (int)(9*d));
            b.setOnClickListener(v -> { triggerHaptic(18); removeSimpleMenu(); act.run(); });
            menu.addView(b, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        int menuW = (int)(205 * d);
        menu.measure(View.MeasureSpec.makeMeasureSpec(menuW, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST));
        int[] loc = new int[2]; anchor.getLocationOnScreen(loc);
        int px = Math.max((int)(10*d), Math.min(screenW - menuW - (int)(10*d), loc[0] + anchor.getWidth() / 2 - menuW / 2));
        int py = loc[1] - menu.getMeasuredHeight() - (int)(6*d);
        if (py < (int)(28*d)) py = Math.min(screenH - menu.getMeasuredHeight() - (int)(16*d), loc[1] + anchor.getHeight() + (int)(6*d));
        android.widget.FrameLayout.LayoutParams mp = new android.widget.FrameLayout.LayoutParams(menuW, LinearLayout.LayoutParams.WRAP_CONTENT);
        mp.gravity = Gravity.TOP | Gravity.LEFT; mp.leftMargin = px; mp.topMargin = py;
        ov.addView(menu, mp);
        WindowManager.LayoutParams wm = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        menu.setScaleX(0.85f); menu.setScaleY(0.85f); menu.setAlpha(0f);
        simpleMenuOverlay = ov;
        addOverlayView(ov, wm);
        menu.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(150).start();
    }

    private void showFolderMenu(final FolderItem fo, View anchor) {
        final String firstKey = !curFolders.isEmpty() ? curFolders.get(0).sidebarKey : fo.sidebarKey;
        final String lastKey = !curFolders.isEmpty() ? curFolders.get(curFolders.size() - 1).sidebarKey : fo.sidebarKey;
        if (fo.masterTabIdx >= 0) {
            showSimpleMenu(anchor, fo.name,
                    new String[]{"🪟  فتح كنافذة عائمة", "⏫  نقل للأول", "⏬  نقل للآخر", "🗑️  إزالة الاختصار من العمود"},
                    new Runnable[]{
                            () -> showPanelPopup(fo, anchor),
                            () -> moveSidebarItem(fo.sidebarKey, firstKey),
                            () -> moveSidebarItem(fo.sidebarKey, lastKey),
                            () -> hidePanelShortcutFromSidebar(fo.id)
                    });
        } else {
            showSimpleMenu(anchor, fo.name,
                    new String[]{"⏫  نقل للأول", "⏬  نقل للآخر", "🗑️  حذف الفولدر"},
                    new Runnable[]{
                            () -> moveSidebarItem(fo.sidebarKey, firstKey),
                            () -> moveSidebarItem(fo.sidebarKey, lastKey),
                            () -> deleteFolderJson(fo.jsonIdx)
                    });
        }
    }

    private void closeFolderPopupAnimated() {
        final View c = folderPopupCard;
        if (c == null) { removeAppContextMenuImmediate(); return; }
        folderPopupCard = null;
        c.animate().scaleX(0.3f).scaleY(0.3f).alpha(0f).setDuration(150)
                .withEndAction(this::removeAppContextMenuImmediate).start();
    }

    private void showPanelPopup(final FolderItem fo, View anchor) {
        removeAppContextMenuImmediate();
        if (resolveActiveWindowManager() == null || folderMasterTabsRef == null) return;
        SharedPreferences migPrefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
        try {
            JSONObject migCfg = new JSONObject(migPrefs.getString("config", "{}"));
            ensureV104ConfigMigrated(migPrefs, migCfg);
        } catch (Throwable ignored) {}
        final JSONObject targetTab = folderMasterTabsRef.optJSONObject(fo.masterTabIdx);
        if (targetTab == null) return;
        popupSearchQuery = "";

        final float d = realDm().density;
        final DisplayMetrics dm = realDm();
        int[] cl = {(int)(dm.widthPixels * 0.04f), (int)(dm.heightPixels * 0.2f)};
        int cw = folderSpec != null ? folderSpec.cardWidth : (int)(dm.widthPixels * 0.84f);
        int ch = (int)(dm.heightPixels * 0.54f);
        View cardV = anchor;
        while (cardV.getParent() instanceof View && cardV.getParent() != floatingPanelOverlay) cardV = (View) cardV.getParent();
        if (cardV.getParent() == floatingPanelOverlay && cardV.getWidth() > 0) {
            cardV.getLocationOnScreen(cl);
            cw = cardV.getWidth();
            ch = cardV.getHeight();
        }
        int[] al = new int[2];
        anchor.getLocationOnScreen(al);

        final ActiveHandleSlot[] edgeSlotHolder = new ActiveHandleSlot[1];
        final WindowManager.LayoutParams[] popupWmRef = new WindowManager.LayoutParams[1];
        final android.widget.FrameLayout overlay = new android.widget.FrameLayout(this) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (forwardEdgeOverlayTouch(ev, edgeSlotHolder)) return true;
                return super.dispatchTouchEvent(ev);
            }
            @Override
            public boolean dispatchKeyEvent(android.view.KeyEvent event) {
                if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
                        if (overlayImeActive) {
                            hideAllOverlayIme();
                        } else {
                            closeFolderPopupAnimated();
                        }
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        overlay.setBackgroundColor(Color.TRANSPARENT);
        overlay.setOnClickListener(v -> {
            hideAllOverlayIme();
            closeFolderPopupAnimated();
        });

        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(folderSpec != null ? folderSpec.cardPadH : (int)(8*d), (int)(8*d), folderSpec != null ? folderSpec.cardPadH : (int)(8*d), (int)(8*d));
        card.setElevation(28 * d);
        if (Build.VERSION.SDK_INT >= 17) card.setLayoutDirection(folderDrawerDirMode);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(252, 11, 16, 29));
        bg.setCornerRadius(22 * d);
        bg.setStroke((int)(1.8f * d), fo.color);
        card.setBackground(bg);
        card.setOnClickListener(v -> {});

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding((int)(6*d), (int)(2*d), (int)(2*d), (int)(6*d));

        TextView title = new TextView(this);
        title.setText(fo.name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(13.5f);
        title.setTypeface(null, Typeface.BOLD);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (folderSwitchToTabRunnable != null) {
            TextView jumpBtn = new TextView(this);
            jumpBtn.setText("↗️");
            jumpBtn.setTextColor(Color.rgb(148, 163, 184));
            jumpBtn.setTextSize(13f);
            jumpBtn.setPadding((int)(8*d), (int)(4*d), (int)(8*d), (int)(4*d));
            jumpBtn.setOnClickListener(v -> {
                triggerHaptic(16);
                folderSwitchTargetMasterIdx = fo.masterTabIdx;
                closeFolderPopupAnimated();
                folderSwitchToTabRunnable.run();
            });
            head.addView(jumpBtn);
        }

        TextView x = new TextView(this);
        x.setText("✕");
        x.setTextColor(Color.WHITE);
        x.setTextSize(15f);
        x.setGravity(Gravity.CENTER);
        x.setPadding((int)(10*d), (int)(4*d), (int)(10*d), (int)(4*d));
        x.setOnClickListener(v -> closeFolderPopupAnimated());
        head.addView(x);
        card.addView(head);

        int iconCfg = folderSpec != null ? folderSpec.iconSizeCfg : 2;
        final DrawerLayoutSpec sp = new DrawerLayoutSpec(iconCfg, d, dm.widthPixels);
        if (folderSpec != null) sp.applyCustomWidth(cw);
        sp.setTabLayout(targetTab.optInt("iconScale", 100), targetTab.optInt("textScale", 100), targetTab.optInt("cols", 0));

        final String pType = targetTab.optString("type", "custom");
        final String pCat = targetTab.optString("cat", "");
        final boolean isListMode = "list".equals(targetTab.optString("layout", "grid"));
        final int pColor = fo.color;
        final int pR = Color.red(pColor), pG = Color.green(pColor), pB = Color.blue(pColor);

        final android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);

        final LinearLayout bodyCol = new LinearLayout(this);
        bodyCol.setOrientation(LinearLayout.VERTICAL);
        final int finalPopupCh = ch;
        final Runnable[] rebuildPopupBody = new Runnable[1];

        if (!"snippets".equals(pType) && !"widget".equals(pType)) {
            LinearLayout pSearchRow = new LinearLayout(this);
            pSearchRow.setOrientation(LinearLayout.HORIZONTAL);
            pSearchRow.setGravity(Gravity.CENTER_VERTICAL);
            String sHint = "contacts".equals(pType) ? "🔎 بحث بالاسم أو الرقم…" : "🔎 بحث في اللوحة…";
            final EditText pSearchIn = clipInput(sHint, false, false, d);
            final TextView pClearBtn = new TextView(this);
            pClearBtn.setText("✖");
            pClearBtn.setTextColor(Color.rgb(248, 113, 113));
            pClearBtn.setTextSize(13.5f);
            pClearBtn.setPadding((int)(7 * d), (int)(5 * d), (int)(7 * d), (int)(5 * d));
            pClearBtn.setVisibility(View.GONE);
            pClearBtn.setOnClickListener(v -> {
                pSearchIn.setText("");
                popupSearchQuery = "";
            });
            pSearchIn.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence cs, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence cs, int a, int b, int c) {}
                @Override public void afterTextChanged(Editable ed) {
                    popupSearchQuery = ed.toString().trim();
                    pClearBtn.setVisibility(popupSearchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    if (rebuildPopupBody[0] != null) rebuildPopupBody[0].run();
                }
            });
            pSearchRow.addView(pSearchIn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            pSearchRow.addView(pClearBtn);
            LinearLayout.LayoutParams kbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            kbLp.setMargins((int)(4 * d), 0, (int)(4 * d), 0);
            pSearchRow.addView(buildHideKeyboardPill(d, pSearchIn), kbLp);
            LinearLayout.LayoutParams psLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            psLp.setMargins(0, 0, 0, (int)(6 * d));
            card.addView(pSearchRow, psLp);
        }

        rebuildPopupBody[0] = () -> {
            bodyCol.removeAllViews();
            final String qLow = popupSearchQuery == null ? "" : popupSearchQuery.trim().toLowerCase();
            int cols = isListMode ? 1 : Math.max(1, sp.cols);
            GridLayout g = new GridLayout(this);
            g.setColumnCount(cols);
            if (Build.VERSION.SDK_INT >= 17) g.setLayoutDirection(folderDrawerDirMode);

            if ("snippets".equals(pType)) {
                captureClipOnOpen();
                bodyCol.addView(buildClipPanel(d, pColor));
                return;
            }
            if ("widget".equals(pType)) {
                lastWidgetViewportH = Math.max((int)(160*d), finalPopupCh - (int)(60*d));
                renderWidgets(g, d, sp, fo.masterTabIdx, pColor);
                bodyCol.addView(g);
                return;
            }
            if ("toggles".equals(pType)) {
                boolean miniOn = false;
                try {
                    JSONObject cNow = new JSONObject(getSharedPreferences("OneHandPrefs", MODE_PRIVATE).getString("config", "{}"));
                    miniOn = cNow.optBoolean("pinnedQuickBar", false);
                } catch (Throwable ignored) {}
                View slidersCard = buildQuickSlidersCard(d, pColor, miniOn, () -> {
                    try {
                        SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
                        JSONObject latestCfg = new JSONObject(prefs.getString("config", "{}"));
                        boolean nextMini = !latestCfg.optBoolean("pinnedQuickBar", false);
                        latestCfg.put("pinnedQuickBar", nextMini);
                        String upd = latestCfg.toString();
                        lastBuiltCfg = upd;
                        prefs.edit().putString("config", upd).apply();
                        Toast.makeText(EdgeOverlayService.this, nextMini ? "📌 تم تثبيت أهم 4 أزرار أعلى كل القوائم" : "تم إلغاء تثبيت الشريط المصغّر", Toast.LENGTH_SHORT).show();
                        if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                        rebuildPopupBody[0].run();
                    } catch (Throwable ignored) {}
                });
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                slp.setMargins(0, 0, 0, (int)(5 * d));
                bodyCol.addView(slidersCard, slp);

                LinearLayout tFilterBar = new LinearLayout(this);
                tFilterBar.setOrientation(LinearLayout.HORIZONTAL);
                if (Build.VERSION.SDK_INT >= 17) tFilterBar.setLayoutDirection(folderDrawerDirMode);
                String[] tfLabels = {"الكل", "مُفعّل الآن", "الشبكات", "النظام"};
                LinearLayout.LayoutParams tflp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                tflp.setMargins((int)(2 * d), 0, (int)(2 * d), 0);
                for (int tfi = 0; tfi < tfLabels.length; tfi++) {
                    final int fMode = tfi;
                    boolean isSel = (togglesFilter == fMode);
                    TextView chip = new TextView(this);
                    chip.setText(tfLabels[tfi]);
                    chip.setTextColor(isSel ? Color.WHITE : Color.rgb(203, 213, 225));
                    chip.setTextSize(10f);
                    chip.setTypeface(null, Typeface.BOLD);
                    chip.setGravity(Gravity.CENTER);
                    chip.setPadding((int)(4 * d), (int)(5 * d), (int)(4 * d), (int)(5 * d));
                    GradientDrawable cBg = new GradientDrawable();
                    cBg.setColor(isSel ? Color.argb(215, pR, pG, pB) : Color.argb(145, 30, 41, 59));
                    cBg.setCornerRadius(9 * d);
                    cBg.setStroke((int)(1 * d), isSel ? Color.WHITE : Color.argb(65, pR, pG, pB));
                    chip.setBackground(cBg);
                    chip.setOnClickListener(v -> {
                        if (togglesFilter != fMode) {
                            togglesFilter = fMode;
                            triggerHaptic(12);
                            rebuildPopupBody[0].run();
                        }
                    });
                    tFilterBar.addView(chip, tflp);
                }
                LinearLayout.LayoutParams fblp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                fblp.setMargins(0, 0, 0, (int)(6 * d));
                bodyCol.addView(tFilterBar, fblp);

                List<DrawerTileItem> tList = new ArrayList<>();
                JSONArray customTogglesArr = targetTab.optJSONArray("toggles");
                java.util.HashSet<String> seenT = new java.util.HashSet<>();
                if (customTogglesArr != null && customTogglesArr.length() > 0) {
                    for (int k = 0; k < customTogglesArr.length(); k++) {
                        String code = customTogglesArr.optString(k, "");
                        DrawerTileItem ti = buildSingleToggleTile(code);
                        if (ti != null && seenT.add(code)) tList.add(ti);
                    }
                    for (String pri : V104_PRIORITY_TOGGLES) {
                        if (seenT.add(pri)) {
                            DrawerTileItem pTi = buildSingleToggleTile(pri);
                            if (pTi != null) tList.add(Math.min(4, tList.size()), pTi);
                        }
                    }
                }
                if (tList.isEmpty()) addToggleTiles(tList);
                for (final DrawerTileItem ti : tList) {
                    if (!matchesTogglesFilter(ti, togglesFilter)) continue;
                    if (!qLow.isEmpty() && !matchesTileQuery(ti, qLow)) continue;
                    View tc = isListMode ? buildCustomTileListRow(ti, d, sp, pColor, folderDrawerOpenLeft) : buildCustomTileCell(ti, d, sp, pColor);
                    tc.setOnClickListener(v -> {
                        triggerHaptic(20);
                        executeCustomTileAction(ti);
                        if (folderPopupCard != null) mainHandler.postDelayed(() -> { if (folderPopupCard != null) rebuildPopupBody[0].run(); }, 130L);
                    });
                    g.addView(tc);
                }
                bodyCol.addView(g);
                return;
            }

            if ("contacts".equals(pType) && !hasReadContactsPerm()) {
                TextView permBanner = clipBtn("📇 تفعيل إذن جهات الاتصال للبحث في كل أرقام الهاتف", Color.rgb(245, 158, 11), d, v -> requestContactsPermViaMain());
                LinearLayout.LayoutParams pblp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                pblp.setMargins(0, 0, 0, (int)(6 * d));
                bodyCol.addView(permBanner, pblp);
            }

            List<DrawerTileItem> pTiles = new ArrayList<>();
            java.util.HashSet<String> savedPhoneKeys = new java.util.HashSet<>();
            if ("contacts".equals(pType) || "mixed".equals(pType)) {
                JSONArray cArr = targetTab.optJSONArray("contacts");
                if (cArr != null) for (int k = 0; k < cArr.length(); k++) {
                    JSONObject co = cArr.optJSONObject(k); if (co == null) continue;
                    String cName = co.optString("name", "").trim(), cPhone = co.optString("phone", "").trim();
                    if (cPhone.isEmpty()) continue; if (cName.isEmpty()) cName = cPhone;
                    String dg = normalizeSearchDigits(cPhone);
                    savedPhoneKeys.add(dg.length() >= 7 ? dg.substring(dg.length() - 7) : cPhone);
                    pTiles.add(new DrawerTileItem("contacts", cName, cPhone, cPhone, extractInitials(cName), pickDeterministicTileColor(cName + cPhone, pColor), k));
                }
                if (!qLow.isEmpty() && ("contacts".equals(pType) || "mixed".equals(pType))) {
                    pTiles.addAll(queryDeviceContactsByFilter(popupSearchQuery, pColor, savedPhoneKeys));
                }
            }
            if ("bookmarks".equals(pType) || "mixed".equals(pType)) {
                JSONArray bArr = targetTab.optJSONArray("bookmarks");
                if (bArr != null) for (int k = 0; k < bArr.length(); k++) {
                    JSONObject bo = bArr.optJSONObject(k); if (bo == null) continue;
                    String bName = bo.optString("name", "").trim(), bUrl = bo.optString("url", "").trim(), bEmoji = bo.optString("emoji", "🌐").trim();
                    if (bUrl.isEmpty()) continue; if (bName.isEmpty()) bName = bUrl; if (bEmoji.isEmpty()) bEmoji = "🌐";
                    pTiles.add(new DrawerTileItem("bookmarks", bName, bUrl, bUrl, bEmoji, pickDeterministicTileColor(bName + bUrl, pColor), k));
                }
            }
            if ("mixed".equals(pType)) {
                JSONArray mxT = targetTab.optJSONArray("toggles");
                if (mxT != null) for (int k = 0; k < mxT.length(); k++) {
                    DrawerTileItem tt = buildSingleToggleTile(mxT.optString(k, ""));
                    if (tt != null) pTiles.add(tt);
                }
                JSONArray mxS = targetTab.optJSONArray("snippets");
                if (mxS != null) for (int k = 0; k < mxS.length(); k++) {
                    JSONObject so = mxS.optJSONObject(k); if (so == null) continue;
                    String sTitle = so.optString("title", "").trim(), sText = so.optString("text", "").trim();
                    if (sText.isEmpty()) continue;
                    if (sTitle.isEmpty()) sTitle = sText.length() > 18 ? sText.substring(0, 18) + "…" : sText;
                    pTiles.add(new DrawerTileItem("snippets", sTitle, sText, sText, "📝", pickDeterministicTileColor(sTitle, pColor), k));
                }
            }
            int shownTiles = 0;
            for (final DrawerTileItem ti : pTiles) {
                if (!qLow.isEmpty() && !matchesTileQuery(ti, qLow)) continue;
                shownTiles++;
                View tc = isListMode ? buildCustomTileListRow(ti, d, sp, pColor, folderDrawerOpenLeft) : buildCustomTileCell(ti, d, sp, pColor);
                tc.setOnClickListener(v -> {
                    triggerHaptic(20);
                    executeCustomTileAction(ti);
                    if ("toggles".equals(ti.kind) && folderPopupCard != null) {
                        mainHandler.postDelayed(() -> { if (folderPopupCard != null) rebuildPopupBody[0].run(); }, 130L);
                    }
                });
                g.addView(tc);
            }

            PackageManager pm = getPackageManager();
            List<AppEntry> pApps = new ArrayList<>();
            if ("fav".equals(pType)) {
                for (ShortcutItem item : loadFavoriteApps()) {
                    Drawable icon = resolveAppIconForKey(item.value);
                    pApps.add(new AppEntry(item.name, item.value, icon));
                }
            } else if ("custom".equals(pType) || "mixed".equals(pType)) {
                JSONArray customArr = targetTab.optJSONArray("apps");
                if (customArr != null) for (int k = 0; k < customArr.length(); k++) {
                    Object entry = customArr.opt(k);
                    String pkg = "", label = "";
                    if (entry instanceof JSONObject) { pkg = ((JSONObject) entry).optString("pkg", ""); label = ((JSONObject) entry).optString("name", ""); }
                    else if (entry instanceof String) { pkg = (String) entry; }
                    if (pkg.isEmpty()) continue;
                    Drawable icon = resolveAppIconForKey(pkg);
                    label = resolveAppLabelForKey(pkg, label);
                    pApps.add(new AppEntry(label, pkg, icon));
                }
            } else if ("cat".equals(pType)) {
                List<AppEntry> sourceApps = cachedAllApps;
                if (sourceApps == null || sourceApps.isEmpty()) sourceApps = queryInstalledAppsNow();
                for (AppEntry app : sourceApps) {
                    try {
                        android.content.pm.ApplicationInfo info = pm.getApplicationInfo(parsePkgBase(app.pkg), 0);
                        boolean match = false;
                        boolean isGame = (info.category == android.content.pm.ApplicationInfo.CATEGORY_GAME || (info.flags & android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0);
                        boolean isSocial = (info.category == android.content.pm.ApplicationInfo.CATEGORY_SOCIAL);
                        boolean isMedia = (info.category == android.content.pm.ApplicationInfo.CATEGORY_AUDIO || info.category == android.content.pm.ApplicationInfo.CATEGORY_VIDEO);
                        boolean isTool = (info.category == android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY || info.category == android.content.pm.ApplicationInfo.CATEGORY_MAPS);
                        if ("tool".equals(pCat) && isTool) match = true;
                        else if ("game".equals(pCat) && isGame) match = true;
                        else if ("social".equals(pCat) && isSocial) match = true;
                        else if ("media".equals(pCat) && isMedia) match = true;
                        else if ("other".equals(pCat) && !isGame && !isSocial && !isMedia && !isTool) match = true;
                        if (match) pApps.add(app);
                    } catch (Exception ignored) {}
                }
            }
            int shownApps = 0;
            for (final AppEntry app : pApps) {
                if (!qLow.isEmpty() && !app.label.toLowerCase().contains(qLow)) continue;
                shownApps++;
                View c = isListMode ? buildAppListRow(app, d, sp, pColor, folderDrawerOpenLeft) : buildAppCell(app, d, sp);
                c.setOnTouchListener(null);
                c.setTag(null);
                c.setOnClickListener(v -> {
                    triggerHaptic(20);
                    removeAppContextMenuImmediate();
                    if (!isPanelPinned) closeFloatingQuickPanel();
                    launchPackage(app.pkg);
                });
                c.setOnLongClickListener(v -> {
                    triggerHaptic(28);
                    showAppContextMenu(app, v);
                    return true;
                });
                g.addView(c);
            }
            if (shownTiles == 0 && shownApps == 0) {
                TextView em = new TextView(this);
                em.setText(!qLow.isEmpty() ? "لا توجد نتائج مطابقة للبحث"
                        : ("contacts".equals(pType) ? "اكتب الاسم أو الرقم في مربع البحث أعلاه للاتصال الفوري\nأو أضف مفضلة من الإعدادات" : "اللوحة فاضية حالياً — أضف عناصر من إعدادات اللوحة"));
                em.setTextColor(Color.GRAY);
                em.setTextSize(11.5f);
                em.setGravity(Gravity.CENTER);
                em.setPadding(0, (int)(26 * d), 0, (int)(26 * d));
                bodyCol.addView(em);
            } else {
                bodyCol.addView(g);
            }
        };
        activePopupRefresh = rebuildPopupBody[0];
        rebuildPopupBody[0].run();

        sv.addView(bodyCol);
        card.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        android.widget.FrameLayout.LayoutParams cp = new android.widget.FrameLayout.LayoutParams(cw, finalPopupCh);
        cp.gravity = Gravity.TOP | Gravity.LEFT;
        cp.leftMargin = cl[0];
        cp.topMargin = cl[1];
        overlay.addView(card, cp);

        int popupFlags = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (keepScreenOnActive) popupFlags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        WindowManager.LayoutParams wm = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                popupFlags,
                PixelFormat.TRANSLUCENT);
        wm.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
        popupWmRef[0] = wm;
        popupImeEnabler = () -> {
            try {
                WindowManager.LayoutParams lp = popupWmRef[0];
                if (lp == null || appContextMenuOverlay != overlay) return;
                overlayImeActive = true;
                int want = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (keepScreenOnActive) want |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                lp.flags = want;
                lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
                updateOverlayView(overlay, lp);
                cp.topMargin = Math.max((int)(26 * d), Math.min(cl[1], (int)(dm.heightPixels * 0.06f)));
                cp.height = Math.min(finalPopupCh, (int)(dm.heightPixels * 0.46f));
                card.setLayoutParams(cp);
            } catch (Throwable ignored) {}
        };
        popupImeDisabler = () -> {
            try {
                WindowManager.LayoutParams lp = popupWmRef[0];
                if (lp == null || appContextMenuOverlay != overlay) return;
                overlayImeActive = false;
                int want = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (keepScreenOnActive) want |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                lp.flags = want;
                lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
                updateOverlayView(overlay, lp);
                cp.topMargin = cl[1];
                cp.height = finalPopupCh;
                card.setLayoutParams(cp);
            } catch (Throwable ignored) {}
        };
        card.setPivotX(al[0] + anchor.getWidth() / 2f - cl[0]);
        card.setPivotY(al[1] + anchor.getHeight() / 2f - cl[1]);
        card.setScaleX(0.25f); card.setScaleY(0.25f); card.setAlpha(0f);
        appContextMenuOverlay = overlay;
        folderPopupCard = card;
        addOverlayView(appContextMenuOverlay, wm);
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(280)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
    }

    private void showFolderPopup(final FolderItem fo, View anchor) {
        if (fo.masterTabIdx >= 0) {
            showPanelPopup(fo, anchor);
            return;
        }
        removeAppContextMenuImmediate();
        if (resolveActiveWindowManager() == null) return;
        final float d = realDm().density;
        final DisplayMetrics dm = realDm();
        int[] cl = {(int)(dm.widthPixels * 0.04f), (int)(dm.heightPixels * 0.2f)};
        int cw = folderSpec != null ? folderSpec.cardWidth : (int)(dm.widthPixels * 0.84f), ch = (int)(dm.heightPixels * 0.5f);
        View cardV = anchor;
        while (cardV.getParent() instanceof View && cardV.getParent() != floatingPanelOverlay) cardV = (View) cardV.getParent();
        if (cardV.getParent() == floatingPanelOverlay && cardV.getWidth() > 0) {
            cardV.getLocationOnScreen(cl); cw = cardV.getWidth(); ch = cardV.getHeight();
        }
        int[] al = new int[2]; anchor.getLocationOnScreen(al);

        popupSearchQuery = "";
        final int finalFolderCh = ch;
        final ActiveHandleSlot[] fEdgeSlotHolder = new ActiveHandleSlot[1];
        final WindowManager.LayoutParams[] fWmRef = new WindowManager.LayoutParams[1];
        final android.widget.FrameLayout overlay = new android.widget.FrameLayout(this) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (forwardEdgeOverlayTouch(ev, fEdgeSlotHolder)) return true;
                return super.dispatchTouchEvent(ev);
            }
            @Override
            public boolean dispatchKeyEvent(android.view.KeyEvent event) {
                if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
                        if (overlayImeActive) hideAllOverlayIme();
                        else closeFolderPopupAnimated();
                    }
                    return true;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        overlay.setBackgroundColor(Color.TRANSPARENT);
        overlay.setOnClickListener(v -> {
            hideAllOverlayIme();
            closeFolderPopupAnimated();
        });

        final LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(folderSpec != null ? folderSpec.cardPadH : (int)(8*d), (int)(8*d), folderSpec != null ? folderSpec.cardPadH : (int)(8*d), (int)(8*d));
        card.setElevation(28 * d);
        if (Build.VERSION.SDK_INT >= 17) card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(250, 11, 16, 29)); bg.setCornerRadius(22 * d);
        bg.setStroke((int)(1.6f * d), fo.color);
        card.setBackground(bg);
        card.setOnClickListener(v -> {});

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL); head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding((int)(6*d), (int)(2*d), (int)(2*d), (int)(6*d));
        TextView title = new TextView(this);
        title.setText((fo.emoji.isEmpty() ? "📁" : fo.emoji) + "  " + fo.name);
        title.setTextColor(Color.WHITE); title.setTextSize(13.5f); title.setTypeface(null, Typeface.BOLD);
        title.setMaxLines(1); title.setEllipsize(TextUtils.TruncateAt.END);
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView x = new TextView(this);
        x.setText("✕"); x.setTextColor(Color.WHITE); x.setTextSize(15f); x.setGravity(Gravity.CENTER);
        x.setPadding((int)(10*d), (int)(4*d), (int)(10*d), (int)(4*d));
        x.setOnClickListener(v -> {
            hideAllOverlayIme();
            closeFolderPopupAnimated();
        });
        head.addView(x);
        card.addView(head);

        final DrawerLayoutSpec sp = folderSpec;
        final boolean isWidget = "widget".equals(fo.kind);
        final Runnable[] rebuildFolderBody = new Runnable[1];

        if (!"snippets".equals(fo.kind) && !isWidget) {
            LinearLayout fSearchRow = new LinearLayout(this);
            fSearchRow.setOrientation(LinearLayout.HORIZONTAL);
            fSearchRow.setGravity(Gravity.CENTER_VERTICAL);
            final EditText fSearchIn = clipInput("contacts".equals(fo.kind) ? "🔎 بحث بالاسم أو الرقم…" : "🔎 بحث…", false, false, d);
            final TextView fClearBtn = new TextView(this);
            fClearBtn.setText("✖"); fClearBtn.setTextColor(Color.rgb(248, 113, 113)); fClearBtn.setTextSize(13.5f);
            fClearBtn.setPadding((int)(7*d), (int)(5*d), (int)(7*d), (int)(5*d));
            fClearBtn.setVisibility(View.GONE);
            fClearBtn.setOnClickListener(v -> { fSearchIn.setText(""); popupSearchQuery = ""; });
            fSearchIn.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence cs, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence cs, int a, int b, int c) {}
                @Override public void afterTextChanged(Editable ed) {
                    popupSearchQuery = ed.toString().trim();
                    fClearBtn.setVisibility(popupSearchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    if (rebuildFolderBody[0] != null) rebuildFolderBody[0].run();
                }
            });
            fSearchRow.addView(fSearchIn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            fSearchRow.addView(fClearBtn);
            LinearLayout.LayoutParams kbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            kbLp.setMargins((int)(4*d), 0, (int)(4*d), 0);
            fSearchRow.addView(buildHideKeyboardPill(d, fSearchIn), kbLp);
            LinearLayout.LayoutParams fsLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            fsLp.setMargins(0, 0, 0, (int)(6*d));
            card.addView(fSearchRow, fsLp);
        }

        final android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final LinearLayout bodyCol = new LinearLayout(this);
        bodyCol.setOrientation(LinearLayout.VERTICAL);

        rebuildFolderBody[0] = () -> {
            bodyCol.removeAllViews();
            if ("snippets".equals(fo.kind)) {
                captureClipOnOpen();
                bodyCol.addView(buildClipPanel(d, fo.color));
                return;
            }
            String qLow = popupSearchQuery == null ? "" : popupSearchQuery.trim().toLowerCase();
            int cols = sp != null ? Math.max(1, sp.cols) : 5;
            GridLayout g = new GridLayout(this);
            g.setColumnCount(cols);
            if (isWidget) {
                if (fo.widgetMasterIdx >= 0 && sp != null) {
                    lastWidgetViewportH = Math.max((int)(160*d), finalFolderCh - (int)(60*d));
                    renderWidgets(g, d, sp, fo.widgetMasterIdx, fo.color);
                }
                bodyCol.addView(g);
                return;
            }
            if ("toggles".equals(fo.kind)) {
                boolean miniOn = false;
                try {
                    JSONObject cNow = new JSONObject(getSharedPreferences("OneHandPrefs", MODE_PRIVATE).getString("config", "{}"));
                    miniOn = cNow.optBoolean("pinnedQuickBar", false);
                } catch (Throwable ignored) {}
                View slidersCard = buildQuickSlidersCard(d, fo.color, miniOn, () -> {
                    try {
                        SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
                        JSONObject latestCfg = new JSONObject(prefs.getString("config", "{}"));
                        boolean nextMini = !latestCfg.optBoolean("pinnedQuickBar", false);
                        latestCfg.put("pinnedQuickBar", nextMini);
                        String upd = latestCfg.toString();
                        lastBuiltCfg = upd;
                        prefs.edit().putString("config", upd).apply();
                        if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                        rebuildFolderBody[0].run();
                    } catch (Throwable ignored) {}
                });
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                slp.setMargins(0, 0, 0, (int)(6 * d));
                bodyCol.addView(slidersCard, slp);
                List<DrawerTileItem> freshToggles = new ArrayList<>();
                addToggleTiles(freshToggles);
                if (sp != null) {
                    for (final DrawerTileItem ti : freshToggles) {
                        if (!qLow.isEmpty() && !matchesTileQuery(ti, qLow)) continue;
                        View tc = buildCustomTileCell(ti, d, sp, fo.color);
                        tc.setOnClickListener(v -> {
                            triggerHaptic(20);
                            executeCustomTileAction(ti);
                            if (folderPopupCard != null) mainHandler.postDelayed(() -> { if (folderPopupCard != null) rebuildFolderBody[0].run(); }, 130L);
                        });
                        g.addView(tc);
                    }
                }
                bodyCol.addView(g);
                return;
            }
            List<DrawerTileItem> tileSource = new ArrayList<>(fo.tiles);
            if ("contacts".equals(fo.kind) && !qLow.isEmpty()) {
                java.util.HashSet<String> seenP = new java.util.HashSet<>();
                for (DrawerTileItem ex : tileSource) {
                    String dg = normalizeSearchDigits(ex.value);
                    seenP.add(dg.length() >= 7 ? dg.substring(dg.length() - 7) : ex.value);
                }
                tileSource.addAll(queryDeviceContactsByFilter(popupSearchQuery, fo.color, seenP));
            }
            int countShown = 0;
            if (!tileSource.isEmpty() && sp != null) {
                for (final DrawerTileItem ti : tileSource) {
                    if (!qLow.isEmpty() && !matchesTileQuery(ti, qLow)) continue;
                    countShown++;
                    View tc = buildCustomTileCell(ti, d, sp, fo.color);
                    tc.setOnClickListener(v -> { triggerHaptic(20); executeCustomTileAction(ti); });
                    g.addView(tc);
                }
            }
            for (final AppEntry app : fo.apps) {
                if (!qLow.isEmpty() && !app.label.toLowerCase().contains(qLow)) continue;
                View c = sp != null ? buildAppCell(app, d, sp) : new View(this);
                if (sp == null) continue;
                countShown++;
                c.setOnTouchListener(null);
                c.setTag(null);
                c.setOnClickListener(v -> {
                    triggerHaptic(20);
                    removeAppContextMenuImmediate();
                    if (!isPanelPinned) closeFloatingQuickPanel();
                    launchPackage(app.pkg);
                });
                c.setOnLongClickListener(v -> {
                    triggerHaptic(28);
                    showSimpleMenu(v, app.label,
                            new String[]{"🚀  فتح", "↩️  إخراج من الفولدر"},
                            new Runnable[]{ () -> { removeAppContextMenuImmediate(); if (!isPanelPinned) closeFloatingQuickPanel(); launchPackage(app.pkg); },
                                            () -> { removeAppFromFolder(fo, app); removeAppContextMenuImmediate(); } });
                    return true;
                });
                g.addView(c);
            }
            if (countShown == 0) {
                TextView em = new TextView(this);
                em.setText(!qLow.isEmpty() ? "لا توجد نتائج مطابقة" : "الفولدر فاضي — اسحب تطبيقات عليه أو ضيف من الإعدادات");
                em.setTextColor(Color.GRAY); em.setTextSize(11f); em.setGravity(Gravity.CENTER);
                em.setPadding(0, (int)(24*d), 0, (int)(24*d));
                bodyCol.addView(em);
            } else {
                bodyCol.addView(g);
            }
        };
        activePopupRefresh = rebuildFolderBody[0];
        rebuildFolderBody[0].run();
        sv.addView(bodyCol);
        card.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        android.widget.FrameLayout.LayoutParams cp = new android.widget.FrameLayout.LayoutParams(cw, finalFolderCh);
        cp.gravity = Gravity.TOP | Gravity.LEFT; cp.leftMargin = cl[0]; cp.topMargin = cl[1];
        overlay.addView(card, cp);

        int fFlags = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
        if (keepScreenOnActive) fFlags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        WindowManager.LayoutParams wm = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                fFlags,
                PixelFormat.TRANSLUCENT);
        wm.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
        fWmRef[0] = wm;
        popupImeEnabler = () -> {
            try {
                WindowManager.LayoutParams lp = fWmRef[0];
                if (lp == null || appContextMenuOverlay != overlay) return;
                overlayImeActive = true;
                int want = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (keepScreenOnActive) want |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                lp.flags = want;
                lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
                updateOverlayView(overlay, lp);
                cp.topMargin = Math.max((int)(26 * d), Math.min(cl[1], (int)(dm.heightPixels * 0.06f)));
                cp.height = Math.min(finalFolderCh, (int)(dm.heightPixels * 0.46f));
                card.setLayoutParams(cp);
            } catch (Throwable ignored) {}
        };
        popupImeDisabler = () -> {
            try {
                WindowManager.LayoutParams lp = fWmRef[0];
                if (lp == null || appContextMenuOverlay != overlay) return;
                overlayImeActive = false;
                int want = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (keepScreenOnActive) want |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                lp.flags = want;
                lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
                updateOverlayView(overlay, lp);
                cp.topMargin = cl[1];
                cp.height = finalFolderCh;
                card.setLayoutParams(cp);
            } catch (Throwable ignored) {}
        };
        card.setPivotX(al[0] + anchor.getWidth() / 2f - cl[0]);
        card.setPivotY(al[1] + anchor.getHeight() / 2f - cl[1]);
        card.setScaleX(0.25f); card.setScaleY(0.25f); card.setAlpha(0f);
        appContextMenuOverlay = overlay;
        folderPopupCard = card;
        addOverlayView(appContextMenuOverlay, wm);
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(280)
                .setInterpolator(new android.view.animation.OvershootInterpolator(0.9f)).start();
    }

    private int pickDeterministicTileColor(String seed, int fallback) {
        if (seed == null || seed.isEmpty()) return fallback;
        int[] palette = new int[]{
            Color.rgb(16, 185, 129),
            Color.rgb(59, 130, 246),
            Color.rgb(245, 158, 11),
            Color.rgb(139, 92, 246),
            Color.rgb(236, 72, 153),
            Color.rgb(6, 182, 212),
            Color.rgb(249, 115, 22),
            Color.rgb(99, 102, 241)
        };
        int h = Math.abs(seed.hashCode());
        return palette[h % palette.length];
    }

    private String extractInitials(String name) {
        if (name == null) return "؟";
        String trimmed = name.trim();
        if (trimmed.isEmpty()) return "؟";
        String[] parts = trimmed.split("\\s+");
        if (parts.length >= 2) {
            int cp1 = parts[0].codePointAt(0);
            int cp2 = parts[1].codePointAt(0);
            return new String(Character.toChars(cp1)).toUpperCase() + new String(Character.toChars(cp2)).toUpperCase();
        }
        int cp = trimmed.codePointAt(0);
        return new String(Character.toChars(cp)).toUpperCase();
    }

    private void loadContactPhotoIntoAsync(final String phone, final ImageView iv) {
        if (phone == null || phone.trim().isEmpty() || iv == null) return;
        final String key = phone.trim();
        iv.setTag(key);
        android.graphics.Bitmap cached = contactPhotoCache.get(key);
        if (cached != null) {
            iv.setImageBitmap(cached);
            iv.setVisibility(View.VISIBLE);
            return;
        }
        bgExecutor.execute(() -> {
            android.graphics.Bitmap bmp = null;
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                        || checkSelfPermission(android.Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                    Uri lookupUri = Uri.withAppendedPath(
                            android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                            Uri.encode(key));
                    android.database.Cursor cur = null;
                    long contactId = -1L;
                    try {
                        cur = getContentResolver().query(
                                lookupUri,
                                new String[]{android.provider.ContactsContract.PhoneLookup._ID},
                                null, null, null);
                        if (cur != null && cur.moveToFirst()) {
                            contactId = cur.getLong(0);
                        }
                    } finally {
                        if (cur != null) try { cur.close(); } catch (Throwable ignored) {}
                    }
                    if (contactId > 0) {
                        Uri contactUri = android.content.ContentUris.withAppendedId(
                                android.provider.ContactsContract.Contacts.CONTENT_URI, contactId);
                        java.io.InputStream is = android.provider.ContactsContract.Contacts.openContactPhotoInputStream(
                                getContentResolver(), contactUri, true);
                        if (is != null) {
                            bmp = android.graphics.BitmapFactory.decodeStream(is);
                            try { is.close(); } catch (Throwable ignored) {}
                        }
                    }
                }
            } catch (Throwable ignored) {}
            if (bmp != null) {
                contactPhotoCache.put(key, bmp);
                final android.graphics.Bitmap finalBmp = bmp;
                mainHandler.post(() -> {
                    if (key.equals(iv.getTag())) {
                        iv.setImageBitmap(finalBmp);
                        iv.setVisibility(View.VISIBLE);
                    }
                });
            }
        });
    }

    private void dialOrCallContact(String rawPhone) {
        if (rawPhone == null || rawPhone.trim().isEmpty()) return;
        String cleanPhone = rawPhone.trim();
        Uri telUri = Uri.fromParts("tel", cleanPhone, null);
        boolean hasCallPerm = Build.VERSION.SDK_INT < Build.VERSION_CODES.M
                || checkSelfPermission(android.Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        if (!hasCallPerm) {
            try {
                Intent permIntent = new Intent(this, MainActivity.class);
                permIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                permIntent.putExtra("REQUEST_DIRECT_CALL_PHONE", cleanPhone);
                permIntent.putExtra("INTERNAL_CALL_TOKEN", PROCESS_CALL_TOKEN);
                startActivityReliably(permIntent);
                return;
            } catch (Throwable ignored) {}
        }
        try {
            Intent intent = new Intent(Intent.ACTION_CALL, telUri);
            startActivityReliably(intent);
        } catch (Throwable t) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    android.telecom.TelecomManager tm = (android.telecom.TelecomManager) getSystemService(Context.TELECOM_SERVICE);
                    if (tm != null) {
                        tm.placeCall(telUri, new android.os.Bundle());
                        return;
                    }
                }
            } catch (Throwable ignored) {}
            try {
                Intent fallback = new Intent(Intent.ACTION_DIAL, telUri);
                startActivityReliably(fallback);
            } catch (Throwable ignored) {}
        }
    }

    private void openWhatsAppForPhone(String rawPhone) {
        if (rawPhone == null || rawPhone.trim().isEmpty()) return;
        String digits = rawPhone.replaceAll("[^0-9]", "");
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
        } else if (digits.length() == 11 && digits.startsWith("01")) {
            digits = "2" + digits;
        }
        if (digits.isEmpty()) return;
        try {
            Intent wa = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + digits));
            startActivityReliably(wa);
        } catch (Throwable t) {
            Toast.makeText(this, "تعذر فتح واتساب", Toast.LENGTH_SHORT).show();
        }
    }


    /* ===================== Clipboard history (text + images, pin, auto-expire 30d) ===================== */
    private android.content.ClipboardManager.OnPrimaryClipChangedListener clipListener;
    private boolean clipCapturing = false;

    private boolean clipRecapturePending = false;
    private Runnable clipPanelRefresh = null;

    private void refreshClipPanelSoon() {
        final Runnable r = clipPanelRefresh;
        if (r != null) mainHandler.post(r);
    }

    private void onSystemClipChanged() {
        if (clipCapturing) { clipRecapturePending = true; return; }
        if (ClipStore.captureNow(this)) { refreshClipPanelSoon(); return; }
        captureViaFocusWindow();
    }

    /** Called when the clipboard tab opens: pick up anything copied while we were in the background. */
    private void captureClipOnOpen() {
        try {
            if (ClipStore.captureNow(this)) return;
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null && cm.hasPrimaryClip()) {
                long ts = 0;
                if (Build.VERSION.SDK_INT >= 26 && cm.getPrimaryClipDescription() != null) ts = cm.getPrimaryClipDescription().getTimestamp();
                if (ts == 0 || ts > ClipStore.lastSeenTs) captureViaFocusWindow();
            }
        } catch (Throwable ignored) {}
    }

    /** Android 10+ lets only the focused app read the clipboard: show a 1px focusable-but-invisible window for a split second and retry the read a few times. */
    private void captureViaFocusWindow() {
        if (windowManager == null || clipCapturing) return;
        clipCapturing = true;
        final View v = new View(this);
        final boolean[] done = {false};
        final Runnable finish = () -> {
            if (done[0]) return; done[0] = true;
            try { windowManager.removeView(v); } catch (Throwable ignored) {}
            mainHandler.postDelayed(() -> {
                clipCapturing = false;
                if (clipRecapturePending) { clipRecapturePending = false; onSystemClipChanged(); }
            }, 250);
        };
        final Runnable tryRead = new Runnable() {
            int n = 0;
            @Override public void run() {
                if (done[0]) return;
                boolean ok = false;
                try { ok = ClipStore.captureNow(EdgeOverlayService.this); } catch (Throwable ignored) {}
                if (ok) { finish.run(); refreshClipPanelSoon(); return; }
                if (++n >= 6) { finish.run(); return; }
                mainHandler.postDelayed(this, 130);
            }
        };
        try {
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(1, 1,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            windowManager.addView(v, lp);
            v.getViewTreeObserver().addOnWindowFocusChangeListener(has -> {
                if (has && !done[0]) { mainHandler.removeCallbacks(tryRead); mainHandler.postDelayed(tryRead, 60); }
            });
            mainHandler.postDelayed(tryRead, 320);   // fallback if the focus callback never fires
        } catch (Throwable t) { clipCapturing = false; }
    }

    private TextView clipBtn(String t, int col, float d, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(t); b.setTextColor(Color.WHITE); b.setTextSize(11f); b.setTypeface(null, Typeface.BOLD);
        b.setGravity(Gravity.CENTER); b.setPadding((int)(8*d), (int)(7*d), (int)(8*d), (int)(7*d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(70, Color.red(col), Color.green(col), Color.blue(col)));
        bg.setCornerRadius(10 * d); bg.setStroke((int)d, Color.argb(190, Color.red(col), Color.green(col), Color.blue(col)));
        b.setBackground(bg); b.setOnClickListener(l);
        return b;
    }

    private void pasteClip(ClipStore.Clip k) {
        ClipStore.toSystemClipboard(this, k);
        final boolean isImg = "image".equals(k.type);
        final String txt = isImg ? null : k.text;
        if (!isPanelPinned) closeFloatingQuickPanel();
        final int[] tries = {0};
        final Runnable attempt = new Runnable() {
            @Override public void run() {
                GestureAccessibilityService svc = GestureAccessibilityService.instance;
                int r = svc == null ? -1 : svc.pasteIntoFocused(txt);
                if (r == 1) {
                    if (isImg) Toast.makeText(EdgeOverlayService.this, "🖼 اتلصقت — لو التطبيق مقبلهاش اضغط لصق بإيدك", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (r != -1 && ++tries[0] < 7) { mainHandler.postDelayed(this, 170); return; }
                Toast.makeText(EdgeOverlayService.this, "📋 اتنسخ — الصقه بإيدك (مفيش خانة كتابة متحددة)", Toast.LENGTH_SHORT).show();
            }
        };
        mainHandler.postDelayed(attempt, isPanelPinned ? 140 : 340);
    }

    /** Set while a drawer window exists: makes the drawer window focusable for typing (keyboard) on demand. */
    private Runnable panelImeEnabler = null;

    private EditText clipInput(String hint, boolean multi, boolean secret, float d) {
        final EditText e = new EditText(this);
        e.setHint(hint); e.setHintTextColor(Color.argb(140, 148, 163, 184)); e.setTextColor(Color.WHITE); e.setTextSize(12.5f);
        e.setPadding((int)(10*d), (int)(8*d), (int)(10*d), (int)(8*d));
        if (multi) {
            e.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(2); e.setMaxLines(6); e.setGravity(Gravity.TOP | Gravity.START);
        } else {
            e.setInputType(secret ? (android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD) : android.text.InputType.TYPE_CLASS_TEXT);
            e.setSingleLine(true);
        }
        if (Build.VERSION.SDK_INT >= 26) { try { e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS); } catch (Throwable ignored) {} }
        if (Build.VERSION.SDK_INT >= 17) { e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG); e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); }
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(200, 15, 23, 42)); bg.setCornerRadius(10 * d); bg.setStroke((int) d, Color.argb(120, 148, 163, 184));
        e.setBackground(bg);
        e.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                overlayImeActive = true;
                if (appContextMenuOverlay != null && popupImeEnabler != null) {
                    popupImeEnabler.run();
                } else if (panelImeEnabler != null) {
                    panelImeEnabler.run();
                }
                e.post(() -> {
                    e.requestFocus();
                    try {
                        android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (im != null) im.showSoftInput(e, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                    } catch (Throwable ignored) {}
                });
            }
            return false;
        });
        return e;
    }

    private String formatRelativeTimeAr(long ts) {
        if (ts <= 0) return "";
        long diff = Math.max(0L, System.currentTimeMillis() - ts);
        long mins = diff / 60000L;
        if (mins < 1) return "الآن";
        if (mins == 1) return "منذ دقيقة";
        if (mins == 2) return "منذ دقيقتين";
        if (mins <= 10) return "منذ " + mins + " دقائق";
        if (mins < 60) return "منذ " + mins + " دقيقة";
        long hrs = mins / 60L;
        if (hrs == 1) return "منذ ساعة";
        if (hrs == 2) return "منذ ساعتين";
        if (hrs <= 10) return "منذ " + hrs + " ساعات";
        if (hrs < 24) return "منذ " + hrs + " ساعة";
        long days = hrs / 24L;
        if (days == 1) return "أمس";
        if (days == 2) return "منذ يومين";
        if (days <= 10) return "منذ " + days + " أيام";
        return "منذ " + days + " يوم";
    }

    private String extractNumbersFromText(String txt) {
        if (txt == null || txt.isEmpty()) return "";
        StringBuilder norm = new StringBuilder(txt.length());
        for (int i = 0; i < txt.length(); i++) {
            char c = txt.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') norm.append((char) ('0' + (c - '\u0660')));
            else if (c >= '\u06F0' && c <= '\u06F9') norm.append((char) ('0' + (c - '\u06F0')));
            else norm.append(c);
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\+?\\d[\\d\\s\\-]{2,}\\d|\\d{3,}").matcher(norm.toString());
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String raw = m.group().trim();
            String clean = raw.startsWith("+") ? ("+" + raw.replaceAll("[^0-9]", "")) : raw.replaceAll("[^0-9]", "");
            if (clean.length() >= 3) {
                if (out.length() > 0) out.append("\n");
                out.append(clean);
            }
        }
        return out.toString();
    }

    private void shareClipItem(ClipStore.Clip k) {
        if (k == null) return;
        try {
            Intent share = new Intent(Intent.ACTION_SEND);
            if ("image".equals(k.type) && k.file != null) {
                Uri u = Uri.parse("content://" + ClipStore.AUTH + "/" + k.file);
                share.setType("image/png");
                share.putExtra(Intent.EXTRA_STREAM, u);
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } else {
                share.setType("text/plain");
                share.putExtra(Intent.EXTRA_TEXT, k.text == null ? "" : k.text);
            }
            Intent chooser = Intent.createChooser(share, "مشاركة");
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if ("image".equals(k.type)) chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            if (!isPanelPinned) closeFloatingQuickPanel();
            startActivity(chooser);
        } catch (Throwable t) {
            Toast.makeText(this, "تعذر فتح المشاركة", Toast.LENGTH_SHORT).show();
        }
    }

    private String extractFirstUrl(String txt) {
        if (txt == null || txt.isEmpty()) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(https?://[^\\s]+|www\\.[^\\s]+)", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(txt);
        if (m.find()) {
            String u = m.group(1);
            while (u.length() > 0) {
                char lastCh = u.charAt(u.length() - 1);
                if (lastCh != '.' && lastCh != ',' && lastCh != ')' && lastCh != ';' && lastCh != ']' && lastCh != '"' && lastCh != '\'') break;
                u = u.substring(0, u.length() - 1);
            }
            if (!u.isEmpty()) return u.toLowerCase().startsWith("http") ? u : ("https://" + u);
        }
        return null;
    }

    private String extractPhoneNumber(String txt) {
        if (txt == null || txt.trim().isEmpty()) return null;
        if (extractFirstUrl(txt) != null) return null;
        String trimmed = txt.trim();
        if (trimmed.length() > 40) return null;
        String digits = normalizeSearchDigits(trimmed);
        if (digits.length() >= 7 && digits.length() <= 15) {
            int nonPhoneChars = 0;
            for (int i = 0; i < trimmed.length(); i++) {
                char c = trimmed.charAt(i);
                boolean ok = (c >= '0' && c <= '9') || (c >= '\u0660' && c <= '\u0669') || (c >= '\u06F0' && c <= '\u06F9')
                        || c == '+' || c == '-' || c == ' ' || c == '(' || c == ')' || c == '.' || c == '/';
                if (!ok) nonPhoneChars++;
            }
            if (nonPhoneChars <= 2) {
                return trimmed.startsWith("+") ? ("+" + digits) : digits;
            }
        }
        return null;
    }

    private String extractOtpCode(String txt) {
        if (txt == null || txt.trim().isEmpty()) return null;
        if (extractFirstUrl(txt) != null) return null;
        if (extractPhoneNumber(txt) != null) return null;
        StringBuilder norm = new StringBuilder(txt.length());
        for (int i = 0; i < txt.length(); i++) {
            char c = txt.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') norm.append((char) ('0' + (c - '\u0660')));
            else if (c >= '\u06F0' && c <= '\u06F9') norm.append((char) ('0' + (c - '\u06F0')));
            else norm.append(c);
        }
        String s = norm.toString();
        String low = s.toLowerCase();
        boolean hasOtpKeyword = low.contains("otp") || low.contains("code") || low.contains("pin")
                || low.contains("verify") || low.contains("verification") || low.contains("passcode")
                || low.contains("instapay") || low.contains("password") || low.contains("confirm")
                || s.contains("كود") || s.contains("رمز") || s.contains("تحقق") || s.contains("التحقق")
                || s.contains("تفعيل") || s.contains("تأكيد") || s.contains("مؤقت") || s.contains("سري")
                || s.contains("دخول") || s.contains("بنك") || s.contains("معاملة") || s.contains("إنستاباي");
        // Check 3+3 dashed/spaced OTP like 123-456 or 123 456 when keyword present
        if (hasOtpKeyword) {
            java.util.regex.Matcher mSplit = java.util.regex.Pattern.compile("(?<!\\d)(\\d{3})[\\-\\s](\\d{3})(?!\\d)").matcher(s);
            if (mSplit.find()) {
                return mSplit.group(1) + mSplit.group(2);
            }
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?<!\\d)(\\d{4,8})(?!\\d)").matcher(s);
        String best = null;
        while (m.find()) {
            String cand = m.group(1);
            int st = m.start(1);
            // Ignore numbers preceded by '+' or part of a date like 2026/11 or 11/2026
            if (st > 0 && (s.charAt(st - 1) == '+' || s.charAt(st - 1) == '/')) continue;
            if (m.end(1) < s.length() && s.charAt(m.end(1)) == '/') continue;
            if (!hasOtpKeyword && cand.length() == 4 && (cand.startsWith("19") || cand.startsWith("20"))) continue;
            if (hasOtpKeyword || s.trim().length() <= 140) {
                best = cand;
                break;
            }
        }
        return best;
    }

    private boolean isLinkOrPhoneClip(ClipStore.Clip k) {
        if (k == null || "image".equals(k.type)) return false;
        return extractFirstUrl(k.text) != null || extractPhoneNumber(k.text) != null || extractOtpCode(k.text) != null;
    }

    private void pasteMergedText(final String merged) {
        if (merged == null || merged.isEmpty()) return;
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("TekaHand", merged));
        } catch (Throwable ignored) {}
        if (!isPanelPinned) closeFloatingQuickPanel();
        final int[] tries = {0};
        final Runnable attempt = new Runnable() {
            @Override public void run() {
                GestureAccessibilityService svc = GestureAccessibilityService.instance;
                int r = svc == null ? -1 : svc.pasteIntoFocused(merged);
                if (r == 1) {
                    Toast.makeText(EdgeOverlayService.this, "✅ تم دمج ولصق العناصر المحددة", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (r != -1 && ++tries[0] < 7) { mainHandler.postDelayed(this, 170); return; }
                Toast.makeText(EdgeOverlayService.this, "📋 تم نسخ العناصر المدمجة — الصقها بإيدك", Toast.LENGTH_SHORT).show();
            }
        };
        mainHandler.postDelayed(attempt, isPanelPinned ? 140 : 340);
    }

    private void hideClipPreviewImmediate() {
        try {
            if (clipPreviewOverlay != null) {
                hideImeNow(clipPreviewOverlay);
                overlayImeActive = false;
                removeOverlayView(clipPreviewOverlay);
                clipPreviewOverlay = null;
            }
        } catch (Throwable ignored) {
            clipPreviewOverlay = null;
        }
    }

    private void showClipPreviewModal(final ClipStore.Clip k, final float d, final int color, final Runnable onEditRequest) {
        hideClipPreviewImmediate();
        try {
            final ActiveHandleSlot[] prevEdgeHolder = new ActiveHandleSlot[1];
            final WindowManager.LayoutParams[] wmLpRef = new WindowManager.LayoutParams[1];
            final android.widget.FrameLayout backdrop = new android.widget.FrameLayout(this) {
                @Override
                public boolean dispatchTouchEvent(MotionEvent ev) {
                    if (forwardEdgeOverlayTouch(ev, prevEdgeHolder)) return true;
                    return super.dispatchTouchEvent(ev);
                }
                @Override
                public boolean dispatchKeyEvent(android.view.KeyEvent event) {
                    if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
                        if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
                            if (overlayImeActive) hideAllOverlayIme();
                            else hideClipPreviewImmediate();
                        }
                        return true;
                    }
                    return super.dispatchKeyEvent(event);
                }
            };
            backdrop.setBackgroundColor(Color.argb(205, 2, 6, 23));
            backdrop.setOnClickListener(v -> hideClipPreviewImmediate());

            final LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setElevation(42 * d);
            card.setPadding((int)(14 * d), (int)(12 * d), (int)(14 * d), (int)(12 * d));
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(Color.rgb(15, 23, 42));
            cardBg.setCornerRadius(18 * d);
            cardBg.setStroke((int)(1.8f * d), color);
            card.setBackground(cardBg);
            card.setOnClickListener(v -> {});

            LinearLayout headerRow = new LinearLayout(this);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);
            headerRow.setPadding(0, 0, 0, (int)(4 * d));

            final TextView titleTv = new TextView(this);
            titleTv.setText("image".equals(k.type) ? "🖼 معاينة الصورة" : "📄 معاينة النص الكامل");
            titleTv.setTextColor(Color.WHITE);
            titleTv.setTextSize(13.5f);
            titleTv.setTypeface(null, Typeface.BOLD);
            headerRow.addView(titleTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            final TextView kbHideTop = buildHideKeyboardPill(d, card);
            kbHideTop.setVisibility(View.GONE);
            headerRow.addView(kbHideTop);

            TextView closeX = new TextView(this);
            closeX.setText("  ✕");
            closeX.setTextColor(Color.rgb(248, 113, 113));
            closeX.setTextSize(15f);
            closeX.setTypeface(null, Typeface.BOLD);
            closeX.setPadding((int)(8 * d), (int)(2 * d), (int)(2 * d), (int)(2 * d));
            closeX.setOnClickListener(v -> hideClipPreviewImmediate());
            headerRow.addView(closeX);
            card.addView(headerRow);

            final TextView statsTv = new TextView(this);
            if (!"image".equals(k.type) && k.text != null) {
                int charCount = k.text.length();
                String trimmedStat = k.text.trim();
                int wordCount = trimmedStat.isEmpty() ? 0 : trimmedStat.split("\\s+").length;
                int lineCount = k.text.isEmpty() ? 0 : k.text.split("\\r?\\n", -1).length;
                statsTv.setText("📊 " + charCount + " حرف  •  " + wordCount + " كلمة  •  " + lineCount + " سطر");
                statsTv.setTextColor(Color.rgb(148, 163, 184));
                statsTv.setTextSize(10.5f);
                statsTv.setPadding(0, 0, 0, (int)(7 * d));
                if (Build.VERSION.SDK_INT >= 17) statsTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                card.addView(statsTv);
            }

            final ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(true);
            final int maxBodyH = (int)(realDm().heightPixels * 0.46f);
            final TextView bodyTv = new TextView(this);
            final EditText editModalIn = new EditText(this);
            editModalIn.setVisibility(View.GONE);

            if ("image".equals(k.type)) {
                final ImageView iv = new ImageView(this);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                sv.addView(iv, new android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
                final String path = new java.io.File(ClipStore.imgDir(this), k.file).getAbsolutePath();
                new Thread(() -> {
                    try {
                        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        android.graphics.BitmapFactory.decodeFile(path, o);
                        int ss = 1;
                        while (o.outWidth / ss > 1200 || o.outHeight / ss > 1200) ss *= 2;
                        android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options();
                        o2.inSampleSize = ss;
                        final android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(path, o2);
                        if (bm != null) mainHandler.post(() -> iv.setImageBitmap(bm));
                    } catch (Throwable ignored) {}
                }).start();
            } else {
                LinearLayout textHolder = new LinearLayout(this);
                textHolder.setOrientation(LinearLayout.VERTICAL);
                bodyTv.setText(k.text);
                bodyTv.setTextColor(Color.rgb(241, 245, 249));
                bodyTv.setTextSize(13.5f);
                bodyTv.setLineSpacing(0, 1.25f);
                bodyTv.setPadding((int)(6 * d), (int)(4 * d), (int)(6 * d), (int)(8 * d));
                if (Build.VERSION.SDK_INT >= 17) {
                    bodyTv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
                    bodyTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                }

                editModalIn.setText(k.text);
                editModalIn.setTextColor(Color.WHITE);
                editModalIn.setTextSize(13.5f);
                editModalIn.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
                editModalIn.setMinLines(4);
                editModalIn.setGravity(Gravity.TOP | Gravity.START);
                editModalIn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
                if (Build.VERSION.SDK_INT >= 17) {
                    editModalIn.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
                    editModalIn.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                }
                GradientDrawable edBg = new GradientDrawable();
                edBg.setColor(Color.argb(230, 30, 41, 59));
                edBg.setCornerRadius(12 * d);
                edBg.setStroke((int)(1.4f * d), Color.rgb(250, 204, 21));
                editModalIn.setBackground(edBg);

                textHolder.addView(bodyTv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                textHolder.addView(editModalIn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                sv.addView(textHolder, new android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
            }
            final LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxBodyH);
            svLp.setMargins(0, 0, 0, (int)(10 * d));
            card.addView(sv, svLp);

            final LinearLayout actions = new LinearLayout(this);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            ap.setMargins((int)(2 * d), 0, (int)(2 * d), 0);

            actions.addView(clipBtn("📋 لصق", Color.rgb(34, 197, 94), d, v -> {
                hideClipPreviewImmediate();
                pasteClip(k);
            }), ap);
            actions.addView(clipBtn("📑 نسخ", color, d, v -> {
                ClipStore.toSystemClipboard(this, k);
                Toast.makeText(this, "📋 تم النسخ للحافظة", Toast.LENGTH_SHORT).show();
                hideClipPreviewImmediate();
            }), ap);
            actions.addView(clipBtn("📤 مشاركة", Color.rgb(59, 130, 246), d, v -> {
                hideClipPreviewImmediate();
                shareClipItem(k);
            }), ap);
            card.addView(actions);

            final LinearLayout actions2 = new LinearLayout(this);
            actions2.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams ap2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            ap2.setMargins((int)(2 * d), (int)(5 * d), (int)(2 * d), 0);

            final LinearLayout editSaveBar = new LinearLayout(this);
            editSaveBar.setOrientation(LinearLayout.HORIZONTAL);
            editSaveBar.setVisibility(View.GONE);
            editSaveBar.addView(clipBtn("💾 حفظ التعديل", Color.rgb(34, 197, 94), d, v -> {
                String updated = editModalIn.getText().toString();
                if (updated.trim().isEmpty()) return;
                ClipStore.updateText(this, k.id, updated);
                k.text = updated;
                bodyTv.setText(updated);
                hideImeNow(editModalIn);
                overlayImeActive = false;
                editModalIn.setVisibility(View.GONE);
                bodyTv.setVisibility(View.VISIBLE);
                kbHideTop.setVisibility(View.GONE);
                editSaveBar.setVisibility(View.GONE);
                actions.setVisibility(View.VISIBLE);
                actions2.setVisibility(View.VISIBLE);
                titleTv.setText("📄 معاينة النص الكامل");
                svLp.height = maxBodyH;
                sv.setLayoutParams(svLp);
                refreshClipPanelSoon();
                Toast.makeText(this, "✅ تم حفظ التعديل", Toast.LENGTH_SHORT).show();
            }), ap2);
            editSaveBar.addView(clipBtn("✖ إلغاء التعديل", Color.rgb(100, 116, 139), d, v -> {
                hideImeNow(editModalIn);
                overlayImeActive = false;
                editModalIn.setText(k.text);
                editModalIn.setVisibility(View.GONE);
                bodyTv.setVisibility(View.VISIBLE);
                kbHideTop.setVisibility(View.GONE);
                editSaveBar.setVisibility(View.GONE);
                actions.setVisibility(View.VISIBLE);
                actions2.setVisibility(View.VISIBLE);
                titleTv.setText("📄 معاينة النص الكامل");
                svLp.height = maxBodyH;
                sv.setLayoutParams(svLp);
            }), ap2);
            card.addView(editSaveBar);

            if (!"image".equals(k.type)) {
                final String modalOtp = extractOtpCode(k.text);
                if (modalOtp != null) {
                    actions2.addView(clipBtn("🔑 لصق " + modalOtp, Color.rgb(245, 158, 11), d, v -> {
                        hideClipPreviewImmediate();
                        pasteMergedText(modalOtp);
                    }), ap2);
                }
                final String extractedNums = extractNumbersFromText(k.text);
                if (!extractedNums.isEmpty() && modalOtp == null) {
                    actions2.addView(clipBtn("🔢 استخراج الأرقام", Color.rgb(168, 85, 247), d, v -> {
                        copyToClipboardAndToast(extractedNums, "🔢 تم نسخ الأرقام: " + extractedNums.replace("\n", " • "));
                        hideClipPreviewImmediate();
                    }), ap2);
                }
                actions2.addView(clipBtn("✏️ تعديل", Color.rgb(250, 204, 21), d, v -> {
                    triggerHaptic(16);
                    overlayImeActive = true;
                    titleTv.setText("✏️ تعديل النص مباشرة");
                    bodyTv.setVisibility(View.GONE);
                    editModalIn.setVisibility(View.VISIBLE);
                    kbHideTop.setVisibility(View.VISIBLE);
                    actions.setVisibility(View.GONE);
                    actions2.setVisibility(View.GONE);
                    editSaveBar.setVisibility(View.VISIBLE);
                    svLp.height = (int)(realDm().heightPixels * 0.28f);
                    sv.setLayoutParams(svLp);
                    if (wmLpRef[0] != null) {
                        wmLpRef[0].flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                        wmLpRef[0].softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
                        updateOverlayView(backdrop, wmLpRef[0]);
                    }
                    editModalIn.post(() -> {
                        editModalIn.requestFocus();
                        editModalIn.setSelection(editModalIn.getText().length());
                        try {
                            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                            if (im != null) im.showSoftInput(editModalIn, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                        } catch (Throwable ignored) {}
                    });
                }), ap2);
            }
            actions2.addView(clipBtn("✖ إغلاق", Color.rgb(100, 116, 139), d, v -> hideClipPreviewImmediate()), ap2);
            card.addView(actions2);

            int cardW = (int)(realDm().widthPixels * 0.92f);
            android.widget.FrameLayout.LayoutParams clp = new android.widget.FrameLayout.LayoutParams(
                    cardW, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            clp.topMargin = (int)(realDm().heightPixels * 0.08f);
            backdrop.addView(card, clp);

            WindowManager.LayoutParams wmLp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    resolveOverlayWindowType(),
                    WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT);
            wmLp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
            wmLpRef[0] = wmLp;
            clipPreviewOverlay = backdrop;
            addOverlayView(backdrop, wmLp);
        } catch (Throwable ignored) {
            clipPreviewOverlay = null;
        }
    }

    private View buildClipPanel(final float d, final int color) {
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        if (Build.VERSION.SDK_INT >= 17) root.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        final java.util.HashSet<String> sel = new java.util.HashSet<>();
        final java.util.HashSet<String> shown = new java.util.HashSet<>();
        final boolean[] selMode = {false};
        final boolean[] confirmAll = {false};
        final boolean[] addMode = {false};
        final String[] editingId = {null};
        final String[] editingVaultId = {null};
        final List<ClipStore.Clip> undoBatch = new ArrayList<>();
        final String[] undoMsg = {"🗑 تم الحذف"};
        final Runnable[] undoExpire = {null};
        final int[] mode = {0}; // 0 = clipboard, 1 = passwords vault
        final Runnable[] render = new Runnable[1];
        final int red = Color.rgb(239, 68, 68);
        render[0] = () -> {
            root.removeAllViews();

            // ---- mode switch: clipboard | passwords ----
            LinearLayout tabs = new LinearLayout(this);
            tabs.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            tp.setMargins((int)(2*d), 0, (int)(2*d), (int)(4*d));
            tabs.addView(clipBtn(mode[0] == 0 ? "📋 الحافظة ●" : "📋 الحافظة", color, d, v -> { mode[0] = 0; addMode[0] = false; editingId[0] = null; render[0].run(); }), tp);
            tabs.addView(clipBtn(mode[0] == 1 ? "🔐 كلمات السر ●" : "🔐 كلمات السر", color, d, v -> { mode[0] = 1; addMode[0] = false; editingId[0] = null; editingVaultId[0] = null; selMode[0] = false; sel.clear(); render[0].run(); }), tp);
            root.addView(tabs);

            if (mode[0] == 1) { renderVault(root, d, color, addMode, editingVaultId, shown, render[0]); return; }

            final List<ClipStore.Clip> list = ClipStore.list(this);

            LinearLayout bar = new LinearLayout(this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            bp.setMargins((int)(2*d), 0, (int)(2*d), (int)(4*d));
            bar.addView(clipBtn(addMode[0] ? "✖ إلغاء" : "➕ إضافة", Color.rgb(34, 197, 94), d, v -> {
                addMode[0] = !addMode[0]; editingId[0] = null; selMode[0] = false; sel.clear(); render[0].run();
            }), bp);
            bar.addView(clipBtn(selMode[0] ? "✖ إلغاء التحديد" : "☑ تحديد", color, d, v -> {
                selMode[0] = !selMode[0]; editingId[0] = null; sel.clear(); confirmAll[0] = false; addMode[0] = false; render[0].run();
            }), bp);
            bar.addView(clipBtn(confirmAll[0] ? "⚠ اضغط للتأكيد" : "🗑 حذف الكل", red, d, v -> {
                if (!confirmAll[0]) {
                    confirmAll[0] = true; render[0].run();
                    mainHandler.postDelayed(() -> { if (confirmAll[0]) { confirmAll[0] = false; render[0].run(); } }, 3000);
                } else {
                    if (undoExpire[0] != null) {
                        mainHandler.removeCallbacks(undoExpire[0]);
                        ClipStore.finalizeRemovedBatch(this, undoBatch);
                        undoBatch.clear();
                        undoExpire[0] = null;
                    }
                    final List<ClipStore.Clip> removedAll = ClipStore.removeAllUnpinnedForUndo(this);
                    confirmAll[0] = false; sel.clear(); selMode[0] = false; editingId[0] = null;
                    if (!removedAll.isEmpty()) {
                        undoBatch.addAll(removedAll);
                        undoMsg[0] = "🗑 تم حذف " + removedAll.size() + " عنصر غير مثبّت";
                        undoExpire[0] = () -> {
                            ClipStore.finalizeRemovedBatch(this, undoBatch);
                            undoBatch.clear();
                            undoExpire[0] = null;
                            if (root.isAttachedToWindow()) render[0].run();
                        };
                        mainHandler.postDelayed(undoExpire[0], 4500L);
                    }
                    render[0].run();
                }
            }), bp);
            root.addView(bar);

            // ---- Undo Delete Banner (4.5 seconds — works for single item & Delete All) ----
            if (!undoBatch.isEmpty()) {
                LinearLayout undoBar = new LinearLayout(this);
                undoBar.setOrientation(LinearLayout.HORIZONTAL);
                undoBar.setGravity(Gravity.CENTER_VERTICAL);
                undoBar.setPadding((int)(10*d), (int)(6*d), (int)(8*d), (int)(6*d));
                GradientDrawable ubg = new GradientDrawable();
                ubg.setColor(Color.argb(215, 30, 41, 59));
                ubg.setCornerRadius(10 * d);
                ubg.setStroke((int)(1.2f * d), Color.rgb(250, 204, 21));
                undoBar.setBackground(ubg);

                TextView uMsg = new TextView(this);
                uMsg.setText(undoMsg[0]);
                uMsg.setTextColor(Color.WHITE);
                uMsg.setTextSize(11.5f);
                uMsg.setTypeface(null, Typeface.BOLD);
                undoBar.addView(uMsg, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                TextView uBtn = clipBtn("تراجع ↩", Color.rgb(250, 204, 21), d, v -> {
                    triggerHaptic(18);
                    if (undoExpire[0] != null) mainHandler.removeCallbacks(undoExpire[0]);
                    undoExpire[0] = null;
                    ClipStore.restoreClips(this, undoBatch);
                    int restoredCount = undoBatch.size();
                    undoBatch.clear();
                    Toast.makeText(this, restoredCount > 1 ? ("↩ تم استرجاع " + restoredCount + " عنصر") : "↩ تم استرجاع العنصر", Toast.LENGTH_SHORT).show();
                    render[0].run();
                });
                uBtn.setTextSize(10.5f);
                uBtn.setPadding((int)(10*d), (int)(5*d), (int)(10*d), (int)(5*d));
                undoBar.addView(uBtn);

                LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                ulp.setMargins((int)(2*d), 0, (int)(2*d), (int)(5*d));
                root.addView(undoBar, ulp);
            }

            // ---- Multi-select actions bar: Merge & Paste + Delete Selected ----
            if (selMode[0]) {
                LinearLayout selBar = new LinearLayout(this);
                selBar.setOrientation(LinearLayout.HORIZONTAL);
                selBar.addView(clipBtn("📋 دمج ولصق (" + sel.size() + ")", Color.rgb(16, 185, 129), d, v -> {
                    if (sel.isEmpty()) {
                        Toast.makeText(this, "حدد عنصرين أو أكثر أولاً", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    StringBuilder sb = new StringBuilder();
                    for (ClipStore.Clip item : list) {
                        if (sel.contains(item.id) && !"image".equals(item.type) && item.text != null && !item.text.trim().isEmpty()) {
                            if (sb.length() > 0) sb.append("\n");
                            sb.append(item.text);
                        }
                    }
                    if (sb.length() == 0) {
                        Toast.makeText(this, "الدمج متاح للعناصر النصية فقط", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    sel.clear();
                    selMode[0] = false;
                    pasteMergedText(sb.toString());
                }), bp);
                selBar.addView(clipBtn("🗑 حذف المحدد (" + sel.size() + ")", red, d, v -> {
                    if (sel.isEmpty()) return;
                    ClipStore.delete(this, new java.util.HashSet<>(sel));
                    sel.clear(); selMode[0] = false; render[0].run();
                }), bp);
                root.addView(selBar);
            }

            // ---- Filter pills row: All | Pinned | Images | Links/Numbers ----
            LinearLayout filterBar = new LinearLayout(this);
            filterBar.setOrientation(LinearLayout.HORIZONTAL);
            String[] fLabels = {"الكل", "📌 مثبّت", "🖼 صور", "🔗 روابط"};
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            flp.setMargins((int)(2*d), 0, (int)(2*d), (int)(4*d));
            for (int fi = 0; fi < fLabels.length; fi++) {
                final int fIdx = fi;
                boolean active = (clipFilter == fIdx);
                int fCol = active ? Color.rgb(250, 204, 21) : Color.rgb(100, 116, 139);
                TextView fb = clipBtn(fLabels[fi], fCol, d, v -> {
                    if (clipFilter != fIdx) {
                        clipFilter = fIdx;
                        triggerHaptic(12);
                        render[0].run();
                    }
                });
                fb.setTextSize(10f);
                fb.setPadding((int)(4*d), (int)(5*d), (int)(4*d), (int)(5*d));
                if (!active) fb.setAlpha(0.72f);
                filterBar.addView(fb, flp);
            }
            root.addView(filterBar);

            final List<View> clipRowViews = new ArrayList<>();
            final List<String> clipRowTexts = new ArrayList<>();
            final List<String> clipRowDigits = new ArrayList<>();
            LinearLayout searchRow = new LinearLayout(this);
            searchRow.setOrientation(LinearLayout.HORIZONTAL);
            searchRow.setGravity(Gravity.CENTER_VERTICAL);
            final EditText clipSearch = clipInput("🔎 بحث في الحافظة…", false, false, d);
            clipSearch.setText(clipQuery);
            final TextView clearSearchBtn = new TextView(this);
            clearSearchBtn.setText("✖");
            clearSearchBtn.setTextColor(Color.rgb(248, 113, 113));
            clearSearchBtn.setTextSize(14f);
            clearSearchBtn.setPadding((int)(8*d), (int)(6*d), (int)(8*d), (int)(6*d));
            clearSearchBtn.setVisibility(clipQuery.isEmpty() ? View.GONE : View.VISIBLE);
            clearSearchBtn.setOnClickListener(v -> {
                clipSearch.setText("");
                clipQuery = "";
            });
            clipSearch.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence cs, int a, int b, int c) {}
                @Override public void onTextChanged(CharSequence cs, int a, int b, int c) {}
                @Override public void afterTextChanged(Editable e) {
                    clipQuery = e.toString().trim().toLowerCase();
                    String qDigits = normalizeSearchDigits(clipQuery);
                    clearSearchBtn.setVisibility(clipQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    for (int i = 0; i < clipRowViews.size(); i++) {
                        boolean ok = clipQuery.isEmpty()
                                || clipRowTexts.get(i).contains(clipQuery)
                                || (!qDigits.isEmpty() && clipRowDigits.get(i).contains(qDigits));
                        clipRowViews.get(i).setVisibility(ok ? View.VISIBLE : View.GONE);
                    }
                }
            });
            searchRow.addView(clipSearch, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            searchRow.addView(clearSearchBtn);
            LinearLayout.LayoutParams ckbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ckbLp.setMargins((int)(4*d), 0, (int)(2*d), 0);
            searchRow.addView(buildHideKeyboardPill(d, clipSearch), ckbLp);
            LinearLayout.LayoutParams csp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            csp.setMargins((int)(2*d), 0, (int)(2*d), (int)(4*d));
            root.addView(searchRow, csp);

            // ---- add a new text (and optionally pin it) ----
            if (addMode[0]) {
                LinearLayout form = new LinearLayout(this);
                form.setOrientation(LinearLayout.VERTICAL);
                form.setPadding((int)(6*d), (int)(6*d), (int)(6*d), (int)(6*d));
                GradientDrawable fb = new GradientDrawable();
                fb.setColor(Color.argb(150, 30, 41, 59)); fb.setCornerRadius(12 * d);
                fb.setStroke((int)(1.5f * d), Color.rgb(34, 197, 94));
                form.setBackground(fb);
                final EditText in = clipInput("اكتب النص اللي عايز تحفظه…", true, false, d);
                form.addView(in, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                LinearLayout acts = new LinearLayout(this);
                acts.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                ap.setMargins((int)(2*d), (int)(6*d), (int)(2*d), 0);
                acts.addView(clipBtn("📌 حفظ وتثبيت", Color.rgb(250, 204, 21), d, v -> {
                    String t = in.getText().toString();
                    if (t.trim().isEmpty()) return;
                    ClipStore.addManual(this, t, true); addMode[0] = false; hideImeNow(in); render[0].run();
                }), ap);
                acts.addView(clipBtn("💾 حفظ", Color.rgb(34, 197, 94), d, v -> {
                    String t = in.getText().toString();
                    if (t.trim().isEmpty()) return;
                    ClipStore.addManual(this, t, false); addMode[0] = false; hideImeNow(in); render[0].run();
                }), ap);
                form.addView(acts);
                LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                fp.setMargins((int)(2*d), (int)(2*d), (int)(2*d), (int)(6*d));
                root.addView(form, fp);
            }

            List<ClipStore.Clip> filteredList = new ArrayList<>();
            for (ClipStore.Clip k : list) {
                if (clipFilter == 1 && !k.pinned) continue;
                if (clipFilter == 2 && !"image".equals(k.type)) continue;
                if (clipFilter == 3 && !isLinkOrPhoneClip(k)) continue;
                filteredList.add(k);
            }

            if (filteredList.isEmpty()) {
                TextView em = new TextView(this);
                String emptyTxt = list.isEmpty()
                        ? "الحافظة فاضية — أي حاجة تنسخها هتتحفظ هنا تلقائي"
                        : "مفيش عناصر مطابقة للفلتر المختار";
                em.setText(emptyTxt);
                em.setTextColor(Color.GRAY); em.setTextSize(11.5f); em.setGravity(Gravity.CENTER);
                em.setPadding(0, (int)(24*d), 0, (int)(24*d));
                root.addView(em);
            }

            boolean pinHeaderShown = false;
            String qDigitsInit = normalizeSearchDigits(clipQuery);
            for (final ClipStore.Clip k : filteredList) {
                if (k.pinned && !pinHeaderShown) {
                    pinHeaderShown = true;
                    TextView ph = new TextView(this);
                    ph.setText("📌 المثبّت — بيفضل للأبد");
                    ph.setTextColor(Color.rgb(250, 204, 21)); ph.setTextSize(10.5f); ph.setTypeface(null, Typeface.BOLD);
                    ph.setPadding((int)(6*d), (int)(10*d), (int)(6*d), (int)(2*d));
                    root.addView(ph);
                }

                // ---- Inline edit form for this text clip ----
                if (k.id != null && k.id.equals(editingId[0]) && !"image".equals(k.type)) {
                    LinearLayout eForm = new LinearLayout(this);
                    eForm.setOrientation(LinearLayout.VERTICAL);
                    eForm.setPadding((int)(8*d), (int)(8*d), (int)(8*d), (int)(8*d));
                    GradientDrawable eb = new GradientDrawable();
                    eb.setColor(Color.argb(180, 30, 41, 59)); eb.setCornerRadius(12 * d);
                    eb.setStroke((int)(1.5f * d), Color.rgb(250, 204, 21));
                    eForm.setBackground(eb);

                    final EditText editIn = clipInput("تعديل النص…", true, false, d);
                    editIn.setText(k.text);
                    editIn.setSelection(editIn.getText().length());
                    eForm.addView(editIn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                    LinearLayout eActs = new LinearLayout(this);
                    eActs.setOrientation(LinearLayout.HORIZONTAL);
                    LinearLayout.LayoutParams eap = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    eap.setMargins((int)(2*d), (int)(6*d), (int)(2*d), 0);
                    eActs.addView(clipBtn("💾 حفظ التعديل", Color.rgb(34, 197, 94), d, v -> {
                        String updated = editIn.getText().toString();
                        if (updated.trim().isEmpty()) return;
                        ClipStore.updateText(this, k.id, updated);
                        editingId[0] = null;
                        hideImeNow(editIn);
                        Toast.makeText(this, "✅ تم حفظ التعديل", Toast.LENGTH_SHORT).show();
                        render[0].run();
                    }), eap);
                    eActs.addView(clipBtn("⌨️▼", Color.rgb(71, 85, 105), d, v -> {
                        hideImeNow(editIn);
                        hideAllOverlayIme();
                    }), eap);
                    eActs.addView(clipBtn("✖ إلغاء", Color.rgb(100, 116, 139), d, v -> {
                        editingId[0] = null;
                        hideImeNow(editIn);
                        hideAllOverlayIme();
                        render[0].run();
                    }), eap);
                    eForm.addView(eActs);

                    LinearLayout.LayoutParams efp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    efp.setMargins((int)(2*d), (int)(3*d), (int)(2*d), (int)(3*d));
                    root.addView(eForm, efp);
                    continue;
                }

                LinearLayout cardWrap = new LinearLayout(this);
                cardWrap.setOrientation(LinearLayout.VERTICAL);
                cardWrap.setPadding((int)(8*d), (int)(6*d), (int)(4*d), (int)(6*d));
                GradientDrawable rb = new GradientDrawable();
                rb.setColor(sel.contains(k.id) ? Color.argb(110, 16, 185, 129) : Color.argb(155, 30, 41, 59));
                rb.setCornerRadius(12 * d);
                rb.setStroke((int)(k.pinned ? 2 * d : d), k.pinned ? Color.rgb(250, 204, 21) : Color.argb(65, Color.red(color), Color.green(color), Color.blue(color)));
                cardWrap.setBackground(rb);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);

                if (selMode[0]) {
                    TextView cb = new TextView(this);
                    cb.setText(sel.contains(k.id) ? "☑" : "☐"); cb.setTextColor(Color.WHITE); cb.setTextSize(18f);
                    cb.setPadding(0, 0, (int)(8*d), 0);
                    row.addView(cb);
                }
                if ("image".equals(k.type)) {
                    final ImageView iv = new ImageView(this);
                    iv.setAdjustViewBounds(true); iv.setScaleType(ImageView.ScaleType.FIT_START);
                    iv.setMaxHeight((int)(120*d)); iv.setMaxWidth((int)(190*d));
                    row.addView(iv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    final String path = new java.io.File(ClipStore.imgDir(this), k.file).getAbsolutePath();
                    new Thread(() -> {
                        try {
                            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
                            o.inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeFile(path, o);
                            int ss = 1; while (o.outWidth / ss > 700 || o.outHeight / ss > 700) ss *= 2;
                            android.graphics.BitmapFactory.Options o2 = new android.graphics.BitmapFactory.Options(); o2.inSampleSize = ss;
                            final android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeFile(path, o2);
                            if (bm != null) mainHandler.post(() -> iv.setImageBitmap(bm));
                        } catch (Throwable ignored) {}
                    }).start();
                } else {
                    TextView tv = new TextView(this);
                    tv.setText(k.text); tv.setTextColor(Color.WHITE); tv.setTextSize(12.5f);
                    tv.setMaxLines(5); tv.setEllipsize(TextUtils.TruncateAt.END);
                    tv.setLineSpacing(0, 1.15f);
                    tv.setGravity(Gravity.START);
                    if (Build.VERSION.SDK_INT >= 17) { tv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG); tv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); }
                    row.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                }

                if (!selMode[0] && !"image".equals(k.type)) {
                    TextView editBtn = new TextView(this);
                    editBtn.setText("✏️"); editBtn.setTextSize(15f); editBtn.setAlpha(0.85f);
                    editBtn.setPadding((int)(6*d), (int)(6*d), (int)(4*d), (int)(6*d));
                    editBtn.setOnClickListener(v -> {
                        triggerHaptic(16);
                        addMode[0] = false;
                        editingId[0] = k.id;
                        render[0].run();
                    });
                    row.addView(editBtn);
                }

                TextView pin = new TextView(this);
                pin.setText("📌"); pin.setTextSize(16f); pin.setAlpha(k.pinned ? 1f : 0.32f);
                pin.setPadding((int)(6*d), (int)(6*d), (int)(4*d), (int)(6*d));
                pin.setOnClickListener(v -> { triggerHaptic(18); ClipStore.setPinned(this, k.id, !k.pinned); render[0].run(); });
                row.addView(pin);

                if (!selMode[0]) {
                    TextView del = new TextView(this);
                    del.setText("✖"); del.setTextSize(14.5f); del.setTextColor(red); del.setAlpha(0.85f);
                    del.setPadding((int)(6*d), (int)(6*d), (int)(6*d), (int)(6*d));
                    del.setOnClickListener(v -> {
                        triggerHaptic(18);
                        if (undoExpire[0] != null) {
                            mainHandler.removeCallbacks(undoExpire[0]);
                            ClipStore.finalizeRemovedBatch(this, undoBatch);
                            undoBatch.clear();
                            undoExpire[0] = null;
                        }
                        final ClipStore.Clip removed = ClipStore.removeForUndo(this, k.id);
                        if (removed != null) {
                            undoBatch.add(removed);
                            undoMsg[0] = "🗑 تم الحذف";
                            undoExpire[0] = () -> {
                                ClipStore.finalizeRemovedBatch(this, undoBatch);
                                undoBatch.clear();
                                undoExpire[0] = null;
                                if (root.isAttachedToWindow()) render[0].run();
                            };
                            mainHandler.postDelayed(undoExpire[0], 4500L);
                        }
                        render[0].run();
                    });
                    row.addView(del);
                }

                cardWrap.addView(row);

                String relTime = formatRelativeTimeAr(k.ts > 0 ? k.ts : k.lastUsed);
                if (!relTime.isEmpty()) {
                    TextView timeTv = new TextView(this);
                    timeTv.setText("🕒 " + relTime);
                    timeTv.setTextColor(Color.argb(145, 148, 163, 184));
                    timeTv.setTextSize(9.5f);
                    timeTv.setPadding((int)(2*d), (int)(3*d), (int)(2*d), 0);
                    if (Build.VERSION.SDK_INT >= 17) timeTv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                    cardWrap.addView(timeTv);
                }

                // ---- Smart Actions chips (URL / Phone / OTP) ----
                if (!selMode[0] && !"image".equals(k.type)) {
                    final String foundUrl = extractFirstUrl(k.text);
                    final String foundPhone = foundUrl == null ? extractPhoneNumber(k.text) : null;
                    final String foundOtp = (foundUrl == null && foundPhone == null) ? extractOtpCode(k.text) : null;
                    if (foundUrl != null || foundPhone != null || foundOtp != null) {
                        LinearLayout smartBar = new LinearLayout(this);
                        smartBar.setOrientation(LinearLayout.HORIZONTAL);
                        smartBar.setPadding(0, (int)(5*d), 0, 0);
                        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        slp.setMargins(0, 0, (int)(5*d), 0);
                        if (foundOtp != null) {
                            TextView otpBtn = clipBtn("🔑 لصق الكود (" + foundOtp + ")", Color.rgb(245, 158, 11), d, v -> {
                                triggerHaptic(18);
                                pasteMergedText(foundOtp);
                            });
                            otpBtn.setTextSize(10.5f);
                            otpBtn.setPadding((int)(10*d), (int)(4.5f*d), (int)(10*d), (int)(4.5f*d));
                            smartBar.addView(otpBtn, slp);
                        } else if (foundUrl != null) {
                            TextView openUrlBtn = clipBtn("🌐 فتح الرابط", Color.rgb(59, 130, 246), d, v -> {
                                triggerHaptic(16);
                                if (!isPanelPinned) closeFloatingQuickPanel();
                                try { startActivityReliably(new Intent(Intent.ACTION_VIEW, Uri.parse(foundUrl))); }
                                catch (Throwable t) { Toast.makeText(this, "تعذر فتح الرابط", Toast.LENGTH_SHORT).show(); }
                            });
                            openUrlBtn.setTextSize(10f);
                            openUrlBtn.setPadding((int)(8*d), (int)(4*d), (int)(8*d), (int)(4*d));
                            smartBar.addView(openUrlBtn, slp);
                        } else if (foundPhone != null) {
                            TextView callBtn = clipBtn("📞 اتصال", Color.rgb(16, 185, 129), d, v -> {
                                triggerHaptic(18);
                                if (!isPanelPinned) closeFloatingQuickPanel();
                                dialOrCallContact(foundPhone);
                            });
                            callBtn.setTextSize(10f);
                            callBtn.setPadding((int)(8*d), (int)(4*d), (int)(8*d), (int)(4*d));
                            smartBar.addView(callBtn, slp);

                            TextView waBtn = clipBtn("💬 واتساب", Color.rgb(34, 197, 94), d, v -> {
                                triggerHaptic(18);
                                if (!isPanelPinned) closeFloatingQuickPanel();
                                openWhatsAppForPhone(foundPhone);
                            });
                            waBtn.setTextSize(10f);
                            waBtn.setPadding((int)(8*d), (int)(4*d), (int)(8*d), (int)(4*d));
                            smartBar.addView(waBtn, slp);
                        }
                        cardWrap.addView(smartBar);
                    }
                }

                cardWrap.setOnClickListener(v -> {
                    triggerHaptic(18);
                    if (selMode[0]) { if (!sel.remove(k.id)) sel.add(k.id); render[0].run(); }
                    else pasteClip(k);
                });
                cardWrap.setOnLongClickListener(v -> {
                    triggerHaptic(24);
                    if (selMode[0]) {
                        if (!sel.remove(k.id)) sel.add(k.id);
                        render[0].run();
                        return true;
                    }
                    Runnable editCb = "image".equals(k.type) ? null : () -> {
                        addMode[0] = false;
                        editingId[0] = k.id;
                        render[0].run();
                    };
                    showClipPreviewModal(k, d, color, editCb);
                    return true;
                });

                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rp.setMargins((int)(2*d), (int)(3*d), (int)(2*d), (int)(3*d));
                root.addView(cardWrap, rp);
                String lowTxt = "image".equals(k.type) ? "" : String.valueOf(k.text).toLowerCase();
                String digTxt = "image".equals(k.type) ? "" : normalizeSearchDigits(k.text);
                clipRowViews.add(cardWrap);
                clipRowTexts.add(lowTxt);
                clipRowDigits.add(digTxt);
                if (!clipQuery.isEmpty() && !lowTxt.contains(clipQuery) && (qDigitsInit.isEmpty() || !digTxt.contains(qDigitsInit))) {
                    cardWrap.setVisibility(View.GONE);
                }
            }
            TextView hint = new TextView(this);
            hint.setText("ضغطة = لصق • مطوّل = معاينة كاملة • ✏️ تعديل • ☑ تحديد = دمج أو حذف");
            hint.setTextColor(Color.argb(150, 148, 163, 184)); hint.setTextSize(9.5f); hint.setGravity(Gravity.CENTER);
            hint.setPadding(0, (int)(6*d), 0, (int)(4*d));
            root.addView(hint);
        };
        render[0].run();
        clipPanelRefresh = () -> { try { if (root.isAttachedToWindow() && !addMode[0] && editingId[0] == null) render[0].run(); } catch (Throwable ignored) {} };
        return root;
    }

    private void hideImeNow(View v) {
        try {
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null && v != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Throwable ignored) {}
    }

    private String generateStrongPassword(int length) {
        final String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        final String lower = "abcdefghijkmnopqrstuvwxyz";
        final String digits = "23456789";
        final String symbols = "!@#$%&*_-+=?";
        final String all = upper + lower + digits + symbols;
        java.security.SecureRandom rng = new java.security.SecureRandom();
        int len = Math.max(10, length);
        char[] chars = new char[len];
        chars[0] = upper.charAt(rng.nextInt(upper.length()));
        chars[1] = lower.charAt(rng.nextInt(lower.length()));
        chars[2] = digits.charAt(rng.nextInt(digits.length()));
        chars[3] = symbols.charAt(rng.nextInt(symbols.length()));
        for (int i = 4; i < len; i++) {
            chars[i] = all.charAt(rng.nextInt(all.length()));
        }
        for (int i = len - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            char tmp = chars[i];
            chars[i] = chars[j];
            chars[j] = tmp;
        }
        return new String(chars);
    }

    private void pasteVaultField(final String val, final String fieldNameAr) {
        if (val == null || val.isEmpty()) return;
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("TekaHandVault", val));
            }
        } catch (Throwable ignored) {}
        if (!isPanelPinned) closeFloatingQuickPanel();
        final int[] tries = {0};
        final Runnable attempt = new Runnable() {
            @Override public void run() {
                GestureAccessibilityService svc = GestureAccessibilityService.instance;
                int r = svc == null ? -1 : svc.pasteIntoFocused(val);
                if (r == 1) {
                    Toast.makeText(EdgeOverlayService.this, "✅ تم لصق " + fieldNameAr, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (r != -1 && ++tries[0] < 7) { mainHandler.postDelayed(this, 170); return; }
                Toast.makeText(EdgeOverlayService.this, "📋 تم نسخ " + fieldNameAr + " — الصقه في الخانة", Toast.LENGTH_SHORT).show();
            }
        };
        mainHandler.postDelayed(attempt, isPanelPinned ? 140 : 340);
    }

    /** Password vault screen (offline, encrypted with a key kept in the Android Keystore). */
    private void renderVault(final LinearLayout root, final float d, final int color, final boolean[] addMode,
                             final String[] editingVaultId, final java.util.HashSet<String> shown, final Runnable rerender) {
        final int red = Color.rgb(239, 68, 68);
        boolean autofillOn = false;
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                android.view.autofill.AutofillManager am = (android.view.autofill.AutofillManager) getSystemService(android.view.autofill.AutofillManager.class);
                autofillOn = am != null && am.hasEnabledAutofillServices();
            } catch (Throwable ignored) {}
        }
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bp.setMargins((int)(2*d), 0, (int)(2*d), (int)(4*d));
        bar.addView(clipBtn(addMode[0] ? "✖ إلغاء" : "➕ إضافة حساب", Color.rgb(34, 197, 94), d, v -> {
            addMode[0] = !addMode[0];
            editingVaultId[0] = null;
            rerender.run();
        }), bp);
        if (!autofillOn) {
            bar.addView(clipBtn("⚙ تفعيل الملء التلقائي", Color.rgb(250, 204, 21), d, v -> {
                try {
                    Intent i = new Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:" + getPackageName()));
                    startActivityReliably(i);
                    closeFloatingQuickPanelImmediate();
                } catch (Throwable t) {
                    Toast.makeText(this, "فعّلها من: إعدادات ← إدارة عامة ← الملء التلقائي", Toast.LENGTH_LONG).show();
                }
            }), bp);
        }
        root.addView(bar);

        // ---- Fast search bar for saved accounts ----
        final List<View> vaultRowViews = new ArrayList<>();
        final List<String> vaultRowSearchKeys = new ArrayList<>();
        LinearLayout vSearchRow = new LinearLayout(this);
        vSearchRow.setOrientation(LinearLayout.HORIZONTAL);
        vSearchRow.setGravity(Gravity.CENTER_VERTICAL);
        final EditText vaultSearch = clipInput("🔎 بحث في الحسابات (موقع أو إيميل)…", false, false, d);
        vaultSearch.setText(vaultQuery);
        final TextView clearVaultSearchBtn = new TextView(this);
        clearVaultSearchBtn.setText("✖");
        clearVaultSearchBtn.setTextColor(Color.rgb(248, 113, 113));
        clearVaultSearchBtn.setTextSize(14f);
        clearVaultSearchBtn.setPadding((int)(8*d), (int)(6*d), (int)(8*d), (int)(6*d));
        clearVaultSearchBtn.setVisibility(vaultQuery.isEmpty() ? View.GONE : View.VISIBLE);
        clearVaultSearchBtn.setOnClickListener(v -> {
            vaultSearch.setText("");
            vaultQuery = "";
        });
        vaultSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence cs, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence cs, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable ed) {
                vaultQuery = ed.toString().trim().toLowerCase();
                clearVaultSearchBtn.setVisibility(vaultQuery.isEmpty() ? View.GONE : View.VISIBLE);
                for (int i = 0; i < vaultRowViews.size(); i++) {
                    boolean ok = vaultQuery.isEmpty() || vaultRowSearchKeys.get(i).contains(vaultQuery);
                    vaultRowViews.get(i).setVisibility(ok ? View.VISIBLE : View.GONE);
                }
            }
        });
        vSearchRow.addView(vaultSearch, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        vSearchRow.addView(clearVaultSearchBtn);
        LinearLayout.LayoutParams vkbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vkbLp.setMargins((int)(4*d), 0, (int)(2*d), 0);
        vSearchRow.addView(buildHideKeyboardPill(d, vaultSearch), vkbLp);
        LinearLayout.LayoutParams vsp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vsp.setMargins((int)(2*d), 0, (int)(2*d), (int)(5*d));
        root.addView(vSearchRow, vsp);

        if (addMode[0]) {
            LinearLayout form = new LinearLayout(this);
            form.setOrientation(LinearLayout.VERTICAL);
            form.setPadding((int)(6*d), (int)(6*d), (int)(6*d), (int)(6*d));
            GradientDrawable fb = new GradientDrawable();
            fb.setColor(Color.argb(150, 30, 41, 59)); fb.setCornerRadius(12 * d);
            fb.setStroke((int)(1.5f * d), Color.rgb(34, 197, 94));
            form.setBackground(fb);
            final EditText site = clipInput("الموقع أو التطبيق (مثال: facebook.com)", false, false, d);
            final EditText user = clipInput("الإيميل / اسم المستخدم", false, false, d);
            final EditText pass = clipInput("كلمة السر", false, true, d);
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ip.setMargins(0, 0, 0, (int)(5*d));
            form.addView(site, ip); form.addView(user, ip); form.addView(pass, ip);

            LinearLayout formActs = new LinearLayout(this);
            formActs.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams fap = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            fap.setMargins((int)(2*d), 0, (int)(2*d), 0);

            formActs.addView(clipBtn("🎲 توليد كلمة سر", Color.rgb(168, 85, 247), d, v -> {
                triggerHaptic(16);
                String gen = generateStrongPassword(14);
                pass.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                pass.setText(gen);
                pass.setSelection(gen.length());
                Toast.makeText(this, "🎲 تم توليد كلمة سر قوية (14 حرف)", Toast.LENGTH_SHORT).show();
            }), fap);

            formActs.addView(clipBtn("💾 حفظ في الخزنة", Color.rgb(34, 197, 94), d, v -> {
                String s = site.getText().toString().trim();
                String p = pass.getText().toString();
                if (s.isEmpty() || p.isEmpty()) { Toast.makeText(this, "اكتب الموقع وكلمة السر", Toast.LENGTH_SHORT).show(); return; }
                String dom = s.toLowerCase().replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
                int sl = dom.indexOf('/'); if (sl > 0) dom = dom.substring(0, sl);
                boolean looksDomain = dom.contains(".") && !dom.contains(" ");
                VaultStore.upsert(this, s, looksDomain ? "" : s, looksDomain ? dom : "", user.getText().toString().trim(), p);
                addMode[0] = false; hideImeNow(pass); rerender.run();
            }), fap);
            form.addView(formActs);

            LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            fp.setMargins((int)(2*d), (int)(2*d), (int)(2*d), (int)(6*d));
            root.addView(form, fp);
        }

        List<VaultStore.Entry> all = VaultStore.list(this);
        if (all.isEmpty()) {
            TextView em = new TextView(this);
            em.setText("الخزنة فاضية — لما تدخل إيميل وباسورد في أي تطبيق أو موقع هيسألك تحفظهم، أو ضيف حساب بإيدك");
            em.setTextColor(Color.GRAY); em.setTextSize(11.5f); em.setGravity(Gravity.CENTER);
            em.setPadding((int)(8*d), (int)(20*d), (int)(8*d), (int)(20*d));
            root.addView(em);
        }
        for (final VaultStore.Entry e : all) {
            // ---- Inline Edit Form for this Vault account ----
            if (e.id != null && e.id.equals(editingVaultId[0])) {
                LinearLayout eForm = new LinearLayout(this);
                eForm.setOrientation(LinearLayout.VERTICAL);
                eForm.setPadding((int)(8*d), (int)(8*d), (int)(8*d), (int)(8*d));
                GradientDrawable eb = new GradientDrawable();
                eb.setColor(Color.argb(185, 30, 41, 59)); eb.setCornerRadius(12 * d);
                eb.setStroke((int)(1.5f * d), Color.rgb(250, 204, 21));
                eForm.setBackground(eb);

                final EditText eSite = clipInput("الموقع أو التطبيق", false, false, d);
                eSite.setText(e.label);
                final EditText eUser = clipInput("الإيميل / اسم المستخدم", false, false, d);
                eUser.setText(e.user);
                final EditText ePass = clipInput("كلمة السر", false, false, d);
                ePass.setText(e.pass);
                ePass.setSelection(ePass.getText().length());

                LinearLayout.LayoutParams eip = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                eip.setMargins(0, 0, 0, (int)(5*d));
                eForm.addView(eSite, eip);
                eForm.addView(eUser, eip);
                eForm.addView(ePass, eip);

                LinearLayout eActs = new LinearLayout(this);
                eActs.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams eap = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                eap.setMargins((int)(2*d), (int)(2*d), (int)(2*d), 0);

                eActs.addView(clipBtn("🎲 توليد", Color.rgb(168, 85, 247), d, v -> {
                    triggerHaptic(16);
                    String gen = generateStrongPassword(14);
                    ePass.setText(gen);
                    ePass.setSelection(gen.length());
                    Toast.makeText(this, "🎲 تم توليد كلمة سر جديدة", Toast.LENGTH_SHORT).show();
                }), eap);

                eActs.addView(clipBtn("💾 حفظ", Color.rgb(34, 197, 94), d, v -> {
                    String s = eSite.getText().toString().trim();
                    String p = ePass.getText().toString();
                    if (s.isEmpty() || p.isEmpty()) { Toast.makeText(this, "اكتب الموقع وكلمة السر", Toast.LENGTH_SHORT).show(); return; }
                    String dom = s.toLowerCase().replaceFirst("^https?://", "").replaceFirst("^www\\.", "");
                    int sl = dom.indexOf('/'); if (sl > 0) dom = dom.substring(0, sl);
                    boolean looksDomain = dom.contains(".") && !dom.contains(" ");
                    VaultStore.updateEntry(this, e.id, s, looksDomain ? "" : s, looksDomain ? dom : "", eUser.getText().toString().trim(), p);
                    editingVaultId[0] = null;
                    hideImeNow(ePass);
                    Toast.makeText(this, "✅ تم تحديث الحساب", Toast.LENGTH_SHORT).show();
                    rerender.run();
                }), eap);

                eActs.addView(clipBtn("✖ إلغاء", Color.rgb(100, 116, 139), d, v -> {
                    editingVaultId[0] = null;
                    hideImeNow(ePass);
                    rerender.run();
                }), eap);
                eForm.addView(eActs);

                LinearLayout.LayoutParams efp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                efp.setMargins((int)(2*d), (int)(3*d), (int)(2*d), (int)(3*d));
                root.addView(eForm, efp);
                continue;
            }

            LinearLayout cardWrap = new LinearLayout(this);
            cardWrap.setOrientation(LinearLayout.VERTICAL);
            cardWrap.setPadding((int)(10*d), (int)(7*d), (int)(6*d), (int)(7*d));
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(Color.argb(155, 30, 41, 59)); rb.setCornerRadius(12 * d);
            rb.setStroke((int) d, Color.argb(65, Color.red(color), Color.green(color), Color.blue(color)));
            cardWrap.setBackground(rb);

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView t1 = new TextView(this);
            t1.setText("🔐 " + e.label); t1.setTextColor(Color.WHITE); t1.setTextSize(13f); t1.setTypeface(null, Typeface.BOLD);
            t1.setSingleLine(true); t1.setEllipsize(TextUtils.TruncateAt.END);
            TextView t2 = new TextView(this);
            t2.setText(e.user.isEmpty() ? "(بدون اسم مستخدم)" : e.user); t2.setTextColor(Color.rgb(148, 163, 184)); t2.setTextSize(11.5f);
            t2.setSingleLine(true); t2.setEllipsize(TextUtils.TruncateAt.END);
            TextView t3 = new TextView(this);
            boolean vis = shown.contains(e.id);
            t3.setText(vis ? e.pass : "••••••••"); t3.setTextColor(Color.rgb(250, 204, 21)); t3.setTextSize(12f);
            t3.setSingleLine(true);
            if (Build.VERSION.SDK_INT >= 17) { t1.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); t2.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); t3.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START); }
            col.addView(t1); col.addView(t2); col.addView(t3);
            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView editBtn = new TextView(this);
            editBtn.setText("✏️"); editBtn.setTextSize(15.5f); editBtn.setAlpha(0.88f);
            editBtn.setPadding((int)(6*d), (int)(6*d), (int)(5*d), (int)(6*d));
            editBtn.setOnClickListener(v -> {
                triggerHaptic(14);
                addMode[0] = false;
                editingVaultId[0] = e.id;
                rerender.run();
            });
            row.addView(editBtn);

            TextView eye = new TextView(this);
            eye.setText(vis ? "🙈" : "👁"); eye.setTextSize(16.5f);
            eye.setPadding((int)(6*d), (int)(6*d), (int)(5*d), (int)(6*d));
            eye.setOnClickListener(v -> { triggerHaptic(12); if (!shown.remove(e.id)) shown.add(e.id); rerender.run(); });
            row.addView(eye);

            TextView del = new TextView(this);
            del.setText("✖"); del.setTextSize(15f); del.setTextColor(red);
            del.setPadding((int)(6*d), (int)(6*d), (int)(6*d), (int)(6*d));
            del.setOnClickListener(v -> { triggerHaptic(18); VaultStore.delete(this, e.id); shown.remove(e.id); rerender.run(); });
            row.addView(del);

            cardWrap.addView(row);

            // ---- One-tap Copy & Direct Paste buttons (Username + Password) ----
            LinearLayout quickBar = new LinearLayout(this);
            quickBar.setOrientation(LinearLayout.HORIZONTAL);
            quickBar.setPadding(0, (int)(6*d), 0, 0);
            LinearLayout.LayoutParams qbp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            qbp.setMargins((int)(2*d), 0, (int)(2*d), 0);

            if (e.user != null && !e.user.trim().isEmpty()) {
                TextView pasteUserBtn = clipBtn("👤 نسخ/لصق المستخدم", color, d, v -> {
                    triggerHaptic(18);
                    pasteVaultField(e.user, "اسم المستخدم");
                });
                pasteUserBtn.setTextSize(10f);
                pasteUserBtn.setPadding((int)(6*d), (int)(5*d), (int)(6*d), (int)(5*d));
                quickBar.addView(pasteUserBtn, qbp);
            }

            TextView pastePassBtn = clipBtn("🔑 نسخ/لصق كلمة السر", Color.rgb(16, 185, 129), d, v -> {
                triggerHaptic(18);
                pasteVaultField(e.pass, "كلمة السر");
            });
            pastePassBtn.setTextSize(10f);
            pastePassBtn.setPadding((int)(6*d), (int)(5*d), (int)(6*d), (int)(5*d));
            quickBar.addView(pastePassBtn, qbp);

            cardWrap.addView(quickBar);

            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rp.setMargins((int)(2*d), (int)(3*d), (int)(2*d), (int)(3*d));
            root.addView(cardWrap, rp);

            String searchKey = ((e.label == null ? "" : e.label) + " " + (e.domain == null ? "" : e.domain) + " " + (e.pkg == null ? "" : e.pkg) + " " + (e.user == null ? "" : e.user)).toLowerCase();
            vaultRowViews.add(cardWrap);
            vaultRowSearchKeys.add(searchKey);
            if (!vaultQuery.isEmpty() && !searchKey.contains(vaultQuery)) {
                cardWrap.setVisibility(View.GONE);
            }
        }
        TextView hint = new TextView(this);
        hint.setText("🔒 مشفّرة بمفتاح جوه الموبايل (Android Keystore) • مفيش إنترنت نهائي • مبتتحطش في النسخ الاحتياطي");
        hint.setTextColor(Color.argb(150, 148, 163, 184)); hint.setTextSize(9.5f); hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, (int)(6*d), 0, (int)(4*d));
        root.addView(hint);
    }

    private void copyToClipboardAndToast(String text, String toastMsg) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("TekaHand", text));
                Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {}
    }

    private void showContactContextMenu(final String name, final String phone, View anchorView, int tabColor) {
        removeAppContextMenuImmediate();
        final float d = realDm().density;
        final DisplayMetrics metrics = realDm();
        final int screenW = metrics.widthPixels;
        final int screenH = metrics.heightPixels;
        final int tR = Color.red(tabColor), tG = Color.green(tabColor), tB = Color.blue(tabColor);

        int[] loc = new int[2];
        anchorView.getLocationOnScreen(loc);
        int anchorCenterX = loc[0] + (anchorView.getWidth() / 2);
        int anchorTopY = loc[1];
        int anchorBottomY = loc[1] + anchorView.getHeight();

        final android.widget.FrameLayout overlay = new android.widget.FrameLayout(this);
        overlay.setBackgroundColor(Color.TRANSPARENT);
        overlay.setOnClickListener(v -> removeAppContextMenuImmediate());

        final LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding((int)(8 * d), (int)(8 * d), (int)(8 * d), (int)(8 * d));
        if (Build.VERSION.SDK_INT >= 17) menu.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable menuBg = new GradientDrawable();
        menuBg.setColor(Color.argb(248, 15, 23, 42));
        menuBg.setCornerRadius(16 * d);
        menuBg.setStroke((int)(1.3f * d), Color.argb(210, tR, tG, tB));
        menu.setBackground(menuBg);
        menu.setElevation(14 * d);
        menu.setOnClickListener(v -> {});

        TextView headTv = new TextView(this);
        headTv.setText(name + "\n" + phone);
        headTv.setTextColor(Color.WHITE);
        headTv.setTextSize(11.5f);
        headTv.setTypeface(null, Typeface.BOLD);
        headTv.setMaxLines(2);
        headTv.setEllipsize(TextUtils.TruncateAt.END);
        headTv.setPadding((int)(6 * d), (int)(4 * d), (int)(6 * d), (int)(6 * d));
        menu.addView(headTv);

        View div = new View(this);
        div.setBackgroundColor(Color.argb(55, 255, 255, 255));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int)(1 * d));
        dlp.setMargins(0, 0, 0, (int)(4 * d));
        menu.addView(div, dlp);

        TextView waBtn = new TextView(this);
        waBtn.setText("💬 شات واتساب");
        waBtn.setTextColor(Color.rgb(52, 211, 153));
        waBtn.setTextSize(12f);
        waBtn.setTypeface(null, Typeface.BOLD);
        waBtn.setPadding((int)(8 * d), (int)(8 * d), (int)(8 * d), (int)(8 * d));
        waBtn.setOnClickListener(v -> {
            triggerHaptic(18);
            removeAppContextMenuImmediate();
            if (!isPanelPinned) closeFloatingQuickPanel();
            openWhatsAppForPhone(phone);
        });
        menu.addView(waBtn);

        TextView callBtn = new TextView(this);
        callBtn.setText("📞 اتصال مباشر");
        callBtn.setTextColor(Color.WHITE);
        callBtn.setTextSize(12f);
        callBtn.setTypeface(null, Typeface.BOLD);
        callBtn.setPadding((int)(8 * d), (int)(8 * d), (int)(8 * d), (int)(8 * d));
        callBtn.setOnClickListener(v -> {
            triggerHaptic(18);
            removeAppContextMenuImmediate();
            if (!isPanelPinned) closeFloatingQuickPanel();
            dialOrCallContact(phone);
        });
        menu.addView(callBtn);

        TextView copyBtn = new TextView(this);
        copyBtn.setText("📋 نسخ الرقم");
        copyBtn.setTextColor(Color.rgb(148, 163, 184));
        copyBtn.setTextSize(12f);
        copyBtn.setTypeface(null, Typeface.BOLD);
        copyBtn.setPadding((int)(8 * d), (int)(8 * d), (int)(8 * d), (int)(8 * d));
        copyBtn.setOnClickListener(v -> {
            triggerHaptic(14);
            removeAppContextMenuImmediate();
            copyToClipboardAndToast(phone, "تم نسخ الرقم: " + phone);
        });
        menu.addView(copyBtn);

        int menuW = (int)(178 * d);
        menu.measure(
                View.MeasureSpec.makeMeasureSpec(menuW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST));
        int menuH = menu.getMeasuredHeight();
        int posX = Math.max((int)(10 * d), Math.min(screenW - menuW - (int)(10 * d), anchorCenterX - (menuW / 2)));
        int posY = anchorTopY - menuH - (int)(6 * d);
        if (posY < (int)(28 * d)) {
            posY = Math.min(screenH - menuH - (int)(16 * d), anchorBottomY + (int)(6 * d));
        }

        android.widget.FrameLayout.LayoutParams mLp = new android.widget.FrameLayout.LayoutParams(menuW, LinearLayout.LayoutParams.WRAP_CONTENT);
        mLp.leftMargin = posX;
        mLp.topMargin = posY;
        overlay.addView(menu, mLp);

        WindowManager.LayoutParams wmParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        appContextMenuOverlay = overlay;
        addOverlayView(appContextMenuOverlay, wmParams);
    }


    /* ===== hide the panel while the system shade is open, restore when it closes ===== */
    private boolean panelHiddenForShade = false;

    private void setPanelTouchable(boolean touchable) {
        try {
            View ov = floatingPanelOverlay;
            if (ov == null || windowManager == null) return;
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) ov.getLayoutParams();
            if (lp == null) return;
            if (touchable) lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            else lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            windowManager.updateViewLayout(ov, lp);
        } catch (Throwable ignored) {}
    }

    private boolean shadeSeenOpen = false;
    private static volatile EdgeOverlayService liveInstance = null;

    public static boolean isWaitingForShade() {
        EdgeOverlayService s = liveInstance;
        return s != null && s.panelHiddenForShade;
    }

    /** Called from the accessibility service the instant the system shade is gone (window change event). */
    public static void onShadeClosedEvent() {
        final EdgeOverlayService s = liveInstance;
        if (s == null) return;
        s.mainHandler.post(() -> { if (s.panelHiddenForShade && s.shadeSeenOpen) s.restorePanelAfterShade(); });
    }

    /** Called from the accessibility service when the system shade shows up. */
    public static void onShadeOpenedEvent() {
        final EdgeOverlayService s = liveInstance;
        if (s == null) return;
        s.mainHandler.post(() -> { if (s.panelHiddenForShade) s.shadeSeenOpen = true; });
    }

    private void hidePanelForShade() {
        if (floatingPanelOverlay == null || panelHiddenForShade) return;
        panelHiddenForShade = true;
        shadeSeenOpen = false;
        liveInstance = this;
        setPanelTouchable(false);
        floatingPanelOverlay.setVisibility(View.INVISIBLE);
        // Fast watcher (60ms): the panel comes back almost instantly after you push the shade up by hand,
        // no need to press the button again. Events from the accessibility service make it even faster.
        final long t0 = android.os.SystemClock.uptimeMillis();
        mainHandler.postDelayed(new Runnable() {
            int closedStreak = 0;
            @Override public void run() {
                if (!panelHiddenForShade) return;
                long el = android.os.SystemClock.uptimeMillis() - t0;
                boolean open = GestureAccessibilityService.instance != null && GestureAccessibilityService.instance.isSystemUiActive();
                if (open) { shadeSeenOpen = true; closedStreak = 0; }
                else closedStreak++;
                // closed after having been open => restore now; never opened at all => give up after 1.6s
                if ((shadeSeenOpen && closedStreak >= 1) || (!shadeSeenOpen && el > 1600) || el > 120000) { restorePanelAfterShade(); }
                else mainHandler.postDelayed(this, 60);
            }
        }, 200);
    }

    private void restorePanelAfterShade() {
        if (!panelHiddenForShade) return;
        panelHiddenForShade = false;
        shadeSeenOpen = false;
        if (floatingPanelOverlay != null) {
            setPanelTouchable(true);
            floatingPanelOverlay.setVisibility(View.VISIBLE);
        }
    }

    private boolean shouldClosePanelBeforeToggle(String code) {
        return "SCREENSHOT".equals(code) || "TOUCH_LOCK".equals(code) || "LOCK_SCREEN".equals(code) || "BANK_MODE".equals(code);
    }

    private boolean isSafetyConfirmEnabled() {
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            JSONObject cfg = new JSONObject(prefs.getString("config", "{}"));
            return cfg.optBoolean("toggleSafetyConfirm", false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void openSystemToggleDeepSettings(String code) {
        if (code == null) return;
        try {
            Intent target = null;
            switch (code) {
                case "RINGER_TOGGLE":
                case "VOLUME_PANEL":
                    target = new Intent(Settings.ACTION_SOUND_SETTINGS);
                    break;
                case "DND_MODE":
                    target = Build.VERSION.SDK_INT >= 23
                            ? new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                            : new Intent(Settings.ACTION_SOUND_SETTINGS);
                    break;
                case "WIFI_PANEL":
                    target = new Intent(Settings.ACTION_WIFI_SETTINGS);
                    break;
                case "MOBILE_DATA":
                case "DATA_SAVER":
                    target = new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS);
                    break;
                case "HOTSPOT":
                    target = new Intent();
                    target.setClassName("com.android.settings", "com.android.settings.TetherSettings");
                    break;
                case "AIRPLANE_MODE":
                    target = new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS);
                    break;
                case "LOCATION":
                    target = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                    break;
                case "NFC":
                    target = new Intent(Settings.ACTION_NFC_SETTINGS);
                    break;
                case "CAST_SCREEN":
                    target = new Intent(Settings.ACTION_CAST_SETTINGS);
                    break;
                case "BT_SETTINGS":
                    target = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                    break;
                case "AUTO_ROTATE":
                case "AUTO_BRIGHTNESS":
                case "DISPLAY_SETTINGS":
                case "DARK_MODE":
                case "NIGHT_LIGHT":
                case "KEEP_SCREEN_ON":
                    target = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
                    break;
                case "BATTERY_SAVER":
                    target = Build.VERSION.SDK_INT >= 22
                            ? new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                            : new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
                    break;
                case "LOCK_SCREEN":
                    target = new Intent(Settings.ACTION_SECURITY_SETTINGS);
                    break;
                case "NOTIFICATIONS":
                case "QUICK_SETTINGS":
                    target = Build.VERSION.SDK_INT >= 26
                            ? new Intent(Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS)
                            : new Intent(Settings.ACTION_SETTINGS);
                    break;
                case "SPLIT_SCREEN":
                case "LAST_APP":
                case "RECENTS":
                    target = new Intent(Settings.ACTION_APPLICATION_SETTINGS);
                    break;
                default:
                    target = new Intent(Settings.ACTION_SETTINGS);
                    break;
            }
            if (!isPanelPinned) closeFloatingQuickPanel();
            startActivityReliably(target);
        } catch (Throwable t) {
            try { startActivityReliably(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) {}
        }
    }

    private void removeTouchLockImmediate() {
        try {
            if (touchLockOverlay != null) {
                removeOverlayView(touchLockOverlay);
                touchLockOverlay = null;
            }
        } catch (Throwable ignored) {
            touchLockOverlay = null;
        }
    }

    private void activateTouchLockOverlay() {
        if (windowManager == null) return;
        closeFloatingQuickPanel();
        removeTouchLockImmediate();
        try {
            final float d = realDm().density;
            final android.widget.FrameLayout shield = new android.widget.FrameLayout(this);
            shield.setBackgroundColor(Color.argb(12, 0, 0, 0));

            final LinearLayout unlockPill = new LinearLayout(this);
            unlockPill.setOrientation(LinearLayout.HORIZONTAL);
            unlockPill.setGravity(Gravity.CENTER_VERTICAL);
            unlockPill.setPadding((int)(12 * d), (int)(8 * d), (int)(12 * d), (int)(8 * d));
            final GradientDrawable pillBg = new GradientDrawable();
            pillBg.setColor(Color.argb(175, 15, 23, 42));
            pillBg.setCornerRadius(999 * d);
            pillBg.setStroke((int)(1.2f * d), Color.argb(180, 244, 63, 94));
            unlockPill.setBackground(pillBg);
            unlockPill.setAlpha(0.62f);

            final TextView pillTv = new TextView(this);
            pillTv.setText("🛡️ اضغط مطوّلاً لفك القفل");
            pillTv.setTextColor(Color.WHITE);
            pillTv.setTextSize(11f);
            pillTv.setTypeface(null, Typeface.BOLD);
            unlockPill.addView(pillTv);

            android.widget.FrameLayout.LayoutParams plp = new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.START
            );
            plp.setMargins((int)(14 * d), (int)(38 * d), (int)(14 * d), (int)(14 * d));
            shield.addView(unlockPill, plp);

            final Runnable[] fadeRunnable = new Runnable[1];
            fadeRunnable[0] = () -> {
                if (touchLockOverlay == shield) {
                    unlockPill.animate().alpha(0.35f).setDuration(400).start();
                }
            };

            final Runnable[] unlockTimer = new Runnable[1];
            unlockTimer[0] = () -> {
                if (touchLockOverlay == shield) {
                    triggerHaptic(32);
                    removeTouchLockImmediate();
                    Toast.makeText(EdgeOverlayService.this, "🔓 تم فك قفل اللمس", Toast.LENGTH_SHORT).show();
                }
            };

            unlockPill.setOnTouchListener((v, ev) -> {
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) {
                    mainHandler.removeCallbacks(fadeRunnable[0]);
                    unlockPill.animate().cancel();
                    unlockPill.setAlpha(1f);
                    pillBg.setColor(Color.argb(230, 225, 29, 72));
                    pillTv.setText("⏳ استمر بالضغط لفك القفل...");
                    triggerHaptic(16);
                    mainHandler.removeCallbacks(unlockTimer[0]);
                    mainHandler.postDelayed(unlockTimer[0], 1400L);
                    return true;
                } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                    mainHandler.removeCallbacks(unlockTimer[0]);
                    if (touchLockOverlay == shield) {
                        pillBg.setColor(Color.argb(175, 15, 23, 42));
                        pillTv.setText("🛡️ اضغط مطوّلاً لفك القفل");
                        mainHandler.postDelayed(fadeRunnable[0], 2200L);
                    }
                    return true;
                }
                return true;
            });

            shield.setOnTouchListener((v, ev) -> {
                if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    mainHandler.removeCallbacks(fadeRunnable[0]);
                    unlockPill.animate().cancel();
                    unlockPill.setAlpha(1f);
                    mainHandler.postDelayed(fadeRunnable[0], 2200L);
                }
                return true;
            });

            int ovType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    : WindowManager.LayoutParams.TYPE_PHONE;
            int flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
            if (keepScreenOnActive) {
                flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
            }
            WindowManager.LayoutParams wmLp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    ovType,
                    flags,
                    PixelFormat.TRANSLUCENT
            );
            touchLockOverlay = shield;
            addOverlayView(shield, wmLp);
            mainHandler.postDelayed(fadeRunnable[0], 2600L);
            Toast.makeText(this, "🛡️ تم تفعيل قفل اللمس — اضغط مطوّلاً على الزر العلوي لفك القفل", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            touchLockOverlay = null;
            Toast.makeText(this, "تعذر تفعيل قفل اللمس", Toast.LENGTH_SHORT).show();
        }
    }

    private void executeSystemToggle(String code) {
        if (code == null) return;
        if ((code.equals("NOTIFICATIONS") || code.equals("QUICK_SETTINGS") || code.equals("TOGGLE_NOTIFICATIONS")) && floatingPanelOverlay != null) {
            hidePanelForShade();
            final String c = code;
            mainHandler.postDelayed(() -> {
                if (GestureAccessibilityService.instance != null) GestureAccessibilityService.instance.executeSystemAction(c);
            }, 40);
            return;
        }
        switch (code) {
            case "FLASHLIGHT":
                toggleFlashlight();
                Toast.makeText(this, torchOn ? "🔦 تم تشغيل الكشاف" : "🔦 تم إطفاء الكشاف", Toast.LENGTH_SHORT).show();
                if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                break;
            case "RINGER_TOGGLE":
                try {
                    android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (am != null) {
                        int cur = am.getRingerMode();
                        int next = (cur == android.media.AudioManager.RINGER_MODE_NORMAL)
                                ? android.media.AudioManager.RINGER_MODE_VIBRATE
                                : (cur == android.media.AudioManager.RINGER_MODE_VIBRATE
                                        ? android.media.AudioManager.RINGER_MODE_SILENT
                                        : android.media.AudioManager.RINGER_MODE_NORMAL);
                        try {
                            am.setRingerMode(next);
                        } catch (SecurityException se) {
                            next = (cur == android.media.AudioManager.RINGER_MODE_NORMAL)
                                    ? android.media.AudioManager.RINGER_MODE_VIBRATE
                                    : android.media.AudioManager.RINGER_MODE_NORMAL;
                            am.setRingerMode(next);
                        }
                        String lbl = next == android.media.AudioManager.RINGER_MODE_NORMAL ? "🔊 وضع الرنين العام"
                                : (next == android.media.AudioManager.RINGER_MODE_VIBRATE ? "📳 وضع الاهتزاز" : "🔇 الوضع الصامت");
                        Toast.makeText(this, lbl, Toast.LENGTH_SHORT).show();
                        if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                    }
                } catch (Throwable t) {
                    Toast.makeText(this, "تعذر تغيير وضع الصوت", Toast.LENGTH_SHORT).show();
                }
                break;
            case "VOLUME_PANEL":
                try {
                    android.media.AudioManager amVol = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (amVol != null) {
                        amVol.adjustVolume(android.media.AudioManager.ADJUST_SAME, android.media.AudioManager.FLAG_SHOW_UI);
                    }
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_SOUND_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            case "AUTO_ROTATE":
                try {
                    if (Build.VERSION.SDK_INT >= 23 && !Settings.System.canWrite(this)) {
                        Toast.makeText(this, "فعّل إذن تعديل إعدادات النظام لتبديل التدوير تلقائياً", Toast.LENGTH_LONG).show();
                        if (!isPanelPinned) closeFloatingQuickPanel();
                        Intent ws = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()));
                        startActivityReliably(ws);
                        return;
                    }
                    boolean nextRot = !isAutoRotateEnabled();
                    Settings.System.putInt(getContentResolver(), Settings.System.ACCELEROMETER_ROTATION, nextRot ? 1 : 0);
                    Toast.makeText(this, nextRot ? "🔄 تم تفعيل تدوير الشاشة التلقائي" : "🔒 تم قفل تدوير الشاشة", Toast.LENGTH_SHORT).show();
                    if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            case "AUTO_BRIGHTNESS":
                try {
                    if (Build.VERSION.SDK_INT >= 23 && !Settings.System.canWrite(this)) {
                        Toast.makeText(this, "فعّل إذن تعديل إعدادات النظام للتحكم بالسطوع", Toast.LENGTH_LONG).show();
                        if (!isPanelPinned) closeFloatingQuickPanel();
                        Intent ws = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()));
                        startActivityReliably(ws);
                        return;
                    }
                    boolean nextAb = !isAutoBrightnessEnabled();
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE,
                            nextAb ? Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC : Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    Toast.makeText(this, nextAb ? "🔆 تم تفعيل السطوع التلقائي" : "☀️ تم التحويل للسطوع اليدوي", Toast.LENGTH_SHORT).show();
                    if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            case "DND_MODE":
                try {
                    if (Build.VERSION.SDK_INT >= 23) {
                        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                        if (nm != null && nm.isNotificationPolicyAccessGranted()) {
                            boolean nextDnd = !isDndEnabledNow();
                            nm.setInterruptionFilter(nextDnd
                                    ? NotificationManager.INTERRUPTION_FILTER_PRIORITY
                                    : NotificationManager.INTERRUPTION_FILTER_ALL);
                            Toast.makeText(this, nextDnd ? "⛔ تم تفعيل عدم الإزعاج" : "🔔 تم إيقاف عدم الإزعاج", Toast.LENGTH_SHORT).show();
                            if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                            return;
                        }
                        if (!isPanelPinned) closeFloatingQuickPanel();
                        try {
                            startActivityReliably(new Intent("android.settings.ZEN_MODE_PRIORITY_SETTINGS"));
                        } catch (Throwable t2) {
                            startActivityReliably(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                        }
                        return;
                    }
                    startActivityReliably(new Intent(Settings.ACTION_SOUND_SETTINGS));
                } catch (Throwable ignored) {}
                break;
            case "KEEP_SCREEN_ON":
                cycleKeepScreenOnTimer();
                if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                break;
            case "TOUCH_LOCK":
                activateTouchLockOverlay();
                break;
            case "BANK_MODE":
                if (bankModeActive) exitBankMode(true);
                else enterBankMode(null);
                break;
            case "AIRPLANE_MODE":
                try { startActivityReliably(new Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)); } catch (Throwable ignored) {}
                break;
            case "LOCATION":
                try { startActivityReliably(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)); } catch (Throwable ignored) {}
                break;
            case "NFC":
                try { startActivityReliably(new Intent(Settings.ACTION_NFC_SETTINGS)); }
                catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); } catch (Throwable ignored) {} }
                break;
            case "CAST_SCREEN":
                try { startActivityReliably(new Intent(Settings.ACTION_CAST_SETTINGS)); }
                catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); } catch (Throwable ignored) {} }
                break;
            case "NIGHT_LIGHT":
                try {
                    if (Build.VERSION.SDK_INT >= 29) {
                        startActivityReliably(new Intent(Settings.ACTION_NIGHT_DISPLAY_SETTINGS));
                    } else {
                        startActivityReliably(new Intent(Settings.ACTION_DISPLAY_SETTINGS));
                    }
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            case "DATA_SAVER":
                try {
                    if (Build.VERSION.SDK_INT >= 24) {
                        startActivityReliably(new Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS, Uri.parse("package:" + getPackageName())));
                    } else {
                        startActivityReliably(new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS));
                    }
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            case "MEDIA_PLAY_PAUSE":
            case "MEDIA_NEXT":
            case "MEDIA_PREV": {
                try {
                    android.media.AudioManager amMedia = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    int keyCode = "MEDIA_PLAY_PAUSE".equals(code) ? android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                            : ("MEDIA_NEXT".equals(code) ? android.view.KeyEvent.KEYCODE_MEDIA_NEXT : android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS);
                    if (amMedia != null) {
                        long nowEv = android.os.SystemClock.uptimeMillis();
                        amMedia.dispatchMediaKeyEvent(new android.view.KeyEvent(nowEv, nowEv, android.view.KeyEvent.ACTION_DOWN, keyCode, 0));
                        amMedia.dispatchMediaKeyEvent(new android.view.KeyEvent(nowEv, nowEv, android.view.KeyEvent.ACTION_UP, keyCode, 0));
                    }
                } catch (Throwable ignored) {}
                break;
            }
            case "MEDIA_MUTE": {
                try {
                    android.media.AudioManager amMute = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (amMute != null) {
                        int curV = amMute.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
                        int maxV = Math.max(1, amMute.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
                        if (curV > 0) {
                            lastSavedMediaVolume = curV;
                            amMute.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, 0, 0);
                            Toast.makeText(this, "🔇 تم كتم صوت الوسائط", Toast.LENGTH_SHORT).show();
                        } else {
                            int restore = lastSavedMediaVolume > 0 ? lastSavedMediaVolume : Math.max(1, maxV / 2);
                            amMute.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, restore, 0);
                            Toast.makeText(this, "🎵 تم استعادة صوت الوسائط", Toast.LENGTH_SHORT).show();
                        }
                        if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                        if (folderPopupCard != null && activePopupRefresh != null) activePopupRefresh.run();
                    }
                } catch (Throwable ignored) {}
                break;
            }
            case "SCREEN_RECORD": {
                try {
                    PackageManager pmRec = getPackageManager();
                    Intent recIntent = pmRec.getLaunchIntentForPackage("com.miui.screenrecorder");
                    if (recIntent == null) {
                        recIntent = new Intent();
                        recIntent.setClassName("com.miui.screenrecorder", "com.miui.screenrecorder.activity.ScreenRecorderHomeActivity");
                    }
                    startActivityReliably(recIntent);
                } catch (Throwable t1) {
                    if (GestureAccessibilityService.instance != null) {
                        hidePanelForShade();
                        mainHandler.postDelayed(() -> GestureAccessibilityService.instance.executeSystemAction("QUICK_SETTINGS"), 50);
                    }
                    Toast.makeText(this, "🎥 اختر مسجل الشاشة من مركز التحكم", Toast.LENGTH_SHORT).show();
                }
                break;
            }
            case "CLOCK_ALARM": {
                try {
                    Intent alarm = new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS);
                    startActivityReliably(alarm);
                } catch (Throwable t) {
                    try {
                        Intent miClock = getPackageManager().getLaunchIntentForPackage("com.android.deskclock");
                        if (miClock != null) startActivityReliably(miClock);
                    } catch (Throwable ignored) {}
                }
                break;
            }
            case "ONE_HANDED": {
                try {
                    Intent oh = new Intent();
                    oh.setClassName("com.android.settings", "com.android.settings.Settings$OneHandedSettingsActivity");
                    startActivityReliably(oh);
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            }
            case "STORAGE_SETTINGS": {
                try { startActivityReliably(new Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)); }
                catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) {} }
                break;
            }
            case "APP_MANAGER": {
                try { startActivityReliably(new Intent(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)); }
                catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_APPLICATION_SETTINGS)); } catch (Throwable ignored) {} }
                break;
            }
            case "SYSTEM_SETTINGS": {
                try { startActivityReliably(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) {}
                break;
            }
            case "VIBRATE_MODE": {
                try {
                    android.media.AudioManager amVib = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
                    if (amVib != null) {
                        boolean currentlyVib = amVib.getRingerMode() == android.media.AudioManager.RINGER_MODE_VIBRATE;
                        int nextMode = currentlyVib
                                ? android.media.AudioManager.RINGER_MODE_NORMAL
                                : android.media.AudioManager.RINGER_MODE_VIBRATE;
                        amVib.setRingerMode(nextMode);
                        Toast.makeText(this, currentlyVib ? "🔊 تم التحويل لوضع الرنين" : "📳 تم تفعيل وضع الاهتزاز", Toast.LENGTH_SHORT).show();
                        if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                        if (folderPopupCard != null && activePopupRefresh != null) activePopupRefresh.run();
                    }
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_SOUND_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            }
            case "SCANNER": {
                boolean opened = false;
                String[] scanPkgs = new String[]{"com.xiaomi.scanner", "com.miui.scanner", "com.google.ar.lens"};
                for (String sp : scanPkgs) {
                    try {
                        Intent si = getPackageManager().getLaunchIntentForPackage(sp);
                        if (si != null) { startActivityReliably(si); opened = true; break; }
                    } catch (Throwable ignored) {}
                }
                if (!opened) {
                    try { startActivityReliably(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); }
                    catch (Throwable t) { Toast.makeText(this, "تعذر فتح الماسح", Toast.LENGTH_SHORT).show(); }
                }
                break;
            }
            case "QUICK_SHARE": {
                boolean opened = false;
                String[][] qsTargets = new String[][]{
                        {"com.google.android.gms", "com.google.android.gms.nearby.sharing.SettingsActivity"},
                        {"com.google.android.gms", "com.google.android.gms.nearby.sharing.ReceiveSurfaceActivity"},
                        {"com.miui.mishare.connectivity", "com.miui.mishare.app.view.MiShareActivity"}
                };
                for (String[] tgt : qsTargets) {
                    try {
                        Intent qi = new Intent();
                        qi.setClassName(tgt[0], tgt[1]);
                        startActivityReliably(qi);
                        opened = true;
                        break;
                    } catch (Throwable ignored) {}
                }
                if (!opened) {
                    try { startActivityReliably(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); }
                    catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) {} }
                }
                break;
            }
            case "FLOATING_WINDOW": {
                List<String> recents = GestureAccessibilityService.getRecentPackages(this);
                if (!recents.isEmpty()) {
                    if (!isPanelPinned) closeFloatingQuickPanel();
                    launchPackageFreeform(recents.get(0));
                } else {
                    try {
                        Intent fi = new Intent();
                        fi.setClassName("com.miui.freeform", "com.miui.freeform.FreeformSettingsActivity");
                        startActivityReliably(fi);
                    } catch (Throwable t) {
                        Toast.makeText(this, "اضغط مطوّلاً على أي تطبيق ← نافذة عائمة", Toast.LENGTH_SHORT).show();
                    }
                }
                break;
            }
            case "MI_REMOTE": {
                try {
                    Intent mr = getPackageManager().getLaunchIntentForPackage("com.duokan.phone.remotecontroller");
                    if (mr != null) startActivityReliably(mr);
                    else Toast.makeText(this, "تطبيق ريموت Mi غير مثبت", Toast.LENGTH_SHORT).show();
                } catch (Throwable t) { Toast.makeText(this, "تعذر فتح ريموت Mi", Toast.LENGTH_SHORT).show(); }
                break;
            }
            case "TV_REMOTE": {
                boolean opened = false;
                String[] tvPkgs = new String[]{"com.google.android.videos", "com.xiaomi.mitv.phone.tvassistant", "com.duokan.phone.remotecontroller"};
                for (String tp : tvPkgs) {
                    try {
                        Intent ti = getPackageManager().getLaunchIntentForPackage(tp);
                        if (ti != null) { startActivityReliably(ti); opened = true; break; }
                    } catch (Throwable ignored) {}
                }
                if (!opened) Toast.makeText(this, "تطبيق التحكم بالتلفزيون غير مثبت", Toast.LENGTH_SHORT).show();
                break;
            }
            case "PERFORMANCE_MODE": {
                boolean opened = false;
                String[][] pmTargets = new String[][]{
                        {"com.miui.securitycenter", "com.miui.powercenter.PowerMainActivity"},
                        {"com.miui.powerkeeper", "com.miui.powerkeeper.ui.PowerKeeperSettingsActivity"}
                };
                for (String[] tgt : pmTargets) {
                    try {
                        Intent pi = new Intent();
                        pi.setClassName(tgt[0], tgt[1]);
                        startActivityReliably(pi);
                        opened = true;
                        break;
                    } catch (Throwable ignored) {}
                }
                if (!opened) {
                    try { startActivityReliably(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)); }
                    catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) {} }
                }
                break;
            }
            case "ULTRA_BATTERY": {
                boolean opened = false;
                String[][] ubTargets = new String[][]{
                        {"com.miui.securitycenter", "com.miui.powercenter.savemode.ExtremePowerSaveActivity"},
                        {"com.miui.securitycenter", "com.miui.powercenter.PowerMainActivity"}
                };
                for (String[] tgt : ubTargets) {
                    try {
                        Intent ui = new Intent();
                        ui.setClassName(tgt[0], tgt[1]);
                        startActivityReliably(ui);
                        opened = true;
                        break;
                    } catch (Throwable ignored) {}
                }
                if (!opened) {
                    try {
                        Intent bi = Build.VERSION.SDK_INT >= 22
                                ? new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                                : new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
                        startActivityReliably(bi);
                    } catch (Throwable ignored) {}
                }
                break;
            }
            case "FOCUS_MODE": {
                boolean opened = false;
                String[][] fmTargets = new String[][]{
                        {"com.google.android.apps.wellbeing", "com.google.android.apps.wellbeing.focusmode.settings.FocusModeSettingsActivity"},
                        {"com.google.android.apps.wellbeing", "com.google.android.apps.wellbeing.settings.TopLevelSettingsActivity"},
                        {"com.xiaomi.misettings", "com.xiaomi.misettings.usagestats.UsageStatsMainActivity"}
                };
                for (String[] tgt : fmTargets) {
                    try {
                        Intent fi = new Intent();
                        fi.setClassName(tgt[0], tgt[1]);
                        startActivityReliably(fi);
                        opened = true;
                        break;
                    } catch (Throwable ignored) {}
                }
                if (!opened) {
                    try {
                        Intent wb = getPackageManager().getLaunchIntentForPackage("com.google.android.apps.wellbeing");
                        if (wb != null) startActivityReliably(wb);
                        else startActivityReliably(new Intent(Settings.ACTION_SETTINGS));
                    } catch (Throwable ignored) {}
                }
                break;
            }
            case "DOLBY_ATMOS": {
                boolean opened = false;
                String[][] daTargets = new String[][]{
                        {"com.miui.misound", "com.miui.misound.HeadsetSettingsActivity"},
                        {"com.miui.misound", "com.miui.misound.MiSoundMainActivity"},
                        {"com.dolby.daxappui", "com.dolby.daxappui.MainActivity"}
                };
                for (String[] tgt : daTargets) {
                    try {
                        Intent di = new Intent();
                        di.setClassName(tgt[0], tgt[1]);
                        startActivityReliably(di);
                        opened = true;
                        break;
                    } catch (Throwable ignored) {}
                }
                if (!opened) {
                    try { startActivityReliably(new Intent(Settings.ACTION_SOUND_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            }
            case "SOUND_AMPLIFIER": {
                boolean opened = false;
                try {
                    Intent sa = getPackageManager().getLaunchIntentForPackage("com.google.android.accessibility.soundamplifier");
                    if (sa != null) { startActivityReliably(sa); opened = true; }
                } catch (Throwable ignored) {}
                if (!opened) {
                    try { startActivityReliably(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }
                    catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_SOUND_SETTINGS)); } catch (Throwable ignored) {} }
                }
                break;
            }
            case "AI_SUBTITLES": {
                boolean opened = false;
                String[][] aiTargets = new String[][]{
                        {"com.xiaomi.aiasst.vision", "com.xiaomi.aiasst.vision.ui.MainActivity"},
                        {"com.miui.aiasst", "com.miui.aiasst.ui.SubtitlesActivity"}
                };
                for (String[] tgt : aiTargets) {
                    try {
                        Intent ai = new Intent();
                        ai.setClassName(tgt[0], tgt[1]);
                        startActivityReliably(ai);
                        opened = true;
                        break;
                    } catch (Throwable ignored) {}
                }
                if (!opened) {
                    try { startActivityReliably(new Intent(Settings.ACTION_CAPTIONING_SETTINGS)); }
                    catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable ignored) {} }
                }
                break;
            }
            case "DEVICE_CONTROLS": {
                boolean opened = false;
                String[] homePkgs = new String[]{"com.xiaomi.smarthome", "com.google.android.apps.chromecast.app"};
                for (String hp : homePkgs) {
                    try {
                        Intent hi = getPackageManager().getLaunchIntentForPackage(hp);
                        if (hi != null) { startActivityReliably(hi); opened = true; break; }
                    } catch (Throwable ignored) {}
                }
                if (!opened) {
                    try { startActivityReliably(new Intent(Settings.ACTION_CAST_SETTINGS)); }
                    catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) {} }
                }
                break;
            }
            case "ACTIVE_APPS": {
                boolean opened = false;
                try {
                    Intent aa = new Intent();
                    aa.setClassName("com.miui.securitycenter", "com.miui.securityscan.ui.main.MainActivity");
                    startActivityReliably(aa);
                    opened = true;
                } catch (Throwable ignored) {}
                if (!opened) {
                    try { startActivityReliably(new Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)); }
                    catch (Throwable t) { try { startActivityReliably(new Intent(Settings.ACTION_APPLICATION_SETTINGS)); } catch (Throwable ignored) {} }
                }
                break;
            }
            case "CAMERA_QUICK":
                try {
                    startActivityReliably(new Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                } catch (Throwable t) {
                    Toast.makeText(this, "تعذر فتح الكاميرا", Toast.LENGTH_SHORT).show();
                }
                break;
            case "CALCULATOR":
                try {
                    Intent calc = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR);
                    startActivityReliably(calc);
                } catch (Throwable t) {
                    Toast.makeText(this, "تعذر فتح الآلة الحاسبة", Toast.LENGTH_SHORT).show();
                }
                break;
            case "WIFI_PANEL":
                try {
                    Intent wi = (Build.VERSION.SDK_INT >= 29)
                            ? new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                            : new Intent(Settings.ACTION_WIFI_SETTINGS);
                    startActivityReliably(wi);
                } catch (Throwable ignored) {}
                break;
            case "MOBILE_DATA":
                try {
                    Intent di = (Build.VERSION.SDK_INT >= 29)
                            ? new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                            : new Intent(Settings.ACTION_DATA_ROAMING_SETTINGS);
                    startActivityReliably(di);
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            case "HOTSPOT":
                try {
                    Intent hi = new Intent();
                    hi.setClassName("com.android.settings", "com.android.settings.TetherSettings");
                    startActivityReliably(hi);
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_WIRELESS_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            case "BT_SETTINGS":
                try { startActivityReliably(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); } catch (Throwable ignored) {}
                break;
            case "DISPLAY_SETTINGS":
            case "DARK_MODE":
                try { startActivityReliably(new Intent(Settings.ACTION_DISPLAY_SETTINGS)); } catch (Throwable ignored) {}
                break;
            case "BATTERY_SAVER":
                try {
                    Intent bi = Build.VERSION.SDK_INT >= 22
                            ? new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
                            : new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
                    startActivityReliably(bi);
                } catch (Throwable t) {
                    try { startActivityReliably(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable ignored) {}
                }
                break;
            default:
                if (GestureAccessibilityService.instance != null) {
                    GestureAccessibilityService.instance.executeSystemAction(code);
                }
                break;
        }
    }

    private void executeCustomTileAction(DrawerTileItem item) {
        if ("contacts".equals(item.kind)) {
            if (!isPanelPinned) closeFloatingQuickPanel();
            dialOrCallContact(item.value);
        } else if ("snippets".equals(item.kind)) {
            copyToClipboardAndToast(item.value, "✅ تم النسخ: " + item.title);
        } else if ("toggles".equals(item.kind)) {
            final String code = item.value;
            if (("LOCK_SCREEN".equals(code) || "POWER_MENU".equals(code)) && isSafetyConfirmEnabled()) {
                long now = android.os.SystemClock.uptimeMillis();
                if (pendingConfirmToggleCode == null || !pendingConfirmToggleCode.equals(code) || now >= pendingConfirmToggleUntil) {
                    pendingConfirmToggleCode = code;
                    pendingConfirmToggleUntil = now + 2600L;
                    Toast.makeText(this, "⚠ اضغط مرة تانية للتأكيد", Toast.LENGTH_SHORT).show();
                    if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                    mainHandler.postDelayed(() -> {
                        if (code.equals(pendingConfirmToggleCode) && android.os.SystemClock.uptimeMillis() >= pendingConfirmToggleUntil) {
                            pendingConfirmToggleCode = null;
                            if (floatingPanelOverlay != null && onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                        }
                    }, 2650L);
                    return;
                }
                pendingConfirmToggleCode = null;
                pendingConfirmToggleUntil = 0L;
            }
            if (!isPanelPinned && shouldClosePanelBeforeToggle(code)) {
                closeFloatingQuickPanel();
            }
            executeSystemToggle(code);
        } else if ("bookmarks".equals(item.kind)) {
            if (!isPanelPinned) closeFloatingQuickPanel();
            try {
                String u = item.value.startsWith("http") ? item.value : "https://" + item.value;
                Intent bi = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
                startActivityReliably(bi);
            } catch (Throwable t) {
                Toast.makeText(this, "تعذر فتح الرابط", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private View buildQuickSlidersCard(final float d, final int tabColor, final boolean isPinnedMiniOn, final Runnable onToggleMiniBar) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.argb(175, 22, 32, 50));
        bg.setCornerRadius(14 * d);
        bg.setStroke((int)(1 * d), Color.argb(95, Color.red(tabColor), Color.green(tabColor), Color.blue(tabColor)));
        box.setBackground(bg);

        // ---- 1) Brightness Live Slider ----
        LinearLayout bRow = new LinearLayout(this);
        bRow.setOrientation(LinearLayout.HORIZONTAL);
        bRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView bIcon = new TextView(this);
        bIcon.setText("☀️");
        bIcon.setTextSize(14f);
        bIcon.setPadding(0, 0, (int)(6 * d), 0);
        bRow.addView(bIcon);

        int curBri = 128;
        try {
            curBri = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        } catch (Throwable ignored) {}
        int curBriPct = Math.max(0, Math.min(100, Math.round((curBri / 255f) * 100f)));

        final TextView bValTv = new TextView(this);
        bValTv.setText(curBriPct + "%");
        bValTv.setTextColor(Color.rgb(250, 204, 21));
        bValTv.setTextSize(10.5f);
        bValTv.setTypeface(null, Typeface.BOLD);
        bValTv.setMinWidth((int)(34 * d));
        bValTv.setGravity(Gravity.CENTER);

        android.widget.SeekBar bSeek = new android.widget.SeekBar(this);
        bSeek.setMax(100);
        bSeek.setProgress(curBriPct);
        bSeek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar sb, int progress, boolean fromUser) {
                bValTv.setText(progress + "%");
                if (!fromUser) return;
                if (Build.VERSION.SDK_INT >= 23 && !Settings.System.canWrite(EdgeOverlayService.this)) return;
                try {
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
                    int val255 = Math.max(8, Math.min(255, Math.round((progress / 100f) * 255f)));
                    Settings.System.putInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, val255);
                } catch (Throwable ignored) {}
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar sb) {
                if (Build.VERSION.SDK_INT >= 23 && !Settings.System.canWrite(EdgeOverlayService.this)) {
                    Toast.makeText(EdgeOverlayService.this, "فعّل إذن تعديل إعدادات النظام للتحكم بالسطوع", Toast.LENGTH_SHORT).show();
                    if (!isPanelPinned) closeFloatingQuickPanel();
                    try {
                        startActivityReliably(new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName())));
                    } catch (Throwable ignored) {}
                }
            }
            @Override public void onStopTrackingTouch(android.widget.SeekBar sb) {}
        });
        bRow.addView(bSeek, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bRow.addView(bValTv);
        box.addView(bRow);

        // ---- 2) Media Volume Live Slider ----
        LinearLayout vRow = new LinearLayout(this);
        vRow.setOrientation(LinearLayout.HORIZONTAL);
        vRow.setGravity(Gravity.CENTER_VERTICAL);
        vRow.setPadding(0, (int)(4 * d), 0, 0);
        TextView vIcon = new TextView(this);
        vIcon.setText("🔊");
        vIcon.setTextSize(14f);
        vIcon.setPadding(0, 0, (int)(6 * d), 0);
        vRow.addView(vIcon);

        final android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        int maxVol = 15, curVol = 7;
        try {
            if (am != null) {
                maxVol = Math.max(1, am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC));
                curVol = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC);
            }
        } catch (Throwable ignored) {}
        final int fMaxVol = maxVol;
        int curVolPct = Math.max(0, Math.min(100, Math.round((curVol / (float) fMaxVol) * 100f)));

        final TextView vValTv = new TextView(this);
        vValTv.setText(curVolPct + "%");
        vValTv.setTextColor(Color.rgb(56, 189, 248));
        vValTv.setTextSize(10.5f);
        vValTv.setTypeface(null, Typeface.BOLD);
        vValTv.setMinWidth((int)(34 * d));
        vValTv.setGravity(Gravity.CENTER);

        android.widget.SeekBar vSeek = new android.widget.SeekBar(this);
        vSeek.setMax(fMaxVol);
        vSeek.setProgress(curVol);
        vSeek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar sb, int progress, boolean fromUser) {
                int pct = Math.max(0, Math.min(100, Math.round((progress / (float) fMaxVol) * 100f)));
                vValTv.setText(pct + "%");
                if (!fromUser || am == null) return;
                try {
                    am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, progress, 0);
                } catch (Throwable ignored) {}
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar sb) {}
            @Override public void onStopTrackingTouch(android.widget.SeekBar sb) {}
        });
        vRow.addView(vSeek, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        vRow.addView(vValTv);
        box.addView(vRow);

        // ---- 3) Pinned Mini Bar Quick Toggle Pill ----
        if (onToggleMiniBar != null) {
            TextView miniPinBtn = new TextView(this);
            miniPinBtn.setText(isPinnedMiniOn
                    ? "📌 الشريط المصغّر أعلى كل القوائم: مفعّل ✓"
                    : "📌 تثبيت أهم 4 أزرار أعلى كل القوائم");
            miniPinBtn.setTextColor(isPinnedMiniOn ? Color.rgb(250, 204, 21) : Color.rgb(203, 213, 225));
            miniPinBtn.setTextSize(10f);
            miniPinBtn.setTypeface(null, Typeface.BOLD);
            miniPinBtn.setGravity(Gravity.CENTER);
            miniPinBtn.setPadding((int)(8 * d), (int)(5 * d), (int)(8 * d), (int)(5 * d));
            GradientDrawable mbBg = new GradientDrawable();
            mbBg.setColor(isPinnedMiniOn ? Color.argb(55, 250, 204, 21) : Color.argb(45, 100, 116, 139));
            mbBg.setCornerRadius(9 * d);
            mbBg.setStroke((int)(1 * d), isPinnedMiniOn ? Color.argb(180, 250, 204, 21) : Color.argb(80, 148, 163, 184));
            miniPinBtn.setBackground(mbBg);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            mlp.setMargins(0, (int)(7 * d), 0, 0);
            miniPinBtn.setOnClickListener(v -> {
                triggerHaptic(16);
                onToggleMiniBar.run();
            });
            box.addView(miniPinBtn, mlp);
        }

        return box;
    }

    private View buildCustomTileIconBox(DrawerTileItem item, int boxPx, float d) {
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(item.color);
        bg.setCornerRadius(13 * d);
        bg.setStroke((int)(1 * d), Color.argb(90, 255, 255, 255));
        box.setBackground(bg);
        if (Build.VERSION.SDK_INT >= 21) {
            box.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), 13 * d);
                }
            });
            box.setClipToOutline(true);
        }

        TextView badgeTv = new TextView(this);
        badgeTv.setText(item.badgeEmoji);
        badgeTv.setTextColor(Color.WHITE);
        badgeTv.setTextSize("contacts".equals(item.kind) ? Math.max(13f, boxPx / (3.1f * d)) : Math.max(15f, boxPx / (2.5f * d)));
        badgeTv.setTypeface(null, Typeface.BOLD);
        badgeTv.setGravity(Gravity.CENTER);
        box.addView(badgeTv, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));

        if ("contacts".equals(item.kind)) {
            ImageView photoIv = new ImageView(this);
            photoIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            photoIv.setVisibility(View.GONE);
            box.addView(photoIv, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
            loadContactPhotoIntoAsync(item.value, photoIv);
        }
        return box;
    }

    private View buildCustomTileCell(final DrawerTileItem item, float d, DrawerLayoutSpec spec, final int tabColor) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setPadding((int)(2 * d), (int)(5 * d), (int)(2 * d), (int)(5 * d));

        boolean isToggleActive = "toggles".equals(item.kind) && item.subtitle != null && item.subtitle.startsWith("مُفعّل");
        GradientDrawable cellBg = new GradientDrawable();
        cellBg.setColor(isToggleActive ? Color.argb(190, 45, 58, 82) : Color.argb(150, 30, 41, 59));
        cellBg.setCornerRadius(13 * d);
        cellBg.setStroke((int)((isToggleActive ? 1.6f : 1f) * d), isToggleActive ? item.color : Color.argb(36, 255, 255, 255));
        cell.setBackground(cellBg);

        View iconBox = buildCustomTileIconBox(item, spec.iconPx, d);
        cell.addView(iconBox, new LinearLayout.LayoutParams(spec.iconPx, spec.iconPx));

        TextView tv = new TextView(this);
        tv.setText(item.title);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(spec.textSp);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, (int)(3 * d), 0, 0);
        cell.addView(tv);

        GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
        gp.width = spec.cellW;
        gp.height = GridLayout.LayoutParams.WRAP_CONTENT;
        gp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, spec.cellMargin);
        cell.setLayoutParams(gp);

        cell.setOnClickListener(v -> {
            triggerHaptic(20);
            executeCustomTileAction(item);
        });
        cell.setOnLongClickListener(v -> {
            if ("contacts".equals(item.kind)) {
                triggerHaptic(28);
                showContactContextMenu(item.title, item.value, v, tabColor);
                return true;
            } else if ("snippets".equals(item.kind) || "bookmarks".equals(item.kind)) {
                triggerHaptic(24);
                copyToClipboardAndToast(item.value, "📋 تم النسخ: " + item.title);
                return true;
            } else if ("toggles".equals(item.kind)) {
                triggerHaptic(24);
                openSystemToggleDeepSettings(item.value);
                return true;
            }
            return false;
        });
        return cell;
    }

    private View buildCustomTileListRow(final DrawerTileItem item, float d, DrawerLayoutSpec spec, final int tabColor, boolean openLeft) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int)(9 * d), (int)(6 * d), (int)(9 * d), (int)(6 * d));
        if (Build.VERSION.SDK_INT >= 17) {
            row.setLayoutDirection(openLeft ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        }

        int tR = Color.red(tabColor), tG = Color.green(tabColor), tB = Color.blue(tabColor);
        GradientDrawable rowBg = new GradientDrawable();
        rowBg.setColor(Color.argb(155, 30, 41, 59));
        rowBg.setCornerRadius(12 * d);
        rowBg.setStroke((int)(1 * d), Color.argb(65, tR, tG, tB));
        row.setBackground(rowBg);

        int listIconPx = Math.max((int)(30 * d), Math.min((int)(40 * d), spec.iconPx));
        View iconBox = buildCustomTileIconBox(item, listIconPx, d);
        row.addView(iconBox, new LinearLayout.LayoutParams(listIconPx, listIconPx));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(this);
        tv.setText(item.title);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(Math.max(11.5f, spec.textSp + 1.5f));
        tv.setTypeface(null, Typeface.BOLD);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(tv);

        if (item.subtitle != null && !item.subtitle.isEmpty()) {
            TextView subTv = new TextView(this);
            subTv.setText(item.subtitle);
            subTv.setTextColor(Color.rgb(148, 163, 184));
            subTv.setTextSize(10f);
            subTv.setMaxLines(1);
            subTv.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(subTv);
        }

        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvLp.setMargins((int)(10 * d), 0, (int)(10 * d), 0);
        row.addView(textCol, tvLp);

        TextView actionTag = new TextView(this);
        actionTag.setText("contacts".equals(item.kind) ? "📞" : ("snippets".equals(item.kind) ? "📋" : "›"));
        actionTag.setTextColor(Color.argb(210, tR, tG, tB));
        actionTag.setTextSize(14f);
        actionTag.setTypeface(null, Typeface.BOLD);
        row.addView(actionTag);

        int rowW = Math.max((int)(120 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
        GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
        gp.width = rowW;
        gp.height = GridLayout.LayoutParams.WRAP_CONTENT;
        gp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, spec.cellMargin);
        row.setLayoutParams(gp);

        row.setOnClickListener(v -> {
            triggerHaptic(20);
            executeCustomTileAction(item);
        });
        row.setOnLongClickListener(v -> {
            if ("contacts".equals(item.kind)) {
                triggerHaptic(28);
                showContactContextMenu(item.title, item.value, v, tabColor);
                return true;
            } else if ("snippets".equals(item.kind) || "bookmarks".equals(item.kind)) {
                triggerHaptic(24);
                copyToClipboardAndToast(item.value, "📋 تم النسخ: " + item.title);
                return true;
            } else if ("toggles".equals(item.kind)) {
                triggerHaptic(24);
                openSystemToggleDeepSettings(item.value);
                return true;
            }
            return false;
        });
        return row;
    }

    private void hideWidgetZoomPreviewImmediate() {
        if (widgetZoomPreviewOverlay != null) {
            try { removeOverlayView(widgetZoomPreviewOverlay); } catch (Exception ignored) {}
            widgetZoomPreviewOverlay = null;
        }
    }

    private void removeWidgetPickerOverlayImmediate() {
        widgetPickerRenderToken++;
        hideWidgetZoomPreviewImmediate();
        if (widgetPickerOverlay != null) {
            try { removeOverlayView(widgetPickerOverlay); } catch (Exception ignored) {}
            widgetPickerOverlay = null;
        }
    }

    private void removeTabQuickEditImmediate() {
        removeWidgetPickerOverlayImmediate();
        if (tabQuickEditOverlay != null) {
            try { removeOverlayView(tabQuickEditOverlay); } catch (Exception ignored) {}
            tabQuickEditOverlay = null;
        }
    }

    private void removeAppContextMenuImmediate() {
        removeSimpleMenu();
        folderPopupCard = null;
        activePopupRefresh = null;
        popupImeEnabler = null;
        popupImeDisabler = null;
        removeTabQuickEditImmediate();
        if (appContextMenuOverlay != null) {
            hideImeNow(appContextMenuOverlay);
            overlayImeActive = false;
            try { removeOverlayView(appContextMenuOverlay); } catch (Exception ignored) {}
            appContextMenuOverlay = null;
        }
    }

    private void launchPackageSplitScreen(String pkg) {
        try {
            if (GestureAccessibilityService.instance != null) {
                GestureAccessibilityService.instance.executeSystemAction("SPLIT_SCREEN");
            }
            mainHandler.postDelayed(() -> {
                try {
                    long serial = parseUserSerial(pkg);
                    if (serial >= 0) {
                        launchPackageDirect(pkg);
                        return;
                    }
                    Intent launchIntent = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (launchIntent != null) {
                        GestureAccessibilityService.recordRecentPackage(EdgeOverlayService.this, pkg);
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                            launchIntent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT);
                        }
                        startActivity(launchIntent);
                    }
                } catch (Exception ignored) {}
            }, 280);
        } catch (Exception e) {
            launchPackage(pkg);
        }
    }

    private int freeformCount = 0;

    // Opens an app in a free-form (floating) window. Needs WRITE_SECURE_SETTINGS (granted once via adb).
    private void launchPackageFreeform(String pkg) {
        try {
            maybeArmDualChooserAutoPick(pkg);
            try {
                android.content.ContentResolver cr = getContentResolver();
                String[] keys = {"enable_freeform_support", "force_resizable_activities", "freeform_window_management"};
                boolean missing = false;
                for (String k : keys) {
                    try {
                        if (android.provider.Settings.Global.getInt(cr, k, 0) != 1) {
                            android.provider.Settings.Global.putInt(cr, k, 1);
                        }
                    } catch (Throwable t) { missing = true; }
                }
                if (missing) {
                    boolean on = android.provider.Settings.Global.getInt(cr, "enable_freeform_support", 0) == 1;
                    if (!on) Toast.makeText(this, "الإذن ناقص: WRITE_SECURE_SETTINGS", Toast.LENGTH_LONG).show();
                }
            } catch (Throwable ignored) {}
            android.util.DisplayMetrics dm = realDm();
            int w = (int)(dm.widthPixels * 0.72f), h = (int)(dm.heightPixels * 0.5f);
            int off = (freeformCount++ % 6) * (int)(36 * dm.density);
            int l = (int)(dm.widthPixels * 0.14f) + off, t = (int)(dm.heightPixels * 0.12f) + off;
            android.graphics.Rect r = new android.graphics.Rect(l, t, l + w, t + h);
            android.app.ActivityOptions opts = android.app.ActivityOptions.makeBasic();
            opts.setLaunchBounds(r);
            try {
                android.app.ActivityOptions.class.getMethod("setLaunchWindowingMode", int.class).invoke(opts, 5);
            } catch (Throwable ignored) {}

            long serial = parseUserSerial(pkg);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                String basePkg = parsePkgBase(pkg);
                android.os.UserHandle uh = (serial >= 0) ? resolveUserHandleBySerial(serial) : android.os.Process.myUserHandle();
                android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                if (uh != null && la != null) {
                    List<android.content.pm.LauncherActivityInfo> list = la.getActivityList(basePkg, uh);
                    if (list != null && !list.isEmpty()) {
                        GestureAccessibilityService.recordRecentPackage(this, pkg);
                        final android.content.ComponentName cn = list.get(0).getComponentName();
                        final android.os.UserHandle fuh = uh;
                        final android.content.pm.LauncherApps fla = la;
                        final android.graphics.Rect fr = r;
                        final android.os.Bundle fb = opts.toBundle();
                        fla.startMainActivity(cn, fuh, fr, fb);
                        return;
                    }
                }
            }
            Intent li = getPackageManager().getLaunchIntentForPackage(parsePkgBase(pkg));
            if (li == null) { Toast.makeText(this, "التطبيق غير مثبت", Toast.LENGTH_SHORT).show(); return; }
            GestureAccessibilityService.recordRecentPackage(this, pkg);
            li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(li, opts.toBundle());
        } catch (Exception e) {
            Toast.makeText(this, "تعذر فتح النافذة العايمة", Toast.LENGTH_SHORT).show();
        }
    }

    // V114: opens an app as an Android BUBBLE (system does not count it as a freeform window,
    // so Xiaomi's 2-floating-window limit does not apply). Best effort: needs Android 11+, bubbles allowed.
    private static final String BUBBLE_CH = "teka_bubbles";

        private final java.util.Map<String, android.graphics.drawable.Icon> bubbleIconCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Set<String> bubbleShortcutsPushed = java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    // Apps that cannot be embedded as system bubbles: open them as floating windows instead
    private boolean isBubbleUnsupportedPkg(String base) {
        try {
            String set = getSharedPreferences("OneHandPrefs", MODE_PRIVATE).getString("bubbleUnsupported", "com.anthropic.claude;com.whatsapp;com.whatsapp.w4b");
            return (";" + set + ";").contains(";" + base + ";");
        } catch (Throwable t) { return false; }
    }

    private int bubbleHeightPct(String base) {
        try { return getSharedPreferences("OneHandPrefs", MODE_PRIVATE).getInt("bubbleH_" + base, 90); }
        catch (Throwable t) { return 90; }
    }

    private android.graphics.drawable.Icon bubbleIconFor(String base) {
        android.graphics.drawable.Icon c = bubbleIconCache.get(base);
        if (c != null) return c;
        int sz = 128;
        android.graphics.Bitmap bmp = android.graphics.Bitmap.createBitmap(sz, sz, android.graphics.Bitmap.Config.ARGB_8888);
        try {
            android.graphics.drawable.Drawable d = getPackageManager().getApplicationIcon(base);
            d.setBounds(0, 0, sz, sz);
            d.draw(new android.graphics.Canvas(bmp));
        } catch (Throwable ignored) {}
        android.graphics.drawable.Icon ic = android.graphics.drawable.Icon.createWithAdaptiveBitmap(bmp);
        bubbleIconCache.put(base, ic);
        return ic;
    }

    // Warm icon cache for favorite apps off the main thread so bubbles open instantly
    private void prewarmBubbleIcons() {
        try {
            final java.util.List<String> pk = new java.util.ArrayList<>();
            for (ShortcutItem it : loadFavoriteApps()) {
                if (it != null && it.value != null && parseUserSerial(it.value) < 0) pk.add(parsePkgBase(it.value));
            }
            new Thread(() -> { for (String p : pk) { try { bubbleIconFor(p); } catch (Throwable ignored) {} } }).start();
        } catch (Throwable ignored) {}
    }

private void launchPackageBubble(String pkg, String label) {
        try {
            if (Build.VERSION.SDK_INT < 30 || parseUserSerial(pkg) >= 0) {
                Toast.makeText(this, "الفقاعة مش مدعومة هنا، هفتحها نافذة عايمة", Toast.LENGTH_SHORT).show();
                launchPackageFreeform(pkg);
                return;
            }
            final String base = parsePkgBase(pkg);
            Intent li = getPackageManager().getLaunchIntentForPackage(base);
            if (li == null) { Toast.makeText(this, "التطبيق غير مثبت", Toast.LENGTH_SHORT).show(); return; }
            li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // Dual-app twin: skip the "which version?" chooser (auto-pick) and launch an explicit component
            maybeArmDualChooserAutoPick(pkg);
            try {
                android.content.pm.LauncherApps la0 = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                if (la0 != null) {
                    List<android.content.pm.LauncherActivityInfo> acts = la0.getActivityList(base, android.os.Process.myUserHandle());
                    if (acts != null && !acts.isEmpty()) {
                        Intent ex = new Intent(Intent.ACTION_MAIN);
                        ex.addCategory(Intent.CATEGORY_LAUNCHER);
                        ex.setComponent(acts.get(0).getComponentName());
                        ex.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        li = ex;
                    }
                }
            } catch (Throwable ignored) {}

            // Best-effort prerequisites (work only if WRITE_SECURE_SETTINGS was granted once via adb)
            try {
                android.content.ContentResolver cr = getContentResolver();
                try { android.provider.Settings.Global.putInt(cr, "force_resizable_activities", 1); } catch (Throwable ignored) {}
                try { android.provider.Settings.Secure.putInt(cr, "notification_bubbles", 1); } catch (Throwable ignored) {}
                try { android.provider.Settings.Global.putInt(cr, "notification_bubbles", 1); } catch (Throwable ignored) {}
            } catch (Throwable ignored) {}

            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (!nm.areNotificationsEnabled()) {
                Toast.makeText(this, "فعّل الإشعارات لتطبيق Teka Hand الأول", Toast.LENGTH_LONG).show();
                return;
            }
            android.app.NotificationChannel ch = nm.getNotificationChannel(BUBBLE_CH);
            if (ch == null) {
                ch = new android.app.NotificationChannel(BUBBLE_CH, "فقاعات Teka Hand", android.app.NotificationManager.IMPORTANCE_HIGH);
                ch.setAllowBubbles(true);
                ch.setShowBadge(false);
                ch.setSound(null, null);
                ch.enableVibration(false);
                nm.createNotificationChannel(ch);
            }
            if (!nm.areBubblesAllowed()) {
                Toast.makeText(this, "فعّل «الفقاعات» لتطبيق Teka Hand من الصفحة اللي هتفتح", Toast.LENGTH_LONG).show();
                Intent bs = new Intent("android.settings.APP_NOTIFICATION_BUBBLE_SETTINGS");
                bs.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                bs.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                try { startActivityReliably(bs); }
                catch (Throwable t) {
                    Intent ns = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                    ns.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                    ns.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    try { startActivityReliably(ns); } catch (Throwable ignored) {}
                }
                return;
            }

            final int nid = 9100 + (base.hashCode() & 0x3FFF);
            int pct = bubbleHeightPct(base);
            final boolean[] wasActive = new boolean[1];
            try {
                for (android.service.notification.StatusBarNotification sbn : nm.getActiveNotifications()) {
                    if (sbn.getId() == nid) {
                        wasActive[0] = true;
                        pct = pct <= 55 ? 72 : (pct <= 72 ? 90 : 55);
                        getSharedPreferences("OneHandPrefs", MODE_PRIVATE).edit().putInt("bubbleH_" + base, pct).apply();
                        break;
                    }
                }
            } catch (Throwable ignored) {}
            final int fPct = pct;
            final String fBase = base, fPkg = pkg;
            final String nm0 = (label == null || label.isEmpty()) ? base : label;
            final Intent fLi = li;
            final android.app.NotificationManager fNm = nm;
            final android.util.DisplayMetrics dm = realDm();
            new Thread(() -> {
                try {
                    // An app already running in the background cannot be moved into a bubble: end its process first
                    try {
                        android.app.ActivityManager am0 = (android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
                        if (am0 != null && !wasActive[0]) { am0.killBackgroundProcesses(fBase); Thread.sleep(180); }
                    } catch (Throwable ignored) {}
                    android.graphics.drawable.Icon ic = bubbleIconFor(fBase);
                    final String sid = "teka_bubble_" + fBase;
                    android.app.Person person = new android.app.Person.Builder().setName(nm0).setKey(sid).setIcon(ic).setImportant(true).build();
                    if (bubbleShortcutsPushed.add(sid)) {
                        try {
                            android.content.pm.ShortcutManager sm = (android.content.pm.ShortcutManager) getSystemService(Context.SHORTCUT_SERVICE);
                            if (sm != null) {
                                Intent shi = new Intent(EdgeOverlayService.this, MainActivity.class).setAction(Intent.ACTION_VIEW);
                                android.content.pm.ShortcutInfo si = new android.content.pm.ShortcutInfo.Builder(EdgeOverlayService.this, sid)
                                        .setShortLabel(nm0).setLongLived(true).setIntent(shi).setPerson(person).setIcon(ic).build();
                                sm.pushDynamicShortcut(si);
                            }
                        } catch (Throwable ignored) {}
                    }
                    int pf = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    PendingIntent pi = PendingIntent.getActivity(EdgeOverlayService.this, 7000 + (fBase.hashCode() & 0xFFF), fLi, pf);
                    int hDp = (int)((dm.heightPixels / dm.density) * fPct / 100f);
                    android.app.Notification.BubbleMetadata bm = new android.app.Notification.BubbleMetadata.Builder(pi, ic)
                            .setDesiredHeight(hDp)
                            .setAutoExpandBubble(true)
                            .setSuppressNotification(true)
                            .build();
                    android.app.Notification.MessagingStyle st = new android.app.Notification.MessagingStyle(person)
                            .addMessage(nm0, System.currentTimeMillis(), person);
                    android.app.Notification n = new android.app.Notification.Builder(EdgeOverlayService.this, BUBBLE_CH)
                            .setSmallIcon(getApplicationInfo().icon)
                            .setContentTitle(nm0)
                            .setContentText(nm0)
                            .setContentIntent(pi)
                            .setShortcutId(sid)
                            .setCategory(android.app.Notification.CATEGORY_MESSAGE)
                            .addPerson(person)
                            .setStyle(st)
                            .setBubbleMetadata(bm)
                            .setOnlyAlertOnce(true)
                            .build();
                    GestureAccessibilityService.recordRecentPackage(EdgeOverlayService.this, fPkg);
                    fNm.notify(nid, n);
                } catch (Throwable e) {
                    mainHandler.post(() -> Toast.makeText(EdgeOverlayService.this, "تعذر فتح الفقاعة", Toast.LENGTH_SHORT).show());
                }
            }).start();
        } catch (Throwable e) {
            Toast.makeText(this, "تعذر فتح الفقاعة", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean isAppFavorite(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        for (ShortcutItem item : loadFavoriteApps()) {
            if (pkg.equals(item.value)) return true;
        }
        return false;
    }

    private boolean toggleAppFavorite(AppEntry app) {
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            String cfgStr = prefs.getString("config", "");
            JSONObject cfg = cfgStr.isEmpty() ? new JSONObject() : new JSONObject(cfgStr);
            JSONArray arr = cfg.optJSONArray("favoriteApps");
            if (arr == null) {
                arr = new JSONArray();
                for (ShortcutItem item : loadFavoriteApps()) {
                    JSONObject o = new JSONObject();
                    o.put("name", item.name);
                    o.put("pkg", item.value);
                    arr.put(o);
                }
            }
            JSONArray nextArr = new JSONArray();
            boolean removed = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                if (app.pkg.equals(o.optString("pkg"))) {
                    removed = true;
                } else {
                    nextArr.put(o);
                }
            }
            if (!removed) {
                JSONObject added = new JSONObject();
                added.put("name", app.label);
                added.put("pkg", app.pkg);
                nextArr.put(added);
            }
            cfg.put("favoriteApps", nextArr);
            String updatedCfg = cfg.toString();
            lastBuiltCfg = updatedCfg;
            prefs.edit().putString("config", updatedCfg).apply();
            Toast.makeText(this, removed ? "تمت الإزالة من المفضلة" : "⭐ تمت الإضافة للمفضلة", Toast.LENGTH_SHORT).show();
            return !removed;
        } catch (Exception e) {
            return false;
        }
    }

    private void showAppContextMenu(final AppEntry app, View anchorView) {
        removeAppContextMenuImmediate();
        if (resolveActiveWindowManager() == null) return;

        final float d = realDm().density;
        final DisplayMetrics metrics = realDm();
        final int screenW = metrics.widthPixels;
        final int screenH = metrics.heightPixels;
        final int accentColor = resolveSystemAccentColor();
        final int accentR = Color.red(accentColor);
        final int accentG = Color.green(accentColor);
        final int accentB = Color.blue(accentColor);

        int[] loc = new int[2];
        anchorView.getLocationOnScreen(loc);
        int anchorCenterX = loc[0] + (anchorView.getWidth() / 2);
        int anchorTopY = loc[1];

        final android.widget.FrameLayout overlay = new android.widget.FrameLayout(this);
        overlay.setBackgroundColor(Color.TRANSPARENT);
        overlay.setOnClickListener(v -> removeAppContextMenuImmediate());

        final LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding((int)(10 * d), (int)(9 * d), (int)(10 * d), (int)(9 * d));
        menu.setElevation(24 * d);
        if (Build.VERSION.SDK_INT >= 17) menu.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        GradientDrawable menuBg = new GradientDrawable();
        menuBg.setColor(Color.argb(248, 15, 23, 42));
        menuBg.setCornerRadius(18 * d);
        menuBg.setStroke((int)(1.5f * d), Color.argb(220, accentR, accentG, accentB));
        menu.setBackground(menuBg);
        menu.setOnClickListener(v -> {});

        // App Title Header inside Popup
        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.setPadding((int)(4 * d), (int)(2 * d), (int)(4 * d), (int)(7 * d));

        ImageView miniIcon = new ImageView(this);
        miniIcon.setImageDrawable(app.icon);
        LinearLayout.LayoutParams miLp = new LinearLayout.LayoutParams((int)(24 * d), (int)(24 * d));
        miLp.setMargins(0, 0, (int)(7 * d), 0);
        titleRow.addView(miniIcon, miLp);

        miniIcon.setOnClickListener(v -> {
            triggerHaptic(20);
            removeAppContextMenuImmediate();
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            launchPackage(app.pkg);
        });

        TextView titleTv = new TextView(this);
        titleTv.setText(app.label);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(12f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(titleTv);
        titleTv.setOnClickListener(v -> miniIcon.performClick());
        menu.addView(titleRow);

        View divider = new View(this);
        divider.setBackgroundColor(Color.argb(40, 255, 255, 255));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int)(1 * d));
        divLp.setMargins(0, 0, 0, (int)(5 * d));
        menu.addView(divider, divLp);

        // Option 1: Toggle Favorite
        final boolean currentlyFav = isAppFavorite(app.pkg);
        TextView favBtn = new TextView(this);
        favBtn.setText(currentlyFav ? "💔  إزالة من المفضلة" : "⭐  إضافة للمفضلة");
        favBtn.setTextColor(currentlyFav ? Color.rgb(252, 165, 165) : Color.rgb(253, 224, 71));
        favBtn.setTextSize(12f);
        favBtn.setTypeface(null, Typeface.BOLD);
        favBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
        GradientDrawable optBgFav = new GradientDrawable();
        optBgFav.setColor(currentlyFav ? Color.argb(125, 69, 26, 26) : Color.argb(135, 55, 48, 22));
        optBgFav.setCornerRadius(11 * d);
        favBtn.setBackground(optBgFav);
        favBtn.setOnClickListener(v -> {
            triggerHaptic(20);
            toggleAppFavorite(app);
            removeAppContextMenuImmediate();
            if (onDrawerFavoritesChanged != null) {
                onDrawerFavoritesChanged.run();
            }
        });
        LinearLayout.LayoutParams optLpFav = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        optLpFav.setMargins(0, 0, 0, (int)(5 * d));
        menu.addView(favBtn, optLpFav);

        // Option 2: Split Screen
        TextView splitBtn = new TextView(this);
        splitBtn.setText("🪟  تقسيم الشاشة");
        splitBtn.setTextColor(Color.WHITE);
        splitBtn.setTextSize(12f);
        splitBtn.setTypeface(null, Typeface.BOLD);
        splitBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
        GradientDrawable optBg1 = new GradientDrawable();
        optBg1.setColor(Color.argb(130, 30, 41, 59));
        optBg1.setCornerRadius(11 * d);
        splitBtn.setBackground(optBg1);
        splitBtn.setOnClickListener(v -> {
            triggerHaptic(20);
            removeAppContextMenuImmediate();
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            launchPackageSplitScreen(app.pkg);
        });
        LinearLayout.LayoutParams optLp1 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        optLp1.setMargins(0, 0, 0, (int)(5 * d));
        menu.addView(splitBtn, optLp1);

        // Option 2b: Floating window
        TextView floatBtn = new TextView(this);
        floatBtn.setText("🗔  نافذة عايمة");
        floatBtn.setTextColor(Color.WHITE);
        floatBtn.setTextSize(12f);
        floatBtn.setTypeface(null, Typeface.BOLD);
        floatBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
        GradientDrawable optBgF = new GradientDrawable();
        optBgF.setColor(Color.argb(130, 30, 41, 59));
        optBgF.setCornerRadius(11 * d);
        floatBtn.setBackground(optBgF);
        floatBtn.setOnClickListener(v -> {
            triggerHaptic(20);
            removeAppContextMenuImmediate();
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            launchPackageFreeform(app.pkg);
        });
        LinearLayout.LayoutParams optLpF = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        optLpF.setMargins(0, 0, 0, (int)(5 * d));
        menu.addView(floatBtn, optLpF);

        // Option 2b-2: Bubble (V114) - not counted as a freeform window by the system
        TextView bubbleBtn = new TextView(this);
        bubbleBtn.setText("🫧  فقاعة");
        bubbleBtn.setTextColor(Color.WHITE);
        bubbleBtn.setTextSize(12f);
        bubbleBtn.setTypeface(null, Typeface.BOLD);
        bubbleBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
        GradientDrawable optBgB = new GradientDrawable();
        optBgB.setColor(Color.argb(130, 30, 41, 59));
        optBgB.setCornerRadius(11 * d);
        bubbleBtn.setBackground(optBgB);
        bubbleBtn.setOnClickListener(v -> {
            triggerHaptic(20);
            removeAppContextMenuImmediate();
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            launchPackageBubble(app.pkg, app.label);
        });
        LinearLayout.LayoutParams optLpB = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        optLpB.setMargins(0, 0, 0, (int)(5 * d));
        menu.addView(bubbleBtn, optLpB);


        // Option 2c: Bank Mode Auto-Bypass Toggle (InstaPay / Banks)
        final boolean isBankProt = isBankModeProtectedPkg(app.pkg);
        TextView bankBtn = new TextView(this);
        bankBtn.setText(isBankProt ? "🏦  إلغاء وضع البنوك ✓" : "🏦  حماية وضع البنوك");
        bankBtn.setTextColor(isBankProt ? Color.rgb(110, 231, 183) : Color.rgb(147, 197, 253));
        bankBtn.setTextSize(11.5f);
        bankBtn.setTypeface(null, Typeface.BOLD);
        bankBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
        GradientDrawable optBgBank = new GradientDrawable();
        optBgBank.setColor(isBankProt ? Color.argb(135, 6, 78, 59) : Color.argb(130, 30, 41, 59));
        optBgBank.setCornerRadius(11 * d);
        bankBtn.setBackground(optBgBank);
        bankBtn.setOnClickListener(v -> {
            triggerHaptic(20);
            toggleBankModeApp(app);
            removeAppContextMenuImmediate();
        });
        LinearLayout.LayoutParams optLpBank = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        optLpBank.setMargins(0, 0, 0, (int)(5 * d));
        menu.addView(bankBtn, optLpBank);

        // Option 3: App Info (supports Dual Apps via LauncherApps)
        TextView infoBtn = new TextView(this);
        infoBtn.setText("ℹ️  معلومات التطبيق");
        infoBtn.setTextColor(Color.rgb(203, 213, 225));
        infoBtn.setTextSize(12f);
        infoBtn.setTypeface(null, Typeface.BOLD);
        infoBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
        GradientDrawable optBg2 = new GradientDrawable();
        optBg2.setColor(Color.argb(130, 30, 41, 59));
        optBg2.setCornerRadius(11 * d);
        infoBtn.setBackground(optBg2);
        infoBtn.setOnClickListener(v -> {
            triggerHaptic(18);
            removeAppContextMenuImmediate();
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            try {
                long serial = parseUserSerial(app.pkg);
                String basePkg = parsePkgBase(app.pkg);
                if (serial >= 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    android.os.UserHandle uh = resolveUserHandleBySerial(serial);
                    android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                    if (uh != null && la != null) {
                        List<android.content.pm.LauncherActivityInfo> list = la.getActivityList(basePkg, uh);
                        if (list != null && !list.isEmpty()) {
                            la.startAppDetailsActivity(list.get(0).getComponentName(), uh, null, null);
                            return;
                        }
                    }
                }
                Intent infoIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + basePkg));
                infoIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(infoIntent);
            } catch (Exception ignored) {}
        });
        menu.addView(infoBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        int menuW = (int)(168 * d);
        menu.measure(
                View.MeasureSpec.makeMeasureSpec(menuW, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST)
        );
        int menuH = menu.getMeasuredHeight();

        int posX = Math.max((int)(10 * d), Math.min(screenW - menuW - (int)(10 * d), anchorCenterX - (menuW / 2)));
        int posY = anchorTopY - menuH - (int)(6 * d);
        if (posY < (int)(28 * d)) {
            posY = Math.min(screenH - menuH - (int)(16 * d), anchorTopY + anchorView.getHeight() + (int)(6 * d));
        }

        android.widget.FrameLayout.LayoutParams mp = new android.widget.FrameLayout.LayoutParams(menuW, LinearLayout.LayoutParams.WRAP_CONTENT);
        mp.gravity = Gravity.TOP | Gravity.LEFT;
        mp.leftMargin = posX;
        mp.topMargin = posY;
        overlay.addView(menu, mp);

        WindowManager.LayoutParams wmParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );

        menu.setPivotX(menuW / 2f);
        menu.setPivotY(menuH);
        menu.setScaleX(0.82f);
        menu.setScaleY(0.82f);
        menu.setAlpha(0f);
        appContextMenuOverlay = overlay;
        addOverlayView(appContextMenuOverlay, wmParams);
        menu.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(160)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.15f))
                .start();
    }

    private View buildAppListRow(AppEntry app, float d, DrawerLayoutSpec spec, int tabColor, boolean openLeft) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int)(9 * d), (int)(6 * d), (int)(9 * d), (int)(6 * d));
        if (Build.VERSION.SDK_INT >= 17) {
            row.setLayoutDirection(openLeft ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        }

        int tR = Color.red(tabColor), tG = Color.green(tabColor), tB = Color.blue(tabColor);
        GradientDrawable rowBg = new GradientDrawable();
        rowBg.setColor(Color.argb(155, 30, 41, 59));
        rowBg.setCornerRadius(12 * d);
        rowBg.setStroke((int)(1 * d), Color.argb(65, tR, tG, tB));
        row.setBackground(rowBg);

        int listIconPx = Math.max((int)(28 * d), Math.min((int)(38 * d), spec.iconPx));
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(app.icon);
        row.addView(iv, new LinearLayout.LayoutParams(listIconPx, listIconPx));

        TextView tv = new TextView(this);
        tv.setText(app.label);
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(Math.max(11.5f, spec.textSp + 1.5f));
        tv.setTypeface(null, Typeface.BOLD);
        tv.setMaxLines(1);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        LinearLayout.LayoutParams tvLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tvLp.setMargins((int)(10 * d), 0, (int)(10 * d), 0);
        row.addView(tv, tvLp);

        TextView arrow = new TextView(this);
        arrow.setText(openLeft ? "›" : "‹");
        arrow.setTextColor(Color.argb(180, tR, tG, tB));
        arrow.setTextSize(15f);
        arrow.setTypeface(null, Typeface.BOLD);
        row.addView(arrow);

        int rowW = Math.max((int)(120 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
        GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
        gp.width = rowW;
        gp.height = GridLayout.LayoutParams.WRAP_CONTENT;
        gp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, spec.cellMargin);
        row.setLayoutParams(gp);

        row.setOnClickListener(v -> {
            triggerHaptic(20);
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            launchPackage(app.pkg);
        });
        row.setOnLongClickListener(v -> {
            triggerHaptic(28);
            showAppContextMenu(app, v);
            return true;
        });
        return row;
    }

    private void syncGridCellSizes(GridLayout grid, DrawerLayoutSpec spec, boolean isListLayout) {
        int count = grid.getChildCount();
        int rowW = Math.max((int)(120 * spec.d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
        for (int i = 0; i < count; i++) {
            View child = grid.getChildAt(i);
            if ("wcard".equals(child.getTag())) continue;
            if (child instanceof LinearLayout && child.getLayoutParams() instanceof GridLayout.LayoutParams) {
                GridLayout.LayoutParams gp = (GridLayout.LayoutParams) child.getLayoutParams();
                int targetW = isListLayout ? rowW : spec.cellW;
                if (gp.width != targetW) {
                    gp.width = targetW;
                    child.setLayoutParams(gp);
                }
                LinearLayout cell = (LinearLayout) child;
                if (cell.getChildCount() >= 2) {
                    View first = cell.getChildAt(0);
                    if (first instanceof ImageView && first.getLayoutParams() != null) {
                        int targetIcon = isListLayout
                                ? Math.max((int)(28 * spec.d), Math.min((int)(38 * spec.d), spec.iconPx))
                                : spec.iconPx;
                        if (first.getLayoutParams().width != targetIcon) {
                            first.getLayoutParams().width = targetIcon;
                            first.getLayoutParams().height = targetIcon;
                            first.requestLayout();
                        }
                    }
                    View second = cell.getChildAt(1);
                    if (second instanceof TextView) {
                        ((TextView) second).setTextSize(isListLayout ? Math.max(11.5f, spec.textSp + 1.5f) : spec.textSp);
                    }
                }
            }
        }
    }

    private void placeAppCell(View v, int j, int fCount, int cols) {
        try {
            if (fCount <= 0 || cols < 2 || !(v.getLayoutParams() instanceof GridLayout.LayoutParams)) return;
            GridLayout.LayoutParams lp = (GridLayout.LayoutParams) v.getLayoutParams();
            int beside = fCount * (cols - 1), row, col;
            if (j < beside) { row = j / (cols - 1); col = 1 + (j % (cols - 1)); }
            else { int k = j - beside; row = fCount + k / cols; col = k % cols; }
            lp.rowSpec = GridLayout.spec(row); lp.columnSpec = GridLayout.spec(col);
            v.setLayoutParams(lp);
        } catch (Throwable ignored) {}
    }

    private String normalizeSearchDigits(String s) {
        if (s == null || s.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') sb.append(c);
            else if (c >= '\u0660' && c <= '\u0669') sb.append((char) ('0' + (c - '\u0660')));
            else if (c >= '\u06F0' && c <= '\u06F9') sb.append((char) ('0' + (c - '\u06F0')));
        }
        return sb.toString();
    }

    private boolean matchesTileQuery(DrawerTileItem ti, String qLower) {
        if (qLower == null || qLower.isEmpty()) return true;
        if (ti == null) return false;
        String t = ti.title == null ? "" : ti.title.toLowerCase();
        String s = ti.subtitle == null ? "" : ti.subtitle.toLowerCase();
        String v = ti.value == null ? "" : ti.value.toLowerCase();
        if (t.contains(qLower) || s.contains(qLower) || v.contains(qLower)) return true;
        String qDigits = normalizeSearchDigits(qLower);
        if (!qDigits.isEmpty()) {
            if (normalizeSearchDigits(s).contains(qDigits) || normalizeSearchDigits(v).contains(qDigits)) {
                return true;
            }
        }
        return false;
    }

    private void renderAppsIntoGridChunked(GridLayout grid, List<AppEntry> apps, String query, float d, DrawerLayoutSpec spec, boolean isListLayout, int tabColor, boolean openLeft) {
        final int token = ++gridRenderToken;
        grid.removeAllViews();
        grid.setColumnCount(isListLayout ? 1 : spec.cols);
        String q = query.trim().toLowerCase();
        // Folders & panel shortcuts live in their own independent scrollable sidebar column
        final int fCount = 0;
        final int colsF = grid.getColumnCount() > 0 ? grid.getColumnCount() : spec.cols;
        List<AppEntry> filtered = new ArrayList<>();
        for (AppEntry app : apps) {
            if (q.isEmpty() || app.label.toLowerCase().contains(q)) {
                filtered.add(app);
            }
        }
        int colsStep = Math.max(2, isListLayout ? 1 : spec.cols);
        int initialCount = Math.min(Math.max(12, colsStep * 4), filtered.size());
        for (int i = 0; i < initialCount; i++) {
            View av = isListLayout
                    ? buildAppListRow(filtered.get(i), d, spec, tabColor, openLeft)
                    : buildAppCell(filtered.get(i), d, spec);
            grid.addView(av);
            placeAppCell(av, i, fCount, colsF);
        }
        if (filtered.size() > initialCount) {
            final int[] idx = {initialCount};
            final int chunkStep = Math.max(8, Math.min(16, colsStep * 4));
            Runnable appendChunk = new Runnable() {
                @Override
                public void run() {
                    if (token != gridRenderToken || floatingPanelOverlay == null) return;
                    int end = Math.min(idx[0] + chunkStep, filtered.size());
                    for (int i = idx[0]; i < end; i++) {
                        View av = isListLayout
                                ? buildAppListRow(filtered.get(i), d, spec, tabColor, openLeft)
                                : buildAppCell(filtered.get(i), d, spec);
                        grid.addView(av);
                        placeAppCell(av, i, fCount, colsF);
                    }
                    idx[0] = end;
                    if (idx[0] < filtered.size()) {
                        mainHandler.postDelayed(this, 16L);
                    }
                }
            };
            mainHandler.postDelayed(appendChunk, 16L);
        }
    }





    private int resolveSystemAccentColor() {
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                return getResources().getColor(android.R.color.system_accent1_400, getTheme());
            }
        } catch (Throwable ignored) {}
        return Color.rgb(59, 130, 246);
    }

    private int safeParseColor(String hex, int fallback) {
        try {
            if (hex != null && !hex.isEmpty()) {
                return Color.parseColor(hex);
            }
        } catch (Throwable ignored) {}
        return fallback;
    }

    private String extractCompactTabLabel(String name) {
        if (name == null || name.trim().isEmpty()) return "•";
        String trimmed = name.trim();
        int len = trimmed.length();
        for (int i = 0; i < len; ) {
            int cp = trimmed.codePointAt(i);
            int charCount = Character.charCount(cp);
            int type = Character.getType(cp);
            if (type == Character.OTHER_SYMBOL || cp >= 0x1F300) {
                StringBuilder sb = new StringBuilder();
                sb.appendCodePoint(cp);
                if (i + charCount < len && trimmed.codePointAt(i + charCount) == 0xFE0F) {
                    sb.appendCodePoint(0xFE0F);
                }
                return sb.toString();
            }
            i += charCount;
        }
        int firstCp = trimmed.codePointAt(0);
        return new String(Character.toChars(firstCp));
    }

    // Tab 0 is always "الكل" (All Apps) by default everywhere
    private int currentTab = 0;
    private int currentSort = 0;
    private boolean isPanelPinned = false;

    public void showAppsDrawer(int touchGravity, boolean isFirstOpen) {
        showAppsDrawer(touchGravity, isFirstOpen, false);
    }

    // ===== [تشخيص مؤقت] =====
    private final StringBuilder diagLog = new StringBuilder();
    private View reportButton;

    private void dlog(String msg) {
        if (diagLog.length() > 8000) diagLog.delete(0, 4000);
        diagLog.append(new java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(new java.util.Date()))
                .append(' ').append(msg).append('\n');
    }

    private void showReportButton() {
        try {
            if (reportButton != null) { removeOverlayView(reportButton); reportButton = null; }
            float d = realDm().density;
            TextView b = new TextView(this);
            b.setText("📋 نسخ التقرير");
            b.setTextColor(Color.BLACK);
            b.setBackgroundColor(Color.YELLOW);
            b.setTextSize(14);
            b.setPadding((int)(14 * d), (int)(10 * d), (int)(14 * d), (int)(10 * d));
            b.setOnClickListener(v -> copyDiagReport());
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            reportButton = b;
            addOverlayView(b, lp);
        } catch (Throwable t) { dlog("button error " + t); }
    }

    private void copyDiagReport() {
        try {
            DisplayMetrics a = realDm();
            DisplayMetrics r = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(r);
            String crash = String.valueOf(CrashGuard.read());
            if (crash.length() > 3000) crash = crash.substring(crash.length() - 3000);
            String report = "=== Teka Hand report ===\nsdk=" + Build.VERSION.SDK_INT + " model=" + Build.MODEL
                    + "\nrealDm=" + a.widthPixels + "x" + a.heightPixels + " display=" + r.widthPixels + "x" + r.heightPixels
                    + " rotation=" + windowManager.getDefaultDisplay().getRotation() + " density=" + a.density
                    + "\n--- events ---\n" + diagLog + "--- crash.log ---\n" + crash;
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("report", report));
            android.widget.Toast.makeText(this, "تم نسخ التقرير", android.widget.Toast.LENGTH_SHORT).show();
            removeOverlayView(reportButton);
            reportButton = null;
        } catch (Throwable t) { dlog("report error " + t); }
    }

    private boolean drawerOpenedLandscape = false;

    public void showAppsDrawer(int touchGravity, boolean isFirstOpen, final boolean startPinned) {
        isDockingAnimRunning[0] = false;
        removeDockedBubbleImmediate();
        closeFloatingQuickPanelImmediate();
        final float d = realDm().density;
        final DisplayMetrics metrics = realDm();
        final int screenW = metrics.widthPixels;
        final int screenH = metrics.heightPixels;
        PackageManager pm = getPackageManager();

        String bgHex = "#0b101d";
        int alpha = 95;
        String bgImage = "";
        int iconSizeCfg = 0; // Default: very small

        SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
        JSONObject cfg = new JSONObject();
        try {
            cfg = new JSONObject(prefs.getString("config", "{}"));
            ensureV104ConfigMigrated(prefs, cfg);
            bgHex = cfg.optString("drawerBg", "#0b101d");
            alpha = cfg.optInt("drawerAlpha", 95);
            bgImage = cfg.optString("drawerBgImage", "");
            iconSizeCfg = cfg.optInt("drawerIconSize", 0);
        } catch (Exception ignored) {}
        drawerContactsQuery = "";

        final DrawerLayoutSpec spec = new DrawerLayoutSpec(iconSizeCfg, d, screenW);

        // Dynamic Monet Accent Color
        final int accentColor = resolveSystemAccentColor();
        final int accentR = Color.red(accentColor);
        final int accentG = Color.green(accentColor);
        final int accentB = Color.blue(accentColor);

        final int requestedMasterIdx = pendingOpenMasterTabIdx;
        pendingOpenMasterTabIdx = -1;
        if (isFirstOpen) {
            currentTab = 0;
            currentSort = prefs.getInt("lastDrawerSort", 0);
        }

        int r = 11, g = 16, b = 29;
        try {
            r = Integer.valueOf(bgHex.substring(1, 3), 16);
            g = Integer.valueOf(bgHex.substring(3, 5), 16);
            b = Integer.valueOf(bgHex.substring(5, 7), 16);
        } catch (Exception ignored) {}
        final int baseR = r, baseG = g, baseB = b;
        final int bgAlpha = (int)((alpha / 100f) * 255);

        final List<AppEntry> appList = new ArrayList<>();
        final List<DrawerTileItem> customTileList = new ArrayList<>();

        final boolean openLeft = resolveOpenLeft(touchGravity, screenW);
        prefs.edit().putBoolean("lastDrawerLeft", openLeft).apply();

        final int dirMode = openLeft ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL;
        final android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);

        // Ephemeral session state: resets to defaults every time the drawer is reopened
        final boolean[] searchFocusedLock = {false};
        final boolean[] imeVisibleState = {false};
        isPanelPinned = startPinned;
        final boolean isLandscapeMode = screenW > screenH;
        drawerOpenedLandscape = isLandscapeMode;
        final int defaultScrollH = isLandscapeMode
                ? Math.max((int)(120 * d), (int)(screenH * 0.44f))
                : (int)(screenH * 0.36f);
        final int[] userBaseScrollH = {defaultScrollH};
        final int[] baseAnchorTop = {-1};
        final int[] lastKnownVisibleH = {screenH};

        final EditText[] searchBoxRef = new EditText[1];
        final WindowManager.LayoutParams[] panelParamsRef = new WindowManager.LayoutParams[1];

        final ActiveHandleSlot[] drawerEdgeHolder = new ActiveHandleSlot[1];
        final android.widget.FrameLayout backdrop = new android.widget.FrameLayout(this) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (forwardEdgeOverlayTouch(ev, drawerEdgeHolder)) return true;
                return super.dispatchTouchEvent(ev);
            }
            @Override
            public boolean dispatchKeyEvent(android.view.KeyEvent event) {
                if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK) {
                    if (event.getAction() == android.view.KeyEvent.ACTION_UP) {
                        if (imeVisibleState[0] || overlayImeActive) {
                            searchFocusedLock[0] = false;
                            imeVisibleState[0] = false;
                            hideAllOverlayIme();
                            return true;
                        }
                        if (!isPanelPinned) {
                            closeFloatingQuickPanel();
                            return true;
                        }
                    }
                    return !isPanelPinned;
                }
                return super.dispatchKeyEvent(event);
            }
        };
        backdrop.setBackgroundColor(isPanelPinned ? Color.TRANSPARENT : Color.argb(110, 0, 0, 0));

        final SwipeableCardLayout card = new SwipeableCardLayout(this, d);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(spec.cardPadH, (int)(4*d), spec.cardPadH, (int)(8*d));
        card.setElevation(16 * d);
        card.setCameraDistance(9500 * d);

        // Outside touch handling: closes panel when unpinned, passes straight through when pinned!
        backdrop.setOnTouchListener((v, ev) -> {
            if (isPanelPinned) {
                return false; // Pass outside touches directly to underlying apps/system
            }
            if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                int[] loc = new int[2];
                card.getLocationOnScreen(loc);
                float rx = ev.getRawX(), ry = ev.getRawY();
                boolean insideCard = rx >= loc[0] && rx <= loc[0] + card.getWidth()
                        && ry >= loc[1] && ry <= loc[1] + card.getHeight();
                if (!insideCard) {
                    closeFloatingQuickPanel();
                }
            }
            return true;
        });

        final GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.argb(bgAlpha, baseR, baseG, baseB));
        cardBg.setCornerRadius(24 * d);
        cardBg.setStroke((int)(1.8f * d), Color.argb(175, accentR, accentG, accentB));

        final boolean hasCustomBgImage = !bgImage.isEmpty() && bgImage.startsWith("data:image");
        if (hasCustomBgImage) {
            try {
                String base64 = bgImage.substring(bgImage.indexOf(",") + 1);
                final int bgKey = base64.length() * 31 + base64.hashCode();
                android.graphics.Bitmap bmp = (bgImgKey == bgKey) ? bgImgBmp : null;
                if (bmp == null) {
                    byte[] decodedString = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                    android.graphics.BitmapFactory.Options bo = new android.graphics.BitmapFactory.Options();
                    bo.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeByteArray(decodedString, 0, decodedString.length, bo);
                    int maxSide = Math.max(bo.outWidth, bo.outHeight), sample = 1;
                    while (maxSide / sample > 1400) sample *= 2;
                    bo = new android.graphics.BitmapFactory.Options();
                    bo.inSampleSize = sample;
                    bmp = android.graphics.BitmapFactory.decodeByteArray(decodedString, 0, decodedString.length, bo);
                    bgImgKey = bgKey; bgImgBmp = bmp;
                }
                android.graphics.drawable.BitmapDrawable bd = new android.graphics.drawable.BitmapDrawable(getResources(), bmp);
                bd.setAlpha(bgAlpha);
                card.setBackground(bd);
                if (Build.VERSION.SDK_INT >= 21) card.setClipToOutline(true);
            } catch (Exception e) {
                card.setBackground(cardBg);
            }
        } else {
            card.setBackground(cardBg);
        }
        if (Build.VERSION.SDK_INT >= 17) card.setLayoutDirection(dirMode);

        final android.widget.FrameLayout.LayoutParams cardParams =
                new android.widget.FrameLayout.LayoutParams(spec.cardWidth, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT);
        cardParams.gravity = Gravity.TOP | Gravity.LEFT;
        final int edgeMargin = (int)(8 * d);
        final int initLeft = openLeft ? edgeMargin : Math.max(edgeMargin, screenW - spec.cardWidth - edgeMargin);
        final int initTop = isLandscapeMode ? Math.max((int)(12 * d), (int)(screenH * 0.06f)) : (int)(screenH * 0.25f);
        final int[] cardPos = {initLeft, initTop};
        cardParams.leftMargin = isPanelPinned ? 0 : initLeft;
        cardParams.topMargin = isPanelPinned ? 0 : initTop;
        card.setLayoutParams(cardParams);

        final Runnable pushCardBoundsToLayout = () -> {
            WindowManager.LayoutParams lp = panelParamsRef[0];
            if (isPanelPinned) {
                if (cardParams.leftMargin != 0 || cardParams.topMargin != 0) {
                    cardParams.leftMargin = 0;
                    cardParams.topMargin = 0;
                    card.setLayoutParams(cardParams);
                }
                if (lp != null) {
                    lp.gravity = Gravity.TOP | Gravity.LEFT;
                    lp.x = cardPos[0];
                    lp.y = cardPos[1];
                    lp.width = spec.cardWidth;
                    lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
                    try { updateOverlayView(backdrop, lp); } catch (Exception ignored) {}
                }
            } else {
                cardParams.leftMargin = cardPos[0];
                cardParams.topMargin = cardPos[1];
                card.setLayoutParams(cardParams);
            }
        };

        // Top Bar (LTR): Left side = [AppIcon] [✕] [📌] [—], Center = [Pull Handle], Right side = [Move/Drag Zone]
        final ImageView openMainAppIcon = new ImageView(this);
        Drawable selfAppIcon = null;
        try { selfAppIcon = getPackageManager().getApplicationIcon(getPackageName()); } catch (Exception ignored) {}
        if (selfAppIcon == null) {
            try { selfAppIcon = getApplicationInfo().loadIcon(getPackageManager()); } catch (Exception ignored) {}
        }
        if (selfAppIcon != null) {
            openMainAppIcon.setImageDrawable(selfAppIcon);
        } else {
            openMainAppIcon.setImageResource(android.R.drawable.sym_def_app_icon);
        }
        openMainAppIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int selfIconBox = (int)(22 * d);
        openMainAppIcon.setPadding((int)(2 * d), (int)(2 * d), (int)(2 * d), (int)(2 * d));
        final GradientDrawable selfIconBg = new GradientDrawable();
        selfIconBg.setColor(Color.argb(110, 30, 41, 59));
        selfIconBg.setCornerRadius(7 * d);
        selfIconBg.setStroke((int)(1 * d), Color.argb(150, accentR, accentG, accentB));
        openMainAppIcon.setBackground(selfIconBg);
        openMainAppIcon.setOnClickListener(v -> {
            triggerHaptic(18);
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            Intent appIntent = new Intent(EdgeOverlayService.this, MainActivity.class);
            appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            startActivityReliably(appIntent);
        });

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        if (Build.VERSION.SDK_INT >= 17) topBar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        topBar.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (int)(30 * d)));

        int topBtnBox = (int)(23 * d);

        // 1) App Icon (Far Left)
        LinearLayout.LayoutParams topIconLp = new LinearLayout.LayoutParams(selfIconBox, selfIconBox);
        topIconLp.setMargins((int)(2 * d), 0, (int)(3 * d), 0);
        topBar.addView(openMainAppIcon, topIconLp);

        // 2) Close Button (✕) next to App Icon
        TextView closeBtn = new TextView(this);
        closeBtn.setText("✕");
        closeBtn.setTextColor(Color.rgb(239, 68, 68));
        closeBtn.setTextSize(13f);
        closeBtn.setTypeface(null, Typeface.BOLD);
        closeBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(topBtnBox, topBtnBox);
        closeLp.setMargins(0, 0, (int)(2 * d), 0);
        closeBtn.setOnClickListener(v -> closeFloatingQuickPanel());
        topBar.addView(closeBtn, closeLp);

        // 3) Pin Button (📌) next to Close
        final TextView pinBtn = new TextView(this);
        pinBtn.setText("📌");
        pinBtn.setTextColor(Color.WHITE);
        pinBtn.setTextSize(11f);
        pinBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(topBtnBox, topBtnBox);
        pinLp.setMargins(0, 0, (int)(2 * d), 0);
        topBar.addView(pinBtn, pinLp);

        // 4) Minimize / Dock Button (—) next to Pin
        final TextView dockBtn = new TextView(this);
        dockBtn.setText("—");
        dockBtn.setTextColor(Color.WHITE);
        dockBtn.setTextSize(11.5f);
        dockBtn.setTypeface(null, Typeface.BOLD);
        dockBtn.setAlpha(0.8f);
        dockBtn.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(topBtnBox, topBtnBox);
        dockLp.setMargins(0, 0, (int)(4 * d), 0);
        topBar.addView(dockBtn, dockLp);

        // 5) Center Pull Handle
        LinearLayout centerDismissZone = new LinearLayout(this);
        centerDismissZone.setGravity(Gravity.CENTER);
        centerDismissZone.setLayoutParams(new LinearLayout.LayoutParams((int)(46 * d), LinearLayout.LayoutParams.MATCH_PARENT));

        final View grab = new View(this);
        final GradientDrawable grabBg = new GradientDrawable();
        grabBg.setColor(Color.argb(185, 255, 255, 255));
        grabBg.setCornerRadius(3 * d);
        grab.setBackground(grabBg);
        centerDismissZone.addView(grab, new LinearLayout.LayoutParams((int)(34 * d), (int)(4.5f * d)));
        topBar.addView(centerDismissZone);

        // 6) Wide Right Move Zone (Drag from the RIGHT side to move the panel)
        View rightMoveZone = new View(this);
        rightMoveZone.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
        topBar.addView(rightMoveZone);

        card.addView(topBar);

        // Double-Tap on Top Bar toggles between Expanded and Compact drawer size
        final boolean[] isDrawerExpanded = {false};
        final int[] savedCompactW = {spec.cardWidth};
        final int[] savedCompactScrollH = {defaultScrollH};
        final Runnable[] toggleExpandRef = new Runnable[1];
        final long[] lastTopTapTime = {0L};
        final float[] lastTopTapXY = {0f, 0f};
        final int topTapSlop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        final java.util.function.BiConsumer<Float, Float> registerTopBarTap = (rawX, rawY) -> {
            long now = System.currentTimeMillis();
            if ((now - lastTopTapTime[0]) < 330L
                    && Math.hypot(rawX - lastTopTapXY[0], rawY - lastTopTapXY[1]) < (52f * d)) {
                lastTopTapTime[0] = 0L;
                triggerHaptic(22);
                if (toggleExpandRef[0] != null) toggleExpandRef[0].run();
            } else {
                lastTopTapTime[0] = now;
                lastTopTapXY[0] = rawX;
                lastTopTapXY[1] = rawY;
            }
        };

        final int[] activeTabBorderColorRef = {accentColor};
        final Runnable resetDismissVisual = () -> {
            grabBg.setColor(Color.argb(185, 255, 255, 255));
            if (!hasCustomBgImage) {
                int bc = activeTabBorderColorRef[0];
                cardBg.setColor(Color.argb(bgAlpha, baseR, baseG, baseB));
                cardBg.setStroke((int)(1.9f * d), Color.argb(215, Color.red(bc), Color.green(bc), Color.blue(bc)));
            }
        };

        final Runnable springCardBack3D = () -> {
            resetDismissVisual.run();
            card.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .rotationX(0f)
                    .rotationY(0f)
                    .rotation(0f)
                    .translationX(0f)
                    .translationY(0f)
                    .setDuration(290)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.22f))
                    .start();
        };

        final java.util.function.BiConsumer<Boolean, Integer> trigger3DDockCollapse = (dockRight, bubbleY) -> {
            if (isDockingAnimRunning[0]) return;
            isDockingAnimRunning[0] = true;
            resetDismissVisual.run();
            int cwNow = card.getWidth() > 0 ? card.getWidth() : spec.cardWidth;
            int chNow = card.getHeight() > 0 ? card.getHeight() : (int)(screenH * 0.48f);
            card.animate().cancel();
            card.setCameraDistance(11500 * d);
            card.setPivotX(dockRight ? cwNow : 0f);
            card.setPivotY(chNow * 0.5f);
            final boolean keepPin = isPanelPinned;
            card.animate()
                    .translationX(dockRight ? (cwNow * 0.68f) : (-cwNow * 0.68f))
                    .rotationY(dockRight ? 58f : -58f)
                    .rotationX(-12f)
                    .rotation(dockRight ? 9f : -9f)
                    .scaleX(0.14f)
                    .scaleY(0.14f)
                    .alpha(0f)
                    .setDuration(235)
                    .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                    .setListener(new android.animation.AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(android.animation.Animator animation) {
                            collapseDrawerToSideBubble(dockRight, bubbleY, keepPin);
                        }
                    })
                    .start();
        };

        // Left & Right side move listener (moves panel freely anywhere on screen; high-depth 3D fold when pulled to screen edge)
        View.OnTouchListener sideMoveTouch = new View.OnTouchListener() {
            float downRawX, downRawY;
            long downTime;
            int origLeft, origTop;
            boolean edgeDockReady = false;
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int cw = card.getWidth() > 0 ? card.getWidth() : spec.cardWidth;
                int ch = card.getHeight() > 0 ? card.getHeight() : (int)(screenH * 0.48f);
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = ev.getRawX();
                        downRawY = ev.getRawY();
                        downTime = System.currentTimeMillis();
                        origLeft = cardPos[0];
                        origTop = cardPos[1];
                        edgeDockReady = false;
                        card.animate().cancel();
                        card.setCameraDistance(11500 * d);
                        triggerHaptic(8);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = ev.getRawX() - downRawX;
                        float dy = ev.getRawY() - downRawY;
                        int nx = origLeft + (int) dx;
                        int ny = origTop + (int) dy;
                        int maxX = Math.max(0, screenW - cw);
                        int maxY = Math.max((int)(24 * d), screenH - ch - (int)(12 * d));
                        cardPos[0] = Math.max(0, Math.min(maxX, nx));
                        cardPos[1] = Math.max((int)(24 * d), Math.min(maxY, ny));
                        baseAnchorTop[0] = cardPos[1];
                        pushCardBoundsToLayout.run();

                        float rightP = dx > 12 * d ? Math.max(0f, Math.min(1f, (nx - (maxX - 44 * d)) / (84 * d))) : 0f;
                        float leftP = dx < -12 * d ? Math.max(0f, Math.min(1f, ((44 * d) - nx) / (84 * d))) : 0f;
                        float p = Math.max(rightP, leftP);
                        boolean toRight = rightP >= leftP;

                        if (p > 0.01f) {
                            card.setPivotX(toRight ? cw : 0f);
                            card.setPivotY(ch * 0.5f);
                            card.setRotationY((toRight ? 36f : -36f) * p);
                            card.setRotationX(-6f * p);
                            card.setRotation((toRight ? 6f : -6f) * p);
                            float sc = 1f - (0.20f * p);
                            card.setScaleX(sc);
                            card.setScaleY(sc);
                            card.setAlpha(1f - (0.26f * p));
                            card.setTranslationX((toRight ? 26f * d : -26f * d) * p);
                        } else {
                            card.setRotationY(0f);
                            card.setRotationX(0f);
                            card.setRotation(0f);
                            card.setScaleX(1f);
                            card.setScaleY(1f);
                            card.setAlpha(1f);
                            card.setTranslationX(0f);
                        }

                        boolean nearEdge = p >= 0.50f;
                        if (nearEdge && !edgeDockReady) {
                            edgeDockReady = true;
                            triggerHaptic(20);
                            grabBg.setColor(Color.rgb(accentR, accentG, accentB));
                            if (!hasCustomBgImage) {
                                cardBg.setStroke((int)(2.4f * d), Color.argb(255, accentR, accentG, accentB));
                            }
                        } else if (!nearEdge && edgeDockReady) {
                            edgeDockReady = false;
                            resetDismissVisual.run();
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float upDx = ev.getRawX() - downRawX;
                        long elapsed = Math.max(1L, System.currentTimeMillis() - downTime);
                        float vx = upDx / elapsed;
                        boolean dockRight = (edgeDockReady && upDx > 0)
                                || (cardPos[0] + cw >= screenW - (int)(8 * d) && upDx > 24 * d)
                                || (vx > 0.65f && (cardPos[0] + cw / 2f) > screenW * 0.55f);
                        boolean dockLeft = (edgeDockReady && upDx < 0)
                                || (cardPos[0] <= (int)(8 * d) && upDx < -24 * d)
                                || (vx < -0.65f && (cardPos[0] + cw / 2f) < screenW * 0.45f);
                        float upDySide = ev.getRawY() - downRawY;
                        boolean isSideTap = (ev.getActionMasked() == MotionEvent.ACTION_UP)
                                && elapsed < 260L
                                && Math.hypot(upDx, upDySide) < topTapSlop;
                        if (ev.getActionMasked() == MotionEvent.ACTION_UP && (dockRight || dockLeft)) {
                            triggerHaptic(24);
                            int bubbleY = cardPos[1] + (ch / 2) - (int)(27 * d);
                            trigger3DDockCollapse.accept(dockRight, bubbleY);
                        } else {
                            springCardBack3D.run();
                            if (isSideTap) {
                                registerTopBarTap.accept(ev.getRawX(), ev.getRawY());
                            }
                        }
                        return true;
                }
                return false;
            }
        };
        rightMoveZone.setOnTouchListener(sideMoveTouch);

        // Center Handle: Pull DOWN to close (3D fade/tilt) OR Drag/Throw SIDEWAYS to fold in 3D & dock as floating app icon!
        centerDismissZone.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            long downTime;
            int origLeft, origTop;
            int gestureAxis = 0; // 0 = undecided, 1 = vertical dismiss, 2 = horizontal move/dock
            boolean crossedThreshold = false;
            final int touchSlop = android.view.ViewConfiguration.get(EdgeOverlayService.this).getScaledTouchSlop();

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int cw = card.getWidth() > 0 ? card.getWidth() : spec.cardWidth;
                int ch = card.getHeight() > 0 ? card.getHeight() : (int)(screenH * 0.48f);
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = ev.getRawX();
                        downRawY = ev.getRawY();
                        downTime = System.currentTimeMillis();
                        origLeft = cardPos[0];
                        origTop = cardPos[1];
                        gestureAxis = 0;
                        crossedThreshold = false;
                        card.animate().cancel();
                        card.setCameraDistance(11500 * d);
                        card.setPivotX(cw / 2f);
                        card.setPivotY(ch * 0.85f);
                        triggerHaptic(10);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        float rawDx = ev.getRawX() - downRawX;
                        float rawDy = ev.getRawY() - downRawY;
                        if (gestureAxis == 0) {
                            if (Math.abs(rawDx) > touchSlop || Math.abs(rawDy) > touchSlop) {
                                if (Math.abs(rawDx) > Math.abs(rawDy) * 1.1f) {
                                    gestureAxis = 2;
                                } else {
                                    gestureAxis = 1;
                                }
                            } else {
                                return true;
                            }
                        }

                        if (gestureAxis == 2) {
                            int nx = origLeft + (int) rawDx;
                            int ny = origTop + (int) rawDy;
                            int maxX = Math.max(0, screenW - cw);
                            int maxY = Math.max((int)(24 * d), screenH - ch - (int)(12 * d));
                            cardPos[0] = Math.max(0, Math.min(maxX, nx));
                            cardPos[1] = Math.max((int)(24 * d), Math.min(maxY, ny));
                            baseAnchorTop[0] = cardPos[1];
                            pushCardBoundsToLayout.run();

                            float rightP = rawDx > 10 * d ? Math.max(0f, Math.min(1f, (nx - (maxX - 48 * d)) / (86 * d))) : 0f;
                            float leftP = rawDx < -10 * d ? Math.max(0f, Math.min(1f, ((48 * d) - nx) / (86 * d))) : 0f;
                            float p = Math.max(rightP, leftP);
                            boolean toRight = rightP >= leftP;

                            if (p > 0.01f) {
                                card.setPivotX(toRight ? cw : 0f);
                                card.setPivotY(ch * 0.5f);
                                card.setRotationY((toRight ? 38f : -38f) * p);
                                card.setRotationX(-6f * p);
                                card.setRotation((toRight ? 6.5f : -6.5f) * p);
                                float sc = 1f - (0.21f * p);
                                card.setScaleX(sc);
                                card.setScaleY(sc);
                                card.setAlpha(1f - (0.28f * p));
                                card.setTranslationX((toRight ? 28f * d : -28f * d) * p);
                            } else {
                                card.setRotationY(0f);
                                card.setRotationX(0f);
                                card.setRotation(0f);
                                card.setScaleX(1f);
                                card.setScaleY(1f);
                                card.setAlpha(1f);
                                card.setTranslationX(0f);
                            }

                            boolean nearEdge = p >= 0.50f
                                    || (cardPos[0] + cw / 2f >= screenW * 0.72f && rawDx > 40 * d)
                                    || (cardPos[0] + cw / 2f <= screenW * 0.28f && rawDx < -40 * d);
                            if (nearEdge && !crossedThreshold) {
                                crossedThreshold = true;
                                triggerHaptic(22);
                                grabBg.setColor(Color.rgb(accentR, accentG, accentB));
                                if (!hasCustomBgImage) {
                                    cardBg.setStroke((int)(2.4f * d), Color.argb(255, accentR, accentG, accentB));
                                }
                            } else if (!nearEdge && crossedThreshold) {
                                crossedThreshold = false;
                                resetDismissVisual.run();
                            }
                            return true;
                        }

                        float dy = Math.max(0f, rawDy);
                        float maxPull = Math.max(115f * d, ch * 0.48f);
                        float progress = Math.max(0f, Math.min(1f, dy / maxPull));

                        // Interactive 3D gradual fade, scale & backward tilt following finger
                        card.setAlpha(1f - (0.68f * progress));
                        float sc = 1f - (0.15f * progress);
                        card.setScaleX(sc);
                        card.setScaleY(sc);
                        card.setRotationX(-14f * progress);
                        card.setTranslationY(dy * 0.42f);

                        if (progress >= 0.48f && !crossedThreshold) {
                            crossedThreshold = true;
                            triggerHaptic(24);
                            grabBg.setColor(Color.rgb(248, 113, 113));
                            if (!hasCustomBgImage) {
                                cardBg.setStroke((int)(2.2f * d), Color.rgb(239, 68, 68));
                            }
                        } else if (progress < 0.48f && crossedThreshold) {
                            crossedThreshold = false;
                            resetDismissVisual.run();
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float upDx = ev.getRawX() - downRawX;
                        float upDy = ev.getRawY() - downRawY;
                        long elapsed = Math.max(1L, System.currentTimeMillis() - downTime);

                        if (gestureAxis == 2) {
                            float vx = upDx / elapsed;
                            boolean dockRight = (crossedThreshold && upDx > 0)
                                    || (cardPos[0] + cw >= screenW - (int)(10 * d) && upDx > 18 * d)
                                    || (vx > 0.50f && (cardPos[0] + cw / 2f) > screenW * 0.50f);
                            boolean dockLeft = (crossedThreshold && upDx < 0)
                                    || (cardPos[0] <= (int)(10 * d) && upDx < -18 * d)
                                    || (vx < -0.50f && (cardPos[0] + cw / 2f) < screenW * 0.50f);
                            if (ev.getActionMasked() == MotionEvent.ACTION_UP && (dockRight || dockLeft)) {
                                triggerHaptic(24);
                                int bubbleY = cardPos[1] + (ch / 2) - (int)(28 * d);
                                trigger3DDockCollapse.accept(dockRight, bubbleY);
                            } else {
                                springCardBack3D.run();
                            }
                            return true;
                        }

                        float maxPullUp = Math.max(115f * d, ch * 0.48f);
                        float finalProgress = Math.max(0f, Math.min(1f, upDy / maxPullUp));
                        boolean fastFlick = (upDy > 34 * d && elapsed < 320);

                        boolean isCenterTap = (ev.getActionMasked() == MotionEvent.ACTION_UP)
                                && elapsed < 260L
                                && Math.hypot(upDx, upDy) < topTapSlop;
                        if (ev.getActionMasked() == MotionEvent.ACTION_UP && (fastFlick || finalProgress >= 0.48f)) {
                            triggerHaptic(20);
                            closeFloatingQuickPanel();
                        } else {
                            springCardBack3D.run();
                            if (isCenterTap) {
                                registerTopBarTap.accept(ev.getRawX(), ev.getRawY());
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, (int)(6*d));
        if (Build.VERSION.SDK_INT >= 17) header.setLayoutDirection(dirMode);

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.HORIZONTAL);
        titleBox.setGravity(Gravity.CENTER_VERTICAL);
        if (Build.VERSION.SDK_INT >= 17) titleBox.setLayoutDirection(dirMode);

        TextView title = new TextView(this);
        title.setText("التطبيقات");
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setTypeface(null, Typeface.BOLD);
        titleBox.addView(title);

        // Smart Counter Badge
        final TextView countBadge = new TextView(this);
        countBadge.setTextColor(Color.WHITE);
        countBadge.setTextSize(11f);
        countBadge.setTypeface(null, Typeface.BOLD);
        countBadge.setPadding((int)(7*d), (int)(1.5f*d), (int)(7*d), (int)(1.5f*d));
        countBadge.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.argb(230, accentR, accentG, accentB));
        badgeBg.setCornerRadius(10 * d);
        countBadge.setBackground(badgeBg);
        LinearLayout.LayoutParams cbParams2 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cbParams2.setMargins((int)(7*d), 0, (int)(7*d), 0);
        titleBox.addView(countBadge, cbParams2);

        header.addView(titleBox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // Center Notifications Shade Toggle Button (🔔) right below the top pull handle
        final TextView notifShadeBtn = new TextView(this);
        notifShadeBtn.setText("🔔");
        notifShadeBtn.setTextColor(Color.WHITE);
        notifShadeBtn.setTextSize(12f);
        notifShadeBtn.setGravity(Gravity.CENTER);
        notifShadeBtn.setPadding((int)(8 * d), (int)(3.5f * d), (int)(8 * d), (int)(3.5f * d));
        final GradientDrawable notifBtnBg = new GradientDrawable();
        notifBtnBg.setColor(Color.argb(65, accentR, accentG, accentB));
        notifBtnBg.setCornerRadius(10 * d);
        notifBtnBg.setStroke((int)(1 * d), Color.argb(145, accentR, accentG, accentB));
        notifShadeBtn.setBackground(notifBtnBg);
        LinearLayout.LayoutParams nsbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nsbLp.setMargins((int)(4 * d), 0, (int)(4 * d), 0);
        notifShadeBtn.setOnClickListener(v -> {
            triggerHaptic(18);
            notifShadeBtn.animate().scaleX(0.86f).scaleY(0.86f).setDuration(75).withEndAction(() ->
                    notifShadeBtn.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
            ).start();
            executeSystemToggle("TOGGLE_NOTIFICATIONS");
        });
        header.addView(notifShadeBtn, nsbLp);

        // Auto-Ghost Mode when Pinned (dims to 26% after 2.2s idle so screen behind stays readable; wakes instantly on touch)
        final boolean[] isGhostDimmed = {false};
        final Runnable[] ghostTimerRef = new Runnable[1];
        ghostTimerRef[0] = () -> {
            if (floatingPanelOverlay == null || !isPanelPinned || imeVisibleState[0] || appContextMenuOverlay != null) return;
            isGhostDimmed[0] = true;
            card.animate().alpha(0.26f).setDuration(360).start();
        };
        final Runnable wakeCardFromGhost = () -> {
            mainHandler.removeCallbacks(ghostTimerRef[0]);
            if (isGhostDimmed[0] || card.getAlpha() < 0.99f) {
                isGhostDimmed[0] = false;
                card.animate().cancel();
                card.setAlpha(1f);
            }
        };
        final Runnable scheduleCardGhost = () -> {
            mainHandler.removeCallbacks(ghostTimerRef[0]);
            if (isPanelPinned && !imeVisibleState[0] && floatingPanelOverlay != null) {
                mainHandler.postDelayed(ghostTimerRef[0], 2200);
            }
        };
        card.onUserTouchWake = wakeCardFromGhost;
        card.onUserTouchEnd = scheduleCardGhost;

        TextView sortBtn = new TextView(this);
        String[] sortNames = {"الأحدث ⏱", "أبجدي 🔠", "يدوي ✋"};
        sortBtn.setText(sortNames[currentSort]);
        sortBtn.setTextColor(Color.rgb(16, 185, 129));
        sortBtn.setTextSize(10.5f);
        sortBtn.setTypeface(null, Typeface.BOLD);
        sortBtn.setPadding((int)(6*d), (int)(6*d), (int)(6*d), (int)(6*d));
        header.addView(sortBtn);

        // Quick Switch to Last App Button (⇄)
        final TextView switchLastBtn = new TextView(this);
        switchLastBtn.setText("⇄");
        switchLastBtn.setTextColor(Color.rgb(96, 165, 250));
        switchLastBtn.setTextSize(13.5f);
        switchLastBtn.setTypeface(null, Typeface.BOLD);
        switchLastBtn.setPadding((int)(6*d), (int)(4*d), (int)(6*d), (int)(4*d));
        switchLastBtn.setOnClickListener(v -> {
            triggerHaptic(18);
            if (!isPanelPinned) {
                closeFloatingQuickPanel();
            }
            if (GestureAccessibilityService.instance != null) {
                GestureAccessibilityService.instance.executeSystemAction("LAST_APP");
            }
        });
        header.addView(switchLastBtn);

        dockBtn.setOnClickListener(v -> {
            triggerHaptic(16);
            int ch = card.getHeight() > 0 ? card.getHeight() : (int)(screenH * 0.48f);
            boolean dockRight = (cardPos[0] + (spec.cardWidth / 2)) >= (screenW / 2);
            int bubbleY = cardPos[1] + (ch / 2) - (int)(28 * d);
            trigger3DDockCollapse.accept(dockRight, bubbleY);
        });
        final Runnable syncPinVisualAndWindow = () -> {
            WindowManager.LayoutParams lp = panelParamsRef[0];
            if (isPanelPinned) {
                pinBtn.setAlpha(1f);
                GradientDrawable pBg = new GradientDrawable();
                pBg.setColor(Color.argb(115, accentR, accentG, accentB));
                pBg.setCornerRadius(8 * d);
                pBg.setStroke((int)(1.2f * d), Color.argb(255, accentR, accentG, accentB));
                pinBtn.setBackground(pBg);
                backdrop.setBackgroundColor(Color.TRANSPARENT);
                cardParams.leftMargin = 0;
                cardParams.topMargin = 0;
                card.setLayoutParams(cardParams);
                if (lp != null) {
                    lp.gravity = Gravity.TOP | Gravity.LEFT;
                    lp.x = cardPos[0];
                    lp.y = cardPos[1];
                    lp.width = spec.cardWidth;
                    lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
                    lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                    try { updateOverlayView(backdrop, lp); } catch (Exception ignored) {}
                }
            } else {
                pinBtn.setAlpha(0.65f);
                pinBtn.setBackground(null);
                backdrop.setBackgroundColor(Color.argb(110, 0, 0, 0));
                if (lp != null) {
                    lp.gravity = Gravity.TOP | Gravity.LEFT;
                    lp.x = 0;
                    lp.y = 0;
                    lp.width = WindowManager.LayoutParams.MATCH_PARENT;
                    lp.height = WindowManager.LayoutParams.MATCH_PARENT;
                    lp.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                    try { updateOverlayView(backdrop, lp); } catch (Exception ignored) {}
                }
                cardParams.leftMargin = cardPos[0];
                cardParams.topMargin = cardPos[1];
                card.setLayoutParams(cardParams);
            }
        };
        if (isPanelPinned) {
            pinBtn.setAlpha(1f);
            GradientDrawable pBg = new GradientDrawable();
            pBg.setColor(Color.argb(115, accentR, accentG, accentB));
            pBg.setCornerRadius(8 * d);
            pBg.setStroke((int)(1.2f * d), Color.argb(255, accentR, accentG, accentB));
            pinBtn.setBackground(pBg);
        } else {
            pinBtn.setAlpha(0.65f);
        }
        pinBtn.setOnClickListener(v -> {
            isPanelPinned = !isPanelPinned;
            syncPinVisualAndWindow.run();
            if (isPanelPinned) {
                scheduleCardGhost.run();
            } else {
                wakeCardFromGhost.run();
            }
            triggerHaptic(18);
        });
        if (isPanelPinned) {
            scheduleCardGhost.run();
        }
        card.addView(header);

        final LinearLayout pinnedMiniBar = new LinearLayout(this);
        pinnedMiniBar.setOrientation(LinearLayout.HORIZONTAL);
        pinnedMiniBar.setGravity(Gravity.CENTER);
        pinnedMiniBar.setPadding(0, 0, 0, (int)(5 * d));
        if (Build.VERSION.SDK_INT >= 17) pinnedMiniBar.setLayoutDirection(dirMode);
        card.addView(pinnedMiniBar);

        LinearLayout tabContainer = new LinearLayout(this);
        tabContainer.setOrientation(LinearLayout.HORIZONTAL);
        tabContainer.setPadding(0, 0, 0, (int)(6*d));
        if (Build.VERSION.SDK_INT >= 17) tabContainer.setLayoutDirection(dirMode);

        final int[] drawerTabStyleRef = {cfg.optInt("drawerTabStyle", 0)}; // 0 = Pills, 1 = Underline (HyperOS), 2 = Compact Icons
        final JSONObject[] cfgHolderRef = {cfg};
        JSONArray rawTabs = cfg.optJSONArray("drawerTabs");
        if (rawTabs == null || rawTabs.length() == 0) {
            try {
                rawTabs = new JSONArray("[{\"name\":\"الكل 📱\",\"type\":\"all\",\"color\":\"#3b82f6\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"المفضلة ⭐\",\"type\":\"fav\",\"color\":\"#f59e0b\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"جهات الاتصال 📞\",\"type\":\"contacts\",\"color\":\"#10b981\",\"layout\":\"grid\",\"hidden\":false,\"contacts\":[]},{\"name\":\"الأدوات 🛠️\",\"type\":\"cat\",\"cat\":\"tool\",\"color\":\"#10b981\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"الألعاب 🎮\",\"type\":\"cat\",\"cat\":\"game\",\"color\":\"#ef4444\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"سوشيال 💬\",\"type\":\"cat\",\"cat\":\"social\",\"color\":\"#8b5cf6\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"ميديا 🎵\",\"type\":\"cat\",\"cat\":\"media\",\"color\":\"#ec4899\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"أخرى 🧩\",\"type\":\"cat\",\"cat\":\"other\",\"color\":\"#64748b\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"ودجت 🖼️\",\"type\":\"widget\",\"color\":\"#06b6d4\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"أزرار سريعة ⚡\",\"type\":\"toggles\",\"color\":\"#f59e0b\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"الحافظة 📋\",\"type\":\"snippets\",\"color\":\"#06b6d4\",\"layout\":\"list\",\"hidden\":false,\"snippets\":[]},{\"name\":\"المواقع 🌐\",\"type\":\"bookmarks\",\"color\":\"#8b5cf6\",\"layout\":\"grid\",\"hidden\":false,\"bookmarks\":[{\"name\":\"جوجل\",\"url\":\"https://www.google.com\",\"emoji\":\"🔍\"},{\"name\":\"يوتيوب\",\"url\":\"https://m.youtube.com\",\"emoji\":\"▶️\"}]}]");
                cfgHolderRef[0].put("drawerTabs", rawTabs);
                cfgHolderRef[0].put("v51SpecialTabsSeeded", true);
                String seededStr = cfgHolderRef[0].toString();
                lastBuiltCfg = seededStr;
                prefs.edit().putString("config", seededStr).apply();
            } catch (Exception ignored) {
                rawTabs = new JSONArray();
            }
        } else {
            try {
                java.util.HashSet<String> existingTypes = new java.util.HashSet<>();
                for (int ti = 0; ti < rawTabs.length(); ti++) {
                    JSONObject existingObj = rawTabs.optJSONObject(ti);
                    if (existingObj != null) existingTypes.add(existingObj.optString("type", ""));
                }
                boolean tabsMutated = false;
                if (!existingTypes.contains("contacts")) {
                    JSONArray rebuilt = new JSONArray();
                    JSONObject contactsObj = new JSONObject("{\"name\":\"جهات الاتصال 📞\",\"type\":\"contacts\",\"color\":\"#10b981\",\"layout\":\"grid\",\"hidden\":false,\"contacts\":[]}");
                    int insPos = Math.min(2, rawTabs.length());
                    for (int ti = 0; ti < rawTabs.length(); ti++) {
                        if (ti == insPos) rebuilt.put(contactsObj);
                        rebuilt.put(rawTabs.opt(ti));
                    }
                    if (insPos >= rawTabs.length()) rebuilt.put(contactsObj);
                    rawTabs = rebuilt;
                    existingTypes.add("contacts");
                    tabsMutated = true;
                }
                if (!cfg.optBoolean("v51SpecialTabsSeeded", false)) {
                    String[][] extras = new String[][]{
                        {"toggles", "{\"name\":\"أزرار سريعة ⚡\",\"type\":\"toggles\",\"color\":\"#f59e0b\",\"layout\":\"grid\",\"hidden\":false}"},
                        {"snippets", "{\"name\":\"الحافظة 📋\",\"type\":\"snippets\",\"color\":\"#06b6d4\",\"layout\":\"list\",\"hidden\":false,\"snippets\":[]}"},
                        {"bookmarks", "{\"name\":\"المواقع 🌐\",\"type\":\"bookmarks\",\"color\":\"#8b5cf6\",\"layout\":\"grid\",\"hidden\":false,\"bookmarks\":[{\"name\":\"جوجل\",\"url\":\"https://www.google.com\",\"emoji\":\"🔍\"},{\"name\":\"يوتيوب\",\"url\":\"https://m.youtube.com\",\"emoji\":\"▶️\"}]}"}
                    };
                    for (String[] ex : extras) {
                        if (!existingTypes.contains(ex[0])) {
                            rawTabs.put(new JSONObject(ex[1]));
                            tabsMutated = true;
                        }
                    }
                    cfgHolderRef[0].put("v51SpecialTabsSeeded", true);
                    tabsMutated = true;
                }
                if (tabsMutated) {
                    cfgHolderRef[0].put("drawerTabs", rawTabs);
                    String seededStr = cfgHolderRef[0].toString();
                    lastBuiltCfg = seededStr;
                    prefs.edit().putString("config", seededStr).apply();
                }
            } catch (Exception ignored) {}
        }
        final JSONArray[] masterTabsArrRef = {rawTabs};
        final JSONArray[] tabsArrRef = {new JSONArray()};
        final List<Integer> visibleToMasterIdx = new ArrayList<>();
        final int[] tabsCountRef = {1};

        final Runnable syncVisibleTabsFromMaster = () -> {
            JSONArray nextVis = new JSONArray();
            visibleToMasterIdx.clear();
            JSONArray mArr = masterTabsArrRef[0];
            if (mArr != null) {
                for (int i = 0; i < mArr.length(); i++) {
                    JSONObject tObj = mArr.optJSONObject(i);
                    if (tObj != null && !tObj.optBoolean("hidden", false)) {
                        nextVis.put(tObj);
                        visibleToMasterIdx.add(i);
                    }
                }
                if (nextVis.length() == 0) {
                    for (int i = 0; i < mArr.length(); i++) {
                        JSONObject tObj = mArr.optJSONObject(i);
                        if (tObj != null) {
                            nextVis.put(tObj);
                            visibleToMasterIdx.add(i);
                        }
                    }
                }
            }
            tabsArrRef[0] = nextVis;
            tabsCountRef[0] = Math.max(1, nextVis.length());
        };
        syncVisibleTabsFromMaster.run();

        final Runnable syncPinnedMiniBar = () -> {
            pinnedMiniBar.removeAllViews();
            boolean showMini = cfgHolderRef[0] != null && cfgHolderRef[0].optBoolean("pinnedQuickBar", false);
            if (!showMini) {
                pinnedMiniBar.setVisibility(View.GONE);
                return;
            }
            List<String> topCodes = new ArrayList<>();
            JSONArray mArr = masterTabsArrRef[0];
            if (mArr != null) {
                for (int mi = 0; mi < mArr.length(); mi++) {
                    JSONObject mo = mArr.optJSONObject(mi);
                    if (mo != null && "toggles".equals(mo.optString("type", ""))) {
                        JSONArray tArr = mo.optJSONArray("toggles");
                        if (tArr != null) {
                            for (int ti = 0; ti < tArr.length() && topCodes.size() < 4; ti++) {
                                String c = tArr.optString(ti, "");
                                if (!c.isEmpty() && !topCodes.contains(c)) topCodes.add(c);
                            }
                        }
                        break;
                    }
                }
            }
            if (topCodes.isEmpty()) {
                topCodes.add("FLASHLIGHT");
                topCodes.add("RINGER_TOGGLE");
                topCodes.add("SCREENSHOT");
                topCodes.add("LOCK_SCREEN");
            }
            pinnedMiniBar.setVisibility(View.VISIBLE);
            for (int pi = 0; pi < topCodes.size(); pi++) {
                final DrawerTileItem item = buildSingleToggleTile(topCodes.get(pi));
                if (item == null) continue;
                boolean active = item.subtitle != null && item.subtitle.startsWith("مُفعّل");
                LinearLayout pill = new LinearLayout(this);
                pill.setOrientation(LinearLayout.HORIZONTAL);
                pill.setGravity(Gravity.CENTER);
                pill.setPadding((int)(5 * d), (int)(4 * d), (int)(5 * d), (int)(4 * d));
                GradientDrawable pBg = new GradientDrawable();
                pBg.setColor(active ? Color.argb(185, Color.red(item.color), Color.green(item.color), Color.blue(item.color)) : Color.argb(145, 30, 41, 59));
                pBg.setCornerRadius(10 * d);
                pBg.setStroke((int)(1 * d), active ? Color.WHITE : Color.argb(85, Color.red(item.color), Color.green(item.color), Color.blue(item.color)));
                pill.setBackground(pBg);

                TextView emTv = new TextView(this);
                emTv.setText(item.badgeEmoji);
                emTv.setTextSize(12f);
                pill.addView(emTv);

                TextView lblTv = new TextView(this);
                String shortTitle = item.title;
                int pIdx = shortTitle.indexOf('(');
                if (pIdx > 0) shortTitle = shortTitle.substring(0, pIdx).trim();
                lblTv.setText(" " + shortTitle);
                lblTv.setTextColor(Color.WHITE);
                lblTv.setTextSize(9.5f);
                lblTv.setTypeface(null, Typeface.BOLD);
                lblTv.setMaxLines(1);
                lblTv.setEllipsize(TextUtils.TruncateAt.END);
                pill.addView(lblTv);

                pill.setOnClickListener(v -> {
                    triggerHaptic(18);
                    executeCustomTileAction(item);
                });
                pill.setOnLongClickListener(v -> {
                    triggerHaptic(24);
                    openSystemToggleDeepSettings(item.value);
                    return true;
                });
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                plp.setMargins((int)(2 * d), 0, (int)(2 * d), 0);
                pinnedMiniBar.addView(pill, plp);
            }
        };
        syncPinnedMiniBar.run();

        if (requestedMasterIdx >= 0) {
            int mappedVis = visibleToMasterIdx.indexOf(requestedMasterIdx);
            if (mappedVis >= 0) currentTab = mappedVis;
        }
        if (currentTab < 0 || currentTab >= tabsCountRef[0]) currentTab = 0;

        final java.util.function.Supplier<String> getActiveTabType = () -> {
            JSONObject obj = tabsArrRef[0].optJSONObject(currentTab);
            return obj != null ? obj.optString("type", "all") : "all";
        };
        final java.util.function.Supplier<Boolean> isActiveTabListLayout = () -> {
            JSONObject obj = tabsArrRef[0].optJSONObject(currentTab);
            return obj != null && "list".equals(obj.optString("layout", "grid"));
        };
        final java.util.function.IntSupplier getActiveTabColor = () -> {
            JSONObject obj = tabsArrRef[0].optJSONObject(currentTab);
            String hex = obj != null ? obj.optString("color", "#3b82f6") : "#3b82f6";
            return safeParseColor(hex, accentColor);
        };

        final List<TextView> tabLabelViews = new ArrayList<>();
        final List<GradientDrawable> tabBgDrawables = new ArrayList<>();
        final List<View> tabUnderlineBars = new ArrayList<>();
        final Runnable[] refreshGridRef = new Runnable[1];
        final java.util.function.IntConsumer[] showTabQuickEditMenuRef = new java.util.function.IntConsumer[1];

        // Quick "+ Add Tab" pill at the end of the drawer tab strip
        final TextView addNewTabPill = new TextView(this);
        addNewTabPill.setText("➕");
        addNewTabPill.setTextSize(10.5f);
        addNewTabPill.setTextColor(Color.WHITE);
        addNewTabPill.setTypeface(null, Typeface.BOLD);
        addNewTabPill.setGravity(Gravity.CENTER);
        addNewTabPill.setPadding((int)(10 * d), (int)(6.5f * d), (int)(10 * d), (int)(6.5f * d));
        GradientDrawable addPillBg = new GradientDrawable();
        addPillBg.setCornerRadius(14 * d);
        addPillBg.setColor(Color.argb(55, accentR, accentG, accentB));
        addPillBg.setStroke((int)(1 * d), Color.argb(145, accentR, accentG, accentB));
        addNewTabPill.setBackground(addPillBg);
        final LinearLayout.LayoutParams addPillLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (openLeft) {
            addPillLp.setMargins(0, 0, (int)(5 * d), 0);
        } else {
            addPillLp.setMargins((int)(5 * d), 0, 0, 0);
        }

        final Runnable rebuildTabStripViews = () -> {
            tabContainer.removeAllViews();
            tabLabelViews.clear();
            tabBgDrawables.clear();
            tabUnderlineBars.clear();
            JSONArray curTabs = tabsArrRef[0];
            int tStyle = drawerTabStyleRef[0];
            for (int i = 0; i < curTabs.length(); i++) {
                JSONObject tObj = curTabs.optJSONObject(i);
                String tName = tObj != null ? tObj.optString("name", "تبويب") : "تبويب";

                LinearLayout tabItem = new LinearLayout(this);
                tabItem.setOrientation(LinearLayout.VERTICAL);
                tabItem.setGravity(Gravity.CENTER);

                TextView tBtn = new TextView(this);
                tBtn.setText(tName);
                tBtn.setTextSize(10.5f);
                tBtn.setSingleLine(true);
                tBtn.setTypeface(null, Typeface.BOLD);
                tBtn.setGravity(Gravity.CENTER);
                tBtn.setPadding((int)(11*d), (int)(6.5f*d), (int)(11*d), (int)(6.5f*d));
                GradientDrawable tbBg = new GradientDrawable();
                tbBg.setCornerRadius(tStyle == 1 ? 10*d : 14*d);
                tBtn.setBackground(tbBg);
                tabItem.addView(tBtn, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

                View underlineBar = new View(this);
                GradientDrawable ulBg = new GradientDrawable();
                ulBg.setCornerRadius(2 * d);
                underlineBar.setBackground(ulBg);
                LinearLayout.LayoutParams ulLp = new LinearLayout.LayoutParams((int)(22 * d), (int)(3 * d));
                ulLp.setMargins(0, (int)(2.5f * d), 0, 0);
                underlineBar.setLayoutParams(ulLp);
                underlineBar.setVisibility(tStyle == 1 ? View.INVISIBLE : View.GONE);
                tabItem.addView(underlineBar);

                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (openLeft) {
                    tp.setMargins(0, 0, (int)(5*d), 0);
                } else {
                    tp.setMargins((int)(5*d), 0, 0, 0);
                }
                final int tabIdx = i;
                tabItem.setOnClickListener(v -> {
                    if (currentTab != tabIdx) {
                        currentTab = tabIdx;
                        if (searchBoxRef[0] != null && searchBoxRef[0].getText().length() > 0) searchBoxRef[0].setText("");
                        triggerHaptic(10);
                        if (refreshGridRef[0] != null) refreshGridRef[0].run();
                    }
                });
                tabItem.setOnLongClickListener(v -> {
                    triggerHaptic(26);
                    if (showTabQuickEditMenuRef[0] != null) showTabQuickEditMenuRef[0].accept(tabIdx);
                    return true;
                });

                tabContainer.addView(tabItem, tp);
                tabLabelViews.add(tBtn);
                tabBgDrawables.add(tbBg);
                tabUnderlineBars.add(underlineBar);
            }
            tabContainer.addView(addNewTabPill, addPillLp);
        };
        rebuildTabStripViews.run();

        android.widget.HorizontalScrollView hScroll = new android.widget.HorizontalScrollView(this);
        hScroll.setHorizontalScrollBarEnabled(false);
        hScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        if (Build.VERSION.SDK_INT >= 17) hScroll.setLayoutDirection(dirMode);
        hScroll.addView(tabContainer);
        card.addView(hScroll);

        final SwipeScrollView sidebarScroll = new SwipeScrollView(this, userBaseScrollH[0]);
        sidebarScroll.setVerticalScrollBarEnabled(false);
        sidebarScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sidebarScroll.setVerticalFadingEdgeEnabled(true);
        sidebarScroll.setFadingEdgeLength((int)(16 * d));

        final LinearLayout sidebarContent = new LinearLayout(this);
        sidebarContent.setOrientation(LinearLayout.VERTICAL);
        sidebarContent.setGravity(Gravity.CENTER_HORIZONTAL);
        sidebarContent.setPadding((int)(2 * d), (int)(2 * d), (int)(2 * d), (int)(6 * d));
        sidebarScroll.addView(sidebarContent, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
        ));

        final LinearLayout sidebarWrap = new LinearLayout(this);
        sidebarWrap.setOrientation(LinearLayout.VERTICAL);
        sidebarWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable sbRailBg = new GradientDrawable();
        sbRailBg.setColor(Color.argb(95, 15, 23, 42));
        sbRailBg.setCornerRadius(14 * d);
        sbRailBg.setStroke((int)(1 * d), Color.argb(55, 255, 255, 255));
        sidebarWrap.setBackground(sbRailBg);
        sidebarWrap.addView(sidebarScroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        folderSidebarContainerRef = sidebarContent;

        final SwipeScrollView scroll = new SwipeScrollView(this, userBaseScrollH[0]);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength((int)(22 * d));

        card.scrollViewRef = scroll;
        card.tabScrollRef = hScroll;

        final GridLayout grid = new GridLayout(this);
        grid.setColumnCount(spec.cols);
        if (Build.VERSION.SDK_INT >= 17) grid.setLayoutDirection(dirMode);

        // Bottom row: Search box (with Clear X button) + Corner Resize Handle
        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER_VERTICAL);
        if (Build.VERSION.SDK_INT >= 17) bottomBar.setLayoutDirection(dirMode);
        LinearLayout.LayoutParams bbParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bbParams.setMargins(0, (int)(6*d), 0, 0);

        android.widget.FrameLayout searchWrapper = new android.widget.FrameLayout(this);
        LinearLayout.LayoutParams swParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        searchWrapper.setLayoutParams(swParams);

        final EditText searchBox = new EditText(this);
        searchBoxRef[0] = searchBox;
        searchBox.setHint("🔍 بحث...");
        searchBox.setHintTextColor(Color.GRAY);
        searchBox.setTextColor(Color.WHITE);
        searchBox.setTextSize(11.5f);
        searchBox.setSingleLine(true);
        searchBox.setFocusable(true);
        searchBox.setFocusableInTouchMode(true);
        searchBox.setCursorVisible(true);
        if (Build.VERSION.SDK_INT >= 17) searchBox.setLayoutDirection(dirMode);
        int sidePadClear = (int)(32 * d);
        searchBox.setPadding(
                openLeft ? (int)(10*d) : sidePadClear,
                (int)(7*d),
                openLeft ? sidePadClear : (int)(10*d),
                (int)(7*d)
        );
        GradientDrawable sbBg = new GradientDrawable();
        sbBg.setColor(Color.argb(255, 30, 41, 59));
        sbBg.setCornerRadius(12 * d);
        sbBg.setStroke((int)(1 * d), Color.argb(95, accentR, accentG, accentB));
        searchBox.setBackground(sbBg);
        searchBox.setLayoutParams(new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));

        final TextView clearBtn = new TextView(this);
        clearBtn.setText("✕");
        clearBtn.setTextColor(Color.WHITE);
        clearBtn.setTextSize(12f);
        clearBtn.setTypeface(null, Typeface.BOLD);
        clearBtn.setGravity(Gravity.CENTER);
        clearBtn.setVisibility(View.GONE);
        GradientDrawable cbBg = new GradientDrawable();
        cbBg.setColor(Color.argb(210, 100, 116, 139));
        cbBg.setShape(GradientDrawable.OVAL);
        clearBtn.setBackground(cbBg);

        int cbSize = (int)(20 * d);
        android.widget.FrameLayout.LayoutParams cbParams = new android.widget.FrameLayout.LayoutParams(cbSize, cbSize);
        cbParams.gravity = (openLeft ? Gravity.RIGHT : Gravity.LEFT) | Gravity.CENTER_VERTICAL;
        cbParams.setMargins((int)(8*d), 0, (int)(8*d), 0);
        clearBtn.setLayoutParams(cbParams);

        searchWrapper.addView(searchBox);
        searchWrapper.addView(clearBtn);

        final Runnable animateCard3DTransition = () -> {
            card.animate().cancel();
            card.setPivotX(card.getWidth() / 2f);
            card.setPivotY(card.getHeight() / 2f);
            card.animate()
                    .translationY(0f)
                    .rotationX(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(270)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .start();
        };

        // Helper: computes exact non-scroll chrome height and docks card flush right above keyboard/anchor
        final Runnable applyFitAndDock = () -> {
            if (floatingPanelOverlay == null) return;
            String q = searchBox.getText().toString().trim().toLowerCase();
            String curType = getActiveTabType.get();
            boolean isWidgetTab = "widget".equals(curType);
            boolean isCustomTileTab = "contacts".equals(curType) || "snippets".equals(curType) || "toggles".equals(curType) || "bookmarks".equals(curType);
            boolean isListMode = isActiveTabListLayout.get();
            int matchedCount;
            if (isWidgetTab) {
                matchedCount = 4;
            } else if (isCustomTileTab) {
                int cnt = 0;
                for (DrawerTileItem ti : customTileList) {
                    if ("toggles".equals(curType) && !matchesTogglesFilter(ti, togglesFilter)) continue;
                    if (q.isEmpty() || matchesTileQuery(ti, q)) cnt++;
                }
                matchedCount = cnt;
            } else if (q.isEmpty()) {
                matchedCount = appList.size();
            } else {
                int cnt = 0;
                for (AppEntry a : appList) {
                    if (a.label.toLowerCase().contains(q)) cnt++;
                }
                matchedCount = cnt;
            }
            countBadge.setText(String.valueOf(matchedCount));

            int visH = lastKnownVisibleH[0] > 0 ? lastKnownVisibleH[0] : screenH;
            boolean imeActive = imeVisibleState[0] || ((screenH - visH) > (screenH * 0.14f));
            int topLimit = (int)(24 * d);
            int bottomLimit = imeActive ? (visH - (int)(4 * d)) : (screenH - (int)(16 * d));

            int chromeH = (card.getHeight() > 0 && scroll.getHeight() > 0)
                    ? Math.max((int)(96 * d), card.getHeight() - scroll.getHeight())
                    : (int)(124 * d);
            int maxAvailScrollH = Math.max((int)(72 * d), (bottomLimit - topLimit) - chromeH);

            int desiredScrollH;
            if (!q.isEmpty() && !isWidgetTab) {
                int effectiveCols = isListMode ? 1 : Math.max(1, spec.cols);
                int rows = matchedCount == 0 ? 1 : (int) Math.ceil((double) matchedCount / effectiveCols);
                int singleRowH = isListMode
                        ? (Math.max((int)(34 * d), spec.iconPx) + (int)(14 * d) + (2 * spec.cellMargin))
                        : (spec.iconPx + (int)(27 * d) + (2 * spec.cellMargin));
                int fitH = (rows * singleRowH) + (int)(8 * d);
                desiredScrollH = Math.max((int)(66 * d), Math.min(userBaseScrollH[0], fitH));
            } else {
                desiredScrollH = userBaseScrollH[0];
            }

            int finalScrollH = Math.min(desiredScrollH, maxAvailScrollH);
            if (scroll.fixedH != finalScrollH) {
                scroll.fixedH = finalScrollH;
                scroll.requestLayout();
            }
            if (sidebarScroll.fixedH != finalScrollH) {
                sidebarScroll.fixedH = finalScrollH;
                sidebarScroll.requestLayout();
            }

            int totalCardH = chromeH + finalScrollH;
            int targetTop = cardPos[1];

            if (imeActive) {
                targetTop = Math.max(topLimit, bottomLimit - totalCardH);
            } else {
                int anchorTop = baseAnchorTop[0] >= 0 ? baseAnchorTop[0] : cardPos[1];
                if (!q.isEmpty() && !isWidgetTab) {
                    int anchorBottom = Math.min(bottomLimit, anchorTop + chromeH + userBaseScrollH[0]);
                    targetTop = Math.max(topLimit, anchorBottom - totalCardH);
                } else {
                    targetTop = Math.max(topLimit, Math.min(bottomLimit - totalCardH, anchorTop));
                }
            }

            if (cardParams.width != spec.cardWidth) {
                cardParams.width = spec.cardWidth;
                card.setLayoutParams(cardParams);
            }
            if (cardPos[1] != targetTop) {
                final int oldTop = cardPos[1];
                cardPos[1] = targetTop;
                pushCardBoundsToLayout.run();
                if (imeActive || !q.isEmpty()) {
                    int deltaY = targetTop - oldTop;
                    card.setTranslationY(-deltaY);
                    card.setRotationX(deltaY < 0 ? 7.5f : -7.5f);
                    card.setScaleX(0.955f);
                    card.setScaleY(0.955f);
                    animateCard3DTransition.run();
                }
            }
        };

        clearBtn.setOnClickListener(v -> {
            searchBox.setText("");
            triggerHaptic(10);
            applyFitAndDock.run();
        });

        // Smooth 3D predictive lift on tap so panel rises gracefully before IME animation completes
        final Runnable preLiftForKeyboard = () -> {
            if (floatingPanelOverlay == null) return;
            WindowManager.LayoutParams lp = panelParamsRef[0];
            if (isPanelPinned && lp != null && (lp.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0) {
                lp.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                try { updateOverlayView(backdrop, lp); } catch (Exception ignored) {}
            }
            if (!imeVisibleState[0]) {
                int estKeyboardTop = (int)(screenH * 0.56f);
                int ch = card.getHeight() > 0 ? card.getHeight() : (int)(screenH * 0.48f);
                int topLimit = (int)(24 * d);
                int maxAvailH = Math.max((int)(150 * d), estKeyboardTop - topLimit);
                if (ch > maxAvailH) {
                    int nonScrollH = Math.max((int)(96 * d), ch - scroll.fixedH);
                    int shrunkScrollH = Math.max((int)(72 * d), maxAvailH - nonScrollH);
                    if (shrunkScrollH != scroll.fixedH) {
                        scroll.fixedH = shrunkScrollH;
                        scroll.requestLayout();
                        ch = nonScrollH + shrunkScrollH;
                    }
                }
                int newTop = Math.max(topLimit, Math.min(cardPos[1], estKeyboardTop - ch));
                int deltaY = newTop - cardPos[1];
                if (deltaY != 0) {
                    cardPos[1] = newTop;
                    pushCardBoundsToLayout.run();
                    card.setTranslationY(-deltaY);
                    card.setRotationX(7.5f);
                    card.setScaleX(0.955f);
                    card.setScaleY(0.955f);
                    animateCard3DTransition.run();
                }
            }
        };

        final TextView hideKbBottomBtn = buildHideKeyboardPill(d, searchBox);
        hideKbBottomBtn.setOnClickListener(v -> {
            triggerHaptic(12);
            searchFocusedLock[0] = false;
            imeVisibleState[0] = false;
            hideImeNow(searchBox);
            hideAllOverlayIme();
            applyFitAndDock.run();
        });
        LinearLayout.LayoutParams hkbParams = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, (int)(32 * d));
        if (openLeft) hkbParams.setMargins((int)(5 * d), 0, 0, 0);
        else hkbParams.setMargins(0, 0, (int)(5 * d), 0);

        searchBox.setOnTouchListener((v, ev) -> {
            searchFocusedLock[0] = true;
            overlayImeActive = true;
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
                if (!isPanelPinned && panelImeEnabler != null) panelImeEnabler.run();
                preLiftForKeyboard.run();
            } else if (ev.getActionMasked() == MotionEvent.ACTION_UP) {
                preLiftForKeyboard.run();
                searchBox.requestFocus();
                searchBox.setCursorVisible(true);
                if (imm != null) {
                    searchBox.post(() -> imm.showSoftInput(searchBox, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT));
                }
            }
            return false;
        });
        searchBox.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                searchFocusedLock[0] = true;
                overlayImeActive = true;
                searchBox.setCursorVisible(true);
                preLiftForKeyboard.run();
            }
        });

        // Free resize handle (drag to resize width & height freely; resets on next open)
        TextView resizeHandle = new TextView(this);
        resizeHandle.setText(openLeft ? "⤡" : "⤢");
        resizeHandle.setTextColor(Color.rgb(148, 163, 184));
        resizeHandle.setTextSize(15f);
        resizeHandle.setGravity(Gravity.CENTER);
        GradientDrawable rhBg = new GradientDrawable();
        rhBg.setColor(Color.argb(180, 30, 41, 59));
        rhBg.setCornerRadius(10 * d);
        rhBg.setStroke((int)(1 * d), Color.argb(95, accentR, accentG, accentB));
        resizeHandle.setBackground(rhBg);
        LinearLayout.LayoutParams rhParams = new LinearLayout.LayoutParams((int)(32 * d), (int)(32 * d));
        if (openLeft) {
            rhParams.setMargins((int)(6 * d), 0, 0, 0);
        } else {
            rhParams.setMargins(0, 0, (int)(6 * d), 0);
        }

        bottomBar.addView(searchWrapper);
        bottomBar.addView(hideKbBottomBtn, hkbParams);
        bottomBar.addView(resizeHandle, rhParams);

        Runnable refreshGrid = () -> {
            JSONObject cTabObj = tabsArrRef[0].optJSONObject(currentTab);
            if (cTabObj == null) cTabObj = new JSONObject();
            String tabType = cTabObj.optString("type", "all");
            String tabCat = cTabObj.optString("cat", "");
            boolean isListMode = "list".equals(cTabObj.optString("layout", "grid"));
            spec.setTabLayout(cTabObj.optInt("iconScale", 100), cTabObj.optInt("textScale", 100), cTabObj.optInt("cols", 0));
            int tabColor = getActiveTabColor.getAsInt();
            int tR = Color.red(tabColor), tG = Color.green(tabColor), tB = Color.blue(tabColor);
            activeTabBorderColorRef[0] = tabColor;

            // 1. Style all tabs according to drawerTabStyle (0 = Pills, 1 = Underline, 2 = Compact Icons) + subtle 15% own-color tint for inactive tabs
            for (int i = 0; i < tabLabelViews.size(); i++) {
                JSONObject itemObj = tabsArrRef[0].optJSONObject(i);
                String fullLabel = itemObj != null ? itemObj.optString("name", "تبويب") : "تبويب";
                int itemColor = safeParseColor(itemObj != null ? itemObj.optString("color", "#3b82f6") : "#3b82f6", accentColor);
                int iR = Color.red(itemColor), iG = Color.green(itemColor), iB = Color.blue(itemColor);
                boolean active = (i == currentTab);

                TextView tBtn = tabLabelViews.get(i);
                GradientDrawable tbBg = tabBgDrawables.get(i);
                View ulBar = tabUnderlineBars.get(i);

                if (drawerTabStyleRef[0] == 1) {
                    // Style 1: HyperOS Underline
                    tBtn.setText(fullLabel);
                    tBtn.setTextSize(10.5f);
                    tBtn.setPadding((int)(10*d), (int)(5*d), (int)(10*d), (int)(4*d));
                    tbBg.setColor(active ? Color.argb(38, iR, iG, iB) : Color.argb(18, iR, iG, iB));
                    tbBg.setStroke(0, Color.TRANSPARENT);
                    tBtn.setTextColor(active ? Color.WHITE : Color.rgb(215, 222, 232));
                    ulBar.setVisibility(active ? View.VISIBLE : View.INVISIBLE);
                    if (ulBar.getBackground() instanceof GradientDrawable) {
                        ((GradientDrawable) ulBar.getBackground()).setColor(Color.rgb(iR, iG, iB));
                    }
                } else if (drawerTabStyleRef[0] == 2) {
                    // Style 2: Compact Icons (emoji only when inactive, full name when active)
                    ulBar.setVisibility(View.GONE);
                    if (active) {
                        tBtn.setText(fullLabel);
                        tBtn.setTextSize(10.5f);
                        tBtn.setPadding((int)(11*d), (int)(6.5f*d), (int)(11*d), (int)(6.5f*d));
                        tbBg.setColor(Color.argb(225, iR, iG, iB));
                        tbBg.setStroke((int)(1f * d), Color.argb(255, Math.min(255, iR + 35), Math.min(255, iG + 35), Math.min(255, iB + 35)));
                        tBtn.setTextColor(Color.WHITE);
                    } else {
                        tBtn.setText(extractCompactTabLabel(fullLabel));
                        tBtn.setTextSize(10.5f);
                        tBtn.setPadding((int)(9*d), (int)(6.5f*d), (int)(9*d), (int)(6.5f*d));
                        tbBg.setColor(Color.argb(40, iR, iG, iB));
                        tbBg.setStroke((int)(1f * d), Color.argb(85, iR, iG, iB));
                        tBtn.setTextColor(Color.WHITE);
                    }
                } else {
                    // Style 0: Filled Pills + 15% own-color tint for inactive tabs
                    ulBar.setVisibility(View.GONE);
                    tBtn.setText(fullLabel);
                    tBtn.setTextSize(10.5f);
                    tBtn.setPadding((int)(11*d), (int)(6.5f*d), (int)(11*d), (int)(6.5f*d));
                    if (active) {
                        tbBg.setColor(Color.argb(225, iR, iG, iB));
                        tbBg.setStroke((int)(1f * d), Color.argb(255, Math.min(255, iR + 35), Math.min(255, iG + 35), Math.min(255, iB + 35)));
                        tBtn.setTextColor(Color.WHITE);
                    } else {
                        tbBg.setColor(Color.argb(38, iR, iG, iB));
                        tbBg.setStroke((int)(1f * d), Color.argb(80, iR, iG, iB));
                        tBtn.setTextColor(Color.rgb(226, 232, 240));
                    }
                }
            }

            // 2. Colorize full outer card border + header badges + search & resize handle with active tab color
            if (!hasCustomBgImage) {
                cardBg.setStroke((int)(1.9f * d), Color.argb(215, tR, tG, tB));
            }
            if (selfIconBg != null) {
                selfIconBg.setStroke((int)(1f * d), Color.argb(175, tR, tG, tB));
            }
            if (countBadge.getBackground() instanceof GradientDrawable) {
                ((GradientDrawable) countBadge.getBackground()).setColor(Color.argb(230, tR, tG, tB));
            }
            notifBtnBg.setColor(Color.argb(55, tR, tG, tB));
            notifBtnBg.setStroke((int)(1 * d), Color.argb(145, tR, tG, tB));
            if (searchBox.getBackground() instanceof GradientDrawable) {
                ((GradientDrawable) searchBox.getBackground()).setStroke((int)(1 * d), Color.argb(115, tR, tG, tB));
            }
            if (resizeHandle.getBackground() instanceof GradientDrawable) {
                ((GradientDrawable) resizeHandle.getBackground()).setStroke((int)(1 * d), Color.argb(115, tR, tG, tB));
            }

            final View selTab = tabContainer.getChildAt(currentTab);
            hScroll.post(() -> {
                if (selTab == null) return;
                int maxScroll = Math.max(0, tabContainer.getWidth() - hScroll.getWidth());
                int targetX;
                if (currentTab == 0) {
                    targetX = openLeft ? 0 : maxScroll;
                    hScroll.scrollTo(targetX, 0);
                } else {
                    targetX = Math.max(0, Math.min(maxScroll, selTab.getLeft() - (hScroll.getWidth() - selTab.getWidth()) / 2));
                    hScroll.smoothScrollTo(targetX, 0);
                }
            });

            appList.clear();
            customTileList.clear();
            boolean isCustomTileType = "contacts".equals(tabType) || "snippets".equals(tabType) || "toggles".equals(tabType) || "bookmarks".equals(tabType);
            if ("widget".equals(tabType)) {
                // Widgets handled separately
            } else if ("contacts".equals(tabType)) {
                java.util.HashSet<String> savedKeys = new java.util.HashSet<>();
                JSONArray contactsArr = cTabObj.optJSONArray("contacts");
                if (contactsArr != null) {
                    for (int k = 0; k < contactsArr.length(); k++) {
                        JSONObject co = contactsArr.optJSONObject(k);
                        if (co == null) continue;
                        String cName = co.optString("name", "").trim();
                        String cPhone = co.optString("phone", "").trim();
                        if (cPhone.isEmpty()) continue;
                        if (cName.isEmpty()) cName = cPhone;
                        String dg = normalizeSearchDigits(cPhone);
                        savedKeys.add(dg.length() >= 7 ? dg.substring(dg.length() - 7) : cPhone);
                        int tileCol = pickDeterministicTileColor(cName + cPhone, tabColor);
                        customTileList.add(new DrawerTileItem("contacts", cName, cPhone, cPhone, extractInitials(cName), tileCol, k));
                    }
                }
                String activeCQuery = !drawerContactsQuery.trim().isEmpty() ? drawerContactsQuery.trim() : searchBox.getText().toString().trim();
                if (!activeCQuery.isEmpty()) {
                    customTileList.addAll(queryDeviceContactsByFilter(activeCQuery, tabColor, savedKeys));
                }
            } else if ("snippets".equals(tabType)) {
                captureClipOnOpen();
                JSONArray snipArr = cTabObj.optJSONArray("snippets");
                if (snipArr != null) {
                    for (int k = 0; k < snipArr.length(); k++) {
                        JSONObject so = snipArr.optJSONObject(k);
                        if (so == null) continue;
                        String sTitle = so.optString("title", "").trim();
                        String sText = so.optString("text", "").trim();
                        if (sText.isEmpty()) continue;
                        if (sTitle.isEmpty()) sTitle = sText.length() > 18 ? sText.substring(0, 18) + "…" : sText;
                        int tileCol = pickDeterministicTileColor(sTitle, tabColor);
                        customTileList.add(new DrawerTileItem("snippets", sTitle, sText, sText, "📝", tileCol, k));
                    }
                }
            } else if ("toggles".equals(tabType)) {
                JSONArray customTogglesArr = cTabObj.optJSONArray("toggles");
                java.util.HashSet<String> seenCodes = new java.util.HashSet<>();
                if (customTogglesArr != null && customTogglesArr.length() > 0) {
                    for (int k = 0; k < customTogglesArr.length(); k++) {
                        String code = customTogglesArr.optString(k, "");
                        DrawerTileItem ti = buildSingleToggleTile(code);
                        if (ti != null && seenCodes.add(code)) customTileList.add(ti);
                    }
                    for (String pri : V104_PRIORITY_TOGGLES) {
                        if (seenCodes.add(pri)) {
                            DrawerTileItem pTi = buildSingleToggleTile(pri);
                            if (pTi != null) customTileList.add(Math.min(4, customTileList.size()), pTi);
                        }
                    }
                }
                if (customTileList.isEmpty()) {
                    addToggleTiles(customTileList);
                }
            } else if ("bookmarks".equals(tabType)) {
                JSONArray bmArr = cTabObj.optJSONArray("bookmarks");
                if (bmArr != null) {
                    for (int k = 0; k < bmArr.length(); k++) {
                        JSONObject bo = bmArr.optJSONObject(k);
                        if (bo == null) continue;
                        String bName = bo.optString("name", "").trim();
                        String bUrl = bo.optString("url", "").trim();
                        String bEmoji = bo.optString("emoji", "🌐").trim();
                        if (bUrl.isEmpty()) continue;
                        if (bName.isEmpty()) bName = bUrl;
                        if (bEmoji.isEmpty()) bEmoji = "🌐";
                        int tileCol = pickDeterministicTileColor(bName + bUrl, tabColor);
                        customTileList.add(new DrawerTileItem("bookmarks", bName, bUrl, bUrl, bEmoji, tileCol, k));
                    }
                }
            } else if ("mixed".equals(tabType)) {
                // Mixed panel: tools + contacts + sites + texts as tiles, apps as normal icons
                JSONArray mxT = cTabObj.optJSONArray("toggles");
                if (mxT != null) {
                    List<DrawerTileItem> allT = allToggleTiles();
                    for (int k = 0; k < mxT.length(); k++) {
                        String tid = mxT.optString(k, "");
                        for (DrawerTileItem tt : allT) if (tt.value.equals(tid)) { customTileList.add(tt); break; }
                    }
                }
                JSONArray mxC = cTabObj.optJSONArray("contacts");
                if (mxC != null) for (int k = 0; k < mxC.length(); k++) {
                    JSONObject co = mxC.optJSONObject(k); if (co == null) continue;
                    String cName = co.optString("name", "").trim(), cPhone = co.optString("phone", "").trim();
                    if (cPhone.isEmpty()) continue; if (cName.isEmpty()) cName = cPhone;
                    customTileList.add(new DrawerTileItem("contacts", cName, cPhone, cPhone, extractInitials(cName), pickDeterministicTileColor(cName + cPhone, tabColor), k));
                }
                JSONArray mxB = cTabObj.optJSONArray("bookmarks");
                if (mxB != null) for (int k = 0; k < mxB.length(); k++) {
                    JSONObject bo = mxB.optJSONObject(k); if (bo == null) continue;
                    String bName = bo.optString("name", "").trim(), bUrl = bo.optString("url", "").trim(), bEmoji = bo.optString("emoji", "🌐").trim();
                    if (bUrl.isEmpty()) continue; if (bName.isEmpty()) bName = bUrl; if (bEmoji.isEmpty()) bEmoji = "🌐";
                    customTileList.add(new DrawerTileItem("bookmarks", bName, bUrl, bUrl, bEmoji, pickDeterministicTileColor(bName + bUrl, tabColor), k));
                }
                JSONArray mxS = cTabObj.optJSONArray("snippets");
                if (mxS != null) for (int k = 0; k < mxS.length(); k++) {
                    JSONObject so = mxS.optJSONObject(k); if (so == null) continue;
                    String sTitle = so.optString("title", "").trim(), sText = so.optString("text", "").trim();
                    if (sText.isEmpty()) continue;
                    if (sTitle.isEmpty()) sTitle = sText.length() > 18 ? sText.substring(0, 18) + "…" : sText;
                    customTileList.add(new DrawerTileItem("snippets", sTitle, sText, sText, "📝", pickDeterministicTileColor(sTitle, tabColor), k));
                }
                JSONArray mxA = cTabObj.optJSONArray("apps");
                if (mxA != null) for (int k = 0; k < mxA.length(); k++) {
                    Object entry = mxA.opt(k); String pkg = "", label = "";
                    if (entry instanceof JSONObject) { pkg = ((JSONObject) entry).optString("pkg", ""); label = ((JSONObject) entry).optString("name", ""); }
                    else if (entry instanceof String) pkg = (String) entry;
                    if (pkg.isEmpty()) continue;
                    Drawable icon = resolveAppIconForKey(pkg);
                    label = resolveAppLabelForKey(pkg, label);
                    appList.add(new AppEntry(label, pkg, icon));
                }
            } else if ("fav".equals(tabType)) {
                List<ShortcutItem> favs = loadFavoriteApps();
                for (ShortcutItem item : favs) {
                    Drawable icon = resolveAppIconForKey(item.value);
                    appList.add(new AppEntry(item.name, item.value, icon));
                }
            } else if ("custom".equals(tabType)) {
                JSONArray customArr = cTabObj.optJSONArray("apps");
                if (customArr != null) {
                    for (int k = 0; k < customArr.length(); k++) {
                        Object entry = customArr.opt(k);
                        String pkg = "";
                        String label = "";
                        if (entry instanceof JSONObject) {
                            pkg = ((JSONObject) entry).optString("pkg", "");
                            label = ((JSONObject) entry).optString("name", "");
                        } else if (entry instanceof String) {
                            pkg = (String) entry;
                        }
                        if (pkg.isEmpty()) continue;
                        Drawable icon = resolveAppIconForKey(pkg);
                        label = resolveAppLabelForKey(pkg, label);
                        appList.add(new AppEntry(label, pkg, icon));
                    }
                }
            } else {
                List<AppEntry> sourceApps = cachedAllApps;
                if (sourceApps == null || sourceApps.isEmpty()) {
                    sourceApps = queryInstalledAppsNow();
                }
                for (AppEntry app : sourceApps) {
                    if ("all".equals(tabType)) {
                        appList.add(app);
                        continue;
                    }
                    try {
                        android.content.pm.ApplicationInfo info = pm.getApplicationInfo(parsePkgBase(app.pkg), 0);
                        boolean match = false;
                        boolean isGame = (info.category == android.content.pm.ApplicationInfo.CATEGORY_GAME || (info.flags & android.content.pm.ApplicationInfo.FLAG_IS_GAME) != 0);
                        boolean isSocial = (info.category == android.content.pm.ApplicationInfo.CATEGORY_SOCIAL);
                        boolean isMedia = (info.category == android.content.pm.ApplicationInfo.CATEGORY_AUDIO || info.category == android.content.pm.ApplicationInfo.CATEGORY_VIDEO);
                        boolean isTool = (info.category == android.content.pm.ApplicationInfo.CATEGORY_PRODUCTIVITY || info.category == android.content.pm.ApplicationInfo.CATEGORY_MAPS);

                        if ("tool".equals(tabCat) && isTool) match = true;
                        else if ("game".equals(tabCat) && isGame) match = true;
                        else if ("social".equals(tabCat) && isSocial) match = true;
                        else if ("media".equals(tabCat) && isMedia) match = true;
                        else if ("other".equals(tabCat) && !isGame && !isSocial && !isMedia && !isTool) match = true;

                        if (match) appList.add(app);
                    } catch (Exception ignored) {}
                }
                if ("all".equals(tabType)) {
                    java.util.HashSet<String> allSeen = new java.util.HashSet<>(appList.size() + 32);
                    for (AppEntry ae : appList) {
                        if (ae != null && ae.pkg != null) allSeen.add(ae.pkg);
                    }
                    // 1) Ensure every Favorite app appears in "All"
                    try {
                        for (ShortcutItem favItem : loadFavoriteApps()) {
                            if (favItem == null || favItem.value == null || favItem.value.isEmpty()) continue;
                            if (allSeen.add(favItem.value)) {
                                String lbl = resolveAppLabelForKey(favItem.value, favItem.name);
                                Drawable ic = resolveAppIconForKey(favItem.value);
                                appList.add(new AppEntry(lbl, favItem.value, ic));
                            }
                        }
                    } catch (Throwable ignored) {}
                    // 2) Ensure apps inside any other tab/panel or folder appear in "All"
                    try {
                        JSONArray allTabsArr = masterTabsArrRef[0];
                        if (allTabsArr != null) {
                            for (int ti = 0; ti < allTabsArr.length(); ti++) {
                                JSONObject tObj = allTabsArr.optJSONObject(ti);
                                if (tObj == null) continue;
                                JSONArray tApps = tObj.optJSONArray("apps");
                                if (tApps != null) {
                                    for (int ai = 0; ai < tApps.length(); ai++) {
                                        Object entry = tApps.opt(ai);
                                        String pkg = "", lbl = "";
                                        if (entry instanceof JSONObject) {
                                            pkg = ((JSONObject) entry).optString("pkg", "");
                                            lbl = ((JSONObject) entry).optString("name", "");
                                        } else if (entry instanceof String) {
                                            pkg = (String) entry;
                                        }
                                        if (pkg.isEmpty() || !allSeen.add(pkg)) continue;
                                        if (parsePkgBase(pkg).equals(getPackageName())) continue;
                                        appList.add(new AppEntry(resolveAppLabelForKey(pkg, lbl), pkg, resolveAppIconForKey(pkg)));
                                    }
                                }
                                JSONArray tFolders = tObj.optJSONArray("folders");
                                if (tFolders != null) {
                                    for (int fi = 0; fi < tFolders.length(); fi++) {
                                        JSONObject fo = tFolders.optJSONObject(fi);
                                        JSONArray fApps = fo != null ? fo.optJSONArray("apps") : null;
                                        if (fApps == null) continue;
                                        for (int fai = 0; fai < fApps.length(); fai++) {
                                            JSONObject fao = fApps.optJSONObject(fai);
                                            String pkg = fao != null ? fao.optString("pkg", "") : "";
                                            String lbl = fao != null ? fao.optString("name", "") : "";
                                            if (pkg.isEmpty() || !allSeen.add(pkg)) continue;
                                            if (parsePkgBase(pkg).equals(getPackageName())) continue;
                                            appList.add(new AppEntry(resolveAppLabelForKey(pkg, lbl), pkg, resolveAppIconForKey(pkg)));
                                        }
                                    }
                                }
                            }
                        }
                    } catch (Throwable ignored) {}
                    // 3) Ensure recently opened apps appear in "All" even if opened outside the panel
                    try {
                        for (String rPkg : GestureAccessibilityService.getRecentPackages(this)) {
                            if (rPkg == null || rPkg.isEmpty() || !allSeen.add(rPkg)) continue;
                            String recentBasePkg = parsePkgBase(rPkg);
                            if (recentBasePkg.equals(getPackageName())) continue;
                            try {
                                android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(recentBasePkg, 0);
                                if (ai == null) continue;
                                String lbl = resolveAppLabelForKey(rPkg, ai.loadLabel(pm).toString());
                                Drawable ic = resolveAppIconForKey(rPkg);
                                appList.add(new AppEntry(lbl, rPkg, ic));
                            } catch (Throwable ignored) {}
                        }
                    } catch (Throwable ignored) {}
                }
            }

            if (currentSort == 0) sortByMostRecent(appList);
            else if (currentSort == 1) Collections.sort(appList, (a1, a2) -> a1.label.compareToIgnoreCase(a2.label));
            else if (currentSort == 2 && !"fav".equals(tabType) && !"custom".equals(tabType)) Collections.sort(appList, (a1, a2) -> a1.label.compareToIgnoreCase(a2.label));

            curFolders.clear();
            folderMasterTabsRef = masterTabsArrRef[0];
            folderDrawerDirMode = dirMode;
            folderDrawerOpenLeft = openLeft;
            folderSwitchToTabRunnable = () -> {
                if (folderSwitchTargetMasterIdx >= 0) {
                    int mappedVis = visibleToMasterIdx.indexOf(folderSwitchTargetMasterIdx);
                    if (mappedVis >= 0) {
                        currentTab = mappedVis;
                        if (searchBox.getText().length() > 0) searchBox.setText("");
                        if (refreshGridRef[0] != null) refreshGridRef[0].run();
                    }
                }
            };
            folderSpec = spec;
            folderTabObj = cTabObj;
            folderRefresh = () -> { if (refreshGridRef[0] != null) refreshGridRef[0].run(); };
            folderPersist = () -> {
                try {
                    cfgHolderRef[0].put("drawerTabs", masterTabsArrRef[0]);
                    String u = cfgHolderRef[0].toString();
                    lastBuiltCfg = u;
                    getSharedPreferences("OneHandPrefs", MODE_PRIVATE).edit().putString("config", u).apply();
                } catch (Throwable ignored) {}
            };
            int hiddenShortcutsCount = 0;
            if ("all".equals(tabType)) {
                boolean metaDirty = false;
                java.util.HashMap<String, FolderItem> itemByKey = new java.util.HashMap<>();
                List<String> naturalKeys = new ArrayList<>();

                // 1) Collect all Folders in "all" tab
                JSONArray fArr = cTabObj.optJSONArray("folders");
                if (fArr != null) {
                    List<AppEntry> pool = cachedAllApps;
                    if (pool == null || pool.isEmpty()) pool = queryInstalledAppsNow();
                    for (int fi = 0; fi < fArr.length(); fi++) {
                        JSONObject fo = fArr.optJSONObject(fi); if (fo == null) continue;
                        String fid = fo.optString("id", "").trim();
                        if (fid.isEmpty()) {
                            fid = "f_auto_" + fi + "_" + Math.abs(fo.optString("name", "f").hashCode());
                            try { fo.put("id", fid); metaDirty = true; } catch (Throwable ignored) {}
                        }
                        FolderItem fItem = new FolderItem();
                        fItem.id = fid;
                        fItem.sidebarKey = "f:" + fid;
                        fItem.jsonIdx = fi;
                        fItem.masterTabIdx = -1;
                        fItem.name = fo.optString("name", "فولدر");
                        fItem.emoji = fo.optString("emoji", "").trim();
                        try { fItem.color = Color.parseColor(fo.optString("color", "#3b82f6")); } catch (Exception e) { fItem.color = tabColor; }
                        String rule = fo.optString("rule", "manual"), prefix = fo.optString("prefix", "");
                        String kindF = fo.optString("kind", "");
                        if (kindF.equals("contacts") || kindF.equals("snippets") || kindF.equals("bookmarks") || kindF.equals("toggles") || kindF.equals("widget")) {
                            fItem.kind = kindF;
                            if (fItem.emoji.isEmpty()) fItem.emoji = kindF.equals("contacts") ? "📞" : kindF.equals("widget") ? "🖼️" : kindF.equals("snippets") ? "📋" : kindF.equals("bookmarks") ? "🌐" : "⚡";
                            JSONArray its = fo.optJSONArray("items");
                            if (its != null) for (int k = 0; k < its.length(); k++) {
                                JSONObject io = its.optJSONObject(k); if (io == null) continue;
                                if (kindF.equals("contacts")) {
                                    String ph = io.optString("phone", "").trim(); if (ph.isEmpty()) continue;
                                    String nm = io.optString("name", "").trim(); if (nm.isEmpty()) nm = ph;
                                    fItem.tiles.add(new DrawerTileItem("contacts", nm, ph, ph, extractInitials(nm), pickDeterministicTileColor(nm + ph, fItem.color), k));
                                } else if (kindF.equals("bookmarks")) {
                                    String u = io.optString("url", "").trim(); if (u.isEmpty()) continue;
                                    String nm = io.optString("name", "").trim(); if (nm.isEmpty()) nm = u;
                                    String em = io.optString("emoji", "🌐").trim(); if (em.isEmpty()) em = "🌐";
                                    fItem.tiles.add(new DrawerTileItem("bookmarks", nm, u, u, em, pickDeterministicTileColor(nm + u, fItem.color), k));
                                } else if (kindF.equals("snippets")) {
                                    String tx = io.optString("text", "").trim(); if (tx.isEmpty()) continue;
                                    String ti2 = io.optString("title", "").trim();
                                    if (ti2.isEmpty()) ti2 = tx.length() > 18 ? tx.substring(0, 18) + "…" : tx;
                                    fItem.tiles.add(new DrawerTileItem("snippets", ti2, tx, tx, "📝", pickDeterministicTileColor(ti2, fItem.color), k));
                                }
                            }
                            if (kindF.equals("toggles")) addToggleTiles(fItem.tiles);
                            if (kindF.equals("widget")) {
                                JSONArray mt = masterTabsArrRef[0];
                                if (mt != null) for (int mi = 0; mi < mt.length(); mi++) {
                                    JSONObject mo = mt.optJSONObject(mi);
                                    if (mo != null && "widget".equals(mo.optString("type", ""))) { fItem.widgetMasterIdx = mi; break; }
                                }
                            }
                            itemByKey.put(fItem.sidebarKey, fItem);
                            naturalKeys.add(fItem.sidebarKey);
                            continue;
                        }
                        java.util.HashSet<String> seenF = new java.util.HashSet<>();
                        JSONArray fa = fo.optJSONArray("apps");
                        if (fa != null) for (int k = 0; k < fa.length(); k++) {
                            JSONObject ao = fa.optJSONObject(k); if (ao == null) continue;
                            String pkg = ao.optString("pkg", ""); if (pkg.isEmpty() || seenF.contains(pkg)) continue;
                            String lbl = resolveAppLabelForKey(pkg, ao.optString("name", ""));
                            Drawable ic = resolveAppIconForKey(pkg);
                            fItem.apps.add(new AppEntry(lbl, pkg, ic)); seenF.add(pkg);
                        }
                        if ("fav".equals(rule)) {
                            for (ShortcutItem sf : loadFavoriteApps()) {
                                if (seenF.contains(sf.value)) continue;
                                try {
                                    Drawable ic = resolveAppIconForKey(sf.value);
                                    fItem.apps.add(new AppEntry(sf.name, sf.value, ic)); seenF.add(sf.value);
                                } catch (Exception ignored) {}
                            }
                        } else if (!"manual".equals(rule) && pool != null) {
                            for (AppEntry a : pool) {
                                if (!seenF.contains(a.pkg) && folderRuleMatches(rule, prefix, a.pkg, pm)) { fItem.apps.add(a); seenF.add(a.pkg); }
                            }
                        }
                        if (currentSort == 1 || currentSort == 2) Collections.sort(fItem.apps, (a1, a2) -> a1.label.compareToIgnoreCase(a2.label));
                        else sortByMostRecent(fItem.apps);
                        if (!fItem.apps.isEmpty() || "manual".equals(rule)) {
                            itemByKey.put(fItem.sidebarKey, fItem);
                            naturalKeys.add(fItem.sidebarKey);
                        }
                    }
                }

                // 2) Collect all Panel Shortcuts (every panel except "all" itself, unless explicitly removed)
                java.util.HashSet<String> hiddenShortcuts = new java.util.HashSet<>();
                JSONArray hiddenArr = cTabObj.optJSONArray("hiddenTabShortcuts");
                if (hiddenArr != null) {
                    for (int hi = 0; hi < hiddenArr.length(); hi++) {
                        String hid = hiddenArr.optString(hi, "").trim();
                        if (!hid.isEmpty()) hiddenShortcuts.add(hid);
                    }
                }
                JSONArray mTabs = masterTabsArrRef[0];
                if (mTabs != null) {
                    for (int mi = 0; mi < mTabs.length(); mi++) {
                        JSONObject tObj = mTabs.optJSONObject(mi);
                        if (tObj == null) continue;
                        String tp = tObj.optString("type", "custom");
                        if ("all".equals(tp)) continue;
                        String tid = tObj.optString("id", "").trim();
                        if (tid.isEmpty()) {
                            tid = "t_auto_" + tp + "_" + Math.abs((tObj.optString("name", "") + "_" + mi).hashCode());
                            try { tObj.put("id", tid); metaDirty = true; } catch (Throwable ignored) {}
                        }
                        if (hiddenShortcuts.contains(tid)) {
                            hiddenShortcutsCount++;
                            continue;
                        }
                        FolderItem tabShortcut = new FolderItem();
                        tabShortcut.id = tid;
                        tabShortcut.sidebarKey = "t:" + tid;
                        tabShortcut.masterTabIdx = mi;
                        tabShortcut.jsonIdx = -1;
                        String rawName = tObj.optString("name", "لوحة");
                        tabShortcut.name = rawName;
                        tabShortcut.emoji = extractCompactTabLabel(rawName);
                        tabShortcut.color = safeParseColor(tObj.optString("color", "#3b82f6"), tabColor);
                        itemByKey.put(tabShortcut.sidebarKey, tabShortcut);
                        naturalKeys.add(tabShortcut.sidebarKey);
                    }
                }

                // 3) Apply & persist unified sidebarOrder (keeps user drag-and-drop order forever!)
                JSONArray ordArr = cTabObj.optJSONArray("sidebarOrder");
                List<String> finalOrder = new ArrayList<>();
                if (ordArr != null) {
                    for (int oi = 0; oi < ordArr.length(); oi++) {
                        String k = ordArr.optString(oi, "");
                        if (itemByKey.containsKey(k) && !finalOrder.contains(k)) {
                            finalOrder.add(k);
                        } else if (!k.isEmpty()) {
                            metaDirty = true;
                        }
                    }
                }
                for (String nk : naturalKeys) {
                    if (!finalOrder.contains(nk)) {
                        finalOrder.add(nk);
                        metaDirty = true;
                    }
                }
                for (String fk : finalOrder) {
                    FolderItem fiObj = itemByKey.get(fk);
                    if (fiObj != null) curFolders.add(fiObj);
                }
                if (metaDirty) {
                    try {
                        JSONArray savedOrd = new JSONArray();
                        for (String fk : finalOrder) savedOrd.put(fk);
                        cTabObj.put("sidebarOrder", savedOrd);
                        cfgHolderRef[0].put("drawerTabs", masterTabsArrRef[0]);
                        String u = cfgHolderRef[0].toString();
                        lastBuiltCfg = u;
                        prefs.edit().putString("config", u).apply();
                    } catch (Throwable ignored) {}
                }
            }

            boolean showDedicatedSidebar = "all".equals(tabType) && !isListMode && spec.cols >= 2;
            sidebarContent.removeAllViews();
            if (showDedicatedSidebar) {
                sidebarWrap.setVisibility(View.VISIBLE);
                int sbWidth = spec.cellW + (2 * spec.cellMargin) + (int)(4 * d);
                LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(sbWidth, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (openLeft) sbLp.setMargins(0, 0, (int)(4 * d), 0);
                else sbLp.setMargins((int)(4 * d), 0, 0, 0);
                sidebarWrap.setLayoutParams(sbLp);

                String qSide = searchBox.getText().toString().trim().toLowerCase();
                for (FolderItem fo : curFolders) {
                    if (qSide.isEmpty() || fo.name.toLowerCase().contains(qSide)) {
                        sidebarContent.addView(buildFolderCell(fo, d, spec, false));
                    }
                }

                // Quick "+ فولدر" button directly inside the sidebar column
                TextView addFolderSideBtn = new TextView(this);
                addFolderSideBtn.setText("➕ فولدر");
                addFolderSideBtn.setTextColor(Color.rgb(147, 197, 253));
                addFolderSideBtn.setTextSize(9f);
                addFolderSideBtn.setTypeface(null, Typeface.BOLD);
                addFolderSideBtn.setGravity(Gravity.CENTER);
                addFolderSideBtn.setPadding((int)(2 * d), (int)(6 * d), (int)(2 * d), (int)(6 * d));
                GradientDrawable afBg = new GradientDrawable();
                afBg.setColor(Color.argb(45, 59, 130, 246));
                afBg.setCornerRadius(10 * d);
                afBg.setStroke((int)(1 * d), Color.argb(120, 59, 130, 246));
                addFolderSideBtn.setBackground(afBg);
                LinearLayout.LayoutParams afLp = new LinearLayout.LayoutParams(spec.cellW, LinearLayout.LayoutParams.WRAP_CONTENT);
                afLp.setMargins(0, (int)(5 * d), 0, (int)(2 * d));
                addFolderSideBtn.setOnClickListener(v -> {
                    triggerHaptic(18);
                    showCreateFolderInSidebarDialog();
                });
                sidebarContent.addView(addFolderSideBtn, afLp);

                if (hiddenShortcutsCount > 0) {
                    TextView addScSideBtn = new TextView(this);
                    addScSideBtn.setText("➕ لوحة (" + hiddenShortcutsCount + ")");
                    addScSideBtn.setTextColor(Color.rgb(250, 204, 21));
                    addScSideBtn.setTextSize(8.5f);
                    addScSideBtn.setTypeface(null, Typeface.BOLD);
                    addScSideBtn.setGravity(Gravity.CENTER);
                    addScSideBtn.setPadding((int)(2 * d), (int)(5 * d), (int)(2 * d), (int)(5 * d));
                    GradientDrawable asBg = new GradientDrawable();
                    asBg.setColor(Color.argb(40, 250, 204, 21));
                    asBg.setCornerRadius(10 * d);
                    asBg.setStroke((int)(1 * d), Color.argb(115, 250, 204, 21));
                    addScSideBtn.setBackground(asBg);
                    LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(spec.cellW, LinearLayout.LayoutParams.WRAP_CONTENT);
                    asLp.setMargins(0, (int)(3 * d), 0, (int)(2 * d));
                    addScSideBtn.setOnClickListener(v -> {
                        triggerHaptic(18);
                        showRestoreShortcutDialog();
                    });
                    sidebarContent.addView(addScSideBtn, asLp);
                }
            } else {
                sidebarWrap.setVisibility(View.GONE);
            }

            searchWrapper.setVisibility("widget".equals(tabType) ? View.INVISIBLE : View.VISIBLE);
            sortBtn.setVisibility(("widget".equals(tabType) || "mixed".equals(tabType) || isCustomTileType) ? View.INVISIBLE : View.VISIBLE);

            // CRITICAL: Always removeAllViews() BEFORE setColumnCount() so GridLayout never crashes!
            gridRenderToken++;
            grid.removeAllViews();
            int effectiveGridCols = isListMode ? 1 : (showDedicatedSidebar ? Math.max(1, spec.cols - 1) : spec.cols);
            grid.setColumnCount(effectiveGridCols);
            if ("widget".equals(tabType)) {
                lastWidgetViewportH = userBaseScrollH[0]; renderWidgets(grid, d, spec, visibleToMasterIdx.get(currentTab), getActiveTabColor.getAsInt());
            } else if ("mixed".equals(tabType)) {
                String qMx = searchBox.getText().toString().trim().toLowerCase();
                int shown = 0;
                for (DrawerTileItem ti : customTileList) {
                    if (matchesTileQuery(ti, qMx)) {
                        grid.addView(isListMode ? buildCustomTileListRow(ti, d, spec, tabColor, openLeft) : buildCustomTileCell(ti, d, spec, tabColor));
                        shown++;
                    }
                }
                if (!appList.isEmpty()) {
                    renderAppsIntoGridChunked(grid, appList, searchBox.getText().toString(), d, spec, isListMode, tabColor, openLeft);
                    shown++;
                }
                if (shown == 0) {
                    TextView empty = new TextView(this);
                    empty.setText("اللوحة فاضية — أضف أي حاجة من إعدادات التطبيق ➕");
                    empty.setTextColor(Color.GRAY); empty.setTextSize(11.5f); empty.setGravity(Gravity.CENTER);
                    empty.setPadding((int)(12 * d), (int)(20 * d), (int)(12 * d), (int)(20 * d));
                    GridLayout.LayoutParams ep = new GridLayout.LayoutParams();
                    ep.width = spec.cardWidth - (2 * spec.cardPadH); ep.height = scroll.fixedH;
                    ep.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                    empty.setLayoutParams(ep); grid.addView(empty);
                }
            } else if (isCustomTileType) {
                if ("toggles".equals(tabType)) {
                    boolean miniOn = cfgHolderRef[0] != null && cfgHolderRef[0].optBoolean("pinnedQuickBar", false);
                    View slidersCard = buildQuickSlidersCard(d, tabColor, miniOn, () -> {
                        try {
                            JSONObject latestCfg = new JSONObject(prefs.getString("config", "{}"));
                            boolean nextMini = !latestCfg.optBoolean("pinnedQuickBar", false);
                            latestCfg.put("pinnedQuickBar", nextMini);
                            cfgHolderRef[0] = latestCfg;
                            String upd = latestCfg.toString();
                            lastBuiltCfg = upd;
                            prefs.edit().putString("config", upd).apply();
                            Toast.makeText(EdgeOverlayService.this, nextMini ? "📌 تم تثبيت أهم 4 أزرار أعلى كل القوائم" : "تم إلغاء تثبيت الشريط المصغّر", Toast.LENGTH_SHORT).show();
                            if (refreshGridRef[0] != null) refreshGridRef[0].run();
                        } catch (Throwable ignored) {}
                    });
                    GridLayout.LayoutParams slLp = new GridLayout.LayoutParams();
                    slLp.width = Math.max((int)(120 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
                    slLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
                    slLp.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                    slLp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, (int)(5 * d));
                    slidersCard.setLayoutParams(slLp);
                    grid.addView(slidersCard);

                    LinearLayout tFilterBar = new LinearLayout(this);
                    tFilterBar.setOrientation(LinearLayout.HORIZONTAL);
                    if (Build.VERSION.SDK_INT >= 17) tFilterBar.setLayoutDirection(dirMode);
                    String[] tfLabels = {"الكل", "مُفعّل الآن", "الشبكات", "النظام"};
                    LinearLayout.LayoutParams tflp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    tflp.setMargins((int)(2 * d), 0, (int)(2 * d), 0);
                    for (int tfi = 0; tfi < tfLabels.length; tfi++) {
                        final int fMode = tfi;
                        boolean isSel = (togglesFilter == fMode);
                        TextView chip = new TextView(this);
                        chip.setText(tfLabels[tfi]);
                        chip.setTextColor(isSel ? Color.WHITE : Color.rgb(203, 213, 225));
                        chip.setTextSize(10f);
                        chip.setTypeface(null, Typeface.BOLD);
                        chip.setGravity(Gravity.CENTER);
                        chip.setPadding((int)(4 * d), (int)(5 * d), (int)(4 * d), (int)(5 * d));
                        GradientDrawable cBg = new GradientDrawable();
                        cBg.setColor(isSel ? Color.argb(215, tR, tG, tB) : Color.argb(145, 30, 41, 59));
                        cBg.setCornerRadius(9 * d);
                        cBg.setStroke((int)(1 * d), isSel ? Color.WHITE : Color.argb(65, tR, tG, tB));
                        chip.setBackground(cBg);
                        chip.setOnClickListener(v -> {
                            if (togglesFilter != fMode) {
                                togglesFilter = fMode;
                                triggerHaptic(12);
                                if (refreshGridRef[0] != null) refreshGridRef[0].run();
                            }
                        });
                        tFilterBar.addView(chip, tflp);
                    }
                    GridLayout.LayoutParams fbLp = new GridLayout.LayoutParams();
                    fbLp.width = Math.max((int)(120 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
                    fbLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
                    fbLp.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                    fbLp.setMargins(spec.cellMargin, 0, spec.cellMargin, (int)(6 * d));
                    tFilterBar.setLayoutParams(fbLp);
                    grid.addView(tFilterBar);
                }
                if ("contacts".equals(tabType)) {
                    int fullRowW = Math.max((int)(120 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
                    if (!hasReadContactsPerm()) {
                        TextView permBtn = clipBtn("📇 تفعيل إذن جهات الاتصال للبحث في أرقام الهاتف", Color.rgb(245, 158, 11), d, v -> requestContactsPermViaMain());
                        GridLayout.LayoutParams pmLp = new GridLayout.LayoutParams();
                        pmLp.width = fullRowW;
                        pmLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
                        pmLp.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                        pmLp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, (int)(4 * d));
                        permBtn.setLayoutParams(pmLp);
                        grid.addView(permBtn);
                    }
                    LinearLayout cSearchBar = new LinearLayout(this);
                    cSearchBar.setOrientation(LinearLayout.HORIZONTAL);
                    cSearchBar.setGravity(Gravity.CENTER_VERTICAL);
                    final EditText cSearchIn = clipInput("🔎 ابحث بالاسم أو الرقم في جهات الاتصال…", false, false, d);
                    cSearchIn.setText(drawerContactsQuery);
                    cSearchIn.setSelection(cSearchIn.getText().length());
                    final LinearLayout contactsResHolder = new LinearLayout(this);
                    contactsResHolder.setOrientation(LinearLayout.VERTICAL);

                    final TextView cClear = new TextView(this);
                    cClear.setText("✖"); cClear.setTextColor(Color.rgb(248, 113, 113)); cClear.setTextSize(13.5f);
                    cClear.setPadding((int)(7 * d), (int)(5 * d), (int)(7 * d), (int)(5 * d));
                    cClear.setVisibility(drawerContactsQuery.isEmpty() ? View.GONE : View.VISIBLE);
                    cClear.setOnClickListener(v -> {
                        drawerContactsQuery = "";
                        cSearchIn.setText("");
                    });

                    final Runnable renderContactsSubGrid = () -> {
                        contactsResHolder.removeAllViews();
                        String cq = drawerContactsQuery.trim().isEmpty() ? searchBox.getText().toString().trim() : drawerContactsQuery.trim();
                        String cqLow = cq.toLowerCase();
                        List<DrawerTileItem> allC = new ArrayList<>();
                        java.util.HashSet<String> seenK = new java.util.HashSet<>();
                        JSONArray cArrNow = tabsArrRef[0].optJSONObject(currentTab) != null
                                ? tabsArrRef[0].optJSONObject(currentTab).optJSONArray("contacts") : null;
                        if (cArrNow != null) {
                            for (int k = 0; k < cArrNow.length(); k++) {
                                JSONObject co = cArrNow.optJSONObject(k); if (co == null) continue;
                                String nm = co.optString("name", "").trim(), ph = co.optString("phone", "").trim();
                                if (ph.isEmpty()) continue; if (nm.isEmpty()) nm = ph;
                                String dg = normalizeSearchDigits(ph);
                                seenK.add(dg.length() >= 7 ? dg.substring(dg.length() - 7) : ph);
                                DrawerTileItem item = new DrawerTileItem("contacts", nm, ph, ph, extractInitials(nm), pickDeterministicTileColor(nm + ph, tabColor), k);
                                if (cqLow.isEmpty() || matchesTileQuery(item, cqLow)) allC.add(item);
                            }
                        }
                        if (!cqLow.isEmpty()) {
                            allC.addAll(queryDeviceContactsByFilter(cq, tabColor, seenK));
                        }
                        countBadge.setText(String.valueOf(allC.size()));
                        if (allC.isEmpty()) {
                            TextView emp = new TextView(this);
                            emp.setText(!cqLow.isEmpty() ? "لا توجد جهات اتصال مطابقة للبحث" : "ابحث بالاسم أو الرقم أعلاه للاتصال بأي رقم في هاتفك\nأو أضف مفضلة من الإعدادات ➕");
                            emp.setTextColor(Color.GRAY); emp.setTextSize(11.5f); emp.setGravity(Gravity.CENTER);
                            emp.setPadding((int)(12 * d), (int)(20 * d), (int)(12 * d), (int)(20 * d));
                            contactsResHolder.addView(emp);
                        } else {
                            GridLayout subG = new GridLayout(this);
                            subG.setColumnCount(isListMode ? 1 : Math.max(1, spec.cols));
                            if (Build.VERSION.SDK_INT >= 17) subG.setLayoutDirection(dirMode);
                            for (DrawerTileItem ti : allC) {
                                subG.addView(isListMode
                                        ? buildCustomTileListRow(ti, d, spec, tabColor, openLeft)
                                        : buildCustomTileCell(ti, d, spec, tabColor));
                            }
                            contactsResHolder.addView(subG);
                        }
                    };

                    cSearchIn.addTextChangedListener(new TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence cs, int a, int b, int c) {}
                        @Override public void onTextChanged(CharSequence cs, int a, int b, int c) {}
                        @Override public void afterTextChanged(Editable ed) {
                            drawerContactsQuery = ed.toString();
                            cClear.setVisibility(drawerContactsQuery.trim().isEmpty() ? View.GONE : View.VISIBLE);
                            renderContactsSubGrid.run();
                        }
                    });

                    cSearchBar.addView(cSearchIn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    cSearchBar.addView(cClear);
                    LinearLayout.LayoutParams ckbLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    ckbLp.setMargins((int)(4 * d), 0, (int)(2 * d), 0);
                    cSearchBar.addView(buildHideKeyboardPill(d, cSearchIn), ckbLp);

                    GridLayout.LayoutParams csLp = new GridLayout.LayoutParams();
                    csLp.width = fullRowW;
                    csLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
                    csLp.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                    csLp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, (int)(6 * d));
                    cSearchBar.setLayoutParams(csLp);
                    grid.addView(cSearchBar);

                    GridLayout.LayoutParams crLp = new GridLayout.LayoutParams();
                    crLp.width = fullRowW;
                    crLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
                    crLp.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                    contactsResHolder.setLayoutParams(crLp);
                    renderContactsSubGrid.run();
                    grid.addView(contactsResHolder);
                    syncPinnedMiniBar.run();
                    applyFitAndDock.run();
                    prefs.edit().putInt("lastDrawerSort", currentSort).apply();
                    return;
                }
                String qTile = searchBox.getText().toString().trim().toLowerCase();
                List<DrawerTileItem> filteredTiles = new ArrayList<>();
                for (DrawerTileItem ti : customTileList) {
                    if ("toggles".equals(tabType) && !matchesTogglesFilter(ti, togglesFilter)) continue;
                    if (matchesTileQuery(ti, qTile)) {
                        filteredTiles.add(ti);
                    }
                }
                if ("snippets".equals(tabType)) {
                    final int mTabIdx = visibleToMasterIdx.get(currentTab);
                    TextView saveClipBtn = new TextView(this);
                    saveClipBtn.setText("➕ حفظ الحافظة الحالية في اللوحة");
                    saveClipBtn.setTextColor(Color.WHITE);
                    saveClipBtn.setTextSize(11f);
                    saveClipBtn.setTypeface(null, Typeface.BOLD);
                    saveClipBtn.setGravity(Gravity.CENTER);
                    saveClipBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
                    GradientDrawable scBg = new GradientDrawable();
                    scBg.setColor(Color.argb(65, tR, tG, tB));
                    scBg.setCornerRadius(12 * d);
                    scBg.setStroke((int)(1 * d), Color.argb(190, tR, tG, tB));
                    saveClipBtn.setBackground(scBg);
                    GridLayout.LayoutParams scLp = new GridLayout.LayoutParams();
                    scLp.width = Math.max((int)(120 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
                    scLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
                    scLp.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                    scLp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, (int)(6 * d));
                    saveClipBtn.setLayoutParams(scLp);
                    saveClipBtn.setOnClickListener(v -> {
                        triggerHaptic(18);
                        try {
                            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                            String clipStr = "";
                            if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null && cm.getPrimaryClip().getItemCount() > 0) {
                                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(EdgeOverlayService.this);
                                clipStr = cs != null ? cs.toString().trim() : "";
                            }
                            if (clipStr.isEmpty()) {
                                Toast.makeText(EdgeOverlayService.this, "الحافظة فارغة حالياً", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            JSONObject latestCfg = new JSONObject(prefs.getString("config", "{}"));
                            JSONArray dTabs = latestCfg.optJSONArray("drawerTabs");
                            if (dTabs != null && dTabs.optJSONObject(mTabIdx) != null) {
                                JSONObject tabObjSnippet = dTabs.optJSONObject(mTabIdx);
                                JSONArray sArr = tabObjSnippet.optJSONArray("snippets");
                                if (sArr == null) sArr = new JSONArray();
                                JSONObject newItem = new JSONObject();
                                String ttl = clipStr.length() > 22 ? clipStr.substring(0, 22) + "…" : clipStr;
                                newItem.put("title", ttl);
                                newItem.put("text", clipStr);
                                sArr.put(newItem);
                                tabObjSnippet.put("snippets", sArr);
                                String upd = latestCfg.toString();
                                lastBuiltCfg = upd;
                                prefs.edit().putString("config", upd).apply();
                                Toast.makeText(EdgeOverlayService.this, "✅ تم حفظ النص في اللوحة", Toast.LENGTH_SHORT).show();
                                if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                            }
                        } catch (Throwable ignored) {}
                    });
                    View clipPanel = buildClipPanel(d, tabColor);
                    GridLayout.LayoutParams cpLp = new GridLayout.LayoutParams();
                    cpLp.width = Math.max((int)(120 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * spec.cellMargin));
                    cpLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
                    cpLp.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                    cpLp.setMargins(spec.cellMargin, spec.cellMargin, spec.cellMargin, spec.cellMargin);
                    clipPanel.setLayoutParams(cpLp);
                    grid.addView(clipPanel);
                }

                if (filteredTiles.isEmpty() && !"snippets".equals(tabType)) {
                    TextView empty = new TextView(this);
                    String emptyMsg = "contacts".equals(tabType)
                            ? "اضغط ➕ من الإعدادات لإضافة جهات اتصال مفضلة\n(ضغطة = اتصال مباشر • مطوّل = واتساب)"
                            : ("bookmarks".equals(tabType)
                                    ? "اضغط ➕ من الإعدادات لإضافة مواقعك المفضلة"
                                    : "لا توجد عناصر مطابقة هنا");
                    empty.setText(emptyMsg);
                    empty.setTextColor(Color.GRAY);
                    empty.setTextSize(11.5f);
                    empty.setGravity(Gravity.CENTER);
                    empty.setPadding((int)(12 * d), (int)(20 * d), (int)(12 * d), (int)(20 * d));
                    GridLayout.LayoutParams ep = new GridLayout.LayoutParams();
                    ep.width = spec.cardWidth - (2 * spec.cardPadH);
                    ep.height = Math.max((int)(90 * d), scroll.fixedH - (int)(44 * d));
                    ep.columnSpec = GridLayout.spec(0, isListMode ? 1 : Math.max(1, spec.cols));
                    empty.setLayoutParams(ep);
                    grid.addView(empty);
                } else if (!filteredTiles.isEmpty()) {
                    for (DrawerTileItem ti : filteredTiles) {
                        grid.addView(isListMode
                                ? buildCustomTileListRow(ti, d, spec, tabColor, openLeft)
                                : buildCustomTileCell(ti, d, spec, tabColor));
                    }
                }
            } else if (appList.isEmpty() && curFolders.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText("custom".equals(tabType) ? "اضغط ➕ من الإعدادات لإضافة تطبيقات لهذه اللوحة" : "لا يوجد تطبيقات هنا");
                empty.setTextColor(Color.GRAY);
                empty.setTextSize(11.5f);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding((int)(12*d), (int)(20*d), (int)(12*d), (int)(20*d));
                GridLayout.LayoutParams ep = new GridLayout.LayoutParams();
                ep.width = spec.cardWidth - (2 * spec.cardPadH);
                ep.height = scroll.fixedH;
                empty.setLayoutParams(ep);
                grid.addView(empty);
            } else {
                renderAppsIntoGridChunked(grid, appList, searchBox.getText().toString(), d, spec, isListMode, tabColor, openLeft);
            }
            syncPinnedMiniBar.run();
            applyFitAndDock.run();

            prefs.edit().putInt("lastDrawerSort", currentSort).apply();
        };

        refreshGridRef[0] = refreshGrid;
        onDrawerFavoritesChanged = () -> {
            if (floatingPanelOverlay != null && "fav".equals(getActiveTabType.get())) {
                refreshGrid.run();
            }
        };
        onDrawerAppsChanged = () -> {
            if (floatingPanelOverlay != null) {
                try {
                    String latestStr = prefs.getString("config", "");
                    if (!latestStr.isEmpty()) {
                        JSONObject latestCfg = new JSONObject(latestStr);
                        cfgHolderRef[0] = latestCfg;
                        drawerTabStyleRef[0] = latestCfg.optInt("drawerTabStyle", 0);
                        JSONArray latestTabs = latestCfg.optJSONArray("drawerTabs");
                        if (latestTabs != null && latestTabs.length() > 0) {
                            masterTabsArrRef[0] = latestTabs;
                            syncVisibleTabsFromMaster.run();
                            if (currentTab < 0 || currentTab >= tabsCountRef[0]) {
                                currentTab = Math.max(0, tabsCountRef[0] - 1);
                            }
                            rebuildTabStripViews.run();
                        }
                    }
                } catch (Throwable ignored) {}
                refreshGrid.run();
            }
        };
        if (isFirstOpen) {
            bgExecutor.execute(() -> {
                List<AppEntry> latest = queryInstalledAppsNow();
                mainHandler.post(() -> {
                    if (floatingPanelOverlay != null && !"widget".equals(getActiveTabType.get()) && latest != null) {
                        refreshGrid.run();
                    }
                });
            });
        }

        toggleExpandRef[0] = () -> {
            if (floatingPanelOverlay == null) return;
            int prevCols = spec.cols;
            boolean isListMode = isActiveTabListLayout.get();
            if (!isDrawerExpanded[0]) {
                savedCompactW[0] = spec.cardWidth;
                savedCompactScrollH[0] = userBaseScrollH[0];
                isDrawerExpanded[0] = true;
                int targetW = (int)(screenW * 0.88f);
                int targetH = (int)(screenH * 0.58f);
                spec.applyCustomWidth(targetW);
                cardParams.width = spec.cardWidth;
                cardPos[0] = openLeft ? edgeMargin : Math.max(edgeMargin, screenW - spec.cardWidth - edgeMargin);
                userBaseScrollH[0] = targetH;
                scroll.fixedH = targetH;
            } else {
                isDrawerExpanded[0] = false;
                int restoreW = savedCompactW[0] > 0 ? savedCompactW[0] : (int)(screenW * 0.62f);
                int restoreH = savedCompactScrollH[0] > 0 ? savedCompactScrollH[0] : defaultScrollH;
                spec.applyCustomWidth(restoreW);
                cardParams.width = spec.cardWidth;
                cardPos[0] = openLeft ? edgeMargin : Math.max(edgeMargin, screenW - spec.cardWidth - edgeMargin);
                userBaseScrollH[0] = restoreH;
                scroll.fixedH = restoreH;
            }
            pushCardBoundsToLayout.run();
            scroll.requestLayout();
            if (!isListMode && spec.cols != prevCols) {
                refreshGrid.run();
            } else {
                syncGridCellSizes(grid, spec, isListMode);
                grid.requestLayout();
            }
            applyFitAndDock.run();
            pushCardBoundsToLayout.run();
            card.setScaleX(isDrawerExpanded[0] ? 0.94f : 1.04f);
            card.setScaleY(isDrawerExpanded[0] ? 0.94f : 1.04f);
            animateCard3DTransition.run();
        };

        // Global Horizontal Swipe Handler inside the panel (switches tabs cleanly)
        card.swipeListener = new SwipeableCardLayout.OnCardSwipeListener() {
            @Override
            public void onHorizontalSwipe(int dir) {
                int step = openLeft ? (dir < 0 ? 1 : -1) : (dir > 0 ? 1 : -1);
                int nt = (currentTab + step + tabsCountRef[0]) % tabsCountRef[0];
                currentTab = nt;
                if (searchBox.getText().length() > 0) searchBox.setText("");
                triggerHaptic(12);
                grid.setAlpha(0.35f);
                grid.setTranslationX(-dir * 26 * d);
                refreshGrid.run();
                grid.animate().alpha(1f).translationX(0f).setDuration(190).setInterpolator(new DecelerateInterpolator()).start();
            }
        };

        resizeHandle.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            int origW, origH, origLeft, origRight;
            int lastCols;
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                try {
                    boolean isListMode = isActiveTabListLayout.get();
                    switch (ev.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downRawX = ev.getRawX();
                            downRawY = ev.getRawY();
                            origW = card.getWidth() > 0 ? card.getWidth() : spec.cardWidth;
                            origH = scroll.fixedH;
                            origLeft = cardPos[0];
                            origRight = origLeft + origW;
                            lastCols = spec.cols;
                            triggerHaptic(12);
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            float dx = ev.getRawX() - downRawX;
                            float dy = ev.getRawY() - downRawY;
                            int deltaW = openLeft ? (int) dx : (int) -dx;
                            spec.applyCustomWidth(origW + deltaW);
                            cardParams.width = spec.cardWidth;
                            if (openLeft) {
                                cardPos[0] = Math.max(0, Math.min(screenW - spec.cardWidth, origLeft));
                            } else {
                                cardPos[0] = Math.max(0, Math.min(screenW - spec.cardWidth, origRight - spec.cardWidth));
                            }
                            int newH = Math.max((int)(110 * d), Math.min((int)(screenH * 0.72f), origH + (int) dy));
                            userBaseScrollH[0] = newH;
                            scroll.fixedH = newH;
                            pushCardBoundsToLayout.run();
                            scroll.requestLayout();
                            if (!isListMode && spec.cols != lastCols) {
                                lastCols = spec.cols;
                                refreshGrid.run();
                            } else {
                                syncGridCellSizes(grid, spec, isListMode);
                                grid.requestLayout();
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            isDrawerExpanded[0] = spec.cardWidth >= (int)(screenW * 0.78f);
                            syncGridCellSizes(grid, spec, isListMode);
                            grid.requestLayout();
                            card.requestLayout();
                            return true;
                    }
                } catch (Throwable ignored) {}
                return false;
            }
        });

        // In-Drawer Quick Edit Popup on Tab Long-Press (edit name, color, or Grid/List layout on the spot)
        final java.util.function.IntConsumer showTabQuickEditMenu = (visIdx) -> {
            removeTabQuickEditImmediate();
            if (windowManager == null || visIdx < 0 || visIdx >= tabsArrRef[0].length()) return;
            final JSONObject targetTabObj = tabsArrRef[0].optJSONObject(visIdx);
            if (targetTabObj == null) return;

            final WindowManager.LayoutParams lp = panelParamsRef[0];
            final boolean wasNotFocusable = lp != null && (lp.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0;
            if (wasNotFocusable) {
                lp.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                try { updateOverlayView(backdrop, lp); } catch (Exception ignored) {}
            }

            // The menu (drawer card) goes to the TOP half while the edit panel sits in the BOTTOM half.
            final int[] prevCardTop = {cardPos[1]};
            final int[] prevAnchorTop = {baseAnchorTop[0]};
            try {
                int chNow = card.getHeight() > 0 ? card.getHeight() : card.getMeasuredHeight();
                int topSafeQ = (int)(28 * d);
                int maxBottomQ = (int)(screenH * 0.46f);
                int newTopQ = Math.max(topSafeQ, Math.min(cardPos[1], maxBottomQ - chNow));
                if (newTopQ != cardPos[1]) { cardPos[1] = newTopQ; baseAnchorTop[0] = newTopQ; pushCardBoundsToLayout.run(); }
            } catch (Throwable ignored) {}
            final Runnable restoreCardPos = () -> {
                try {
                    if (cardPos[1] != prevCardTop[0]) { cardPos[1] = prevCardTop[0]; baseAnchorTop[0] = prevAnchorTop[0]; pushCardBoundsToLayout.run(); }
                } catch (Throwable ignored) {}
            };

            final Runnable restoreFocusIfNeeded = () -> {
                restoreCardPos.run();
                if (wasNotFocusable && isPanelPinned && panelParamsRef[0] != null) {
                    panelParamsRef[0].flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                    try { updateOverlayView(backdrop, panelParamsRef[0]); } catch (Exception ignored) {}
                }
            };

            final android.widget.FrameLayout editOverlay = new android.widget.FrameLayout(this);
            editOverlay.setBackgroundColor(Color.argb(125, 0, 0, 0));
            editOverlay.setOnClickListener(v -> {
                if (imm != null) imm.hideSoftInputFromWindow(editOverlay.getWindowToken(), 0);
                removeTabQuickEditImmediate();
                restoreFocusIfNeeded.run();
            });

            final LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding((int)(14 * d), (int)(12 * d), (int)(14 * d), (int)(12 * d));
            box.setElevation(26 * d);
            if (Build.VERSION.SDK_INT >= 17) box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

            final String[] selectedHex = {targetTabObj.optString("color", "#3b82f6")};
            final String[] selectedLayout = {targetTabObj.optString("layout", "grid")};
            int initC = safeParseColor(selectedHex[0], accentColor);

            final GradientDrawable boxBg = new GradientDrawable();
            boxBg.setColor(Color.argb(250, 15, 23, 42));
            boxBg.setCornerRadius(20 * d);
            boxBg.setStroke((int)(1.8f * d), Color.argb(230, Color.red(initC), Color.green(initC), Color.blue(initC)));
            box.setBackground(boxBg);
            box.setOnClickListener(v -> {});

            TextView heading = new TextView(this);
            heading.setText("✏️ تعديل سريع للوحة");
            heading.setTextColor(Color.WHITE);
            heading.setTextSize(13f);
            heading.setTypeface(null, Typeface.BOLD);
            heading.setPadding(0, 0, 0, (int)(8 * d));
            box.addView(heading);

            final EditText nameInput = new EditText(this);
            nameInput.setText(targetTabObj.optString("name", ""));
            nameInput.setTextColor(Color.WHITE);
            nameInput.setHintTextColor(Color.GRAY);
            nameInput.setHint("اسم اللوحة...");
            nameInput.setTextSize(12.5f);
            nameInput.setSingleLine(true);
            nameInput.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
            GradientDrawable niBg = new GradientDrawable();
            niBg.setColor(Color.argb(255, 30, 41, 59));
            niBg.setCornerRadius(11 * d);
            niBg.setStroke((int)(1 * d), Color.argb(90, 255, 255, 255));
            nameInput.setBackground(niBg);
            LinearLayout.LayoutParams niLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            niLp.setMargins(0, 0, 0, (int)(10 * d));
            box.addView(nameInput, niLp);

            // 8 Preset Color Swatches
            final String[] presetColors = {"#3b82f6", "#10b981", "#f59e0b", "#ef4444", "#8b5cf6", "#ec4899", "#06b6d4", "#64748b"};
            LinearLayout colorRow = new LinearLayout(this);
            colorRow.setOrientation(LinearLayout.HORIZONTAL);
            colorRow.setGravity(Gravity.CENTER);
            final List<GradientDrawable> swatchBgs = new ArrayList<>();
            int swSize = (int)(24 * d);
            for (int cIdx = 0; cIdx < presetColors.length; cIdx++) {
                final String cHex = presetColors[cIdx];
                final int cVal = Color.parseColor(cHex);
                View sw = new View(this);
                GradientDrawable sBg = new GradientDrawable();
                sBg.setShape(GradientDrawable.OVAL);
                sBg.setColor(cVal);
                boolean isSel = cHex.equalsIgnoreCase(selectedHex[0]);
                sBg.setStroke((int)((isSel ? 2.4f : 1f) * d), isSel ? Color.WHITE : Color.argb(60, 255, 255, 255));
                sw.setBackground(sBg);
                swatchBgs.add(sBg);

                LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(swSize, swSize);
                swLp.setMargins((int)(3 * d), 0, (int)(3 * d), 0);
                sw.setOnClickListener(v -> {
                    selectedHex[0] = cHex;
                    triggerHaptic(10);
                    boxBg.setStroke((int)(1.8f * d), Color.argb(230, Color.red(cVal), Color.green(cVal), Color.blue(cVal)));
                    for (int j = 0; j < swatchBgs.size(); j++) {
                        boolean match = presetColors[j].equalsIgnoreCase(cHex);
                        swatchBgs.get(j).setStroke((int)((match ? 2.4f : 1f) * d), match ? Color.WHITE : Color.argb(60, 255, 255, 255));
                    }
                });
                colorRow.addView(sw, swLp);
            }
            LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            crLp.setMargins(0, 0, 0, (int)(10 * d));
            box.addView(colorRow, crLp);

            final String targetType = targetTabObj.optString("type", "all");
            final int masterIdx = visibleToMasterIdx.get(visIdx);

            // Layout mode toggle (Grid vs List)
            final TextView layoutToggleBtn = new TextView(this);
            layoutToggleBtn.setText("list".equals(selectedLayout[0]) ? "☰ العرض: قائمة طولية (اضغط للتبديل)" : "⊞ العرض: شبكة أيقونات (اضغط للتبديل)");
            layoutToggleBtn.setTextColor(Color.rgb(226, 232, 240));
            layoutToggleBtn.setTextSize(11.5f);
            layoutToggleBtn.setTypeface(null, Typeface.BOLD);
            layoutToggleBtn.setGravity(Gravity.CENTER);
            layoutToggleBtn.setPadding((int)(8 * d), (int)(7 * d), (int)(8 * d), (int)(7 * d));
            GradientDrawable ltBg = new GradientDrawable();
            ltBg.setColor(Color.argb(145, 30, 41, 59));
            ltBg.setCornerRadius(10 * d);
            ltBg.setStroke((int)(1 * d), Color.argb(60, 255, 255, 255));
            layoutToggleBtn.setBackground(ltBg);
            layoutToggleBtn.setOnClickListener(v -> {
                selectedLayout[0] = "list".equals(selectedLayout[0]) ? "grid" : "list";
                layoutToggleBtn.setText("list".equals(selectedLayout[0]) ? "☰ العرض: قائمة طولية (اضغط للتبديل)" : "⊞ العرض: شبكة أيقونات (اضغط للتبديل)");
                triggerHaptic(10);
            });
            LinearLayout.LayoutParams ltLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ltLp.setMargins(0, 0, 0, (int)(8 * d));
            box.addView(layoutToggleBtn, ltLp);

            // Direct In-Drawer Quick Item Adder (for contacts, bookmarks, snippets, widgets)
            if ("contacts".equals(targetType) || "bookmarks".equals(targetType) || "snippets".equals(targetType)) {
                LinearLayout addItemBox = new LinearLayout(this);
                addItemBox.setOrientation(LinearLayout.VERTICAL);
                addItemBox.setPadding((int)(8 * d), (int)(8 * d), (int)(8 * d), (int)(8 * d));
                GradientDrawable aiBg = new GradientDrawable();
                aiBg.setColor(Color.argb(135, 30, 41, 59));
                aiBg.setCornerRadius(12 * d);
                aiBg.setStroke((int)(1 * d), Color.argb(95, 16, 185, 129));
                addItemBox.setBackground(aiBg);

                TextView aiTitle = new TextView(this);
                aiTitle.setText("contacts".equals(targetType) ? "📞 إضافة جهة اتصال للوحة:"
                        : ("bookmarks".equals(targetType) ? "🌐 إضافة موقع جديد للوحة:" : "📋 إضافة نص جاهز للوحة:"));
                aiTitle.setTextColor(Color.rgb(52, 211, 153));
                aiTitle.setTextSize(11f);
                aiTitle.setTypeface(null, Typeface.BOLD);
                aiTitle.setPadding(0, 0, 0, (int)(5 * d));
                addItemBox.addView(aiTitle);

                final EditText f1Input = new EditText(this);
                f1Input.setHint("contacts".equals(targetType) ? "الاسم..." : ("bookmarks".equals(targetType) ? "اسم الموقع..." : "عنوان مختصر..."));
                f1Input.setTextColor(Color.WHITE);
                f1Input.setHintTextColor(Color.GRAY);
                f1Input.setTextSize(11.5f);
                f1Input.setSingleLine(true);
                f1Input.setPadding((int)(8 * d), (int)(6 * d), (int)(8 * d), (int)(6 * d));
                GradientDrawable fBg1 = new GradientDrawable();
                fBg1.setColor(Color.argb(235, 15, 23, 42));
                fBg1.setCornerRadius(9 * d);
                f1Input.setBackground(fBg1);
                LinearLayout.LayoutParams f1Lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                f1Lp.setMargins(0, 0, 0, (int)(5 * d));
                addItemBox.addView(f1Input, f1Lp);

                LinearLayout f2Row = new LinearLayout(this);
                f2Row.setOrientation(LinearLayout.HORIZONTAL);
                f2Row.setGravity(Gravity.CENTER_VERTICAL);

                final EditText f2Input = new EditText(this);
                f2Input.setHint("contacts".equals(targetType) ? "01xxxxxxxxx" : ("bookmarks".equals(targetType) ? "https://..." : "النص للنسخ..."));
                if ("contacts".equals(targetType)) {
                    f2Input.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
                }
                f2Input.setTextColor(Color.WHITE);
                f2Input.setHintTextColor(Color.GRAY);
                f2Input.setTextSize(11.5f);
                f2Input.setSingleLine(true);
                f2Input.setPadding((int)(8 * d), (int)(6 * d), (int)(8 * d), (int)(6 * d));
                GradientDrawable fBg2 = new GradientDrawable();
                fBg2.setColor(Color.argb(235, 15, 23, 42));
                fBg2.setCornerRadius(9 * d);
                f2Input.setBackground(fBg2);
                LinearLayout.LayoutParams f2Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                f2Lp.setMargins(0, 0, (int)(5 * d), 0);
                f2Row.addView(f2Input, f2Lp);

                TextView quickAddItemBtn = new TextView(this);
                quickAddItemBtn.setText("➕ إضافة");
                quickAddItemBtn.setTextColor(Color.WHITE);
                quickAddItemBtn.setTextSize(11f);
                quickAddItemBtn.setTypeface(null, Typeface.BOLD);
                quickAddItemBtn.setGravity(Gravity.CENTER);
                quickAddItemBtn.setPadding((int)(10 * d), (int)(7 * d), (int)(10 * d), (int)(7 * d));
                GradientDrawable qaBg = new GradientDrawable();
                qaBg.setColor(Color.rgb(16, 185, 129));
                qaBg.setCornerRadius(9 * d);
                quickAddItemBtn.setBackground(qaBg);
                quickAddItemBtn.setOnClickListener(v -> {
                    String v1 = f1Input.getText().toString().trim();
                    String v2 = f2Input.getText().toString().trim();
                    if (v2.isEmpty()) {
                        Toast.makeText(EdgeOverlayService.this, "اكتب البيانات أولاً", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        if ("contacts".equals(targetType)) {
                            JSONArray arr = targetTabObj.optJSONArray("contacts");
                            if (arr == null) arr = new JSONArray();
                            JSONObject itemObj = new JSONObject();
                            itemObj.put("name", v1.isEmpty() ? v2 : v1);
                            itemObj.put("phone", v2);
                            arr.put(itemObj);
                            targetTabObj.put("contacts", arr);
                        } else if ("bookmarks".equals(targetType)) {
                            if (!v2.startsWith("http://") && !v2.startsWith("https://")) v2 = "https://" + v2;
                            JSONArray arr = targetTabObj.optJSONArray("bookmarks");
                            if (arr == null) arr = new JSONArray();
                            JSONObject itemObj = new JSONObject();
                            itemObj.put("name", v1.isEmpty() ? v2 : v1);
                            itemObj.put("url", v2);
                            itemObj.put("emoji", "🌐");
                            arr.put(itemObj);
                            targetTabObj.put("bookmarks", arr);
                        } else if ("snippets".equals(targetType)) {
                            JSONArray arr = targetTabObj.optJSONArray("snippets");
                            if (arr == null) arr = new JSONArray();
                            JSONObject itemObj = new JSONObject();
                            itemObj.put("title", v1.isEmpty() ? (v2.length() > 18 ? v2.substring(0, 18) + "…" : v2) : v1);
                            itemObj.put("text", v2);
                            arr.put(itemObj);
                            targetTabObj.put("snippets", arr);
                        }
                        masterTabsArrRef[0].put(masterIdx, targetTabObj);
                        cfgHolderRef[0].put("drawerTabs", masterTabsArrRef[0]);
                        String updatedJson = cfgHolderRef[0].toString();
                        lastBuiltCfg = updatedJson;
                        prefs.edit().putString("config", updatedJson).apply();
                        f1Input.setText("");
                        f2Input.setText("");
                        Toast.makeText(EdgeOverlayService.this, "✅ تمت الإضافة للوحة", Toast.LENGTH_SHORT).show();
                        currentTab = visIdx;
                        refreshGrid.run();
                        triggerHaptic(18);
                    } catch (Throwable ignored) {}
                });
                f2Row.addView(quickAddItemBtn);
                addItemBox.addView(f2Row);

                LinearLayout.LayoutParams aiLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                aiLp.setMargins(0, 0, 0, (int)(8 * d));
                box.addView(addItemBox, aiLp);
            } else if ("widget".equals(targetType)) {
                TextView addWBtn = new TextView(this);
                addWBtn.setText("🖼️ إضافة ودجت لهذه اللوحة");
                addWBtn.setTextColor(Color.WHITE);
                addWBtn.setTextSize(11.5f);
                addWBtn.setTypeface(null, Typeface.BOLD);
                addWBtn.setGravity(Gravity.CENTER);
                addWBtn.setPadding((int)(8 * d), (int)(7 * d), (int)(8 * d), (int)(7 * d));
                GradientDrawable awBg = new GradientDrawable();
                awBg.setColor(Color.argb(180, 6, 182, 212));
                awBg.setCornerRadius(10 * d);
                addWBtn.setBackground(awBg);
                addWBtn.setOnClickListener(v -> {
                    removeTabQuickEditImmediate();
                    restoreFocusIfNeeded.run();
                    showInOverlayWidgetPicker(masterIdx, safeParseColor(selectedHex[0], accentColor));
                });
                LinearLayout.LayoutParams awLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                awLp.setMargins(0, 0, 0, (int)(8 * d));
                box.addView(addWBtn, awLp);
            }

            // Tab management strip: Move Prev / Move Next / Hide / Delete
            LinearLayout manageRow = new LinearLayout(this);
            manageRow.setOrientation(LinearLayout.HORIZONTAL);
            manageRow.setGravity(Gravity.CENTER);

            TextView hideTabBtn = new TextView(this);
            hideTabBtn.setText("👁️ إخفاء");
            hideTabBtn.setTextColor(Color.rgb(251, 191, 36));
            hideTabBtn.setTextSize(11f);
            hideTabBtn.setTypeface(null, Typeface.BOLD);
            hideTabBtn.setGravity(Gravity.CENTER);
            hideTabBtn.setPadding((int)(6 * d), (int)(6 * d), (int)(6 * d), (int)(6 * d));
            GradientDrawable htBg = new GradientDrawable();
            htBg.setColor(Color.argb(45, 251, 191, 36));
            htBg.setCornerRadius(9 * d);
            hideTabBtn.setBackground(htBg);
            hideTabBtn.setOnClickListener(v -> {
                if (tabsArrRef[0].length() <= 1) {
                    Toast.makeText(EdgeOverlayService.this, "لازم تسيب لوحة واحدة ظاهرة", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    targetTabObj.put("hidden", true);
                    masterTabsArrRef[0].put(masterIdx, targetTabObj);
                    cfgHolderRef[0].put("drawerTabs", masterTabsArrRef[0]);
                    String updatedJson = cfgHolderRef[0].toString();
                    lastBuiltCfg = updatedJson;
                    prefs.edit().putString("config", updatedJson).apply();
                    removeTabQuickEditImmediate();
                    restoreFocusIfNeeded.run();
                    reopenDrawerOnTab(0);
                    triggerHaptic(16);
                } catch (Throwable ignored) {}
            });

            TextView delTabBtn = new TextView(this);
            delTabBtn.setText("🗑️ حذف");
            delTabBtn.setTextColor(Color.rgb(248, 113, 113));
            delTabBtn.setTextSize(11f);
            delTabBtn.setTypeface(null, Typeface.BOLD);
            delTabBtn.setGravity(Gravity.CENTER);
            delTabBtn.setPadding((int)(6 * d), (int)(6 * d), (int)(6 * d), (int)(6 * d));
            GradientDrawable dtBg = new GradientDrawable();
            dtBg.setColor(Color.argb(45, 239, 68, 68));
            dtBg.setCornerRadius(9 * d);
            delTabBtn.setBackground(dtBg);
            delTabBtn.setOnClickListener(v -> {
                if (masterTabsArrRef[0].length() <= 1) {
                    Toast.makeText(EdgeOverlayService.this, "لازم تسيب لوحة واحدة على الأقل", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    JSONArray nextMaster = new JSONArray();
                    for (int k = 0; k < masterTabsArrRef[0].length(); k++) {
                        if (k != masterIdx) nextMaster.put(masterTabsArrRef[0].opt(k));
                    }
                    cfgHolderRef[0].put("drawerTabs", nextMaster);
                    String updatedJson = cfgHolderRef[0].toString();
                    lastBuiltCfg = updatedJson;
                    prefs.edit().putString("config", updatedJson).apply();
                    removeTabQuickEditImmediate();
                    restoreFocusIfNeeded.run();
                    reopenDrawerOnTab(0);
                    triggerHaptic(20);
                } catch (Throwable ignored) {}
            });

            LinearLayout.LayoutParams m1Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            m1Lp.setMargins(0, 0, (int)(5 * d), 0);
            manageRow.addView(hideTabBtn, m1Lp);
            manageRow.addView(delTabBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            mrLp.setMargins(0, 0, 0, (int)(8 * d));
            box.addView(manageRow, mrLp);

            // Action Buttons (Save / Cancel)
            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);

            TextView saveTabBtn = new TextView(this);
            saveTabBtn.setText("حفظ ✓");
            saveTabBtn.setTextColor(Color.WHITE);
            saveTabBtn.setTextSize(12f);
            saveTabBtn.setTypeface(null, Typeface.BOLD);
            saveTabBtn.setGravity(Gravity.CENTER);
            saveTabBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
            GradientDrawable stBg = new GradientDrawable();
            stBg.setColor(Color.rgb(16, 185, 129));
            stBg.setCornerRadius(11 * d);
            saveTabBtn.setBackground(stBg);
            saveTabBtn.setOnClickListener(v -> {
                try {
                    String newName = nameInput.getText().toString().trim();
                    if (!newName.isEmpty()) {
                        targetTabObj.put("name", newName);
                    }
                    targetTabObj.put("color", selectedHex[0]);
                    targetTabObj.put("layout", selectedLayout[0]);

                    masterTabsArrRef[0].put(masterIdx, targetTabObj);
                    cfgHolderRef[0].put("drawerTabs", masterTabsArrRef[0]);
                    String updatedJson = cfgHolderRef[0].toString();
                    lastBuiltCfg = updatedJson;
                    prefs.edit().putString("config", updatedJson).apply();
                    Toast.makeText(EdgeOverlayService.this, "تم تحديث اللوحة ✓", Toast.LENGTH_SHORT).show();
                } catch (Exception ignored) {}
                if (imm != null) imm.hideSoftInputFromWindow(nameInput.getWindowToken(), 0);
                removeTabQuickEditImmediate();
                restoreFocusIfNeeded.run();
                currentTab = visIdx;
                refreshGrid.run();
                triggerHaptic(20);
            });

            TextView cancelTabBtn = new TextView(this);
            cancelTabBtn.setText("إلغاء");
            cancelTabBtn.setTextColor(Color.LTGRAY);
            cancelTabBtn.setTextSize(12f);
            cancelTabBtn.setTypeface(null, Typeface.BOLD);
            cancelTabBtn.setGravity(Gravity.CENTER);
            cancelTabBtn.setPadding((int)(10 * d), (int)(8 * d), (int)(10 * d), (int)(8 * d));
            GradientDrawable ctBg = new GradientDrawable();
            ctBg.setColor(Color.argb(140, 51, 65, 85));
            ctBg.setCornerRadius(11 * d);
            cancelTabBtn.setBackground(ctBg);
            cancelTabBtn.setOnClickListener(v -> {
                if (imm != null) imm.hideSoftInputFromWindow(nameInput.getWindowToken(), 0);
                removeTabQuickEditImmediate();
                restoreFocusIfNeeded.run();
            });

            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f);
            sLp.setMargins(0, 0, (int)(6 * d), 0);
            btnRow.addView(saveTabBtn, sLp);
            btnRow.addView(cancelTabBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            box.addView(btnRow);

            int boxW = Math.min((int)(285 * d), screenW - (int)(24 * d));
            final android.widget.ScrollView sv = new android.widget.ScrollView(this) {
                @Override protected void onMeasure(int wSpec, int hSpec) {
                    int avail = View.MeasureSpec.getSize(hSpec);
                    int cap = (int)(screenH * 0.52f);
                    if (avail > 0) cap = Math.min(cap, avail);
                    super.onMeasure(wSpec, View.MeasureSpec.makeMeasureSpec(cap, View.MeasureSpec.AT_MOST));
                }
            };
            sv.setVerticalScrollBarEnabled(false);
            sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            sv.addView(box, new android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
            android.widget.FrameLayout.LayoutParams bxLp = new android.widget.FrameLayout.LayoutParams(boxW, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            bxLp.bottomMargin = (int)(16 * d);
            editOverlay.setBackgroundColor(Color.argb(70, 0, 0, 0));
            editOverlay.addView(sv, bxLp);

            WindowManager.LayoutParams qeParams = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            qeParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;

            sv.setScaleX(0.9f);
            sv.setScaleY(0.9f);
            sv.setAlpha(0f);
            tabQuickEditOverlay = editOverlay;
            addOverlayView(tabQuickEditOverlay, qeParams);
            sv.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(160).setInterpolator(new android.view.animation.OvershootInterpolator(1.15f)).start();
        };

        showTabQuickEditMenuRef[0] = showTabQuickEditMenu;

        // In-Drawer "+ Add New Tab" Picker Dialog
        addNewTabPill.setOnClickListener(v -> {
            triggerHaptic(18);
            removeTabQuickEditImmediate();
            final android.widget.FrameLayout addOverlay = new android.widget.FrameLayout(this);
            addOverlay.setBackgroundColor(Color.argb(125, 0, 0, 0));
            addOverlay.setOnClickListener(ov -> removeTabQuickEditImmediate());

            LinearLayout addBox = new LinearLayout(this);
            addBox.setOrientation(LinearLayout.VERTICAL);
            addBox.setPadding((int)(14 * d), (int)(12 * d), (int)(14 * d), (int)(12 * d));
            addBox.setElevation(26 * d);
            if (Build.VERSION.SDK_INT >= 17) addBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            GradientDrawable abBg = new GradientDrawable();
            abBg.setColor(Color.argb(250, 15, 23, 42));
            abBg.setCornerRadius(20 * d);
            abBg.setStroke((int)(1.6f * d), Color.argb(220, accentR, accentG, accentB));
            addBox.setBackground(abBg);
            addBox.setOnClickListener(ov -> {});

            TextView aHead = new TextView(this);
            aHead.setText("➕ إضافة لوحة جديدة للقائمة");
            aHead.setTextColor(Color.WHITE);
            aHead.setTextSize(13f);
            aHead.setTypeface(null, Typeface.BOLD);
            aHead.setPadding(0, 0, 0, (int)(8 * d));
            addBox.addView(aHead);

            final String[][] templates = new String[][]{
                {"📞 جهات اتصال (اتصال مباشر)", "contacts", "#10b981", "grid"},
                {"⚡ أزرار النظام السريعة", "toggles", "#f59e0b", "grid"},
                {"📋 الحافظة والنصوص الجاهزة", "snippets", "#06b6d4", "list"},
                {"🌐 المواقع والروابط المفضلة", "bookmarks", "#8b5cf6", "grid"},
                {"📱 لوحة تطبيقات مخصصة", "custom", "#ec4899", "grid"},
                {"🖼️ لوحة ودجت", "widget", "#3b82f6", "grid"}
            };

            for (final String[] tpl : templates) {
                TextView rowBtn = new TextView(this);
                rowBtn.setText(tpl[0]);
                rowBtn.setTextColor(Color.WHITE);
                rowBtn.setTextSize(12f);
                rowBtn.setTypeface(null, Typeface.BOLD);
                rowBtn.setPadding((int)(10 * d), (int)(9 * d), (int)(10 * d), (int)(9 * d));
                int tc = safeParseColor(tpl[2], accentColor);
                GradientDrawable rbBg = new GradientDrawable();
                rbBg.setColor(Color.argb(42, Color.red(tc), Color.green(tc), Color.blue(tc)));
                rbBg.setCornerRadius(11 * d);
                rbBg.setStroke((int)(1 * d), Color.argb(120, Color.red(tc), Color.green(tc), Color.blue(tc)));
                rowBtn.setBackground(rbBg);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rLp.setMargins(0, 0, 0, (int)(6 * d));
                rowBtn.setOnClickListener(rv -> {
                    try {
                        JSONObject newTab = new JSONObject();
                        newTab.put("name", tpl[0]);
                        newTab.put("type", tpl[1]);
                        newTab.put("color", tpl[2]);
                        newTab.put("layout", tpl[3]);
                        newTab.put("hidden", false);
                        newTab.put("apps", new JSONArray());
                        newTab.put("contacts", new JSONArray());
                        newTab.put("snippets", new JSONArray());
                        newTab.put("bookmarks", new JSONArray());
                        int newMasterIdx = masterTabsArrRef[0].length();
                        masterTabsArrRef[0].put(newTab);
                        cfgHolderRef[0].put("drawerTabs", masterTabsArrRef[0]);
                        String updatedJson = cfgHolderRef[0].toString();
                        lastBuiltCfg = updatedJson;
                        prefs.edit().putString("config", updatedJson).apply();
                        removeTabQuickEditImmediate();
                        Toast.makeText(EdgeOverlayService.this, "✅ تمت إضافة اللوحة", Toast.LENGTH_SHORT).show();
                        reopenDrawerOnTab(newMasterIdx);
                        triggerHaptic(20);
                    } catch (Throwable ignored) {}
                });
                addBox.addView(rowBtn, rLp);
            }

            int boxW = Math.min((int)(255 * d), screenW - (int)(24 * d));
            addOverlay.addView(addBox, new android.widget.FrameLayout.LayoutParams(boxW, LinearLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            WindowManager.LayoutParams qeParams = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            tabQuickEditOverlay = addOverlay;
            addOverlayView(tabQuickEditOverlay, qeParams);
        });

        sortBtn.setOnClickListener(v -> {
            currentSort = (currentSort + 1) % 3;
            sortBtn.setText(sortNames[currentSort]);
            triggerHaptic(10);
            refreshGrid.run();
        });

        searchBox.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                clearBtn.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                JSONObject curObj = (tabsArrRef[0] != null && currentTab >= 0 && currentTab < tabsArrRef[0].length())
                        ? tabsArrRef[0].optJSONObject(currentTab) : null;
                String curType = curObj != null ? curObj.optString("type", "all") : "all";
                if ("contacts".equals(curType) || "snippets".equals(curType) || "toggles".equals(curType)
                        || "bookmarks".equals(curType) || "mixed".equals(curType) || "widget".equals(curType)) {
                    refreshGrid.run();
                    return;
                }
                boolean isListMode = isActiveTabListLayout.get();
                boolean hasSidebar = "all".equals(curType) && !isListMode && spec.cols >= 2;
                if (hasSidebar) {
                    String qSide = s.toString().trim().toLowerCase();
                    for (int si = 0; si < sidebarContent.getChildCount(); si++) {
                        View sc = sidebarContent.getChildAt(si);
                        if (sc.getTag() instanceof FolderItem) {
                            FolderItem fItem = (FolderItem) sc.getTag();
                            sc.setVisibility(qSide.isEmpty() || fItem.name.toLowerCase().contains(qSide) ? View.VISIBLE : View.GONE);
                        }
                    }
                }
                gridRenderToken++;
                grid.removeAllViews();
                grid.setColumnCount(isListMode ? 1 : (hasSidebar ? Math.max(1, spec.cols - 1) : spec.cols));
                renderAppsIntoGridChunked(grid, appList, s.toString(), d, spec, isListMode, getActiveTabColor.getAsInt(), openLeft);
                applyFitAndDock.run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        refreshGrid.run();
        scroll.addView(grid, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                openLeft ? Gravity.LEFT : Gravity.RIGHT
        ));

        // Thumb Fast Scrubber on the thumb-side edge of the list
        final android.widget.FrameLayout scrollContainer = new android.widget.FrameLayout(this);
        scrollContainer.addView(scroll, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
        ));

        final android.widget.FrameLayout scrubberTrack = new android.widget.FrameLayout(this);
        final int scrubberW = (int)(15 * d);
        final int thumbH = (int)(34 * d);
        android.widget.FrameLayout.LayoutParams stParams = new android.widget.FrameLayout.LayoutParams(
                scrubberW, android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                openLeft ? Gravity.LEFT : Gravity.RIGHT
        );
        scrubberTrack.setLayoutParams(stParams);

        final View scrubberThumb = new View(this);
        final GradientDrawable thumbBg = new GradientDrawable();
        thumbBg.setColor(Color.argb(175, accentR, accentG, accentB));
        thumbBg.setCornerRadius(4 * d);
        scrubberThumb.setBackground(thumbBg);
        final android.widget.FrameLayout.LayoutParams thumbLp = new android.widget.FrameLayout.LayoutParams(
                (int)(3.5f * d), thumbH,
                (openLeft ? Gravity.LEFT : Gravity.RIGHT) | Gravity.TOP
        );
        if (openLeft) thumbLp.leftMargin = (int)(1.5f * d);
        else thumbLp.rightMargin = (int)(1.5f * d);
        scrubberTrack.addView(scrubberThumb, thumbLp);
        card.scrubberTrackRef = scrubberTrack;

        final Runnable syncScrubberThumb = () -> {
            if ("widget".equals(getActiveTabType.get())) {
                scrubberTrack.setVisibility(View.GONE);
                return;
            }
            int tabColor = getActiveTabColor.getAsInt();
            thumbBg.setColor(Color.argb(175, Color.red(tabColor), Color.green(tabColor), Color.blue(tabColor)));
            int contentH = grid.getHeight();
            int viewH = scroll.getHeight();
            if (contentH <= viewH + (int)(12 * d) || viewH <= 0) {
                scrubberTrack.setVisibility(View.INVISIBLE);
                return;
            }
            scrubberTrack.setVisibility(View.VISIBLE);
            int maxScroll = Math.max(1, contentH - viewH);
            float ratio = Math.max(0f, Math.min(1f, (float) scroll.getScrollY() / maxScroll));
            int maxThumbTop = Math.max(0, viewH - thumbH);
            thumbLp.topMargin = Math.round(ratio * maxThumbTop);
            scrubberThumb.setLayoutParams(thumbLp);
        };
        scroll.getViewTreeObserver().addOnScrollChangedListener(syncScrubberThumb::run);
        grid.addOnLayoutChangeListener((v, l, t, r2, b2, ol, ot, or2, ob) -> syncScrubberThumb.run());

        scrubberTrack.setOnTouchListener(new View.OnTouchListener() {
            int lastTickBucket = -1;
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                int trackH = scrubberTrack.getHeight();
                if (trackH <= 0 || "widget".equals(getActiveTabType.get())) return false;
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        lastTickBucket = -1;
                        int tColor = getActiveTabColor.getAsInt();
                        scrubberThumb.animate().scaleX(1.7f).alpha(1f).setDuration(100).start();
                        thumbBg.setColor(Color.argb(245, Color.red(tColor), Color.green(tColor), Color.blue(tColor)));
                        // fall through
                    case MotionEvent.ACTION_MOVE:
                        float y = Math.max(0f, Math.min(trackH, ev.getY()));
                        float ratio = y / Math.max(1f, (float) trackH);
                        int maxScroll = Math.max(0, grid.getHeight() - scroll.getHeight());
                        scroll.scrollTo(0, Math.round(ratio * maxScroll));
                        int bucket = (int)(ratio * 8f);
                        if (bucket != lastTickBucket) {
                            lastTickBucket = bucket;
                            triggerHaptic(5);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        int tColorEnd = getActiveTabColor.getAsInt();
                        scrubberThumb.animate().scaleX(1f).alpha(0.85f).setDuration(150).start();
                        thumbBg.setColor(Color.argb(175, Color.red(tColorEnd), Color.green(tColorEnd), Color.blue(tColorEnd)));
                        return true;
                }
                return false;
            }
        });

        scrollContainer.addView(scrubberTrack);

        final LinearLayout contentSplitRow = new LinearLayout(this);
        contentSplitRow.setOrientation(LinearLayout.HORIZONTAL);
        contentSplitRow.setGravity(Gravity.TOP);
        if (Build.VERSION.SDK_INT >= 17) contentSplitRow.setLayoutDirection(dirMode);
        contentSplitRow.addView(sidebarWrap);
        contentSplitRow.addView(scrollContainer, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        card.addView(contentSplitRow, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        card.addView(bottomBar, bbParams);

        // Position card centered vertically at the finger's touch Y (half above, half below)
        final float targetFingerY = (lastEdgeTouchY >= 0f) ? lastEdgeTouchY : (screenH * 0.62f);
        card.measure(
                View.MeasureSpec.makeMeasureSpec(spec.cardWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST)
        );
        int measuredCardH = card.getMeasuredHeight();
        int topSafe = (int)((isLandscapeMode ? 24 : 28) * d);
        int bottomSafe = screenH - (int)((isLandscapeMode ? 16 : 18) * d);
        if (isLandscapeMode) {
            // الوضع الأفقي: ارتفاع قائمة التطبيقات = المساحة الفاضلة بعد باقي أجزاء الدرج
            card.measure(
                    View.MeasureSpec.makeMeasureSpec(spec.cardWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            );
            int chromeH = Math.max(0, card.getMeasuredHeight() - scroll.getMeasuredHeight());
            int fitScrollH = Math.max((int)(72 * d), Math.min(userBaseScrollH[0], bottomSafe - topSafe - chromeH));
            userBaseScrollH[0] = fitScrollH;
            scroll.fixedH = fitScrollH;
            sidebarScroll.fixedH = fitScrollH;
            scroll.requestLayout();
            sidebarScroll.requestLayout();
            card.measure(
                    View.MeasureSpec.makeMeasureSpec(spec.cardWidth, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(screenH, View.MeasureSpec.AT_MOST)
            );
            measuredCardH = card.getMeasuredHeight();
        }
        final int estCardH = measuredCardH;
        int centeredTop = Math.round(targetFingerY - (estCardH / 2f));
        cardPos[1] = isLandscapeMode ? topSafe
                : Math.max(topSafe, Math.min(Math.max(topSafe, bottomSafe - estCardH), centeredTop));
        baseAnchorTop[0] = cardPos[1];
        cardParams.leftMargin = isPanelPinned ? 0 : cardPos[0];
        cardParams.topMargin = isPanelPinned ? 0 : cardPos[1];
        card.setLayoutParams(cardParams);

        final Runnable adjustForVisibleHeight = new Runnable() {
            int lastAppliedVisibleH = -1;
            @Override
            public void run() {
                if (floatingPanelOverlay == null) return;
                Rect r = new Rect();
                backdrop.getWindowVisibleDisplayFrame(r);
                int visibleH = r.bottom - r.top;
                if (visibleH <= 0 || visibleH == lastAppliedVisibleH) return;
                lastAppliedVisibleH = visibleH;
                lastKnownVisibleH[0] = visibleH;

                int heightDiff = screenH - visibleH;
                boolean imeNow = heightDiff > (screenH * 0.14f);
                if (Build.VERSION.SDK_INT >= 30) {
                    try {
                        android.view.WindowInsets rw = backdrop.getRootWindowInsets();
                        if (rw != null && rw.isVisible(android.view.WindowInsets.Type.ime())) {
                            imeNow = true;
                            int imeBottom = rw.getInsets(android.view.WindowInsets.Type.ime()).bottom;
                            if (imeBottom > 0) {
                                lastKnownVisibleH[0] = Math.min(visibleH, screenH - imeBottom);
                            }
                        }
                    } catch (Throwable ignored) {}
                }

                if (imeNow) {
                    imeVisibleState[0] = true;
                    overlayImeActive = true;
                    applyFitAndDock.run();
                } else if (imeVisibleState[0]) {
                    imeVisibleState[0] = false;
                    overlayImeActive = false;
                    searchFocusedLock[0] = false;
                    lastKnownVisibleH[0] = screenH;
                    applyFitAndDock.run();
                    if (panelImeDisabler != null) panelImeDisabler.run();
                }
            }
        };

        if (Build.VERSION.SDK_INT >= 30) {
            backdrop.setOnApplyWindowInsetsListener((v, insets) -> {
                backdrop.post(adjustForVisibleHeight);
                return v.onApplyWindowInsets(insets);
            });
        }
        backdrop.getViewTreeObserver().addOnGlobalLayoutListener(adjustForVisibleHeight::run);

        backdrop.addView(card);
        setTransientHardwareLayer(card, true);

        if (isFirstOpen) {
            card.setAlpha(0f);
            card.setScaleX(0.80f);
            card.setScaleY(0.80f);
            card.setRotationX(-12f);
            card.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .rotationX(0f)
                    .setDuration(320)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.35f))
                    .withEndAction(() -> setTransientHardwareLayer(card, false))
                    .start();
        } else {
            card.setCameraDistance(12500 * d);
            card.setPivotX(openLeft ? 0f : spec.cardWidth);
            card.setPivotY(estCardH * 0.5f);
            card.setAlpha(0f);
            card.setScaleX(0.40f);
            card.setScaleY(0.40f);
            card.setTranslationX(openLeft ? (-45f * d) : (45f * d));
            card.setRotationY(openLeft ? -55f : 55f);
            card.setRotationX(-10f);
            card.setRotation(openLeft ? -8f : 8f);
            card.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationX(0f)
                    .rotationY(0f)
                    .rotationX(0f)
                    .rotation(0f)
                    .setDuration(360)
                    .setInterpolator(new android.view.animation.OvershootInterpolator(1.25f))
                    .withEndAction(() -> setTransientHardwareLayer(card, false))
                    .start();
        }

        // FLAG_ALT_FOCUSABLE_IM: the drawer is focusable (Back key works) but is NOT an input-method target,
        // so a keyboard that is already open in the app underneath is left alone (no hide/resize/relayout storm = no lag).
        // It is switched off the moment you touch a text field inside the drawer (see panelImeEnabler).
        int focusFlag = isPanelPinned
                ? (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                : (WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        WindowManager.LayoutParams panelParams = new WindowManager.LayoutParams(
                isPanelPinned ? spec.cardWidth : WindowManager.LayoutParams.MATCH_PARENT,
                isPanelPinned ? WindowManager.LayoutParams.WRAP_CONTENT : WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                focusFlag,
                PixelFormat.TRANSLUCENT
        );
        panelParams.gravity = Gravity.TOP | Gravity.LEFT;
        if (isPanelPinned) {
            panelParams.x = cardPos[0];
            panelParams.y = cardPos[1];
        }

        panelParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
        applyHighRefreshToParams(panelParams, true);
        panelParamsRef[0] = panelParams;
        if (keepScreenOnActive) panelParams.flags |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
        panelImeEnabler = () -> {
            try {
                WindowManager.LayoutParams lp = panelParamsRef[0];
                if (lp == null || floatingPanelOverlay != backdrop) return;
                overlayImeActive = true;
                int want = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN;
                if (keepScreenOnActive) want |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                if (lp.flags == want && (lp.softInputMode & 0xF0) == WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) return;
                lp.flags = want;
                lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
                updateOverlayView(backdrop, lp);
            } catch (Throwable ignored) {}
        };
        panelImeDisabler = () -> {
            try {
                WindowManager.LayoutParams lp = panelParamsRef[0];
                if (lp == null || floatingPanelOverlay != backdrop) return;
                overlayImeActive = false;
                int want = isPanelPinned
                        ? (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
                        : (WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
                if (keepScreenOnActive) want |= WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON;
                lp.flags = want;
                lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING | WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED;
                updateOverlayView(backdrop, lp);
            } catch (Throwable ignored) {}
        };
        floatingPanelOverlay = backdrop;
        addOverlayView(floatingPanelOverlay, panelParams);
        // الوضع الأفقي: الحساب على مقاس النافذة الفعلي مش على مقاس الشاشة المقروء
        final Runnable fitLandscape = () -> {
            try {
                if (floatingPanelOverlay != backdrop || isPanelPinned) return;
                int w = backdrop.getWidth(), h = backdrop.getHeight();
                if (w <= h) return;
                card.measure(
                        View.MeasureSpec.makeMeasureSpec(spec.cardWidth, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                int top = (int)(24 * d);
                int chromeH = Math.max(0, card.getMeasuredHeight() - scroll.getMeasuredHeight());
                int fit = Math.max((int)(72 * d), Math.min(scroll.fixedH, h - top - (int)(16 * d) - chromeH));
                userBaseScrollH[0] = fit;
                scroll.fixedH = fit;
                sidebarScroll.fixedH = fit;
                scroll.requestLayout();
                sidebarScroll.requestLayout();
                int left = openLeft ? edgeMargin : Math.max(0, w - spec.cardWidth - edgeMargin);
                cardPos[0] = left;
                cardPos[1] = top;
                baseAnchorTop[0] = top;
                cardParams.leftMargin = left;
                cardParams.topMargin = top;
                card.setLayoutParams(cardParams);
            } catch (Throwable t) { dlog("fit error " + t); }
        };
        mainHandler.postDelayed(fitLandscape, 60);
        mainHandler.postDelayed(fitLandscape, 450);

        // [تشخيص مؤقت] تسجيل حالة الدرج + زرار نسخ التقرير
        dlog("openDrawer g=" + touchGravity + " screen=" + screenW + "x" + screenH + " landscape=" + isLandscapeMode
                + " pinned=" + isPanelPinned + " fingerY=" + lastEdgeTouchY);
        for (final int at : new int[]{100, 1200}) {
            mainHandler.postDelayed(() -> {
                try {
                    if (floatingPanelOverlay != backdrop) { dlog("t" + at + " drawer closed/replaced"); return; }
                    dlog("t" + at + " window=" + backdrop.getWidth() + "x" + backdrop.getHeight()
                            + " attached=" + backdrop.isAttachedToWindow()
                            + " card=" + card.getLeft() + "," + card.getTop() + " " + card.getWidth() + "x" + card.getHeight()
                            + " alpha=" + card.getAlpha() + " shown=" + card.isShown() + " scale=" + card.getScaleX()
                            + " rotY=" + card.getRotationY() + " tx=" + card.getTranslationX() + " ty=" + card.getTranslationY()
                            + " scrollH=" + scroll.getHeight());
                } catch (Throwable t) { dlog("snap error " + t); }
            }, at);
        }
        showReportButton();
        for (int dl : new int[]{120, 350, 750}) {
            mainHandler.postDelayed(() -> { if (floatingPanelOverlay == backdrop) adjustForVisibleHeight.run(); }, dl);
        }
    }

    private void ensureWidgetHostReady() {
        try {
            if (appWidgetManager == null) {
                appWidgetManager = android.appwidget.AppWidgetManager.getInstance(this);
            }
            if (appWidgetHost == null) {
                appWidgetHost = new android.appwidget.AppWidgetHost(this, APPWIDGET_HOST_ID);
                appWidgetHost.startListening();
            }
        } catch (Throwable ignored) {}
    }

    private List<android.appwidget.AppWidgetProviderInfo> fetchAllWidgetProviders() {
        ensureWidgetHostReady();
        List<android.appwidget.AppWidgetProviderInfo> combined = new ArrayList<>();
        java.util.HashSet<android.content.ComponentName> seen = new java.util.HashSet<>();
        if (appWidgetManager == null) return combined;

        // 1) Standard home-screen widgets
        try {
            List<android.appwidget.AppWidgetProviderInfo> base = appWidgetManager.getInstalledProviders();
            if (base != null) {
                for (android.appwidget.AppWidgetProviderInfo info : base) {
                    if (info != null && info.provider != null && seen.add(info.provider)) {
                        combined.add(info);
                    }
                }
            }
        } catch (Throwable ignored) {}

        // 2) All widget categories (HOME_SCREEN=1 | KEYGUARD=4 | SEARCHBOX=2 -> 7, plus -1 for OEM/Xiaomi categories)
        int[] categoryMasks = new int[]{ 7, -1 };
        for (int mask : categoryMasks) {
            try {
                java.lang.reflect.Method m = android.appwidget.AppWidgetManager.class.getMethod("getInstalledProviders", int.class);
                @SuppressWarnings("unchecked")
                List<android.appwidget.AppWidgetProviderInfo> catList =
                        (List<android.appwidget.AppWidgetProviderInfo>) m.invoke(appWidgetManager, mask);
                if (catList != null) {
                    for (android.appwidget.AppWidgetProviderInfo info : catList) {
                        if (info != null && info.provider != null && seen.add(info.provider)) {
                            combined.add(info);
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 3) All user profiles (e.g. Xiaomi Dual Apps / Work Profile)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                android.os.UserManager um = (android.os.UserManager) getSystemService(Context.USER_SERVICE);
                if (um != null) {
                    for (android.os.UserHandle profile : um.getUserProfiles()) {
                        List<android.appwidget.AppWidgetProviderInfo> profList =
                                appWidgetManager.getInstalledProvidersForProfile(profile);
                        if (profList != null) {
                            for (android.appwidget.AppWidgetProviderInfo info : profList) {
                                if (info != null && info.provider != null && seen.add(info.provider)) {
                                    combined.add(info);
                                }
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        return combined;
    }

    private List<WidgetAppGroup> buildWidgetGroupsSync() {
        final PackageManager pm = getPackageManager();
        List<android.appwidget.AppWidgetProviderInfo> rawProviders = fetchAllWidgetProviders();

        Map<String, WidgetAppGroup> groupMap = new HashMap<>();
        for (android.appwidget.AppWidgetProviderInfo info : rawProviders) {
            if (info == null || info.provider == null) continue;
            String pkg = info.provider.getPackageName();
            if (pkg == null || pkg.isEmpty()) continue;
            WidgetAppGroup grp = groupMap.get(pkg);
            if (grp == null) {
                String appName = pkg;
                try {
                    android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    CharSequence cs = pm.getApplicationLabel(ai);
                    if (cs != null && cs.length() > 0) appName = cs.toString();
                } catch (Throwable ignored) {}
                grp = new WidgetAppGroup(pkg, appName);
                groupMap.put(pkg, grp);
            }
            grp.providers.add(info);
        }

        List<WidgetAppGroup> groups = new ArrayList<>(groupMap.values());
        for (WidgetAppGroup g : groups) {
            Collections.sort(g.providers, (a, b) -> {
                CharSequence ca = a.loadLabel(pm);
                CharSequence cb = b.loadLabel(pm);
                String la = ca != null ? ca.toString() : "";
                String lb = cb != null ? cb.toString() : "";
                return la.compareToIgnoreCase(lb);
            });
        }
        Collections.sort(groups, (a, b) -> a.appName.compareToIgnoreCase(b.appName));
        cachedWidgetGroups = groups;
        return groups;
    }

    private void preloadWidgetProvidersAsync() {
        bgExecutor.execute(() -> {
            if (cachedWidgetGroups == null) {
                try { buildWidgetGroupsSync(); } catch (Throwable ignored) {}
            }
        });
    }

    private Drawable loadWidgetDrawableAtDpi(android.appwidget.AppWidgetProviderInfo info, int targetDpi, PackageManager pm) {
        if (info == null || info.provider == null) return null;
        Drawable preview = null;
        try { preview = info.loadPreviewImage(this, targetDpi); } catch (Throwable ignored) {}
        if (preview == null) {
            try { preview = info.loadIcon(this, targetDpi); } catch (Throwable ignored) {}
        }
        if (preview == null) {
            try { preview = pm.getApplicationIcon(info.provider.getPackageName()); } catch (Throwable ignored) {}
        }
        return preview;
    }

    private void loadAppIconIntoAsync(final String pkg, final ImageView iv, final PackageManager pm) {
        iv.setTag(pkg);
        Drawable cached = iconMemoryCache.get(pkg);
        if (cached != null) {
            iv.setImageDrawable(cached);
            return;
        }
        iv.setImageDrawable(null);
        bgExecutor.execute(() -> {
            Drawable dIcon = null;
            try { dIcon = pm.getApplicationIcon(pkg); } catch (Throwable ignored) {}
            if (dIcon != null) {
                iconMemoryCache.put(pkg, dIcon);
                final Drawable finalIcon = dIcon;
                mainHandler.post(() -> {
                    if (pkg.equals(iv.getTag())) {
                        iv.setImageDrawable(finalIcon);
                    }
                });
            }
        });
    }

    private void loadWidgetThumbIntoAsync(final android.appwidget.AppWidgetProviderInfo info,
                                          final ImageView iv,
                                          final PackageManager pm) {
        if (info == null || info.provider == null) return;
        final String key = info.provider.flattenToShortString();
        iv.setTag(key);
        Drawable cached = widgetThumbCache.get(key);
        if (cached != null) {
            iv.setImageDrawable(cached);
            iv.setAlpha(1f);
            return;
        }
        iv.setImageDrawable(null);
        iv.setAlpha(0f);
        bgExecutor.execute(() -> {
            final Drawable thumb = loadWidgetDrawableAtDpi(info, DisplayMetrics.DENSITY_HIGH, pm);
            if (thumb != null) {
                widgetThumbCache.put(key, thumb);
                mainHandler.post(() -> {
                    if (key.equals(iv.getTag())) {
                        iv.setImageDrawable(thumb);
                        iv.animate().alpha(1f).setDuration(95).start();
                    }
                });
            }
        });
    }

    private void showEnlargedActiveWidget(final int wId,
                                          final android.appwidget.AppWidgetProviderInfo info,
                                          final int tabColor) {
        hideWidgetZoomPreviewImmediate();
        if (resolveActiveWindowManager() == null || info == null || info.provider == null) return;
        ensureWidgetHostReady();

        final float d = realDm().density;
        final DisplayMetrics dm = realDm();
        final int screenW = dm.widthPixels;
        final int screenH = dm.heightPixels;
        final int fullDpi = dm.densityDpi;
        final int tR = Color.red(tabColor), tG = Color.green(tabColor), tB = Color.blue(tabColor);
        final PackageManager pm = getPackageManager();

        String appName = info.provider.getPackageName();
        try {
            android.content.pm.ApplicationInfo ai = pm.getApplicationInfo(appName, 0);
            CharSequence cs = pm.getApplicationLabel(ai);
            if (cs != null && cs.length() > 0) appName = cs.toString();
        } catch (Throwable ignored) {}
        CharSequence lblCs = info.loadLabel(pm);
        String wLabel = (lblCs != null && lblCs.length() > 0) ? lblCs.toString() : appName;
        int colsSpan = Math.max(1, Math.min(4, Math.round(info.minWidth / (70f * d))));
        int rowsSpan = Math.max(1, Math.min(4, Math.round(info.minHeight / (70f * d))));

        final android.widget.FrameLayout zoomBackdrop = new android.widget.FrameLayout(this);
        zoomBackdrop.setBackgroundColor(Color.argb(205, 2, 6, 16));
        zoomBackdrop.setClickable(false);
        zoomBackdrop.setFocusable(false);

        final LinearLayout zoomCard = new LinearLayout(this);
        zoomCard.setOrientation(LinearLayout.VERTICAL);
        zoomCard.setPadding((int)(16 * d), (int)(14 * d), (int)(16 * d), (int)(14 * d));
        zoomCard.setElevation(36 * d);
        if (Build.VERSION.SDK_INT >= 17) zoomCard.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.argb(254, 13, 20, 38));
        cardBg.setCornerRadius(24 * d);
        cardBg.setStroke((int)(2f * d), Color.argb(245, tR, tG, tB));
        zoomCard.setBackground(cardBg);

        // Header: App icon + Widget Title + Grid Size
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, (int)(10 * d));

        ImageView appIv = new ImageView(this);
        LinearLayout.LayoutParams appIvLp = new LinearLayout.LayoutParams((int)(32 * d), (int)(32 * d));
        appIvLp.setMargins(0, 0, (int)(10 * d), 0);
        header.addView(appIv, appIvLp);
        loadAppIconIntoAsync(info.provider.getPackageName(), appIv, pm);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        TextView wTitle = new TextView(this);
        wTitle.setText(wLabel);
        wTitle.setTextColor(Color.WHITE);
        wTitle.setTextSize(15.5f);
        wTitle.setTypeface(null, Typeface.BOLD);
        wTitle.setMaxLines(1);
        wTitle.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(wTitle);

        TextView aSub = new TextView(this);
        aSub.setText(appName + "  •  الحجم: " + colsSpan + "×" + rowsSpan);
        aSub.setTextColor(Color.rgb(148, 163, 184));
        aSub.setTextSize(11.5f);
        titleCol.addView(aSub);

        header.addView(titleCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        zoomCard.addView(header);

        // Enlarged Live Widget Stage
        int zW = Math.min((int)(370 * d), screenW - (int)(16 * d));
        int stageW = zW - (int)(32 * d);
        int rawMinH = info.minHeight > 0 ? Math.round(info.minHeight / d) : 140;
        int targetHeightDp = Math.max(150, Math.min(Math.round((screenH * 0.48f) / d), Math.round(rawMinH * 1.45f)));
        int stageH = Math.round(targetHeightDp * d);
        int stageWidthDp = Math.max(220, Math.round(stageW / d));

        android.widget.FrameLayout stage = new android.widget.FrameLayout(this);
        stage.setPadding((int)(8 * d), (int)(8 * d), (int)(8 * d), (int)(8 * d));
        GradientDrawable stageBg = new GradientDrawable();
        stageBg.setColor(Color.rgb(18, 27, 46));
        stageBg.setCornerRadius(16 * d);
        stageBg.setStroke((int)(1 * d), Color.argb(75, 255, 255, 255));
        stage.setBackground(stageBg);
        if (Build.VERSION.SDK_INT >= 21) stage.setClipToOutline(true);

        boolean renderedLive = false;
        try {
            android.appwidget.AppWidgetHostView bigHost = appWidgetHost.createView(this, wId, info);
            bigHost.setAppWidget(wId, info);
            if (Build.VERSION.SDK_INT >= 16) {
                bigHost.updateAppWidgetSize(null, stageWidthDp, targetHeightDp, stageWidthDp, targetHeightDp);
            }
            stage.addView(bigHost, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT, stageH, Gravity.CENTER));
            renderedLive = true;
        } catch (Throwable ignored) {}

        if (!renderedLive) {
            final ImageView bigIv = new ImageView(this);
            bigIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            stage.addView(bigIv, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT, stageH, Gravity.CENTER));
            Drawable fallback = loadWidgetDrawableAtDpi(info, fullDpi, pm);
            if (fallback != null) bigIv.setImageDrawable(fallback);
        }

        LinearLayout.LayoutParams stageLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stageLp.setMargins(0, 0, 0, (int)(10 * d));
        zoomCard.addView(stage, stageLp);

        // Release hint pill
        TextView hintTv = new TextView(this);
        hintTv.setText("👁️ معاينة مكبّرة — ارفع إصبعك للإخفاء");
        hintTv.setTextColor(Color.rgb(226, 232, 240));
        hintTv.setTextSize(11.5f);
        hintTv.setTypeface(null, Typeface.BOLD);
        hintTv.setGravity(Gravity.CENTER);
        hintTv.setPadding((int)(10 * d), (int)(6 * d), (int)(10 * d), (int)(6 * d));
        GradientDrawable hBg = new GradientDrawable();
        hBg.setColor(Color.argb(60, tR, tG, tB));
        hBg.setCornerRadius(10 * d);
        hintTv.setBackground(hBg);
        zoomCard.addView(hintTv);

        android.widget.FrameLayout.LayoutParams zLp = new android.widget.FrameLayout.LayoutParams(
                zW, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        zoomBackdrop.addView(zoomCard, zLp);

        WindowManager.LayoutParams zpParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );

        zoomCard.setScaleX(0.86f);
        zoomCard.setScaleY(0.86f);
        zoomCard.setAlpha(0f);
        widgetZoomPreviewOverlay = zoomBackdrop;
        addOverlayView(widgetZoomPreviewOverlay, zpParams);
        zoomCard.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).setInterpolator(new DecelerateInterpolator()).start();
    }

    private void hideEnlargedWidgetPreview() {
        final View target = widgetZoomPreviewOverlay;
        widgetZoomPreviewOverlay = null;
        if (target == null) return;
        if (target instanceof android.widget.FrameLayout && ((android.widget.FrameLayout) target).getChildCount() > 0) {
            View card = ((android.widget.FrameLayout) target).getChildAt(0);
            card.animate().scaleX(0.88f).scaleY(0.88f).alpha(0f).setDuration(90).withEndAction(() -> {
                try { removeOverlayView(target); } catch (Exception ignored) {}
            }).start();
        } else {
            try { removeOverlayView(target); } catch (Exception ignored) {}
        }
    }

    private void showInOverlayWidgetPicker(final int masterTabIdx, final int tabColor) {
        removeWidgetPickerOverlayImmediate();
        if (resolveActiveWindowManager() == null) return;
        ensureWidgetHostReady();

        final float d = realDm().density;
        final DisplayMetrics dm = realDm();
        final int screenW = dm.widthPixels;
        final int screenH = dm.heightPixels;
        final int tR = Color.red(tabColor), tG = Color.green(tabColor), tB = Color.blue(tabColor);
        final PackageManager pm = getPackageManager();
        final android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);

        final android.widget.FrameLayout overlay = new android.widget.FrameLayout(this);
        overlay.setBackgroundColor(Color.argb(175, 0, 0, 0));
        overlay.setOnClickListener(v -> {
            if (imm != null) imm.hideSoftInputFromWindow(overlay.getWindowToken(), 0);
            removeWidgetPickerOverlayImmediate();
        });

        final LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding((int)(14 * d), (int)(14 * d), (int)(14 * d), (int)(12 * d));
        sheet.setElevation(28 * d);
        if (Build.VERSION.SDK_INT >= 17) sheet.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sheet.setOnClickListener(v -> {});

        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(Color.argb(252, 10, 15, 28));
        sheetBg.setCornerRadius(24 * d);
        sheetBg.setStroke((int)(1.8f * d), Color.argb(225, tR, tG, tB));
        sheet.setBackground(sheetBg);

        // Header Row
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.setPadding(0, 0, 0, (int)(6 * d));

        final TextView backBtn = new TextView(this);
        backBtn.setText("→ التطبيقات");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(11.5f);
        backBtn.setTypeface(null, Typeface.BOLD);
        backBtn.setPadding((int)(10 * d), (int)(6 * d), (int)(10 * d), (int)(6 * d));
        GradientDrawable bkBg = new GradientDrawable();
        bkBg.setColor(Color.argb(75, tR, tG, tB));
        bkBg.setCornerRadius(10 * d);
        bkBg.setStroke((int)(1 * d), Color.argb(180, tR, tG, tB));
        backBtn.setBackground(bkBg);
        backBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams bkLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bkLp.setMargins(0, 0, (int)(8 * d), 0);
        topRow.addView(backBtn, bkLp);

        final ImageView headerAppIcon = new ImageView(this);
        headerAppIcon.setVisibility(View.GONE);
        LinearLayout.LayoutParams hIconLp = new LinearLayout.LayoutParams((int)(24 * d), (int)(24 * d));
        hIconLp.setMargins(0, 0, (int)(7 * d), 0);
        topRow.addView(headerAppIcon, hIconLp);

        final TextView titleTv = new TextView(this);
        titleTv.setText("🧩 تطبيقات الودجت");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTextSize(14.5f);
        titleTv.setTypeface(null, Typeface.BOLD);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        topRow.addView(titleTv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView closeTv = new TextView(this);
        closeTv.setText("✕ إغلاق");
        closeTv.setTextColor(Color.rgb(248, 113, 113));
        closeTv.setTextSize(12f);
        closeTv.setTypeface(null, Typeface.BOLD);
        closeTv.setPadding((int)(10 * d), (int)(6 * d), (int)(10 * d), (int)(6 * d));
        GradientDrawable clBg = new GradientDrawable();
        clBg.setColor(Color.argb(45, 239, 68, 68));
        clBg.setCornerRadius(10 * d);
        closeTv.setBackground(clBg);
        closeTv.setOnClickListener(v -> {
            if (imm != null) imm.hideSoftInputFromWindow(overlay.getWindowToken(), 0);
            removeWidgetPickerOverlayImmediate();
        });
        topRow.addView(closeTv);
        sheet.addView(topRow);

        // Contextual Subtitle / Instruction Bar
        final TextView subHintTv = new TextView(this);
        subHintTv.setText("اختر تطبيقاً لعرض معاينة الودجات الخاصة به");
        subHintTv.setTextColor(Color.rgb(148, 163, 184));
        subHintTv.setTextSize(11f);
        subHintTv.setPadding(0, 0, 0, (int)(8 * d));
        sheet.addView(subHintTv);

        // Search Box with Clear (✕) Button
        android.widget.FrameLayout searchWrap = new android.widget.FrameLayout(this);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sLp.setMargins(0, 0, 0, (int)(10 * d));

        final EditText searchEt = new EditText(this);
        searchEt.setHint("🔍 ابحث باسم التطبيق...");
        searchEt.setHintTextColor(Color.GRAY);
        searchEt.setTextColor(Color.WHITE);
        searchEt.setTextSize(12.5f);
        searchEt.setSingleLine(true);
        if (Build.VERSION.SDK_INT >= 17) searchEt.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        searchEt.setPadding((int)(34 * d), (int)(8 * d), (int)(12 * d), (int)(8 * d));
        GradientDrawable sBg = new GradientDrawable();
        sBg.setColor(Color.rgb(22, 31, 48));
        sBg.setCornerRadius(12 * d);
        sBg.setStroke((int)(1 * d), Color.argb(130, tR, tG, tB));
        searchEt.setBackground(sBg);
        searchWrap.addView(searchEt, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));

        final TextView searchClearBtn = new TextView(this);
        searchClearBtn.setText("✕");
        searchClearBtn.setTextColor(Color.WHITE);
        searchClearBtn.setTextSize(11.5f);
        searchClearBtn.setTypeface(null, Typeface.BOLD);
        searchClearBtn.setGravity(Gravity.CENTER);
        searchClearBtn.setVisibility(View.GONE);
        GradientDrawable scbBg = new GradientDrawable();
        scbBg.setColor(Color.argb(210, 100, 116, 139));
        scbBg.setShape(GradientDrawable.OVAL);
        searchClearBtn.setBackground(scbBg);
        int scbSize = (int)(20 * d);
        android.widget.FrameLayout.LayoutParams scbLp = new android.widget.FrameLayout.LayoutParams(
                scbSize, scbSize, Gravity.LEFT | Gravity.CENTER_VERTICAL);
        scbLp.setMargins((int)(8 * d), 0, (int)(8 * d), 0);
        searchWrap.addView(searchClearBtn, scbLp);

        searchClearBtn.setOnClickListener(v -> {
            triggerHaptic(10);
            searchEt.setText("");
            searchEt.requestFocus();
        });

        sheet.addView(searchWrap, sLp);

        final ScrollView scrollView = new ScrollView(this);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(listBox);
        sheet.addView(scrollView, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        final List<WidgetAppGroup> groupsHolder = new ArrayList<>();
        final WidgetAppGroup[] selectedGroup = new WidgetAppGroup[]{ null };
        final Runnable[] renderRef = new Runnable[1];

        final WidgetSelectAction addWidgetAction = (info) -> {
            triggerHaptic(18);
            if (imm != null) imm.hideSoftInputFromWindow(overlay.getWindowToken(), 0);
            ensureWidgetHostReady();
            try {
                int widgetId = appWidgetHost.allocateAppWidgetId();
                boolean bound = false;
                try {
                    bound = appWidgetManager.bindAppWidgetIdIfAllowed(widgetId, info.provider);
                } catch (Throwable ignored) {}

                if (bound && info.configure == null) {
                    SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
                    String cfgStr = prefs.getString("config", "");
                    JSONObject cfg = cfgStr.isEmpty() ? new JSONObject() : new JSONObject(cfgStr);
                    JSONArray tabs = cfg.optJSONArray("drawerTabs");
                    if (tabs == null || tabs.length() == 0) {
                                tabs = new JSONArray("[{\"name\":\"الكل 📱\",\"type\":\"all\",\"color\":\"#3b82f6\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"المفضلة ⭐\",\"type\":\"fav\",\"color\":\"#f59e0b\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"الأدوات 🛠️\",\"type\":\"cat\",\"cat\":\"tool\",\"color\":\"#10b981\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"الألعاب 🎮\",\"type\":\"cat\",\"cat\":\"game\",\"color\":\"#ef4444\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"سوشيال 💬\",\"type\":\"cat\",\"cat\":\"social\",\"color\":\"#8b5cf6\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"ميديا 🎵\",\"type\":\"cat\",\"cat\":\"media\",\"color\":\"#ec4899\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"أخرى 🧩\",\"type\":\"cat\",\"cat\":\"other\",\"color\":\"#64748b\",\"layout\":\"grid\",\"hidden\":false},{\"name\":\"ودجت 🖼️\",\"type\":\"widget\",\"color\":\"#06b6d4\",\"layout\":\"grid\",\"hidden\":false}]");
                    }
                    JSONObject tabObj = tabs.optJSONObject(masterTabIdx);
                    if (tabObj != null) {
                        JSONArray widgets = tabObj.optJSONArray("widgets");
                        if (widgets == null) widgets = new JSONArray();
                        widgets.put(widgetId);
                        tabObj.put("widgets", widgets);
                        try {
                            JSONObject provs = tabObj.optJSONObject("widgetProviders");
                            if (provs == null) provs = new JSONObject();
                            provs.put(String.valueOf(widgetId), info.provider.flattenToShortString());
                            tabObj.put("widgetProviders", provs);
                        } catch (Throwable ignored) {}
                        cfg.put("drawerTabs", tabs);
                        String updated = cfg.toString();
                        lastBuiltCfg = updated;
                        prefs.edit().putString("config", updated).apply();
                    }
                    removeWidgetPickerOverlayImmediate();
                    if (onDrawerAppsChanged != null) onDrawerAppsChanged.run();
                    Toast.makeText(EdgeOverlayService.this, "تمت إضافة الودجت ✓", Toast.LENGTH_SHORT).show();
                } else {
                    SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
                    prefs.edit()
                            .putInt("pendingWidgetMasterTabIdx", masterTabIdx)
                            .putInt("pendingBindWidgetId", widgetId)
                            .putString("pendingBindProviderPkg", info.provider.getPackageName())
                            .putString("pendingBindProviderCls", info.provider.getClassName())
                            .putBoolean("pendingBindAlreadyBound", bound)
                            .apply();
                    removeWidgetPickerOverlayImmediate();
                    closeFloatingQuickPanelImmediate();
                    Intent bindAct = new Intent(EdgeOverlayService.this, MainActivity.class);
                    bindAct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    bindAct.putExtra("BIND_SPECIFIC_WIDGET", true);
                    startActivityReliably(bindAct);
                }
            } catch (Throwable t) {
                Toast.makeText(EdgeOverlayService.this, "تعذر إضافة هذا الودجت", Toast.LENGTH_SHORT).show();
            }
        };

        // Clean tap-to-add preview card inside picker
        final WidgetCardFactory buildWidgetPreviewCard = (info, appDisplayName) -> {
            CharSequence lblCs = info.loadLabel(pm);
            final String wLabel = lblCs != null ? lblCs.toString() : appDisplayName;
            final int colsSpan = Math.max(1, Math.min(4, Math.round(info.minWidth / (70f * d))));
            final int rowsSpan = Math.max(1, Math.min(4, Math.round(info.minHeight / (70f * d))));

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding((int)(10 * d), (int)(10 * d), (int)(10 * d), (int)(10 * d));
            GradientDrawable cBg = new GradientDrawable();
            cBg.setColor(Color.rgb(20, 29, 46));
            cBg.setCornerRadius(16 * d);
            cBg.setStroke((int)(1 * d), Color.argb(65, 255, 255, 255));
            card.setBackground(cBg);

            // Visual Preview Box
            android.widget.FrameLayout previewBox = new android.widget.FrameLayout(this);
            previewBox.setPadding((int)(8 * d), (int)(8 * d), (int)(8 * d), (int)(8 * d));
            GradientDrawable pBg = new GradientDrawable();
            pBg.setColor(Color.rgb(13, 19, 33));
            pBg.setCornerRadius(12 * d);
            pBg.setStroke((int)(1 * d), Color.argb(40, tR, tG, tB));
            previewBox.setBackground(pBg);

            ImageView previewIv = new ImageView(this);
            previewIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            previewBox.addView(previewIv, new android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT, (int)(104 * d), Gravity.CENTER));
            loadWidgetThumbIntoAsync(info, previewIv, pm);

            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pbLp.setMargins(0, 0, 0, (int)(8 * d));
            card.addView(previewBox, pbLp);

            // Bottom Row: Title + Dimensions + Add Button
            LinearLayout infoRow = new LinearLayout(this);
            infoRow.setOrientation(LinearLayout.HORIZONTAL);
            infoRow.setGravity(Gravity.CENTER_VERTICAL);

            LinearLayout metaCol = new LinearLayout(this);
            metaCol.setOrientation(LinearLayout.VERTICAL);

            TextView wTitleTv = new TextView(this);
            wTitleTv.setText(wLabel);
            wTitleTv.setTextColor(Color.WHITE);
            wTitleTv.setTextSize(13f);
            wTitleTv.setTypeface(null, Typeface.BOLD);
            wTitleTv.setMaxLines(1);
            wTitleTv.setEllipsize(TextUtils.TruncateAt.END);
            metaCol.addView(wTitleTv);

            TextView wSubTv = new TextView(this);
            wSubTv.setText(appDisplayName + "  •  " + colsSpan + "×" + rowsSpan);
            wSubTv.setTextColor(Color.rgb(148, 163, 184));
            wSubTv.setTextSize(10.5f);
            wSubTv.setMaxLines(1);
            wSubTv.setEllipsize(TextUtils.TruncateAt.END);
            metaCol.addView(wSubTv);

            infoRow.addView(metaCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView addTag = new TextView(this);
            addTag.setText("إضافة +");
            addTag.setTextColor(Color.WHITE);
            addTag.setTextSize(11.5f);
            addTag.setTypeface(null, Typeface.BOLD);
            addTag.setPadding((int)(11 * d), (int)(6 * d), (int)(11 * d), (int)(6 * d));
            GradientDrawable tagBg = new GradientDrawable();
            tagBg.setColor(Color.argb(215, tR, tG, tB));
            tagBg.setCornerRadius(10 * d);
            addTag.setBackground(tagBg);
            infoRow.addView(addTag);

            card.addView(infoRow);
            card.setOnClickListener(v -> addWidgetAction.onSelect(info));
            return card;
        };

        renderRef[0] = () -> {
            final int myToken = ++widgetPickerRenderToken;
            listBox.removeAllViews();
            scrollView.scrollTo(0, 0);
            String q = searchEt.getText().toString().trim().toLowerCase();
            final WidgetAppGroup activeGrp = selectedGroup[0];

            if (activeGrp != null) {
                // LEVEL 2: Inside a specific App -> show all its widgets with previews
                backBtn.setVisibility(View.VISIBLE);
                headerAppIcon.setVisibility(View.VISIBLE);
                loadAppIconIntoAsync(activeGrp.pkg, headerAppIcon, pm);
                titleTv.setText(activeGrp.appName + " (" + activeGrp.providers.size() + ")");
                subHintTv.setText("اضغط على أي ودجت لإضافته إلى لوحتك");
                searchEt.setHint("🔍 ابحث داخل ودجات " + activeGrp.appName + "...");

                final List<android.appwidget.AppWidgetProviderInfo> matching = new ArrayList<>();
                for (android.appwidget.AppWidgetProviderInfo info : activeGrp.providers) {
                    CharSequence lblCs = info.loadLabel(pm);
                    String wLabel = lblCs != null ? lblCs.toString() : activeGrp.appName;
                    if (q.isEmpty() || wLabel.toLowerCase().contains(q)) {
                        matching.add(info);
                    }
                }

                if (matching.isEmpty()) {
                    TextView emptyTv = new TextView(this);
                    emptyTv.setText("لا توجد ودجات مطابقة داخل هذا التطبيق");
                    emptyTv.setTextColor(Color.GRAY);
                    emptyTv.setTextSize(12.5f);
                    emptyTv.setGravity(Gravity.CENTER);
                    emptyTv.setPadding(0, (int)(36 * d), 0, (int)(36 * d));
                    listBox.addView(emptyTv);
                    return;
                }

                int firstBatch = Math.min(5, matching.size());
                for (int i = 0; i < firstBatch; i++) {
                    View wCard = buildWidgetPreviewCard.create(matching.get(i), activeGrp.appName);
                    LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    cLp.setMargins(0, 0, 0, (int)(10 * d));
                    listBox.addView(wCard, cLp);
                }

                if (matching.size() > firstBatch) {
                    final int[] idx = { firstBatch };
                    Runnable appendMore = new Runnable() {
                        @Override
                        public void run() {
                            if (myToken != widgetPickerRenderToken || widgetPickerOverlay == null) return;
                            int end = Math.min(idx[0] + 6, matching.size());
                            for (int i = idx[0]; i < end; i++) {
                                View wCard = buildWidgetPreviewCard.create(matching.get(i), activeGrp.appName);
                                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                cLp.setMargins(0, 0, 0, (int)(10 * d));
                                listBox.addView(wCard, cLp);
                            }
                            idx[0] = end;
                            if (idx[0] < matching.size()) {
                                mainHandler.post(this);
                            }
                        }
                    };
                    mainHandler.post(appendMore);
                }
            } else {
                // LEVEL 1: Apps Directory View (Search ALWAYS filters & displays matching Apps, never raw widgets)
                backBtn.setVisibility(View.GONE);
                headerAppIcon.setVisibility(View.GONE);
                subHintTv.setText("اختر تطبيقاً لعرض معاينة الودجات الخاصة به");
                searchEt.setHint("🔍 ابحث باسم التطبيق...");

                final List<WidgetAppGroup> filteredGroups = new ArrayList<>();
                final Map<String, Integer> matchedWidgetCounts = new HashMap<>();

                for (final WidgetAppGroup grp : groupsHolder) {
                    if (q.isEmpty()) {
                        filteredGroups.add(grp);
                    } else {
                        boolean appMatches = grp.appName.toLowerCase().contains(q) || grp.pkg.toLowerCase().contains(q);
                        int wMatches = 0;
                        for (android.appwidget.AppWidgetProviderInfo info : grp.providers) {
                            CharSequence lblCs = info.loadLabel(pm);
                            String wLabel = lblCs != null ? lblCs.toString() : "";
                            if (wLabel.toLowerCase().contains(q)) {
                                wMatches++;
                            }
                        }
                        if (appMatches || wMatches > 0) {
                            filteredGroups.add(grp);
                            if (!appMatches && wMatches > 0) {
                                matchedWidgetCounts.put(grp.pkg, wMatches);
                            }
                        }
                    }
                }

                titleTv.setText("🧩 تطبيقات الودجت (" + filteredGroups.size() + ")");

                if (filteredGroups.isEmpty()) {
                    TextView emptyTv = new TextView(this);
                    emptyTv.setText(groupsHolder.isEmpty() ? "لا توجد ودجات متاحة على الجهاز" : "لا يوجد تطبيق مطابق للبحث");
                    emptyTv.setTextColor(Color.GRAY);
                    emptyTv.setTextSize(12.5f);
                    emptyTv.setGravity(Gravity.CENTER);
                    emptyTv.setPadding(0, (int)(36 * d), 0, (int)(36 * d));
                    listBox.addView(emptyTv);
                    return;
                }

                final List<View> pendingRows = new ArrayList<>();
                for (final WidgetAppGroup grp : filteredGroups) {
                    LinearLayout appRow = new LinearLayout(this);
                    appRow.setOrientation(LinearLayout.HORIZONTAL);
                    appRow.setGravity(Gravity.CENTER_VERTICAL);
                    appRow.setPadding((int)(11 * d), (int)(10 * d), (int)(11 * d), (int)(10 * d));
                    GradientDrawable rBg = new GradientDrawable();
                    rBg.setColor(Color.rgb(20, 29, 46));
                    rBg.setCornerRadius(15 * d);
                    rBg.setStroke((int)(1 * d), Color.argb(60, 255, 255, 255));
                    appRow.setBackground(rBg);

                    ImageView iv = new ImageView(this);
                    LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams((int)(40 * d), (int)(40 * d));
                    ivLp.setMargins(0, 0, (int)(11 * d), 0);
                    appRow.addView(iv, ivLp);
                    loadAppIconIntoAsync(grp.pkg, iv, pm);

                    LinearLayout metaCol = new LinearLayout(this);
                    metaCol.setOrientation(LinearLayout.VERTICAL);

                    TextView nameTv = new TextView(this);
                    nameTv.setText(grp.appName);
                    nameTv.setTextColor(Color.WHITE);
                    nameTv.setTextSize(13.5f);
                    nameTv.setTypeface(null, Typeface.BOLD);
                    nameTv.setMaxLines(1);
                    nameTv.setEllipsize(TextUtils.TruncateAt.END);
                    metaCol.addView(nameTv);

                    int cnt = grp.providers.size();
                    Integer mCnt = matchedWidgetCounts.get(grp.pkg);
                    TextView cntTv = new TextView(this);
                    if (mCnt != null) {
                        cntTv.setText("يطابق " + mCnt + " من أصل " + cnt + " ودجات");
                        cntTv.setTextColor(Color.rgb(56, 189, 248));
                    } else {
                        cntTv.setText(cnt == 1 ? "ودجت واحد متاح" : (cnt + " ودجات متاحة"));
                        cntTv.setTextColor(Color.rgb(148, 163, 184));
                    }
                    cntTv.setTextSize(11f);
                    metaCol.addView(cntTv);

                    appRow.addView(metaCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                    TextView openTag = new TextView(this);
                    openTag.setText(cnt + "  ◀");
                    openTag.setTextColor(Color.WHITE);
                    openTag.setTextSize(11.5f);
                    openTag.setTypeface(null, Typeface.BOLD);
                    openTag.setPadding((int)(10 * d), (int)(5 * d), (int)(10 * d), (int)(5 * d));
                    GradientDrawable otBg = new GradientDrawable();
                    otBg.setColor(Color.argb(95, tR, tG, tB));
                    otBg.setCornerRadius(9 * d);
                    openTag.setBackground(otBg);
                    appRow.addView(openTag);

                    appRow.setOnClickListener(v -> {
                        triggerHaptic(14);
                        if (imm != null) imm.hideSoftInputFromWindow(overlay.getWindowToken(), 0);
                        selectedGroup[0] = grp;
                        if (searchEt.getText().length() > 0) {
                            searchEt.setText("");
                        } else {
                            renderRef[0].run();
                        }
                    });

                    LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    rLp.setMargins(0, 0, 0, (int)(8 * d));
                    appRow.setLayoutParams(rLp);
                    pendingRows.add(appRow);
                }

                int firstBatch = Math.min(14, pendingRows.size());
                for (int i = 0; i < firstBatch; i++) {
                    listBox.addView(pendingRows.get(i));
                }
                if (pendingRows.size() > firstBatch) {
                    final int[] idx = { firstBatch };
                    Runnable appendApps = new Runnable() {
                        @Override
                        public void run() {
                            if (myToken != widgetPickerRenderToken || widgetPickerOverlay == null) return;
                            int end = Math.min(idx[0] + 18, pendingRows.size());
                            for (int i = idx[0]; i < end; i++) {
                                listBox.addView(pendingRows.get(i));
                            }
                            idx[0] = end;
                            if (idx[0] < pendingRows.size()) {
                                mainHandler.post(this);
                            }
                        }
                    };
                    mainHandler.post(appendApps);
                }
            }
        };

        backBtn.setOnClickListener(v -> {
            triggerHaptic(12);
            selectedGroup[0] = null;
            if (!searchEt.getText().toString().isEmpty()) {
                searchEt.setText("");
            } else {
                renderRef[0].run();
            }
        });

        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchClearBtn.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                if (renderRef[0] != null) renderRef[0].run();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        int sheetW = Math.min((int)(340 * d), screenW - (int)(22 * d));
        int sheetH = (int)(screenH * 0.76f);
        android.widget.FrameLayout.LayoutParams shLp = new android.widget.FrameLayout.LayoutParams(sheetW, sheetH, Gravity.CENTER);
        overlay.addView(sheet, shLp);

        WindowManager.LayoutParams wpParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        wpParams.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;

        sheet.setScaleX(0.92f);
        sheet.setScaleY(0.92f);
        sheet.setAlpha(0f);
        widgetPickerOverlay = overlay;
        addOverlayView(widgetPickerOverlay, wpParams);
        sheet.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(145).setInterpolator(new DecelerateInterpolator()).start();

        List<WidgetAppGroup> preCached = cachedWidgetGroups;
        if (preCached != null && !preCached.isEmpty()) {
            groupsHolder.addAll(preCached);
            renderRef[0].run();
        } else {
            TextView loadingTv = new TextView(this);
            loadingTv.setText("⏳ جاري تحميل تطبيقات الودجت...");
            loadingTv.setTextColor(Color.rgb(148, 163, 184));
            loadingTv.setTextSize(12.5f);
            loadingTv.setGravity(Gravity.CENTER);
            loadingTv.setPadding(0, (int)(40 * d), 0, (int)(40 * d));
            listBox.addView(loadingTv);

            bgExecutor.execute(() -> {
                final List<WidgetAppGroup> built = buildWidgetGroupsSync();
                mainHandler.post(() -> {
                    if (widgetPickerOverlay == overlay) {
                        groupsHolder.clear();
                        groupsHolder.addAll(built);
                        renderRef[0].run();
                    }
                });
            });
        }
    }

    private List<DrawerTileItem> allToggleTiles() {
        List<DrawerTileItem> l = new ArrayList<>();
        addToggleTiles(l);
        return l;
    }



    private void editWidgetTab(int masterTabIdx, WidgetTabEdit edit, boolean refresh) {
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            JSONObject cfg = new JSONObject(prefs.getString("config", "{}"));
            JSONArray tabs = cfg.optJSONArray("drawerTabs");
            if (tabs != null) {
                JSONObject tabObj = tabs.optJSONObject(masterTabIdx);
                if (tabObj != null) {
                    edit.apply(tabObj);
                    String updated = cfg.toString();
                    lastBuiltCfg = updated;
                    prefs.edit().putString("config", updated).apply();
                }
            }
        } catch (Exception ignored) {}
        if (refresh) postWidgetRefresh();
    }

    private void postWidgetRefresh() {
        mainHandler.post(() -> {
            try { if (onDrawerAppsChanged != null) onDrawerAppsChanged.run(); }
            catch (Throwable t) { logWidgetError("refresh", t); }
        });
    }

    private void logWidgetError(String where, Throwable t) {
        try {
            android.util.Log.e("TekaWidgets", where, t);
            CrashGuard.log("widget:" + where, t);
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            getSharedPreferences("OneHandPrefs", MODE_PRIVATE).edit()
                    .putString("widgetLastError", where + "\n" + sw.toString()).apply();
            Toast.makeText(this, "خطأ ودجت: " + t.getClass().getSimpleName(), Toast.LENGTH_SHORT).show();
        } catch (Throwable ignored) {}
    }

    private static int clampInt(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private TextView makeWidgetCtrlBtn(String txt, int argbBg, int sizePx, float textSp) {
        TextView b = new TextView(this);
        b.setText(txt);
        b.setTextColor(Color.WHITE);
        b.setTextSize(textSp);
        b.setTypeface(null, Typeface.BOLD);
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(false);
        GradientDrawable g = new GradientDrawable();
        g.setColor(argbBg);
        g.setShape(GradientDrawable.OVAL);
        b.setBackground(g);
        return b;
    }

    private void movedKey(JSONObject o, String from, String to) {
        if (o == null || !o.has(from)) return;
        try { Object v = o.get(from); o.remove(from); o.put(to, v); } catch (Throwable ignored) {}
    }

    /** After a restore/phone change the saved widget ids are dead: try to re-bind the same provider under a new id. */
    private boolean tryRestoreWidget(int masterTabIdx, final int oldId) {
        if (appWidgetHost == null || appWidgetManager == null) return false;
        String prov = null;
        try {
            JSONObject cfg = new JSONObject(getSharedPreferences("OneHandPrefs", MODE_PRIVATE).getString("config", "{}"));
            JSONArray tabs = cfg.optJSONArray("drawerTabs");
            JSONObject t = tabs == null ? null : tabs.optJSONObject(masterTabIdx);
            JSONObject pm = t == null ? null : t.optJSONObject("widgetProviders");
            if (pm != null) prov = pm.optString(String.valueOf(oldId), "");
        } catch (Throwable ignored) {}
        if (prov == null || prov.isEmpty()) return false;
        android.content.ComponentName cn = android.content.ComponentName.unflattenFromString(prov);
        if (cn == null) return false;
        int newId = -1;
        try {
            android.appwidget.AppWidgetProviderInfo found = null;
            for (android.appwidget.AppWidgetProviderInfo i : appWidgetManager.getInstalledProviders()) {
                if (cn.equals(i.provider)) { found = i; break; }
            }
            if (found == null || found.configure != null) return false;
            newId = appWidgetHost.allocateAppWidgetId();
            if (!appWidgetManager.bindAppWidgetIdIfAllowed(newId, cn)) {
                appWidgetHost.deleteAppWidgetId(newId);
                return false;
            }
        } catch (Throwable t) {
            CrashGuard.log("restoreWidget", t);
            try { if (newId != -1) appWidgetHost.deleteAppWidgetId(newId); } catch (Throwable ignored) {}
            return false;
        }
        final int nid = newId;
        final String oldKey = String.valueOf(oldId), newKey = String.valueOf(nid);
        editWidgetTab(masterTabIdx, tabObj -> {
            JSONArray arr = tabObj.optJSONArray("widgets");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) if (arr.optInt(i, -1) == oldId) arr.put(i, nid);
            }
            movedKey(tabObj.optJSONObject("widgetHeights"), oldKey, newKey);
            movedKey(tabObj.optJSONObject("widgetCollapsed"), oldKey, newKey);
            movedKey(tabObj.optJSONObject("widgetOpts"), oldKey, newKey);
            movedKey(tabObj.optJSONObject("widgetProviders"), oldKey, newKey);
        }, false);
        return true;
    }

    /** Keep what we know about a widget that could not be re-bound so the app can tell the user to re-add it. */
    private void stashPendingWidget(int masterTabIdx, final int wId) {
        final String key = String.valueOf(wId);
        try {
            editWidgetTab(masterTabIdx, tabObj -> {
                JSONObject pm = tabObj.optJSONObject("widgetProviders");
                String prov = pm == null ? "" : pm.optString(key, "");
                if (prov.isEmpty()) return;
                JSONArray pend = tabObj.optJSONArray("widgetPending");
                if (pend == null) pend = new JSONArray();
                for (int i = 0; i < pend.length(); i++) {
                    JSONObject e = pend.optJSONObject(i);
                    if (e != null && prov.equals(e.optString("provider"))) return;
                }
                JSONObject e = new JSONObject();
                e.put("provider", prov);
                JSONObject h = tabObj.optJSONObject("widgetHeights");
                if (h != null && h.has(key)) e.put("h", h.get(key));
                JSONObject c = tabObj.optJSONObject("widgetCollapsed");
                if (c != null && c.has(key)) e.put("collapsed", c.get(key));
                JSONObject o = tabObj.optJSONObject("widgetOpts");
                if (o != null && o.has(key)) e.put("opts", o.get(key));
                pend.put(e);
                tabObj.put("widgetPending", pend);
            }, false);
        } catch (Throwable t) { CrashGuard.log("stashWidget", t); }
    }

    private void removeWidgetFromTab(int masterTabIdx, final int wId) {
        widgetHostViewCache.remove(wId);
        try { if (appWidgetHost != null) appWidgetHost.deleteAppWidgetId(wId); } catch (Throwable ignored) {}
        editWidgetTab(masterTabIdx, tabObj -> {
            JSONArray arr = tabObj.optJSONArray("widgets");
            JSONArray nextArr = new JSONArray();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    int id = arr.optInt(i, -1);
                    if (id != -1 && id != wId) nextArr.put(id);
                }
            }
            tabObj.put("widgets", nextArr);
            JSONObject hObj = tabObj.optJSONObject("widgetHeights");
            if (hObj != null) hObj.remove(String.valueOf(wId));
            JSONObject cObj = tabObj.optJSONObject("widgetCollapsed");
            if (cObj != null) cObj.remove(String.valueOf(wId));
            JSONObject oObj = tabObj.optJSONObject("widgetOpts");
            if (oObj != null) oObj.remove(String.valueOf(wId));
            JSONObject pObj = tabObj.optJSONObject("widgetProviders");
            if (pObj != null) pObj.remove(String.valueOf(wId));
        }, false);
    }

    private void renderWidgets(GridLayout grid, float d, DrawerLayoutSpec spec, final int masterTabIdx, final int tabColor) {
        try {
            renderWidgetsInner(grid, d, spec, masterTabIdx, tabColor);
        } catch (Throwable t) {
            logWidgetError("render", t);
            widgetHostViewCache.clear();
            try { grid.removeAllViews(); } catch (Throwable ignored) {}
        }
    }

    private void renderWidgetsInner(GridLayout grid, float d, DrawerLayoutSpec spec, final int masterTabIdx, final int tabColor) {
        ensureWidgetHostReady();
        for (android.appwidget.AppWidgetHostView cv : widgetHostViewCache.values()) {
            try {
                android.view.ViewParent cp = cv.getParent();
                if (cp instanceof android.view.ViewGroup) ((android.view.ViewGroup) cp).removeView(cv);
            } catch (Throwable ignored) {}
        }
        grid.removeAllViews();
        grid.setColumnCount(2);

        final int cm = spec.cellMargin;
        final int fullW = Math.max((int)(140 * d), spec.cardWidth - (2 * spec.cardPadH) - (2 * cm));
        final int halfW = Math.max((int)(70 * d), (fullW - 2 * cm) / 2);
        final int tR = Color.red(tabColor), tG = Color.green(tabColor), tB = Color.blue(tabColor);
        final int viewportH = lastWidgetViewportH > 0 ? lastWidgetViewportH : (int)(420 * d);
        final int maxBodyH = Math.max((int)(96 * d), viewportH - (int)(52 * d));
        final int minBodyH = (int)(60 * d);
        final int touchSlop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        final PackageManager pm = getPackageManager();

        final SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
        List<Integer> savedIds = new ArrayList<>();
        JSONObject heightsMap = new JSONObject();
        JSONObject collapsedMap = new JSONObject();
        JSONObject wset = new JSONObject();
        JSONObject wopts = new JSONObject();
        try {
            JSONObject cfg = new JSONObject(prefs.getString("config", "{}"));
            JSONArray tabs = cfg.optJSONArray("drawerTabs");
            if (tabs != null) {
                JSONObject tabObj = tabs.optJSONObject(masterTabIdx);
                if (tabObj != null) {
                    JSONArray arr = tabObj.optJSONArray("widgets");
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            int id = arr.optInt(i, -1);
                            if (id != -1) savedIds.add(id);
                        }
                    }
                    JSONObject hObj = tabObj.optJSONObject("widgetHeights");
                    if (hObj != null) heightsMap = hObj;
                    JSONObject cObj = tabObj.optJSONObject("widgetCollapsed");
                    if (cObj != null) collapsedMap = cObj;
                    JSONObject sObj = tabObj.optJSONObject("widgetSettings");
                    if (sObj != null) wset = sObj;
                    JSONObject woObj = tabObj.optJSONObject("widgetOpts");
                    if (woObj != null) wopts = woObj;
                }
            }
        } catch (Exception ignored) {}

        final int setCols = wset.optInt("cols", 0);
        final int gapPx = (int)(clampInt(wset.optInt("gap", 8), 0, 24) * d);
        final float radiusPx = clampInt(wset.optInt("radius", 16), 4, 36) * d;
        final int bgA = Math.round(clampInt(wset.optInt("bgAlpha", 57), 0, 100) * 2.55f);
        final float contentScale = clampInt(wset.optInt("scale", 70), 40, 100) / 100f;
        final boolean showTitles = wset.optBoolean("titles", true);
        final boolean showBorder = wset.optBoolean("border", true);

        // Split into live widgets and dead ones (their app was uninstalled): dead ones are removed for good.
        final List<Integer> liveIds = new ArrayList<>();
        final List<android.appwidget.AppWidgetProviderInfo> liveInfos = new ArrayList<>();
        if (appWidgetManager != null) {
            for (int id : savedIds) {
                android.appwidget.AppWidgetProviderInfo inf = null;
                try { inf = appWidgetManager.getAppWidgetInfo(id); } catch (Throwable ignored) {}
                if (inf == null) {
                    if (tryRestoreWidget(masterTabIdx, id)) {
                        postWidgetRefresh();
                    } else {
                        stashPendingWidget(masterTabIdx, id);
                        removeWidgetFromTab(masterTabIdx, id);
                    }
                } else {
                    liveIds.add(id);
                    liveInfos.add(inf);
                }
            }
        }

        final List<View> cards = new ArrayList<>();

        for (int wIdx = 0; wIdx < liveIds.size(); wIdx++) {
            final int widgetPosIdx = wIdx;
            final int wId = liveIds.get(wIdx);
            final android.appwidget.AppWidgetProviderInfo info = liveInfos.get(wIdx);
            final String idKey = String.valueOf(wId);
            final JSONObject wo = wopts.optJSONObject(idKey);
            final float radiusPxW = (wo != null && wo.has("radius")) ? clampInt(wo.optInt("radius", 16), 4, 36) * d : radiusPx;
            final int bgAW = (wo != null && wo.has("bgAlpha")) ? Math.round(clampInt(wo.optInt("bgAlpha", 57), 0, 100) * 2.55f) : bgA;
            final float contentScaleW = (wo != null && wo.has("scale")) ? clampInt(wo.optInt("scale", 70), 40, 100) / 100f : contentScale;
            final boolean showTitlesW = (wo != null && wo.has("titles")) ? wo.optBoolean("titles", true) : showTitles;
            final boolean showBorderW = (wo != null && wo.has("border")) ? wo.optBoolean("border", true) : showBorder;

            String lbl = "";
            try {
                CharSequence cs = info.loadLabel(pm);
                if (cs != null) lbl = cs.toString();
            } catch (Throwable ignored) {}
            final String widgetLabel = lbl;

            final boolean collapsed = collapsedMap.optBoolean(idKey, false);

            int minWpx = info.minWidth > 0 ? info.minWidth : (int)(110 * d);
            int minHpx = info.minHeight > 0 ? info.minHeight : (int)(110 * d);
            final boolean small = collapsed || (setCols == 2 ? true : (setCols == 1 ? false : minWpx <= halfW));
            final int colW = small ? halfW : fullW;

            final GradientDrawable cardBg = new GradientDrawable();
            cardBg.setColor(Color.argb(bgAW, 15, 23, 42));
            cardBg.setCornerRadius(radiusPxW);
            if (showBorderW) cardBg.setStroke((int)(1 * d), Color.argb(75, tR, tG, tB));

            final GridLayout.LayoutParams cLp = new GridLayout.LayoutParams(
                    GridLayout.spec(GridLayout.UNDEFINED),
                    GridLayout.spec(GridLayout.UNDEFINED, small ? 1 : 2));
            cLp.width = colW;
            cLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
            cLp.setMargins(cm, cm, cm, gapPx);

            // ---------- Collapsed: shown in place as the app icon + name ----------
            if (collapsed) {
                final LinearLayout tile = new LinearLayout(this);
                tile.setTag("wcard");
                tile.setOrientation(LinearLayout.HORIZONTAL);
                tile.setGravity(Gravity.CENTER_VERTICAL);
                tile.setPadding((int)(8 * d), (int)(8 * d), (int)(8 * d), (int)(8 * d));
                tile.setBackground(cardBg);
                ImageView ic = new ImageView(this);
                try { ic.setImageDrawable(pm.getApplicationIcon(info.provider.getPackageName())); } catch (Throwable ignored) {}
                tile.addView(ic, new LinearLayout.LayoutParams((int)(34 * d), (int)(34 * d)));
                TextView nm = new TextView(this);
                nm.setText(widgetLabel);
                nm.setTextColor(Color.WHITE);
                nm.setTextSize(10f);
                nm.setMaxLines(2);
                nm.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams nmLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                nmLp.setMargins((int)(7 * d), 0, (int)(7 * d), 0);
                tile.addView(nm, nmLp);
                tile.setOnClickListener(CrashGuard.click("widget@6592", v -> {
                    triggerHaptic(14);
                    editWidgetTab(masterTabIdx, tabObj -> {
                        JSONObject co = tabObj.optJSONObject("widgetCollapsed");
                        if (co != null) co.remove(idKey);
                    }, true);
                }));
                cards.add(tile);
                grid.addView(tile, cLp);
                continue;
            }

            // ---------- Expanded widget ----------
            final LinearLayout card = new LinearLayout(this);
            card.setTag("wcard");
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding((int)(3 * d), (int)(2 * d), (int)(3 * d), (int)(2 * d));
            card.setBackground(cardBg);
            if (Build.VERSION.SDK_INT >= 21) card.setClipToOutline(true);

            final int innerW = colW - (int)(6 * d);
            final int hv = heightsMap.optInt(idKey, 0); // 0 auto, 1/2/3 legacy presets, >=40 custom dp
            final int customDp = hv == 1 ? 96 : (hv == 2 ? 165 : (hv == 3 ? 255 : (hv >= 40 ? hv : 0)));
            final boolean resizeH = (info.resizeMode & android.appwidget.AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0;
            final boolean resizeV = (info.resizeMode & android.appwidget.AppWidgetProviderInfo.RESIZE_VERTICAL) != 0;

            int capH = customDp > 0 ? Math.min(maxBodyH, Math.max(minBodyH, (int)(customDp * d))) : maxBodyH;
            int autoShownH = Math.max((int)(72 * d), Math.min(Math.round(minHpx * contentScaleW), maxBodyH));
            int shownH = customDp > 0 ? capH : autoShownH;
            // The widget is laid out as if on a bigger area, then shrunk by contentScaleW so text/details look smaller
            int lw = resizeH ? Math.round(innerW / contentScaleW) : minWpx;
            int lh = resizeV ? Math.round(shownH / contentScaleW) : minHpx;
            float sc = Math.min(contentScaleW, Math.min(innerW / (float) lw, capH / (float) lh));
            final int bodyH = Math.max(minBodyH, Math.round(lh * sc));
            final int fLw = lw, fLh = lh;
            final float fSc = sc;

            // Header row: label + controls
            final LinearLayout header = new LinearLayout(this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            int btnSz = (int)(20 * d);
            int gap = (int)(3 * d);

            TextView title = new TextView(this);
            title.setText(widgetLabel);
            title.setTextColor(Color.argb(200, 203, 213, 225));
            title.setTextSize(9.5f);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setPadding((int)(4 * d), 0, (int)(4 * d), 0);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (small || !showTitlesW) {
                title.setVisibility(View.GONE);
                tLp = new LinearLayout.LayoutParams(0, 0, 0f);
            }
            header.addView(title, tLp);

            TextView dragBtn = makeWidgetCtrlBtn("☰", Color.argb(215, 51, 65, 85), btnSz, 10f);
            TextView upBtn = widgetPosIdx > 0 ? makeWidgetCtrlBtn("▲", Color.argb(215, 51, 65, 85), btnSz, 8.5f) : null;
            TextView downBtn = widgetPosIdx < liveIds.size() - 1 ? makeWidgetCtrlBtn("▼", Color.argb(215, 51, 65, 85), btnSz, 8.5f) : null;
            TextView foldBtn = makeWidgetCtrlBtn("▾", Color.argb(215, 71, 85, 105), btnSz, 10f);
            TextView delBtn = makeWidgetCtrlBtn("✕", Color.argb(215, 239, 68, 68), btnSz, 9.5f);
            TextView[] btns = { dragBtn, upBtn, downBtn, foldBtn, delBtn };
            for (TextView b : btns) {
                if (b == null) continue;
                LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(btnSz, btnSz);
                bl.setMargins(gap / 2, 0, gap / 2, 0);
                header.addView(b, bl);
            }
            card.addView(header, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int)(24 * d)));

            // Body: the live widget, laid out at its logical size and scaled to fit
            final android.widget.FrameLayout body = new android.widget.FrameLayout(this);
            body.setClipChildren(true);
            try {
                android.appwidget.AppWidgetHostView hostView = widgetHostViewCache.get(wId);
                if (hostView == null) {
                    hostView = appWidgetHost.createView(this, wId, info);
                    hostView.setAppWidget(wId, info);
                    widgetHostViewCache.put(wId, hostView);
                }
                android.view.ViewParent oldParent = hostView.getParent();
                if (oldParent instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) oldParent).removeView(hostView);
                }
                if (Build.VERSION.SDK_INT >= 16) {
                    hostView.updateAppWidgetSize(null, Math.round(fLw / d), Math.round(fLh / d),
                            Math.round(fLw / d), Math.round(fLh / d));
                }
                hostView.setLayerType(View.LAYER_TYPE_HARDWARE, null);   // smoother scrolling / scaling of live widgets
                hostView.setPivotX(fLw / 2f);
                hostView.setPivotY(0f);
                hostView.setScaleX(fSc);
                hostView.setScaleY(fSc);
                body.addView(hostView, new android.widget.FrameLayout.LayoutParams(
                        fLw, fLh, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            } catch (Throwable e) {
                widgetHostViewCache.remove(wId);
                TextView err = new TextView(this);
                err.setText("تعذر تحميل الودجت");
                err.setTextColor(Color.LTGRAY);
                err.setTextSize(11f);
                err.setGravity(Gravity.CENTER);
                body.addView(err, new android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
            }
            card.addView(body, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, bodyH));

            // Free-height handle (drag = resize, tap = back to auto)
            final android.widget.FrameLayout resizeBar = new android.widget.FrameLayout(this);
            View pill = new View(this);
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setColor(Color.argb(150, tR, tG, tB));
            pillBg.setCornerRadius(3 * d);
            pill.setBackground(pillBg);
            resizeBar.addView(pill, new android.widget.FrameLayout.LayoutParams(
                    (int)(40 * d), (int)(4 * d), Gravity.CENTER));
            card.addView(resizeBar, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, (int)(14 * d)));

            final float[] rz = new float[2]; // downY, startH
            resizeBar.setOnTouchListener(CrashGuard.touch("widget@6717", (v, ev) -> {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        rz[0] = ev.getRawY();
                        rz[1] = body.getLayoutParams().height;
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        return true;
                    case MotionEvent.ACTION_MOVE: {
                        int nh = Math.round(rz[1] + (ev.getRawY() - rz[0]));
                        nh = Math.max(minBodyH, Math.min(maxBodyH, nh));
                        android.view.ViewGroup.LayoutParams blp = body.getLayoutParams();
                        if (Math.abs(blp.height - nh) < 2) return true;   // skip sub-2px relayouts => smoother drag
                        blp.height = nh;
                        body.setLayoutParams(blp);
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                        float moved = Math.abs(ev.getRawY() - rz[0]);
                        final int saveDp = moved <= touchSlop ? 0 : Math.round(body.getLayoutParams().height / d);
                        triggerHaptic(12);
                        editWidgetTab(masterTabIdx, tabObj -> {
                            JSONObject ho = tabObj.optJSONObject("widgetHeights");
                            if (ho == null) ho = new JSONObject();
                            if (saveDp <= 0) ho.remove(idKey); else ho.put(idKey, saveDp);
                            tabObj.put("widgetHeights", ho);
                        }, true);
                        return true;
                    }
                }
                return false;
            }));

            // Collapse
            foldBtn.setOnClickListener(CrashGuard.click("widget@6752", v -> {
                triggerHaptic(14);
                editWidgetTab(masterTabIdx, tabObj -> {
                    JSONObject co = tabObj.optJSONObject("widgetCollapsed");
                    if (co == null) co = new JSONObject();
                    co.put(idKey, true);
                    tabObj.put("widgetCollapsed", co);
                }, true);
            }));

            // Delete
            delBtn.setOnClickListener(CrashGuard.click("widget@6763", v -> {
                triggerHaptic(16);
                removeWidgetFromTab(masterTabIdx, wId);
                postWidgetRefresh();
            }));

            // Up / Down buttons
            if (upBtn != null) {
                upBtn.setOnClickListener(CrashGuard.click("widget@6771", v -> {
                    triggerHaptic(14);
                    editWidgetTab(masterTabIdx, tabObj -> {
                        JSONArray arr = tabObj.optJSONArray("widgets");
                        if (arr != null && widgetPosIdx > 0 && widgetPosIdx < arr.length()) {
                            int prevId = arr.optInt(widgetPosIdx - 1);
                            int curId = arr.optInt(widgetPosIdx);
                            arr.put(widgetPosIdx - 1, curId);
                            arr.put(widgetPosIdx, prevId);
                        }
                    }, true);
                }));
            }
            if (downBtn != null) {
                downBtn.setOnClickListener(CrashGuard.click("widget@6785", v -> {
                    triggerHaptic(14);
                    editWidgetTab(masterTabIdx, tabObj -> {
                        JSONArray arr = tabObj.optJSONArray("widgets");
                        if (arr != null && widgetPosIdx + 1 < arr.length()) {
                            int nextId = arr.optInt(widgetPosIdx + 1);
                            int curId = arr.optInt(widgetPosIdx);
                            arr.put(widgetPosIdx + 1, curId);
                            arr.put(widgetPosIdx, nextId);
                        }
                    }, true);
                }));
            }

            // Drag & drop (hold the ☰ handle and move the card; drops on the nearest slot)
            final float[] dn = new float[2];
            dragBtn.setOnTouchListener(CrashGuard.touch("widget@6801", (v, ev) -> {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        dn[0] = ev.getRawX();
                        dn[1] = ev.getRawY();
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                        card.setAlpha(0.88f);
                        if (Build.VERSION.SDK_INT >= 21) card.setTranslationZ(24 * d);
                        triggerHaptic(18);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        card.setTranslationX(ev.getRawX() - dn[0]);
                        card.setTranslationY(ev.getRawY() - dn[1]);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL: {
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
                        float cx = card.getLeft() + card.getWidth() / 2f + card.getTranslationX();
                        float cy = card.getTop() + card.getHeight() / 2f + card.getTranslationY();
                        int best = widgetPosIdx;
                        double bestD = Double.MAX_VALUE;
                        for (int k = 0; k < cards.size(); k++) {
                            View o = cards.get(k);
                            double dist = Math.hypot(cx - (o.getLeft() + o.getWidth() / 2f), cy - (o.getTop() + o.getHeight() / 2f));
                            if (dist < bestD) { bestD = dist; best = k; }
                        }
                        card.setAlpha(1f);
                        if (Build.VERSION.SDK_INT >= 21) card.setTranslationZ(0f);
                        if (best != widgetPosIdx && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                            final int targetId = liveIds.get(best);
                            final boolean after = best > widgetPosIdx;
                            editWidgetTab(masterTabIdx, tabObj -> {
                                JSONArray arr = tabObj.optJSONArray("widgets");
                                if (arr == null) return;
                                List<Integer> l = new ArrayList<>();
                                for (int i = 0; i < arr.length(); i++) l.add(arr.optInt(i, -1));
                                l.remove(Integer.valueOf(wId));
                                int ti = l.indexOf(targetId);
                                int at = ti < 0 ? l.size() : (after ? ti + 1 : ti);
                                l.add(at, wId);
                                JSONArray na = new JSONArray();
                                for (Integer x : l) na.put(x.intValue());
                                tabObj.put("widgets", na);
                            }, true);
                        } else {
                            card.animate().translationX(0f).translationY(0f).setDuration(120).start();
                        }
                        return true;
                    }
                }
                return false;
            }));

            cards.add(card);
            grid.addView(card, cLp);
        }

        // Add Widget Button underneath existing widgets
        TextView addBtn = new TextView(this);
        addBtn.setText("➕ إضافة ودجت");
        addBtn.setTextColor(Color.WHITE);
        addBtn.setTextSize(12.5f);
        addBtn.setTypeface(null, Typeface.BOLD);
        addBtn.setGravity(Gravity.CENTER);
        addBtn.setPadding((int)(12 * d), (int)(11 * d), (int)(12 * d), (int)(11 * d));
        GradientDrawable addBg = new GradientDrawable();
        addBg.setColor(Color.argb(65, tR, tG, tB));
        addBg.setCornerRadius(14 * d);
        addBg.setStroke((int)(1.2f * d), Color.argb(210, tR, tG, tB));
        addBtn.setBackground(addBg);
        addBtn.setOnClickListener(v -> {
            triggerHaptic(18);
            showInOverlayWidgetPicker(masterTabIdx, tabColor);
        });

        GridLayout.LayoutParams addLp = new GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, 2));
        addLp.width = fullW;
        addLp.height = GridLayout.LayoutParams.WRAP_CONTENT;
        addLp.setMargins(cm, cm, cm, (int)(6 * d));
        grid.addView(addBtn, addLp);
    }

    private void launchPackage(String pkg) {
        if (pkg == null || pkg.isEmpty()) return;
        if (!bankModeActive && isBankModeProtectedPkg(pkg)) {
            enterBankMode(pkg);
            return;
        }
        launchPackageDirect(pkg);
    }

    private boolean hasDualAppTwin(String basePkg) {
        if (basePkg == null || basePkg.isEmpty()) return false;
        String prefix = basePkg + "#";
        List<AppEntry> pool = cachedAllApps;
        if (pool != null) {
            for (AppEntry a : pool) {
                if (a != null && a.pkg != null && a.pkg.startsWith(prefix)) return true;
            }
        }
        return false;
    }

    private void maybeArmDualChooserAutoPick(String pkgKey) {
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            JSONObject cfg = new JSONObject(prefs.getString("config", "{}"));
            if (!cfg.optBoolean("dualAutoSkipChooser", true)) return;
            long serial = parseUserSerial(pkgKey);
            String basePkg = parsePkgBase(pkgKey);
            boolean wantDual = serial >= 0;
            if (!wantDual && !hasDualAppTwin(basePkg)) return;
            String cleanLabel = resolveAppLabelForKey(basePkg, "");
            if (cleanLabel.endsWith(" (2)")) cleanLabel = cleanLabel.substring(0, cleanLabel.length() - 4).trim();
            boolean reverseOrder = cfg.optBoolean("dualAutoReverse", false);
            GestureAccessibilityService.armDualAppAutoPick(basePkg, cleanLabel, wantDual, reverseOrder);
        } catch (Throwable ignored) {}
    }

    private void launchPackageDirect(String pkgKey) {
        try {
            maybeArmDualChooserAutoPick(pkgKey);
            long serial = parseUserSerial(pkgKey);
            String basePkg = parsePkgBase(pkgKey);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                android.os.UserHandle targetUser = (serial >= 0)
                        ? resolveUserHandleBySerial(serial)
                        : android.os.Process.myUserHandle();
                android.content.pm.LauncherApps la = (android.content.pm.LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
                if (targetUser != null && la != null) {
                    List<android.content.pm.LauncherActivityInfo> list = la.getActivityList(basePkg, targetUser);
                    if (list != null && !list.isEmpty()) {
                        GestureAccessibilityService.recordRecentPackage(this, pkgKey);
                        la.startMainActivity(list.get(0).getComponentName(), targetUser, null, null);
                        return;
                    }
                }
            }
            Intent launchIntent = getPackageManager().getLaunchIntentForPackage(basePkg);
            if (launchIntent == null) {
                Intent h = new Intent(Intent.ACTION_MAIN);
                h.addCategory(Intent.CATEGORY_HOME);
                h.setPackage(basePkg);
                if (getPackageManager().resolveActivity(h, 0) != null) launchIntent = h;
            }
            if (launchIntent != null) {
                GestureAccessibilityService.recordRecentPackage(this, pkgKey);
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launchIntent);
            } else {
                Toast.makeText(this, "التطبيق غير مثبت: " + basePkg, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(this, "تعذر فتح التطبيق", Toast.LENGTH_SHORT).show();
        }
    }

    private List<ShortcutItem> loadFavoriteApps() {
        List<ShortcutItem> list = new ArrayList<>();
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            String cfgStr = prefs.getString("config", "");
            if (!cfgStr.isEmpty()) {
                JSONObject cfg = new JSONObject(cfgStr);
                JSONArray arr = cfg.optJSONArray("favoriteApps");
                if (arr != null && arr.length() > 0) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        list.add(new ShortcutItem(o.optString("name"), "APP", o.optString("pkg")));
                    }
                    return list;
                }
            }
        } catch (Exception ignored) {}

        list.add(new ShortcutItem("واتساب", "APP", "com.whatsapp"));
        list.add(new ShortcutItem("تيليجرام", "APP", "org.telegram.messenger"));
        list.add(new ShortcutItem("يوتيوب", "APP", "com.google.android.youtube"));
        list.add(new ShortcutItem("كروم", "APP", "com.android.chrome"));
        list.add(new ShortcutItem("الآلة الحاسبة", "APP", "com.miui.calculator"));
        list.add(new ShortcutItem("الكاميرا", "APP", "com.android.camera"));
        return list;
    }

    public void showFloatingQuickPanel(int touchGravity) {
        closeFloatingQuickPanel();
        float d = realDm().density;
        DisplayMetrics metrics = realDm();
        final boolean openLeft = resolveOpenLeft(touchGravity, metrics.widthPixels);
        final int panelGravity = openLeft ? Gravity.LEFT : Gravity.RIGHT;

        final ActiveHandleSlot[] qpEdgeHolder = new ActiveHandleSlot[1];
        LinearLayout backdrop = new LinearLayout(this) {
            @Override
            public boolean dispatchTouchEvent(MotionEvent ev) {
                if (forwardEdgeOverlayTouch(ev, qpEdgeHolder)) return true;
                return super.dispatchTouchEvent(ev);
            }
        };
        backdrop.setBackgroundColor(Color.argb(90, 0, 0, 0));
        backdrop.setGravity(panelGravity | Gravity.CENTER_VERTICAL);
        backdrop.setPadding((int)(14*d), (int)(40*d), (int)(14*d), (int)(40*d));
        backdrop.setOnClickListener(v -> closeFloatingQuickPanel());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding((int)(14*d), (int)(14*d), (int)(14*d), (int)(14*d));
        if (Build.VERSION.SDK_INT >= 17) card.setLayoutDirection(openLeft ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.argb(242, 15, 23, 42));
        cardBg.setCornerRadius(26 * d);
        cardBg.setStroke((int)(1.5f * d), Color.argb(120, 59, 130, 246));
        card.setBackground(cardBg);
        card.setOnClickListener(v -> {});

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(0, 0, 0, (int)(10*d));

        TextView title = new TextView(this);
        title.setText("🎛️ الأدوات والاختصارات");
        title.setTextColor(Color.WHITE);
        title.setTextSize(14);
        title.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(title, titleParams);

        TextView editBtn = new TextView(this);
        editBtn.setText("➕ تعديل");
        editBtn.setTextColor(Color.rgb(16, 185, 129));
        editBtn.setTextSize(11.5f);
        editBtn.setTypeface(null, Typeface.BOLD);
        editBtn.setPadding((int)(8*d), (int)(4*d), (int)(8*d), (int)(4*d));
        editBtn.setOnClickListener(v -> {
            closeFloatingQuickPanel();
            Intent appIntent = new Intent(this, MainActivity.class);
            appIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(appIntent);
        });
        header.addView(editBtn);

        TextView closeBtn = new TextView(this);
        closeBtn.setText("  ✕");
        closeBtn.setTextColor(Color.rgb(239, 68, 68));
        closeBtn.setTextSize(15);
        closeBtn.setTypeface(null, Typeface.BOLD);
        closeBtn.setPadding((int)(8*d), (int)(4*d), (int)(4*d), (int)(4*d));
        closeBtn.setOnClickListener(v -> closeFloatingQuickPanel());
        header.addView(closeBtn);

        card.addView(header);

        View quickSliders = buildQuickSlidersCard(d, Color.rgb(59, 130, 246), false, null);
        LinearLayout.LayoutParams qSlLp = new LinearLayout.LayoutParams((int)(232 * d), LinearLayout.LayoutParams.WRAP_CONTENT);
        qSlLp.setMargins(0, 0, 0, (int)(8 * d));
        card.addView(quickSliders, qSlLp);

        ScrollView scroll = new ScrollView(this);
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        if (Build.VERSION.SDK_INT >= 17) grid.setLayoutDirection(openLeft ? View.LAYOUT_DIRECTION_LTR : View.LAYOUT_DIRECTION_RTL);

        List<ShortcutItem> items = loadShortcuts();
        for (final ShortcutItem item : items) {
            TextView btn = new TextView(this);
            btn.setText(item.name);
            btn.setTextColor(Color.WHITE);
            btn.setTextSize(12);
            btn.setTypeface(null, Typeface.BOLD);
            btn.setGravity(Gravity.CENTER);
            btn.setPadding((int)(10*d), (int)(12*d), (int)(10*d), (int)(12*d));

            GradientDrawable itemBg = new GradientDrawable();
            itemBg.setColor(Color.argb(255, 30, 41, 59));
            itemBg.setCornerRadius(14 * d);
            itemBg.setStroke((int)(1 * d), Color.argb(60, 255, 255, 255));
            btn.setBackground(itemBg);

            GridLayout.LayoutParams gp = new GridLayout.LayoutParams();
            gp.width = (int)(112 * d);
            gp.height = GridLayout.LayoutParams.WRAP_CONTENT;
            gp.setMargins((int)(4*d), (int)(4*d), (int)(4*d), (int)(4*d));
            btn.setLayoutParams(gp);

            btn.setOnClickListener(v -> {
                triggerHaptic(20);
                boolean mustClose = "APP".equals(item.type) || "URL".equals(item.type)
                        || "SCREENSHOT".equals(item.value) || "LOCK_SCREEN".equals(item.value) || "TOUCH_LOCK".equals(item.value);
                if (mustClose) closeFloatingQuickPanel();
                executeShortcut(item, panelGravity);
            });
            grid.addView(btn);
        }

        scroll.addView(grid);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                (int)(300 * d)
        );
        card.addView(scroll, scrollParams);

        backdrop.addView(card);

        card.setAlpha(0f);
        card.setScaleX(0.92f);
        card.setScaleY(0.92f);
        card.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(160)
                .setInterpolator(new DecelerateInterpolator())
                .start();

        WindowManager.LayoutParams panelParams = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );

        floatingPanelOverlay = backdrop;
        addOverlayView(floatingPanelOverlay, panelParams);
    }

    private void removeDockedTrashImmediate() {
        if (dockedTrashOverlay != null) {
            try { removeOverlayView(dockedTrashOverlay); } catch (Exception ignored) {}
            dockedTrashOverlay = null;
        }
    }

    private void removeDockedBubbleImmediate() {
        removeDockedTrashImmediate();
        if (dockedBubbleOverlay != null) {
            try { removeOverlayView(dockedBubbleOverlay); } catch (Exception ignored) {}
            dockedBubbleOverlay = null;
        }
    }

    private interface IntGet { int get(); }
    private interface IntSet { void set(int v); }

    private void collapseDrawerToSideBubble(final boolean dockRight, final int targetY, final boolean preservePinned) {
        removeDockedBubbleImmediate();
        closeFloatingQuickPanelImmediate();
        if (resolveActiveWindowManager() == null) return;

        final float d = realDm().density;
        final DisplayMetrics metrics = realDm();
        final int screenW = metrics.widthPixels;
        final int screenH = metrics.heightPixels;

        String bgHex = "#0b101d";
        int alpha = 95;
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            JSONObject cfg = new JSONObject(prefs.getString("config", "{}"));
            bgHex = cfg.optString("drawerBg", "#0b101d");
            alpha = cfg.optInt("drawerAlpha", 95);
        } catch (Exception ignored) {}

        int r = 11, g = 16, b = 29;
        try {
            r = Integer.valueOf(bgHex.substring(1, 3), 16);
            g = Integer.valueOf(bgHex.substring(3, 5), 16);
            b = Integer.valueOf(bgHex.substring(5, 7), 16);
        } catch (Exception ignored) {}
        final int baseR = r, baseG = g, baseB = b;
        final int bgAlpha = Math.max(228, (int)((alpha / 100f) * 255));
        final int accentColor = resolveSystemAccentColor();
        final int accentR = Color.red(accentColor);
        final int accentG = Color.green(accentColor);
        final int accentB = Color.blue(accentColor);

        dockedBubbleRight = dockRight;
        final int bw = (int)(44 * d);
        final int bh = (int)(44 * d);
        final int clampedY = Math.max((int)(36 * d), Math.min(screenH - bh - (int)(24 * d), targetY));
        dockedBubbleY = clampedY;

        // Xiaomi HyperOS Rounded Square ("Squircle") Floating App Icon
        final android.widget.FrameLayout bubble = new android.widget.FrameLayout(this);
        bubble.setMinimumWidth(bw);
        bubble.setMinimumHeight(bh);
        bubble.setElevation(18 * d);
        bubble.setCameraDistance(7500 * d);
        bubble.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        bubble.setPadding((int)(6 * d), (int)(6 * d), (int)(6 * d), (int)(6 * d));

        final GradientDrawable bubbleBg = new GradientDrawable();
        bubbleBg.setColor(Color.argb(bgAlpha, baseR, baseG, baseB));
        bubbleBg.setStroke((int)(1.8f * d), Color.argb(230, accentR, accentG, accentB));
        bubbleBg.setCornerRadius(14 * d);
        bubble.setBackground(bubbleBg);

        Drawable appIcon = null;
        try {
            appIcon = getPackageManager().getApplicationIcon(getPackageName());
        } catch (Exception ignored) {}
        if (appIcon == null) {
            try {
                appIcon = getApplicationInfo().loadIcon(getPackageManager());
            } catch (Exception ignored) {}
        }

        final ImageView appIconIv = new ImageView(this);
        appIconIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (appIcon != null) {
            appIconIv.setImageDrawable(appIcon);
        } else {
            appIconIv.setImageResource(android.R.drawable.sym_def_app_icon);
        }
        final int iconSz = (int)(32 * d);
        android.widget.FrameLayout.LayoutParams iconLp = new android.widget.FrameLayout.LayoutParams(iconSz, iconSz, Gravity.CENTER);
        bubble.addView(appIconIv, iconLp);

        final int edgePad = (int)(4 * d);
        final WindowManager.LayoutParams bParams = new WindowManager.LayoutParams(
                bw,
                bh,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                        ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        bParams.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED;
        if (Build.VERSION.SDK_INT >= 28) {
            bParams.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
        bParams.gravity = Gravity.TOP | Gravity.LEFT;
        bParams.x = dockRight ? Math.max(edgePad, screenW - bw - edgePad) : edgePad;
        bParams.y = clampedY;
        applyHighRefreshToParams(bParams, true);

        final boolean[] curRight = {dockRight};
        final boolean[] opening = {false};
        final Runnable[] idleTuckRef = new Runnable[1];
        final android.animation.ValueAnimator[] snapAnimRef = new android.animation.ValueAnimator[1];

        // HyperOS style: half-tucked into screen edge & subtly dimmed when resting
        final IntGet dockedXOf = () -> curRight[0] ? Math.max(edgePad, screenW - bw - edgePad) : edgePad;
        final IntGet tuckedXOf = () -> curRight[0] ? (screenW - (int)(bw * 0.45f)) : -(int)(bw * 0.55f);
        final IntSet slideTo = (target) -> {
            if (snapAnimRef[0] != null) snapAnimRef[0].cancel();
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofInt(bParams.x, target);
            va.setDuration(260);
            va.setInterpolator(new DecelerateInterpolator(1.6f));
            va.addUpdateListener(anim -> {
                if (dockedBubbleOverlay != bubble || opening[0]) return;
                bParams.x = (Integer) anim.getAnimatedValue();
                try { updateOverlayView(bubble, bParams); } catch (Exception ignored) {}
            });
            snapAnimRef[0] = va;
            va.start();
        };

        // Collapsed like a floating window: slides half off the edge and dims
        idleTuckRef[0] = () -> {
            if (dockedBubbleOverlay != bubble || opening[0]) return;
            slideTo.set(curRight[0] ? (screenW - bw) : 0);
            bubble.animate().translationX(curRight[0] ? bw * 0.55f : -bw * 0.55f).alpha(0.55f).setDuration(260)
                    .setInterpolator(new DecelerateInterpolator(1.6f)).start();
        };

        final Runnable triggerUnfoldFromBubble = () -> {
            if (opening[0]) return;
            opening[0] = true;
            if (snapAnimRef[0] != null) snapAnimRef[0].cancel();
            removeDockedTrashImmediate();
            mainHandler.removeCallbacks(idleTuckRef[0]);
            triggerHaptic(18);
            lastEdgeTouchY = bParams.y + (bh / 2f);
            lastEdgeTouchX = curRight[0] ? (screenW - 8f) : 8f;
            final boolean openFromRight = curRight[0];
            bubble.animate()
                    .scaleX(1.25f)
                    .scaleY(1.25f)
                    .alpha(0f)
                    .setDuration(140)
                    .setListener(new android.animation.AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(android.animation.Animator animation) {
                            removeDockedBubbleImmediate();
                            showAppsDrawer(openFromRight ? Gravity.RIGHT : Gravity.LEFT, false, preservePinned);
                        }
                    })
                    .start();
        };

        // Bottom-center Messenger-style Trash Target (✕) shown while dragging the docked icon
        final TextView[] trashCircleRef = new TextView[1];
        final GradientDrawable[] trashBgRef = new GradientDrawable[1];
        final Runnable showTrashTarget = () -> {
            if (dockedTrashOverlay != null || resolveActiveWindowManager() == null) return;
            int tSize = (int)(60 * d);
            TextView tv = new TextView(EdgeOverlayService.this);
            tv.setText("✕");
            tv.setTextColor(Color.WHITE);
            tv.setTextSize(20f);
            tv.setTypeface(null, Typeface.BOLD);
            tv.setGravity(Gravity.CENTER);
            tv.setElevation(20 * d);

            GradientDrawable tBg = new GradientDrawable();
            tBg.setShape(GradientDrawable.OVAL);
            tBg.setColor(Color.argb(210, 30, 41, 59));
            tBg.setStroke((int)(2f * d), Color.argb(220, 239, 68, 68));
            tv.setBackground(tBg);

            WindowManager.LayoutParams tParams = new WindowManager.LayoutParams(
                    tSize,
                    tSize,
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                            ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                            : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
            );
            tParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            tParams.y = (int)(36 * d);

            tv.setScaleX(0.4f);
            tv.setScaleY(0.4f);
            tv.setAlpha(0f);
            trashCircleRef[0] = tv;
            trashBgRef[0] = tBg;
            dockedTrashOverlay = tv;
            try {
                addOverlayView(dockedTrashOverlay, tParams);
                tv.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180).setInterpolator(new android.view.animation.OvershootInterpolator(1.2f)).start();
            } catch (Exception ignored) {
                dockedTrashOverlay = null;
            }
        };

        final int touchSlop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();
        bubble.setOnTouchListener(new View.OnTouchListener() {
            float downRawX, downRawY;
            long downTime;
            int origX, origY;
            boolean moved;
            boolean inTrashZone;
            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                if (opening[0]) return true;
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downRawX = ev.getRawX();
                        downRawY = ev.getRawY();
                        downTime = System.currentTimeMillis();
                        origY = bParams.y;
                        moved = false;
                        inTrashZone = false;
                        if (snapAnimRef[0] != null) snapAnimRef[0].cancel();
                        mainHandler.removeCallbacks(idleTuckRef[0]);
                        bubble.animate().cancel();
                        bubble.setPivotX(bw * 0.5f);
                        bubble.setPivotY(bh * 0.5f);
                        bubble.animate().translationX(0f).scaleX(1.08f).scaleY(1.08f).alpha(1f).setDuration(120).start();
                        origX = dockedXOf.get();
                        bParams.x = origX;
                        try { updateOverlayView(bubble, bParams); } catch (Exception ignored) {}
                        triggerHaptic(10);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = ev.getRawX() - downRawX;
                        float dy = ev.getRawY() - downRawY;

                        if (!moved && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
                            moved = true;
                            showTrashTarget.run();
                        }
                        if (moved) {
                            int nx = Math.max(edgePad, Math.min(screenW - bw - edgePad, origX + (int) dx));
                            int ny = Math.max((int)(32 * d), Math.min(screenH - bh - (int)(16 * d), origY + (int) dy));
                            bParams.x = nx;
                            bParams.y = ny;
                            dockedBubbleY = ny;

                            // Check proximity to bottom-center Trash Circle (✕)
                            float trashCenterX = screenW * 0.5f;
                            float trashCenterY = screenH - (66 * d);
                            float distToTrash = (float) Math.hypot(ev.getRawX() - trashCenterX, ev.getRawY() - trashCenterY);
                            boolean nearTrash = distToTrash <= (68 * d);

                            if (nearTrash && !inTrashZone) {
                                inTrashZone = true;
                                triggerHaptic(22);
                                if (trashCircleRef[0] != null) {
                                    trashCircleRef[0].animate().scaleX(1.24f).scaleY(1.24f).setDuration(130).start();
                                }
                                if (trashBgRef[0] != null) {
                                    trashBgRef[0].setColor(Color.argb(245, 239, 68, 68));
                                }
                                bubble.animate().scaleX(0.76f).scaleY(0.76f).alpha(0.85f).setDuration(120).start();
                            } else if (!nearTrash && inTrashZone) {
                                inTrashZone = false;
                                if (trashCircleRef[0] != null) {
                                    trashCircleRef[0].animate().scaleX(1f).scaleY(1f).setDuration(130).start();
                                }
                                if (trashBgRef[0] != null) {
                                    trashBgRef[0].setColor(Color.argb(210, 30, 41, 59));
                                }
                                bubble.animate().scaleX(1.08f).scaleY(1.08f).alpha(1f).setDuration(120).start();
                            }

                            try { updateOverlayView(bubble, bParams); } catch (Exception ignored) {}
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        float upDx = ev.getRawX() - downRawX;
                        float upDy = ev.getRawY() - downRawY;
                        long elapsed = System.currentTimeMillis() - downTime;
                        float inwardUp = curRight[0] ? -upDx : upDx;
                        boolean quickInwardFlick = (ev.getActionMasked() == MotionEvent.ACTION_UP)
                                && elapsed < 260
                                && inwardUp >= 42 * d
                                && Math.abs(upDx) > Math.abs(upDy) * 1.55f
                                && !inTrashZone;

                        if (inTrashZone && ev.getActionMasked() == MotionEvent.ACTION_UP) {
                            opening[0] = true;
                            mainHandler.removeCallbacks(idleTuckRef[0]);
                            triggerHaptic(28);
                            removeDockedTrashImmediate();
                            bubble.setPivotX(bw * 0.5f);
                            bubble.setPivotY(bh * 0.5f);
                            bubble.animate()
                                    .scaleX(0f)
                                    .scaleY(0f)
                                    .rotationX(45f)
                                    .alpha(0f)
                                    .setDuration(170)
                                    .setListener(new android.animation.AnimatorListenerAdapter() {
                                        @Override
                                        public void onAnimationEnd(android.animation.Animator animation) {
                                            removeDockedBubbleImmediate();
                                        }
                                    })
                                    .start();
                        } else if ((!moved && ev.getActionMasked() == MotionEvent.ACTION_UP) || quickInwardFlick) {
                            triggerUnfoldFromBubble.run();
                        } else {
                            removeDockedTrashImmediate();
                            // Smoothly glide/snap to nearest screen edge (left or right) at current Y height
                            final boolean snapRight = (bParams.x + (bw / 2)) >= (screenW / 2);
                            curRight[0] = snapRight;
                            dockedBubbleRight = snapRight;
                            final int startX = bParams.x;
                            final int targetX = snapRight ? Math.max(edgePad, screenW - bw - edgePad) : edgePad;

                            bubble.animate().translationX(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(160).start();
                            if (startX != targetX) slideTo.set(targetX);
                            triggerHaptic(12);
                            mainHandler.removeCallbacks(idleTuckRef[0]);
                            mainHandler.postDelayed(idleTuckRef[0], 780);
                        }
                        return true;
                }
                return false;
            }
        });

        bParams.x = dockedXOf.get();
        bubble.setAlpha(0f);
        dockedBubbleOverlay = bubble;
        addOverlayView(dockedBubbleOverlay, bParams);
        bubble.animate().alpha(1f).setDuration(200).start();
        mainHandler.postDelayed(idleTuckRef[0], 680);
    }

    public void closeFloatingQuickPanelImmediate() {
        panelHiddenForShade = false;
        hideAllOverlayIme();
        panelImeEnabler = null;
        panelImeDisabler = null;
        onDrawerFavoritesChanged = null;
        onDrawerAppsChanged = null;
        hideWidgetZoomPreviewImmediate();
        removeAppContextMenuImmediate();
        gridRenderToken++;
        isPanelPinned = false;
        if (floatingPanelOverlay != null) {
            try { removeOverlayView(floatingPanelOverlay); } catch (Exception ignored) {}
            floatingPanelOverlay = null;
        }
    }

    public void closeFloatingQuickPanel() {
        panelHiddenForShade = false;
        hideAllOverlayIme();
        panelImeEnabler = null;
        panelImeDisabler = null;
        folderSidebarContainerRef = null;
        folderMasterTabsRef = null;
        folderSwitchToTabRunnable = null;
        onDrawerFavoritesChanged = null;
        onDrawerAppsChanged = null;
        hideWidgetZoomPreviewImmediate();
        removeAppContextMenuImmediate();
        gridRenderToken++;
        isPanelPinned = false;
        if (floatingPanelOverlay != null) {
            final View overlay = floatingPanelOverlay;
            floatingPanelOverlay = null;
            if (overlay instanceof android.widget.FrameLayout && ((android.widget.FrameLayout) overlay).getChildCount() > 0) {
                View card = ((android.widget.FrameLayout) overlay).getChildAt(0);
                setTransientHardwareLayer(card, true);
                card.animate()
                    .alpha(0f)
                    .scaleX(0.78f)
                    .scaleY(0.78f)
                    .rotationX(-16f)
                    .setDuration(210)
                    .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                    .setListener(new android.animation.AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(android.animation.Animator animation) {
                            setTransientHardwareLayer(card, false);
                            try { removeOverlayView(overlay); } catch (Exception ignored) {}
                        }
                    }).start();
            } else {
                try { removeOverlayView(overlay); } catch (Exception ignored) {}
            }
        }
    }



    private List<ShortcutItem> loadShortcuts() {
        List<ShortcutItem> list = new ArrayList<>();
        try {
            SharedPreferences prefs = getSharedPreferences("OneHandPrefs", MODE_PRIVATE);
            String cfgStr = prefs.getString("config", "");
            if (!cfgStr.isEmpty()) {
                JSONObject cfg = new JSONObject(cfgStr);
                JSONArray arr = cfg.optJSONArray("shortcuts");
                if (arr != null && arr.length() > 0) {
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        list.add(new ShortcutItem(o.optString("name"), o.optString("type"), o.optString("value")));
                    }
                    return list;
                }
            }
        } catch (Exception ignored) {}

        list.add(new ShortcutItem("📸 لقطة شاشة", "ACTION", "SCREENSHOT"));
        list.add(new ShortcutItem("🔦 الكشاف", "ACTION", "FLASHLIGHT"));
        list.add(new ShortcutItem("🔒 قفل الشاشة", "ACTION", "LOCK_SCREEN"));
        list.add(new ShortcutItem("🪟 تقسيم الشاشة", "ACTION", "SPLIT_SCREEN"));
        list.add(new ShortcutItem("🔔 الإشعارات", "ACTION", "NOTIFICATIONS"));
        list.add(new ShortcutItem("⚙️ مركز التحكم", "ACTION", "QUICK_SETTINGS"));
        list.add(new ShortcutItem("💬 واتساب", "APP", "com.whatsapp"));
        list.add(new ShortcutItem("🧮 الآلة الحاسبة", "APP", "com.miui.calculator"));
        return list;
    }

    private void executeShortcut(ShortcutItem item, int originGravity) {
        if ("ACTION".equals(item.type)) {
            dispatchAction(item.value, originGravity);
        } else if ("APP".equals(item.type)) {
            launchPackage(item.value);
        } else if ("URL".equals(item.type)) {
            try {
                String u = item.value.startsWith("http") ? item.value : "https://" + item.value;
                Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(u));
                browserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(browserIntent);
            } catch (Exception ignored) {}
        }
    }

    private class EdgeGestureListener implements View.OnTouchListener {
        private float startX, startY;
        private boolean isLongSwipe = false;
        private boolean swipeEngaged = false;
        private final Handler longHandler = new Handler(Looper.getMainLooper());
        private final String handleKey;
        private final int gravity;
        private final JSONObject actions;

        EdgeGestureListener(String key, int gravity, JSONObject actions) {
            this.handleKey = key;
            this.gravity = gravity;
            this.actions = actions;
        }

        private final Runnable longRunnable = () -> {
            if (!swipeEngaged) return;
            isLongSwipe = true;
            if (cfgHapLong > 0) triggerHaptic(cfgHapLong);
            if (feedbackView != null) feedbackView.setLongState(true);
        };

        @Override
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    startX = event.getRawX();
                    startY = event.getRawY();
                    lastEdgeTouchX = startX;
                    lastEdgeTouchY = startY;
                    isLongSwipe = false;
                    swipeEngaged = false;
                    return true;

                case MotionEvent.ACTION_MOVE: {
                    float curX = event.getRawX();
                    float curY = event.getRawY();
                    if (!swipeEngaged) {
                        float slop = 5f * realDm().density;
                        if (Math.hypot(curX - startX, curY - startY) >= slop) {
                            swipeEngaged = true;
                            if (cfgHapTouch > 0) triggerHaptic(cfgHapTouch);
                            longHandler.postDelayed(longRunnable, cfgLongMs);
                            if (feedbackView != null) {
                                setTransientHardwareLayer(feedbackView, true);
                                feedbackView.startCurve(startX, startY, gravity);
                                feedbackView.updateCurve(curX, curY);
                            }
                        }
                    } else if (feedbackView != null) {
                        feedbackView.updateCurve(curX, curY);
                    }
                    return true;
                }

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    longHandler.removeCallbacks(longRunnable);
                    if (feedbackView != null) {
                        feedbackView.clearCurve();
                        setTransientHardwareLayer(feedbackView, false);
                    }
                    float dx = event.getRawX() - startX;
                    float dy = event.getRawY() - startY;
                    evaluateSwipe(dx, dy, isLongSwipe);
                    return true;
            }
            return false;
        }

        private void evaluateSwipe(float dx, float dy, boolean isLong) {
            float dist = (float) Math.hypot(dx, dy);
            float minSwipe = (cfgMinSwipeDp * 0.85f) * realDm().density; // 15% tighter trigger for extreme fluidity
            int safeDirPct = Math.max(30, Math.min(100, cfgDirPct));
            float sideRatio = safeDirPct / 100f;
            float bottomRatio = Math.max(0.35f, Math.min(1.0f, sideRatio * (0.7f / 0.65f)));
            if (dist < minSwipe) return;

            String dir = "straight";
            if ((gravity & Gravity.BOTTOM) == Gravity.BOTTOM) {
                if (dx < -minSwipe * bottomRatio) dir = "up";
                else if (dx > minSwipe * bottomRatio) dir = "down";
            } else {
                if (dy < -minSwipe * sideRatio) dir = "up";
                else if (dy > minSwipe * sideRatio) dir = "down";
            }

            String gestureKey = (isLong ? "long_" : "short_") + dir;
            String action = getActionForGesture(gestureKey);
            if (cfgHapDone > 0) triggerHaptic(cfgHapDone);
            dispatchAction(action, gravity);
        }

        private String getActionForGesture(String gKey) {
            if (actions != null && actions.has(gKey)) {
                return actions.optString(gKey, "BACK");
            }
            switch (gKey) {
                case "short_straight": return "BACK";
                case "short_up": return "RECENTS";
                case "short_down": return "NOTIFICATIONS";
                case "long_straight": return "LAST_APP";
                case "long_up": return "QUICK_TOOLS";
                case "long_down": return "SCREENSHOT";
                default: return "BACK";
            }
        }
    }

    private void dispatchAction(String action, int gravity) {
        if ("BACK".equals(action)) {
            if (overlayImeActive) {
                hideAllOverlayIme();
                return;
            }
            if (clipPreviewOverlay != null) {
                hideClipPreviewImmediate();
                return;
            }
            if (appContextMenuOverlay != null) {
                closeFolderPopupAnimated();
                return;
            }
            if (floatingPanelOverlay != null && !isPanelPinned) {
                closeFloatingQuickPanel();
                return;
            }
        } else if ("HOME".equals(action) || "RECENTS".equals(action) || "LAST_APP".equals(action)) {
            hideAllOverlayIme();
            if (clipPreviewOverlay != null) hideClipPreviewImmediate();
            if (appContextMenuOverlay != null) removeAppContextMenuImmediate();
            if (floatingPanelOverlay != null && !isPanelPinned) closeFloatingQuickPanelImmediate();
        }
        if ("ALL_APPS".equals(action) || "FAVORITE_APPS".equals(action)) {
            currentTab = 0;
            showAppsDrawer(gravity, true);
            return;
        }
        if ("QUICK_TOOLS".equals(action) || "TOUCHPAD".equals(action)) {
            showFloatingQuickPanel(gravity);
            return;
        }
        if ("FLASHLIGHT".equals(action)) {
            toggleFlashlight();
            return;
        }
        if (GestureAccessibilityService.instance != null) {
            GestureAccessibilityService.instance.executeSystemAction(action);
        }
    }

    private void toggleFlashlight() {
        try {
            CameraManager cm = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
            String camId = cm.getCameraIdList()[0];
            torchOn = !torchOn;
            cm.setTorchMode(camId, torchOn);
        } catch (Exception ignored) {}
    }

    private void triggerHaptic(int ms) {
        if (vibrator == null) return;
        try {
            android.media.AudioAttributes aa = new android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_ALARM)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE), aa);
            } else {
                vibrator.vibrate(ms, aa);
            }
        } catch (Throwable t) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    vibrator.vibrate(ms);
                }
            } catch (Throwable ignored) {}
        }
    }

    private void removeAllViews() {
        removeTouchLockImmediate();
        if (!keepScreenOnActive) {
            removeKeepAwakeBadgeImmediate();
        }
        removeDockedBubbleImmediate();
        closeFloatingQuickPanel();
        for (View v : activeViews) {
            try {
                if (v != null) removeOverlayView(v);
            } catch (Exception ignored) {}
        }
        activeViews.clear();
        activeHandleSlots.clear();
        feedbackView = null;
    }

    private Runnable pendingRotateRunnable = null;
    private Runnable pendingRotateRetryRunnable = null;

    @Override
    public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Rotation: rebuild edge handles for the new screen size (guarded & retried if HyperOS metrics lag)
        try {
            if (pendingRotateRunnable != null) mainHandler.removeCallbacks(pendingRotateRunnable);
            if (pendingRotateRetryRunnable != null) mainHandler.removeCallbacks(pendingRotateRetryRunnable);
            final boolean wantLandscape = newConfig != null
                    && newConfig.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            dlog("rotate landscape=" + wantLandscape + " panelOpen=" + (floatingPanelOverlay != null));
            if (wantLandscape) mainHandler.postDelayed(this::showReportButton, 600);
            // قفل الدرج/اللوحة المفتوحة عند لف الشاشة عشان ما تفضلش بمقاسات الوضع القديم
            if (newConfig != null && floatingPanelOverlay != null && wantLandscape != drawerOpenedLandscape) {
                closeFloatingQuickPanelImmediate();
            }
            pendingRotateRunnable = () -> {
                try {
                    handlesBuilt = false;
                    setupHandles();
                    DisplayMetrics dm = realDm();
                    boolean gotLandscape = dm.widthPixels > dm.heightPixels;
                    if (newConfig != null && gotLandscape != wantLandscape) {
                        pendingRotateRetryRunnable = () -> {
                            try {
                                handlesBuilt = false;
                                setupHandles();
                            } catch (Throwable t) { CrashGuard.log("rotateRetry", t); }
                        };
                        mainHandler.postDelayed(pendingRotateRetryRunnable, 450);
                    }
                } catch (Throwable t) { CrashGuard.log("rotate", t); }
            };
            mainHandler.postDelayed(pendingRotateRunnable, 300);
        } catch (Throwable t) { CrashGuard.log("rotate0", t); }
    }

    @Override
    public void onDestroy() {
        if (liveInstance == this) liveInstance = null;
        try { android.content.ClipboardManager cmD = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE); if (cmD != null && clipListener != null) cmD.removePrimaryClipChangedListener(clipListener); } catch (Throwable ignored) {}
        super.onDestroy();
        instance = null;
        keepScreenOnActive = false;
        removeKeepAwakeBadgeImmediate();
        removeAllViews();
        try { if (appChangeReceiver != null) unregisterReceiver(appChangeReceiver); } catch (Throwable ignored) {}
        stopBankModeWatcher();
        try { if (bankModeUnlockReceiver != null) unregisterReceiver(bankModeUnlockReceiver); } catch (Throwable ignored) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && torchCallback != null) {
            try {
                CameraManager cmTorch = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
                if (cmTorch != null) cmTorch.unregisterTorchCallback(torchCallback);
            } catch (Throwable ignored) {}
        }
        try { if (appWidgetHost != null) appWidgetHost.stopListening(); } catch (Throwable ignored) {}
        bgExecutor.shutdownNow();
    }


}
