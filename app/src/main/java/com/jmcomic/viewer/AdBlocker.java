package com.jmcomic.viewer;

import android.net.Uri;
import android.webkit.WebResourceResponse;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 广告拦截器。
 *
 * 两层策略：
 * 1. 黑名单：拦截已知广告 / 统计 / 弹窗域名与站点内置反屏蔽脚本。
 * 2. 第三方隔离：除站点及其 CDN、必要第三方组件外，所有子资源请求一律拦截。
 *    这能覆盖不断更换域名的广告联盟，同时不影响站点自身图片、脚本、样式。
 */
public final class AdBlocker {

    /** 站点及其镜像 / CDN（host 与其子域名放行）。 */
    private static final String[] ALLOWED_SITES = {
            "comic18j-neo.com",
            "comic18j-susu.com",
            "comic18j-nico.work",
            "comic18j-jobi.me",
            "comic18j-moco.work",
            "18comic.ink",
            "18comic.vip",
            "18comic.org",
            "jmcomic-zzz.one",
            "jmcomic-zzz.org",
            "jmcomicvv.site",
            "jc-gjo.space",
            "jc-gjo.online",
            "jc-qbb.online"
    };

    /** 站点会频繁更换镜像域名（如 comic18j-kiki.com），用域名特征放行同族站点。 */
    private static final String[] ALLOWED_SITE_TOKENS = {
            "comic18j",
            "18comic",
            "jmcomic",
            "jc-gjo",
            "jc-qbb"
    };

    /** 必要的第三方组件（Cloudflare 验证等），不属于广告。 */
    private static final String[] ALLOWED_THIRD_PARTY = {
            "cloudflare.com",
            "gstatic.com",
            "recaptcha.net",
            "google.com"
    };

    /** 已知广告 / 统计 / 弹窗 / 跳转域名。 */
    private static final String[] BLOCKED_HOSTS = {
            "googlesyndication.com",
            "doubleclick.net",
            "googleadservices.com",
            "adservice.google.com",
            "googletagmanager.com",
            "google-analytics.com",
            "analytics.google.com",
            "clarity.ms",
            "hotjar.com",
            "exoclick.com",
            "exosrv.com",
            "exdynsrv.com",
            "exclusiveincome.com",
            "realsrv.com",
            "realsrv.co",
            "magsrv.com",
            "opoxv.com",
            "pemsrv.com",
            "tsyndicate.com",
            "juicyads.com",
            "juicyads.net",
            "trafficjunky.net",
            "trafficjunky.com",
            "adnium.com",
            "popads.net",
            "popcash.net",
            "propellerads.com",
            "onclickads.net",
            "clickadu.com",
            "hilltopads.net",
            "adsterra.com",
            "pushnest.com",
            "pushhouse.net",
            "notix.io",
            "campfirecroutondecorator.com",
            "chnsrv.com",
            "blanmanager.com",
            "hzhcbkj.cn",
            "cloudflareinsights.com",
            "afengy.com",
            "attdownload-1.com",
            "jm-uu.cc",
            "poxzn.cn",
            "qcshorturlab.com",
            "sharkcloud.app",
            "labsda.com",
            "hitgame4us.online",
            "sqzkm.com",
            "u.jd.com",
            "tkfmrl8.go.link",
            "rmhfrtnd.com",
            "m816co4skjrlrra.com",
            "hxgnwrwslhzgrmjsfvdevrjpn.com",
            "opkrg25x8ngaz65.com",
            "2026watch.com",
            "66coco.xyz",
            "7038.lol",
            "bdsmtvb.work",
            "cosw-moto.com",
            "fufuh.org",
            "gmcxr2294.com",
            "gstation.work",
            "hotplayix.cc",
            "pt.im"
    };

    /** 站点自身的广告 / 反屏蔽脚本路径。 */
    private static final String[] BLOCKED_PATHS = {
            "/templates/frontend/airav/js/jquery.f_361.js",
            "/templates/frontend/airav/js/adblock-photo.js",
            "/ad-provider.js",
            "adsbygoogle.js",
            "/pagead/",
            "/prebid",
            "popunder",
            "/media/adblock/"
    };

    private static final String[] MEDIA_SUFFIXES = {
            ".mp4", ".m3u8", ".ts", ".webm", ".mp3", ".ogg", ".m4a"
    };

    /** 拦截 jquery.f_361.js 后返回的 ExoLoader 空实现，避免站点内联脚本报错。 */
    private static final String EXO_STUB =
            "(function(){var L={addZone:function(){},refresh:function(){},getDetector:function(){"
                    + "return{detectCensorship:function(cb){try{cb(false);}catch(e){}}};},"
                    + "get_adblock_detected:function(){return false;}};window.ExoLoader=L;"
                    + "document.addEventListener('getexoloader',function(e){if(e&&e.detail){e.detail.el=L;}},true);})();";

    private static final AtomicInteger BLOCKED_COUNT = new AtomicInteger(0);

    private AdBlocker() {
    }

    public static void countBlocked() {
        BLOCKED_COUNT.incrementAndGet();
    }

    public static int blockedCount() {
        return BLOCKED_COUNT.get();
    }

    public static boolean isAllowedSite(Uri uri) {
        String host = lower(uri.getHost());
        if (host == null) {
            return false;
        }
        if (matchesHost(host, ALLOWED_SITES)) {
            return true;
        }
        for (String token : ALLOWED_SITE_TOKENS) {
            if (host.contains(token)) {
                return true;
            }
        }
        return false;
    }

    /** 非站点子资源是否允许放行（必要组件 + 音视频流）。 */
    public static boolean isAllowedThirdParty(Uri uri) {
        if (isAllowedSite(uri)) {
            return true;
        }
        String host = lower(uri.getHost());
        if (host != null && matchesHost(host, ALLOWED_THIRD_PARTY)) {
            return true;
        }
        String path = lower(uri.getPath());
        if (path != null) {
            for (String suffix : MEDIA_SUFFIXES) {
                if (path.endsWith(suffix)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isBlocked(Uri uri) {
        String host = lower(uri.getHost());
        if (host != null && matchesHost(host, BLOCKED_HOSTS)) {
            return true;
        }
        String path = lower(uri.getPath());
        if (path != null) {
            for (String blocked : BLOCKED_PATHS) {
                if (path.contains(blocked)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 生成拦截响应。 */
    public static WebResourceResponse blockedResponse(Uri uri) {
        String path = lower(uri.getPath());
        if (path != null && path.contains("jquery.f_361.js")) {
            return scriptResponse(EXO_STUB);
        }
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse("text/plain", "utf-8", 204, "No Content",
                headers, new ByteArrayInputStream(new byte[0]));
    }

    private static WebResourceResponse scriptResponse(String script) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse("application/javascript", "utf-8", 200, "OK",
                headers, new ByteArrayInputStream(script.getBytes(StandardCharsets.UTF_8)));
    }

    private static boolean matchesHost(String host, String[] suffixes) {
        for (String suffix : suffixes) {
            if (host.equals(suffix) || host.endsWith("." + suffix)) {
                return true;
            }
        }
        return false;
    }

    private static String lower(String value) {
        return value == null ? null : value.toLowerCase(Locale.ROOT);
    }
}
