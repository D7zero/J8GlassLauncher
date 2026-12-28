package com.j8glass.launcher.folder;

import android.content.Context;
import android.graphics.*;
import android.util.*;
import android.view.View;
import java.util.*;
import org.json.JSONObject;

final class FolderTile extends View {
    private static Bitmap wall;
    private static final SparseArray<Bitmap> BLURS = new SparseArray<>();
    JSONObject f;
    final List<Bitmap> icons = new ArrayList<>();
    private final Paint p = new Paint();

    FolderTile(Context c) { super(c); }
    static void setWall(Bitmap b) { wall = b; BLURS.clear(); }

    private static Bitmap blurred(int amount) {
        amount = amount / 10 * 10;
        if (amount == 0) return wall;
        Bitmap b = BLURS.get(amount);
        if (b != null) return b;
        int w = Math.max(6, wall.getWidth() / (1 + amount / 4));
        b = wall;
        while (b.getWidth() / 2 >= w) b = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
        b = Bitmap.createScaledBitmap(b, w, Math.max(1, w * wall.getHeight() / wall.getWidth()), true);
        BLURS.put(amount, b);
        return b;
    }
    private static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) * (1 - t) + Color.red(b) * t),
                (int) (Color.green(a) * (1 - t) + Color.green(b) * t),
                (int) (Color.blue(a) * (1 - t) + Color.blue(b) * t));
    }
    private void reset() { p.reset(); p.setFlags(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); }
    private void icon(Canvas c, Bitmap b, float cx, float cy, float size) {
        c.drawBitmap(b, null, new RectF(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2), p);
    }

    @Override protected void onMeasure(int ws, int hs) {
        int w = MeasureSpec.getSize(ws);
        setMeasuredDimension(w, w + (int) (24 * getResources().getDisplayMetrics().density));
    }

    @Override protected void onDraw(Canvas c) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        float d = m.density, side = getWidth() - 12 * d, x = 6 * d, y = 4 * d;
        RectF box = new RectF(x, y, x + side, y + side);
        float r = side * f.optInt("radius", 24) / 100f;
        int style = f.optInt("style", 0), base = f.optInt("color", 0xFF6C7A96);
        Path clip = new Path();
        clip.addRoundRect(box, r, r, Path.Direction.CW);
        reset();
        c.save();
        c.clipPath(clip);
        if (style != 5 && wall != null) {
            int[] at = new int[2];
            getLocationOnScreen(at);
            c.drawBitmap(blurred(f.optInt("blur", 50)), null,
                    new RectF(-at[0], -at[1], m.widthPixels - at[0], m.heightPixels - at[1]), p);
        }
        p.setColor(style == 1 ? mix(base, Color.WHITE, .6f) : style == 2 ? mix(base, Color.BLACK, .7f)
                : style == 3 ? mix(base, Color.WHITE, .85f) : base);
        p.setAlpha(255 * (100 - f.optInt("alpha", 50)) / 100);
        c.drawRect(box, p);
        if (style == 0) {
            p.setAlpha(255);
            p.setShader(new LinearGradient(x, y, x, y + side / 2, 0x66FFFFFF, 0, Shader.TileMode.CLAMP));
            c.drawRect(box, p);
        }
        c.restore();
        reset();
        if (style == 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(d);
            p.setColor(0x88FFFFFF);
            c.drawRoundRect(box, r, r, p);
            reset();
        }
        int layout = f.optInt("layout", 1);
        float gap = f.optInt("gap", 3) * d, fill = f.optInt("icon", 85) / 100f, pad = side * .1f, inner = side - 2 * pad;
        if (layout == 3) {
            int n = Math.min(3, icons.size());
            for (int i = n - 1; i >= 0; i--) {
                float off = (i - (n - 1) / 2f) * (side * .08f + gap);
                icon(c, icons.get(i), box.centerX() + off, box.centerY() - off, inner * .7f * fill);
            }
        } else {
            int cols = layout + 2;
            float cell = (inner - gap * (cols - 1)) / cols;
            for (int i = 0; i < Math.min(cols * cols, icons.size()); i++)
                icon(c, icons.get(i), x + pad + (i % cols) * (cell + gap) + cell / 2,
                        y + pad + (i / cols) * (cell + gap) + cell / 2, cell * fill);
        }
        p.setColor(Color.WHITE);
        p.setTextSize(13 * d);
        p.setTextAlign(Paint.Align.CENTER);
        p.setShadowLayer(3 * d, 0, d, Color.BLACK);
        String name = f.optString("name");
        int n = p.breakText(name, true, getWidth() - 8 * d, null);
        c.drawText(n < name.length() ? name.substring(0, Math.max(0, n - 1)) + "…" : name, getWidth() / 2f, y + side + 17 * d, p);
    }
}
