package com.jmcomic.viewer;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** 站点登录页：用可见 WebView 完成登录，Cookie 与隐藏加载器共享。 */
public final class LoginActivity extends Activity {

    private WebView webView;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        webView = findViewById(R.id.login_webview);
        progress = findViewById(R.id.login_progress);
        findViewById(R.id.login_back).setOnClickListener(v -> finish());
        findViewById(R.id.login_close).setOnClickListener(v -> finish());
        configure();
        webView.loadUrl(new Prefs(this).siteOrigin() + "/login");
    }

    private void configure() {
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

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
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                progress.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                progress.setVisibility(View.GONE);
                if (isLoginSuccess(url)) {
                    setResult(RESULT_OK);
                    finish();
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        WebResourceError error) {
                progress.setVisibility(View.GONE);
                if (request != null && request.isForMainFrame()) {
                    Toast.makeText(LoginActivity.this,
                            "登录页加载失败，请检查网络", Toast.LENGTH_SHORT).show();
                }
            }
        });

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog,
                                          boolean isUserGesture, android.os.Message resultMsg) {
                return false;
            }
        });
    }

    private boolean isLoginSuccess(String url) {
        if (url == null) {
            return false;
        }
        Uri uri = Uri.parse(url);
        String host = lower(uri.getHost());
        if (host == null || !AdBlocker.isAllowedSite(uri)) {
            return false;
        }
        String path = uri.getPath();
        if (path == null) {
            return false;
        }
        if (path.equals("/") || path.startsWith("/user") || path.startsWith("/member")) {
            return true;
        }
        return false;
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
        return !AdBlocker.isAllowedSite(uri);
    }

    private WebResourceResponse emptyResponse() {
        Map<String, String> headers = new HashMap<>();
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse("text/plain", "utf-8", 204, "No Content",
                headers, new ByteArrayInputStream(new byte[0]));
    }

    @Override
    protected void onPause() {
        SiteLoader.flushCookies();
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
        }
    }

    @Override
    protected void onDestroy() {
        SiteLoader.flushCookies();
        if (webView != null) {
            webView.stopLoading();
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }
}
