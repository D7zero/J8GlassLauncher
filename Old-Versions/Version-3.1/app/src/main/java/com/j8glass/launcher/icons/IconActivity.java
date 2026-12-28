package com.j8glass.launcher.icons;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.function.IntConsumer;
import org.json.*;

public class IconActivity extends Activity {
    private final List<String> apps = new ArrayList<>();
    private final Map<String, String> labels = new HashMap<>();
    private BaseAdapter adapter;
    private Runnable refresh = () -> {};
    private String picking;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) picking = state.getString("picking");
        LinearLayout root = column();
        root.setFitsSystemWindows(true);
        button(root, "Global preset", () -> pick(IconStyle.STYLES, this::preset));
        GridView grid = new GridView(this);
        grid.setNumColumns(4);
        adapter = new BaseAdapter() {
            public int getCount() { return apps.size(); }
            public Object getItem(int i) { return apps.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) {
                TextView t = old != null ? (TextView) old : new TextView(IconActivity.this);
                String app = apps.get(i);
                BitmapDrawable d = new BitmapDrawable(getResources(), IconStyle.render(IconActivity.this, app, labels.get(app)));
                d.setBounds(0, 0, dp(52), dp(52));
                t.setCompoundDrawables(null, d, null, null);
                t.setText(IconStyle.showLabel(IconStyle.get(IconActivity.this, app)) ? labels.get(app) : " ");
                t.setContentDescription(labels.get(app));
                t.setGravity(Gravity.CENTER);
                t.setMaxLines(1);
                t.setPadding(0, dp(8), 0, dp(8));
                return t;
            }
        };
        grid.setAdapter(adapter);
        grid.setOnItemClickListener((a, v, i, id) -> launch(apps.get(i)));
        grid.setOnItemLongClickListener((a, v, i, id) -> { edit(apps.get(i)); return true; });
        root.addView(grid);
        setContentView(root);
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("picking", picking);
    }
    @Override protected void onResume() {
        super.onResume();
        PackageManager pm = getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(found, new ResolveInfo.DisplayNameComparator(pm));
        apps.clear();
        for (ResolveInfo r : found) {
            String key = new ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString();
            apps.add(key);
            labels.put(key, r.loadLabel(pm).toString());
        }
        IconStyle.CACHE.evictAll();
        adapter.notifyDataSetChanged();
        String want = getIntent().getStringExtra("edit");
        if (want != null) { getIntent().removeExtra("edit"); edit(want); }
    }

    private void launch(String app) {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName.unflattenFromString(app))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (RuntimeException e) {
            Toast.makeText(this, "Can't open this app", Toast.LENGTH_SHORT).show();
        }
    }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private void button(ViewGroup parent, String text, Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        parent.addView(b);
    }
    private void pick(String[] items, IntConsumer use) {
        new AlertDialog.Builder(this).setItems(items, (d, i) -> use.accept(i)).show();
    }
    private void preset(int style) {
        int own = 0;
        for (String k : IconStyle.prefs(this).getAll().keySet()) if (k.contains("/")) own++;
        if (own == 0) { apply(style, false); return; }
        new AlertDialog.Builder(this).setMessage(own + " apps have their own settings.")
                .setPositiveButton("Keep them", (d, w) -> apply(style, false))
                .setNegativeButton("Replace all " + own, (d, w) -> apply(style, true))
                .setNeutralButton("Cancel", null).show();
    }
    private void apply(int style, boolean replace) {
        SharedPreferences.Editor e = IconStyle.prefs(this).edit();
        if (replace) e.clear();
        e.putString("preset", "{\"style\":" + style + "}").apply();
        adapter.notifyDataSetChanged();
    }
    private void change(String app, String key, Object value) {
        JSONObject o = IconStyle.get(this, app);
        try { o.put(key, value); } catch (JSONException e) { throw new IllegalStateException(e); }
        IconStyle.prefs(this).edit().putString(app, o.toString()).apply();
        refresh.run();
    }
    private void edit(String app) {
        LinearLayout box = column(), list = column();
        ImageView preview = new ImageView(this);
        TextView name = new TextView(this);
        name.setGravity(Gravity.CENTER);
        box.addView(preview, -1, dp(96));
        box.addView(name);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        box.addView(scroll);
        refresh = () -> {
            preview.setImageBitmap(IconStyle.render(this, app, labels.get(app)));
            name.setText(IconStyle.showLabel(IconStyle.get(this, app)) ? labels.get(app) : " ");
        };
        controls(list, app);
        refresh.run();
        new AlertDialog.Builder(this).setTitle(labels.get(app)).setView(box).setPositiveButton("Done", null)
                .setOnDismissListener(d -> adapter.notifyDataSetChanged()).show();
    }
    private void controls(LinearLayout list, String app) {
        list.removeAllViews();
        JSONObject o = IconStyle.get(this, app);
        int style = o.optInt("style");
        boolean tile = style >= 1 && style <= 4;
        button(list, "Style: " + IconStyle.STYLES[style], () -> pick(IconStyle.STYLES, n -> { change(app, "style", n); controls(list, app); }));
        if (tile) button(list, "Background colour", () -> ColorPick.show(this, c -> change(app, "bg", c)));
        button(list, style == 4 ? "Text colour" : "Icon tint", () -> ColorPick.show(this, c -> change(app, "tint", c)));
        button(list, "Remove tint", () -> change(app, "tint", 0));
        slider(list, app, "Transparency", "alpha", 0, 90, 0);
        slider(list, app, "Icon scale", "scale", 50, 100, 100);
        if (tile) {
            slider(list, app, "Blur intensity", "blur", 0, 100, style == 2 ? 60 : 0);
            slider(list, app, "Corner radius", "radius", 0, 50, 24);
        }
        button(list, "Show / hide label", () -> change(app, "label", !IconStyle.showLabel(IconStyle.get(this, app))));
        if (style == 4) button(list, "Initial / full name", () -> change(app, "full", !IconStyle.get(this, app).optBoolean("full")));
        else button(list, "Choose custom image", () -> {
            picking = app;
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1);
        });
        button(list, "Reset to original icon", () -> reset(list, app, "{}"));
        button(list, "Follow global preset", () -> reset(list, app, null));
    }
    private void reset(LinearLayout list, String app, String json) {
        IconStyle.image(this, app).delete();
        IconStyle.prefs(this).edit().putString(app, json).apply();
        controls(list, app);
        refresh.run();
    }
    private void slider(ViewGroup list, String app, String title, String key, int min, int max, int def) {
        TextView t = new TextView(this);
        t.setText(title);
        list.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgress(IconStyle.get(this, app).optInt(key, def));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar x, int v, boolean user) { if (user) change(app, key, v); }
            public void onStartTrackingTouch(SeekBar x) {}
            public void onStopTrackingTouch(SeekBar x) {}
        });
        list.addView(s);
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null || picking == null) return;
        try (OutputStream out = new FileOutputStream(IconStyle.image(this, picking))) {
            Bitmap b = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), data.getData()), (dec, info, src) -> {
                float k = 144f / Math.min(info.getSize().getWidth(), info.getSize().getHeight());
                dec.setTargetSize(Math.max(144, Math.round(info.getSize().getWidth() * k)), Math.max(144, Math.round(info.getSize().getHeight() * k)));
                dec.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
            });
            Bitmap.createBitmap(b, (b.getWidth() - 144) / 2, (b.getHeight() - 144) / 2, 144, 144).compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException e) {
            Toast.makeText(this, "Could not read that image", Toast.LENGTH_SHORT).show();
            return;
        }
        change(picking, "custom", true);
        adapter.notifyDataSetChanged();
    }
}
