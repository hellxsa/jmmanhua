(function () {
    function abs(url) {
        if (!url) return '';
        if (url.indexOf('//') === 0) return location.protocol + url;
        if (url.charAt(0) === '/') return location.origin + url;
        return url;
    }

    var pages = [];
    var seen = {};
    var nodes = document.querySelectorAll('.scramble-page');
    for (var i = 0; i < nodes.length; i++) {
        var el = nodes[i];
        var img = el.querySelector('img[data-original], img[data-src]');
        if (!img) continue;
        var url = abs(img.getAttribute('data-original') || img.getAttribute('data-src') || '');
        if (!url || seen[url]) continue;
        seen[url] = 1;
        var w = 960;
        var h = 1400;
        var style = el.getAttribute('style') || '';
        var m = /aspect-ratio:\s*(\d+)\s*\/\s*(\d+)/.exec(style);
        if (m) {
            w = parseInt(m[1], 10) || 960;
            h = parseInt(m[2], 10) || 1400;
        }
        pages.push({url: url, w: w, h: h});
    }

    if (pages.length === 0) {
        var all = document.querySelectorAll('img[data-original*="/media/photos/"], img[data-src*="/media/photos/"]');
        for (var k = 0; k < all.length; k++) {
            var u = abs(all[k].getAttribute('data-original') || all[k].getAttribute('data-src') || '');
            if (u && !seen[u]) {
                seen[u] = 1;
                pages.push({url: u, w: 960, h: 1400});
            }
        }
    }

    var chapterId = '';
    var cm = /\/photo\/(\d+)/.exec(location.pathname);
    if (cm) chapterId = cm[1];

    var albumId = chapterId;
    try {
        // 阅读页内联脚本里的 aid 就是漫画 ID；不要从 .top-nav 猜，
        // 那里可能包含“随机/收藏”等其它漫画链接。
        if (typeof aid !== 'undefined' && aid) albumId = String(aid);
    } catch (e) {
    }
    if (albumId === chapterId) {
        // 某些模板把 aid 包在局部作用域里，兜底从内联脚本文本中读取。
        var html = document.documentElement ? document.documentElement.innerHTML : '';
        var am = /(?:var\s+aid\s*=\s*|aid\s*:\s*)(\d+)/.exec(html);
        if (am) albumId = am[1];
    }

    if (pages.length === 0) {
        var arr = [];
        try {
            if (typeof page_arr !== 'undefined' && page_arr) arr = page_arr;
        } catch (e) {
        }
        for (var p = 0; p < arr.length; p++) {
            pages.push({
                url: 'https://cdn-msp.comic18j-neo.com/media/photos/' + chapterId + '/' + arr[p],
                w: 960,
                h: 1400
            });
        }
    }

    var h1 = document.querySelector('h1');
    var title = h1 ? (h1.textContent || '').trim() : document.title;
    title = title.replace(/\s*\|\s*$/, '').replace(/\s*-\s*禁漫天堂.*$/, '').trim();

    // 图片打乱阈值：章节页内联脚本里的 scramble_id。
    // 读不到时退回站点默认值 220980（比 0 安全：aid < 阈值时仍判定为未打乱）。
    var scrambleId = '';
    try {
        if (typeof scramble_id !== 'undefined' && scramble_id) {
            scrambleId = String(scramble_id);
        }
    } catch (e) {
    }
    if (!scrambleId) {
        var sh = document.documentElement ? document.documentElement.innerHTML : '';
        var sm = /var\s+scramble_id\s*=\s*(\d+)/.exec(sh);
        if (sm) scrambleId = sm[1];
    }
    if (!scrambleId) {
        scrambleId = '220980';
    }

    var next = 0;
    var series = 0;
    try {
        if (typeof next_aid !== 'undefined') next = parseInt(next_aid, 10) || 0;
    } catch (e) {
    }
    try {
        if (typeof series_id !== 'undefined') series = parseInt(series_id, 10) || 0;
    } catch (e) {
    }

    return {
        albumId: albumId,
        chapterId: chapterId,
        title: title,
        cover: pages.length > 0 ? pages[0].url : '',
        pages: pages,
        scrambleId: scrambleId,
        nextChapterId: next,
        seriesId: series,
        url: location.href
    };
})()
