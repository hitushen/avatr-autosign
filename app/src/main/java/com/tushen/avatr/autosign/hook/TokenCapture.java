package com.tushen.avatr.autosign.hook;

import com.tushen.avatr.autosign.util.Logs;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

public final class TokenCapture {
    private static final Pattern JWT = Pattern.compile("eyJ[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+");

    private TokenCapture() {}

    public static void install(ClassLoader cl, AppRuntime runtime) {
        hookEncryptedPrefs(cl, runtime);
        hookCipher(runtime);
        hookOkHttp(cl, runtime);
    }

    private static void hookEncryptedPrefs(ClassLoader cl, final AppRuntime runtime) {
        try {
            Class<?> c = XposedHelpers.findClass("androidx.security.crypto.EncryptedSharedPreferences", cl);
            XposedBridge.hookAllMethods(c, "getString", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object v = param.getResult();
                    if (v instanceof String) check(String.valueOf(param.args[0]), (String) v, runtime);
                }
            });
            XposedBridge.hookAllMethods(c, "getAll", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    Object v = param.getResult();
                    if (v instanceof Map) {
                        for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                            if (e.getValue() instanceof String) {
                                check(String.valueOf(e.getKey()), (String) e.getValue(), runtime);
                            }
                        }
                    }
                }
            });
            Logs.log("Token", "EncryptedSharedPreferences hook installed");
        } catch (Throwable t) {
            Logs.log("Token", "EncryptedSharedPreferences hook skipped: " + t.getMessage());
        }
    }

    private static void hookCipher(final AppRuntime runtime) {
        XposedBridge.hookAllMethods(Cipher.class, "doFinal", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object v = param.getResult();
                if (!(v instanceof byte[])) return;
                byte[] b = (byte[]) v;
                if (b.length < 60 || b.length > 20000) return;
                String s = new String(b, StandardCharsets.ISO_8859_1);
                if (s.startsWith("eyJ") || s.contains("eyJ")) check("", s, runtime);
            }
        });
        Logs.log("Token", "Cipher hook installed");
    }

    private static void hookOkHttp(ClassLoader cl, final AppRuntime runtime) {
        try {
            Class<?> b = XposedHelpers.findClass("okhttp3.Request$Builder", cl);
            XposedBridge.hookAllMethods(b, "header", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    checkArgs(param, runtime);
                }
            });
            XposedBridge.hookAllMethods(b, "addHeader", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    checkArgs(param, runtime);
                }
            });
            Logs.log("Token", "OkHttp hook installed");
        } catch (Throwable t) {
            Logs.log("Token", "OkHttp hook skipped: " + t.getMessage());
        }
    }

    private static void checkArgs(XC_MethodHook.MethodHookParam param, AppRuntime runtime) {
        if (param.args.length < 2) return;
        if (!"login-token".equalsIgnoreCase(String.valueOf(param.args[0]))) return;
        Object v = param.args[1];
        if (v instanceof String) check("login-token", (String) v, runtime);
    }

    private static void check(String key, String value, AppRuntime runtime) {
        if (value == null || value.isEmpty()) return;
        Matcher m = JWT.matcher(value);
        if (m.find()) runtime.onToken(key, m.group());
    }
}
