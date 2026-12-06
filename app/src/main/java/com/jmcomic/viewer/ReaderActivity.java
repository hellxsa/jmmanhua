package com.jmcomic.viewer;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 原生竖屏漫画阅读器：直接加载 CDN 图片，自动保存页码。 */
public final class ReaderActivity extends Activity {

    public static final String EXTRA_ALBUM_ID = "album_id";
    public static final String EXTRA_CHAPTER_ID = "chapter_id";
    public static final String EXTRA_TITLE = "title";
    public static final String EXTRA_COVER = "cover";
    public static final String EXTRA_PAGE = "page";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<ReaderPage.Page> pages = new ArrayList<>();
    private final List<ImageView> pageViews = new ArrayList<>();

    private Prefs prefs;
    private SiteLoader loader;

    private String albumId = "";
    private String chapterId = "";
    private String title = "";
    private String cover = "";
    private ReaderPage data;

    private ScrollView scroll;
    private LinearLayout pagesContainer;
    private LinearLayout topBar;
    private LinearLayout bottomBar;
    private TextView titleView;
    private TextView pageLabel;
    private TextView progressText;
    private SeekBar seek;
    private TextView nextButton;
    private View loading;
    private View errorView;
    private TextView errorText;

    private int screenWidth;
    private int currentPage;
    private int initialPage;
    private boolean restoring;
    private boolean updatingSeek;
    private boolean chromeVisible = true;

    private final Runnable saveRunnable = new Runnable() {
        @Override
        public void run() {
            saveProgress();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        albumId = value(getIntent().getStringExtra(EXTRA_ALBUM_ID));
        chapterId = value(getIntent().getStringExtra(EXTRA_CHAPTER_ID));
        title = value(getIntent().getStringExtra(EXTRA_TITLE));
        cover = value(getIntent().getStringExtra(EXTRA_COVER));
        initialPage = getIntent().getIntExtra(EXTRA_PAGE, -1);
        if (savedInstanceState != null) {
            int restored = savedInstanceState.getInt("current_page", -1);
            if (restored >= 0) {
                initialPage = restored;
            }
        }

        if (chapterId.isEmpty()) {
            finish();
            return;
        }

        prefs = new Prefs(this);
        ImageLoader.setReferer(prefs.siteOrigin());
        setContentView(R.layout.activity_reader);
        loader = new SiteLoader(this, prefs.isAdblockEnabled());
        bindViews();
        setup();
        applyImmersive();
        chromeVisible = !prefs.isAutoReader();
        topBar.setVisibility(chromeVisible ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(chromeVisible ? View.VISIBLE : View.GONE);
        if (prefs.isKeepScreenOn()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        loadChapter();
    }

    private void bindViews() {
        scroll = findViewById(R.id.reader_scroll);
        pagesContainer = findViewById(R.id.reader_pages);
        topBar = findViewById(R.id.reader_top);
        bottomBar = findViewById(R.id.reader_bottom);
        titleView = findViewById(R.id.reader_title);
        pageLabel = findViewById(R.id.reader_page_label);
        progressText = findViewById(R.id.reader_progress_text);
        seek = findViewById(R.id.reader_seek);
        nextButton = findViewById(R.id.reader_next);
        loading = findViewById(R.id.reader_loading);
        errorView = findViewById(R.id.reader_error);
        errorText = findViewById(R.id.reader_error_text);
    }

    private void setup() {
        findViewById(R.id.reader_back).setOnClickListener(v -> finish());
        findViewById(R.id.reader_retry).setOnClickListener(v -> loadChapter());
        nextButton.setOnClickListener(v -> openNextChapter());

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser && !updatingSeek && !restoring) {
                    scrollToPage(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                if (!restoring) {
                    scheduleSave();
                }
            }
        });

        final GestureDetector detector = new GestureDetector(this,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override
                    public boolean onDown(MotionEvent e) {
                        return true;
                    }

                    @Override
                    public boolean onSingleTapUp(MotionEvent e) {
                        toggleChrome();
                        return true;
                    }
                });
        scroll.setOnTouchListener((v, event) -> {
            detector.onTouchEvent(event);
            return false;
        });
        scroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) ->
                onScrollChanged());
    }

    private void loadChapter() {
        loading.setVisibility(View.VISIBLE);
        errorView.setVisibility(View.GONE);
        scroll.setVisibility(View.INVISIBLE);
        pagesContainer.removeAllViews();
        pageViews.clear();
        pages.clear();
        data = null;
        restoring = false;

        loader.load(prefs.siteOrigin() + "/photo/" + chapterId, "js/extract_photo.js",
                new SiteLoader.Callback() {
                    @Override
                    public void onSuccess(String json) {
                        if (isFinishing()) {
                            return;
                        }
                        try {
                            parse(json);
                            if (pages.isEmpty()) {
                                showError("没有解析到漫画图片");
                                return;
                            }
                            buildPages();
                            loading.setVisibility(View.GONE);
                            errorView.setVisibility(View.GONE);
                            scroll.setVisibility(View.VISIBLE);
                        } catch (Exception e) {
                            showError("漫画数据解析失败");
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

    private void parse(String json) throws Exception {
        JSONObject root = new JSONObject(json);
        ReaderPage page = new ReaderPage();
        page.albumId = root.optString("albumId", "");
        if (page.albumId.isEmpty()) {
            page.albumId = albumId;
        }
        page.chapterId = root.optString("chapterId", "");
        if (page.chapterId.isEmpty()) {
            page.chapterId = chapterId;
        }
        page.title = root.optString("title", "");
        if (page.title.isEmpty()) {
            page.title = title;
        }
        page.cover = root.optString("cover", "");
        if (page.cover.isEmpty()) {
            page.cover = cover;
        }
        page.nextChapterId = root.optInt("nextChapterId", 0);
        page.scrambleId = root.optString("scrambleId", "0");

        JSONArray array = root.optJSONArray("pages");
        if (array != null) {
            for (int i = 0; i < array.length(); i++) {
                JSONObject obj = array.optJSONObject(i);
                if (obj == null) {
                    continue;
                }
                String url = obj.optString("url", "");
                if (url.isEmpty()) {
                    continue;
                }
                page.pages.add(new ReaderPage.Page(url,
                        obj.optInt("w", 960), obj.optInt("h", 1400),
                        Scramble.segments(page.scrambleId, url)));
            }
        }

        // 优先使用调用方传入的漫画 ID（详情页 / 书架里的 albumId）。
        // 章节页内联脚本里的 aid 是章节 photo id，多章节作品会与书架对不上，
        // 导致「点书签续读」找不到进度而退回详情页。
        if (!albumId.isEmpty()) {
            page.albumId = albumId;
        } else if (page.albumId.isEmpty()) {
            page.albumId = page.chapterId;
        }
        if (page.cover.isEmpty() && !page.pages.isEmpty()) {
            page.cover = page.pages.get(0).url;
        }
        data = page;
        albumId = page.albumId;
        chapterId = page.chapterId;
        title = page.title;
        cover = page.cover;
        pages.addAll(page.pages);
    }

    private void buildPages() {
        restoring = true;
        pagesContainer.removeAllViews();
        pageViews.clear();
        screenWidth = getResources().getDisplayMetrics().widthPixels;
        if (screenWidth <= 0) {
            screenWidth = 1080;
        }

        for (int i = 0; i < pages.size(); i++) {
            ReaderPage.Page page = pages.get(i);
            ImageView view = new ImageView(this);
            view.setScaleType(ImageView.ScaleType.FIT_XY);
            view.setBackgroundColor(Color.rgb(8, 8, 10));
            view.setContentDescription("第 " + (i + 1) + " 页");
            int height = heightFor(page);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, height);
            lp.bottomMargin = dp(2);
            pagesContainer.addView(view, lp);
            pageViews.add(view);
        }

        titleView.setText(title.isEmpty() ? getString(R.string.reader_title) : title);
        nextButton.setVisibility(data != null && data.nextChapterId > 0
                ? View.VISIBLE : View.GONE);

        int start = initialPage;
        if (start < 0) {
            ProgressStore.Item saved = ProgressStore.get(this, albumId);
            if (saved != null && chapterId.equals(saved.chapterId)) {
                start = saved.page;
            } else {
                start = 0;
            }
        }
        start = Math.max(0, Math.min(pages.size() - 1, start));
        currentPage = start;
        updatePageUi();
        ensureRange(currentPage);
        restoreTo(start);
    }

    private void restoreTo(final int index) {
        restoring = true;
        pagesContainer.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        pagesContainer.getViewTreeObserver()
                                .removeOnGlobalLayoutListener(this);
                        scrollToPage(index);
                        restoring = false;
                    }
                });
        scroll.post(() -> {
            if (restoring) {
                scrollToPage(index);
            }
        });
    }

    private void onScrollChanged() {
        if (pages.isEmpty() || pageViews.isEmpty() || scroll.getHeight() <= 0) {
            return;
        }
        if (pageViews.get(0).getHeight() <= 0) {
            return;
        }
        int y = scroll.getScrollY() + Math.min(scroll.getHeight() / 3, dp(240));
        int index = 0;
        for (int i = 0; i < pageViews.size(); i++) {
            if (pageViews.get(i).getTop() <= y) {
                index = i;
            } else {
                break;
            }
        }
        if (index != currentPage) {
            currentPage = index;
            updatePageUi();
            if (!restoring) {
                scheduleSave();
            }
        }
        ensureRange(currentPage);
    }

    private void updatePageUi() {
        if (pages.isEmpty()) {
            return;
        }
        int total = pages.size();
        String text = getString(R.string.reader_page, currentPage + 1, total);
        pageLabel.setText(text);
        progressText.setText(text);
        updatingSeek = true;
        seek.setMax(Math.max(1, total - 1));
        seek.setProgress(Math.min(currentPage, total - 1));
        updatingSeek = false;
    }

    private void scrollToPage(int index) {
        if (index < 0 || index >= pageViews.size()) {
            return;
        }
        currentPage = index;
        updatePageUi();
        scroll.scrollTo(0, pageViews.get(index).getTop());
        ensureRange(index);
    }

    private void ensureRange(int center) {
        int start = Math.max(0, center - 1);
        int end = Math.min(pageViews.size() - 1, center + 2);
        for (int i = start; i <= end; i++) {
            ensureLoaded(i);
        }
        for (int i = 0; i < pageViews.size(); i++) {
            if (i < center - 6 || i > center + 6) {
                ImageView view = pageViews.get(i);
                if (view.getDrawable() != null) {
                    ImageLoader.get().clear(view);
                }
            }
        }
    }

    private void ensureLoaded(int index) {
        if (index < 0 || index >= pageViews.size()) {
            return;
        }
        ImageView view = pageViews.get(index);
        if (view.getDrawable() != null) {
            return;
        }
        if (view.getTag(R.id.tag_image_url) != null) {
            return;
        }
        ReaderPage.Page page = pages.get(index);
        ImageLoader.get().load(page.url, view, screenWidth, heightFor(page), page.segments,
                new ImageLoader.SizeListener() {
                    @Override
                    public void onLoaded(int width, int height) {
                        applyAspect(view, width, height);
                    }
                });
    }

    /** 用真实图片比例修正占位高度，避免长图被压扁或留大片空白。 */
    private void applyAspect(ImageView view, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        int w = view.getWidth();
        if (w <= 0) {
            w = screenWidth;
        }
        int target = Math.max(dp(120), (int) ((long) w * height / width));
        ViewGroup.LayoutParams lp = view.getLayoutParams();
        if (lp == null || lp.height == target) {
            return;
        }
        int old = view.getHeight();
        int top = view.getTop();
        int scrollY = scroll.getScrollY();
        lp.height = target;
        view.setLayoutParams(lp);
        // 整页都在视口上方时，保持当前阅读位置不跳动。
        if (old > 0 && top >= 0 && top + old <= scrollY) {
            scroll.scrollBy(0, target - old);
        }
    }

    private int heightFor(ReaderPage.Page page) {
        int width = Math.max(1, page.width);
        return Math.max(dp(120), (int) ((long) screenWidth * page.height / width));
    }

    private void scheduleSave() {
        handler.removeCallbacks(saveRunnable);
        handler.postDelayed(saveRunnable, 800);
    }

    private void saveProgress() {
        if (data == null || pages.isEmpty()) {
            return;
        }
        ProgressStore.Item item = new ProgressStore.Item();
        item.albumId = albumId;
        item.chapterId = chapterId;
        item.title = title;
        item.cover = cover;
        item.page = Math.max(0, Math.min(currentPage, pages.size() - 1));
        item.total = pages.size();
        item.updatedAt = System.currentTimeMillis();
        ProgressStore.save(this, item);
    }

    private void openNextChapter() {
        if (data == null || data.nextChapterId <= 0) {
            return;
        }
        saveProgress();
        Intent intent = new Intent(this, ReaderActivity.class);
        intent.putExtra(EXTRA_ALBUM_ID, albumId);
        intent.putExtra(EXTRA_CHAPTER_ID, String.valueOf(data.nextChapterId));
        intent.putExtra(EXTRA_TITLE, title);
        intent.putExtra(EXTRA_COVER, cover);
        intent.putExtra(EXTRA_PAGE, 0);
        startActivity(intent);
        finish();
    }

    private void toggleChrome() {
        chromeVisible = !chromeVisible;
        topBar.setVisibility(chromeVisible ? View.VISIBLE : View.GONE);
        bottomBar.setVisibility(chromeVisible ? View.VISIBLE : View.GONE);
    }

    private void showError(String message) {
        loading.setVisibility(View.GONE);
        scroll.setVisibility(View.GONE);
        errorView.setVisibility(View.VISIBLE);
        errorText.setText(message == null || message.isEmpty()
                ? getString(R.string.reader_error) : message);
    }

    private void applyImmersive() {
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            applyImmersive();
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(saveRunnable);
        saveProgress();
        SiteLoader.flushCookies();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("current_page", currentPage);
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (loader != null) {
            loader.destroy();
        }
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        saveProgress();
        super.onBackPressed();
    }

    private String value(String text) {
        return text == null ? "" : text;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
