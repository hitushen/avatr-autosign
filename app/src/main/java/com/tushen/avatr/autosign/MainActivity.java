package com.tushen.avatr.autosign;

import android.Manifest;
import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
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

    private int bg, card, cardAlt, border, text, muted, green, greenBg, onAccent, amber, amberBg, logBg, logText, rippleColor;

    private static final Typeface NORMAL = Typeface.create("sans-serif", Typeface.NORMAL);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    private static final Typeface BLACK = Typeface.create("sans-serif-black", Typeface.NORMAL);

    private static volatile MainActivity instance;

    private TextView tvStatusChip, tvAccount, tvAccountSub, tvHeroTitle, tvHeroSub;
    private TextView tvStatDays, tvStatTotal, tvStatToday, tvStatReward;
    private TextView tvLastRun, tvLastResult, tvNextRun, tvTime, tvServiceStatus, logView;
    private ImageView ivHeroIcon;
    private LinearLayout heroIconBox;
    private Switch switchEnabled;
    private ScrollView rootScroll;
    private BroadcastReceiver receiver;
    private boolean binding;

    private void applyPalette() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        boolean dark = night == Configuration.UI_MODE_NIGHT_YES;
        if (dark) {
            bg = Color.rgb(7, 11, 20);
            card = Color.rgb(15, 20, 32);
            cardAlt = Color.rgb(21, 27, 43);
            border = Color.rgb(31, 41, 55);
            text = Color.rgb(248, 250, 252);
            muted = Color.rgb(148, 163, 184);
            green = Color.rgb(34, 197, 94);
            greenBg = Color.rgb(18, 37, 26);
            onAccent = Color.rgb(5, 46, 22);
            amber = Color.rgb(245, 158, 11);
            amberBg = Color.rgb(42, 31, 10);
            logBg = Color.rgb(9, 14, 24);
            logText = Color.rgb(134, 239, 172);
            rippleColor = Color.argb(40, 255, 255, 255);
        } else {
            bg = Color.rgb(247, 247, 245);
            card = Color.WHITE;
            cardAlt = Color.rgb(241, 242, 244);
            border = Color.rgb(226, 226, 221);
            text = Color.rgb(17, 17, 17);
            muted = Color.rgb(111, 111, 111);
            green = Color.rgb(15, 159, 110);
            greenBg = Color.rgb(232, 248, 240);
            onAccent = Color.WHITE;
            amber = Color.rgb(180, 83, 9);
            amberBg = Color.rgb(254, 243, 199);
            logBg = Color.rgb(17, 17, 17);
            logText = Color.rgb(134, 239, 172);
            rippleColor = Color.argb(34, 0, 0, 0);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        instance = this;
        applyPalette();
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(bg);
            getWindow().setNavigationBarColor(bg);
        }
        buildUi();
        loadSaved();
        registerStatusReceiver();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
        }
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
        root.setBackgroundColor(bg);
        root.setFillViewport(true);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(14), dp(18), dp(28));
        root.addView(page, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        buildTopBar(page);
        buildHero(page);
        buildStats(page);
        buildInfo(page);
        buildService(page);
        buildActions(page);
        buildLog(page);

        TextView footer = text("v" + appVersion() + " · 数据来自本机账号", 10, muted, NORMAL);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(16), 0, 0);
        page.addView(footer, matchWrap(0));

        setContentView(root);
    }

    private void buildTopBar(LinearLayout page) {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(0, dp(4), 0, dp(12));
        page.addView(top, matchWrap(0));

        TextView brand = text("阿维塔", 14, text, BOLD);
        brand.setLetterSpacing(0.16f);
        top.addView(brand);
        top.addView(new Space(this), weight(1, 0));

        ImageView refresh = icon(R.drawable.ic_refresh, muted, 20);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(44), dp(44));
        refresh.setPadding(dp(12), dp(12), dp(12), dp(12));
        refresh.setOnClickListener(v -> {
            toast("正在刷新");
            sendCommand("request_status", null);
        });
        top.addView(refresh, rlp);

        tvStatusChip = text("未连接", 10, amber, BOLD);
        tvStatusChip.setPadding(dp(10), dp(5), dp(10), dp(5));
        tvStatusChip.setBackground(pill(amberBg));
        top.addView(tvStatusChip);
    }

    private void buildHero(LinearLayout page) {
        LinearLayout hero = card(24);
        hero.setPadding(dp(20), dp(18), dp(20), dp(16));
        page.addView(hero, matchWrap(12));

        LinearLayout heroTop = new LinearLayout(this);
        heroTop.setOrientation(LinearLayout.HORIZONTAL);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(heroTop, matchWrap(14));
        heroTop.addView(label("今日状态", muted), weight(1, 0));

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(titleRow, matchWrap(8));

        heroIconBox = new LinearLayout(this);
        heroIconBox.setGravity(Gravity.CENTER);
        heroIconBox.setBackground(pill(greenBg, 15));
        LinearLayout.LayoutParams iblp = new LinearLayout.LayoutParams(dp(50), dp(50));
        iblp.rightMargin = dp(14);
        ivHeroIcon = icon(R.drawable.ic_check, green, 26);
        heroIconBox.addView(ivHeroIcon);
        titleRow.addView(heroIconBox, iblp);

        tvHeroTitle = text("今日已签到", 30, text, BLACK);
        titleRow.addView(tvHeroTitle, weight(1, 0));

        tvHeroSub = text("连续签到 — · 总 E 值 —", 13, muted, NORMAL);
        hero.addView(tvHeroSub, matchWrap(16));

        hero.addView(hair(border), matchWrap(14));

        LinearLayout accountRow = new LinearLayout(this);
        accountRow.setOrientation(LinearLayout.HORIZONTAL);
        accountRow.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(accountRow, matchWrap(0));

        ImageView uic = icon(R.drawable.ic_user, muted, 16);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(dp(16), dp(16));
        ulp.rightMargin = dp(10);
        accountRow.addView(uic, ulp);

        tvAccount = text("未获取账号", 14, text, MEDIUM);
        accountRow.addView(tvAccount, weight(1, 0));
        tvAccountSub = text("ANDROID · 未获取", 11, muted, NORMAL);
        accountRow.addView(tvAccountSub);
    }

    private void buildStats(LinearLayout page) {
        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(r1, matchWrap(12));
        tvStatTotal = statCard(r1, "总 E 值", "—", "累计获得", 30);
        r1.addView(new Space(this), new LinearLayout.LayoutParams(dp(12), 1));
        tvStatToday = statCard(r1, "今日 E 值", "—", "今日获得", 30);

        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(r2, matchWrap(12));
        tvStatDays = statCard(r2, "连续签到", "—", "保持连签", 30);
        r2.addView(new Space(this), new LinearLayout.LayoutParams(dp(12), 1));
        tvStatReward = statCard(r2, "7 天盲盒", "—", "可领取奖励", 20);
    }

    private TextView statCard(LinearLayout parent, String labelText, String value, String sub, float valueSp) {
        LinearLayout card = card(20);
        card.setPadding(dp(16), dp(16), dp(16), dp(14));
        parent.addView(card, new LinearLayout.LayoutParams(0, dp(122), 1));
        card.addView(label(labelText, muted));
        TextView v = text(value, valueSp, text, BLACK);
        v.setPadding(0, dp(8), 0, 0);
        card.addView(v);
        TextView s = text(sub, 10, muted, NORMAL);
        s.setPadding(0, dp(2), 0, 0);
        card.addView(s);
        return v;
    }

    private void buildInfo(LinearLayout page) {
        LinearLayout info = card(22);
        info.setPadding(dp(18), dp(2), dp(18), dp(2));
        page.addView(info, matchWrap(12));

        tvLastRun = infoRow(info, R.drawable.ic_calendar, "上次运行", "—");
        info.addView(hair(border), matchWrap(0));
        tvLastResult = infoRow(info, R.drawable.ic_note, "上次结果", "—");
        info.addView(hair(border), matchWrap(0));
        tvNextRun = infoRow(info, R.drawable.ic_clock, "下次定时", "—");
    }

    private TextView infoRow(LinearLayout parent, int iconRes, String labelText, String value) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, dp(15), 0, dp(15));
        parent.addView(r, matchWrap(0));

        ImageView ic = icon(iconRes, muted, 18);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(18), dp(18));
        ilp.rightMargin = dp(12);
        r.addView(ic, ilp);

        r.addView(text(labelText, 13, muted, NORMAL), weight(1, 0));
        TextView v = text(value, 13, text, MEDIUM);
        v.setGravity(Gravity.END);
        r.addView(v, weight(1, 0));
        return v;
    }

    private void buildService(LinearLayout page) {
        LinearLayout service = card(22);
        service.setPadding(dp(18), dp(16), dp(18), dp(8));
        page.addView(service, matchWrap(12));

        LinearLayout swRow = new LinearLayout(this);
        swRow.setOrientation(LinearLayout.HORIZONTAL);
        swRow.setGravity(Gravity.CENTER_VERTICAL);
        service.addView(swRow, matchWrap(0));

        LinearLayout swText = new LinearLayout(this);
        swText.setOrientation(LinearLayout.VERTICAL);
        swRow.addView(swText, weight(1, 0));
        swText.addView(text("自动签到服务", 15, text, MEDIUM));
        tvServiceStatus = text("运行中 · 每天 08:00", 11, green, NORMAL);
        tvServiceStatus.setPadding(0, dp(3), 0, 0);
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
                tvServiceStatus.setTextColor(checked ? green : amber);
            }
            toast(checked ? "已开启自动签到服务" : "已暂停自动签到服务");
        });
        swRow.addView(switchEnabled);

        service.addView(hair(border), matchWrap(0));

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        timeRow.setPadding(0, dp(6), 0, dp(8));
        service.addView(timeRow, matchWrap(0));
        timeRow.addView(text("每天签到时间", 14, muted, NORMAL), weight(1, 0));
        tvTime = text("08:00", 14, green, BOLD);
        tvTime.setPaintFlags(tvTime.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        tvTime.setPadding(dp(4), dp(12), dp(4), dp(12));
        tvTime.setOnClickListener(v -> onTimeClick());
        timeRow.addView(tvTime);
    }

    private void buildActions(LinearLayout page) {
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        page.addView(actions, matchWrap(12));

        Button sign = rippleButton("立即签到", green, onAccent, 16, 0);
        sign.setOnClickListener(v -> onSignNow());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, dp(54), 1.4f);
        slp.rightMargin = dp(10);
        actions.addView(sign, slp);

        Button open = rippleButton("打开阿维塔", cardAlt, text, 16, border);
        open.setOnClickListener(v -> openApp());
        actions.addView(open, new LinearLayout.LayoutParams(0, dp(54), 1f));
    }

    private void buildLog(LinearLayout page) {
        LinearLayout logHeader = new LinearLayout(this);
        logHeader.setOrientation(LinearLayout.HORIZONTAL);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);
        logHeader.setPadding(dp(2), dp(6), 0, dp(8));
        page.addView(logHeader, matchWrap(6));
        logHeader.addView(label("运行日志", muted), weight(1, 0));
        TextView clear = text("清空", 11, green, MEDIUM);
        clear.setPadding(dp(8), dp(8), 0, dp(8));
        clear.setOnClickListener(v -> sendCommand("clear_log", null));
        logHeader.addView(clear);

        ScrollView logScroll = new ScrollView(this);
        logScroll.setVerticalScrollBarEnabled(true);
        logScroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        logScroll.setNestedScrollingEnabled(true);
        logScroll.setBackground(round(logBg, 18));
        logScroll.setClipToOutline(true);
        logView = text("等待连接…", 10.5f, logText, NORMAL);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextIsSelectable(false);
        logView.setLineSpacing(0f, 1.18f);
        logView.setPadding(dp(14), dp(12), dp(14), dp(12));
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
        page.addView(logScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(280)));
    }

    // ================= helpers =================

    private TextView text(String s, float sp, int color, Typeface typeface) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(typeface);
        return t;
    }

    private TextView label(String s, int color) {
        TextView t = text(s, 11, color, NORMAL);
        t.setLetterSpacing(0.10f);
        return t;
    }

    private ImageView icon(int res, int color, int sizeDp) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(color);
        return iv;
    }

    private View hair(int color) {
        View v = new View(this);
        v.setBackgroundColor(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    private GradientDrawable round(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private GradientDrawable pill(int color) {
        return round(color, 999);
    }

    private GradientDrawable pill(int color, int radiusDp) {
        return round(color, radiusDp);
    }

    private LinearLayout card(int radiusDp) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable d = new GradientDrawable();
        d.setColor(card);
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(dp(1), border);
        c.setBackground(d);
        return c;
    }

    private Button rippleButton(String label, int bg, int fg, int radiusDp, int strokeColor) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(15);
        b.setTextColor(fg);
        b.setAllCaps(false);
        b.setTypeface(BOLD);
        b.setStateListAnimator(null);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable content = round(bg, radiusDp);
        if (strokeColor != 0) content.setStroke(dp(1), strokeColor);
        RippleDrawable ripple = new RippleDrawable(
                ColorStateList.valueOf(rippleColor), content, null);
        b.setBackground(ripple);
        return b;
    }

    private LinearLayout.LayoutParams matchWrap(int marginBottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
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
            tvStatusChip.setText("未连接");
            tvStatusChip.setTextColor(amber);
            tvStatusChip.setBackground(pill(amberBg));
            tvHeroTitle.setText("今日未签到");
            ivHeroIcon.setImageResource(R.drawable.ic_circle);
            ivHeroIcon.setColorFilter(amber);
            heroIconBox.setBackground(pill(amberBg, 15));
            return;
        }
        try {
            JSONObject o = new JSONObject(json);
            boolean connected = o.optBoolean("connected", false);
            tvStatusChip.setText(connected ? "运行中" : "未连接");
            tvStatusChip.setTextColor(connected ? green : amber);
            tvStatusChip.setBackground(pill(connected ? greenBg : amberBg));

            boolean enabled = o.optBoolean("enabled", true);
            binding = true;
            switchEnabled.setChecked(enabled);
            binding = false;

            String nextTime = String.format(Locale.US, "%02d:%02d", o.optInt("hour", 8), o.optInt("minute", 0));
            tvServiceStatus.setText(enabled ? "运行中 · 每天 " + nextTime : "已暂停 · 不会自动签到");
            tvServiceStatus.setTextColor(enabled ? green : amber);

            String phone = o.optString("phone", "");
            String platform = o.optString("platform", "");
            boolean token = o.optBoolean("tokenCaptured", false);
            long exp = o.optLong("tokenExp", 0L);
            tvAccount.setText(maskPhone(phone));
            tvAccountSub.setText((platform.isEmpty() ? "ANDROID" : platform)
                    + " · " + (token ? "有效 " + remainText(exp) : "未获取"));

            boolean today = today().equals(o.optString("lastSignDate", ""));
            tvHeroTitle.setText(today ? "今日已签到" : "今日未签到");
            ivHeroIcon.setImageResource(today ? R.drawable.ic_check : R.drawable.ic_circle);
            ivHeroIcon.setColorFilter(today ? green : amber);
            heroIconBox.setBackground(pill(today ? greenBg : amberBg, 15));

            JSONObject info = o.optJSONObject("lastInfo");
            JSONObject clock = o.optJSONObject("lastClock");
            JSONObject points = o.optJSONObject("lastPoints");
            long days = info != null ? info.optLong("continueSignInDays", 0)
                    : (clock != null ? clock.optLong("continueSignInDays", 0) : 0);
            long total = info != null ? info.optLong("totalPointValue", 0)
                    : (points != null ? points.optLong("total", 0) : 0);
            long todayPts = info != null ? info.optLong("todayPointValue", 0)
                    : (points != null ? points.optLong("today", 0) : 0);
            JSONObject reward7 = o.optJSONObject("lastReward7");
            long rewardVal = reward7 != null ? reward7.optLong("reward7Value", 0) : 0;

            tvHeroSub.setText("连续签到 " + (days > 0 ? days + " 天" : "—")
                    + " · 总 E 值 " + (total > 0 ? total : "—"));
            tvStatDays.setText(days > 0 ? days + " 天" : "—");
            tvStatTotal.setText(total > 0 ? String.valueOf(total) : "—");
            tvStatToday.setText(todayPts > 0 ? String.valueOf(todayPts) : "—");
            tvStatReward.setText(rewardVal > 0 ? rewardVal + " E 值" : "暂无");

            String result = o.optString("lastResult", "");
            String msg = o.optString("lastMessage", "");
            if (today) {
                tvLastResult.setText("今日已签到");
                tvLastResult.setTextColor(green);
            } else {
                tvLastResult.setText(msg.isEmpty() ? "—" : msg);
                tvLastResult.setTextColor("success".equals(result) ? green : (result.isEmpty() ? text : amber));
            }
            long last = o.optLong("lastRunTime", 0L);
            tvLastRun.setText(last > 0 ? fmtTime(last) : "—");
            tvNextRun.setText("每天 " + nextTime);

            if (o.has("hour") && o.has("minute")) {
                Prefs.sp(this).edit().putInt("hour", o.optInt("hour", 8)).putInt("minute", o.optInt("minute", 0)).apply();
                updateTimeLabel();
            }
        } catch (Exception e) {
            tvStatusChip.setText("状态异常");
            tvStatusChip.setTextColor(amber);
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
