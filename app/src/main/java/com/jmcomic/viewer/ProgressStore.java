package com.jmcomic.viewer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 本地阅读进度，按漫画 ID 保存最近一次阅读位置。 */
public final class ProgressStore {

    private static final String FILE = "jm_viewer_prefs";
    private static final String KEY = "reading_progress";
    private static final int LIMIT = 200;

    public static final class Item {
        public String albumId = "";
        public String chapterId = "";
        public String title = "";
        public String cover = "";
        public int page;
        public int total;
        public long updatedAt;

        public boolean matches(String album, String chapter) {
            return albumId.equals(album) && chapterId.equals(chapter);
        }
    }

    private ProgressStore() {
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
                item.albumId = obj.optString("albumId", "");
                item.chapterId = obj.optString("chapterId", "");
                item.title = obj.optString("title", "");
                item.cover = obj.optString("cover", "");
                item.page = obj.optInt("page", 0);
                item.total = obj.optInt("total", 0);
                item.updatedAt = obj.optLong("updatedAt", 0L);
                if (!item.albumId.isEmpty()) {
                    result.add(item);
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public static Item get(Context context, String albumId) {
        if (albumId == null || albumId.isEmpty()) {
            return null;
        }
        for (Item item : list(context)) {
            if (albumId.equals(item.albumId)) {
                return item;
            }
        }
        return null;
    }

    public static Item latest(Context context) {
        Item latest = null;
        for (Item item : list(context)) {
            if (latest == null || item.updatedAt > latest.updatedAt) {
                latest = item;
            }
        }
        return latest;
    }

    public static void save(Context context, Item item) {
        if (item == null || item.albumId.isEmpty()) {
            return;
        }
        List<Item> items = list(context);
        for (int i = items.size() - 1; i >= 0; i--) {
            Item old = items.get(i);
            // 同一本漫画，或同一章节（兼容旧版本按章节 ID 归档的进度）
            // 都视为同一条记录，避免书架里出现重复/对不上的进度。
            if (item.albumId.equals(old.albumId)
                    || (!item.chapterId.isEmpty() && item.chapterId.equals(old.chapterId))) {
                items.remove(i);
            }
        }
        items.add(0, item);
        while (items.size() > LIMIT) {
            items.remove(items.size() - 1);
        }
        saveAll(context, items);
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
        saveAll(context, items);
    }

    public static void clear(Context context) {
        sp(context).edit().remove(KEY).apply();
    }

    private static void saveAll(Context context, List<Item> items) {
        JSONArray array = new JSONArray();
        for (Item item : items) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("albumId", item.albumId);
                obj.put("chapterId", item.chapterId);
                obj.put("title", item.title);
                obj.put("cover", item.cover);
                obj.put("page", item.page);
                obj.put("total", item.total);
                obj.put("updatedAt", item.updatedAt);
                array.put(obj);
            } catch (Exception ignored) {
            }
        }
        sp(context).edit().putString(KEY, array.toString()).apply();
    }
}
