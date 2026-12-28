package com.j8glass.launcher.folder;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import com.j8glass.launcher.icons.IconStyle;
import java.util.*;
import org.json.*;

/** iOS-style App Library: apps grouped by the category each app declares. */
public class AppLibraryActivity extends Activity {
    @Override protected void onResume() {
        super.onResume();
        PackageManager pm = getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(found, new ResolveInfo.DisplayNameComparator(pm));
        Map<String, List<String>> groups = new TreeMap<>();
        Map<String, String> labels = new HashMap<>();
        for (ResolveInfo r : found) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            String key = new ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString();
            labels.put(key, r.loadLabel(pm).toString());
            groups.computeIfAbsent(category(r.activityInfo.applicationInfo), k -> new ArrayList<>()).add(key);
        }
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(2);
        int width = getResources().getDisplayMetrics().widthPixels / 2;
        for (Map.Entry<String, List<String>> g : groups.entrySet()) {
            JSONObject f = new JSONObject();
            try { f.put("name", g.getKey()).put("layout", 0).put("style", 1).put("alpha", 60); }
            catch (JSONException e) { throw new IllegalStateException(e); }
            FolderTile tile = new FolderTile(this);
            tile.f = f;
            for (String key : g.getValue()) if (tile.icons.size() < 4) tile.icons.add(IconStyle.render(this, key, labels.get(key)));
            tile.setOnClickListener(v -> open(g.getKey(), g.getValue(), labels));
            grid.addView(tile, new ViewGroup.LayoutParams(width, -2));
        }
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.addView(grid);
        setContentView(scroll);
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

    private void open(String title, List<String> apps, Map<String, String> labels) {
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        float d = getResources().getDisplayMetrics().density;
        for (String key : apps) {
            TextView t = new TextView(this);
            BitmapDrawable icon = new BitmapDrawable(getResources(), IconStyle.render(this, key, labels.get(key)));
            icon.setBounds(0, 0, (int) (48 * d), (int) (48 * d));
            t.setCompoundDrawables(null, icon, null, null);
            t.setText(labels.get(key));
            t.setTextColor(Color.WHITE);
            t.setGravity(Gravity.CENTER);
            t.setMaxLines(1);
            t.setPadding(0, (int) (8 * d), 0, (int) (8 * d));
            t.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(ComponentName.unflattenFromString(key)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) { Toast.makeText(this, "Can't open this app", Toast.LENGTH_SHORT).show(); }
            });
            g.addView(t, new ViewGroup.LayoutParams((int) (92 * d), -2));
        }
        ScrollView s = new ScrollView(this);
        s.addView(g);
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setTitle(title).setView(s).show();
    }
}
