package com.jmcomic.viewer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 首页 / 搜索结果的漫画网格适配器。 */
public final class AlbumAdapter extends BaseAdapter {

    private final Context context;
    private final LayoutInflater inflater;
    private final List<Album> items = new ArrayList<>();

    public AlbumAdapter(Context context) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
    }

    public void setItems(List<Album> data) {
        items.clear();
        if (data != null) {
            items.addAll(data);
        }
        notifyDataSetChanged();
    }

    public void addItems(List<Album> data) {
        if (data != null) {
            items.addAll(data);
        }
        notifyDataSetChanged();
    }

    public List<Album> getItems() {
        return items;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Album getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView;
        if (view == null) {
            view = inflater.inflate(R.layout.item_album, parent, false);
            view.setClipToOutline(true);
        }

        Album album = getItem(position);
        ImageView cover = view.findViewById(R.id.album_cover);
        TextView initial = view.findViewById(R.id.album_initial);
        TextView title = view.findViewById(R.id.album_title);
        TextView meta = view.findViewById(R.id.album_meta);
        TextView badge = view.findViewById(R.id.album_badge);
        View coverBox = view.findViewById(R.id.album_cover_box);

        int width = 0;
        if (parent instanceof GridView) {
            width = ((GridView) parent).getColumnWidth();
        }
        if (width <= 0) {
            width = parent.getWidth() / 2;
        }
        if (width <= 0) {
            width = (int) (160 * context.getResources().getDisplayMetrics().density);
        }
        int height = (int) (width * 4f / 3f);

        ViewGroup.LayoutParams boxParams = coverBox.getLayoutParams();
        if (boxParams.height != height) {
            boxParams.height = height;
            coverBox.setLayoutParams(boxParams);
        }

        title.setText(album.title);
        String metaText = album.category;
        if (!album.likes.isEmpty()) {
            metaText = metaText.isEmpty() ? album.likes : metaText + " · " + album.likes;
        }
        if (metaText.isEmpty()) {
            metaText = "漫画";
        }
        meta.setText(metaText);

        if (album.category.isEmpty()) {
            badge.setVisibility(View.GONE);
        } else {
            badge.setVisibility(View.VISIBLE);
            badge.setText(album.category);
        }

        if (album.cover.isEmpty()) {
            cover.setTag(R.id.tag_image_url, null);
            cover.setImageDrawable(null);
            cover.setBackgroundResource(R.drawable.bg_cover_placeholder);
            initial.setVisibility(View.VISIBLE);
            initial.setText(firstChar(album.title));
        } else {
            initial.setVisibility(View.GONE);
            ImageLoader.get().load(album.cover, cover, width, height);
        }
        return view;
    }

    private String firstChar(String text) {
        if (text == null || text.trim().isEmpty()) {
            return "?";
        }
        String value = text.trim();
        return value.substring(0, value.offsetByCodePoints(0, 1));
    }
}
