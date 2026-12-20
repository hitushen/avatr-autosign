package com.tushen.avatr.autosign.hook;

import android.os.Handler;
import android.os.Looper;
import android.webkit.WebView;

import com.tushen.avatr.autosign.util.Logs;


import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;

/** 从 App 自己的 WebView 里读取原生注入的 Bridge.appInfo.token（真正的 loginToken）。 */
public final class WebViewTokenCapture {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private WebViewTokenCapture() {}

    public static void install(final AppRuntime runtime) {
        try {
            XposedHelpers.findAndHookMethod(WebView.class, "loadUrl", String.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    String url = (String) param.args[0];
                    if (url != null && (url.contains("m.avatr.com") || url.contains("avatr.com"))) {
                        schedule((WebView) param.thisObject, runtime, 0);
                    }
                }
            });
            XposedHelpers.findAndHookMethod(WebView.class, "loadUrl", String.class, Map.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    String url = (String) param.args[0];
                    if (url != null && (url.contains("m.avatr.com") || url.contains("avatr.com"))) {
                        schedule((WebView) param.thisObject, runtime, 0);
                    }
                }
            });
            Logs.log("Token", "WebView Bridge 捕获 hook installed");
        } catch (Throwable t) {
            Logs.log("Token", "WebView Bridge hook failed: " + t);
        }
    }

    private static void schedule(final WebView wv, final AppRuntime runtime, final int attempt) {
        MAIN.postDelayed(() -> probe(wv, runtime, attempt), attempt == 0 ? 2000L : 3000L);
    }

    private static void probe(final WebView wv, final AppRuntime runtime, final int attempt) {
        try {
            String js = "(function(){try{return navigator.userAgent}catch(e){return ''}})()";
            wv.evaluateJavascript(js, value -> {
                try {
                    String ua = unquote(value);
                    if (ua == null || ua.isEmpty()) {
                        if (attempt < 4) schedule(wv, runtime, attempt + 1);
                        return;
                    }
                    int i = ua.indexOf("Avatar(");
                    int j = i >= 0 ? ua.indexOf(')', i) : -1;
                    if (i < 0 || j <= i) {
                        if (attempt < 4) schedule(wv, runtime, attempt + 1);
                        return;
                    }
                    String inner = ua.substring(i + 7, j);
                    String token = "", isLogin = "", ver = "";
                    for (String part : inner.split(";")) {
                        int eq = part.indexOf('=');
                        if (eq <= 0) continue;
                        String k = part.substring(0, eq), v = part.substring(eq + 1);
                        if ("token".equals(k)) token = v;
                        else if ("isLogin".equals(k)) isLogin = v;
                        else if ("avatrVersion".equals(k)) ver = v;
                    }
                    Logs.log("Token", "WebView UA: isLogin=" + isLogin + " ver=" + ver
                            + " tokenLen=" + token.length());
                    if (ua.contains("Avatar(")) runtime.onDeviceHeader("user-agent", ua);
                    if (!token.isEmpty()) runtime.onLoginToken(token, "webview-ua");
                } catch (Throwable t) {
                    Logs.log("Token", "WebView UA 解析失败: " + t);
                    if (attempt < 4) schedule(wv, runtime, attempt + 1);
                }
            });
        } catch (Throwable t) {
            Logs.log("Token", "WebView UA probe 失败: " + t);
        }
    }

    static String unquote(String value) {
        if (value == null || value.isEmpty() || "null".equals(value)) return null;
        try {
            Object o = new org.json.JSONTokener(value).nextValue();
            return o instanceof String ? (String) o : null;
        } catch (Exception e) { return null; }
    }
}
