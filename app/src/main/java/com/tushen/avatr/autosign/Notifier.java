package com.tushen.avatr.autosign;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

/** 签到失败时的静默通知。 */
public final class Notifier {
    private static final String CHANNEL = "avatr_autosign";
    private static final int ID = 2001;

    private Notifier() {}

    private static void ensureChannel(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, "签到提醒", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("自动签到失败提醒");
        ch.setSound(null, null);
        nm.createNotificationChannel(ch);
    }

    public static void notifyFailure(Context c, String message) {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                return;
            }
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            ensureChannel(c);
            Notification.Builder b = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(android.R.drawable.stat_notify_error)
                    .setContentTitle("阿维塔签到失败")
                    .setContentText(message)
                    .setStyle(new Notification.BigTextStyle().bigText(message))
                    .setAutoCancel(true);
            nm.notify(ID, b.build());
        } catch (Throwable ignored) {}
    }
}
