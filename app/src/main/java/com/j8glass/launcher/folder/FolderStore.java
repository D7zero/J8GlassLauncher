package com.j8glass.launcher.folder;

import android.content.*;
import java.util.*;
import org.json.*;

final class FolderStore {
    private final SharedPreferences p;
    JSONArray all;
    FolderStore(Context c) {
        p = c.getSharedPreferences("folders", Context.MODE_PRIVATE);
        String stored = p.getString("v2", null);
        if (stored == null) stored = p.getString("v1", "[]");
        try { all = new JSONArray(stored); } catch (JSONException e) { all = new JSONArray(); }
        // v2 is a compatible copy; old installs retain their original v1 value.
        if (!p.contains("v2")) save();
    }
    void save() { p.edit().putString("v2", all.toString()).putInt("schema", 2).apply(); }
    void set(JSONObject f, String key, Object value) {
        try { f.put(key, value); } catch (JSONException e) { throw new IllegalStateException(e); }
        save();
    }
    void create() {
        JSONObject f = new JSONObject();
        all.put(f);
        set(f, "name", "New folder");
    }
    void delete(JSONObject f) {
        for (int i = 0; i < all.length(); i++) if (all.opt(i) == f) { all.remove(i); break; }
        save();
    }
    static List<String> apps(JSONObject f) {
        List<String> out = new ArrayList<>();
        JSONArray a = f.optJSONArray("apps");
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }
    /** An app lives in one folder at most. A null target removes it. */
    void move(String app, JSONObject target) {
        for (int i = 0; i < all.length(); i++) {
            JSONObject f = all.optJSONObject(i);
            List<String> a = apps(f);
            if (a.remove(app)) set(f, "apps", new JSONArray(a));
        }
        if (target != null) {
            List<String> a = apps(target);
            a.add(app);
            set(target, "apps", new JSONArray(a));
        }
    }
}
