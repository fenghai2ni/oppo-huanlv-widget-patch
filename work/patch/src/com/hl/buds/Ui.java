package com.hl.buds;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.widget.RemoteViews;

import com.oplus.melody.btsdk.api.data.DeviceInfo;

import java.util.List;

/** 统一构建小组件与通知的 RemoteViews */
public final class Ui {

    private Ui() { }

    public static RemoteViews build(Context c, int layoutId) {
        return build(c, layoutId, Prefs.MAX_SHOW);
    }

    /**
     * @param maxButtons 该布局最多放几个网格模式按钮（折叠通知 4，小组件/展开通知 6）
     */
    public static RemoteViews build(Context c, int layoutId, int maxButtons) {
        RemoteViews rv = new RemoteViews(c.getPackageName(), layoutId);

        DeviceInfo di = Melody.connected(c);
        boolean connected = Melody.mac(di) != null;
        int[] bat = Melody.battery(di);
        boolean[] chg = Melody.charging(di);
        String name = Melody.name(di);
        int idx = Melody.currentModeIndex(di);

        // ---- 顶部信息 ----
        int idName = Res.view(c, "hl_name");
        if (idName != 0) {
            String title = connected ? (name.isEmpty() ? "已连接" : name) : "耳机未连接";
            rv.setTextViewText(idName, title);
        }

        boolean compact = (maxButtons == Prefs.MAX_COMPACT);
        int[] slotIds = {Res.view(c, "hl_bat_l"), Res.view(c, "hl_bat_r"), Res.view(c, "hl_bat_c")};
        String[] slotTags = {"左", "右", "盒"};
        for (int i = 0; i < 3; i++) {
            if (slotIds[i] == 0) continue;
            String text;
            if (!connected || bat[i] < 0) {
                text = compact ? slotTags[i] + "--" : slotTags[i] + " --";
            } else if (compact) {
                text = slotTags[i] + bat[i] + (chg[i] ? "⚡" : "");
            } else {
                text = slotTags[i] + " " + bat[i] + "%" + (chg[i] ? "⚡" : "");
            }
            rv.setTextViewText(slotIds[i], text);
        }

        int idStatus = Res.view(c, "hl_status");
        if (idStatus != 0) {
            rv.setTextViewText(idStatus, statusText(c, connected, idx));
        }

        // ---- 角标按钮（仅桌面小组件有）----
        int idCorner = Res.view(c, "hl_btn_corner");
        if (idCorner != 0) {
            Prefs.Entry corner = Prefs.cornerEntry(c);
            if (corner == null) {
                rv.setViewVisibility(idCorner, View.GONE);
            } else {
                rv.setViewVisibility(idCorner, View.VISIBLE);
                bindButton(c, rv, idCorner, corner, idx, -1, false);
            }
        }

        // ---- 网格按钮 ----
        List<Prefs.Entry> entries = Prefs.mainEntries(c);
        for (int i = 0; i < maxButtons; i++) {
            int id = Res.view(c, "hl_btn_" + i);
            if (id == 0) continue;
            if (i >= entries.size()) {
                rv.setViewVisibility(id, View.GONE);
                continue;
            }
            rv.setViewVisibility(id, View.VISIBLE);
            bindButton(c, rv, id, entries.get(i), idx, i, compact);
        }

        int idRoute = Res.view(c, "hl_btn_route");
        if (idRoute != 0) {
            rv.setOnClickPendingIntent(idRoute, routeIntent(c));
        }

        int idRefresh = Res.view(c, "hl_refresh");
        if (idRefresh != 0) {
            rv.setOnClickPendingIntent(idRefresh, refreshIntent(c));
        }
        int idRoot = Res.view(c, "hl_root");
        if (idRoot != 0) {
            rv.setOnClickPendingIntent(idRoot, openIntent(c));
        }
        return rv;
    }

    private static void bindButton(Context c, RemoteViews rv, int viewId,
                                   Prefs.Entry e, int currentIdx, int slot,
                                   boolean compact) {
        boolean active = (e.index >= 0 && e.index == currentIdx);
        rv.setTextViewText(viewId, wrapLabel(e.label, compact));

        int bgOn = Res.drawable(c, "hl_btn_on");
        int bgOff = Res.drawable(c, "hl_btn_off");
        if (bgOn != 0 && bgOff != 0) {
            rv.setInt(viewId, "setBackgroundResource", active ? bgOn : bgOff);
        }
        int colOn = Res.color(c, "hl_accent");
        int colOff = Res.color(c, "hl_text_dim");
        int colOff2 = Res.color(c, "hl_text_off");
        if (colOn != 0 && colOff != 0) {
            int col = active ? colOn : (e.index < 0 && colOff2 != 0 ? colOff2 : colOff);
            rv.setTextColor(viewId, col);
        }
        rv.setOnClickPendingIntent(viewId, modeIntent(c, slot, e.index));
    }

    /** 紧凑布局里按钮很窄：超过两个字就断成两行（每行两个字） */
    private static String wrapLabel(String label, boolean compact) {
        if (!compact || label == null) return label;
        if (label.length() <= 2) return label;
        return label.substring(0, 2) + "\n" + label.substring(2);
    }

    private static String statusText(Context c, boolean connected, int idx) {
        if (!connected) return "未连接 · 点此设置";
        if (idx < 0) return "读不到当前模式";
        for (Prefs.Entry e : Prefs.entries(c)) {
            if (e.index >= 0 && e.index == idx) return "当前：" + e.label;
        }
        return "当前：下标 " + idx;
    }

    /** 当前状态指纹，用来判断要不要刷新界面 */
    public static String stateSignature(Context c) {
        DeviceInfo di = Melody.connected(c);
        if (di == null) return "off";
        int[] b = Melody.battery(di);
        boolean[] ch = Melody.charging(di);
        return "on|" + Melody.name(di)
                + "|" + b[0] + "," + b[1] + "," + b[2]
                + "|" + (ch[0] ? 1 : 0) + (ch[1] ? 1 : 0) + (ch[2] ? 1 : 0)
                + "|" + Melody.currentModeIndex(di);
    }

    private static PendingIntent modeIntent(Context c, int slot, int index) {
        Intent i = new Intent(c, ActionReceiver.class);
        i.setAction(ActionReceiver.ACTION_SET_MODE);
        i.putExtra("slot", slot);
        i.putExtra("index", index);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 100 + (slot < 0 ? 90 : slot), i, flags);
    }

    private static PendingIntent routeIntent(Context c) {
        Intent i = new Intent(c, ActionReceiver.class);
        i.setAction(ActionReceiver.ACTION_ROUTE);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 400, i, flags);
    }

    private static PendingIntent refreshIntent(Context c) {
        Intent i = new Intent(c, ActionReceiver.class);
        i.setAction(ActionReceiver.ACTION_REFRESH);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, 200, i, flags);
    }

    private static PendingIntent openIntent(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(c, 201, i, flags);
    }

    /** 安排一个 60 秒的兜底刷新，保证小组件不依赖服务存活也能更新 */
    public static void scheduleTick(Context c) {
        try {
            android.app.AlarmManager am =
                    (android.app.AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, ActionReceiver.class);
            i.setAction(ActionReceiver.ACTION_TICK);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, 300, i, flags);
            am.setInexactRepeating(android.app.AlarmManager.ELAPSED_REALTIME,
                    android.os.SystemClock.elapsedRealtime() + 60_000L,
                    60_000L, pi);
        } catch (Throwable ignored) { }
    }

    /** 把当前状态推给所有小组件与通知 */
    public static void refreshAll(Context c) {
        try {
            WidgetProvider.updateAll(c);
        } catch (Throwable ignored) { }
        try {
            ControlService.poke(c);
        } catch (Throwable ignored) { }
    }
}
