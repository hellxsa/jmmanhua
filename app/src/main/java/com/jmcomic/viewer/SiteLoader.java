package com.jmcomic.viewer;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.json.JSONObject;

/**
 * 隐藏 WebView 数据加载器。
 *
 * 站点没有公开 JSON API，且直接 HTTP 请求会被 Cloudflare 拦截。这里用站点自己的
 * WebView 会话加载页面，再由注入脚本把结构化数据提取成 JSON。这样既保留登录
 * Cookie，也能绕过普通的反爬限制；真正的阅读器仍然使用原生 View 和 CDN 图片。
 */
public final class SiteLoader {

    public interface Callback {
        void onSuccess(String json);

        void onError(String message);
    }

    private static final String TAG = "SiteLoader";
    private static final int TIMEOUT_MS = 60000;
    private static final int EXTRACT_DELAY_MS = 650;
    private static final int EXTRACT_RETRY_MS = 1200;
    private static final int MAX_EXTRACT_ATTEMPTS = 25;
    private static final int VERIFY_TIMEOUT_MS = 180000;
    /** 连续检测到挑战页多少次后弹出可见验证界面（约 5 秒）。 */
    private static final int CHALLENGE_BEFORE_VERIFY = 4;
    /** 进入验证界面后多久自动刷新一次挑战页，让 Turnstile 组件正常渲染。 */
    private static final int VERIFY_RELOAD_MS = 2500;

    private final Activity activity;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final PassiveWebView webView;
    private final FrameLayout overlay;
    private final LinearLayout verifyBar;
    private final boolean adblockEnabled;

    private int requestId;
    private int extractAttempts;
    private int challengeSeen;
    private int verifyReloads;
    private boolean verifyMode;
    private boolean destroyed;
    private boolean extractScheduled;
    private boolean fallbackAttempted;
    private String pendingUrl;
    private String pendingScript;
    private Callback pendingCallback;

    private final Runnable extractRunnable = new Runnable() {
        @Override
        public void run() {
            extractNow();
        }
    };

    private final Runnable timeoutRunnable = new Runnable() {
        @Override
        public void run() {
            fail("加载超时，请检查网络后重试");
        }
    };

    /**
     * Cloudflare 挑战页有时首次加载不会插入 Turnstile 组件（只剩一块空白），
     * 刷新一次就能正常渲染。进入验证界面后先自动刷新一次，再等待用户点击。
     */
    private final Runnable verifyReloadRunnable = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !verifyMode || pendingScript == null || verifyReloads > 0) {
                return;
            }
            verifyReloads++;
            Log.w(TAG, "verify: reload challenge page");
            webView.reload();
        }
    };

    public SiteLoader(Activity activity, boolean adblockEnabled) {
        this.activity = activity;
        this.adblockEnabled = adblockEnabled;
        // 便于用 chrome://inspect 排查验证页与解析问题（仅 debug 包生效）。
        if ((activity.getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        this.webView = new PassiveWebView(activity);
        this.overlay = new FrameLayout(activity);
        this.verifyBar = buildVerifyBar();
        configure();
    }

    /** 不接收触摸的隐藏 WebView，避免挡住下方界面；验证模式下才放行触摸。 */
    private static final class PassiveWebView extends WebView {
        boolean interactive;

        PassiveWebView(Context context) {
            super(context);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            return interactive && super.onTouchEvent(event);
        }
    }

    private LinearLayout buildVerifyBar() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xF0181715);
        int pad = (int) (12 * activity.getResources().getDisplayMetrics().density);
        bar.setPadding(pad, pad, pad, pad);

        TextView text = new TextView(activity);
        text.setText("站点需要人机验证，请完成下方验证");
        text.setTextColor(0xFFFFFFFF);
        text.setTextSize(14);
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        bar.addView(text, textLp);

        TextView cancel = new TextView(activity);
        cancel.setText("取消");
        cancel.setTextColor(0xFFFF6B6B);
        cancel.setTextSize(14);
        cancel.setPadding(pad, pad / 2, pad, pad / 2);
        cancel.setOnClickListener(v -> {
            if (destroyed) {
                return;
            }
            exitVerifyMode();
            fail("已取消人机验证");
        });
        bar.addView(cancel);
        bar.setVisibility(View.GONE);
        return bar;
    }

    private void configure() {
        // 必须留在屏幕内并保持极小但不为零的透明度：
        // 完全隐藏/移出屏幕会让 Chromium 暂停合成与 requestAnimationFrame，
        // Cloudflare 的人机验证脚本会因此一直卡住。
        webView.setBackgroundColor(Color.TRANSPARENT);
        webView.setAlpha(1f);
        webView.setClickable(false);
        webView.setFocusable(false);
        webView.setVerticalScrollBarEnabled(false);
        webView.setHorizontalScrollBarEnabled(false);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(360, 640);
        lp.gravity = Gravity.TOP | Gravity.START;
        overlay.addView(webView, lp);

        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        barLp.gravity = Gravity.TOP;
        overlay.addView(verifyBar, barLp);

        try {
            // 放在应用内容之下：既让 Chromium 正常合成/跑 rAF，又不会露出页面。
            ViewGroup content = (ViewGroup) activity.findViewById(android.R.id.content);
            if (content != null) {
                content.addView(overlay, 0, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
            }
        } catch (Exception ignored) {
        }

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setBlockNetworkImage(false);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(false);
        settings.setBuiltInZoomControls(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(true);
        settings.setSupportMultipleWindows(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        // 不覆盖 UA：WebView 会同时发送 Sec-CH-UA 客户端提示，
        // 自定义 UA 与客户端提示不一致会被 Cloudflare 判为机器人，导致验证死循环。

        try {
            CookieManager cookies = CookieManager.getInstance();
            cookies.setAcceptCookie(true);
            cookies.setAcceptThirdPartyCookies(webView, true);
            String[] bootstrapHosts = {
                    "https://comic18j-neo.com/",
                    "https://18comic.vip/",
                    "https://comic18j-susu.com/",
                    new Prefs(activity).siteOrigin() + "/"
            };
            for (String host : bootstrapHosts) {
                cookies.setCookie(host, "cover=1; path=/; max-age=31536000");
                cookies.setCookie(host, "cover3=1; path=/; max-age=31536000");
                cookies.setCookie(host, "shuntflag=1; path=/; max-age=31536000");
                cookies.setCookie(host, "guide=1; path=/; max-age=31536000");
            }
        } catch (Exception ignored) {
        }

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return blockExternal(request == null ? null : request.getUrl());
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return blockExternal(url == null ? null : Uri.parse(url));
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view,
                                                              WebResourceRequest request) {
                if (request == null) {
                    return null;
                }
                Uri uri = request.getUrl();
                if (uri == null) {
                    return null;
                }
                String scheme = lower(uri.getScheme());
                if (!"http".equals(scheme) && !"https".equals(scheme)) {
                    return null;
                }
                if (request.isForMainFrame()) {
                    return null;
                }
                if (isAlwaysBlocked(uri)) {
                    AdBlocker.countBlocked();
                    return AdBlocker.blockedResponse(uri);
                }
                if (isHeavyResource(uri)) {
                    return emptyResponse();
                }
                if (!adblockEnabled) {
                    return null;
                }
                if (AdBlocker.isBlocked(uri)) {
                    AdBlocker.countBlocked();
                    return AdBlocker.blockedResponse(uri);
                }
                if (!AdBlocker.isAllowedSite(uri) && !AdBlocker.isAllowedThirdParty(uri)) {
                    AdBlocker.countBlocked();
                    return emptyResponse();
                }
                return null;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                Log.d(TAG, "started " + url);
                handler.removeCallbacks(extractRunnable);
                extractAttempts = 0;
                // 页面资源很多时 onPageFinished 可能很久不触发，改为主动轮询。
                if (pendingScript != null) {
                    extractScheduled = true;
                    handler.postDelayed(extractRunnable, EXTRACT_DELAY_MS);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                if (destroyed || pendingScript == null) {
                    return;
                }
                // 新建 WebView 时会先对 about:blank 触发一次 onPageFinished，
                // 若在此提取会拿到空页面并提前结束请求，必须忽略。
                if (url == null || url.isEmpty() || url.startsWith("about:")
                        || url.startsWith("data:")) {
                    return;
                }
                Log.d(TAG, "finished " + url);
                if (!extractScheduled) {
                    extractScheduled = true;
                    handler.postDelayed(extractRunnable, EXTRACT_DELAY_MS);
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                if (request != null && !request.isForMainFrame()) {
                    return;
                }
                Log.w(TAG, "error " + (request == null ? "" : request.getUrl()) + " "
                        + (error == null ? "" : error.getErrorCode() + " " + error.getDescription()));
                fail("无法连接到站点，请检查网络后重试");
            }

            @Override
            public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                            WebResourceResponse errorResponse) {
                if (request == null || !request.isForMainFrame() || errorResponse == null) {
                    return;
                }
                int code = errorResponse.getStatusCode();
                // 403/429/503 可能是 Cloudflare 挑战页，交给页面脚本和超时处理。
                if (code >= 400 && code != 403 && code != 429 && code != 503) {
                    fail("站点返回错误：" + code);
                }
            }

            @Override
            public boolean onRenderProcessGone(WebView view, android.webkit.RenderProcessGoneDetail detail) {
                Log.e(TAG, "renderer gone, crashed="
                        + (detail == null ? "?" : detail.didCrash()));
                fail("页面渲染进程已退出，请重试");
                return true;
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog,
                                          boolean isUserGesture, android.os.Message resultMsg) {
                // Turnstile 等验证组件可能通过 window.open 弹出挑战，转到主 WebView 打开。
                final WebView temp = new WebView(view.getContext());
                temp.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                        Uri target = request == null ? null : request.getUrl();
                        if (target != null && !blockExternal(target)) {
                            view.loadUrl(target.toString());
                        }
                        temp.destroy();
                        return true;
                    }
                });
                WebView.WebViewTransport transport = (WebView.WebViewTransport) resultMsg.obj;
                transport.setWebView(temp);
                resultMsg.sendToTarget();
                return true;
            }

            @Override
            public void onPermissionRequest(PermissionRequest request) {
                request.deny();
            }
        });
    }

    public void load(String url, String assetName, Callback callback) {
        String script = readAsset(activity, assetName);
        Log.d(TAG, "load " + assetName + " chars=" + (script == null ? -1 : script.length()));
        if (script == null || script.trim().isEmpty()) {
            if (callback != null) {
                callback.onError("脚本资源缺失：" + assetName);
            }
            return;
        }
        loadScript(url, script, callback);
    }

    public void loadScript(String url, String script, Callback callback) {
        fallbackAttempted = false;
        startLoad(url, script, callback);
    }

    private void startLoad(String url, String script, Callback callback) {
        if (destroyed || url == null || script == null || script.trim().isEmpty()) {
            if (callback != null) {
                callback.onError(destroyed ? "加载器已关闭" : "脚本资源为空");
            }
            return;
        }
        requestId++;
        extractAttempts = 0;
        challengeSeen = 0;
        exitVerifyMode();
        extractScheduled = false;
        pendingUrl = url;
        pendingScript = script;
        pendingCallback = callback;
        handler.removeCallbacks(extractRunnable);
        handler.removeCallbacks(timeoutRunnable);
        handler.postDelayed(timeoutRunnable, TIMEOUT_MS);
        // 不依赖 onPageFinished：站点页面资源多，完成事件可能很久才到。
        extractScheduled = true;
        handler.postDelayed(extractRunnable, EXTRACT_DELAY_MS);
        try {
            webView.stopLoading();
            webView.loadUrl(url);
        } catch (Exception e) {
            fail("无法加载页面");
        }
    }

    private void extractNow() {
        if (destroyed || pendingScript == null) {
            return;
        }
        final int id = requestId;
        final String script = pendingScript;
        String current = webView.getUrl();
        if (current == null || current.isEmpty() || current.startsWith("about:")
                || current.startsWith("data:")) {
            retryExtract("页面尚未加载");
            return;
        }
        // 提取脚本本身是 (function(){...})() 形式，必须把它的返回值 return 出去。
        String body = script.trim();
        while (body.endsWith(";")) {
            body = body.substring(0, body.length() - 1).trim();
        }
        // 页面还没就绪（Cloudflare 挑战页 / 仍在加载 / 空 body）时先等待，不要当成解析失败。
        // 用显式 return，避免依赖语句完成值；异常也带页面地址返回。
        String wrapped = "(function(){try{"
                + "var __t=(document.title||''),__r=document.readyState,__b=document.body;"
                + "if(__r==='loading'){return {__wait:'loading'};}"
                + "if(/just a moment|请稍候|checking your browser|attention required"
                + "|verify you are human|enable javascript and cookies|ddos protection/i.test(__t))"
                + "{return {__wait:'challenge'};}"
                + "if(!__b||__b.innerHTML.length<200){return {__wait:'empty'};}"
                + "return (\n" + body + "\n);"
                + "}catch(e){return {__error:String(e),"
                + "__url:(typeof location!=='undefined'&&location.href)||'',"
                + "__title:(typeof document!=='undefined'&&document.title)||''};}"
                + "})()";
        try {
            webView.evaluateJavascript(wrapped, value -> {
                if (destroyed || id != requestId) {
                    return;
                }
                if (value == null || "null".equals(value) || "undefined".equals(value)) {
                    retryExtract("页面脚本没有返回数据");
                    return;
                }
                if (value.contains("\"__wait\"")) {
                    String reason = value;
                    try {
                        JSONObject obj = new JSONObject(value);
                        reason = obj.optString("__wait", value);
                    } catch (Exception ignored) {
                    }
                    if (reason.startsWith("challenge")) {
                        challengeSeen++;
                        if (challengeSeen >= CHALLENGE_BEFORE_VERIFY) {
                            enterVerifyMode();
                        }
                    }
                    retryExtract("等待页面就绪：" + reason);
                    return;
                }
                if (value.contains("\"__error\"")) {
                    String detail = value;
                    String url = "";
                    try {
                        JSONObject obj = new JSONObject(value);
                        detail = obj.optString("__error", value);
                        url = obj.optString("__url", "");
                    } catch (Exception ignored) {
                    }
                    fail("页面脚本出错：" + detail + (url.isEmpty() ? "" : " @ " + url));
                    return;
                }
                success(value);
            });
        } catch (Exception e) {
            retryExtract(e.getMessage());
        }
    }

    private void retryExtract(String reason) {
        if (destroyed || pendingScript == null) {
            return;
        }
        int max = verifyMode ? 400 : MAX_EXTRACT_ATTEMPTS;
        if (extractAttempts < max) {
            extractAttempts++;
            extractScheduled = true;
            handler.removeCallbacks(extractRunnable);
            handler.postDelayed(extractRunnable, EXTRACT_RETRY_MS);
            if (!verifyMode) {
                Log.w(TAG, "extract retry " + extractAttempts + ": " + reason
                        + " url=" + webView.getUrl());
            }
            return;
        }
        String url = webView.getUrl();
        fail("页面内容解析失败" + (url == null ? "" : " @ " + url));
    }

    /** 挑战页需要用户点击验证时，把 WebView 显示出来。 */
    private void enterVerifyMode() {
        if (verifyMode || destroyed) {
            return;
        }
        verifyMode = true;
        verifyReloads = 0;
        webView.interactive = true;
        webView.setAlpha(1f);
        webView.setClickable(true);
        webView.setFocusable(true);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) webView.getLayoutParams();
        lp.width = FrameLayout.LayoutParams.MATCH_PARENT;
        lp.height = FrameLayout.LayoutParams.MATCH_PARENT;
        webView.setLayoutParams(lp);
        webView.bringToFront();
        verifyBar.setVisibility(View.VISIBLE);
        verifyBar.bringToFront();
        overlay.bringToFront();
        Log.w(TAG, "enter verify mode");
        handler.removeCallbacks(timeoutRunnable);
        handler.postDelayed(timeoutRunnable, VERIFY_TIMEOUT_MS);
        handler.removeCallbacks(verifyReloadRunnable);
        handler.postDelayed(verifyReloadRunnable, VERIFY_RELOAD_MS);
    }

    private void exitVerifyMode() {
        if (!verifyMode || destroyed) {
            return;
        }
        verifyMode = false;
        challengeSeen = 0;
        webView.interactive = false;
        webView.setAlpha(1f);
        webView.setClickable(false);
        webView.setFocusable(false);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) webView.getLayoutParams();
        lp.width = 360;
        lp.height = 640;
        webView.setLayoutParams(lp);
        verifyBar.setVisibility(View.GONE);
        try {
            ViewGroup parent = (ViewGroup) overlay.getParent();
            if (parent != null) {
                FrameLayout.LayoutParams rootLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT);
                parent.removeView(overlay);
                parent.addView(overlay, 0, rootLp);
            }
        } catch (Exception ignored) {
        }
        handler.removeCallbacks(timeoutRunnable);
        handler.postDelayed(timeoutRunnable, TIMEOUT_MS);
        handler.removeCallbacks(verifyReloadRunnable);
    }

    private void success(String json) {
        Log.d(TAG, "extract ok len=" + (json == null ? -1 : json.length()));
        rememberOrigin();
        flushCookies();
        exitVerifyMode();
        Callback callback = pendingCallback;
        clearPending();
        if (callback != null) {
            callback.onSuccess(json);
        }
    }

    /** 记住验证通过的最终域名，下次直接访问，避免重新走跳转与验证。 */
    private void rememberOrigin() {
        try {
            String current = webView.getUrl();
            if (current == null || current.isEmpty()) {
                return;
            }
            Uri uri = Uri.parse(current);
            String host = uri.getHost();
            if (host == null || host.isEmpty() || !AdBlocker.isAllowedSite(uri)) {
                return;
            }
            String scheme = uri.getScheme();
            String origin = (scheme == null || scheme.isEmpty() ? "https" : scheme) + "://" + host;
            new Prefs(activity).setSiteOrigin(origin);
            ImageLoader.setReferer(origin);
        } catch (Exception ignored) {
        }
    }

    /** 把 Cookie 写入磁盘，进程被杀后 cf_clearance 仍然有效。 */
    public static void flushCookies() {
        try {
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
    }

    private static String originOf(String url) {
        try {
            Uri uri = Uri.parse(url);
            String host = uri.getHost();
            if (host == null || host.isEmpty()) {
                return null;
            }
            String scheme = uri.getScheme();
            return (scheme == null || scheme.isEmpty() ? "https" : scheme) + "://" + host;
        } catch (Exception e) {
            return null;
        }
    }

    private static String replaceOrigin(String url, String origin) {
        try {
            Uri uri = Uri.parse(url);
            String path = uri.getEncodedPath();
            String query = uri.getEncodedQuery();
            StringBuilder builder = new StringBuilder(origin);
            if (path != null) {
                builder.append(path);
            }
            if (query != null) {
                builder.append('?').append(query);
            }
            return builder.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private void fail(String message) {
        exitVerifyMode();
        // 固定线路失效时，自动退回默认入口重试一次。
        if (!fallbackAttempted && pendingUrl != null) {
            String origin = originOf(pendingUrl);
            Prefs prefs = new Prefs(activity);
            String pinned = prefs.siteOrigin();
            if (origin != null && !Prefs.DEFAULT_ORIGIN.equals(origin) && origin.equals(pinned)) {
                fallbackAttempted = true;
                prefs.clearSiteOrigin();
                String url = replaceOrigin(pendingUrl, Prefs.DEFAULT_ORIGIN);
                String script = pendingScript;
                Callback callback = pendingCallback;
                clearPending();
                if (url != null && script != null) {
                    Log.w(TAG, "origin unavailable, retry default: " + url);
                    startLoad(url, script, callback);
                    return;
                }
            }
        }
        Callback callback = pendingCallback;
        clearPending();
        if (callback != null) {
            callback.onError(message);
        }
    }

    private void clearPending() {
        pendingUrl = null;
        pendingScript = null;
        pendingCallback = null;
        extractScheduled = false;
        extractAttempts = 0;
        handler.removeCallbacks(extractRunnable);
        handler.removeCallbacks(timeoutRunnable);
        handler.removeCallbacks(verifyReloadRunnable);
    }

    public void clearCache() {
        try {
            webView.clearCache(true);
            webView.clearHistory();
        } catch (Exception ignored) {
        }
    }

    public void destroy() {
        destroyed = true;
        flushCookies();
        clearPending();
        handler.removeCallbacksAndMessages(null);
        try {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            ViewGroup parent = (ViewGroup) webView.getParent();
            if (parent != null) {
                parent.removeView(webView);
            }
            webView.destroy();
        } catch (Exception ignored) {
        }
        try {
            ViewGroup root = (ViewGroup) overlay.getParent();
            if (root != null) {
                root.removeView(overlay);
            }
        } catch (Exception ignored) {
        }
    }

    private boolean blockExternal(Uri uri) {
        if (uri == null) {
            return true;
        }
        String scheme = lower(uri.getScheme());
        if ("about".equals(scheme) || "javascript".equals(scheme)) {
            return false;
        }
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            return true;
        }
        boolean allowed = AdBlocker.isAllowedSite(uri);
        if (!allowed) {
            Log.w(TAG, "blocked navigation: " + uri);
        }
        return !allowed;
    }

    private boolean isAlwaysBlocked(Uri uri) {
        String path = lower(uri.getPath());
        return path != null
                && (path.endsWith("adblock-photo.js") || path.endsWith("jquery.f_361.js"));
    }

    private boolean isHeavyResource(Uri uri) {
        String path = lower(uri.getPath());
        if (path == null) {
            return false;
        }
        return path.endsWith(".jpg") || path.endsWith(".jpeg") || path.endsWith(".png")
                || path.endsWith(".gif") || path.endsWith(".webp") || path.endsWith(".bmp")
                || path.endsWith(".svg") || path.endsWith(".ico") || path.endsWith(".avif")
                || path.endsWith(".woff") || path.endsWith(".woff2") || path.endsWith(".ttf")
                || path.endsWith(".otf") || path.endsWith(".eot")
                || path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".mp3")
                || path.endsWith(".m3u8") || path.endsWith(".ts");
    }

    private WebResourceResponse emptyResponse() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse("text/plain", "utf-8", 204, "No Content",
                headers, new ByteArrayInputStream(new byte[0]));
    }

    public static String readAsset(Context context, String name) {
        StringBuilder builder = new StringBuilder();
        try (InputStream stream = context.getAssets().open(name);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line).append('\n');
            }
        } catch (Exception e) {
            Log.e(TAG, "readAsset failed: " + name, e);
            try {
                Log.e(TAG, "assets root: "
                        + java.util.Arrays.toString(context.getAssets().list("")));
                Log.e(TAG, "assets js: "
                        + java.util.Arrays.toString(context.getAssets().list("js")));
            } catch (Exception ignored) {
            }
        }
        return builder.toString();
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }
}
