package com.j8glass.launcher.drawer;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.j8glass.launcher.core.IconCacheManager;
import com.j8glass.launcher.core.LauncherRepository;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lightweight Android-10-compatible drawer. Search is debounced and filtering is in-memory. */
public final class AppDrawerActivity extends Activity implements LauncherRepository.Listener {
    private LauncherRepository repository;
    private IconCacheManager icons;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<LauncherRepository.AppEntry> visible = new ArrayList<>();
    private EditText search;
    private ListView list;
    private DrawerAdapter adapter;
    private Runnable pendingSearch;
    private List<LauncherRepository.AppEntry> all = new ArrayList<>();

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        repository = new LauncherRepository(this);
        icons = new IconCacheManager(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(8), dp(8));
        root.setBackgroundColor(0xF20D111A);

        search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(0xFFFFFFFF);
        search.setHintTextColor(0xFF9AA4B2);
        search.setHint("Search apps and folders");
        search.setPadding(dp(14), dp(8), dp(14), dp(8));
        root.addView(search, new LinearLayout.LayoutParams(-1, dp(48)));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        list = new ListView(this);
        list.setDivider(null);
        list.setCacheColorHint(0x00000000);
        adapter = new DrawerAdapter();
        list.setAdapter(adapter);
        body.addView(list, new LinearLayout.LayoutParams(0, -1, 1));

        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER);
        for (char c = 'A'; c <= 'Z'; c++) {
            final String letter = String.valueOf(c);
            TextView t = new TextView(this);
            t.setText(letter);
            t.setTextSize(9);
            t.setTextColor(0xFFB9C4D2);
            t.setGravity(Gravity.CENTER);
            rail.addView(t, new LinearLayout.LayoutParams(dp(20), 0, 1));
            t.setOnClickListener(v -> jumpTo(letter));
        }
        body.addView(rail, new LinearLayout.LayoutParams(dp(22), -1));
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int st, int before, int count) {
                if (pendingSearch != null) handler.removeCallbacks(pendingSearch);
                final String q = s.toString();
                pendingSearch = () -> filter(q);
                handler.postDelayed(pendingSearch, 120);
            }
            @Override public void afterTextChanged(android.text.Editable e) { }
        });
        list.setOnItemClickListener((parent, view, position, id) -> repository.launch(visible.get(position)));
        list.setOnItemLongClickListener((parent, view, position, id) -> {
            showActions(visible.get(position));
            return true;
        });
    }

    @Override protected void onStart() {
        super.onStart();
        repository.addListener(this);
        repository.start();
        all = repository.getApps();
        filter(search == null ? "" : search.getText().toString());
    }
    @Override protected void onStop() {
        repository.removeListener(this);
        repository.stop();
        super.onStop();
    }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        icons.shutdown();
        super.onDestroy();
    }

    @Override public void onAppsChanged(List<LauncherRepository.AppEntry> apps) {
        all = apps;
        filter(search.getText().toString());
    }

    private void filter(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        visible.clear();
        for (LauncherRepository.AppEntry app : all) {
            if (isHidden(app)) continue;
            if (q.isEmpty() || app.label.toLowerCase(Locale.ROOT).contains(q)
                    || app.packageName.toLowerCase(Locale.ROOT).contains(q)
                    || app.component.getClassName().toLowerCase(Locale.ROOT).contains(q)) {
                visible.add(app);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private boolean isHidden(LauncherRepository.AppEntry app) {
        JSONArray a;
        try { a = getSharedPreferences("home", MODE_PRIVATE).getString("hidden_apps", "[]").isEmpty()
                ? new JSONArray() : new JSONArray(getSharedPreferences("home", MODE_PRIVATE).getString("hidden_apps", "[]")); }
        catch (JSONException e) { return false; }
        for (int i = 0; i < a.length(); i++) if (app.key().equals(a.optString(i))) return true;
        return false;
    }

    private void showActions(LauncherRepository.AppEntry app) {
        String[] actions = {"App info", "Pin to home (save)", "Hide app", "Uninstall"};
        new android.app.AlertDialog.Builder(this).setTitle(app.label).setItems(actions, (d, which) -> {
            if (which == 0) repository.showAppInfo(app);
            else if (which == 1) {
                SharedPreferences p = getSharedPreferences("home", MODE_PRIVATE);
                JSONArray a;
                try { a = new JSONArray(p.getString("pinned_apps", "[]")); } catch (JSONException e) { a = new JSONArray(); }
                if (!contains(a, app.key())) a.put(app.key());
                p.edit().putString("pinned_apps", a.toString()).apply();
                Toast.makeText(this, "Saved to pinned apps. Home integration is the next step.", Toast.LENGTH_SHORT).show();
            } else if (which == 2) {
                SharedPreferences p = getSharedPreferences("home", MODE_PRIVATE);
                JSONArray a;
                try { a = new JSONArray(p.getString("hidden_apps", "[]")); } catch (JSONException e) { a = new JSONArray(); }
                if (!contains(a, app.key())) a.put(app.key());
                p.edit().putString("hidden_apps", a.toString()).apply();
                filter(search.getText().toString());
            } else {
                try {
                    Intent i = new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.packageName));
                    startActivity(i);
                } catch (RuntimeException e) {
                    Toast.makeText(this, "Uninstall is unavailable for this app.", Toast.LENGTH_SHORT).show();
                }
            }
        }).show();
    }
    private static boolean contains(JSONArray a, String s) {
        for (int i = 0; i < a.length(); i++) if (s.equals(a.optString(i))) return true;
        return false;
    }

    private void jumpTo(String letter) {
        for (int i = 0; i < visible.size(); i++) {
            if (visible.get(i).label.toUpperCase(Locale.ROOT).startsWith(letter)) {
                list.setSelection(i);
                return;
            }
        }
    }
    private int dp(float v) { return (int) (v * getResources().getDisplayMetrics().density + .5f); }

    private final class DrawerAdapter extends BaseAdapter {
        @Override public int getCount() { return visible.size(); }
        @Override public Object getItem(int p) { return visible.get(p); }
        @Override public long getItemId(int p) { return visible.get(p).key().hashCode(); }
        @Override public View getView(int position, View convert, ViewGroup parent) {
            Row row;
            if (convert == null) {
                LinearLayout line = new LinearLayout(AppDrawerActivity.this);
                line.setGravity(Gravity.CENTER_VERTICAL);
                line.setPadding(dp(8), dp(5), dp(8), dp(5));
                ImageView image = new ImageView(AppDrawerActivity.this);
                line.addView(image, new LinearLayout.LayoutParams(dp(42), dp(42)));
                TextView label = new TextView(AppDrawerActivity.this);
                label.setTextColor(0xFFF4F6FA);
                label.setTextSize(15);
                label.setPadding(dp(14), 0, 0, 0);
                line.addView(label, new LinearLayout.LayoutParams(0, dp(48), 1));
                row = new Row(image, label);
                line.setTag(row);
                convert = line;
            } else row = (Row) convert.getTag();
            LauncherRepository.AppEntry app = visible.get(position);
            row.label.setText(app.label);
            icons.load(app.component, app.user, row.icon, dp(42));
            return convert;
        }
    }
    private static final class Row {
        final ImageView icon;
        final TextView label;
        Row(ImageView i, TextView t) { icon = i; label = t; }
    }
}
