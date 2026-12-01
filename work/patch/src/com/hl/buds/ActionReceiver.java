package com.hl.buds;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.widget.Toast;

import com.oplus.melody.btsdk.api.data.DeviceInfo;

/** 小组件/通知按钮点击、蓝牙连接事件、开机事件的统一入口 */
public class ActionReceiver extends BroadcastReceiver {

    private static final String TAG = "HLBuds";

    public static final String ACTION_SET_MODE = "com.hl.buds.SET_MODE";
    public static final String ACTION_REFRESH = "com.hl.buds.REFRESH";
    public static final String ACTION_TICK = "com.hl.buds.TICK";
    public static final String ACTION_ROUTE = "com.hl.buds.ROUTE";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (action == null) return;
        final Context app = context.getApplicationContext();

        switch (action) {
            case ACTION_SET_MODE: {
                final int index = intent.getIntExtra("index", -1);
                if (index < 0) {
                    Log.w(TAG, "SET_MODE: 该槽位未配置下标，忽略");
                    return;
                }
                // 用户主动操作，取消"锁定恢复"，别和用户打架
                ControlService.cancelRestore(app);
                final PendingResult pr = goAsync();
                new Thread(new Runnable() {
                    @Override public void run() {
                        boolean ok = false;
                        for (int i = 0; i < 8 && !ok; i++) {
                            ok = applyIndex(app, index);
                            if (!ok) sleep(500);
                        }
                        Log.i(TAG, "SET_MODE index=" + index + " ok=" + ok);
                        Ui.refreshAll(app);
                        sleep(900);
                        Ui.refreshAll(app);
                        pr.finish();
                    }
                }).start();
                break;
            }
            case ACTION_REFRESH:
                Ui.refreshAll(app);
                break;
            case ACTION_ROUTE: {
                final PendingResult pr = goAsync();
                final Context ctx = app;
                String mac = Melody.mac(Melody.connected(ctx));
                AudioRoute.switchTo(ctx, mac, new AudioRoute.Cb() {
                    @Override public void onResult(boolean ok, String msg) {
                        try {
                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
                        } catch (Throwable ignored) { }
                        pr.finish();
                    }
                });
                break;
            }
            case ACTION_TICK:
                // 定时兜底刷新：保证桌面小组件即使在服务没跑时也能跟上状态
                Ui.refreshAll(app);
                ControlService.ensureRunning(app);
                break;
            case BluetoothDevice.ACTION_ACL_CONNECTED:
                Log.i(TAG, "ACL_CONNECTED");
                if (Prefs.notifyEnabled(app)) {
                    ControlService.startForConnect(app);
                } else {
                    // 通知关掉时服务不跑，退化成一次性守候
                    final PendingResult pr = goAsync();
                    new Thread(new Runnable() {
                        @Override public void run() {
                            legacyRestore(app);
                            pr.finish();
                        }
                    }).start();
                }
                Ui.refreshAll(app);
                break;
            case BluetoothDevice.ACTION_ACL_DISCONNECTED:
                Log.i(TAG, "ACL_DISCONNECTED");
                Ui.refreshAll(app);
                break;
            case Intent.ACTION_BOOT_COMPLETED:
            case Intent.ACTION_MY_PACKAGE_REPLACED:
                Log.i(TAG, "boot / replaced");
                Ui.refreshAll(app);
                break;
            default:
                break;
        }
    }

    /** 通知关闭时的兜底：连上后守候约 40 秒，发现模式被改掉就纠正 */
    private static void legacyRestore(Context c) {
        if (!Prefs.autoRestore(c)) return;
        int target = Prefs.lastIndex(c);
        if (target < 0) return;

        int attempts = 0;
        int stable = 0;
        int settle = 0;
        for (int i = 0; i < 26; i++) {          // 26 * 1.5s ≈ 40s
            sleep(1500);
            int cur = Melody.currentModeIndex(Melody.connected(c));
            if (cur < 0) continue;
            if (cur == target) {
                stable++;
                settle = 0;
                if (stable >= 4) return;
                continue;
            }
            stable = 0;
            settle++;
            if (settle >= 2 && attempts < 5) {
                settle = 0;
                attempts++;
                applyIndex(c, target);
            }
        }
    }

    /** 下发一个协议下标（就是模式表里配置的那个值） */
    public static boolean applyIndex(Context c, int index) {
        if (index < 0) return false;
        DeviceInfo di = Melody.connected(c);
        String mac = Melody.mac(di);
        if (mac == null) return false;
        int type = Melody.currentType(di);
        boolean ok = Melody.setMode(c, mac, index, type);
        if (ok) Prefs.setLastIndex(c, index);
        Log.i(TAG, "applyIndex " + index + " type " + type + " ok=" + ok);
        return ok;
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }
}
