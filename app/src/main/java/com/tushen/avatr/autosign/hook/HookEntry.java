package com.tushen.avatr.autosign.hook;

import android.app.Application;
import android.content.Context;

import com.tushen.avatr.autosign.util.Logs;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class HookEntry implements IXposedHookLoadPackage {
    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (!AppRuntime.TARGET_PACKAGE.equals(lpparam.packageName)) return;
        if (!AppRuntime.TARGET_PACKAGE.equals(lpparam.processName)) {
            Logs.log("Hook", "skip process " + lpparam.processName);
            return;
        }
        Logs.log("Hook", "loaded into " + lpparam.packageName);
        XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Context ctx = (Context) param.args[0];
                try {
                    AppRuntime runtime = new AppRuntime(ctx, lpparam.classLoader);
                    TokenCapture.install(lpparam.classLoader, runtime);
                    WebViewTokenCapture.install(runtime);
                    runtime.start();
                    Logs.log("Hook", "runtime started");
                } catch (Throwable t) {
                    Logs.log("Hook", "start failed: " + t);
                }
            }
        });
    }
}
