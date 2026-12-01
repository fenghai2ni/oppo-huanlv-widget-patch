package com.hl.buds;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** 桌面小组件 */
public class WidgetProvider extends AppWidgetProvider {

    @Override
    public void onEnabled(Context context) {
        super.onEnabled(context);
        ControlService.ensureRunning(context.getApplicationContext());
        Ui.scheduleTick(context.getApplicationContext());
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager mgr, int[] ids) {
        Context c = context.getApplicationContext();
        int layout = Res.layout(c, "hl_widget");
        if (layout == 0) return;
        for (int id : ids) {
            RemoteViews rv = Ui.build(c, layout);
            mgr.updateAppWidget(id, rv);
        }
        // 顺手把轮询服务拉起来，这样 App 里改了模式小组件也能跟上
        ControlService.ensureRunning(c);
        Ui.scheduleTick(c);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
    }

    /** 刷新全部已放置的小组件 */
    public static void updateAll(Context c) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(c);
            ComponentName cn = new ComponentName(c, WidgetProvider.class);
            int[] ids = mgr.getAppWidgetIds(cn);
            if (ids == null || ids.length == 0) return;
            int layout = Res.layout(c, "hl_widget");
            if (layout == 0) return;
            for (int id : ids) {
                mgr.updateAppWidget(id, Ui.build(c, layout));
            }
        } catch (Throwable ignored) { }
    }
}
