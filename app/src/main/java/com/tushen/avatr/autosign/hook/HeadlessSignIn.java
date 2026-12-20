package com.tushen.avatr.autosign.hook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.tushen.avatr.autosign.util.Logs;

import org.json.JSONObject;

public final class HeadlessSignIn {
    public interface Callback { void onResult(boolean ok, String message, String json); }

    private static final String URL = "https://m.avatr.com/activities/community/taskCenter?isFullScreen=true&freshValue=1";

    private static final String JS = """
(function(){
  try {
    window.__avatrAutosign = { started: Date.now(), result: null, log: [], responses: [] };
    var S = window.__avatrAutosign;
    var CODE = { SUCCESS: 0, ALREADY: 10402, MIDDLE_RISK: 901018, HIGH_RISK: 110000 };
    var bundle = "";
    try { var bs = document.querySelector('script[type="module"]'); if (bs && bs.src) bundle = bs.src; } catch(e) {}
    function log(m){ try{ S.log.push(String(m)); }catch(e){} }

    try {
      if (!window.__autosignXhrPatched) {
        window.__autosignXhrPatched = true;
        var origOpen = XMLHttpRequest.prototype.open;
        var origSend = XMLHttpRequest.prototype.send;
        XMLHttpRequest.prototype.open = function(method, url){
          this.__autosignUrl = url;
          return origOpen.apply(this, arguments);
        };
        XMLHttpRequest.prototype.send = function(){
          var self = this;
          var url = self.__autosignUrl || '';
          if (url.indexOf('/api/v6/signIn/') >= 0) {
            self.addEventListener('loadend', function(){
              try { S.responses.push({url:url, status:self.status, response:(self.responseText||'').slice(0,3000)}); } catch(e){}
            });
          }
          return origSend.apply(this, arguments);
        };
      }
    } catch(e) { log('xhr patch error: ' + e); }

    try {
      if (!window.__autosignFetchPatched && window.fetch) {
        window.__autosignFetchPatched = true;
        var origFetch = window.fetch;
        window.fetch = function(input, init) {
          var url = (typeof input === 'string') ? input : ((input && input.url) || '');
          var p = origFetch.apply(this, arguments);
          if (url.indexOf('/api/v6/signIn/') >= 0) {
            return p.then(function(res) {
              try {
                var clone = res.clone();
                clone.text().then(function(t) {
                  try { S.responses.push({url:url, status:res.status, response:(t||'').slice(0,3000)}); } catch(e) {}
                });
              } catch(e) {}
              return res;
            });
          }
          return p;
        };
      }
    } catch(e) { log('fetch patch error: ' + e); }

    function isStore(o){
      return o && typeof o === "object" &&
        typeof o.handleClockFn === "function" &&
        typeof o.receive7DayRewardFn === "function";
    }
    function findStore(){
      try {
        var root = document.getElementById("root");
        if (!root) return null;
        var keys = Object.keys(root);
        var ck = null;
        for (var i=0;i<keys.length;i++){ if (keys[i].indexOf("__reactContainer$")===0){ ck=keys[i]; break; } }
        if (!ck) return null;
        var queue = [root[ck]];
        var seen = new Set();
        while (queue.length) {
          var f = queue.pop();
          if (!f || seen.has(f)) continue;
          seen.add(f);
          var p = f.memoizedProps;
          if (p) {
            for (var k in p) {
              var v = p[k];
              if (isStore(v)) return v;
              if (v && typeof v === "object") {
                if (isStore(v.taskcenter)) return v.taskcenter;
                if (isStore(v.store)) return v.store;
                if (v.store && isStore(v.store.taskcenter)) return v.store.taskcenter;
              }
            }
          }
          var st = f.memoizedState, depth = 0;
          while (st && depth < 30) {
            var ms = st.memoizedState;
            if (isStore(ms)) return ms;
            if (ms && typeof ms === "object") {
              if (isStore(ms.taskcenter)) return ms.taskcenter;
              if (isStore(ms.store)) return ms.store;
              if (ms.store && isStore(ms.store.taskcenter)) return ms.store.taskcenter;
            }
            st = st.next; depth++;
          }
          if (f.child) queue.push(f.child);
          if (f.sibling) queue.push(f.sibling);
          if (f.alternate) queue.push(f.alternate);
        }
      } catch(e) { log("findStore error: " + e); }
      return null;
    }
    function clickByText(texts){
      var all = document.querySelectorAll("button, div, span, a, [role=button]");
      for (var i=0;i<texts.length;i++){
        var t = texts[i];
        for (var j=0;j<all.length;j++){
          var el = all[j];
          var txt = (el.textContent || "").replace(/\s+/g, "").trim();
          if (txt === t) {
            var r = el.getBoundingClientRect();
            if (r.width > 0 && r.height > 0) { el.click(); return true; }
          }
        }
      }
      return false;
    }
    function queueHas(store, name){
      try { return (store.modalQueue || []).indexOf(name) >= 0; } catch(e){ return false; }
    }
    function signResponse(){
      var rs = S.responses || [];
      for (var i=0;i<rs.length;i++){
        if (rs[i].url.indexOf('signInRiskVerify') >= 0) return rs[i];
      }
      return null;
    }
    function waitResponses(minCount, timeoutMs){
      return new Promise(function(resolve){
        var start = Date.now();
        var iv = setInterval(function(){
          var rs = S.responses || [];
          if (rs.length >= minCount || Date.now() - start > timeoutMs) { clearInterval(iv); resolve(rs); }
        }, 300);
      });
    }
    function parseSignResponse(){
      var resp = signResponse();
      var out = { code:null, msg:'', risk:'' };
      if (resp) {
        try {
          var j = JSON.parse(resp.response);
          out.code = j.code; out.msg = j.message || '';
          out.risk = j.result && j.result.signInRiskResult ? j.result.signInRiskResult.riskDecisionCode : '';
        } catch(e) {}
      }
      return out;
    }
    async function main(){
      var store = findStore();
      if (!store) {
        log("store not found, fallback click");
        var clicked = clickByText(["签到","立即签到","今日签到","点击签到"]);
        if (!clicked) {
          S.result = { ok:false, message:"store not found and no sign-in button", fallback:true, bundle:bundle, time:Date.now() };
          return;
        }
        await waitResponses(1, 30000);
        var pr = parseSignResponse();
        var ok0 = pr.code === CODE.SUCCESS || pr.code === CODE.ALREADY;
        S.result = {
          ok: ok0, already: pr.code === CODE.ALREADY, success: pr.code === CODE.SUCCESS,
          message: ok0 ? (pr.code === CODE.ALREADY ? "今日已签到" : "签到成功")
                       : ("签到失败" + (pr.code != null ? " [code=" + pr.code + "]" : "") + (pr.msg ? ": " + pr.msg : "")),
          fallback:true, bundle:bundle, code:pr.code, msg:pr.msg, risk:pr.risk, time:Date.now()
        };
        return;
      }

      log("waiting page data");
      for (var w=0; w<20; w++) {
        if (store.taskClockInfo && (store.totalPointValue || store.todayPointValue)) break;
        await new Promise(function(r){ setTimeout(r, 300); });
      }
      try { await store.getTaskClockInfo(); } catch(e) { log("getTaskClockInfo error: " + e); }
      try { await store.getTaskPointValue(); } catch(e) { log("getTaskPointValue error: " + e); }

      log("calling handleClockFn");
      try { await store.handleClockFn(); } catch(e) { log("handleClockFn error: " + e); }
      await new Promise(function(r){ setTimeout(r, 800); });

      try { await store.getTaskClockInfo(); } catch(e) {}
      try { await store.getTaskPointValue(); } catch(e) {}

      var resp = signResponse();
      var code = null, msg = '', risk = '';
      if (resp) {
        try {
          var j = JSON.parse(resp.response);
          code = j.code; msg = j.message || '';
          risk = j.result && j.result.signInRiskResult ? j.result.signInRiskResult.riskDecisionCode : '';
        } catch(e) {}
      }
      var infoNow = store.taskClockInfo || null;
      var alreadyByInfo = !!(infoNow && (
        (infoNow.todayPointValue || 0) > 0 ||
        infoNow.todaySignIn === true ||
        infoNow.isTodaySign === true ||
        infoNow.todaySignInFlag === true
      ));
      var success = code === CODE.SUCCESS || (code === null && queueHas(store, "CLOCK_REWARD"));
      var already = code === CODE.ALREADY || alreadyByInfo;
      log("already check: code=" + code + " alreadyByInfo=" + alreadyByInfo + " todayPointValue=" + (infoNow ? infoNow.todayPointValue : "n/a"));
      var review = (code === CODE.MIDDLE_RISK || code === CODE.HIGH_RISK) ? risk === 'Review' : queueHas(store, "MIDDLE_RISK");
      var reject = (code === CODE.MIDDLE_RISK || code === CODE.HIGH_RISK) ? risk === 'Reject' : queueHas(store, "HIGH_RISK");

      if (code === null && !success && !already && !review && !reject) {
        log("no store result, fallback click");
        if (clickByText(["签到","立即签到","今日签到","点击签到"])) {
          await waitResponses(1, 30000);
          var pr2 = parseSignResponse();
          code = pr2.code; msg = pr2.msg; risk = pr2.risk;
          success = code === CODE.SUCCESS || (code === null && queueHas(store, "CLOCK_REWARD"));
          already = code === CODE.ALREADY || alreadyByInfo;
          review = (code === CODE.MIDDLE_RISK || code === CODE.HIGH_RISK) ? risk === 'Review' : queueHas(store, "MIDDLE_RISK");
          reject = (code === CODE.MIDDLE_RISK || code === CODE.HIGH_RISK) ? risk === 'Reject' : queueHas(store, "HIGH_RISK");
        }
      }

      var clock = store.taskClockResult || null;
      log("after sign: code=" + code + " msg=" + msg + " risk=" + risk + " success=" + success + " already=" + already);

      var reward = null;
      if (success) {
        try { store.updateModalQueue && store.updateModalQueue("CLOCK_REWARD", "remove"); } catch(e){}
        clickByText(["知道了","我知道了","关闭"]);
        try {
          log("calling receive7DayRewardFn");
          reward = await store.receive7DayRewardFn();
        } catch(e) { log("receive7DayRewardFn error: " + e); }
        await new Promise(function(r){ setTimeout(r, 1200); });
        clickByText(["开盒","打开","领取","立即领取","开"]);
        await new Promise(function(r){ setTimeout(r, 800); });
        clickByText(["知道了","我知道了","关闭"]);
      }

      var message;
      if (already) message = "今日已签到";
      else if (success) message = "签到成功";
      else if (review) message = "需要短信验证码";
      else if (reject) message = "高风险被拒绝";
      else message = "签到失败" + (msg ? ": " + msg : "") + (code != null ? " [code=" + code + "]" : "");

      S.result = {
        ok: success || already,
        message: message,
        success: success, already: already, review: review, reject: reject,
        code: code, msg: msg, risk: risk,
        clock: clock, reward: reward,
        reward7: store.reward7ValueInfo || null,
        points: { total: store.totalPointValue || 0, today: store.todayPointValue || 0 },
        info: (function(){
          var i = store.taskClockInfo;
          if (!i) return null;
          return {
            continueSignInDays: i.continueSignInDays || 0,
            todayPointValue: i.todayPointValue || 0,
            totalPointValue: i.totalPointValue || 0,
            isNormalUser: !!i.isNormalUser,
            signInRewards: i.signInRewards || null,
            signInStartDate: i.signInStartDate || "",
            signInEndDate: i.signInEndDate || ""
          };
        })(),
        responses: S.responses,
        bundle: bundle,
        fallback: false,
        time: Date.now()
      };
    }
    window.__autosignInjectCount = (window.__autosignInjectCount || 0) + 1;
    var storeNow = findStore();
    if (!storeNow) {
      // 前几次注入先等页面挂载；第 4 次起按文字点按钮兜底
      if (window.__autosignInjectCount >= 4) {
        main().catch(function(e){ S.result = { ok:false, message:"error: " + e, bundle:bundle, time:Date.now() }; });
        return "started";
      }
      return "retry";
    }
    main().catch(function(e){ S.result = { ok:false, message:"error: " + e, bundle:bundle, time:Date.now() }; });
    return "started";
  } catch(e) {
    return "error: " + e;
  }
})();
""";

    private final Context context;
    private final String token;
    private final Callback callback;
    private final Handler main = new Handler(Looper.getMainLooper());
    private WebView webView;
    private boolean polling;
    private boolean done;
    private int injectAttempt;

    public HeadlessSignIn(Context context, String token, Callback callback) {
        this.context = context;
        this.token = token;
        this.callback = callback;
    }

    @SuppressLint("SetJavaScriptEnabled")
    public void start() {
        main.post(() -> {
            try {
                WebView.setWebContentsDebuggingEnabled(true);
                webView = new WebView(context.getApplicationContext());
                WebSettings s = webView.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setDatabaseEnabled(true);
                s.setCacheMode(WebSettings.LOAD_NO_CACHE);
                s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
                String baseUa = WebSettings.getDefaultUserAgent(context);
                s.setUserAgentString(baseUa + " Avatar(appVersion=36;avatrVersion=4.9.2;isLogin=true;token=" + token + ")");
                webView.setWebViewClient(new WebViewClient() {
                    @Override public void onPageFinished(WebView view, String url) {
                        Logs.log("Web", "onPageFinished: " + url);
                        if (done || webView != view) return;
                        if (url != null && url.contains("avatr.com")) {
                            inject(view);
                        }
                    }
                    @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                        if (request.isForMainFrame()) Logs.log("Web", "main frame error: " + error.getDescription());
                    }
                });
                webView.loadUrl(URL);
                Logs.log("Web", "加载 taskCenter（无头，UA 带 token）");
            } catch (Throwable t) {
                Logs.log("Web", "WebView 创建失败: " + t);
                finish(false, "WebView 创建失败: " + t.getMessage(), null);
            }
        });
    }

    private void inject(WebView view) {
        if (done || polling || webView != view) return;
        final int attempt = ++injectAttempt;
        try {
            view.evaluateJavascript(JS, value -> {
                try {
                    String v = unquote(value);
                    Logs.log("Web", "inject #" + attempt + " -> " + v);
                    if ("started".equals(v)) {
                        polling = true;
                        poll(0);
                    } else if (v != null && v.startsWith("error")) {
                        finish(false, v, null);
                    }
                } catch (Throwable t) {
                    finish(false, "inject 回调异常: " + t.getMessage(), null);
                }
            });
        } catch (Throwable t) {
            finish(false, "inject 执行失败: " + t.getMessage(), null);
            return;
        }
        if (attempt < 5) {
            main.postDelayed(() -> {
                if (!done && !polling) inject(view);
            }, 4000L);
        } else if (!polling) {
            finish(false, "页面未就绪（未找到签到组件）", null);
        }
    }

    private void poll(int attempt) {
        if (done) return;
        if (attempt > 80) { finish(false, "页面执行超时", null); return; }
        final WebView wv = webView;
        if (wv == null) { finish(false, "WebView 已释放", null); return; }
        String js = "(function(){try{return JSON.stringify(window.__avatrAutosign&&window.__avatrAutosign.result||null)}catch(e){return 'null'}})()";
        try {
            wv.evaluateJavascript(js, value -> {
                try {
                    if (done) return;
                    String json = unquote(value);
                    if (json != null && json.startsWith("{")) {
                        try {
                            JSONObject o = new JSONObject(json);
                            finish(o.optBoolean("ok", false), o.optString("message", ""), json);
                        } catch (Exception e) {
                            finish(false, "结果解析失败", json);
                        }
                    } else {
                        main.postDelayed(() -> poll(attempt + 1), 1000L);
                    }
                } catch (Throwable t) {
                    finish(false, "poll 回调异常: " + t.getMessage(), null);
                }
            });
        } catch (Throwable t) {
            finish(false, "poll 执行失败: " + t.getMessage(), null);
        }
    }

    private void finish(boolean ok, String message, String json) {
        if (done) return;
        done = true;
        Logs.log("Web", "完成 ok=" + ok + " msg=" + message);
        callback.onResult(ok, message, json);
        destroy();
    }

    public void destroy() {
        done = true;
        polling = false;
        main.post(() -> {
            try { if (webView != null) webView.destroy(); } catch (Throwable ignored) {}
            webView = null;
        });
    }

    static String unquote(String value) {
        if (value == null || value.isEmpty() || "null".equals(value)) return null;
        try {
            Object o = new org.json.JSONTokener(value).nextValue();
            return o instanceof String ? (String) o : null;
        } catch (Exception e) { return null; }
    }
}
