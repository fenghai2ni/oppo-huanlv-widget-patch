package com.hl.buds;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.RemoteViews;

/**
 * 常驻通知 + 秒级状态轮询。
 * 同时负责「连接后锁定上次模式」：连接后一段时间内持续盯着，被 App 自己改掉就纠正回来。
 */
public class ControlService extends Service {

    private static final String TAG = "HLBuds";
    private static final String CHANNEL = "hl_buds";
    private static final int NOTIF_ID = 0x484C01;

    private static final long TICK_ON = 2_000L;     // 已连接：2 秒
    private static final long TICK_OFF = 5_000L;    // 未连接：5 秒

    /** 连接后守候多久，以及最多纠正几次 */
    private static final long RESTORE_WINDOW = 90_000L;
    private static final int RESTORE_MAX_ATTEMPTS = 6;
    private static final int RESTORE_STABLE_TICKS = 4;   // 稳定 ~8 秒算收工
    private static final int RESTORE_SETTLE_TICKS = 2;   // 观察到变化后等 ~4 秒再纠正

    public static final String EXTRA_FROM_CONNECT = "from_connect";

    private static volatile ControlService sInstance;

    private final Handler mHandler = new Handler(Looper.getMainLooper());

    private String mLastSig;
    private boolean mLastConnected;

    private int mTarget = -1;
    private long mDeadline;
    private int mAttempts;
    private int mStable;
    private int mSettle;

    private final Runnable mTick = new Runnable() {
        @Override public void run() {
            step();
            mHandler.postDelayed(this, mLastConnected ? TICK_ON : TICK_OFF);
        }
    };

    // ---------------- 对外 ----------------

    /** 服务未运行时静默忽略 */
    public static void poke(Context c) {
        final ControlService inst = sInstance;
        if (inst != null) {
            inst.mHandler.post(new Runnable() {
                @Override public void run() { inst.forcePush(); }
            });
        }
    }

    /** 用户手动切了模式：取消正在进行的"锁定恢复"，别和用户打架 */
    public static void cancelRestore(Context c) {
        ControlService inst = sInstance;
        if (inst != null) inst.mTarget = -1;
    }

    public static void startForConnect(Context c) {
        try {
            Intent i = new Intent(c, ControlService.class);
            i.putExtra(EXTRA_FROM_CONNECT, true);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            Log.w(TAG, "startForConnect failed", t);
        }
    }

    /** 保证服务在跑（小组件/设置页会调），已经在跑就只刷新一次 */
    public static void ensureRunning(Context c) {
        if (!Prefs.notifyEnabled(c)) return;
        if (sInstance != null) {
            poke(c);
            return;
        }
        try {
            Intent i = new Intent(c, ControlService.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            Log.w(TAG, "ensureRunning failed", t);
        }
    }

    // ---------------- 生命周期 ----------------

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Prefs.notifyEnabled(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        startForegroundSafe();

        if (intent != null && intent.getBooleanExtra(EXTRA_FROM_CONNECT, false)) {
            mLastConnected = true;
            beginRestore();
        }

        mHandler.removeCallbacks(mTick);
        mHandler.post(mTick);
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        sInstance = null;
        mHandler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    // ---------------- 主循环 ----------------

    private void step() {
        boolean connected = Melody.connected(this) != null;

        if (connected && !mLastConnected) {
            Log.i(TAG, "edge: connected");
            beginRestore();
        } else if (!connected && mLastConnected) {
            Log.i(TAG, "edge: disconnected");
            mTarget = -1;
        }
        mLastConnected = connected;

        String sig = Ui.stateSignature(this);
        if (!sig.equals(mLastSig)) {
            mLastSig = sig;
            push();
        }

        restoreStep();
    }

    private void beginRestore() {
        mTarget = -1;
        mAttempts = 0;
        mStable = 0;
        mSettle = 0;
        if (!Prefs.autoRestore(this)) return;
        int t = Prefs.lastIndex(this);
        if (t < 0) return;
        mTarget = t;
        mDeadline = SystemClock.elapsedRealtime() + RESTORE_WINDOW;
        Log.i(TAG, "restore armed: target=" + t);
    }

    /**
     * 连接后 App 自己会先切关闭、佩戴后切通透，所以这里不是"发一次就走"，
     * 而是持续盯着：发现模式被别人改掉，等它稳定几秒后纠正回来。
     */
    private void restoreStep() {
        if (mTarget < 0) return;
        if (SystemClock.elapsedRealtime() > mDeadline || mAttempts >= RESTORE_MAX_ATTEMPTS) {
            Log.i(TAG, "restore window closed, attempts=" + mAttempts);
            mTarget = -1;
            return;
        }
        int cur = Melody.currentModeIndex(Melody.connected(this));
        if (cur < 0) return;

        if (cur == mTarget) {
            mStable++;
            mSettle = 0;
            if (mStable >= RESTORE_STABLE_TICKS) {
                Log.i(TAG, "restore settled at " + mTarget);
                mTarget = -1;
            }
            return;
        }
        mStable = 0;
        mSettle++;
        if (mSettle >= RESTORE_SETTLE_TICKS) {
            mSettle = 0;
            mAttempts++;
            boolean ok = ActionReceiver.applyIndex(this, mTarget);
            Log.i(TAG, "restore push #" + mAttempts + " -> " + mTarget + " ok=" + ok);
        }
    }

    // ---------------- 通知 ----------------

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL, "耳机控制", NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        ch.setSound(null, null);
        ch.enableVibration(false);
        nm.createNotificationChannel(ch);
    }

    private void startForegroundSafe() {
        try {
            Notification n = buildNotification();
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, n,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Throwable t) {
            Log.e(TAG, "startForeground failed", t);
        }
    }

    private void push() {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.notify(NOTIF_ID, buildNotification());
        } catch (Throwable t) {
            Log.w(TAG, "notify failed", t);
        }
        WidgetProvider.updateAll(this);
    }

    private void forcePush() {
        mLastSig = Ui.stateSignature(this);
        push();
    }

    private Notification buildNotification() {
        String compactName = Prefs.notifyTwoRow(this) ? "hl_notify_2row" : "hl_notify";
        int smallLayout = Res.layout(this, compactName);
        if (smallLayout == 0) smallLayout = Res.layout(this, "hl_notify");
        int bigLayout = Res.layout(this, "hl_notify_big");
        RemoteViews rvSmall = smallLayout != 0 ? Ui.build(this, smallLayout, Prefs.MAX_COMPACT) : null;
        RemoteViews rvBig = bigLayout != 0 ? Ui.build(this, bigLayout, Prefs.MAX_SHOW) : null;

        Intent open = new Intent(this, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent content = PendingIntent.getActivity(this, 300, open, piFlags);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        int small = Res.drawable(this, "hl_ic");
        b.setSmallIcon(small != 0 ? small : android.R.drawable.stat_sys_headset)
                .setContentTitle("耳机控制")
                .setOngoing(true)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setContentIntent(content)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setPriority(Notification.PRIORITY_LOW);
        if (rvSmall != null) {
            b.setCustomContentView(rvSmall);
            b.setStyle(new Notification.DecoratedCustomViewStyle());
        }
        if (rvBig != null) {
            b.setCustomBigContentView(rvBig);
        }
        return b.build();
    }
}
