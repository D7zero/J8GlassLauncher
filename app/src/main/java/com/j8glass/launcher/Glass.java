package com.j8glass.launcher;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Liquid-glass panel: soft fill, top sheen and a light-catching rim. */
class Glass extends Drawable {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float unit, radius;
    private final int fill;
    Glass(float unit, float radius, int fill) { this.unit = unit; this.radius = radius; this.fill = fill; }
    @Override public void draw(Canvas c) {
        RectF b = new RectF(getBounds());
        b.inset(unit, unit);
        p.reset();
        p.setFlags(Paint.ANTI_ALIAS_FLAG);
        p.setColor(fill);
        c.drawRoundRect(b, radius, radius, p);
        p.setColor(Color.BLACK);
        p.setShader(new LinearGradient(0, b.top, 0, b.centerY(), fill == 0 ? 0x18FFFFFF : 0x3CFFFFFF, 0, Shader.TileMode.CLAMP));
        c.drawRoundRect(b, radius, radius, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(unit * 1.5f);
        p.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{0xE6FFFFFF, 0x26FFFFFF, 0x14FFFFFF, 0x99FFFFFF}, null, Shader.TileMode.CLAMP));
        c.drawRoundRect(b, radius, radius, p);
    }
    @Override public void setAlpha(int a) { }
    @Override public void setColorFilter(ColorFilter f) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
