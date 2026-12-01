package com.hl.buds;

import android.content.Context;

/** 通过资源名查 id，避免依赖重建后的 R 类 */
public final class Res {

    private Res() { }

    public static int id(Context c, String type, String name) {
        try {
            return c.getResources().getIdentifier(name, type, c.getPackageName());
        } catch (Throwable t) {
            return 0;
        }
    }

    public static int layout(Context c, String name) { return id(c, "layout", name); }
    public static int view(Context c, String name) { return id(c, "id", name); }
    public static int drawable(Context c, String name) { return id(c, "drawable", name); }
    public static int string(Context c, String name) { return id(c, "string", name); }
    public static int color(Context c, String name) { return id(c, "color", name); }
}
