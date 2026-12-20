package com.tushen.avatr.autosign.util;

import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

public final class Logs {
    private static final ArrayDeque<String> BUFFER = new ArrayDeque<>();
    private static final int MAX = 500;
    private static final SimpleDateFormat FMT = new SimpleDateFormat("MM-dd HH:mm:ss", Locale.US);
    private static File logFile;

    private Logs() {}

    public static synchronized void setFile(File f) {
        logFile = f;
        try {
            if (f != null && f.getParentFile() != null) f.getParentFile().mkdirs();
        } catch (Throwable ignored) {}
    }

    public static synchronized void log(String tag, String msg) {
        String line = FMT.format(new Date()) + " [" + tag + "] " + msg;
        BUFFER.addLast(line);
        while (BUFFER.size() > MAX) BUFFER.pollFirst();
        try { de.robv.android.xposed.XposedBridge.log("[AvatrAutoSign] " + line); } catch (Throwable ignored) {}
        try { android.util.Log.i("AvatrAutoSign", line); } catch (Throwable ignored) {}
        try {
            File f = logFile;
            if (f != null) {
                if (f.exists() && f.length() > 512L * 1024L) {
                    File old = new File(f.getParentFile(), f.getName() + ".1");
                    if (old.exists()) old.delete();
                    f.renameTo(old);
                }
                try (PrintWriter pw = new PrintWriter(new FileWriter(f, true))) {
                    pw.println(line);
                }
            }
        } catch (Throwable ignored) {}
    }

    public static synchronized String dump() {
        StringBuilder sb = new StringBuilder();
        for (String s : BUFFER) sb.append(s).append('\n');
        return sb.toString();
    }

    public static synchronized void clear() { BUFFER.clear(); }
}
