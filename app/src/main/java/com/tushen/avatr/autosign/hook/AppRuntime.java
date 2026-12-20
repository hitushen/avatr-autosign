package com.tushen.avatr.autosign.hook;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.provider.Settings;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import com.tushen.avatr.autosign.util.Logs;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;

public final class AppRuntime {
    public static final String TARGET_PACKAGE = "com.avatar.buyer.client";
    public static final String MODULE_PACKAGE = "com.tushen.avatr.autosign";
    public static final String ACTION_COMMAND = MODULE_PACKAGE + ".COMMAND";
    public static final String ACTION_STATUS = MODULE_PACKAGE + ".STATUS";
    public static final String ACTION_INTERNAL_ALARM = MODULE_PACKAGE + ".INTERNAL_ALARM";
    private static final String APP_ALARM_RECEIVER = "com.avatar.car.ui.widget.AlarmReceiver";
    private static final String PREFS = "avatr_autosign";
    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");
    private static final String TASK_CENTER_URL =
            "https://m.avatr.com/activities/community/taskCenter?isFullScreen=true&freshValue=1";

    private final Context context;
    private final ClassLoader cl;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile String token;
    private volatile String refreshToken;
    private volatile long tokenTime;
    private HeadlessSignIn current;

    public AppRuntime(Context context, ClassLoader cl) {
        this.context = context;
        this.cl = cl;
        try {
            java.io.File dir = new java.io.File(context.getFilesDir(), "avatr_autosign");
            dir.mkdirs();
            Logs.setFile(new java.io.File(dir, "hook.log"));
        } catch (Throwable ignored) {}
        this.prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        this.token = prefs.getString("token", "");
        this.refreshToken = prefs.getString("refresh_token", "");
        this.tokenTime = prefs.getLong("token_time", 0L);
        if (!this.token.isEmpty() && prefs.getString("last_phone", "").isEmpty()) {
            String phone = claimOf(this.token, "PHONE");
            if (!phone.isEmpty()) prefs.edit().putString("last_phone", phone).apply();
        }
    }

    public void start() {
        Logs.log("Runtime", "启动 pid=" + android.os.Process.myPid());
        installCommandReceiver();
        installAlarmReceiverHook();
        sendStatus();
        scheduleNextAlarm();
        if (isEnabled() && !isSignedToday()) {
            main.postDelayed(() -> io.execute(this::runSignIn), 8000L);
        }
        main.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    if (isEnabled() && !isSignedToday()) io.execute(AppRuntime.this::runSignIn);
                } finally {
                    main.postDelayed(this, 6L * 60L * 60L * 1000L);
                }
            }
        }, 6L * 60L * 60L * 1000L);
    }

    // ---------------- token ----------------

    public void onToken(String key, String value) {
        if (value == null) return;
        Matcher m = JWT.matcher(value);
        if (!m.find()) return;
        String jwt = m.group();
        String payload = payloadOf(jwt);
        if (payload.contains("accessSecret") || payload.contains("accessAppIdID")) {
            Logs.log("Token", "跳过 IVCS accessToken (len=" + jwt.length() + ")");
            return;
        }
        long exp = expOf(jwt);
        long now = System.currentTimeMillis() / 1000L;
        boolean longLived = exp > 0 && (exp - now) > 2L * 24 * 3600;
        String k = key == null ? "" : key.toLowerCase(Locale.ROOT);
        if (k.contains("refresh") || (!k.contains("login") && longLived)) {
            String phone = claimOf(jwt, "PHONE");
            storeRefreshToken(phone, jwt);
            if (!jwt.equals(refreshToken)) {
                refreshToken = jwt;
                prefs.edit().putString("refresh_token", jwt).apply();
                Logs.log("Token", "refreshToken (phone=" + phone + ", exp=" + exp + ")");
            }
            return;
        }
        setLoginToken(jwt, "prefs:" + key);
    }

    public void onLoginToken(String value, String source) {
        if (value == null || value.isEmpty()) return;
        Matcher m = JWT.matcher(value);
        if (!m.find()) return;
        String jwt = m.group();
        if (payloadOf(jwt).contains("accessSecret")) return;
        setLoginToken(jwt, source);
    }

    private void setLoginToken(String jwt, String source) {
        long now = System.currentTimeMillis() / 1000L;
        long newExp = expOf(jwt);
        if (newExp > 0 && newExp <= now) {
            Logs.log("Token", "忽略过期 token from " + source + " (exp=" + newExp + ")");
            return;
        }
        String cur = token;
        if (cur != null && !cur.isEmpty()) {
            long curExp = expOf(cur);
            if (curExp > now && newExp > 0 && newExp <= curExp) {
                Logs.log("Token", "保留更新的 token (cur exp=" + curExp + ", new exp=" + newExp + ", from " + source + ")");
                return;
            }
        }
        token = jwt;
        tokenTime = System.currentTimeMillis();
        String phone = claimOf(jwt, "PHONE");
        SharedPreferences.Editor pe = prefs.edit();
        pe.putString("token", jwt).putLong("token_time", tokenTime);
        if (!phone.isEmpty()) pe.putString("last_phone", phone);
        pe.apply();
        Logs.log("Token", "loginToken from " + source + " (phone=" + phone + ", exp=" + newExp + ")");
    }

    private static String extractJson(String json, String key) {
        if (json == null) return "";
        try {
            int i = json.indexOf("\"" + key + "\":");
            if (i < 0) return "";
            int s = i + key.length() + 3;
            if (s < json.length() && json.charAt(s) == '"') {
                int e = json.indexOf('"', s + 1);
                return json.substring(s + 1, e);
            }
            int e = s;
            while (e < json.length() && ",}]".indexOf(json.charAt(e)) < 0) e++;
            return json.substring(s, e).trim();
        } catch (Throwable t) { return ""; }
    }

    private static String payloadOf(String jwt) {
        try {
            String[] p = jwt.split("\\.");
            if (p.length < 2) return "";
            String b = p[1];
            while (b.length() % 4 != 0) b += "=";
            byte[] d = java.util.Base64.getUrlDecoder().decode(b);
            return new String(d, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Throwable t) { return ""; }
    }

    private static long expOf(String jwt) {
        try {
            String payload = payloadOf(jwt);
            int i = payload.indexOf("\"exp\":");
            if (i < 0) return 0;
            int s = i + 6, e = s;
            while (e < payload.length() && (Character.isDigit(payload.charAt(e)) || payload.charAt(e) == '-')) e++;
            return Long.parseLong(payload.substring(s, e));
        } catch (Throwable t) { return 0; }
    }

    private boolean hasLoginToken() {
        String t = token;
        if (t == null || t.isEmpty()) return false;
        long exp = expOf(t);
        long now = System.currentTimeMillis() / 1000L;
        return exp <= 0 || (exp - now > 0 && exp - now <= 2L * 24 * 3600);
    }

    private void captureTokenFromWebView() {
        try {
            Intent i = new Intent();
            i.setClassName(TARGET_PACKAGE, "com.avatar.module.webview.InvisibleBrowserActivity");
            i.putExtra("url", TASK_CENTER_URL);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS | Intent.FLAG_ACTIVITY_NO_HISTORY);
            context.startActivity(i);
            Logs.log("Token", "已启动 InvisibleBrowserActivity 捕获 Bridge token");
        } catch (Throwable t) {
            Logs.log("Token", "启动 InvisibleBrowserActivity 失败: " + t);
        }
    }

    // ---------------- device / refresh ----------------

    public void onDeviceHeader(String name, String value) {
        if (name == null || value == null || value.isEmpty()) return;
        String n = name.toLowerCase(Locale.ROOT);
        if (!isDeviceHeader(n)) return;
        if ("user-agent".equals(n) && value.toLowerCase(Locale.ROOT).startsWith("okhttp/")) return;
        try {
            JSONObject j = new JSONObject(prefs.getString("device_headers", "{}"));
            if (!value.equals(j.optString(n, ""))) {
                j.put(n, value);
                prefs.edit().putString("device_headers", j.toString()).apply();
                Logs.log("Header", n + " captured");
            }
        } catch (Throwable ignored) {}
    }

    private static boolean isDeviceHeader(String n) {
        switch (n) {
            case "os": case "system_version": case "application": case "device-number":
            case "app-version": case "channel": case "phone-model": case "sm-risk-black-box":
            case "user-agent":
                return true;
            default:
                return false;
        }
    }

    private JSONObject deviceHeaders() {
        try {
            return new JSONObject(prefs.getString("device_headers", "{}"));
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    private String opt(JSONObject o, String key, String def) {
        String v = o.optString(key, "");
        return v.isEmpty() ? def : v;
    }

    private String deviceId() {
        String v = deviceHeaders().optString("device-number", "");
        if (!v.isEmpty()) return v;
        return prefs.getString("device_id", "");
    }

    private String appVersion() {
        try {
            return context.getPackageManager().getPackageInfo(TARGET_PACKAGE, 0).versionName;
        } catch (Throwable t) {
            return "4.9.2";
        }
    }

    private String androidId() {
        try {
            return Settings.Secure.getString(context.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Throwable t) {
            return "";
        }
    }

    private String defaultUserAgent() {
        return "Avatar(SYSTEM_VERSION=" + Build.VERSION.RELEASE
                + ";APPLICATION=AVATR_APP;OS=android;CHANNEL=0;Accept=application/json"
                + ";PHONE-MODEL=" + Build.MODEL + ";APP-VERSION=" + appVersion()
                + ";Content-Type=application/json;)";
    }

    private Map<String, String> buildApiHeaders() {
        JSONObject dh = deviceHeaders();
        Map<String, String> map = new LinkedHashMap<>();
        map.put("Login-Token", token == null ? "" : token);
        map.put("Os", opt(dh, "os", "android"));
        map.put("System_version", opt(dh, "system_version", Build.VERSION.RELEASE));
        map.put("Application", opt(dh, "application", "AVATR_APP"));
        map.put("Device-Number", opt(dh, "device-number", androidId()));
        map.put("App-Version", opt(dh, "app-version", appVersion()));
        map.put("Channel", opt(dh, "channel", "0"));
        map.put("Phone-Model", opt(dh, "phone-model", Build.MODEL));
        map.put("Sm-Risk-Black-Box", opt(dh, "sm-risk-black-box", ""));
        String ua = opt(dh, "user-agent", "");
        if (ua.isEmpty() || ua.toLowerCase(Locale.ROOT).startsWith("okhttp/")) ua = defaultUserAgent();
        map.put("User-Agent", ua);
        return map;
    }

    private String claimOf(String jwt, String key) {
        return extractJson(payloadOf(jwt), key);
    }

    private String refreshTokenFor(String phone) {
        if (phone == null || phone.isEmpty()) return "";
        try {
            JSONObject j = new JSONObject(prefs.getString("refresh_tokens", "{}"));
            return j.optString(phone, "");
        } catch (Throwable t) {
            return "";
        }
    }

    private void storeRefreshToken(String phone, String jwt) {
        if (phone == null || phone.isEmpty() || jwt == null || jwt.isEmpty()) return;
        try {
            JSONObject j = new JSONObject(prefs.getString("refresh_tokens", "{}"));
            j.put(phone, jwt);
            prefs.edit().putString("refresh_tokens", j.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private void tryTokenRefresh() {
        try {
            String phone = prefs.getString("last_phone", "");
            if (phone.isEmpty()) {
                Logs.log("Token", "无当前账号手机号，跳过续期");
                return;
            }
            String refresh = refreshTokenFor(phone);
            String deviceId = deviceId();
            if (refresh.isEmpty() || deviceId.isEmpty()) {
                Logs.log("Token", "续期条件不足: refresh=" + !refresh.isEmpty()
                        + ", deviceId=" + !deviceId.isEmpty());
                return;
            }
            Logs.log("Token", "尝试 refreshToken 续期 (phone=" + phone + ")");
            String resp = AvatrApi.refreshToken(refresh, deviceId, buildApiHeaders());
            JSONObject o = new JSONObject(resp);
            int code = o.optInt("code", -1);
            if (code == 0) {
                JSONObject result = o.optJSONObject("result");
                if (result != null) {
                    String newLogin = result.optString("loginToken", "");
                    String newRefresh = result.optString("refreshToken", "");
                    String newDevice = result.optString("deviceId", "");
                    if (!newLogin.isEmpty()) setLoginToken(newLogin, "getNewToken");
                    if (!newRefresh.isEmpty()) {
                        String newPhone = claimOf(newLogin, "PHONE");
                        storeRefreshToken(newPhone.isEmpty() ? phone : newPhone, newRefresh);
                    }
                    if (!newDevice.isEmpty()) prefs.edit().putString("device_id", newDevice).apply();
                    Logs.log("Token", "续期成功 code=0");
                }
            } else {
                Logs.log("Token", "续期失败 code=" + code + " msg=" + o.optString("message", ""));
            }
        } catch (Throwable t) {
            Logs.log("Token", "续期异常: " + t);
        }
    }

    private boolean shouldRetry(String json) {
        if (json == null) return true;
        try {
            JSONObject o = new JSONObject(json);
            if (o.optBoolean("ok", false)) return false;
            if (o.optBoolean("review", false) || o.optBoolean("reject", false)) return false;
            if (o.optBoolean("already", false)) return false;
            String msg = o.optString("message", "");
            return msg.contains("超时") || msg.contains("网络") || msg.contains("创建失败")
                    || msg.contains("未就绪") || msg.contains("签到失败") || msg.isEmpty();
        } catch (Throwable t) {
            return true;
        }
    }

    private String messageOf(String json) {
        if (json == null) return "";
        try {
            return new JSONObject(json).optString("message", "");
        } catch (Throwable t) {
            return "";
        }
    }

    // ---------------- commands ----------------

    private void installCommandReceiver() {
        try {
            BroadcastReceiver receiver = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent intent) {
                    if (intent == null || !ACTION_COMMAND.equals(intent.getAction())) return;
                    String cmd = intent.getStringExtra("cmd");
                    Logs.log("Cmd", "收到: " + cmd);
                    if ("sign_now".equals(cmd)) {
                        io.execute(AppRuntime.this::runSignIn);
                    } else if ("set_enabled".equals(cmd)) {
                        boolean enabled = intent.getBooleanExtra("enabled", true);
                        prefs.edit().putBoolean("enabled", enabled).apply();
                        if (enabled) scheduleNextAlarm(); else cancelAlarm();
                        Logs.log("Cmd", "自动签到服务: " + (enabled ? "开启" : "关闭"));
                        sendStatus();
                    } else if ("request_status".equals(cmd)) {
                        sendStatus();
                    } else if ("set_schedule".equals(cmd)) {
                        int h = intent.getIntExtra("hour", 9);
                        int m = intent.getIntExtra("minute", 0);
                        prefs.edit().putInt("hour", h).putInt("minute", m).apply();
                        scheduleNextAlarm();
                        sendStatus();
                    } else if ("clear_log".equals(cmd)) {
                        Logs.clear();
                        sendStatus();
                    }
                }
            };
            IntentFilter filter = new IntentFilter(ACTION_COMMAND);
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(receiver, filter);
            }
            Logs.log("Runtime", "命令接收器已注册");
        } catch (Throwable t) {
            Logs.log("Runtime", "注册命令接收器失败: " + t);
        }
    }

    private void installAlarmReceiverHook() {
        try {
            Class<?> cls = XposedHelpers.findClass(APP_ALARM_RECEIVER, cl);
            XposedHelpers.findAndHookMethod(cls, "onReceive", Context.class, Intent.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Intent intent = (Intent) param.args[1];
                    if (intent == null || !ACTION_INTERNAL_ALARM.equals(intent.getAction())) return;
                    Logs.log("Alarm", "内部闹钟触发（无 root）");
                    BroadcastReceiver.PendingResult pending = null;
                    try { pending = ((BroadcastReceiver) param.thisObject).goAsync(); } catch (Throwable ignored) {}
                    final BroadcastReceiver.PendingResult fin = pending;
                    io.execute(() -> {
                        try {
                            runSignIn();
                        } finally {
                            if (fin != null) { try { fin.finish(); } catch (Throwable ignored) {} }
                        }
                    });
                }
            });
            Logs.log("Alarm", "AlarmReceiver hook installed");
        } catch (Throwable t) {
            Logs.log("Alarm", "AlarmReceiver hook failed: " + t);
        }
    }

    private void scheduleNextAlarm() {
        if (!isEnabled()) { cancelAlarm(); return; }
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) { Logs.log("Alarm", "AlarmManager null"); return; }
            Intent intent = new Intent();
            intent.setClassName(TARGET_PACKAGE, APP_ALARM_RECEIVER);
            intent.setAction(ACTION_INTERNAL_ALARM);
            intent.putExtra("autosign", true);
            PendingIntent pi = PendingIntent.getBroadcast(context, 2001, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, prefs.getInt("hour", 9));
            cal.set(Calendar.MINUTE, prefs.getInt("minute", 0));
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            if (cal.getTimeInMillis() <= System.currentTimeMillis()) cal.add(Calendar.DAY_OF_YEAR, 1);
            long trigger = cal.getTimeInMillis();
            boolean exact = false;
            if (Build.VERSION.SDK_INT >= 31) {
                try { exact = am.canScheduleExactAlarms(); } catch (Throwable ignored) {}
            }
            if (exact) {
                try {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
                    Logs.log("Alarm", "使用精确闹钟: " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(cal.getTime()));
                } catch (SecurityException se) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
                    Logs.log("Alarm", "精确闹钟被拒绝，回退窗口闹钟");
                }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, pi);
                Logs.log("Alarm", "精确闹钟未授权，使用窗口闹钟: " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(cal.getTime()));
            }
        } catch (Throwable t) {
            Logs.log("Alarm", "调度失败: " + t);
        }
    }

    // ---------------- sign in ----------------

    private void runSignIn() {
        if (!isEnabled()) { Logs.log("Sign", "自动签到已关闭"); return; }
        if (!running.compareAndSet(false, true)) { Logs.log("Sign", "已有任务在执行"); return; }
        PowerManager.WakeLock wl = null;
        try {
            Logs.log("Sign", "========== 开始无感签到 ==========");
            if (!hasLoginToken()) {
                Logs.log("Sign", "loginToken 缺失/过期，尝试捕获或续期");
                captureTokenFromWebView();
                long deadline = System.currentTimeMillis() + 15000L;
                while (!hasLoginToken() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(500L);
                }
                if (!hasLoginToken()) tryTokenRefresh();
            }
            if (!hasLoginToken()) {
                fail("登录态失效，请打开阿维塔 App 刷新登录");
                return;
            }
            try {
                PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
                if (pm != null) {
                    wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AvatrAutoSign:run");
                    wl.acquire(300000L);
                }
            } catch (Throwable ignored) {}

            String lastJson = null;
            int maxAttempts = 3;
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                if (!hasLoginToken()) {
                    Logs.log("Sign", "token 失效，重试续期");
                    tryTokenRefresh();
                    if (!hasLoginToken()) break;
                }
                final String tok = token;
                final CountDownLatch latch = new CountDownLatch(1);
                final String[] out = new String[1];
                main.post(() -> {
                    try {
                        current = new HeadlessSignIn(context, tok, (ok, message, json) -> {
                            out[0] = json;
                            latch.countDown();
                        });
                        current.start();
                    } catch (Throwable t) {
                        out[0] = "{\"ok\":false,\"message\":\"" + safe(t.getMessage()) + "\"}";
                        latch.countDown();
                    }
                });
                boolean completed = latch.await(85, TimeUnit.SECONDS);
                if (!completed) {
                    Logs.log("Sign", "第 " + attempt + " 次执行超时");
                    final HeadlessSignIn c = current;
                    if (c != null) main.post(c::destroy);
                    lastJson = "{\"ok\":false,\"message\":\"页面执行超时\"}";
                } else {
                    lastJson = out[0];
                }
                if (!shouldRetry(lastJson)) break;
                if (attempt < maxAttempts) {
                    long backoff = attempt == 1 ? 5000L : 15000L;
                    Logs.log("Sign", "第 " + attempt + " 次失败，" + (backoff / 1000) + "s 后重试: " + messageOf(lastJson));
                    Thread.sleep(backoff);
                } else {
                    Logs.log("Sign", "达到最大重试次数: " + messageOf(lastJson));
                }
            }
            handleResult(lastJson);
        } catch (Throwable t) {
            Logs.log("Sign", "异常: " + t);
            fail("异常: " + t.getMessage());
        } finally {
            if (wl != null) { try { wl.release(); } catch (Throwable ignored) {} }
            running.set(false);
        }
    }

    private void handleResult(String json) {
        try {
            JSONObject o = new JSONObject(json == null ? "{}" : json);
            boolean ok = o.optBoolean("ok", false);
            String msg = o.optString("message", "");
            JSONObject clock = o.optJSONObject("clock");
            JSONObject reward = o.optJSONObject("reward");
            JSONObject reward7 = o.optJSONObject("reward7");
            JSONObject points = o.optJSONObject("points");
            JSONObject info = o.optJSONObject("info");
            String bundle = o.optString("bundle", "");
            SharedPreferences.Editor e = prefs.edit();
            if (!bundle.isEmpty()) e.putString("last_bundle", bundle);
            e.putLong("last_run_time", System.currentTimeMillis());
            if (clock != null) e.putString("last_clock", clock.toString());
            if (reward != null) e.putString("last_reward", reward.toString());
            if (reward7 != null) e.putString("last_reward7", reward7.toString());
            if (points != null) e.putString("last_points", points.toString());
            if (info != null) e.putString("last_info", info.toString());
            if (ok) {
                e.putString("last_result", "success");
                e.putString("last_message", msg);
                e.putString("last_sign_date", today());
            } else if (isSignedToday()) {
                e.putString("last_result", "success");
                e.putString("last_message", "今日已签到");
                msg = "今日已签到";
            } else {
                e.putString("last_result", "failed");
                e.putString("last_message", msg);
            }
            e.apply();
            Logs.log("Sign", (ok ? "成功: " : (isSignedToday() ? "今日已签到: " : "失败: ")) + msg);
            scheduleNextAlarm();
            sendStatus();
        } catch (Throwable t) {
            fail("结果解析失败: " + t.getMessage());
        }
    }

    private void fail(String msg) {
        prefs.edit()
                .putLong("last_run_time", System.currentTimeMillis())
                .putString("last_result", "failed")
                .putString("last_message", msg)
                .apply();
        Logs.log("Sign", "失败: " + msg);
        scheduleNextAlarm();
        sendStatus();
    }

    private void sendStatus() {
        try {
            JSONObject o = new JSONObject();
            o.put("connected", true);
            o.put("enabled", isEnabled());
            o.put("tokenCaptured", hasLoginToken());
            o.put("loginTokenCaptured", hasLoginToken());
            o.put("refreshTokenCaptured", refreshToken != null && !refreshToken.isEmpty());
            o.put("tokenTime", tokenTime);
            o.put("lastRunTime", prefs.getLong("last_run_time", 0L));
            o.put("lastResult", prefs.getString("last_result", ""));
            o.put("lastMessage", prefs.getString("last_message", ""));
            o.put("lastSignDate", prefs.getString("last_sign_date", ""));
            String lc = prefs.getString("last_clock", null);
            if (lc != null) o.put("lastClock", new JSONObject(lc));
            String lr = prefs.getString("last_reward", null);
            if (lr != null) o.put("lastReward", new JSONObject(lr));
            String lr7 = prefs.getString("last_reward7", null);
            if (lr7 != null) o.put("lastReward7", new JSONObject(lr7));
            String lp = prefs.getString("last_points", null);
            if (lp != null) o.put("lastPoints", new JSONObject(lp));
            String li = prefs.getString("last_info", null);
            if (li != null) o.put("lastInfo", new JSONObject(li));
            String payload = payloadOf(token);
            o.put("phone", extractJson(payload, "PHONE"));
            o.put("lastPhone", prefs.getString("last_phone", ""));
            o.put("bundle", prefs.getString("last_bundle", ""));
            o.put("refreshReady", !refreshTokenFor(prefs.getString("last_phone", "")).isEmpty());
            o.put("platform", extractJson(payload, "platform"));
            o.put("tokenExp", expOf(token));
            o.put("hour", prefs.getInt("hour", 9));
            o.put("minute", prefs.getInt("minute", 0));
            o.put("moduleVersion", "1.0.0");
            Intent i = new Intent(ACTION_STATUS);
            i.setPackage(MODULE_PACKAGE);
            i.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
            i.putExtra("status", o.toString());
            i.putExtra("log", Logs.dump());
            context.sendBroadcast(i);
        } catch (Throwable t) {
            Logs.log("Runtime", "发送状态失败: " + t);
        }
    }

    private void cancelAlarm() {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent intent = new Intent();
            intent.setClassName(TARGET_PACKAGE, APP_ALARM_RECEIVER);
            intent.setAction(ACTION_INTERNAL_ALARM);
            PendingIntent pi = PendingIntent.getBroadcast(context, 2001, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            am.cancel(pi);
            Logs.log("Alarm", "已取消定时任务");
        } catch (Throwable t) {
            Logs.log("Alarm", "取消定时失败: " + t);
        }
    }

    private boolean isEnabled() { return prefs.getBoolean("enabled", true); }
    private boolean isSignedToday() { return today().equals(prefs.getString("last_sign_date", "")); }
    private static String today() { return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()); }
    private static String safe(String s) { return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\""); }
}
