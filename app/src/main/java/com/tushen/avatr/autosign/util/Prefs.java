package com.tushen.avatr.autosign.util;

import android.content.Context;
import android.content.SharedPreferences;

public final class Prefs {
    private static final String NAME = "config";

    private Prefs() {}

    public static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    public static boolean enabled(Context c) {
        return sp(c).getBoolean("enabled", true);
    }

    public static int hour(Context c) {
        return sp(c).getInt("hour", 9);
    }

    public static int minute(Context c) {
        return sp(c).getInt("minute", 0);
    }
}
