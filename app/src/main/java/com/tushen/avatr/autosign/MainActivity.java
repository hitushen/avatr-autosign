package com.tushen.avatr.autosign;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Layout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.tushen.avatr.autosign.util.Logs;
import com.tushen.avatr.autosign.util.Prefs;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String TARGET_PACKAGE = "com.avatar.buyer.client";
    private static final String ACTION_COMMAND = "com.tushen.avatr.autosign.COMMAND";

    private static final int BG = Color.rgb(244, 247, 251);
    private static final int CARD = Color.WHITE;
    private static final int GREEN = Color.rgb(0, 181, 120);
    private static final int GREEN_DARK = Color.rgb(0, 150, 96);
    private static final int GREEN_LIGHT = Color.rgb(232, 248, 240);
    private static final int TEXT = Color.rgb(23, 43, 77);
    private static final int SUB = Color.rgb(107, 122, 144);
    private static final int LINE = Color.rgb(236, 240, 245);
    private static final int ORANGE = Color.rgb(242, 153, 74);
    private static final int ORANGE_LIGHT = Color.rgb(255, 244, 230);
    private static final int DARK = Color.rgb(27, 36, 48);
    private static final int TILE = Color.rgb(247, 249, 252);

    private static volatile MainActivity instance;

    private TextView tvConnection, tvPhone, tvAccountSub;
    private TextView tvToday, tvDays, tvTotalPoints, tvTodayPoints;
    private TextView tvLastRun, tvLastResult, tvReward7, tvNextRun, tvTime, logView, tvServiceStatus;
    private Switch switchEnabled;
    private ScrollView rootScroll;
    private BroadcastReceiver receiver;
    private boolean binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(GREEN);
            getWindow().setNavigationBarColor(BG);
        }
        buildUi();
        loadSaved();
        registerStatusReceiver();
        if (rootScroll != null) rootScroll.post(() -> rootScroll.scrollTo(0, 0));
        sendCommand("request_status", null);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        unregisterStatusReceiver();
        if (instance == this) instance = null;
    }

    // ================= UI =================

    private void buildUi() {
        ScrollView root = new ScrollView(this);
        rootScroll = root;
        root.setBackgroundColor(BG);
        root.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(16), dp(16), dp(28));
        root.addView(page, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        buildHeader(page);
        buildStatusCard(page);
        buildActions(page);
        buildSettings(page);
        buildLog(page);

        TextView footer = text("阿维塔无感签到 v" + appVersion() + " · 数据来自本机账号", 11, SUB, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(dp(4), dp(14), dp(4), 0);
        page.addView(footer, matchWrap(0));

        setContentView(root);
    }

    private void buildHeader(LinearLayout page) {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(22), dp(22), dp(22), dp(20));
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Color.rgb(0, 181, 120), Color.rgb(0, 194, 168)});
        g.setCornerRadius(dp(24));
        header.setBackground(g);
        header.setElevation(dp(3));
        page.addView(header, matchWrap(16));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(top, matchWrap(14));

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        top.addView(titleBox, weight(1, 0));
        titleBox.addView(text("阿维塔", 27, Color.WHITE, true));
        TextView sub = text("无感签到 · 自动运行", 13, Color.argb(210, 255, 255, 255), false);
        sub.setPadding(0, dp(2), 0, 0);
        titleBox.addView(sub);

        TextView refresh = text("↻", 18, Color.WHITE, true);
        refresh.setGravity(Gravity.CENTER);
        refresh.setPadding(dp(8), dp(2), dp(10), dp(2));
        refresh.setOnClickListener(v -> {
            toast("正在刷新");
            sendCommand("request_status", null);
        });
        top.addView(refresh);

        tvConnection = text("未连接", 11, Color.WHITE, true);
        tvConnection.setGravity(Gravity.CENTER);
        tvConnection.setPadding(dp(12), dp(6), dp(12), dp(6));
        tvConnection.setBackground(pill(Color.argb(50, 255, 255, 255), 999));
        top.addView(tvConnection);

        View line = new View(this);
        line.setBackgroundColor(Color.argb(40, 255, 255, 255));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        line.setLayoutParams(llp);
        header.addView(line, matchWrap(12));

        LinearLayout account = new LinearLayout(this);
        account.setOrientation(LinearLayout.HORIZONTAL);
        account.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(account, matchWrap(0));

        TextView avatar = text("👤", 20, Color.WHITE, false);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(oval(Color.argb(45, 255, 255, 255)));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(dp(48), dp(48));
        alp.rightMargin = dp(14);
        account.addView(avatar, alp);

        LinearLayout accountInfo = new LinearLayout(this);
        accountInfo.setOrientation(LinearLayout.VERTICAL);
        account.addView(accountInfo, weight(1, 0));
        tvPhone = text("未获取账号", 17, Color.WHITE, true);
        accountInfo.addView(tvPhone);
        tvAccountSub = text("登录信息获取中…", 12, Color.argb(200, 255, 255, 255), false);
        tvAccountSub.setPadding(0, dp(3), 0, 0);
        accountInfo.addView(tvAccountSub);
    }

    private void buildStatusCard(LinearLayout page) {
        LinearLayout card = card(18);
        page.addView(card, matchWrap(14));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(2), 0, dp(12));
        card.addView(head, matchWrap(0));
        tvToday = text("⏳ 今日未签到", 21, GREEN_DARK, true);
        head.addView(tvToday, weight(1, 0));

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(tiles, matchWrap(12));
        tvTotalPoints = statTile(tiles, "总 E 值", "—");
        tvTodayPoints = statTile(tiles, "今日 E 值", "—");
        tvDays = statTile(tiles, "连续签到", "—");

        card.addView(divider(), matchWrap(0));
        tvLastRun = infoRow(card, "📅", "上次运行", "—");
        tvLastResult = infoRow(card, "📝", "上次结果", "—");
        tvReward7 = infoRow(card, "🎁", "7 天盲盒", "—");
        tvNextRun = infoRow(card, "⏰", "下次定时", "—");
    }

    private TextView statTile(LinearLayout parent, String label, String value) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(12), dp(12), dp(12), dp(12));
        tile.setBackground(round(TILE, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(3), 0, dp(3), 0);
        parent.addView(tile, lp);
        TextView v = text(value, 22, TEXT, true);
        tile.addView(v);
        TextView l = text(label, 11, SUB, false);
        l.setPadding(0, dp(2), 0, 0);
        tile.addView(l);
        return v;
    }

    private TextView infoRow(LinearLayout parent, String icon, String label, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(9), 0, dp(9));
        TextView ic = text(icon, 15, SUB, false);
        ic.setPadding(0, 0, dp(10), 0);
        r.addView(ic);
        r.addView(text(label, 13, SUB, false), weight(1, 0));
        TextView v = text(value, 13, TEXT, true);
        v.setGravity(Gravity.END);
        r.addView(v, weight(1, 0));
        parent.addView(r, matchWrap(0));
        return v;
    }

    private void buildActions(LinearLayout page) {
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(actions, matchWrap(14));
        Button sign = button("立即签到", GREEN, Color.WHITE, 16, true);
        sign.setOnClickListener(v -> onSignNow());
        actions.addView(sign, weight(1, 10));
        Button open = button("打开阿维塔", CARD, GREEN_DARK, 15, true);
        open.setOnClickListener(v -> openApp());
        actions.addView(open, weight(1, 0));
    }

    private void buildSettings(LinearLayout page) {
        LinearLayout card = card(16);
        page.addView(card, matchWrap(14));

        LinearLayout swRow = new LinearLayout(this);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        swRow.setPadding(0, dp(6), 0, dp(4));
        card.addView(swRow, matchWrap(0));
        LinearLayout swText = new LinearLayout(this);
        swText.setOrientation(LinearLayout.VERTICAL);
        swRow.addView(swText, weight(1, 0));
        swText.addView(text("自动签到服务", 15, TEXT, true));
        tvServiceStatus = text("运行中 · 每天 09:00", 11, GREEN_DARK, false);
        tvServiceStatus.setPadding(0, dp(2), 0, 0);
        swText.addView(tvServiceStatus);
        switchEnabled = new Switch(this);
        switchEnabled.setChecked(true);
        switchEnabled.setOnCheckedChangeListener((bv, checked) -> {
            if (binding) return;
            Prefs.sp(this).edit().putBoolean("enabled", checked).apply();
            sendCommand("set_enabled", checked);
            if (tvServiceStatus != null) {
                tvServiceStatus.setText(checked
                        ? "运行中 · 每天 " + String.format(Locale.US, "%02d:%02d", Prefs.hour(this), Prefs.minute(this))
                        : "已暂停 · 不会自动签到");
                tvServiceStatus.setTextColor(checked ? GREEN_DARK : ORANGE);
            }
            toast(checked ? "已开启自动签到服务" : "已暂停自动签到服务");
        });
        swRow.addView(switchEnabled);

        card.addView(divider(), matchWrap(0));

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        timeRow.setPadding(0, dp(12), 0, dp(6));
        timeRow.addView(text("每天签到时间", 15, TEXT, true), weight(1, 0));
        tvTime = text("09:00", 15, GREEN_DARK, true);
        tvTime.setGravity(Gravity.CENTER);
        tvTime.setPadding(dp(16), dp(7), dp(16), dp(7));
        tvTime.setBackground(round(GREEN_LIGHT, 10));
        tvTime.setOnClickListener(v -> onTimeClick());
        timeRow.addView(tvTime);
        card.addView(timeRow, matchWrap(0));
    }

    private void buildLog(LinearLayout page) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(14));
        card.setBackground(round(DARK, 20));
        card.setElevation(dp(2));
        page.addView(card, matchWrap(0));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(head, matchWrap(2));
        head.addView(text("运行日志", 13, Color.rgb(169, 183, 198), true), weight(1, 0));
        TextView clear = text("清空", 12, Color.rgb(126, 224, 163), true);
        clear.setOnClickListener(v -> sendCommand("clear_log", null));
        head.addView(clear);

        logView = text("等待连接…", 11, Color.rgb(126, 224, 163), false);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setPadding(0, dp(8), dp(4), dp(16));
        logView.setTextIsSelectable(false);

        ScrollView logScroll = new ScrollView(this);
        logScroll.setVerticalScrollBarEnabled(true);
        logScroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        logScroll.setNestedScrollingEnabled(true);
        logScroll.setBackgroundColor(DARK);
        logScroll.addView(logView, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        logScroll.setOnTouchListener((v, event) -> {
            if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(false);
            }
            return false;
        });
        card.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(300)));
    }

    // ================= helpers =================

    private LinearLayout card(int radiusDp) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(14), dp(18), dp(14));
        c.setBackground(round(CARD, radiusDp));
        c.setElevation(dp(2));
        return c;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private Button button(String label, int bg, int fg, float sp, boolean bold) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(sp);
        b.setTextColor(fg);
        b.setAllCaps(false);
        if (bold) b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(round(bg, 14));
        b.setStateListAnimator(null);
        return b;
    }

    private View divider() {
        View v = new View(this);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private GradientDrawable oval(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    private GradientDrawable pill(int color, int radiusDp) {
        return round(color, radiusDp);
    }

    private LinearLayout.LayoutParams matchWrap(int marginBottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(marginBottomDp);
        return lp;
    }

    private LinearLayout.LayoutParams weight(float w, int marginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
        lp.setMargins(0, 0, marginDp == 0 ? 0 : dp(marginDp), 0);
        return lp;
    }

    private int dp(float v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    // ================= data =================

    private void loadSaved() {
        SharedPreferences sp = Prefs.sp(this);
        applyStatus(sp.getString("last_status", null));
        applyLog(sp.getString("last_log", null));
        binding = true;
        switchEnabled.setChecked(sp.getBoolean("enabled", true));
        binding = false;
        updateTimeLabel();
    }

    private void updateTimeLabel() {
        int h = Prefs.hour(this), m = Prefs.minute(this);
        tvTime.setText(String.format(Locale.US, "%02d:%02d", h, m));
    }

    private void applyStatus(String json) {
        if (json == null || json.isEmpty()) {
            tvConnection.setText("未连接");
            tvConnection.setTextColor(Color.WHITE);
            tvConnection.setBackground(pill(Color.argb(50, 255, 255, 255), 999));
            tvToday.setText("⏳ 今日未签到");
            tvToday.setTextColor(ORANGE);
            return;
        }
        try {
            JSONObject o = new JSONObject(json);
            boolean connected = o.optBoolean("connected", false);
            tvConnection.setText(connected ? "运行中" : "未连接");
            tvConnection.setTextColor(connected ? Color.WHITE : ORANGE);
            tvConnection.setBackground(pill(connected ? Color.argb(50, 255, 255, 255) : ORANGE_LIGHT, 999));

            boolean enabled = o.optBoolean("enabled", true);
            binding = true;
            switchEnabled.setChecked(enabled);
            binding = false;
            if (tvServiceStatus != null) {
                String nextTime = String.format(Locale.US, "%02d:%02d", o.optInt("hour", 9), o.optInt("minute", 0));
                tvServiceStatus.setText(enabled ? "运行中 · 每天 " + nextTime : "已暂停 · 不会自动签到");
                tvServiceStatus.setTextColor(enabled ? GREEN_DARK : ORANGE);
            }

            String phone = o.optString("phone", "");
            String platform = o.optString("platform", "");
            boolean token = o.optBoolean("tokenCaptured", false);
            long exp = o.optLong("tokenExp", 0L);
            tvPhone.setText(maskPhone(phone));
            tvAccountSub.setText((platform.isEmpty() ? "ANDROID" : platform)
                    + " · " + (token ? "登录有效 " + remainText(exp) : "登录信息未获取"));

            String signDate = o.optString("lastSignDate", "");
            boolean today = today().equals(signDate);
            tvToday.setText(today ? "✅ 今日已签到" : "⏳ 今日未签到");
            tvToday.setTextColor(today ? GREEN_DARK : ORANGE);

            JSONObject info = o.optJSONObject("lastInfo");
            JSONObject clock = o.optJSONObject("lastClock");
            JSONObject points = o.optJSONObject("lastPoints");
            long days = info != null ? info.optLong("continueSignInDays", 0)
                    : (clock != null ? clock.optLong("continueSignInDays", 0) : 0);
            long total = info != null ? info.optLong("totalPointValue", 0)
                    : (points != null ? points.optLong("total", 0) : 0);
            long todayPts = info != null ? info.optLong("todayPointValue", 0)
                    : (points != null ? points.optLong("today", 0) : 0);
            tvDays.setText(days > 0 ? days + " 天" : "—");
            tvTotalPoints.setText(total > 0 ? String.valueOf(total) : "—");
            tvTodayPoints.setText(todayPts > 0 ? String.valueOf(todayPts) : "—");

            String result = o.optString("lastResult", "");
            String msg = o.optString("lastMessage", "");
            if (today) {
                tvLastResult.setText("今日已签到");
                tvLastResult.setTextColor(GREEN_DARK);
            } else {
                tvLastResult.setText(msg.isEmpty() ? "—" : msg);
                tvLastResult.setTextColor("success".equals(result) ? GREEN_DARK : (result.isEmpty() ? TEXT : ORANGE));
            }

            long last = o.optLong("lastRunTime", 0L);
            tvLastRun.setText(last > 0 ? fmtTime(last) : "—");

            JSONObject reward7 = o.optJSONObject("lastReward7");
            long rewardVal = reward7 != null ? reward7.optLong("reward7Value", 0) : 0;
            tvReward7.setText(rewardVal > 0 ? rewardVal + " E 值" : "暂无");

            if (o.has("hour") && o.has("minute")) {
                int h = o.optInt("hour", 9), m = o.optInt("minute", 0);
                Prefs.sp(this).edit().putInt("hour", h).putInt("minute", m).apply();
                updateTimeLabel();
            }
            tvNextRun.setText("每天 " + String.format(Locale.US, "%02d:%02d", Prefs.hour(this), Prefs.minute(this)));
        } catch (Exception e) {
            tvConnection.setText("状态异常");
            tvConnection.setTextColor(ORANGE);
        }
    }

    private void applyLog(String log) {
        logView.setText(log == null || log.isEmpty() ? "（暂无日志）" : log);
    }

    private static String maskPhone(String p) {
        if (p == null || p.isEmpty()) return "未获取账号";
        if (p.length() < 7) return p;
        return p.substring(0, 3) + "****" + p.substring(p.length() - 4);
    }

    private static String remainText(long exp) {
        if (exp <= 0) return "";
        long remain = exp - System.currentTimeMillis() / 1000L;
        if (remain <= 0) return "已过期";
        long h = remain / 3600, m = (remain % 3600) / 60;
        return h > 0 ? "· 剩余 " + h + "h" + m + "m" : "· 剩余 " + m + "m";
    }

    private static String today() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    private static String fmtTime(long ms) {
        return new SimpleDateFormat("MM-dd HH:mm", Locale.US).format(new Date(ms));
    }

    // ================= actions =================

    private void onSignNow() {
        toast("已发送无感签到指令");
        sendCommand("sign_now", null);
        new Thread(() -> {
            try { Thread.sleep(3000L); } catch (InterruptedException ignored) {}
            runOnUiThread(() -> sendCommand("request_status", null));
        }, "AvatrAutoSign-UI").start();
    }

    private void onTimeClick() {
        int h = Prefs.hour(this), m = Prefs.minute(this);
        TimePickerDialog d = new TimePickerDialog(this, (view, hourOfDay, minute) -> {
            Prefs.sp(this).edit().putInt("hour", hourOfDay).putInt("minute", minute).apply();
            updateTimeLabel();
            tvNextRun.setText("每天 " + String.format(Locale.US, "%02d:%02d", hourOfDay, minute));
            sendSchedule(hourOfDay, minute);
            toast("已设置每天 " + String.format(Locale.US, "%02d:%02d", hourOfDay, minute) + " 签到");
        }, h, m, true);
        d.show();
    }

    private void openApp() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(TARGET_PACKAGE);
        if (launch != null) startActivity(launch);
        else toast("未检测到阿维塔 App");
    }

    private void sendCommand(String cmd, Boolean enabled) {
        try {
            Intent i = new Intent(ACTION_COMMAND);
            i.setPackage(TARGET_PACKAGE);
            i.putExtra("cmd", cmd);
            if (enabled != null) i.putExtra("enabled", enabled);
            i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            sendBroadcast(i);
        } catch (Throwable t) {
            Logs.log("UI", "发送命令失败: " + t);
        }
    }

    private void sendSchedule(int hour, int minute) {
        try {
            Intent i = new Intent(ACTION_COMMAND);
            i.setPackage(TARGET_PACKAGE);
            i.putExtra("cmd", "set_schedule");
            i.putExtra("hour", hour);
            i.putExtra("minute", minute);
            i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            sendBroadcast(i);
        } catch (Throwable t) {
            Logs.log("UI", "发送定时命令失败: " + t);
        }
    }

    private void registerStatusReceiver() {
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (i == null || !StatusReceiver.ACTION_STATUS.equals(i.getAction())) return;
                String status = i.getStringExtra("status");
                String log = i.getStringExtra("log");
                Prefs.sp(MainActivity.this).edit()
                        .putString("last_status", status)
                        .putString("last_log", log)
                        .apply();
                applyStatus(status);
                applyLog(log);
            }
        };
        IntentFilter f = new IntentFilter(StatusReceiver.ACTION_STATUS);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_EXPORTED);
        else registerReceiver(receiver, f);
    }

    private void unregisterStatusReceiver() {
        if (receiver != null) {
            try { unregisterReceiver(receiver); } catch (Throwable ignored) {}
            receiver = null;
        }
    }

    public static void publish(String status, String log) {
        MainActivity a = instance;
        if (a == null) return;
        a.runOnUiThread(() -> {
            a.applyStatus(status);
            a.applyLog(log);
        });
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
