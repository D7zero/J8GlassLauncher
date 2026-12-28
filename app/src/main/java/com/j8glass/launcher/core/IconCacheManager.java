package com.j8glass.launcher.core;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Bounded icon cache. Decode/render work is performed away from the UI thread. */
public final class IconCacheManager {
    private final Context context;
    private final LauncherApps launcherApps;
    private final LruCache<String, Bitmap> memory;
    private final ExecutorService worker = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final File diskDir;

    public IconCacheManager(Context c) {
        context = c.getApplicationContext();
        launcherApps = (LauncherApps) context.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        memory = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
            @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
        };
        diskDir = new File(context.getCacheDir(), "launcher-icons-v1");
        //noinspection ResultOfMethodCallIgnored
        diskDir.mkdirs();
    }

    public void load(final ComponentName component, final UserHandle user,
                     final ImageView target, final int sizePx) {
        final String key = component.flattenToString() + "@" + user.hashCode() + ":" + sizePx;
        target.setTag(key);
        Bitmap cached = memory.get(key);
        if (cached != null && !cached.isRecycled()) { target.setImageBitmap(cached); return; }
        target.setImageDrawable(null);
        worker.execute(() -> {
            Bitmap bitmap = readDisk(key);
            if (bitmap == null) {
                bitmap = render(component, user, sizePx);
                if (bitmap != null) writeDisk(key, bitmap);
            }
            if (bitmap != null) memory.put(key, bitmap);
            final Bitmap result = bitmap;
            main.post(() -> {
                Object tag = target.getTag();
                if (result != null && key.equals(tag)) target.setImageBitmap(result);
            });
        });
    }

    private Bitmap render(ComponentName component, UserHandle user, int size) {
        if (launcherApps == null) return null;
        try {
            LauncherActivityInfo info = launcherApps.resolveActivity(
                    new android.content.Intent(android.content.Intent.ACTION_MAIN)
                            .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
                            .setComponent(component), user);
            if (info == null) return null;
            Drawable d = info.getBadgedIcon(context.getResources().getConfiguration().densityDpi);
            if (d == null) return null;
            Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(b);
            d.setBounds(0, 0, size, size);
            d.draw(canvas);
            return b;
        } catch (RuntimeException e) { return null; }
    }

    private Bitmap readDisk(String key) {
        File f = fileFor(key);
        if (!f.isFile()) return null;
        try { return android.graphics.BitmapFactory.decodeFile(f.getAbsolutePath()); }
        catch (RuntimeException e) { return null; }
    }
    private void writeDisk(String key, Bitmap b) {
        File f = fileFor(key), tmp = new File(f.getAbsolutePath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.flush();
            if (!tmp.renameTo(f)) { // replace safely on filesystems where rename won't overwrite
                //noinspection ResultOfMethodCallIgnored
                f.delete();
                //noinspection ResultOfMethodCallIgnored
                tmp.renameTo(f);
            }
            trimDiskCache();
        } catch (Exception ignored) { /* cache is disposable */ }
    }
    private void trimDiskCache() {
        File[] files = diskDir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) if (f.isFile()) total += f.length();
        if (total <= 48L * 1024L * 1024L) return;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : files) {
            if (total <= 36L * 1024L * 1024L) break;
            long length = f.length();
            //noinspection ResultOfMethodCallIgnored
            if (f.delete()) total -= length;
        }
    }
    private File fileFor(String key) {
        return new File(diskDir, Integer.toHexString(key.hashCode()) + ".png");
    }
    public void clearMemory() { memory.evictAll(); }
    public void shutdown() { worker.shutdownNow(); }
}
