package com.j8glass.launcher.core;

import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Wallpaper-derived glass assets. Blur is generated off-thread only after wallpaper changes. */
public final class GlassSurfaceRenderer {
    public interface Listener { void onBlurReady(Bitmap bitmap); }

    private final Context context;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Bitmap cachedBlur;
    private volatile boolean generating;
    private Listener listener;

    private final BroadcastReceiver wallpaperReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { invalidateAndGenerate(); }
    };

    public GlassSurfaceRenderer(Context c) {
        context = c.getApplicationContext();
        try {
            context.registerReceiver(wallpaperReceiver,
                    new IntentFilter(Intent.ACTION_WALLPAPER_CHANGED));
        } catch (RuntimeException ignored) { }
        invalidateAndGenerate();
    }

    public void setListener(Listener l) { listener = l; }
    public Bitmap getCachedBlur() { return cachedBlur; }

    public GradientDrawable createGlassSurface(int tint, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor((tint & 0x00FFFFFF) | 0xB0000000);
        d.setCornerRadius(radiusDp * context.getResources().getDisplayMetrics().density);
        d.setStroke(Math.max(1, Math.round(context.getResources().getDisplayMetrics().density)),
                0x45FFFFFF);
        return d;
    }

    public void invalidateAndGenerate() {
        if (generating) return;
        generating = true;
        worker.execute(() -> {
            Bitmap result = null;
            try {
                Drawable wallpaper = WallpaperManager.getInstance(context).getDrawable();
                int w = 180, h = 360;
                Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(small);
                wallpaper.setBounds(0, 0, w, h);
                wallpaper.draw(canvas);
                result = boxBlur(small, 5);
                small.recycle();
            } catch (RuntimeException ignored) { }
            cachedBlur = result;
            generating = false;
            final Bitmap ready = result;
            main.post(() -> { if (listener != null) listener.onBlurReady(ready); });
        });
    }

    private static Bitmap boxBlur(Bitmap source, int radius) {
        int w = source.getWidth(), h = source.getHeight();
        int[] src = new int[w * h], dst = new int[w * h];
        source.getPixels(src, 0, w, 0, 0, w, h);
        int[] tmp = new int[w * h];
        // Horizontal then vertical box blur; the bitmap is deliberately tiny.
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                long a = 0, r = 0, g = 0, b = 0; int n = 0;
                for (int k = Math.max(0, x-radius); k <= Math.min(w-1, x+radius); k++) {
                    int c = src[y*w+k]; a += c >>> 24; r += (c>>16)&255; g += (c>>8)&255; b += c&255; n++;
                }
                tmp[y*w+x] = ((int)(a/n)<<24)|((int)(r/n)<<16)|((int)(g/n)<<8)|(int)(b/n);
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                long a = 0, r = 0, g = 0, b = 0; int n = 0;
                for (int k = Math.max(0, y-radius); k <= Math.min(h-1, y+radius); k++) {
                    int c = tmp[k*w+x]; a += c >>> 24; r += (c>>16)&255; g += (c>>8)&255; b += c&255; n++;
                }
                dst[y*w+x] = ((int)(a/n)<<24)|((int)(r/n)<<16)|((int)(g/n)<<8)|(int)(b/n);
            }
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(dst, 0, w, 0, 0, w, h);
        return out;
    }

    public void close() {
        try { context.unregisterReceiver(wallpaperReceiver); } catch (RuntimeException ignored) { }
        worker.shutdownNow();
        Bitmap b = cachedBlur;
        cachedBlur = null;
        if (b != null && !b.isRecycled()) b.recycle();
    }
}
