package com.ayush.tvremote;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Loads pictures in the background and keeps recent ones, so that scrolling stays smooth. */
class Images {
    private static final ExecutorService work = Executors.newFixedThreadPool(3);
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) { return b.getByteCount(); }
    };

    static void show(final ImageView view, final String url) {
        view.setTag(url);
        Bitmap kept = url == null || url.length() == 0 ? null : cache.get(url);
        view.setImageBitmap(kept);
        if (kept != null || url == null || !url.startsWith("http")) return;
        work.execute(new Runnable() {
            public void run() {
                // The row may have been reused while this waited.
                if (!url.equals(view.getTag())) return;
                try {
                    byte[] data = PageVideo.download(url, null, 3000000);
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    o.inSampleSize = 1;
                    while (o.outWidth / o.inSampleSize > 640) o.inSampleSize *= 2;
                    o.inJustDecodeBounds = false;
                    final Bitmap b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                    if (b == null) return;
                    cache.put(url, b);
                    ui.post(new Runnable() {
                        public void run() { if (url.equals(view.getTag())) view.setImageBitmap(b); }
                    });
                } catch (Exception ignored) {}
            }
        });
    }
}
