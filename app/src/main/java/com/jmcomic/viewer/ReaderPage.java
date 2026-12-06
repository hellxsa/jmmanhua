package com.jmcomic.viewer;

import java.util.ArrayList;
import java.util.List;

/** 阅读页数据：章节信息和所有图片地址。 */
public final class ReaderPage {

    public static final class Page {
        public final String url;
        public final int width;
        public final int height;
        /** 打乱分段数，0 表示无需还原。 */
        public final int segments;

        public Page(String url, int width, int height) {
            this(url, width, height, 0);
        }

        public Page(String url, int width, int height, int segments) {
            this.url = url == null ? "" : url;
            this.width = width <= 0 ? 960 : width;
            this.height = height <= 0 ? 1400 : height;
            this.segments = segments < 0 ? 0 : segments;
        }
    }

    public String albumId = "";
    public String chapterId = "";
    public String title = "";
    public String cover = "";
    public String scrambleId = "0";
    public int nextChapterId;
    public int seriesId;
    public final List<Page> pages = new ArrayList<>();
}
