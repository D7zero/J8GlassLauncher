package com.j8glass.launcher;

import android.animation.ValueAnimator;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.*;
import android.provider.Settings;
import android.view.*;
import android.view.animation.LinearInterpolator;
import android.widget.*;

/** Now-playing card: square album art, colours taken from the art, looping glow. */
class MusicCard extends LinearLayout {
    final GradientDrawable home = gradient(), page = gradient();
    private final GradientDrawable card = gradient();
    private final ImageView art;
    private final TextView title;
    private final ValueAnimator loop = ValueAnimator.ofFloat(0, (float) (2 * Math.PI));
    private final Runnable poll = this::refresh;
    private MediaController player;
    private int colour = 0xFF5A6788;
    private boolean playing;
    private String shown = "";

    MusicCard(Context c) {
        super(c);
        float dp = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        card.setCornerRadius(30 * dp);
        setBackground(card);
        setPadding((int) (14 * dp), (int) (14 * dp), (int) (14 * dp), (int) (8 * dp));
        art = new ImageView(c) {
            @Override protected void onMeasure(int w, int h) {
                int side = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
                setMeasuredDimension(side, side);
            }
        };
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable corners = new GradientDrawable();
        corners.setColor(0x33000000);
        corners.setCornerRadius(20 * dp);
        art.setBackground(corners);
        art.setClipToOutline(true);
        art.setOnClickListener(v -> openPlayer());
        addView(art, new LayoutParams(-1, 0, 1));
        title = new TextView(c);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setOnClickListener(v -> openPlayer());
        addView(title);
        LinearLayout row = new LinearLayout(c);
        String[] icons = {"⏮", "⏯", "⏭"};
        for (int i = 0; i < 3; i++) {
            final int n = i;
            TextView b = new TextView(c);
            b.setText(icons[i]);
            b.setTextSize(28);
            b.setTextColor(Color.WHITE);
            b.setGravity(Gravity.CENTER);
            b.setOnClickListener(v -> {
                if (player == null) return;
                MediaController.TransportControls t = player.getTransportControls();
                if (n == 0) t.skipToPrevious(); else if (n == 2) t.skipToNext(); else if (playing) t.pause(); else t.play();
                postDelayed(poll, 300);
            });
            row.addView(b, new LayoutParams((int) (80 * dp), (int) (48 * dp)));
        }
        addView(row, -2, -2);
        loop.setDuration(7000);
        loop.setRepeatCount(ValueAnimator.INFINITE);
        loop.setInterpolator(new LinearInterpolator());
        loop.addUpdateListener(a -> paint((float) a.getAnimatedValue()));
        paint(0);
    }

    private static GradientDrawable gradient() { return new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0, 0}); }
    private static int alpha(int c, int a) { return (c & 0xFFFFFF) | (a << 24); }

    private void paint(float t) {
        float[] hsv = new float[3];
        Color.colorToHSV(colour, hsv);
        hsv[0] = (hsv[0] + 45) % 360;
        int second = Color.HSVToColor(hsv), a = (int) (140 + 80 * Math.sin(t));
        card.setColors(new int[]{alpha(colour, a), alpha(second, 280 - a)});
        page.setColors(new int[]{alpha(colour, 280 - a), 0xE6000000, alpha(second, a)});
        home.setColors(playing ? new int[]{alpha(colour, a / 2), 0, alpha(second, (280 - a) / 2)} : new int[]{0, 0, 0});
    }

    private void openPlayer() {
        Intent i = player == null ? null : getContext().getPackageManager().getLaunchIntentForPackage(player.getPackageName());
        if (i == null) i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        getContext().startActivity(i);
    }

    private void refresh() {
        removeCallbacks(poll);
        player = null;
        playing = false;
        try {
            MediaSessionManager m = (MediaSessionManager) getContext().getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController c : m.getActiveSessions(new ComponentName(getContext(), MusicAccess.class))) {
                PlaybackState state = c.getPlaybackState();
                boolean on = state != null && state.getState() == PlaybackState.STATE_PLAYING;
                if (player == null || on) { player = c; playing = on; }
                if (on) break;
            }
            MediaMetadata d = player == null ? null : player.getMetadata();
            String text = d == null ? "Nothing playing"
                    : d.getString(MediaMetadata.METADATA_KEY_TITLE) + "\n" + d.getString(MediaMetadata.METADATA_KEY_ARTIST);
            if (!text.equals(shown) || art.getDrawable() == null) {
                shown = text;
                title.setText(text);
                Bitmap b = d == null ? null : d.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (b == null && d != null) b = d.getBitmap(MediaMetadata.METADATA_KEY_ART);
                art.setImageBitmap(b);
                colour = b == null ? 0xFF5A6788 : Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0);
                ((MainActivity) getContext()).musicColour(b == null ? 0 : colour);
                paint(0);
            }
        } catch (SecurityException e) {
            shown = "";
            title.setText("Tap to allow notification access");
        }
        if (playing && !loop.isStarted()) loop.start();
        else if (!playing) { loop.cancel(); paint(0); }
        postDelayed(poll, 1500);
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) refresh();
        else { removeCallbacks(poll); loop.cancel(); }
    }
}
