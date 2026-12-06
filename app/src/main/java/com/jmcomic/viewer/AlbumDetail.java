package com.jmcomic.viewer;

import java.util.ArrayList;
import java.util.List;

/** 漫画详情页数据。 */
public final class AlbumDetail {

    public static final class Chapter {
        public final String id;
        public final String title;
        public final String url;

        public Chapter(String id, String title, String url) {
            this.id = id == null ? "" : id;
            this.title = title == null ? "" : title;
            this.url = url == null ? "" : url;
        }
    }

    public String id = "";
    public String title = "";
    public String cover = "";
    public String author = "";
    public String description = "";
    public String readUrl = "";
    public int pageCount;
    public final List<String> tags = new ArrayList<>();
    public final List<Chapter> chapters = new ArrayList<>();

    public Chapter firstChapter() {
        return chapters.isEmpty() ? null : chapters.get(0);
    }
}
