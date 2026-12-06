package com.jmcomic.viewer;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.List;

/** 轻量本地设置。 */
public final class Prefs {

    private static final String FILE = "jm_viewer_prefs";
    private static final String KEY_ADBLOCK = "adblock_enabled";
    private static final String KEY_AGE = "age_verified";
    private static final String KEY_AUTO_READER = "auto_reader";
    private static final String KEY_KEEP_ON = "keep_screen_on";
    private static final String KEY_HISTORY = "search_history";
    private static final String KEY_SITE_ORIGIN = "site_origin";
    private static final int HISTORY_LIMIT = 10;

    /** 默认入口；站点会自动跳转到当前可用镜像。 */
    public static final String DEFAULT_ORIGIN = "https://comic18j-neo.com";

    private final SharedPreferences sp;

    public Prefs(Context context) {
        sp = context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public boolean isAdblockEnabled() {
        return sp.getBoolean(KEY_ADBLOCK, true);
    }

    public void setAdblockEnabled(boolean enabled) {
        sp.edit().putBoolean(KEY_ADBLOCK, enabled).apply();
    }

    public boolean isAgeVerified() {
        return sp.getBoolean(KEY_AGE, false);
    }

    public void setAgeVerified(boolean verified) {
        sp.edit().putBoolean(KEY_AGE, verified).apply();
    }

    public boolean isAutoReader() {
        return sp.getBoolean(KEY_AUTO_READER, false);
    }

    public void setAutoReader(boolean enabled) {
        sp.edit().putBoolean(KEY_AUTO_READER, enabled).apply();
    }

    public boolean isKeepScreenOn() {
        return sp.getBoolean(KEY_KEEP_ON, true);
    }

    public void setKeepScreenOn(boolean enabled) {
        sp.edit().putBoolean(KEY_KEEP_ON, enabled).apply();
    }

    public List<String> searchHistory() {
        List<String> result = new ArrayList<>();
        try {
            JSONArray array = new JSONArray(sp.getString(KEY_HISTORY, "[]"));
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "").trim();
                if (!value.isEmpty()) {
                    result.add(value);
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public void addSearchHistory(String query) {
        if (query == null) {
            return;
        }
        String value = query.trim();
        if (value.isEmpty()) {
            return;
        }
        List<String> items = searchHistory();
        items.remove(value);
        items.add(0, value);
        while (items.size() > HISTORY_LIMIT) {
            items.remove(items.size() - 1);
        }
        saveHistory(items);
    }

    public void clearSearchHistory() {
        sp.edit().remove(KEY_HISTORY).apply();
    }

    /** 已成功访问过的站点线路；固定下来可避免每次都跳到新域名重新验证。 */
    public String siteOrigin() {
        String value = sp.getString(KEY_SITE_ORIGIN, "");
        if (value == null || value.isEmpty()) {
            return DEFAULT_ORIGIN;
        }
        return value;
    }

    public void setSiteOrigin(String origin) {
        if (origin == null || origin.isEmpty()) {
            return;
        }
        sp.edit().putString(KEY_SITE_ORIGIN, origin).apply();
    }

    public void clearSiteOrigin() {
        sp.edit().remove(KEY_SITE_ORIGIN).apply();
    }

    private void saveHistory(List<String> items) {
        JSONArray array = new JSONArray();
        for (String item : items) {
            array.put(item);
        }
        sp.edit().putString(KEY_HISTORY, array.toString()).apply();
    }
}
