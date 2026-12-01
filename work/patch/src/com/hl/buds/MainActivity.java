package com.hl.buds;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.oplus.melody.btsdk.api.data.DeviceInfo;

import java.util.ArrayList;
import java.util.List;

/** 状态页 + 模式表配置 */
public class MainActivity extends Activity {

    private TextView mDevName;
    private TextView mDevBattery;
    private TextView mDevMode;
    private LinearLayout mDiagBox;
    private LinearLayout mSwitchBox;
    private TextView mTableHint;
    private LinearLayout mSlotBox;
    private Switch mAutoSwitch;
    private Switch mNotifSwitch;
    private Switch mTwoRowSwitch;

    private static final int C_TITLE = Color.parseColor("#12161C");
    private static final int C_TEXT = Color.parseColor("#333A42");
    private static final int C_DIM = Color.parseColor("#8A9099");
    private static final int C_OFF = Color.parseColor("#C4C8CE");
    private static final int C_ACCENT = Color.parseColor("#2F6BFF");
    private static final int C_WARN = Color.parseColor("#E5484D");
    private static final int C_SWITCH_OFF = Color.parseColor("#B9BEC6");
    private static final int C_TRACK_OFF = Color.parseColor("#33000000");
    private static final int C_TRACK_ON = Color.parseColor("#552F6BFF");

    private static final int ROW_H = 42;

    private boolean mDragging;
    private String mRowSig;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mPoll = new Runnable() {
        @Override public void run() {
            if (!mDragging) render();
            mHandler.postDelayed(this, 1500);
        }
    };

    /** 弹窗按钮动作 */
    private interface Act { void run(); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Prefs.ensureCalVersion(this);
        setupWindow();
        setContentView(buildUi());
        applyStatusBarIcons();
        askNotifyPermission();
        ControlService.ensureRunning(this);
        Ui.scheduleTick(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyStatusBarIcons();
        render();
        mHandler.removeCallbacks(mPoll);
        mHandler.postDelayed(mPoll, 1500);
        Ui.refreshAll(this);
    }

    @Override
    protected void onPause() {
        mHandler.removeCallbacks(mPoll);
        super.onPause();
    }

    /** targetSdk 35+ 强制 edge-to-edge，需要自己处理状态栏 */
    private void setupWindow() {
        try {
            Window w = getWindow();
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
            } else {
                w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS);
                w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                w.setStatusBarColor(Color.parseColor("#F4F6F9"));
            }
        } catch (Throwable ignored) { }
    }

    /** 状态栏图标改深色（浅底上看不清就是这个没生效） */
    private void applyStatusBarIcons() {
        try {
            Window w = getWindow();
            if (Build.VERSION.SDK_INT >= 30) {
                android.view.WindowInsetsController c = w.getInsetsController();
                if (c != null) {
                    c.setSystemBarsAppearance(
                            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS,
                            android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);
                }
            } else if (Build.VERSION.SDK_INT >= 23) {
                View dv = w.getDecorView();
                dv.setSystemUiVisibility(dv.getSystemUiVisibility()
                        | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            }
        } catch (Throwable ignored) { }
    }

    private int statusBarHeightPx() {
        try {
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) {
                int h = getResources().getDimensionPixelSize(id);
                if (h > 0) return h;
            }
        } catch (Throwable ignored) { }
        return dp(24);
    }

    /** 把状态栏高度作为顶部内边距，蓝条才会落在时间栏下方 */
    private void applyTopInset(final View target) {
        if (Build.VERSION.SDK_INT >= 30) {
            // 先用资源高度兜底，避免 insets 回调还没来之前内容顶到状态栏
            target.setPadding(0, statusBarHeightPx(), 0, 0);
        }
        target.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = 0;
                if (Build.VERSION.SDK_INT >= 30) {
                    top = insets.getInsets(WindowInsets.Type.statusBars()).top;
                } else {
                    top = insets.getSystemWindowInsetTop();
                }
                if (top > 0) v.setPadding(0, top, 0, 0);
                return insets;
            }
        });
    }

    // ---------------- 权限 / 跳转 ----------------

    private void askNotifyPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }

    private void openOriginalApp() {
        try {
            Intent i = new Intent();
            i.setClassName(this, "com.heytap.headset.component.startup.StartupActivity");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            Toast.makeText(this, "打不开欢律主界面：" + t, Toast.LENGTH_LONG).show();
        }
    }

    // ---------------- 界面骨架 ----------------

    private View buildUi() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(Color.parseColor("#F4F6F9"));

        // 顶部蓝色横条
        View bar = new View(this);
        bar.setBackgroundColor(C_ACCENT);
        outer.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(22), dp(18), dp(36));
        sv.addView(root);
        outer.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        applyTopInset(outer);

        TextView title = new TextView(this);
        title.setText("欢律小组件");
        title.setTextSize(24);
        title.setTextColor(C_TITLE);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("桌面小组件与通知栏的耳机模式控制");
        sub.setTextSize(12);
        sub.setTextColor(C_DIM);
        sub.setPadding(0, dp(4), 0, dp(2));
        root.addView(sub);

        // ===== 当前设备 =====
        LinearLayout devCard = card();
        root.addView(devCard);

        LinearLayout devHead = new LinearLayout(this);
        devHead.setOrientation(LinearLayout.HORIZONTAL);
        devHead.setGravity(Gravity.CENTER_VERTICAL);
        devCard.addView(devHead);

        TextView devTitle = new TextView(this);
        devTitle.setText("当前设备");
        devTitle.setTextSize(13);
        devTitle.setTextColor(C_DIM);
        devHead.addView(devTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView openApp = new TextView(this);
        openApp.setText("打开欢律");
        openApp.setTextSize(11);
        openApp.setGravity(Gravity.CENTER);
        openApp.setTextColor(C_ACCENT);
        openApp.setBackgroundResource(Res.drawable(this, "hl_chip"));
        openApp.setPadding(dp(14), 0, dp(14), 0);
        openApp.setMinWidth(dp(76));
        openApp.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openOriginalApp(); }
        });
        devHead.addView(openApp, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(30)));

        mDevName = new TextView(this);
        mDevName.setTextSize(18);
        mDevName.setTextColor(C_TITLE);
        mDevName.setTypeface(null, Typeface.BOLD);
        mDevName.setPadding(0, dp(10), 0, dp(2));
        devCard.addView(mDevName);

        mDevBattery = new TextView(this);
        mDevBattery.setTextSize(12);
        mDevBattery.setTextColor(C_TEXT);
        mDevBattery.setPadding(0, dp(2), 0, 0);
        devCard.addView(mDevBattery);

        mDevMode = new TextView(this);
        mDevMode.setTextSize(12);
        mDevMode.setTextColor(C_ACCENT);
        mDevMode.setPadding(0, dp(6), 0, 0);
        devCard.addView(mDevMode);

        TextView route = new TextView(this);
        route.setText("切回耳机播放");
        route.setTextSize(12);
        route.setGravity(Gravity.CENTER);
        route.setTextColor(C_ACCENT);
        route.setBackgroundResource(Res.drawable(this, "hl_btn_ghost"));
        route.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                String mac = Melody.mac(Melody.connected(MainActivity.this));
                AudioRoute.switchTo(MainActivity.this, mac, new AudioRoute.Cb() {
                    @Override public void onResult(boolean ok, String msg) {
                        Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
        LinearLayout.LayoutParams routeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
        routeLp.topMargin = dp(10);
        devCard.addView(route, routeLp);

        mDiagBox = new LinearLayout(this);
        mDiagBox.setOrientation(LinearLayout.VERTICAL);
        mDiagBox.setPadding(0, dp(10), 0, 0);
        devCard.addView(mDiagBox);

        // ===== 模式切换 =====
        LinearLayout quickCard = card();
        root.addView(quickCard);
        quickCard.addView(sectionLabel("模式切换"));

        TextView quickTip = new TextView(this);
        quickTip.setText("点一下立即下发");
        quickTip.setTextSize(10);
        quickTip.setTextColor(C_OFF);
        quickTip.setPadding(0, dp(2), 0, dp(8));
        quickCard.addView(quickTip);

        mSwitchBox = new LinearLayout(this);
        mSwitchBox.setOrientation(LinearLayout.VERTICAL);
        quickCard.addView(mSwitchBox);

        // ===== 模式表 =====
        LinearLayout tableCard = card();
        root.addView(tableCard);

        LinearLayout tableHead = new LinearLayout(this);
        tableHead.setOrientation(LinearLayout.HORIZONTAL);
        tableHead.setGravity(Gravity.CENTER_VERTICAL);
        tableCard.addView(tableHead);

        TextView tableTitle = new TextView(this);
        tableTitle.setText("模式表");
        tableTitle.setTextSize(13);
        tableTitle.setTextColor(C_DIM);
        tableHead.addView(tableTitle, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        mTableHint = new TextView(this);
        mTableHint.setTextSize(11);
        mTableHint.setTextColor(C_DIM);
        tableHead.addView(mTableHint);

        TextView tableTip = new TextView(this);
        tableTip.setText("按住 ☰ 拖动排序　点名称改名　点下标校准　圆圈控制显示");
        tableTip.setTextSize(10);
        tableTip.setTextColor(C_OFF);
        tableTip.setPadding(0, dp(6), 0, dp(4));
        tableCard.addView(tableTip);

        mSlotBox = new LinearLayout(this);
        mSlotBox.setOrientation(LinearLayout.VERTICAL);
        tableCard.addView(mSlotBox);

        TextView reset = new TextView(this);
        reset.setText("恢复默认模式表");
        reset.setTextSize(12);
        reset.setGravity(Gravity.CENTER);
        reset.setTextColor(C_TEXT);
        reset.setBackgroundResource(Res.drawable(this, "hl_btn_ghost"));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Prefs.resetEntries(MainActivity.this);
                mRowSig = null;
                render();
                Ui.refreshAll(MainActivity.this);
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        rlp.topMargin = dp(10);
        tableCard.addView(reset, rlp);

        // ===== 其它 =====
        LinearLayout otherCard = card();
        root.addView(otherCard);
        otherCard.addView(sectionLabel("其它"));

        mAutoSwitch = addSwitchRow(otherCard, "连接后自动恢复上次模式", Prefs.autoRestore(this),
                new Switch.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                        Prefs.setAutoRestore(MainActivity.this, v);
                    }
                });

        mNotifSwitch = addSwitchRow(otherCard, "常驻通知栏控制", Prefs.notifyEnabled(this),
                new Switch.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                        Prefs.setNotifyEnabled(MainActivity.this, v);
                        if (v) ControlService.ensureRunning(MainActivity.this);
                        else stopService(new Intent(MainActivity.this, ControlService.class));
                    }
                });

        mTwoRowSwitch = addSwitchRow(otherCard, "通知栏两行显示（卡片较矮时会截断）",
                Prefs.notifyTwoRow(this),
                new Switch.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean v) {
                        Prefs.setNotifyTwoRow(MainActivity.this, v);
                        Ui.refreshAll(MainActivity.this);
                    }
                });

        return outer;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(Res.drawable(this, "hl_card"));
        int p = dp(16);
        c.setPadding(p, dp(14), p, dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView sectionLabel(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(13);
        t.setTextColor(C_DIM);
        return t;
    }

    private Switch addSwitchRow(LinearLayout parent, String label, boolean checked,
                                Switch.OnCheckedChangeListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(8));

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(14);
        t.setTextColor(C_TEXT);
        row.addView(t, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(this);
        sw.setChecked(checked);
        try {
            int[][] states = new int[][]{
                    new int[]{android.R.attr.state_checked},
                    new int[]{}
            };
            sw.setThumbTintList(new ColorStateList(states,
                    new int[]{C_ACCENT, C_SWITCH_OFF}));
            sw.setTrackTintList(new ColorStateList(states,
                    new int[]{C_TRACK_ON, C_TRACK_OFF}));
        } catch (Throwable ignored) { }
        sw.setOnCheckedChangeListener(l);
        row.addView(sw, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(34)));

        parent.addView(row);
        return sw;
    }

    // ---------------- 渲染 ----------------

    private void render() {
        DeviceInfo di = Melody.connected(this);
        boolean connected = di != null && Melody.mac(di) != null;
        int idx = Melody.currentModeIndex(di);
        int type = Melody.currentType(di);
        List<Prefs.Entry> all = Prefs.entries(this);

        String curName = null;
        for (Prefs.Entry e : all) {
            if (e.index >= 0 && e.index == idx) curName = e.label;
        }

        if (!connected) {
            mDevName.setText("耳机未连接");
            mDevBattery.setText("连接后自动显示电量");
            mDevMode.setText("");
        } else {
            int[] b = Melody.battery(di);
            mDevName.setText(Melody.name(di).isEmpty() ? "已连接" : Melody.name(di));
            mDevBattery.setText("左 " + pct(b[0]) + "    右 " + pct(b[1])
                    + "    盒 " + pct(b[2]));
            mDevMode.setText("当前模式：" + (curName != null ? curName
                    : (idx >= 0 ? "下标 " + idx : "未知")));
        }

        // 诊断：名称加粗、值常规
        mDiagBox.removeAllViews();
        mDiagBox.addView(kv("类型", String.valueOf(type)));
        mDiagBox.addView(kv("模式下标", String.valueOf(idx)));
        String bits = Melody.bits(di, Prefs.MAX_INDEX);
        if (!bits.isEmpty()) mDiagBox.addView(kv("比特值", bits));
        int last = Prefs.lastIndex(this);
        String lastText;
        if (last < 0) {
            lastText = "未记录（先点一次按钮）";
        } else {
            String nm = null;
            for (Prefs.Entry e : all) {
                if (e.index == last) { nm = e.label; break; }
            }
            lastText = nm != null ? nm + "（下标 " + last + "）" : "下标 " + last;
        }
        mDiagBox.addView(kv("上次模式", lastText));

        // 快捷切换
        mSwitchBox.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < all.size(); i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rp.topMargin = i == 0 ? 0 : dp(7);
                mSwitchBox.addView(row, rp);
            }
            row.addView(modeChip(i, all.get(i), idx));
        }
        if (row != null) {
            for (int i = all.size() % 4; i != 0 && i < 4; i++) {
                View spacer = new View(this);
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, 1, 1f);
                sp.setMargins(dp(3), 0, dp(3), 0);
                row.addView(spacer, sp);
            }
        }

        int enabled = 0;
        for (Prefs.Entry e : all) if (e.enabled) enabled++;
        mTableHint.setText("已启用 " + enabled);
        mTableHint.setTextColor(enabled > Prefs.MAX_SHOW + 1 ? C_WARN : C_DIM);

        // 模式表：内容没变就不重建，避免打断拖动
        StringBuilder sig = new StringBuilder();
        for (Prefs.Entry e : all) {
            sig.append(e.label).append(',').append(e.index).append(',')
               .append(e.enabled ? 1 : 0).append(e.corner ? 1 : 0).append(';');
        }
        sig.append('#').append(idx);
        String sigStr = sig.toString();
        if (mRowSig == null || !mRowSig.equals(sigStr)) {
            mRowSig = sigStr;
            mSlotBox.removeAllViews();
            for (int i = 0; i < all.size(); i++) {
                mSlotBox.addView(slotRow(i, all.get(i), idx));
            }
        }

        mAutoSwitch.setChecked(Prefs.autoRestore(this));
        mNotifSwitch.setChecked(Prefs.notifyEnabled(this));
        mTwoRowSwitch.setChecked(Prefs.notifyTwoRow(this));
    }

    private static String pct(int v) {
        return v < 0 ? "--" : v + "%";
    }

    private View kv(String label, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(2), 0, dp(2));

        TextView l = new TextView(this);
        l.setText(label);
        l.setTextSize(11);
        l.setTextColor(C_DIM);
        l.setTypeface(null, Typeface.BOLD);
        l.setMinWidth(dp(64));
        row.addView(l);

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(11);
        v.setTextColor(C_TEXT);
        row.addView(v);

        return row;
    }

    private View modeChip(final int slot, final Prefs.Entry entry, int currentIdx) {
        boolean active = entry.index >= 0 && entry.index == currentIdx;
        TextView t = new TextView(this);
        t.setText(entry.label);
        t.setTextSize(12);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setHeight(dp(38));
        t.setTextColor(active ? Color.WHITE : C_TEXT);
        t.setBackgroundResource(Res.drawable(this, active ? "hl_btn_on" : "hl_chip"));
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (entry.index < 0) {
                    Toast.makeText(MainActivity.this, "该模式还没设置下标", Toast.LENGTH_SHORT).show();
                    return;
                }
                boolean ok = ActionReceiver.applyIndex(MainActivity.this, entry.index);
                if (!ok) Toast.makeText(MainActivity.this, "未连接耳机",
                        Toast.LENGTH_SHORT).show();
                render();
                Ui.refreshAll(MainActivity.this);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        t.setLayoutParams(lp);
        return t;
    }

    private View slotRow(final int slot, final Prefs.Entry entry, final int currentIdx) {
        final LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ROW_H)));
        row.setTag(slot);

        boolean active = entry.index >= 0 && entry.index == currentIdx;

        TextView handle = new TextView(this);
        handle.setText("☰");
        handle.setTextSize(15);
        handle.setGravity(Gravity.CENTER);
        handle.setTextColor(C_OFF);
        handle.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(ROW_H)));
        row.addView(handle);

        TextView name = new TextView(this);
        name.setText(entry.label);
        name.setTextSize(14);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTextColor(active ? C_ACCENT : (entry.enabled ? C_TEXT : C_OFF));
        name.setPadding(dp(2), 0, dp(4), 0);
        name.setPaintFlags(name.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        name.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { renameSlot(slot, entry.label); }
        });
        row.addView(name, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView idxView = new TextView(this);
        idxView.setText(entry.index < 0 ? "—" : String.valueOf(entry.index));
        idxView.setTextSize(12);
        idxView.setGravity(Gravity.CENTER);
        idxView.setTextColor(active ? Color.WHITE : C_ACCENT);
        idxView.setBackgroundResource(Res.drawable(this,
                active ? "hl_btn_on" : "hl_chip_accent"));
        idxView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { indexDialog(slot, entry); }
        });
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(38), dp(28));
        ilp.setMargins(dp(4), 0, dp(8), 0);
        row.addView(idxView, ilp);

        TextView toggle = new TextView(this);
        if (!entry.enabled) {
            toggle.setText("○");
            toggle.setTextColor(C_OFF);
        } else if (entry.corner) {
            toggle.setText("★");
            toggle.setTextColor(C_ACCENT);
        } else {
            toggle.setText("●");
            toggle.setTextColor(C_ACCENT);
        }
        toggle.setTextSize(15);
        toggle.setGravity(Gravity.CENTER);
        toggle.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(ROW_H)));
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cycleSlot(slot); }
        });
        row.addView(toggle);

        attachDrag(handle, row);
        return row;
    }

    // ---------------- 拖动排序 ----------------

    private View mDragRow;
    private int mDragFrom = -1;

    /**
     * 拖动排序：手势过程中**完全不改动 View 树**（只改 translationY），
     * 松手时才提交顺序。这样不可能出现索引越界之类的崩溃。
     */
    private void attachDrag(View handle, final View row) {
        handle.setOnTouchListener(new View.OnTouchListener() {
            private int downOffset;
            private int rowH;
            private int from;
            private int target;

            @Override public boolean onTouch(View v, MotionEvent ev) {
                try {
                    switch (ev.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN: {
                            rowH = dp(ROW_H);
                            from = mSlotBox.indexOfChild(row);
                            if (from < 0) return false;
                            target = from;
                            mDragRow = row;
                            mDragFrom = from;
                            mDragging = true;
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(true);
                            }
                            int[] rl = new int[2];
                            row.getLocationOnScreen(rl);
                            downOffset = (int) (ev.getRawY() - rl[1]);
                            row.setBackgroundResource(
                                    Res.drawable(MainActivity.this, "hl_drag_bg"));
                            row.setElevation(dp(6));
                            return true;
                        }

                        case MotionEvent.ACTION_MOVE: {
                            if (!mDragging) return true;
                            int[] loc = new int[2];
                            mSlotBox.getLocationOnScreen(loc);
                            float wantTop = ev.getRawY() - downOffset;
                            int t = Math.round((wantTop - loc[1]) / (float) rowH);
                            int n = mSlotBox.getChildCount();
                            if (t < 0) t = 0;
                            if (t > n - 1) t = n - 1;
                            target = t;
                            applyDragVisual(from, t, wantTop, rowH);
                            return true;
                        }

                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL: {
                            mDragging = false;
                            if (v.getParent() != null) {
                                v.getParent().requestDisallowInterceptTouchEvent(false);
                            }
                            clearDragVisual();
                            boolean up = ev.getActionMasked() == MotionEvent.ACTION_UP;
                            mDragRow = null;
                            mDragFrom = -1;
                            if (up && target != from) commitMove(from, target);
                            return true;
                        }

                        default:
                            return false;
                    }
                } catch (Throwable t) {
                    Log.w("HLBuds", "drag failed, ignored", t);
                    mDragging = false;
                    clearDragVisual();
                    return true;
                }
            }
        });
    }

    /** 只改位移：被拖的行跟手，经过的行上下让位 */
    private void applyDragVisual(int from, int target, float wantTop, int rowH) {
        int[] loc = new int[2];
        mSlotBox.getLocationOnScreen(loc);
        int n = mSlotBox.getChildCount();
        for (int i = 0; i < n; i++) {
            View c = mSlotBox.getChildAt(i);
            if (c == mDragRow) continue;
            float ty = 0f;
            if (target > from && i > from && i <= target) ty = -rowH;
            else if (target < from && i >= target && i < from) ty = rowH;
            c.setTranslationY(ty);
        }
        if (mDragRow != null) {
            mDragRow.setTranslationY(wantTop - (loc[1] + from * rowH));
        }
    }

    private void clearDragVisual() {
        int n = mSlotBox.getChildCount();
        for (int i = 0; i < n; i++) {
            View c = mSlotBox.getChildAt(i);
            c.setTranslationY(0f);
            c.setElevation(0f);
            c.setBackground(null);
        }
    }

    private void commitMove(int from, int to) {
        List<Prefs.Entry> list = Prefs.entries(this);
        if (from < 0 || from >= list.size() || to < 0 || to >= list.size()) return;
        Prefs.Entry moved = list.remove(from);
        list.add(to, moved);
        Prefs.saveEntries(this, list);
        mRowSig = null;
        render();
        Ui.refreshAll(this);
    }

    // ---------------- 操作 ----------------

    private void cycleSlot(int slot) {
        List<Prefs.Entry> list = Prefs.entries(this);
        Prefs.Entry e = list.get(slot);
        if (!e.enabled) {
            e.enabled = true;
            e.corner = false;
        } else if (!e.corner) {
            for (Prefs.Entry o : list) o.corner = false;
            e.corner = true;
        } else {
            e.corner = false;
            e.enabled = false;
        }
        Prefs.saveEntries(this, list);
        mRowSig = null;
        render();
        Ui.refreshAll(this);
    }

    private void renameSlot(final int slot, String current) {
        final EditText input = new EditText(this);
        input.setText(current);
        input.setSelection(input.getText().length());
        input.setTextSize(15);
        input.setTextColor(C_TITLE);
        input.setSingleLine(true);
        input.setBackgroundResource(Res.drawable(this, "hl_chip"));
        input.setPadding(dp(12), dp(11), dp(12), dp(11));

        showCardDialog("按钮名称", input,
                new String[]{"取消", "确定"},
                new Act[]{
                        null,
                        new Act() {
                            @Override public void run() {
                                List<Prefs.Entry> list = Prefs.entries(MainActivity.this);
                                String t = input.getText().toString().trim();
                                list.get(slot).label = t.isEmpty() ? "空" : t;
                                Prefs.saveEntries(MainActivity.this, list);
                                mRowSig = null;
                                render();
                                Ui.refreshAll(MainActivity.this);
                            }
                        }
                });
    }

    /** 下标校准弹窗 */
    private void indexDialog(final int slot, final Prefs.Entry entry) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        final TextView cur = new TextView(this);
        cur.setTextSize(13);
        cur.setTextColor(C_TEXT);
        cur.setText("当前下标：" + (entry.index < 0 ? "未设置" : String.valueOf(entry.index)));
        box.addView(cur);

        int devIdx = Melody.currentModeIndex(Melody.connected(this));
        final TextView dev = new TextView(this);
        dev.setTextSize(11);
        dev.setTextColor(C_DIM);
        dev.setPadding(0, dp(6), 0, dp(12));
        dev.setText("耳机上报：" + (devIdx < 0 ? "读不到（先连上耳机）" : "下标 " + devIdx));
        box.addView(dev);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        box.addView(btns);

        btns.addView(dialogBtn("抓取", new View.OnClickListener() {
            @Override public void onClick(View v) {
                int c = Melody.currentModeIndex(Melody.connected(MainActivity.this));
                if (c < 0) {
                    Toast.makeText(MainActivity.this, "读不到当前模式", Toast.LENGTH_SHORT).show();
                    return;
                }
                List<Prefs.Entry> list = Prefs.entries(MainActivity.this);
                list.get(slot).index = c;
                Prefs.saveEntries(MainActivity.this, list);
                cur.setText("当前下标：" + c);
                mRowSig = null;
                render();
                Ui.refreshAll(MainActivity.this);
            }
        }), weight());

        btns.addView(dialogBtn("−", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nudge(slot, -1);
                cur.setText("当前下标：" + Prefs.entries(MainActivity.this).get(slot).index);
                render();
                Ui.refreshAll(MainActivity.this);
            }
        }), weight());

        btns.addView(dialogBtn("+", new View.OnClickListener() {
            @Override public void onClick(View v) {
                nudge(slot, +1);
                cur.setText("当前下标：" + Prefs.entries(MainActivity.this).get(slot).index);
                render();
                Ui.refreshAll(MainActivity.this);
            }
        }), weight());

        btns.addView(dialogBtn("试一下", new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean ok = ActionReceiver.applyIndex(MainActivity.this, entry.index);
                if (!ok) Toast.makeText(MainActivity.this, "未连接耳机",
                        Toast.LENGTH_SHORT).show();
                render();
                Ui.refreshAll(MainActivity.this);
            }
        }), weight());

        showCardDialog("校准「" + entry.label + "」", box,
                new String[]{"关闭"}, new Act[]{null});
    }

    /**
     * 统一风格的卡片弹窗。按钮放在卡片内部，避免按钮飘在弹窗背景上。
     */
    private AlertDialog showCardDialog(String title, View content,
                                       String[] labels, final Act[] acts) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(Res.drawable(this, "hl_dialog"));
        int p = dp(22);
        card.setPadding(p, dp(20), p, dp(10));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(16);
        t.setTextColor(C_TITLE);
        t.setTypeface(null, Typeface.BOLD);
        card.addView(t);

        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = dp(14);
        card.addView(content, cp);

        final AlertDialog[] holder = new AlertDialog[1];

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.topMargin = dp(10);
        card.addView(btnRow, bp);

        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView b = new TextView(this);
            b.setText(labels[i]);
            b.setTextSize(14);
            b.setGravity(Gravity.CENTER);
            b.setTextColor(C_ACCENT);
            b.setPadding(dp(16), dp(10), dp(16), dp(10));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (acts != null && k < acts.length && acts[k] != null) acts[k].run();
                    if (holder[0] != null) holder[0].dismiss();
                }
            });
            btnRow.addView(b);
        }

        AlertDialog d = new AlertDialog.Builder(this).setView(card).create();
        holder[0] = d;
        d.show();

        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = (int) (getResources().getDisplayMetrics().widthPixels * 0.88f);
            w.setAttributes(lp);
        }
        return d;
    }

    private View dialogBtn(String text, View.OnClickListener l) {
        TextView b = new TextView(this);
        b.setText(text);
        b.setTextSize(12);
        b.setGravity(Gravity.CENTER);
        b.setHeight(dp(40));
        b.setTextColor(C_ACCENT);
        b.setBackgroundResource(Res.drawable(this, "hl_chip"));
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private void nudge(int slot, int delta) {
        List<Prefs.Entry> list = Prefs.entries(this);
        Prefs.Entry e = list.get(slot);
        int cur = e.index < 0 ? 0 : e.index;
        e.index = Math.max(0, Math.min(Prefs.MAX_INDEX, cur + delta));
        Prefs.saveEntries(this, list);
        mRowSig = null;
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }
}
