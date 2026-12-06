package com.jmcomic.viewer;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 书架列表适配器：封面 + 阅读进度。 */
public final class LibraryAdapter extends BaseAdapter {

    public interface Listener {
        void onDelete(Bookmarks.Item item);

        /** 点击书签：继续上次阅读。 */
        void onOpen(Bookmarks.Item item);

        /** 长按书签：打开详情页查看章节目录。 */
        void onOpenDetail(Bookmarks.Item item);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final Listener listener;
    private final List<Bookmarks.Item> items = new ArrayList<>();

    public LibraryAdapter(Context context, Listener listener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.listener = listener;
    }

    public void setItems(List<Bookmarks.Item> data) {
        items.clear();
        if (data != null) {
            items.addAll(data);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public Bookmarks.Item getItem(int position) {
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
            view = inflater.inflate(R.layout.item_bookmark, parent, false);
        }

        final Bookmarks.Item item = getItem(position);
        ImageView cover = view.findViewById(R.id.bm_cover);
        TextView initial = view.findViewById(R.id.bm_initial);
        TextView title = view.findViewById(R.id.bm_title);
        TextView sub = view.findViewById(R.id.bm_sub);
        ProgressBar progress = view.findViewById(R.id.bm_progress);
        ImageButton delete = view.findViewById(R.id.bm_delete);

        title.setText(item.title);

        ProgressStore.Item p = ProgressStore.get(context, item.albumId);
        if (p != null && p.total > 0) {
            sub.setText(context.getString(R.string.album_progress, p.page + 1, p.total));
            progress.setVisibility(View.VISIBLE);
            progress.setMax(p.total);
            progress.setProgress(Math.min(p.total, p.page + 1));
        } else {
            sub.setText(R.string.album_unread);
            progress.setVisibility(View.GONE);
        }

        if (item.cover.isEmpty()) {
            cover.setTag(R.id.tag_image_url, null);
            cover.setImageDrawable(null);
            cover.setBackgroundResource(R.drawable.bg_cover_placeholder);
            initial.setVisibility(View.VISIBLE);
            initial.setText(firstChar(item.title));
        } else {
            initial.setVisibility(View.GONE);
            int width = (int) (64 * context.getResources().getDisplayMetrics().density);
            int height = (int) (88 * context.getResources().getDisplayMetrics().density);
            ImageLoader.get().load(item.cover, cover, width, height);
        }

        delete.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) {
                    listener.onDelete(item);
                }
            }
        });
        // 直接挂在整行上，避免 ListView 里子控件（删除按钮）导致 item 点击不触发。
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) {
                    listener.onOpen(item);
                }
            }
        });
        view.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (listener != null) {
                    listener.onOpenDetail(item);
                }
                return true;
            }
        });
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
