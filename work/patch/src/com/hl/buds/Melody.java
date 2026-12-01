package com.hl.buds;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.util.Log;

import com.oplus.melody.btsdk.api.data.BatteryInfo;
import com.oplus.melody.btsdk.api.data.CurrentNoiseModeInfo;
import com.oplus.melody.btsdk.api.data.DeviceInfo;
import com.oplus.melody.btsdk.api.manager.DeviceInfoManager;

import java.util.ArrayList;
import java.util.List;

/**
 * 桥接欢律内部的 Melody SDK。
 * 运行在 com.heytap.headset 进程内，直接复用原 App 已建立的 SPP 通道。
 */
public final class Melody {

    private static final String TAG = "HLBuds";

    /** BluetoothService 的 param_id：设置当前降噪模式 */
    private static final int PARAM_SET_CURRENT_NOISE_MODE = 0x3f6;

    private Melody() { }

    private static DeviceInfoManager mgr() {
        try {
            return DeviceInfoManager.a.a;
        } catch (Throwable t) {
            Log.w(TAG, "DeviceInfoManager unavailable", t);
            return null;
        }
    }

    @SuppressLint("MissingPermission")
    private static BluetoothAdapter adapter(Context ctx) {
        try {
            BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
            return bm == null ? null : bm.getAdapter();
        } catch (Throwable t) {
            return null;
        }
    }

    /** 返回当前已连接的耳机 DeviceInfo，没有则 null（严格按 isConnected 判断，避免显示过期数据） */
    @SuppressLint("MissingPermission")
    public static DeviceInfo connected(Context ctx) {
        DeviceInfoManager m = mgr();
        if (m == null) return null;

        BluetoothAdapter ad = adapter(ctx);
        if (ad == null || !ad.isEnabled()) return null;

        List<String> macs = new ArrayList<>();
        try {
            for (BluetoothDevice d : ad.getBondedDevices()) {
                if (d != null && d.getAddress() != null) macs.add(d.getAddress());
            }
        } catch (Throwable t) {
            Log.w(TAG, "bondedDevices failed", t);
        }

        for (String mac : macs) {
            DeviceInfo di;
            try {
                di = m.f(mac);
            } catch (Throwable t) {
                continue;
            }
            if (di == null) continue;
            boolean on;
            try {
                on = di.isConnected();
            } catch (Throwable t) {
                on = false;
            }
            if (on) return di;
        }
        return null;
    }

    /** 当前降噪模式下标，未知返回 -1 */
    public static int currentModeIndex(DeviceInfo di) {
        if (di == null) return -1;
        try {
            CurrentNoiseModeInfo info = di.getCurrentNoiseModeInfo();
            if (info == null) return -1;
            return info.getCurrentNoiseReductionModeIndex();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 设备上报的模式协议类型（1/2/3/4/5），未知返回 -1。发送时必须回填同一个 type */
    public static int currentType(DeviceInfo di) {
        if (di == null) return -1;
        try {
            CurrentNoiseModeInfo info = di.getCurrentNoiseModeInfo();
            if (info == null) return -1;
            return info.getType();
        } catch (Throwable t) {
            return -1;
        }
    }

    /** 读取 bitmask 明细，用于校准页诊断 */
    public static String bits(DeviceInfo di, int max) {
        if (di == null) return "";
        try {
            CurrentNoiseModeInfo info = di.getCurrentNoiseModeInfo();
            if (info == null) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i <= max; i++) {
                sb.append(info.isNoiseReductionModeOpened(i) ? '1' : '0');
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /** 下发降噪模式。index 为设备协议下标，type 用 currentType() 读到的值 */
    public static boolean setMode(Context ctx, String mac, int index, int type) {
        if (mac == null || index < 0) return false;
        if (type <= 0) type = 1;
        try {
            CurrentNoiseModeInfo info = new CurrentNoiseModeInfo();
            info.setType(type);
            info.setCurrentNoiseReductionModeValue(index, true);

            android.content.Intent i = Wa.a.j(ctx, PARAM_SET_CURRENT_NOISE_MODE);
            if (i == null) return false;
            i.putExtra("param_address", mac);
            i.putExtra("param_current_noise_mode_info", info);
            Wa.a.N(ctx, i);
            Log.i(TAG, "setMode mac=" + mac + " index=" + index + " type=" + type);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "setMode failed", t);
            return false;
        }
    }

    /** 把电量列表规整为 [左, 右, 盒]；类型未知时按顺序填充 */
    private static BatteryInfo[] slots(DeviceInfo di) {
        BatteryInfo[] out = new BatteryInfo[3];
        if (di == null) return out;
        List list;
        try {
            list = di.getBatteryInfo();
        } catch (Throwable t) {
            return out;
        }
        if (list == null) return out;

        int seq = 0;
        for (Object o : list) {
            if (!(o instanceof BatteryInfo)) continue;
            BatteryInfo b = (BatteryInfo) o;
            int slot;
            switch (b.mDeviceType) {
                case 1: slot = 0; break;
                case 2: slot = 1; break;
                case 3: slot = 2; break;
                default: slot = -1; break;
            }
            if (slot < 0 || out[slot] != null) {
                // 类型不认识，或该槽已占用：按出现顺序兜底
                while (seq < 3 && out[seq] != null) seq++;
                if (seq >= 3) continue;
                slot = seq;
            }
            out[slot] = b;
        }
        return out;
    }

    /** 读取三路电量：[左, 右, 盒]，缺失为 -1 */
    public static int[] battery(DeviceInfo di) {
        int[] out = new int[]{-1, -1, -1};
        BatteryInfo[] s = slots(di);
        for (int i = 0; i < 3; i++) {
            if (s[i] != null) out[i] = s[i].mLevel;
        }
        return out;
    }

    public static boolean[] charging(DeviceInfo di) {
        boolean[] out = new boolean[]{false, false, false};
        BatteryInfo[] s = slots(di);
        for (int i = 0; i < 3; i++) {
            if (s[i] != null) out[i] = s[i].mCharging != 0;
        }
        return out;
    }

    public static String name(DeviceInfo di) {
        if (di == null) return "";
        try {
            String n = di.getDeviceName();
            return n == null ? "" : n;
        } catch (Throwable t) {
            return "";
        }
    }

    public static String mac(DeviceInfo di) {
        if (di == null) return null;
        try {
            return di.getDeviceAddress();
        } catch (Throwable t) {
            return null;
        }
    }
}
