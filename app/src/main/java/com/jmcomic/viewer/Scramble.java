package com.jmcomic.viewer;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

import java.security.MessageDigest;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 禁漫图片“打乱”还原。
 *
 * 站点会把部分章节的图片按水平条带切成若干段并倒序存放，网页端用 JS 还原。
 * 分段数由章节页的 scramble_id、图片所属的章节 ID 和文件名共同决定：
 *   aid &lt; scramble_id        → 未打乱
 *   aid &lt; 268850            → 10 段
 *   否则                      → md5(aid + 文件名) 末位取模，得到 2..20（偶数）段
 * 还原方式为把原图从下往上按段重新拼回。
 */
final class Scramble {

    private static final Pattern PHOTO_ID = Pattern.compile("/photos?/(\\d+)/");
    private static final long SPLIT_10 = 268850L;
    private static final long SPLIT_8 = 421926L;

    private Scramble() {
    }

    /** 返回该图片需要的分段数；0 表示无需还原。 */
    static int segments(String scrambleId, String url) {
        long sid = parseLong(scrambleId);
        if (sid <= 0 || url == null) {
            return 0;
        }
        Matcher matcher = PHOTO_ID.matcher(url);
        if (!matcher.find()) {
            return 0;
        }
        long aid = parseLong(matcher.group(1));
        if (aid <= 0 || aid < sid) {
            return 0;
        }
        if (aid < SPLIT_10) {
            return 10;
        }
        int mod = aid < SPLIT_8 ? 10 : 8;
        String name = url.substring(url.lastIndexOf('/') + 1);
        int query = name.indexOf('?');
        if (query >= 0) {
            name = name.substring(0, query);
        }
        // 站点算法只取文件名主体，不含扩展名。
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            name = name.substring(0, dot);
        }
        String digest = md5(Long.toString(aid) + name);
        if (digest.isEmpty()) {
            return 0;
        }
        int last = digest.charAt(digest.length() - 1);
        return (last % mod) * 2 + 2;
    }

    /** 把被打乱的条带按“自下而上”的顺序拼回；segments <= 1 时原样返回。 */
    static Bitmap unscramble(Bitmap source, int segments) {
        if (source == null) {
            return null;
        }
        int width = source.getWidth();
        int height = source.getHeight();
        if (segments <= 1 || height < segments * 2) {
            return source;
        }
        Bitmap out;
        try {
            out = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
        } catch (OutOfMemoryError e) {
            return source;
        }
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        int over = height % segments;
        for (int i = 0; i < segments; i++) {
            int move = height / segments;
            int srcTop = height - (move * (i + 1)) - over;
            int dstTop = move * i;
            if (i == 0) {
                move += over;
            } else {
                dstTop += over;
            }
            if (srcTop < 0) {
                srcTop = 0;
            }
            if (dstTop < 0) {
                dstTop = 0;
            }
            if (srcTop + move > height) {
                move = height - srcTop;
            }
            if (dstTop + move > height) {
                move = height - dstTop;
            }
            if (move <= 0) {
                continue;
            }
            canvas.drawBitmap(source,
                    new Rect(0, srcTop, width, srcTop + move),
                    new Rect(0, dstTop, width, dstTop + move), paint);
        }
        if (out != source) {
            source.recycle();
        }
        return out;
    }

    private static long parseLong(String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String md5(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(text.getBytes("UTF-8"));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                builder.append(String.format(Locale.ROOT, "%02x", b & 0xFF));
            }
            return builder.toString();
        } catch (Exception e) {
            return "";
        }
    }
}
