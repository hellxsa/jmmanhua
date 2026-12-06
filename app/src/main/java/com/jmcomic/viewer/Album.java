package com.jmcomic.viewer;

/** 漫画卡片数据。 */
public final class Album {

    public final String id;
    public final String title;
    public final String cover;
    public final String category;
    public final String likes;
    public final String url;

    public Album(String id, String title, String cover, String category, String likes, String url) {
        this.id = id == null ? "" : id;
        this.title = title == null ? "" : title;
        this.cover = cover == null ? "" : cover;
        this.category = category == null ? "" : category;
        this.likes = likes == null ? "" : likes;
        this.url = url == null ? "" : url;
    }
}
