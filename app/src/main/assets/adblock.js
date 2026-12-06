/*
 * JM 漫画 - 注入式广告清理脚本
 * 处理站点内置广告位、弹窗、反屏蔽提示与广告跳转。
 * 仅在 App 内生效，不改动网站服务端内容。
 */
(function () {
    'use strict';

    if (window.__jmViewerInstalled) {
        return;
    }
    window.__jmViewerInstalled = true;

    /* 1. 关闭新窗口/弹窗广告 */
    try {
        window.open = function () { return null; };
    } catch (e) { /* ignore */ }

    /* 2. 解除站点反广告屏蔽逻辑（adblock-photo.js 已被网络层拦截） */
    try {
        if (window.adblockPhotoConfig) {
            window.adblockPhotoConfig.detected = false;
            window.adblockPhotoConfig.detectReady = true;
            window.adblockPhotoConfig.exempt = true;
            window.adblockPhotoConfig.replacePercent = 0;
        }
        window.isAdblockOverlayEnabled = function () { return false; };
        window.onAdblockPhotoDetectDone = function () { };
    } catch (e) { /* ignore */ }

    /* 3. 记下已满 18 岁 / 不再提示的 Cookie，避免站内弹窗 */
    try {
        var oneYear = 31536000;
        document.cookie = 'cover=1; path=/; max-age=' + oneYear;
        document.cookie = 'guide=1; path=/; max-age=' + oneYear;
        document.cookie = 'noShowToday=true; path=/; max-age=' + oneYear;
        document.cookie = 'shuntflag=1; path=/; max-age=' + oneYear;
    } catch (e) { /* ignore */ }

    /* 4. 广告节点选择器 */
    var AD_SELECTOR = [
        '.ad-wrapper',
        '[data-ad-group]',
        '[data-ad-id]',
        '[data-group^="photo_"]',
        '[data-group^="album_"]',
        '[data-group^="content_"]',
        '[data-group^="all_"]',
        '[data-group^="home_"]',
        '[data-group^="index_"]',
        '[data-group^="top_"]',
        '[data-group^="bottom_"]',
        '[data-group^="video_"]',
        '[data-group^="game_"]',
        '[data-group^="sticky"]',
        '[data-group$="_sticky"]',
        '[class*="_sticky"]',
        '[class*="ae65e2-f_1"]',
        '[id^="ae65e2-f_1"]',
        '.pop-list',
        '.group-notice',
        '.spnotice',
        '.adblock-gif-overlay-root',
        'ins.adsbygoogle',
        'iframe[src*="chnsrv"]',
        'iframe[src*="exosrv"]',
        'iframe[src*="blanmanager"]',
        'iframe[src*="juicyads"]',
        'iframe[src*="trafficjunky"]',
        'iframe[src*="googlesyndication"]',
        'iframe[id^="adsbox"]',
        'img[src*="hzhcbkj"]',
        'img[src*="/adblock/"]'
    ].join(',');

    var AD_LINK_SELECTOR = [
        'a[href*="attdownload"]',
        'a[href*="afengy"]',
        'a[href*="qcshorturl"]',
        'a[href*="sharkcloud"]',
        'a[href*="jm-uu.cc"]',
        'a[href*="poxzn"]',
        'a[href*="labsda"]',
        'a[href*="hitgame4us"]',
        'a[href*="sqzkm"]'
    ].join(',');

    function removeNode(node) {
        if (node && node.parentNode) {
            node.parentNode.removeChild(node);
        }
    }

    /* 站点 JS 会引用的广告弹窗只隐藏、不移除，避免产生 JS 报错 */
    var AD_MODAL_IDS = ['billboard-modal', 'guide-modal', 'bouns-popup', 'adblock-modal'];

    function hideAdModals() {
        for (var i = 0; i < AD_MODAL_IDS.length; i++) {
            var modal = document.getElementById(AD_MODAL_IDS[i]);
            if (!modal) {
                continue;
            }
            modal.classList.remove('in', 'show');
            modal.style.display = 'none';
            modal.setAttribute('aria-hidden', 'true');
        }
    }

    function cleanAds() {
        try {
            hideAdModals();

            /* 广告容器 */
            var nodes = document.querySelectorAll(AD_SELECTOR);
            for (var i = nodes.length - 1; i >= 0; i--) {
                removeNode(nodes[i]);
            }

            /* 纯广告外链：连带包裹卡片一起移除 */
            var links = document.querySelectorAll(AD_LINK_SELECTOR);
            for (var j = links.length - 1; j >= 0; j--) {
                var a = links[j];
                if (!a || !a.parentNode) {
                    continue;
                }
                var card = a.closest ? a.closest('.news_card, .partial-item, li, p') : null;
                removeNode(card && card.querySelectorAll('a').length <= 1 ? card : a);
            }

            /* 站内广告弹窗移除后，清理残留遮罩，恢复滚动 */
            var modalNodes = document.querySelectorAll('.modal');
            var hasVisibleModal = false;
            for (var m = 0; m < modalNodes.length; m++) {
                if (window.getComputedStyle(modalNodes[m]).display !== 'none') {
                    hasVisibleModal = true;
                    break;
                }
            }
            if (!hasVisibleModal) {
                var backs = document.querySelectorAll('.modal-backdrop');
                for (var k = backs.length - 1; k >= 0; k--) {
                    removeNode(backs[k]);
                }
                if (document.body) {
                    document.body.classList.remove('modal-open');
                    document.body.style.overflow = '';
                    document.body.style.paddingRight = '';
                }
            }
        } catch (e) { /* ignore */ }
    }

    /* 5. 持续清理：首次立刻执行，之后监听 DOM 变化 */
    cleanAds();
    document.addEventListener('DOMContentLoaded', cleanAds, true);
    window.addEventListener('load', cleanAds, true);
    window.setInterval(cleanAds, 1500);

    /* 站点在广告图被拦截时会自动弹出“切换分流”，首次自动关闭一次 */
    function closeShuntModal() {
        var modal = document.getElementById('shunt-modal');
        if (!modal || window.getComputedStyle(modal).display === 'none') {
            return;
        }
        modal.classList.remove('in', 'show');
        modal.style.display = 'none';
        var backs = document.querySelectorAll('.modal-backdrop');
        for (var i = backs.length - 1; i >= 0; i--) {
            removeNode(backs[i]);
        }
        if (document.body) {
            document.body.classList.remove('modal-open');
            document.body.style.overflow = '';
        }
    }
    window.setTimeout(closeShuntModal, 2000);
    window.setTimeout(closeShuntModal, 4000);

    if (window.MutationObserver) {
        var pending = null;
        try {
            var observer = new MutationObserver(function () {
                if (pending) {
                    return;
                }
                pending = window.setTimeout(function () {
                    pending = null;
                    cleanAds();
                }, 400);
            });
            observer.observe(document.documentElement, { childList: true, subtree: true });
        } catch (e) { /* ignore */ }
    }

    /* 6. 屏蔽外部广告跳转（原生层也会拦截，这里做双保险） */
    document.addEventListener('click', function (event) {
        var el = event.target;
        while (el && el !== document && el.tagName !== 'A') {
            el = el.parentNode;
        }
        if (!el || !el.href) {
            return;
        }
        var href = el.getAttribute('href') || '';
        if (!href) {
            return;
        }
        /* 站内链接放行 */
        try {
            var url = new URL(el.href, location.href);
            var host = url.hostname.toLowerCase();
            var allowed = [
                'comic18j-neo.com', 'comic18j-susu.com', 'comic18j-nico.work',
                'comic18j-jobi.me', 'comic18j-moco.work', '18comic.ink',
                '18comic.vip', '18comic.org', 'jmcomic-zzz.one', 'jmcomic-zzz.org',
                'jmcomicvv.site', 'jc-gjo.space', 'jc-gjo.online', 'jc-qbb.online'
            ];
            for (var a = 0; a < allowed.length; a++) {
                if (host === allowed[a] || host.slice(-(allowed[a].length + 1)) === '.' + allowed[a]) {
                    return;
                }
            }
            if (url.protocol === 'http:' || url.protocol === 'https:') {
                event.preventDefault();
                event.stopPropagation();
            }
        } catch (e) { /* ignore */ }
    }, true);
})();
