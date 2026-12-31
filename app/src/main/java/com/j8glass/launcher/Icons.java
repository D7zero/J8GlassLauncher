package com.j8glass.launcher;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Hand-drawn vector icons with a gradient finish, so nothing renders as emoji. */
class Icons extends Drawable {
    static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREV = 3, GRID = 4, CLOCK = 5, NOTE = 6, IMAGE = 7, FOLDER = 8, SHAPES = 9, LIBRARY = 10, BACKUP = 11, GESTURE = 12;
    private final int type, tint;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    Icons(int type, int tint) { this.type = type; this.tint = tint; }
    private static void poly(Path p, float... v) {
        p.moveTo(v[0], v[1]);
        for (int i = 2; i < v.length; i += 2) p.lineTo(v[i], v[i + 1]);
    }
    private static void box(Path p, float l, float t, float r, float b, float c) { p.addRoundRect(l, t, r, b, c, c, Path.Direction.CW); }
    private static void dot(Path p, float x, float y, float r) { p.addCircle(x, y, r, Path.Direction.CW); }
    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float s = Math.min(b.width(), b.height()) / 24f;
        Path q = new Path();
        switch (type) {
            case PLAY: poly(q, 8, 5, 19, 12, 8, 19); q.close(); break;
            case PAUSE: box(q, 7, 5, 10, 19, 1); box(q, 14, 5, 17, 19, 1); break;
            case NEXT: poly(q, 5, 6, 14, 12, 5, 18); q.close(); box(q, 16, 6, 18.5f, 18, 1); break;
            case PREV: poly(q, 19, 6, 10, 12, 19, 18); q.close(); box(q, 5.5f, 6, 8, 18, 1); break;
            case GRID: for (int i = 0; i < 4; i++) box(q, 4 + 9.5f * (i % 2), 4 + 9.5f * (i / 2), 10.5f + 9.5f * (i % 2), 10.5f + 9.5f * (i / 2), 2); break;
            case CLOCK: dot(q, 12, 12, 8.5f); poly(q, 12, 7, 12, 12, 16, 14); break;
            case NOTE: dot(q, 8.5f, 17, 3); box(q, 10, 5, 11.5f, 17, 0); box(q, 10, 4, 18, 8, 1); break;
            case IMAGE: box(q, 4, 5, 20, 19, 3); poly(q, 5, 17, 10, 11, 13, 15, 15, 13, 19, 17); dot(q, 15.5f, 9, 1.3f); break;
            case FOLDER: poly(q, 3, 6, 9, 6, 11, 8, 21, 8, 21, 18, 3, 18); q.close(); break;
            case SHAPES: dot(q, 8, 8, 4.5f); box(q, 12, 12, 20, 20, 2); break;
            case LIBRARY: box(q, 4, 4, 8, 20, 1); box(q, 10, 4, 14, 20, 1); poly(q, 15.5f, 5, 18.5f, 4.3f, 22, 19, 19, 19.7f); q.close(); break;
            case BACKUP: poly(q, 7, 10, 12, 4, 17, 10); q.close(); box(q, 10.5f, 9, 13.5f, 15, 0); box(q, 5, 17, 19, 20, 1); break;
            default: poly(q, 12, 21, 12, 5); poly(q, 6, 11, 12, 5, 18, 11);
        }
        boolean line = type == CLOCK || type == IMAGE || type == GESTURE;
        p.setStyle(line ? Paint.Style.STROKE : Paint.Style.FILL_AND_STROKE);
        p.setStrokeWidth(line ? 2 : 1);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setShader(new LinearGradient(0, 4, 8, 22, tint, tint & 0xFFFFFF | 0xA8000000, Shader.TileMode.CLAMP));
        c.save();
        c.translate(b.exactCenterX() - 12 * s, b.exactCenterY() - 12 * s);
        c.scale(s, s);
        c.drawPath(q, p);
        c.restore();
    }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
