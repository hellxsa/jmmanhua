package com.jmcomic.viewer;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 本地书架，按漫画 ID 去重。 */
public final class Bookmarks {

    private static final String FILE = "jm_viewer_prefs";
    private static final String KEY = "bookmarks";

    public static final class Item {
        public String albumId = "";
        public String title = "";
        public String cover = "";
        public String url = "";
        public long addedAt;

        public Item() {
        }

        public Item(String albumId, String title, String cover, String url) {
            this.albumId = albumId == null ? "" : albumId;
            this.title = title == null ? "" : title;
            this.cover = cover == null ? "" : cover;
            this.url = url == null ? "" : url;
            this.addedAt = System.currentTimeMillis();
        }
    }

    private Bookmarks() {
    }

    private static SharedPreferences sp(Context context) {
        return context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static List<Item> list(Context context) {
        List<Item> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(sp(context).getString(KEY, "[]"));
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                Item item = new Item();
                item.url = obj.optString("url", "");
                item.title = obj.optString("title", "");
                item.cover = obj.optString("cover", "");
                item.albumId = obj.optString("albumId", "");
                item.addedAt = obj.optLong("addedAt", 0L);
                if (item.albumId.isEmpty()) {
                    item.albumId = albumIdFromUrl(item.url);
                }
                if (item.albumId.isEmpty()) {
                    continue;
                }
                if (item.title.isEmpty()) {
                    item.title = item.albumId;
                }
                result.add(item);
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public static boolean contains(Context context, String albumId) {
        if (albumId == null || albumId.isEmpty()) {
            return false;
        }
        for (Item item : list(context)) {
            if (albumId.equals(item.albumId)) {
                return true;
            }
        }
        return false;
    }

    public static void add(Context context, Item item) {
        if (item == null || item.albumId.isEmpty()) {
            return;
        }
        List<Item> items = list(context);
        for (int i = 0; i < items.size(); i++) {
            if (item.albumId.equals(items.get(i).albumId)) {
                Item old = items.get(i);
                old.title = item.title;
                if (!item.cover.isEmpty()) {
                    old.cover = item.cover;
                }
                if (!item.url.isEmpty()) {
                    old.url = item.url;
                }
                save(context, items);
                return;
            }
        }
        if (item.addedAt <= 0) {
            item.addedAt = System.currentTimeMillis();
        }
        items.add(0, item);
        save(context, items);
    }

    public static void remove(Context context, String albumId) {
        if (albumId == null || albumId.isEmpty()) {
            return;
        }
        List<Item> items = list(context);
        for (int i = items.size() - 1; i >= 0; i--) {
            if (albumId.equals(items.get(i).albumId)) {
                items.remove(i);
            }
        }
        save(context, items);
    }

    public static void clear(Context context) {
        sp(context).edit().remove(KEY).apply();
    }

    public static String albumIdFromUrl(String url) {
        if (url == null) {
            return "";
        }
        try {
            Uri uri = Uri.parse(url);
            String path = uri.getPath();
            if (path == null) {
                return "";
            }
            String[] parts = path.split("/");
            for (int i = 0; i < parts.length - 1; i++) {
                if ("album".equals(parts[i]) || "photo".equals(parts[i])) {
                    String id = parts[i + 1];
                    if (id.matches("\\d+")) {
                        return id;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static void save(Context context, List<Item> items) {
        JSONArray array = new JSONArray();
        for (Item item : items) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("albumId", item.albumId);
                obj.put("title", item.title);
                obj.put("cover", item.cover);
                obj.put("url", item.url);
                obj.put("addedAt", item.addedAt);
                array.put(obj);
            } catch (Exception ignored) {
            }
        }
        sp(context).edit().putString(KEY, array.toString()).apply();
    }
}
