package com.j8glass.launcher.clock;

import android.content.*;
import android.graphics.*;
import android.text.format.DateFormat;
import android.view.View;
import java.io.File;
import java.util.Calendar;

public class ClockView extends View {
    public static final String[] ANALOG = {"Minimal index","Roman numerals","Dot markers","Skeleton dial","Modern metro","Classic watch","Thin outline","Sport","Glass dial","Gradient ring","Numberless","Dual ring","Minimal hands","Chronograph","Artistic orbit"};
    public static final String[] DIGITAL = {"Geometric","Rounded","Thin elegant","Bold condensed","Monospaced","Retro LED","Seven-segment","Editorial serif","Minimal light","Wide-spaced","Futuristic","Soft rounded","Pixel display","Tall narrow","Custom font"};
    public static final String[] DATES = {"EEE, d MMM","dd/MM/yyyy","d MMMM yyyy",""};
    private static final String[] FONTS = {"sans-serif-medium","sans-serif","sans-serif-thin","sans-serif-condensed","monospace","","","serif","sans-serif-light","sans-serif","sans-serif-condensed","sans-serif","","sans-serif-condensed","sans-serif"};
    private static final String[] ROMAN = {"I","II","III","IV","V","VI","VII","VIII","IX","X","XI","XII"};
    private static final String[] DOTS = {"111101101101111","010110010010111","111001111100111","111001111001111","101101111001001","111100111001111","111100111101111","111001001001001","111101111101111","111101111001111"};
    private static final int[] SEG = {0x3F,0x06,0x5B,0x4F,0x66,0x6D,0x7D,0x07,0x7F,0x6F};
    private static final float[][] LINES = {{0,0,1,0},{1,0,1,1},{1,1,1,2},{0,2,1,2},{0,1,0,2},{0,0,0,1},{0,1,1,1}};

    private final Paint p = new Paint();
    private final SharedPreferences s;
    private Typeface custom;
    private boolean running, fixedAnalog, analogNow;
    private int fixed = -1;
    void preview(int style, boolean analog) { fixed = style; fixedAnalog = analog; }
    private int num(String k, int d) { return s.getInt((analogNow ? "a_" : "d_") + k, d); }
    void restart() { removeCallbacks(tick); if (running) tickNow(); else invalidate(); }
    private final Runnable tick = this::tickNow;

    public ClockView(Context c) { this(c, null); }
    public ClockView(Context c, android.util.AttributeSet a) {
        super(c, a);
        s = c.getSharedPreferences("clock", Context.MODE_PRIVATE);
        reload();
    }
    public void reload() {
        File f = new File(getContext().getFilesDir(), "clock.ttf");
        try { custom = f.exists() ? Typeface.createFromFile(f) : null; } catch (RuntimeException e) { custom = null; }
        invalidate();
    }
    @Override protected void onDetachedFromWindow() {
        running = false;
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
    private void tickNow() {
        invalidate();
        if (!running || fixed >= 0) return;
        long step = s.getBoolean("analog", false) && s.getInt("a_style", 0) != 12 ? 1000 : 60000;
        postDelayed(tick, step - System.currentTimeMillis() % step);
    }
    @Override public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        removeCallbacks(tick);
        running = visible;
        if (visible) { reload(); tickNow(); }
    }
    private void reset(int color) {
        p.reset(); p.setAntiAlias(true); p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override protected void onDraw(Canvas c) {
        boolean analog = analogNow = fixed < 0 ? s.getBoolean("analog", false) : fixedAnalog;
        boolean h24 = s.getBoolean("h24", DateFormat.is24HourFormat(getContext()));
        int style = fixed < 0 ? num("style", 0) : fixed, color = num("color", Color.WHITE);
        float scale = (fixed < 0 ? num("size", 70) : 95) / 100f, w = getWidth(), h = getHeight();
        Calendar t = Calendar.getInstance();
        String fmt = DATES[fixed < 0 ? num("date", 0) : 3];
        String date = fmt.isEmpty() ? "" : DateFormat.format(fmt, t).toString();
        if (!analog && !h24) date += DateFormat.format("  a", t);
        float dh = date.isEmpty() ? 0 : h * .14f;
        float bw = analog ? Math.min(w, h - dh) * scale : w * scale;
        float bh = analog ? bw : Math.min(bw * .45f, h - dh);
        float x = (w - bw) * num("alignX", 1) / 2f, y = (h - bh - dh) * num("alignY", 1) / 2f;
        reset(Color.BLACK);
        p.setAlpha(num("bg", 0) * 255 / 100);
        c.drawRoundRect(x, y, x + bw, y + bh + dh, bw * .08f, bw * .08f, p);
        c.saveLayerAlpha(0, 0, w, h, 255 * (100 - num("fade", 0)) / 100);
        if (analog) analog(c, x + bw / 2, y + bh / 2, bw * .46f, style, color, t);
        else digital(c, x, y, bw, bh, style, color, DateFormat.format(h24 ? "HH:mm" : "h:mm", t).toString());
        int c2 = num("color2", 0);
        if (c2 != 0) {
            Paint gradient = new Paint();
            gradient.setShader(new LinearGradient(x, y, x + bw, y + bh, color, c2, Shader.TileMode.CLAMP));
            gradient.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            c.drawRect(x, y, x + bw, y + bh, gradient);
        }
        if (dh > 0) {
            reset(color);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(dh * .55f);
            c.drawText(date, x + bw / 2, y + bh + dh * .65f, p);
        }
        c.restore();
    }

    private static float px(float cx, float d, float deg) { return cx + d * (float) Math.sin(Math.toRadians(deg)); }
    private static float py(float cy, float d, float deg) { return cy - d * (float) Math.cos(Math.toRadians(deg)); }
    private void hand(Canvas c, float x, float y, float from, float to, float deg, float width) {
        p.setStrokeWidth(width);
        c.drawLine(px(x, from, deg), py(y, from, deg), px(x, to, deg), py(y, to, deg), p);
    }
    private void ring(Canvas c, float x, float y, float r, float width) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width);
        c.drawCircle(x, y, r, p);
        p.setStyle(Paint.Style.FILL);
    }

    private void analog(Canvas c, float cx, float cy, float r, int k, int color, Calendar t) {
        float u = r * .02f * (1 + num("weight", 0) / 50f);
        float sec = t.get(Calendar.SECOND), min = t.get(Calendar.MINUTE) + sec / 60, hr = t.get(Calendar.HOUR) + min / 60;
        float m = r * (.9f - num("spacing", 0) / 400f);
        reset(color);
        if (k == 14) {
            float[] rad = {.45f, .68f, .92f}, ang = {hr * 30, min * 6, sec * 6};
            for (int i = 0; i < 3; i++) {
                p.setAlpha(70); ring(c, cx, cy, r * rad[i], u * .5f);
                p.setAlpha(255); c.drawCircle(px(cx, r * rad[i], ang[i]), py(cy, r * rad[i], ang[i]), u * (5 - i), p);
            }
            return;
        }
        if (k == 8) {
            p.setAlpha(45); c.drawCircle(cx, cy, r, p);
            p.setAlpha(120); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * .07f);
            c.drawArc(cx - r * .9f, cy - r * .9f, cx + r * .9f, cy + r * .9f, 200, 100, false, p);
            reset(color);
        }
        if (k == 3 || k == 5 || k == 6 || k == 11) ring(c, cx, cy, r, k == 6 ? u * .4f : u);
        if (k == 9) {
            p.setShader(new SweepGradient(cx, cy, new int[]{color, Color.MAGENTA, Color.CYAN, color}, null));
            ring(c, cx, cy, r * .95f, u * 4);
            reset(color);
        }
        if (k == 11) ring(c, cx, cy, r * .6f, u * .6f);
        if (k == 3) {
            p.setAlpha(100);
            for (int a = 0; a < 360; a += 60) hand(c, cx, cy, 0, r, a, u * .5f);
            ring(c, cx - r * .25f, cy + r * .2f, r * .22f, u);
            ring(c, cx + r * .2f, cy - r * .25f, r * .16f, u);
            p.setAlpha(255);
        }
        int step = k == 5 || k == 7 || k == 13 ? 1 : k == 4 || k == 6 || k == 8 ? 15 : k == 9 || k == 10 || k == 12 ? 60 : 5;
        for (int i = 0; step < 60 && i < 60; i += step) {
            int hour = i == 0 ? 12 : i / 5;
            float a = i * 6;
            p.setTextAlign(Paint.Align.CENTER);
            if (k == 1) {
                p.setTextSize(r * .13f);
                c.drawText(ROMAN[hour - 1], px(cx, m * .9f, a), py(cy, m * .9f, a) + r * .045f, p);
            } else if (k == 2 || k == 8) c.drawCircle(px(cx, m, a), py(cy, m, a), i % 15 == 0 ? u * 2 : u * 1.2f, p);
            else {
                float len = k == 4 ? .2f : i % 5 == 0 ? .1f : .04f;
                hand(c, cx, cy, m * (1 - len), m, a, k == 4 ? u * 3 : k == 7 && i % 5 == 0 ? u * 2 : u * .7f);
                if (k == 5 && i % 5 == 0) {
                    p.setTextSize(r * .13f);
                    c.drawText(String.valueOf(hour), px(cx, m * .74f, a), py(cy, m * .74f, a) + r * .045f, p);
                }
            }
        }
        if (k == 13) {
            float[] sub = {sec * 6, min * 6, t.get(Calendar.HOUR_OF_DAY) * 15};
            for (int j = 0; j < 3; j++) {
                float x = px(cx, r * .42f, 90 * (j + 1)), y = py(cy, r * .42f, 90 * (j + 1));
                ring(c, x, y, r * .18f, u * .5f);
                hand(c, x, y, 0, r * .14f, sub[j], u * .7f);
            }
        }
        float hw = k == 4 ? u * 4 : k == 6 ? u : u * 2.2f;
        hand(c, cx, cy, 0, r * .48f, hr * 30, hw);
        hand(c, cx, cy, 0, r * .7f, min * 6, hw * .65f);
        if (k != 12 && k != 13) {
            if (k == 7) p.setColor(Color.RED);
            hand(c, cx, cy, -r * .15f, r * .78f, sec * 6, u * .6f);
            c.drawCircle(cx, cy, u * 2, p);
        }
    }

    private void digital(Canvas c, float x, float y, float w, float h, int k, int color, String text) {
        float weight = num("weight", 0) / 100f, gap = num("spacing", 0) / 100f;
        reset(color);
        if (k == 6 || k == 0) { segments(c, x, y, w, h, text, gap, weight, k == 0); return; }
        if (k == 5 || k == 12) { matrix(c, x, y, w, h, text, gap, weight, k == 5); return; }
        p.setTypeface(k == 14 && custom != null ? custom : Typeface.create(FONTS[k], k == 3 ? Typeface.BOLD : k == 7 ? Typeface.ITALIC : Typeface.NORMAL));
        p.setTextSize(h * (k == 13 ? 1f : .75f));
        p.setTextAlign(Paint.Align.CENTER);
        p.setLetterSpacing(gap * .4f + (k == 9 ? .3f : k == 10 ? .12f : 0));
        if (k == 10) p.setTextSkewX(-.25f);
        if (k == 13) p.setTextScaleX(.55f);
        float extra = k == 1 ? .12f : k >= 10 && k <= 11 ? .012f : 0;
        p.setStyle(k == 10 || k == 11 ? Paint.Style.STROKE : Paint.Style.FILL_AND_STROKE);
        if (k == 10) p.setPathEffect(new DashPathEffect(new float[]{h * .12f, h * .03f}, 0));
        p.setStrokeWidth(p.getTextSize() * (weight * .06f + extra));
        if (k == 11) p.setShadowLayer(h * .12f, 0, 0, color);
        if (k == 8) {
            String[] two = text.split(":");
            p.setTextSize(h * .5f);
            c.drawText(two[0], x + w / 2, y + h * .45f, p);
            c.drawText(two[1], x + w / 2, y + h * .92f, p);
            return;
        }
        float tw = p.measureText(text);
        if (tw > w * .92f) p.setTextSize(p.getTextSize() * w * .92f / tw);
        c.drawText(text, x + w / 2, y + h / 2 - (p.ascent() + p.descent()) / 2, p);
    }

    private void segments(Canvas c, float x, float y, float w, float h, String text, float gap, float weight, boolean block) {
        float g = .45f + gap, total = -g;
        for (char ch : text.toCharArray()) total += (ch == ':' ? 0 : 1) + g;
        float u = Math.min(w * .9f / total, h * .4f), left = x + (w - total * u) / 2, top = y + h / 2 - u;
        p.setStrokeWidth(u * ((block ? .32f : .14f) + weight * .14f));
        if (block) p.setStrokeCap(Paint.Cap.SQUARE);
        float in = block ? 0 : .14f;
        for (char ch : text.toCharArray()) {
            if (ch == ':') {
                c.drawCircle(left, top + u * .6f, u * .1f, p);
                c.drawCircle(left, top + u * 1.4f, u * .1f, p);
                left += g * u;
                continue;
            }
            for (int i = 0; i < 7; i++) {
                if ((SEG[ch - '0'] >> i & 1) == 0) continue;
                float[] l = LINES[i];
                float ax = left + l[0] * u, ay = top + l[1] * u, dx = (l[2] - l[0]) * u, dy = (l[3] - l[1]) * u;
                c.drawLine(ax + dx * in, ay + dy * in, ax + dx * (1 - in), ay + dy * (1 - in), p);
            }
            left += (1 + g) * u;
        }
    }

    private void matrix(Canvas c, float x, float y, float w, float h, String text, float gap, float weight, boolean led) {
        float g = 1 + gap * 2, total = -g;
        for (char ch : text.toCharArray()) total += (ch == ':' ? 1 : 3) + g;
        float u = Math.min(w * .9f / total, h * .16f), left = x + (w - total * u) / 2, top = y + (h - 5 * u) / 2;
        float d = u * ((led ? .34f : .44f) + weight * .1f);
        if (led) p.setShadowLayer(u * .6f, 0, 0, p.getColor());
        for (char ch : text.toCharArray()) {
            int cols = ch == ':' ? 1 : 3;
            for (int i = 0; i < cols * 5; i++) {
                if (ch == ':' ? i != 1 && i != 3 : DOTS[ch - '0'].charAt(i) != '1') continue;
                float ox = left + (i % cols + .5f) * u, oy = top + (i / cols + .5f) * u;
                if (led) c.drawCircle(ox, oy, d, p); else c.drawRect(ox - d, oy - d, ox + d, oy + d, p);
            }
            left += (cols + g) * u;
        }
    }
}
