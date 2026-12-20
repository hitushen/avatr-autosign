package com.tushen.avatr.autosign;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.tushen.avatr.autosign.util.Logs;
import com.tushen.avatr.autosign.util.Prefs;

import org.json.JSONObject;

public class StatusReceiver extends BroadcastReceiver {
    public static final String ACTION_STATUS = "com.tushen.avatr.autosign.STATUS";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_STATUS.equals(intent.getAction())) return;
        String status = intent.getStringExtra("status");
        String log = intent.getStringExtra("log");
        SharedPreferences sp = Prefs.sp(context);
        sp.edit().putString("last_status", status).putString("last_log", log).apply();
        Logs.log("Status", "收到运行状态");
        MainActivity.publish(status, log);
        try {
            JSONObject o = new JSONObject(status);
            if ("failed".equals(o.optString("lastResult"))) {
                long run = o.optLong("lastRunTime", 0L);
                long lastNotified = sp.getLong("last_notified_run", 0L);
                if (run > lastNotified && System.currentTimeMillis() - run < 3600_000L) {
                    Notifier.notifyFailure(context, o.optString("lastMessage", "签到失败"));
                    sp.edit().putLong("last_notified_run", run).apply();
                }
            }
        } catch (Throwable ignored) {}
    }
}
