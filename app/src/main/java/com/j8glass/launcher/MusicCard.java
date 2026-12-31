package com.j8glass.launcher;

import android.animation.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.*;
import android.net.Uri;
import android.provider.Settings;
import android.view.*;
import android.view.animation.LinearInterpolator;
import android.widget.*;

/** Now-playing card with 12 looks. Used on the home screen and the lock screen. */
class MusicCard extends LinearLayout {
    static final String[] STYLES = {"Apple glass", "Musicolet blur", "Pixel", "ColorOS vinyl", "Aurora", "Neon", "AMOLED", "Frost", "Immersive", "Polaroid", "Mi dark", "Retro vinyl"};
    // background, art (1 = spinning disc), button shape, corner radius
    private static final int[][] LOOK = {{0,0,1,32},{1,0,0,28},{2,0,2,40},{0,1,1,32},{6,0,0,36},{3,0,3,24},{3,0,0,8},{4,0,1,30},{5,0,0,28},{4,0,0,4},{1,1,2,30},{3,1,3,30}};
    Drawable home = new ColorDrawable(0);
    final GradientDrawable page = new GradientDrawable();
    MediaController player;
    String song = "";
    Bitmap cover;
    Runnable changed;
    private final float dp;
    private final ImageView art;
    private final TextView title;
    private final ImageView[] buttons = new ImageView[3];
    private final ObjectAnimator spin;
    private final ValueAnimator loop = ValueAnimator.ofFloat(0, 360);
    private final GradientDrawable moving = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0, 0});
    private final Runnable poll = this::refresh;
    private int colour = 0xFF5A6788, sign;
    private boolean playing;
    private String uri = "";
    private Bitmap fromUri;

    MusicCard(Context c) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(px(14), px(14), px(14), px(8));
        art = new ImageView(c) {
            @Override protected void onMeasure(int w, int h) {
                int side = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
                setMeasuredDimension(side, side);
            }
        };
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setOnClickListener(v -> openPlayer());
        addView(art, new LayoutParams(-1, 0, 1));
        title = new TextView(c);
        title.setGravity(Gravity.CENTER);
        title.setMaxLines(2);
        title.setPadding(0, px(6), 0, px(4));
        title.setOnClickListener(v -> openPlayer());
        addView(title);
        LinearLayout row = new LinearLayout(c);
        for (int i = 0; i < 3; i++) {
            int n = i;
            ImageView b = buttons[i] = new ImageView(c);
            b.setPadding(px(12), px(10), px(12), px(10));
            b.setOnClickListener(v -> {
                if (player == null) return;
                MediaController.TransportControls t = player.getTransportControls();
                if (n == 0) t.skipToPrevious(); else if (n == 2) t.skipToNext(); else if (playing) t.pause(); else t.play();
                postDelayed(poll, 250);
            });
            LayoutParams lp = new LayoutParams(px(52), px(48));
            lp.setMargins(px(8), 0, px(8), 0);
            row.addView(b, lp);
        }
        addView(row, -2, -2);
        spin = ObjectAnimator.ofFloat(art, "rotation", 0, 360);
        spin.setDuration(9000);
        spin.setRepeatCount(ValueAnimator.INFINITE);
        spin.setInterpolator(new LinearInterpolator());
        loop.setDuration(8000);
        loop.setRepeatCount(ValueAnimator.INFINITE);
        loop.addUpdateListener(a -> aurora((float) a.getAnimatedValue()));
        restyle();
    }

    private int px(float v) { return (int) (v * dp); }
    private int style() { return Math.min(STYLES.length - 1, getContext().getSharedPreferences("home", 0).getInt("player", 0)); }
    private static int alpha(int c, int a) { return c & 0xFFFFFF | a << 24; }
    private static int shift(int c, float degrees) {
        float[] h = new float[3];
        Color.colorToHSV(c, h);
        h[0] = (h[0] + degrees + 360) % 360;
        h[1] = Math.min(1, h[1] * 1.35f);
        return Color.HSVToColor(h);
    }
    private void aurora(float t) { moving.setColors(new int[]{shift(colour, t), shift(colour, t + 70)}); }
    private static Bitmap crop(Bitmap b, int w, int h) {
        int cw = Math.max(1, Math.min(b.getWidth(), b.getHeight() * w / h)), ch = Math.max(1, Math.min(b.getHeight(), b.getWidth() * h / w));
        return Bitmap.createBitmap(b, (b.getWidth() - cw) / 2, (b.getHeight() - ch) / 2, cw, ch);
    }
    /** Soft full blur of the cover; only the background is blurred, the art itself stays sharp. */
    Drawable blurred(int dim) {
        if (cover == null) return new ColorDrawable(alpha(shift(colour, 0), 0xCC));
        Bitmap s = Bitmap.createScaledBitmap(crop(cover, 9, 18), 18, 36, true);
        s = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(s, 72, 144, true), 180, 360, true);
        BitmapDrawable d = new BitmapDrawable(getResources(), s);
        d.setColorFilter(dim, PorterDuff.Mode.SRC_ATOP);
        return d;
    }
    private ViewOutlineProvider round(float radius) {
        return new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius < 0 ? v.getWidth() / 2f : radius); }
        };
    }

    void restyle() {
        int[] s = LOOK[style()];
        int ink = s[0] == 4 ? 0xFF15161A : Color.WHITE;
        title.setTextColor(ink);
        setOutlineProvider(round(s[3] * dp));
        setClipToOutline(true);
        art.setOutlineProvider(round(s[1] == 1 ? -1 : Math.min(s[3], 20) * dp));
        art.setClipToOutline(true);
        art.setVisibility(s[0] == 5 ? INVISIBLE : VISIBLE);
        for (int i = 0; i < 3; i++) {
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            boolean main = i == 1, filled = main && s[2] == 1;
            bg.setColor(filled ? ink : 0);
            if (main && s[2] == 2) { bg.setShape(GradientDrawable.RECTANGLE); bg.setCornerRadius(24 * dp); bg.setColor(alpha(shift(colour, 0), 255)); }
            if (s[2] == 3) bg.setStroke(px(2), shift(colour, 0));
            buttons[i].setBackground(bg);
            int icon = i == 0 ? Icons.PREV : i == 2 ? Icons.NEXT : playing ? Icons.PAUSE : Icons.PLAY;
            buttons[i].setImageDrawable(new Icons(icon, filled ? (s[0] == 4 ? Color.WHITE : 0xFF15161A) : ink));
            buttons[i].getLayoutParams().width = px(main && s[2] == 2 ? 92 : 52);
            buttons[i].requestLayout();
        }
        Drawable bg;
        if (s[0] == 1) bg = blurred(0x66000000);
        else if (s[0] == 2) bg = new ColorDrawable(Color.rgb(Color.red(colour) * 3 / 5, Color.green(colour) * 3 / 5, Color.blue(colour) * 3 / 5));
        else if (s[0] == 3) bg = new ColorDrawable(Color.BLACK);
        else if (s[0] == 4) bg = new ColorDrawable(0xF2F4F5F8);
        else if (s[0] == 5 && cover != null) {
            BitmapDrawable full = new BitmapDrawable(getResources(), crop(cover, Math.max(1, getWidth()), Math.max(1, getHeight())));
            bg = new LayerDrawable(new Drawable[]{full, new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xD9000000, 0})});
        } else if (s[0] == 6) { aurora(0); bg = moving; }
        else bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{alpha(shift(colour, 0), 0xF2), alpha(shift(colour, 45), 0xC8)});
        setBackground(bg);
        spin.cancel();
        art.setRotation(0);
        if (playing && s[1] == 1) spin.start();
        loop.cancel();
        if (playing && s[0] == 6) loop.start();
    }

    /** Picks the sharpest cover the player offers. */
    private Bitmap best(MediaMetadata d) {
        Bitmap best = null;
        for (String k : new String[]{MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON}) {
            Bitmap b = d.getBitmap(k);
            if (b != null && (best == null || b.getWidth() > best.getWidth())) best = b;
        }
        String u = d.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI);
        if (u == null) u = d.getString(MediaMetadata.METADATA_KEY_ART_URI);
        if (u != null && (u.startsWith("content:") || u.startsWith("file:"))) {
            if (!u.equals(uri)) {
                uri = u;
                fromUri = null;
                try {
                    fromUri = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContext().getContentResolver(), Uri.parse(u)),
                            (dec, info, src) -> dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE));
                } catch (Exception ignored) { }
            }
            if (fromUri != null && (best == null || fromUri.getWidth() > best.getWidth())) best = fromUri;
        }
        return best;
    }

    private void openPlayer() {
        Intent i = player == null ? null : getContext().getPackageManager().getLaunchIntentForPackage(player.getPackageName());
        if (i == null) i = new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
        getContext().startActivity(i);
    }

    private void refresh() {
        removeCallbacks(poll);
        boolean was = playing;
        player = null;
        playing = false;
        String text, artist = "";
        Bitmap b = null;
        try {
            MediaSessionManager m = (MediaSessionManager) getContext().getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController c : m.getActiveSessions(new ComponentName(getContext(), MusicAccess.class))) {
                PlaybackState state = c.getPlaybackState();
                boolean on = state != null && state.getState() == PlaybackState.STATE_PLAYING;
                if (player == null || on) { player = c; playing = on; }
                if (on) break;
            }
            MediaMetadata d = player == null ? null : player.getMetadata();
            text = d == null ? "Nothing playing" : String.valueOf(d.getString(MediaMetadata.METADATA_KEY_TITLE));
            if (d != null) {
                artist = String.valueOf(d.getString(MediaMetadata.METADATA_KEY_ARTIST));
                b = best(d);
            }
        } catch (SecurityException e) { text = "Tap to allow notification access"; }
        int now = text.hashCode() * 31 + (b == null ? 1 : b.getWidth() * 7 + b.getPixel(b.getWidth() / 2, b.getHeight() / 2) * 3 + b.getPixel(b.getWidth() / 4, b.getHeight() / 4));
        if (now != sign || was != playing) {
            sign = now;
            song = text;
            cover = b;
            colour = b == null ? 0xFF5A6788 : Bitmap.createScaledBitmap(b, 1, 1, true).getPixel(0, 0);
            title.setText(artist.isEmpty() ? text : text + "\n" + artist);
            if (b == null) art.setImageDrawable(new Icons(Icons.NOTE, Color.WHITE)); else art.setImageBitmap(b);
            home = playing ? blurred(0x4D000000) : new ColorDrawable(0);
            restyle();
            if (getContext() instanceof MainActivity) ((MainActivity) getContext()).musicColour(playing ? colour : 0);
            if (changed != null) changed.run();
        }
        postDelayed(poll, 1200);
    }

    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) { sign = 0; refresh(); }
        else { removeCallbacks(poll); loop.cancel(); spin.cancel(); }
    }
}
