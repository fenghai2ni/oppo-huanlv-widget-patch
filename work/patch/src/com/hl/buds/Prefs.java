package com.hl.buds;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** 小组件配置与状态持久化 */
public final class Prefs {

    private static final String FILE = "hl_buds_widget";

    /** 小组件网格 / 通知展开态最多显示 6 个 */
    public static final int MAX_SHOW = 6;
    /** 通知折叠态显示 4 个 */
    public static final int MAX_COMPACT = 4;
    /** 下标上限 */
    public static final int MAX_INDEX = 15;

    /**
     * 默认模式表（实测 OPPO Enco 协议下标）：
     * 深度4 中度5 轻度6 智能7 通透8 自适应11 关闭3
     * 「关闭」默认作为桌面小组件右上角的角标按钮。
     */
    private static final String DEFAULT_ENTRIES =
            "深度降噪|4|1|0;中度降噪|5|1|0;轻度降噪|6|1|0;智能切换|7|1|0;"
            + "通透|8|1|0;自适应|11|1|0;关闭|3|1|1";

    /** 一个模式槽位 */
    public static final class Entry {
        public String label;
        public int index;       // -1 = 未设置
        public boolean enabled;
        public boolean corner;  // 显示在桌面小组件右上角

        public Entry(String label, int index, boolean enabled, boolean corner) {
            this.label = label;
            this.index = index;
            this.enabled = enabled;
            this.corner = corner;
        }
    }

    private Prefs() { }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    // ---------------- 模式表 ----------------

    public static List<Entry> entries(Context c) {
        return parse(sp(c).getString("entries", DEFAULT_ENTRIES));
    }

    /** 主模式（启用且非角标），按表内顺序 */
    public static List<Entry> mainEntries(Context c) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries(c)) {
            if (e.enabled && !e.corner) out.add(e);
        }
        return out;
    }

    /** 角标模式（桌面小组件右上角），没有则 null */
    public static Entry cornerEntry(Context c) {
        for (Entry e : entries(c)) {
            if (e.enabled && e.corner) return e;
        }
        return null;
    }

    public static void saveEntries(Context c, List<Entry> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            Entry e = list.get(i);
            if (i > 0) sb.append(';');
            sb.append(sanitize(e.label)).append('|').append(e.index)
              .append('|').append(e.enabled ? '1' : '0')
              .append('|').append(e.corner ? '1' : '0');
        }
        sp(c).edit().putString("entries", sb.toString()).apply();
    }

    /** 只允许一个角标 */
    public static void setCorner(Context c, int slot) {
        List<Entry> list = entries(c);
        for (int i = 0; i < list.size(); i++) {
            list.get(i).corner = (i == slot);
            if (i == slot) list.get(i).enabled = true;
        }
        saveEntries(c, list);
    }

    public static void resetEntries(Context c) {
        sp(c).edit().putString("entries", DEFAULT_ENTRIES).apply();
    }

    private static String sanitize(String s) {
        if (s == null || s.trim().isEmpty()) return "空";
        return s.replace(";", "").replace("|", "").trim();
    }

    private static List<Entry> parse(String raw) {
        List<Entry> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) raw = DEFAULT_ENTRIES;
        for (String part : raw.split(";")) {
            if (part.isEmpty()) continue;
            String[] f = part.split("\\|");
            if (f.length < 2) continue;
            String label = f[0].isEmpty() ? "空" : f[0];
            int index = toInt(f[1], -1);
            boolean enabled = f.length < 3 || "1".equals(f[2]);
            boolean corner = f.length >= 4 && "1".equals(f[3]);
            out.add(new Entry(label, index, enabled, corner));
        }
        if (out.isEmpty()) out = parse(DEFAULT_ENTRIES);
        return out;
    }

    private static int toInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    // ---------------- 上次模式 / 开关 ----------------

    public static int lastIndex(Context c) {
        return sp(c).getInt("last_index", -1);
    }

    public static void setLastIndex(Context c, int index) {
        sp(c).edit().putInt("last_index", index).apply();
    }

    public static boolean autoRestore(Context c) {
        return sp(c).getBoolean("auto_restore", true);
    }

    public static void setAutoRestore(Context c, boolean on) {
        sp(c).edit().putBoolean("auto_restore", on).apply();
    }

    /** 通知折叠态是否用两行布局（通知卡片较高的系统才放得下） */
    public static boolean notifyTwoRow(Context c) {
        return sp(c).getBoolean("notify_two_row", false);
    }

    public static void setNotifyTwoRow(Context c, boolean on) {
        sp(c).edit().putBoolean("notify_two_row", on).apply();
    }

    public static boolean notifyEnabled(Context c) {
        return sp(c).getBoolean("notify", true);
    }

    public static void setNotifyEnabled(Context c, boolean on) {
        sp(c).edit().putBoolean("notify", on).apply();
    }

    /** 配置格式版本 */
    public static void ensureCalVersion(Context c) {
        SharedPreferences p = sp(c);
        if (p.getInt("cal_ver", 0) >= 5) return;
        p.edit()
                .remove("map_0").remove("map_1").remove("map_2").remove("map_3")
                .remove("last_mode")
                .putString("entries", DEFAULT_ENTRIES)
                .putInt("cal_ver", 5)
                .apply();
    }
}
