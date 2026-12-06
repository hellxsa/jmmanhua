package com.jmcomic.viewer;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 轻量图片加载器：直接请求 CDN 图片，带内存缓存与按屏幕宽度采样。 */
public final class ImageLoader {

    private static final String UA =
            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36";

    private static volatile ImageLoader instance;

    /** 站点线路可能被固定到某个镜像域名，Referer 需要跟随，否则 CDN 可能拒绝。 */
    private static volatile String referer = Prefs.DEFAULT_ORIGIN + "/";

    private final LruCache<String, Bitmap> cache;
    private final ExecutorService executor;
    private final Handler main;

    private ImageLoader() {
        int maxKb = (int) (Runtime.getRuntime().maxMemory() / 1024);
        int cacheKb = Math.max(16 * 1024, maxKb / 6);
        cache = new LruCache<String, Bitmap>(cacheKb) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value == null ? 0 : value.getByteCount() / 1024;
            }
        };
        executor = Executors.newFixedThreadPool(3);
        main = new Handler(Looper.getMainLooper());
    }

    public static ImageLoader get() {
        if (instance == null) {
            synchronized (ImageLoader.class) {
                if (instance == null) {
                    instance = new ImageLoader();
                }
            }
        }
        return instance;
    }

    /** 设置图片请求使用的 Referer（站点 origin）。 */
    public static void setReferer(String origin) {
        if (origin == null || origin.isEmpty()) {
            return;
        }
        referer = origin.endsWith("/") ? origin : origin + "/";
    }

    /** 图片解码完成回调（主线程），用于按真实宽高修正排版。 */
    public interface SizeListener {
        void onLoaded(int width, int height);
    }

    public void load(final String url, final ImageView view, final int reqWidth, final int reqHeight) {
        load(url, view, reqWidth, reqHeight, 0);
    }

    public void load(final String url, final ImageView view, final int reqWidth, final int reqHeight,
                     final int segments) {
        load(url, view, reqWidth, reqHeight, segments, null);
    }

    public void load(final String url, final ImageView view, final int reqWidth, final int reqHeight,
                     final int segments, final SizeListener listener) {
        if (view == null) {
            return;
        }
        if (url == null || url.isEmpty()) {
            view.setTag(R.id.tag_image_url, null);
            view.setImageDrawable(null);
            return;
        }
        final String key = segments > 1 ? url + "#" + segments : url;
        Bitmap cached = cache.get(key);
        if (cached != null && !cached.isRecycled()) {
            view.setTag(R.id.tag_image_url, url);
            view.setImageBitmap(cached);
            if (listener != null) {
                listener.onLoaded(cached.getWidth(), cached.getHeight());
            }
            return;
        }
        view.setTag(R.id.tag_image_url, url);
        view.setImageDrawable(null);
        view.setBackgroundColor(Color.rgb(26, 26, 29));
        executor.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = decode(url, reqWidth, reqHeight, segments);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        Object tag = view.getTag(R.id.tag_image_url);
                        if (!url.equals(tag)) {
                            return;
                        }
                        if (bitmap != null && !bitmap.isRecycled()) {
                            cache.put(key, bitmap);
                            view.setImageBitmap(bitmap);
                            if (listener != null) {
                                listener.onLoaded(bitmap.getWidth(), bitmap.getHeight());
                            }
                        } else {
                            view.setTag(R.id.tag_image_url, null);
                        }
                    }
                });
            }
        });
    }

    public void clear(ImageView view) {
        if (view == null) {
            return;
        }
        view.setTag(R.id.tag_image_url, null);
        view.setImageDrawable(null);
    }

    public void evictAll() {
        cache.evictAll();
    }

    private Bitmap decode(String url, int reqWidth, int reqHeight, int segments) {
        HttpURLConnection connection = null;
        InputStream stream = null;
        try {
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", UA);
            connection.setRequestProperty("Referer", referer);
            connection.setRequestProperty("Accept", "image/webp,image/*,*/*;q=0.8");
            connection.connect();

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            stream = connection.getInputStream();
            BitmapFactory.decodeStream(stream, null, bounds);
            close(stream);
            stream = null;
            connection.disconnect();
            connection = null;

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }

            int targetW = reqWidth > 0 ? reqWidth : 720;
            int targetH = reqHeight > 0 ? reqHeight : 1080;
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= targetW
                    && bounds.outHeight / (sample * 2) >= targetH) {
                sample *= 2;
            }

            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            options.inDither = false;

            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", UA);
            connection.setRequestProperty("Referer", referer);
            connection.setRequestProperty("Accept", "image/webp,image/*,*/*;q=0.8");
            connection.connect();
            stream = connection.getInputStream();
            Bitmap bitmap = BitmapFactory.decodeStream(stream, null, options);
            if (bitmap != null && segments > 1) {
                bitmap = Scramble.unscramble(bitmap, segments);
            }
            return bitmap;
        } catch (Throwable ignored) {
            return null;
        } finally {
            close(stream);
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void close(InputStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (Exception ignored) {
            }
        }
    }
}

