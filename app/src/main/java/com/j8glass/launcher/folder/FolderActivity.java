package com.j8glass.launcher.folder;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.text.*;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import java.util.*;
import org.json.JSONObject;

public class FolderActivity extends Activity {
    private FolderStore store;
    private GridLayout grid;
    private final Map<String, String> labels = new LinkedHashMap<>();
    private final Map<String, Bitmap> cache = new HashMap<>();
    private interface Pick { void at(int i); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new FolderStore(this);
        LinearLayout root = column();
        root.setFitsSystemWindows(true);
        button(root, "New folder", () -> { store.create(); render(); });
        grid = new GridLayout(this);
        grid.setColumnCount(3);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(grid);
        scroll.setOnScrollChangeListener((v, a, c, d, e) -> {
            for (int i = 0; i < grid.getChildCount(); i++) grid.getChildAt(i).invalidate();
        });
        root.addView(scroll);
        setContentView(root);
        String perm = android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{perm}, 1);
    }

    @Override protected void onResume() {
        super.onResume();
        PackageManager pm = getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(found, new ResolveInfo.DisplayNameComparator(pm));
        labels.clear();
        cache.clear();
        for (ResolveInfo r : found)
            labels.put(new ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString(), r.loadLabel(pm).toString());
        loadWall();
        render();
    }

    private void loadWall() {
        try {
            Drawable d = WallpaperManager.getInstance(this).getDrawable();
            DisplayMetrics m = getResources().getDisplayMetrics();
            Bitmap b = Bitmap.createBitmap(m.widthPixels / 2, m.heightPixels / 2, Bitmap.Config.ARGB_8888);
            float s = Math.max(b.getWidth() / (float) d.getIntrinsicWidth(), b.getHeight() / (float) d.getIntrinsicHeight());
            int w = (int) (d.getIntrinsicWidth() * s), h = (int) (d.getIntrinsicHeight() * s);
            d.setBounds((b.getWidth() - w) / 2, (b.getHeight() - h) / 2, (b.getWidth() + w) / 2, (b.getHeight() + h) / 2);
            d.draw(new Canvas(b));
            FolderTile.setWall(b);
            getWindow().setBackgroundDrawable(new BitmapDrawable(getResources(), b));
        } catch (RuntimeException e) {
            FolderTile.setWall(null);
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
    private void pick(String title, String[] items, Pick pick) {
        new AlertDialog.Builder(this).setTitle(title).setItems(items, (d, i) -> pick.at(i)).show();
    }
    private Bitmap icon(String key) {
        return cache.computeIfAbsent(key, k -> {
            Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            try {
                Drawable d = getPackageManager().getActivityIcon(ComponentName.unflattenFromString(k));
                d.setBounds(0, 0, 96, 96);
                d.draw(new Canvas(b));
            } catch (PackageManager.NameNotFoundException ignored) { }
            return b;
        });
    }
    private List<String> installed(JSONObject f) {
        List<String> a = FolderStore.apps(f);
        a.retainAll(labels.keySet());
        return a;
    }
    private FolderTile tile(JSONObject f) {
        FolderTile t = new FolderTile(this);
        t.f = f;
        for (String app : installed(f)) if (t.icons.size() < 16) t.icons.add(icon(app));
        return t;
    }
    private void render() {
        grid.removeAllViews();
        int w = getResources().getDisplayMetrics().widthPixels / 3;
        for (int i = 0; i < store.all.length(); i++) {
            JSONObject f = store.all.optJSONObject(i);
            FolderTile t = tile(f);
            t.setOnClickListener(v -> open(f));
            t.setOnLongClickListener(v -> { menu(f); return true; });
            grid.addView(t, new ViewGroup.LayoutParams(w, -2));
        }
    }
    private void menu(JSONObject f) {
        pick(f.optString("name"), new String[]{"Customise", "Add apps", "Delete folder"}, i -> {
            if (i == 0) edit(f);
            else if (i == 1) add(f);
            else new AlertDialog.Builder(this).setMessage("Delete this folder? Its apps stay installed.")
                    .setPositiveButton("Delete", (d, w) -> { store.delete(f); render(); })
                    .setNegativeButton("Cancel", null).show();
        });
    }
    private void add(JSONObject f) {
        List<String> keys = new ArrayList<>(labels.keySet());
        keys.removeAll(FolderStore.apps(f));
        String[] names = new String[keys.size()];
        for (int i = 0; i < names.length; i++) names[i] = labels.get(keys.get(i));
        boolean[] on = new boolean[names.length];
        new AlertDialog.Builder(this).setTitle("Add apps").setMultiChoiceItems(names, on, (d, i, v) -> on[i] = v)
                .setPositiveButton("Add", (d, w) -> {
                    for (int i = 0; i < on.length; i++) if (on[i]) store.move(keys.get(i), f);
                    render();
                }).setNegativeButton("Cancel", null).show();
    }
    private void open(JSONObject f) {
        List<String> apps = installed(f);
        GridView g = new GridView(this);
        g.setNumColumns(4);
        g.setAdapter(new ArrayAdapter<String>(this, 0, apps) {
            @Override public View getView(int i, View old, ViewGroup parent) {
                TextView t = old != null ? (TextView) old : new TextView(getContext());
                Drawable d = new BitmapDrawable(getResources(), icon(apps.get(i)));
                d.setBounds(0, 0, dp(46), dp(46));
                t.setCompoundDrawables(null, d, null, null);
                t.setText(labels.get(apps.get(i)));
                t.setGravity(Gravity.CENTER);
                t.setMaxLines(1);
                t.setEllipsize(TextUtils.TruncateAt.END);
                t.setPadding(0, dp(8), 0, dp(8));
                return t;
            }
        });
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(f.optString("name") + (apps.isEmpty() ? " (empty)" : ""))
                .setView(g).setPositiveButton("Add apps", (d, w) -> add(f)).create();
        g.setOnItemClickListener((a, v, i, id) -> {
            try { startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName.unflattenFromString(apps.get(i)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)); }
            catch (RuntimeException e) { Toast.makeText(this, "Can't open this app", Toast.LENGTH_SHORT).show(); }
            dialog.dismiss();
        });
        g.setOnItemLongClickListener((a, v, i, id) -> {
            List<JSONObject> targets = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (int n = 0; n < store.all.length(); n++) {
                JSONObject other = store.all.optJSONObject(n);
                if (other != f) { targets.add(other); names.add("Move to " + other.optString("name")); }
            }
            names.add("Remove from folder");
            pick(labels.get(apps.get(i)), names.toArray(new String[0]), n -> {
                store.move(apps.get(i), n < targets.size() ? targets.get(n) : null);
                dialog.dismiss();
                render();
                open(f);
            });
            return true;
        });
        dialog.show();
        View v = dialog.getWindow().getDecorView();
        v.setScaleX(.9f);
        v.setScaleY(.9f);
        v.setAlpha(0);
        v.animate().scaleX(1).scaleY(1).alpha(1).setDuration(160).start();
    }

    private void edit(JSONObject f) {
        LinearLayout box = column(), list = column();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        FolderTile preview = tile(f);
        box.addView(preview, dp(140), -2);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        box.addView(scroll, -1, -2);
        EditText name = new EditText(this);
        name.setSingleLine();
        name.setText(f.optString("name"));
        name.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { store.set(f, "name", s.toString()); preview.invalidate(); }
        });
        list.addView(name);
        int[] colors = {0xFF6C7A96, 0xFF3D7BFF, 0xFF20A68A, 0xFFE09A20, 0xFFD94F6B, 0xFF8A5CF0};
        choice(list, "Colour", new String[]{"Slate", "Blue", "Green", "Amber", "Rose", "Violet"}, i -> change(f, preview, "color", colors[i]));
        choice(list, "Glass style", new String[]{"Liquid", "Frosted", "Dark", "Light", "Coloured", "Solid"}, i -> change(f, preview, "style", i));
        choice(list, "Preview layout", new String[]{"2×2", "3×3", "4×4", "Stacked"}, i -> change(f, preview, "layout", i));
        slider(list, f, preview, "Blur", "blur", 0, 100, 50);
        slider(list, f, preview, "Transparency", "alpha", 0, 100, 50);
        slider(list, f, preview, "Corner radius", "radius", 0, 50, 24);
        slider(list, f, preview, "Icon size", "icon", 50, 100, 85);
        slider(list, f, preview, "Spacing", "gap", 0, 10, 3);
        new AlertDialog.Builder(this).setView(box).setPositiveButton("Done", null)
                .setOnDismissListener(d -> render()).show();
    }
    private void choice(ViewGroup list, String title, String[] items, Pick pick) {
        button(list, title, () -> pick(title, items, pick));
    }
    private void change(JSONObject f, View preview, String key, int value) {
        store.set(f, key, value);
        preview.invalidate();
    }
    private void slider(ViewGroup list, JSONObject f, View preview, String title, String key, int min, int max, int def) {
        TextView t = new TextView(this);
        t.setText(title);
        list.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgress(f.optInt(key, def));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar x, int v, boolean user) { if (user) change(f, preview, key, v); }
            public void onStartTrackingTouch(SeekBar x) {}
            public void onStopTrackingTouch(SeekBar x) {}
        });
        list.addView(s);
    }
}
