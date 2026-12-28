package com.j8glass.launcher.core;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;

/** Versioned, additive state persistence. Legacy preference files remain readable. */
public final class LauncherStateStore {
    public static final int SCHEMA_VERSION = 2;
    private final Context context;
    private final SharedPreferences state;

    public LauncherStateStore(Context c) {
        context = c.getApplicationContext();
        state = context.getSharedPreferences("launcher_state", Context.MODE_PRIVATE);
        migrateLegacy();
    }

    public synchronized JSONObject read() {
        try { return new JSONObject(state.getString("document", "{}")); }
        catch (JSONException e) { return new JSONObject(); }
    }

    public synchronized void write(JSONObject document) {
        try { document.put("_schema", SCHEMA_VERSION); }
        catch (JSONException ignored) { }
        state.edit().putString("document", document.toString()).apply();
    }

    public synchronized void migrateLegacy() {
        int version = state.getInt("schema", 0);
        if (version >= SCHEMA_VERSION) return;
        JSONObject doc = read();
        try {
            doc.put("_schema", SCHEMA_VERSION);
            // Preserve existing preference namespaces rather than clearing or rewriting them.
            for (String name : new String[]{"clock", "folders", "icons", "home"}) {
                Map<String, ?> values = context.getSharedPreferences(name, Context.MODE_PRIVATE).getAll();
                JSONObject section = doc.optJSONObject(name);
                if (section == null) section = new JSONObject();
                for (Map.Entry<String, ?> e : values.entrySet()) {
                    if (!section.has(e.getKey())) section.put(e.getKey(), e.getValue());
                }
                doc.put(name, section);
            }
            state.edit().putString("document", doc.toString())
                    .putInt("schema", SCHEMA_VERSION).apply();
        } catch (JSONException ignored) { }
    }
}
