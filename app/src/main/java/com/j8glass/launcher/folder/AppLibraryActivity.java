package com.j8glass.launcher.folder;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.j8glass.launcher.icons.IconStyle;
import java.util.*;
import org.json.*;

/** App Library: your home folders first, then automatic categories. Cards work like large folders. */
public class AppLibraryActivity extends Activity {
    private final Map<String, String> labels = new HashMap<>();
    private final BroadcastReceiver changes = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { build(); }
    };

    @Override protected void onResume() {
        super.onResume();
        IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addDataScheme("package");
        registerReceiver(changes, filter);
        build();
    }
    @Override protected void onPause() {
        unregisterReceiver(changes);
        super.onPause();
    }

    private void build() {
        PackageManager pm = getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(found, new ResolveInfo.DisplayNameComparator(pm));
        labels.clear();
        Map<String, List<String>> auto = new TreeMap<>();
        for (ResolveInfo r : found) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            String key = new ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString();
            labels.put(key, r.loadLabel(pm).toString());
            auto.computeIfAbsent(category(r.activityInfo.applicationInfo), k -> new ArrayList<>()).add(key);
        }
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        int width = getResources().getDisplayMetrics().widthPixels / 2;
        try {
            JSONArray items = new JSONArray(getSharedPreferences("home", 0).getString("items", "[]"));
            for (int i = 0; i < items.length(); i++) {
                JSONObject o = items.getJSONObject(i);
                if (!o.optString("t").equals("folder")) continue;
                List<String> keys = new ArrayList<>();
                JSONArray apps = o.optJSONArray("apps");
                for (int n = 0; apps != null && n < apps.length(); n++)
                    if (labels.containsKey(apps.optString(n))) keys.add(apps.optString(n));
                grid.addView(card("★ " + o.optString("name"), keys, width), new ViewGroup.LayoutParams(width, -2));
            }
        } catch (JSONException ignored) { }
        for (Map.Entry<String, List<String>> g : auto.entrySet())
            grid.addView(card(g.getKey(), g.getValue(), width), new ViewGroup.LayoutParams(width, -2));
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(grid);
        setContentView(scroll);
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private ImageView icon(String key) {
        ImageView v = new ImageView(this);
        v.setImageBitmap(IconStyle.render(this, key, labels.get(key)));
        v.setPadding(dp(4), dp(4), dp(4), dp(4));
        v.setContentDescription(labels.get(key));
        return v;
    }
    /** Big icons launch directly; a small cluster (or the title) expands the folder. */
    private View card(String title, List<String> keys, int width) {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(2);
        GradientDrawable glass = new GradientDrawable();
        glass.setColor(0x66FFFFFF);
        glass.setCornerRadius(dp(28));
        g.setBackground(glass);
        g.setPadding(dp(8), dp(8), dp(8), dp(8));
        int cell = (width - dp(32)) / 2;
        for (int i = 0; i < Math.min(4, keys.size()); i++) {
            String key = keys.get(i);
            if (i == 3 && keys.size() > 4) {
                GridLayout mini = new GridLayout(this);
                mini.setColumnCount(2);
                for (int j = 3; j < Math.min(7, keys.size()); j++) mini.addView(icon(keys.get(j)), cell / 2, cell / 2);
                mini.setOnClickListener(v -> open(title, keys));
                g.addView(mini, cell, cell);
            } else {
                ImageView v = icon(key);
                v.setOnClickListener(x -> launch(key));
                g.addView(v, cell, cell);
            }
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, dp(10), 0, 0);
        box.addView(g, width - dp(16), width - dp(16));
        TextView name = new TextView(this);
        name.setText(title);
        name.setTextColor(Color.WHITE);
        name.setShadowLayer(4, 0, 2, Color.BLACK);
        name.setGravity(Gravity.CENTER);
        name.setOnClickListener(v -> open(title, keys));
        box.addView(name);
        return box;
    }

    private void launch(String key) {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName.unflattenFromString(key)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) { Toast.makeText(this, "Can't open this app", Toast.LENGTH_SHORT).show(); }
    }

    private static String category(ApplicationInfo a) {
        switch (a.category) {
            case ApplicationInfo.CATEGORY_GAME: return "Games";
            case ApplicationInfo.CATEGORY_AUDIO: return "Music";
            case ApplicationInfo.CATEGORY_VIDEO: return "Video";
            case ApplicationInfo.CATEGORY_IMAGE: return "Photos";
            case ApplicationInfo.CATEGORY_SOCIAL: return "Social";
            case ApplicationInfo.CATEGORY_NEWS: return "News";
            case ApplicationInfo.CATEGORY_MAPS: return "Maps";
            case ApplicationInfo.CATEGORY_PRODUCTIVITY: return "Productivity";
            default: return (a.flags & ApplicationInfo.FLAG_SYSTEM) != 0 ? "System" : "Other";
        }
    }

    private void open(String title, List<String> keys) {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        for (String key : keys) {
            TextView t = new TextView(this);
            BitmapDrawable d = new BitmapDrawable(getResources(), IconStyle.render(this, key, labels.get(key)));
            d.setBounds(0, 0, dp(48), dp(48));
            t.setCompoundDrawables(null, d, null, null);
            t.setText(labels.get(key));
            t.setTextColor(Color.WHITE);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(1);
            t.setPadding(0, dp(8), 0, dp(8));
            t.setOnClickListener(v -> launch(key));
            g.addView(t, new ViewGroup.LayoutParams(dp(92), -2));
        }
        ScrollView s = new ScrollView(this);
        s.addView(g);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title).setView(s).show();
    }
}
