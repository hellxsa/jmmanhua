package com.jmcomic.viewer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 原生漫画详情页：封面、标签、章节、阅读进度。 */
public final class AlbumActivity extends Activity {

    public static final String EXTRA_ID = "album_id";
    public static final String EXTRA_TITLE = "album_title";
    public static final String EXTRA_COVER = "album_cover";

    private Prefs prefs;
    private SiteLoader loader;

    private String albumId = "";
    private String fallbackTitle = "";
    private String fallbackCover = "";
    private AlbumDetail detail;
    private boolean bookmarked;

    private ImageButton star;
    private TextView titleView;
    private ScrollView scroll;
    private ImageView cover;
    private TextView initial;
    private TextView albumTitle;
    private TextView albumAuthor;
    private TextView albumPages;
    private TextView albumTags;
    private View progressCard;
    private TextView progressText;
    private ProgressBar progressBar;
    private TextView readButton;
    private TextView chaptersTitle;
    private LinearLayout chaptersContainer;
    private TextView descTitle;
    private TextView descView;
    private View loading;
    private View errorView;
    private TextView errorText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        albumId = getIntent().getStringExtra(EXTRA_ID);
        fallbackTitle = getIntent().getStringExtra(EXTRA_TITLE);
        fallbackCover = getIntent().getStringExtra(EXTRA_COVER);
        if (albumId == null || albumId.isEmpty()) {
            finish();
            return;
        }
        prefs = new Prefs(this);
        ImageLoader.setReferer(prefs.siteOrigin());
        setContentView(R.layout.activity_album);
        loader = new SiteLoader(this, prefs.isAdblockEnabled());
        bindViews();
        loadAlbum();
    }

    private void bindViews() {
        star = findViewById(R.id.btn_star);
        titleView = findViewById(R.id.title);
        scroll = findViewById(R.id.album_scroll);
        cover = findViewById(R.id.album_cover);
        initial = findViewById(R.id.album_initial);
        albumTitle = findViewById(R.id.album_title);
        albumAuthor = findViewById(R.id.album_author);
        albumPages = findViewById(R.id.album_pages);
        albumTags = findViewById(R.id.album_tags);
        progressCard = findViewById(R.id.album_progress_card);
        progressText = findViewById(R.id.album_progress_text);
        progressBar = findViewById(R.id.album_progress_bar);
        readButton = findViewById(R.id.album_read);
        chaptersTitle = findViewById(R.id.album_chapters_title);
        chaptersContainer = findViewById(R.id.album_chapters);
        descTitle = findViewById(R.id.album_desc_title);
        descView = findViewById(R.id.album_desc);
        loading = findViewById(R.id.album_loading);
        errorView = findViewById(R.id.album_error);
        errorText = findViewById(R.id.album_error_text);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.album_retry).setOnClickListener(v -> loadAlbum());
        star.setOnClickListener(v -> toggleBookmark());
        readButton.setOnClickListener(v -> openCurrentChapter());
    }

    private void loadAlbum() {
        loading.setVisibility(View.VISIBLE);
        errorView.setVisibility(View.GONE);
        loader.load(prefs.siteOrigin() + "/album/" + albumId, "js/extract_album.js",
                new SiteLoader.Callback() {
                    @Override
                    public void onSuccess(String json) {
                        if (isFinishing()) {
                            return;
                        }
                        try {
                            parseDetail(json);
                            populate();
                            loading.setVisibility(View.GONE);
                            scroll.setVisibility(View.VISIBLE);
                            errorView.setVisibility(View.GONE);
                        } catch (Exception e) {
                            showError("详情解析失败");
                        }
                    }

                    @Override
                    public void onError(String message) {
                        if (isFinishing()) {
                            return;
                        }
                        showError(message);
                    }
                });
    }

    private void parseDetail(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        AlbumDetail data = new AlbumDetail();
        data.id = root.optString("id", albumId);
        if (data.id.isEmpty()) {
            data.id = albumId;
        }
        data.title = root.optString("title", "");
        if (data.title.isEmpty()) {
            data.title = fallbackTitle == null ? albumId : fallbackTitle;
        }
        data.cover = root.optString("cover", "");
        if (data.cover.isEmpty()) {
            data.cover = fallbackCover == null ? "" : fallbackCover;
        }
        data.description = root.optString("description", "");
        data.readUrl = root.optString("readUrl", "");
        data.pageCount = root.optInt("pageCount", 0);

        JSONArray authors = root.optJSONArray("authors");
        if (authors != null) {
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < authors.length(); i++) {
                String value = authors.optString(i, "").trim();
                if (value.isEmpty()) {
                    continue;
                }
                if (builder.length() > 0) {
                    builder.append(", ");
                }
                builder.append(value);
            }
            data.author = builder.toString();
        }

        JSONArray tags = root.optJSONArray("tags");
        if (tags != null) {
            for (int i = 0; i < tags.length(); i++) {
                String value = tags.optString(i, "").trim();
                if (!value.isEmpty()) {
                    data.tags.add(value);
                }
            }
        }

        JSONArray chapters = root.optJSONArray("chapters");
        if (chapters != null) {
            for (int i = 0; i < chapters.length(); i++) {
                JSONObject obj = chapters.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String id = obj.optString("id", "");
                if (id.isEmpty()) {
                    continue;
                }
                data.chapters.add(new AlbumDetail.Chapter(id,
                        obj.optString("title", "第 " + (i + 1) + " 话"),
                        obj.optString("url", prefs.siteOrigin() + "/photo/" + id)));
            }
        }
        if (data.chapters.isEmpty()) {
            data.chapters.add(new AlbumDetail.Chapter(albumId, "开始阅读",
                    prefs.siteOrigin() + "/photo/" + albumId));
        }
        detail = data;
    }

    private void populate() {
        titleView.setText(detail.title);
        albumTitle.setText(detail.title);
        if (detail.cover.isEmpty()) {
            initial.setVisibility(View.VISIBLE);
            initial.setText(firstChar(detail.title));
            cover.setTag(R.id.tag_image_url, null);
            cover.setImageDrawable(null);
            cover.setBackgroundResource(R.drawable.bg_cover_placeholder);
        } else {
            initial.setVisibility(View.GONE);
            ImageLoader.get().load(detail.cover, cover, dp(120), dp(164));
        }

        if (detail.author.isEmpty()) {
            albumAuthor.setVisibility(View.GONE);
        } else {
            albumAuthor.setVisibility(View.VISIBLE);
            albumAuthor.setText(getString(R.string.album_author, detail.author));
        }

        if (detail.pageCount > 0) {
            albumPages.setVisibility(View.VISIBLE);
            albumPages.setText(getString(R.string.album_pages, detail.pageCount));
        } else {
            albumPages.setVisibility(View.GONE);
        }

        if (detail.tags.isEmpty()) {
            albumTags.setVisibility(View.GONE);
        } else {
            albumTags.setVisibility(View.VISIBLE);
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < detail.tags.size(); i++) {
                if (i > 0) {
                    builder.append(" · ");
                }
                builder.append(detail.tags.get(i));
            }
            albumTags.setText(builder.toString());
        }

        if (detail.description == null || detail.description.trim().isEmpty()) {
            descView.setText(R.string.album_no_desc);
        } else {
            descView.setText(detail.description.trim());
        }

        buildChapters();
        updateProgress();
        updateBookmark();
        if (bookmarked) {
            Bookmarks.add(this, new Bookmarks.Item(detail.id, detail.title,
                    detail.cover, prefs.siteOrigin() + "/album/" + detail.id));
        }
    }

    private void buildChapters() {
        chaptersContainer.removeAllViews();
        if (detail == null || detail.chapters.isEmpty()) {
            chaptersTitle.setVisibility(View.GONE);
            return;
        }
        chaptersTitle.setVisibility(View.VISIBLE);
        ProgressStore.Item saved = ProgressStore.get(this, detail.id);
        for (int i = 0; i < detail.chapters.size(); i++) {
            final AlbumDetail.Chapter chapter = detail.chapters.get(i);
            int startPage = 0;
            String label = chapter.title;
            if (saved != null && chapter.id.equals(saved.chapterId) && saved.total > 0) {
                startPage = Math.max(0, saved.page);
                label = chapter.title + "  ·  "
                        + getString(R.string.album_chapter_page, saved.page + 1);
            }
            final int resumePage = startPage;
            TextView row = new TextView(this);
            row.setText(label);
            row.setTextColor(getColor(R.color.text));
            row.setTextSize(14);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(13), dp(14), dp(13));
            row.setBackgroundResource(R.drawable.bg_card);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            row.setLayoutParams(lp);
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> startReader(chapter, resumePage));
            chaptersContainer.addView(row);
        }
    }

    private void updateProgress() {
        if (detail == null) {
            return;
        }
        ProgressStore.Item p = ProgressStore.get(this, detail.id);
        if (p != null && p.total > 0) {
            progressCard.setVisibility(View.VISIBLE);
            progressText.setText(getString(R.string.album_progress, p.page + 1, p.total));
            progressBar.setMax(p.total);
            progressBar.setProgress(Math.min(p.total, p.page + 1));
            readButton.setText(getString(R.string.album_continue_page, p.page + 1));
        } else {
            progressCard.setVisibility(View.VISIBLE);
            progressText.setText(R.string.album_unread);
            progressBar.setMax(100);
            progressBar.setProgress(0);
            readButton.setText(R.string.album_read);
        }
    }

    private void updateBookmark() {
        String id = detail != null && !detail.id.isEmpty() ? detail.id : albumId;
        bookmarked = Bookmarks.contains(this, id);
        star.setImageResource(bookmarked ? R.drawable.ic_star_filled : R.drawable.ic_star);
        star.setColorFilter(getColor(bookmarked ? R.color.accent : R.color.icon_dim));
    }

    private void toggleBookmark() {
        if (detail == null) {
            return;
        }
        if (bookmarked) {
            Bookmarks.remove(this, detail.id);
            toast(R.string.toast_bookmark_removed);
        } else {
            Bookmarks.add(this, new Bookmarks.Item(detail.id, detail.title,
                    detail.cover, prefs.siteOrigin() + "/album/" + detail.id));
            toast(R.string.toast_bookmark_added);
        }
        updateBookmark();
    }

    private void openCurrentChapter() {
        if (detail == null || detail.chapters.isEmpty()) {
            toast(R.string.toast_load_error);
            return;
        }
        ProgressStore.Item p = ProgressStore.get(this, detail.id);
        AlbumDetail.Chapter chapter = detail.chapters.get(0);
        int page = 0;
        if (p != null) {
            for (AlbumDetail.Chapter c : detail.chapters) {
                if (c.id.equals(p.chapterId)) {
                    chapter = c;
                    page = p.page;
                    break;
                }
            }
        }
        startReader(chapter, page);
    }

    private void startReader(AlbumDetail.Chapter chapter, int page) {
        Intent intent = new Intent(this, ReaderActivity.class);
        intent.putExtra(ReaderActivity.EXTRA_ALBUM_ID, detail.id);
        intent.putExtra(ReaderActivity.EXTRA_CHAPTER_ID, chapter.id);
        intent.putExtra(ReaderActivity.EXTRA_TITLE, detail.title);
        intent.putExtra(ReaderActivity.EXTRA_COVER, detail.cover);
        intent.putExtra(ReaderActivity.EXTRA_PAGE, page);
        startActivity(intent);
    }

    private void showError(String message) {
        loading.setVisibility(View.GONE);
        scroll.setVisibility(View.GONE);
        errorView.setVisibility(View.VISIBLE);
        errorText.setText(message == null || message.isEmpty()
                ? getString(R.string.album_error) : message);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateProgress();
        updateBookmark();
    }

    @Override
    protected void onPause() {
        SiteLoader.flushCookies();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (loader != null) {
            loader.destroy();
        }
        super.onDestroy();
    }

    private String firstChar(String text) {
        if (text == null || text.trim().isEmpty()) {
            return "?";
        }
        String value = text.trim();
        return value.substring(0, value.offsetByCodePoints(0, 1));
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toast(int resId) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show();
    }
}
