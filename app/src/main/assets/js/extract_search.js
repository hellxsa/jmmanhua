(function () {
    function abs(url) {
        if (!url) return '';
        if (url.indexOf('//') === 0) return location.protocol + url;
        if (url.charAt(0) === '/') return location.origin + url;
        return url;
    }

    function coverOf(img) {
        var src = img.getAttribute('data-src')
            || img.getAttribute('data-original')
            || img.getAttribute('src')
            || '';
        if (!src || src.indexOf('data:') === 0) return '';
        if (src.indexOf('/media/albums/blank') >= 0) return '';
        if (src.indexOf('/phicon/') >= 0) return '';
        return abs(src);
    }

    function cardOf(a) {
        var el = a;
        while (el && el.nodeType === 1) {
            var cn = el.className ? String(el.className) : '';
            if (cn.indexOf('thumb-overlay-albums') >= 0) return el;
            el = el.parentNode;
        }
        return a.parentNode;
    }

    var out = [];
    var seen = {};
    var nodes = document.querySelectorAll('a[href*="/album/"]');
    for (var i = 0; i < nodes.length; i++) {
        var a = nodes[i];
        var img = a.querySelector('img');
        if (!img) continue;
        var m = /\/album\/(\d+)/.exec(a.getAttribute('href') || '');
        if (!m) continue;
        var id = m[1];
        if (seen[id]) continue;
        var title = img.getAttribute('title') || img.getAttribute('alt') || '';
        if (!title) continue;
        var cover = coverOf(img);
        if (!cover) continue;
        var card = cardOf(a);
        var category = '';
        var likes = '';
        if (card) {
            var c = card.querySelector('.label-category');
            if (c) category = (c.textContent || '').trim();
            var l = card.querySelector('.label-loveicon span');
            if (l) likes = (l.textContent || '').trim();
        }
        seen[id] = 1;
        out.push({
            id: id,
            title: title,
            cover: cover,
            category: category,
            likes: likes,
            url: abs(a.getAttribute('href') || '')
        });
        if (out.length >= 80) break;
    }
    var total = 0;
    var text = document.body ? (document.body.innerText || document.body.textContent || '') : '';
    var tm = /([\d,]+)\s*搜索结果/.exec(text);
    if (tm) total = parseInt(tm[1].replace(/,/g, ''), 10) || 0;
    return {items: out, total: total, title: document.title, url: location.href};
})()
