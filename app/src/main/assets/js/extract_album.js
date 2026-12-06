(function () {
    function abs(url) {
        if (!url) return '';
        if (url.indexOf('//') === 0) return location.protocol + url;
        if (url.charAt(0) === '/') return location.origin + url;
        return url;
    }

    var id = '';
    var albumInput = document.getElementById('album_id');
    if (albumInput) id = albumInput.value || '';
    if (!id) {
        var pm = /\/album\/(\d+)/.exec(location.pathname);
        if (pm) id = pm[1];
    }

    var h1 = document.querySelector('h1');
    var title = h1 ? (h1.textContent || '').trim() : document.title;
    title = title.replace(/\s*Comics\s*-.*$/, '').replace(/\s*\|\s*$/, '').trim();

    var cover = '';
    var candidates = document.querySelectorAll('#album_photo_cover img[itemprop="image"], img[itemprop="image"]');
    for (var i = 0; i < candidates.length; i++) {
        var s = candidates[i].getAttribute('data-src')
            || candidates[i].getAttribute('data-original')
            || candidates[i].getAttribute('src')
            || '';
        if (s.indexOf('/media/albums/') >= 0 && s.indexOf('blank') < 0) {
            cover = abs(s);
            break;
        }
    }
    if (!cover) {
        var og = document.querySelector('meta[property="og:image"]');
        if (og) cover = og.getAttribute('content') || '';
    }

    var readUrl = '';
    var reading = document.querySelector('.reading');
    if (reading) readUrl = abs(reading.getAttribute('href') || '');
    if (!readUrl && id) readUrl = location.origin + '/photo/' + id;

    var tags = [];
    var seenTag = {};
    var tagNodes = document.querySelectorAll('span[itemprop="genre"] a');
    for (var t = 0; t < tagNodes.length; t++) {
        var tx = (tagNodes[t].textContent || '').trim();
        if (tx && !seenTag[tx]) {
            seenTag[tx] = 1;
            tags.push(tx);
        }
    }

    var authors = [];
    var seenAuthor = {};
    var authorNodes = document.querySelectorAll('span[itemprop="author"][data-type="author"] a');
    for (var a = 0; a < authorNodes.length; a++) {
        var ax = (authorNodes[a].textContent || '').trim();
        if (ax && !seenAuthor[ax]) {
            seenAuthor[ax] = 1;
            authors.push(ax);
        }
    }

    var bodyText = document.body ? (document.body.innerText || document.body.textContent || '') : '';
    var pageCount = 0;
    var pageMatch = /页数[:：]\s*(\d+)/.exec(bodyText);
    if (pageMatch) pageCount = parseInt(pageMatch[1], 10) || 0;
    if (!pageCount) {
        var pageEl = document.querySelector('.pagecount');
        if (pageEl) {
            var pm2 = /(\d+)/.exec(pageEl.textContent || '');
            if (pm2) pageCount = parseInt(pm2[1], 10) || 0;
        }
    }

    var chapters = [];
    var seenChapter = {};
    var chapterNodes = document.querySelectorAll('.episode a[href*="/photo/"]');
    for (var j = 0; j < chapterNodes.length; j++) {
        var el = chapterNodes[j];
        var cm = /\/photo\/(\d+)/.exec(el.getAttribute('href') || '');
        if (!cm) continue;
        var cid = cm[1];
        if (seenChapter[cid]) continue;
        seenChapter[cid] = 1;
        var ct = (el.textContent || '').trim();
        if (!ct) ct = '第 ' + (chapters.length + 1) + ' 话';
        chapters.push({id: cid, title: ct, url: abs(el.getAttribute('href') || '')});
    }
    if (chapters.length === 0 && readUrl) {
        var rm = /\/photo\/(\d+)/.exec(readUrl);
        if (rm) chapters.push({id: rm[1], title: '开始阅读', url: readUrl});
    }
    // 站点可能按最新话在前排列；如果整段是倒序，反转成阅读顺序。
    if (chapters.length > 1) {
        var firstId = parseInt(chapters[0].id, 10) || 0;
        var lastId = parseInt(chapters[chapters.length - 1].id, 10) || 0;
        if (firstId > lastId) {
            chapters.reverse();
        }
    }

    return {
        id: id,
        title: title,
        cover: cover,
        authors: authors,
        tags: tags.slice(0, 12),
        pageCount: pageCount,
        chapters: chapters,
        readUrl: readUrl,
        url: location.href
    };
})()
