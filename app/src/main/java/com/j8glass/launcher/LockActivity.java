package com.j8glass.launcher;

import android.app.*;
import android.graphics.Color;
import android.media.session.PlaybackState;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Lock screen player with synced lyrics from Music/Lyrics/<song title>.lrc */
public class LockActivity extends Activity {
    private static final Pattern LINE = Pattern.compile("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\](.*)");
    private final TreeMap<Long, String> lyrics = new TreeMap<>();
    private final TextView[] lines = new TextView[3];
    private final Runnable tick = this::follow;
    private MusicCard card;
    private String loaded;
    private float downY;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setShowWhenLocked(true);
        getSystemService(NotificationManager.class).cancel(7);
        float dp = getResources().getDisplayMetrics().density;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);
        root.setPadding((int) (22 * dp), (int) (20 * dp), (int) (22 * dp), (int) (12 * dp));
        TextClock clock = new TextClock(this);
        clock.setTextSize(52);
        clock.setTextColor(Color.WHITE);
        clock.setGravity(Gravity.CENTER);
        root.addView(clock);
        card = new MusicCard(this);
        root.addView(card, -1, (int) (360 * dp));
        for (int i = 0; i < 3; i++) {
            TextView t = lines[i] = new TextView(this);
            t.setTextColor(Color.WHITE);
            t.setTextSize(i == 1 ? 22 : 15);
            t.setAlpha(i == 1 ? 1 : .45f);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(2);
            root.addView(t);
        }
        TextView hint = new TextView(this);
        hint.setText("Swipe up to close");
        hint.setTextColor(0x99FFFFFF);
        hint.setGravity(Gravity.CENTER | Gravity.BOTTOM);
        root.addView(hint, -1, 0);
        ((LinearLayout.LayoutParams) hint.getLayoutParams()).weight = 1;
        card.changed = () -> root.setBackground(card.blurred(0x80000000));
        setContentView(root);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) downY = e.getY();
        if (e.getAction() == MotionEvent.ACTION_UP && downY - e.getY() > 200) finish();
        return super.dispatchTouchEvent(e);
    }
    @Override protected void onResume() { super.onResume(); follow(); }
    @Override protected void onPause() { lines[0].removeCallbacks(tick); super.onPause(); }

    private void load(String song) {
        loaded = song;
        lyrics.clear();
        File file = new File(Environment.getExternalStorageDirectory(), "Music/Lyrics/" + song.replace('/', '_') + ".lrc");
        try (BufferedReader in = new BufferedReader(new FileReader(file))) {
            for (String s; (s = in.readLine()) != null; ) {
                Matcher m = LINE.matcher(s.trim());
                if (m.matches()) lyrics.put((long) ((Integer.parseInt(m.group(1)) * 60 + Double.parseDouble(m.group(2))) * 1000), m.group(3));
            }
        } catch (IOException ignored) { }
        for (TextView t : lines) t.setText("");
    }
    private void follow() {
        lines[0].removeCallbacks(tick);
        if (!card.song.equals(loaded)) load(card.song);
        PlaybackState s = card.player == null ? null : card.player.getPlaybackState();
        if (s != null && !lyrics.isEmpty()) {
            long pos = s.getPosition();
            if (s.getState() == PlaybackState.STATE_PLAYING) pos += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
            Long now = lyrics.floorKey(pos), before = now == null ? null : lyrics.lowerKey(now), after = lyrics.higherKey(pos);
            lines[0].setText(before == null ? "" : lyrics.get(before));
            lines[1].setText(now == null ? "♪" : lyrics.get(now));
            lines[2].setText(after == null ? "" : lyrics.get(after));
        }
        lines[0].postDelayed(tick, 400);
    }
}
