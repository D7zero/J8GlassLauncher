package com.j8glass.launcher.icons;

import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.LruCache;
import java.io.File;
import org.json.*;

public final class IconStyle {
    static final String[] STYLES = {"Normal", "Coloured", "Black Blurred", "Minimal", "Text", "Icon"};
    static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(16 << 20) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("icons", 0); }
    /** The app's own settings, else the global preset, else the original icon. */
    public static JSONObject get(Context c, String app) {
        try { return new JSONObject(prefs(c).getString(app, prefs(c).getString("preset", "{}"))); }
        catch (JSONException e) { return new JSONObject(); }
    }
    public static boolean showLabel(JSONObject o) { return o.optBoolean("label", o.optInt("style") != 5); }
    static File image(Context c, String app) { return new File(c.getFilesDir(), "icon_" + Integer.toHexString(app.hashCode()) + ".png"); }

    public static Bitmap render(Context c, String app, String label) {
        JSONObject o = get(c, app);
        File file = image(c, app);
        String key = app + o + file.lastModified() + label;
        Bitmap out = CACHE.get(key);
        if (out != null) return out;
        int s = 144, style = o.optInt("style"), tint = o.optInt("tint");
        Drawable d = null;
        if (o.optBoolean("custom") && file.exists()) d = new BitmapDrawable(c.getResources(), BitmapFactory.decodeFile(file.getPath()));
        else try { d = c.getPackageManager().getActivityIcon(ComponentName.unflattenFromString(app)); }
        catch (PackageManager.NameNotFoundException e) { d = c.getPackageManager().getDefaultActivityIcon(); }
        Bitmap glyph = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        if (style == 5 && d instanceof AdaptiveIconDrawable && ((AdaptiveIconDrawable) d).getForeground() != null) {
            d = ((AdaptiveIconDrawable) d).getForeground();
            d.setBounds(-s / 4, -s / 4, s * 5 / 4, s * 5 / 4);
        } else d.setBounds(0, 0, s, s);
        d.draw(new Canvas(glyph));
        out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas v = new Canvas(out);
        Paint p = new Paint(3);
        int alpha = 255 * (100 - o.optInt("alpha")) / 100;
        boolean tile = style >= 1 && style <= 4;
        if (tile) {
            float r = s * o.optInt("radius", 24) / 100f;
            int blur = o.optInt("blur", style == 2 ? 60 : 0);
            if (blur > 0) {
                int n = Math.max(4, 24 - blur / 5);
                BitmapShader shader = new BitmapShader(Bitmap.createScaledBitmap(glyph, n, n, true), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                Matrix m = new Matrix();
                m.setScale(s * 1.6f / n, s * 1.6f / n);
                m.postTranslate(-s * .3f, -s * .3f);
                shader.setLocalMatrix(m);
                p.setShader(shader);
                v.drawRoundRect(0, 0, s, s, r, r, p);
                p.setShader(null);
            }
            p.setColor(o.optInt("bg", style == 2 ? Color.BLACK : style == 3 ? 0xFFECEFF4 : 0xFF3D5AFE));
            p.setAlpha(blur > 0 ? alpha * 4 / 5 : alpha);
            v.drawRoundRect(0, 0, s, s, r, r, p);
        }
        float scale = o.optInt("scale", 100) / 100f;
        p = new Paint(3);
        if (style == 4) {
            String text = o.optBoolean("full") || label.isEmpty() ? label : label.substring(0, label.offsetByCodePoints(0, 1)).toUpperCase();
            p.setColor(tint != 0 ? tint : Color.WHITE);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(s * .55f * scale);
            float w = p.measureText(text), max = s * .85f * scale;
            if (w > max) p.setTextSize(p.getTextSize() * max / w);
            v.drawText(text, s / 2f, s / 2f - (p.ascent() + p.descent()) / 2, p);
        } else {
            ColorMatrix cm = new ColorMatrix();
            if (style == 3 || tint != 0) cm.setSaturation(0);
            if (tint != 0) {
                ColorMatrix t = new ColorMatrix();
                t.setScale(Color.red(tint) / 255f, Color.green(tint) / 255f, Color.blue(tint) / 255f, 1);
                cm.postConcat(t);
            }
            p.setColorFilter(new ColorMatrixColorFilter(cm));
            if (!tile) p.setAlpha(alpha);
            float half = s * scale * (tile ? .66f : 1f) / 2;
            v.drawBitmap(glyph, null, new RectF(s / 2f - half, s / 2f - half, s / 2f + half, s / 2f + half), p);
        }
        CACHE.put(key, out);
        return out;
    }
}
