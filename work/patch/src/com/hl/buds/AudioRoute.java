package com.hl.buds;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;

import java.lang.reflect.Method;

/**
 * 把音频播放切回指定蓝牙设备。
 *
 * Android 没有给第三方 App 提供切换音频输出的公开接口，只能反射调用
 * BluetoothA2dp 的隐藏方法。是否成功取决于系统是否放行（部分 ROM 会拦）。
 * 失败时会退化成「重新连接该设备」，再失败就提示用户去系统设置里切。
 */
public final class AudioRoute {

    private static final String TAG = "HLBuds";

    public interface Cb {
        void onResult(boolean ok, String msg);
    }

    private AudioRoute() { }

    public static void switchTo(final Context c, final String mac, final Cb cb) {
        if (mac == null) {
            post(cb, false, "耳机未连接");
            return;
        }
        BluetoothManager bm = (BluetoothManager) c.getSystemService(Context.BLUETOOTH_SERVICE);
        final BluetoothAdapter ad = bm == null ? null : bm.getAdapter();
        if (ad == null || !ad.isEnabled()) {
            post(cb, false, "蓝牙未开启");
            return;
        }

        try {
            ad.getProfileProxy(c, new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    boolean ok = false;
                    String msg = "系统不允许切换，请到蓝牙设置里手动选";
                    try {
                        BluetoothDevice dev = ad.getRemoteDevice(mac);

                        // 1) 首选：直接设成活动设备
                        try {
                            Method m = proxy.getClass().getMethod(
                                    "setActiveDevice", BluetoothDevice.class);
                            Object r = m.invoke(proxy, dev);
                            ok = (r instanceof Boolean) && (Boolean) r;
                            if (ok) msg = "已切回耳机播放";
                            else Log.w(TAG, "setActiveDevice returned " + r);
                        } catch (Throwable t) {
                            Log.w(TAG, "setActiveDevice unavailable", t);
                        }

                        // 2) 退一步：重新连一次，多数系统会把最后连上的设为活动设备
                        if (!ok) {
                            try {
                                Method m = proxy.getClass().getMethod(
                                        "connect", BluetoothDevice.class);
                                Object r = m.invoke(proxy, dev);
                                ok = (r instanceof Boolean) && (Boolean) r;
                                if (ok) msg = "正在重新连接耳机…";
                            } catch (Throwable t) {
                                Log.w(TAG, "connect unavailable", t);
                            }
                        }
                    } catch (Throwable t) {
                        Log.w(TAG, "switch route failed", t);
                    } finally {
                        try { ad.closeProfileProxy(profile, proxy); } catch (Throwable ignored) { }
                    }
                    post(cb, ok, msg);
                }

                @Override public void onServiceDisconnected(int profile) { }
            }, BluetoothProfile.A2DP);
        } catch (Throwable t) {
            Log.w(TAG, "getProfileProxy failed", t);
            post(cb, false, "无法访问蓝牙 A2DP");
        }
    }

    public static void openBtSettings(Context c) {
        try {
            Intent i = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable t) {
            Log.w(TAG, "open bt settings failed", t);
        }
    }

    private static void post(final Cb cb, final boolean ok, final String msg) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override public void run() {
                if (cb != null) cb.onResult(ok, msg);
            }
        });
    }
}
