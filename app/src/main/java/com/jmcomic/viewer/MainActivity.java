package com.jmcomic.viewer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.CookieManager;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** 原生主界面：首页、书架、搜索、设置。 */
public final class MainActivity extends Activity {

    private static final int TAB_HOME = 0;
    private static final int TAB_LIBRARY = 1;
    private static final int TAB_SEARCH = 2;
    private static final int TAB_SETTINGS = 3;
    private static final int REQ_LOGIN = 1001;

    private Prefs prefs;
    private SiteLoader loader;

    private int currentTab = -1;
    private long lastBackPress;
    private boolean homeLoaded;
    private boolean homeLoading;
    private boolean searchLoading;
    private boolean searchLoadingMore;
    private boolean suppressSettings;

    private final List<Album> homeItems = new ArrayList<>();
    private final List<Album> searchItems = new ArrayList<>();

    private AlbumAdapter homeAdapter;
    private AlbumAdapter searchAdapter;
    private LibraryAdapter libraryAdapter;

    private TextView titleView;
    private ImageButton btnRefresh;
    private ImageButton btnMore;

    private View screenHome;
    private View screenLibrary;
    private View screenSearch;
    private View screenSettings;

    private GridView homeGrid;
    private View homeContinueWrap;
    private LinearLayout homeContinueList;
    private View homeLoadingView;
    private View homeEmptyView;
    private View homeErrorView;
    private TextView homeErrorText;

    private ListView libraryList;
    private TextView libraryCount;
    private View libraryContent;
    private View libraryEmptyView;

    private EditText searchInput;
    private View searchHistoryWrap;
    private View searchResultsWrap;
    private View searchLoadingView;
    private View searchErrorView;
    private LinearLayout searchHistoryList;
    private TextView searchEmpty;
    private TextView searchClear;
    private TextView searchStatus;
    private GridView searchGrid;
    private TextView searchNoResults;
    private TextView searchMore;
    private TextView searchErrorText;

    private LinearLayout settingsContainer;
    private Switch settingsAdblock;
    private Switch settingsKeepOn;
    private Switch settingsAutoReader;

    private String lastQuery = "";
    private int searchPage = 1;
    private int searchTotal;
    private boolean searchHasMore;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        ImageLoader.setReferer(prefs.siteOrigin());
        setContentView(R.layout.activity_main);
        loader = new SiteLoader(this, prefs.isAdblockEnabled());
        bindViews();
        setupNavigation();
        setupHome();
        setupLibrary();
        setupSearch();
        buildSettings();
        selectTab(TAB_HOME);
        if (prefs.isAgeVerified()) {
            loadHome();
        } else {
            showAgeGate();
        }
    }

    private void bindViews() {
        titleView = findViewById(R.id.title);
        btnRefresh = findViewById(R.id.btn_refresh);
        btnMore = findViewById(R.id.btn_more);

        screenHome = findViewById(R.id.screen_home);
        screenLibrary = findViewById(R.id.screen_library);
        screenSearch = findViewById(R.id.screen_search);
        screenSettings = findViewById(R.id.screen_settings);

        homeGrid = findViewById(R.id.home_grid);
        homeContinueWrap = findViewById(R.id.home_continue_wrap);
        homeContinueList = findViewById(R.id.home_continue_list);
        homeLoadingView = findViewById(R.id.home_loading);
        homeEmptyView = findViewById(R.id.home_empty);
        homeErrorView = findViewById(R.id.home_error);
        homeErrorText = findViewById(R.id.home_error_text);

        libraryList = findViewById(R.id.library_list);
        libraryCount = findViewById(R.id.library_count);
        libraryContent = findViewById(R.id.library_content);
        libraryEmptyView = findViewById(R.id.library_empty);

        searchInput = findViewById(R.id.search_input);
        searchHistoryWrap = findViewById(R.id.search_history_wrap);
        searchResultsWrap = findViewById(R.id.search_results_wrap);
        searchLoadingView = findViewById(R.id.search_loading);
        searchErrorView = findViewById(R.id.search_error);
        searchHistoryList = findViewById(R.id.search_history_list);
        searchEmpty = findViewById(R.id.search_empty);
        searchClear = findViewById(R.id.search_clear);
        searchStatus = findViewById(R.id.search_status);
        searchGrid = findViewById(R.id.search_grid);
        searchNoResults = findViewById(R.id.search_no_results);
        searchMore = findViewById(R.id.search_more);
        searchErrorText = findViewById(R.id.search_error_text);

        settingsContainer = findViewById(R.id.settings_container);
    }

    private void setupNavigation() {
        findViewById(R.id.nav_home).setOnClickListener(v -> selectTab(TAB_HOME));
        findViewById(R.id.nav_library).setOnClickListener(v -> selectTab(TAB_LIBRARY));
        findViewById(R.id.nav_search).setOnClickListener(v -> selectTab(TAB_SEARCH));
        findViewById(R.id.nav_settings).setOnClickListener(v -> selectTab(TAB_SETTINGS));

        btnRefresh.setOnClickListener(v -> {
            if (currentTab == TAB_HOME) {
                loadHome();
            } else if (currentTab == TAB_SEARCH) {
                if (!lastQuery.isEmpty()) {
                    loadSearch(lastQuery, 1, false);
                }
            }
        });
        btnMore.setOnClickListener(v -> showMenu());
    }

    private void selectTab(int tab) {
        if (tab == currentTab) {
            if (tab == TAB_HOME) {
                homeGrid.setSelection(0);
                if (prefs.isAgeVerified() && !homeLoading) {
                    loadHome();
                }
            } else if (tab == TAB_LIBRARY) {
                refreshLibrary();
            } else if (tab == TAB_SEARCH) {
                refreshSearchHistory();
            }
            return;
        }

        currentTab = tab;
        screenHome.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        screenLibrary.setVisibility(tab == TAB_LIBRARY ? View.VISIBLE : View.GONE);
        screenSearch.setVisibility(tab == TAB_SEARCH ? View.VISIBLE : View.GONE);
        screenSettings.setVisibility(tab == TAB_SETTINGS ? View.VISIBLE : View.GONE);

        if (tab == TAB_HOME) {
            titleView.setText(R.string.home_title);
        } else if (tab == TAB_LIBRARY) {
            titleView.setText(R.string.library_title);
        } else if (tab == TAB_SEARCH) {
            titleView.setText(R.string.search_title);
        } else {
            titleView.setText(R.string.settings_title);
        }

        btnRefresh.setVisibility(tab == TAB_HOME || tab == TAB_SEARCH
                ? View.VISIBLE : View.GONE);
        btnMore.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        updateNav();

        if (tab == TAB_HOME) {
            refreshContinue();
            if (!homeLoaded && !homeLoading && prefs.isAgeVerified()) {
                loadHome();
            }
        } else if (tab == TAB_LIBRARY) {
            refreshLibrary();
        } else if (tab == TAB_SEARCH) {
            refreshSearchHistory();
            if (searchItems.isEmpty()) {
                showSearchHistory();
            } else {
                showSearchResults();
            }
        } else {
            syncSettings();
        }
    }

    private void updateNav() {
        updateNavItem(R.id.nav_home_indicator, R.id.nav_home_icon, R.id.nav_home_label,
                currentTab == TAB_HOME);
        updateNavItem(R.id.nav_library_indicator, R.id.nav_library_icon, R.id.nav_library_label,
                currentTab == TAB_LIBRARY);
        updateNavItem(R.id.nav_search_indicator, R.id.nav_search_icon, R.id.nav_search_label,
                currentTab == TAB_SEARCH);
        updateNavItem(R.id.nav_settings_indicator, R.id.nav_settings_icon, R.id.nav_settings_label,
                currentTab == TAB_SETTINGS);
    }

    private void updateNavItem(int indicatorId, int iconId, int labelId, boolean selected) {
        View indicator = findViewById(indicatorId);
        ImageView icon = findViewById(iconId);
        TextView label = findViewById(labelId);
        if (selected) {
            indicator.setBackgroundResource(R.drawable.bg_nav_indicator);
            icon.setColorFilter(getColor(R.color.on_primary_container));
            label.setTextColor(getColor(R.color.accent));
            label.setTypeface(null, Typeface.BOLD);
        } else {
            indicator.setBackgroundColor(0x00000000);
            icon.setColorFilter(getColor(R.color.text_dim));
            label.setTextColor(getColor(R.color.text_dim));
            label.setTypeface(null, Typeface.NORMAL);
        }
    }

    private void setupHome() {
        homeAdapter = new AlbumAdapter(this);
        homeGrid.setAdapter(homeAdapter);
        homeGrid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openAlbum(homeAdapter.getItem(position));
            }
        });
        findViewById(R.id.home_refresh).setOnClickListener(v -> loadHome());
        findViewById(R.id.home_retry).setOnClickListener(v -> loadHome());
    }

    private void loadHome() {
        if (homeLoading) {
            return;
        }
        homeLoading = true;
        showHomeLoading();
        loader.load(prefs.siteOrigin() + "/", "js/extract_home.js", new SiteLoader.Callback() {
            @Override
            public void onSuccess(String json) {
                if (isFinishing()) {
                    return;
                }
                homeLoading = false;
                try {
                    JSONObject root = new JSONObject(json);
                    List<Album> list = parseAlbums(root.optJSONArray("items"));
                    if (list.isEmpty()) {
                        showHomeError("没有解析到漫画内容");
                        return;
                    }
                    homeItems.clear();
                    homeItems.addAll(list);
                    homeAdapter.setItems(homeItems);
                    homeLoaded = true;
                    homeLoadingView.setVisibility(View.GONE);
                    homeErrorView.setVisibility(View.GONE);
                    homeEmptyView.setVisibility(View.GONE);
                    homeGrid.setVisibility(View.VISIBLE);
                    refreshContinue();
                } catch (Exception e) {
                    showHomeError("首页数据解析失败");
                }
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) {
                    return;
                }
                homeLoading = false;
                showHomeError(message);
            }
        });
    }

    private void showHomeLoading() {
        homeLoadingView.setVisibility(View.VISIBLE);
        homeErrorView.setVisibility(View.GONE);
        homeEmptyView.setVisibility(View.GONE);
    }

    private void showHomeError(String message) {
        homeLoadingView.setVisibility(View.GONE);
        if (!homeItems.isEmpty()) {
            homeErrorView.setVisibility(View.GONE);
            toast(message);
            return;
        }
        homeErrorView.setVisibility(View.VISIBLE);
        homeErrorText.setText(message == null || message.isEmpty()
                ? getString(R.string.home_error) : message);
    }

    private List<Album> parseAlbums(JSONArray array) {
        List<Album> list = new ArrayList<>();
        if (array == null) {
            return list;
        }
        for (int i = 0; i < array.length(); i++) {
            JSONObject obj = array.optJSONObject(i);
            if (obj == null) {
                continue;
            }
            String id = obj.optString("id", "");
            String title = obj.optString("title", "");
            if (id.isEmpty() || title.isEmpty()) {
                continue;
            }
            list.add(new Album(
                    id,
                    title,
                    obj.optString("cover", ""),
                    obj.optString("category", ""),
                    obj.optString("likes", ""),
                    obj.optString("url", prefs.siteOrigin() + "/album/" + id)
            ));
        }
        return list;
    }

    private void refreshContinue() {
        ProgressStore.Item item = ProgressStore.latest(this);
        if (item == null || item.title.isEmpty()) {
            homeContinueWrap.setVisibility(View.GONE);
            return;
        }
        homeContinueWrap.setVisibility(View.VISIBLE);
        homeContinueList.removeAllViews();

        View card = LayoutInflater.from(this).inflate(R.layout.item_continue,
                homeContinueList, false);
        ImageView cover = card.findViewById(R.id.continue_cover);
        TextView initial = card.findViewById(R.id.continue_initial);
        TextView title = card.findViewById(R.id.continue_title);
        TextView progress = card.findViewById(R.id.continue_progress);

        title.setText(item.title);
        if (item.total > 0) {
            progress.setText(getString(R.string.album_progress, item.page + 1, item.total));
        } else {
            progress.setText(R.string.album_continue);
        }
        if (item.cover.isEmpty()) {
            initial.setVisibility(View.VISIBLE);
            initial.setText(firstChar(item.title));
        } else {
            initial.setVisibility(View.GONE);
            ImageLoader.get().load(item.cover, cover, dp(56), dp(74));
        }

        card.setOnClickListener(v -> startReader(item.albumId, item.chapterId,
                item.title, item.cover, item.page));
        homeContinueList.addView(card);
    }

    private void openAlbum(Album album) {
        Intent intent = new Intent(this, AlbumActivity.class);
        intent.putExtra(AlbumActivity.EXTRA_ID, album.id);
        intent.putExtra(AlbumActivity.EXTRA_TITLE, album.title);
        intent.putExtra(AlbumActivity.EXTRA_COVER, album.cover);
        startActivity(intent);
    }

    private void startReader(String albumId, String chapterId, String title,
                             String cover, int page) {
        if (chapterId == null || chapterId.isEmpty()) {
            toast(R.string.toast_load_error);
            return;
        }
        Intent intent = new Intent(this, ReaderActivity.class);
        intent.putExtra(ReaderActivity.EXTRA_ALBUM_ID, albumId);
        intent.putExtra(ReaderActivity.EXTRA_CHAPTER_ID, chapterId);
        intent.putExtra(ReaderActivity.EXTRA_TITLE, title);
        intent.putExtra(ReaderActivity.EXTRA_COVER, cover);
        intent.putExtra(ReaderActivity.EXTRA_PAGE, page);
        startActivity(intent);
    }

    private void setupLibrary() {
        libraryAdapter = new LibraryAdapter(this, new LibraryAdapter.Listener() {
            @Override
            public void onDelete(Bookmarks.Item item) {
                confirmDelete(item);
            }

            @Override
            public void onOpen(Bookmarks.Item item) {
                openFromBookmark(item);
            }

            @Override
            public void onOpenDetail(Bookmarks.Item item) {
                openBookmarkDetail(item);
            }
        });
        libraryList.setAdapter(libraryAdapter);
        findViewById(R.id.library_go_home).setOnClickListener(v -> selectTab(TAB_HOME));
    }

    /** 书签点击：有阅读进度时直接续读，否则打开详情页。 */
    private void openFromBookmark(Bookmarks.Item item) {
        ProgressStore.Item p = ProgressStore.get(this, item.albumId);
        if (p != null && p.chapterId != null && !p.chapterId.isEmpty()) {
            String title = p.title == null || p.title.isEmpty() ? item.title : p.title;
            String cover = p.cover == null || p.cover.isEmpty() ? item.cover : p.cover;
            startReader(item.albumId, p.chapterId, title, cover, p.page);
        } else {
            openBookmarkDetail(item);
        }
    }

    /** 打开书签对应的详情页（长按或无进度时）。 */
    private void openBookmarkDetail(Bookmarks.Item item) {
        openAlbum(new Album(item.albumId, item.title, item.cover, "", "",
                prefs.siteOrigin() + "/album/" + item.albumId));
    }

    private void refreshLibrary() {
        List<Bookmarks.Item> items = Bookmarks.list(this);
        libraryAdapter.setItems(items);
        libraryCount.setText(getString(R.string.library_count, items.size()));
        libraryContent.setVisibility(items.isEmpty() ? View.GONE : View.VISIBLE);
        libraryEmptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void confirmDelete(final Bookmarks.Item item) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.library_delete_title)
                .setMessage(item.title)
                .setPositiveButton(R.string.delete, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Bookmarks.remove(MainActivity.this, item.albumId);
                        refreshLibrary();
                        refreshContinue();
                        toast(R.string.toast_bookmark_removed);
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void setupSearch() {
        searchAdapter = new AlbumAdapter(this);
        searchGrid.setAdapter(searchAdapter);
        searchGrid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openAlbum(searchAdapter.getItem(position));
            }
        });
        searchInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearch();
                return true;
            }
            return false;
        });
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s.toString().trim().isEmpty()) {
                    showSearchHistory();
                }
            }
        });
        findViewById(R.id.search_go).setOnClickListener(v -> performSearch());
        searchClear.setOnClickListener(v -> {
            prefs.clearSearchHistory();
            refreshSearchHistory();
            toast(R.string.toast_history_cleared);
        });
        searchMore.setOnClickListener(v -> {
            if (!searchLoading && !lastQuery.isEmpty()) {
                loadSearch(lastQuery, searchPage + 1, true);
            }
        });
        findViewById(R.id.search_retry).setOnClickListener(v -> {
            if (!lastQuery.isEmpty()) {
                loadSearch(lastQuery, 1, false);
            } else {
                performSearch();
            }
        });
    }

    private void performSearch() {
        String query = searchInput.getText().toString().trim();
        if (query.isEmpty()) {
            searchInput.setError(getString(R.string.search_hint));
            showSearchHistory();
            return;
        }
        prefs.addSearchHistory(query);
        lastQuery = query;
        searchPage = 1;
        searchTotal = 0;
        searchHasMore = false;
        searchItems.clear();
        searchAdapter.setItems(searchItems);
        searchStatus.setText("");
        searchNoResults.setVisibility(View.GONE);
        searchMore.setVisibility(View.GONE);
        showSearchResults();
        hideKeyboard();
        loadSearch(query, 1, false);
    }

    private void loadSearch(final String query, final int page, final boolean append) {
        if (searchLoading) {
            return;
        }
        searchLoading = true;
        searchLoadingMore = append;
        searchLoadingView.setVisibility(View.VISIBLE);
        searchErrorView.setVisibility(View.GONE);
        searchNoResults.setVisibility(View.GONE);

        String url = prefs.siteOrigin() + "/search/photos?search_query=" + Uri.encode(query)
                + "&main_tag=0&page=" + page;
        loader.load(url, "js/extract_search.js", new SiteLoader.Callback() {
            @Override
            public void onSuccess(String json) {
                if (isFinishing()) {
                    return;
                }
                searchLoading = false;
                searchLoadingView.setVisibility(View.GONE);
                try {
                    JSONObject root = new JSONObject(json);
                    List<Album> list = parseAlbums(root.optJSONArray("items"));
                    int total = root.optInt("total", 0);
                    if (append) {
                        searchItems.addAll(list);
                        searchAdapter.addItems(list);
                    } else {
                        searchItems.clear();
                        searchItems.addAll(list);
                        searchAdapter.setItems(searchItems);
                    }
                    searchPage = page;
                    searchTotal = total;
                    if (total > 0) {
                        searchHasMore = searchItems.size() < total;
                    } else {
                        searchHasMore = list.size() >= 80;
                    }
                    searchStatus.setText(getString(R.string.search_status,
                            total > 0 ? total : searchItems.size()));
                    searchNoResults.setVisibility(searchItems.isEmpty()
                            ? View.VISIBLE : View.GONE);
                    searchMore.setVisibility(searchHasMore ? View.VISIBLE : View.GONE);
                    showSearchResults();
                    refreshSearchHistory();
                } catch (Exception e) {
                    if (append) {
                        toast(R.string.search_error);
                    } else {
                        showSearchError("搜索结果解析失败");
                    }
                }
            }

            @Override
            public void onError(String message) {
                if (isFinishing()) {
                    return;
                }
                searchLoading = false;
                searchLoadingView.setVisibility(View.GONE);
                if (append) {
                    toast(message);
                } else {
                    showSearchError(message);
                }
            }
        });
    }

    private void showSearchHistory() {
        searchHistoryWrap.setVisibility(View.VISIBLE);
        searchResultsWrap.setVisibility(View.GONE);
        searchLoadingView.setVisibility(View.GONE);
        searchErrorView.setVisibility(View.GONE);
        refreshSearchHistory();
    }

    private void showSearchResults() {
        searchHistoryWrap.setVisibility(View.GONE);
        searchResultsWrap.setVisibility(View.VISIBLE);
        searchErrorView.setVisibility(View.GONE);
    }

    private void showSearchError(String message) {
        searchErrorView.setVisibility(View.VISIBLE);
        searchErrorText.setText(message == null || message.isEmpty()
                ? getString(R.string.search_error) : message);
    }

    private void refreshSearchHistory() {
        List<String> history = prefs.searchHistory();
        searchHistoryList.removeAllViews();
        searchEmpty.setVisibility(history.isEmpty() ? View.VISIBLE : View.GONE);
        searchClear.setVisibility(history.isEmpty() ? View.GONE : View.VISIBLE);

        for (final String query : history) {
            TextView row = new TextView(this);
            row.setText(query);
            row.setTextColor(getColor(R.color.text));
            row.setTextSize(14);
            row.setPadding(dp(14), dp(12), dp(14), dp(12));
            row.setBackgroundResource(R.drawable.bg_card);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            row.setLayoutParams(lp);
            row.setClickable(true);
            row.setFocusable(true);
            row.setOnClickListener(v -> {
                searchInput.setText(query);
                searchInput.setSelection(query.length());
                performSearch();
            });
            searchHistoryList.addView(row);
        }
    }

    private void hideKeyboard() {
        searchInput.clearFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        }
    }

    private void buildSettings() {
        settingsContainer.removeAllViews();

        addSection(getString(R.string.settings_account));
        addActionRow(getString(R.string.settings_login),
                getString(R.string.settings_login_desc), v ->
                        startActivityForResult(new Intent(this, LoginActivity.class), REQ_LOGIN));
        addActionRow(getString(R.string.settings_logout),
                getString(R.string.settings_logout_desc), v -> logout());

        addSection(getString(R.string.settings_appearance));
        settingsAdblock = addSwitchRow(getString(R.string.settings_adblock),
                getString(R.string.settings_adblock_desc), prefs.isAdblockEnabled(),
                (buttonView, isChecked) -> {
                    if (suppressSettings) {
                        return;
                    }
                    prefs.setAdblockEnabled(isChecked);
                    recreateLoader();
                    toast(isChecked ? R.string.toast_adblock_on : R.string.toast_adblock_off);
                });
        settingsKeepOn = addSwitchRow(getString(R.string.settings_keep_on),
                getString(R.string.settings_keep_on_desc), prefs.isKeepScreenOn(),
                (buttonView, isChecked) -> {
                    if (!suppressSettings) {
                        prefs.setKeepScreenOn(isChecked);
                    }
                });
        settingsAutoReader = addSwitchRow(getString(R.string.settings_auto_reader),
                getString(R.string.settings_auto_reader_desc), prefs.isAutoReader(),
                (buttonView, isChecked) -> {
                    if (!suppressSettings) {
                        prefs.setAutoReader(isChecked);
                    }
                });

        addSection(getString(R.string.settings_data));
        addActionRow(getString(R.string.settings_clear_image_cache),
                getString(R.string.settings_clear_image_cache_desc), v -> {
                    ImageLoader.get().evictAll();
                    toast(R.string.toast_image_cache_cleared);
                });
        addActionRow(getString(R.string.settings_clear_history),
                getString(R.string.settings_clear_history_desc), v -> {
                    prefs.clearSearchHistory();
                    refreshSearchHistory();
                    toast(R.string.toast_history_cleared);
                });
        addActionRow(getString(R.string.settings_clear_progress),
                getString(R.string.settings_clear_progress_desc), v -> {
                    ProgressStore.clear(this);
                    refreshContinue();
                    refreshLibrary();
                    toast(R.string.toast_progress_cleared);
                });
        addActionRow(getString(R.string.settings_clear_cache),
                getString(R.string.settings_clear_cache_desc), v -> {
                    loader.clearCache();
                    toast(R.string.toast_cache_cleared);
                });

        addSection(getString(R.string.settings_about));
        addActionRow(getString(R.string.settings_about_app), null, v -> showAbout());
        addVersionRow();
        addDisclaimer();
    }

    private void addSection(String title) {
        TextView view = new TextView(this);
        view.setText(title);
        view.setTextColor(getColor(R.color.accent));
        view.setTextSize(12);
        view.setTypeface(null, Typeface.BOLD);
        view.setPadding(dp(4), dp(20), dp(4), dp(4));
        settingsContainer.addView(view);
    }

    private void addActionRow(String title, String desc, View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setClickable(true);
        row.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(getColor(R.color.text));
        titleView.setTextSize(14);
        row.addView(titleView);

        if (desc != null && !desc.isEmpty()) {
            TextView descView = new TextView(this);
            descView.setText(desc);
            descView.setTextColor(getColor(R.color.text_faint));
            descView.setTextSize(12);
            descView.setPadding(0, dp(4), 0, 0);
            row.addView(descView);
        }
        row.setOnClickListener(listener);
        settingsContainer.addView(row);
    }

    private Switch addSwitchRow(String title, String desc, boolean checked,
                                android.widget.CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card);
        row.setPadding(dp(14), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);

        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(getColor(R.color.text));
        titleView.setTextSize(14);
        texts.addView(titleView);

        TextView descView = new TextView(this);
        descView.setText(desc);
        descView.setTextColor(getColor(R.color.text_faint));
        descView.setTextSize(12);
        descView.setPadding(0, dp(4), dp(8), 0);
        texts.addView(descView);

        Switch toggle = new Switch(this);
        toggle.setChecked(checked);
        toggle.setOnCheckedChangeListener(listener);

        row.addView(texts);
        row.addView(toggle);
        settingsContainer.addView(row);
        return toggle;
    }

    private void addVersionRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.bg_card);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        row.setLayoutParams(lp);

        TextView title = new TextView(this);
        title.setText(R.string.settings_version);
        title.setTextColor(getColor(R.color.text));
        title.setTextSize(14);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(title);

        TextView value = new TextView(this);
        value.setText(R.string.settings_version_value);
        value.setTextColor(getColor(R.color.text_dim));
        value.setTextSize(13);
        row.addView(value);

        settingsContainer.addView(row);
    }

    private void addDisclaimer() {
        TextView view = new TextView(this);
        view.setText(R.string.settings_disclaimer);
        view.setTextColor(getColor(R.color.text_faint));
        view.setTextSize(11);
        view.setLineSpacing(dp(3), 1f);
        view.setPadding(dp(4), dp(16), dp(4), dp(8));
        settingsContainer.addView(view);
    }

    private void syncSettings() {
        suppressSettings = true;
        if (settingsAdblock != null) {
            settingsAdblock.setChecked(prefs.isAdblockEnabled());
        }
        if (settingsKeepOn != null) {
            settingsKeepOn.setChecked(prefs.isKeepScreenOn());
        }
        if (settingsAutoReader != null) {
            settingsAutoReader.setChecked(prefs.isAutoReader());
        }
        suppressSettings = false;
    }

    private void recreateLoader() {
        homeLoading = false;
        searchLoading = false;
        loader.destroy();
        loader = new SiteLoader(this, prefs.isAdblockEnabled());
        if (currentTab == TAB_HOME && homeItems.isEmpty()) {
            loadHome();
        }
    }

    private void logout() {
        try {
            CookieManager.getInstance().removeAllCookies(null);
            CookieManager.getInstance().flush();
        } catch (Exception ignored) {
        }
        prefs.clearSiteOrigin();
        // 重建加载器，让站点引导 Cookie 重新写入，避免退出登录后一直停在年龄门。
        homeLoading = false;
        searchLoading = false;
        loader.destroy();
        loader = new SiteLoader(this, prefs.isAdblockEnabled());
        homeLoaded = false;
        if (currentTab == TAB_HOME) {
            loadHome();
        }
        toast(R.string.toast_logged_out);
    }

    private void showMenu() {
        String[] items = new String[]{
                getString(R.string.menu_refresh_home),
                getString(R.string.menu_login),
                getString(R.string.settings_clear_image_cache),
                getString(R.string.menu_about)
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.menu_title)
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        loadHome();
                    } else if (which == 1) {
                        startActivityForResult(new Intent(this, LoginActivity.class), REQ_LOGIN);
                    } else if (which == 2) {
                        ImageLoader.get().evictAll();
                        toast(R.string.toast_image_cache_cleared);
                    } else {
                        showAbout();
                    }
                })
                .show();
    }

    private void showAbout() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.about_title)
                .setMessage(getString(R.string.about_message, AdBlocker.blockedCount()))
                .setPositiveButton(R.string.about_ok, null)
                .show();
    }

    private void showAgeGate() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.age_title)
                .setMessage(R.string.age_message)
                .setCancelable(false)
                .setPositiveButton(R.string.age_confirm, (dialog, which) -> {
                    prefs.setAgeVerified(true);
                    loadHome();
                })
                .setNegativeButton(R.string.age_exit, (dialog, which) -> finish())
                .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_LOGIN && resultCode == RESULT_OK) {
            homeLoaded = false;
            if (currentTab == TAB_HOME) {
                loadHome();
            }
            toast(R.string.toast_login_success);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshContinue();
        refreshLibrary();
        if (prefs.isAgeVerified() && !homeLoaded && !homeLoading) {
            loadHome();
        }
    }

    @Override
    protected void onPause() {
        SiteLoader.flushCookies();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (currentTab != TAB_HOME) {
            selectTab(TAB_HOME);
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (now - lastBackPress < 2000) {
            super.onBackPressed();
        } else {
            lastBackPress = now;
            toast(R.string.toast_back_again);
        }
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

    private void toast(String message) {
        if (message == null || message.isEmpty()) {
            message = getString(R.string.toast_load_error);
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
