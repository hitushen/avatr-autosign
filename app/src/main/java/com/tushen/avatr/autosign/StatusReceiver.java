package com.tushen.avatr.autosign;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import com.tushen.avatr.autosign.util.Logs;
import com.tushen.avatr.autosign.util.Prefs;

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
    }
}
