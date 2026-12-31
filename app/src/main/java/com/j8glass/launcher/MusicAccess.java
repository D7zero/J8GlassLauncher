package com.j8glass.launcher;

import android.app.*;
import android.content.*;
import android.media.session.*;
import android.net.Uri;
import android.service.notification.NotificationListenerService;
import java.io.InputStream;

/** Gives access to what is playing, and acts when the screen turns off. No notifications are read. */
public class MusicAccess extends NotificationListenerService {
    private final BroadcastReceiver off = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            SharedPreferences p = getSharedPreferences("home", 0);
            if (p.getBoolean("rotate", false)) nextWallpaper(c);
            if (p.getBoolean("lockcard", false) && playing()) showCard();
        }
    };
    @Override public void onCreate() { super.onCreate(); registerReceiver(off, new IntentFilter(Intent.ACTION_SCREEN_OFF)); }
    @Override public void onDestroy() { unregisterReceiver(off); super.onDestroy(); }

    private boolean playing() {
        try {
            for (MediaController c : getSystemService(MediaSessionManager.class).getActiveSessions(new ComponentName(this, MusicAccess.class)))
                if (c.getPlaybackState() != null && c.getPlaybackState().getState() == PlaybackState.STATE_PLAYING) return true;
        } catch (SecurityException ignored) { }
        return false;
    }
    /** A full-screen notification is Android's permitted way to put a screen over the lock screen. */
    private void showCard() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel("lock", "Lock screen player", NotificationManager.IMPORTANCE_HIGH);
        channel.setSound(null, null);
        nm.createNotificationChannel(channel);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, LockActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT);
        nm.notify(7, new Notification.Builder(this, "lock").setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Music player").setFullScreenIntent(open, true).setTimeoutAfter(3000).build());
    }
    /** Sets the next chosen photo on both screens, so home and lock always match. */
    static void nextWallpaper(Context c) {
        SharedPreferences p = c.getSharedPreferences("home", 0);
        String[] photos = p.getString("photos", "").trim().split("\n");
        if (photos[0].isEmpty()) return;
        int i = (p.getInt("photo", -1) + 1) % photos.length;
        p.edit().putInt("photo", i).apply();
        new Thread(() -> {
            try (InputStream in = c.getContentResolver().openInputStream(Uri.parse(photos[i]))) {
                WallpaperManager.getInstance(c).setStream(in, null, true, WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK);
            } catch (Exception ignored) { }
        }).start();
    }
}
