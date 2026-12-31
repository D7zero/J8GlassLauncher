package com.j8glass.launcher;

import android.app.Activity;
import android.content.*;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.util.*;
import org.json.*;

/** Saves and restores launcher settings to a file the user picks. No permission needed. */
public class BackupActivity extends Activity {
    private static final String[] FILES = {"clock", "folders", "icons", "home"};

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setFitsSystemWindows(true);
        Button save = new Button(this), load = new Button(this);
        save.setText("Back up settings");
        load.setText("Restore settings");
        save.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "j8glass-backup.json"), 1));
        load.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2));
        root.addView(save);
        root.addView(load);
        setContentView(root);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK || data == null) return;
        try {
            if (code == 1) {
                JSONObject all = new JSONObject();
                for (String name : FILES) {
                    JSONObject o = new JSONObject();
                    for (Map.Entry<String, ?> e : getSharedPreferences(name, 0).getAll().entrySet()) o.put(e.getKey(), e.getValue());
                    all.put(name, o);
                }
                try (OutputStream out = getContentResolver().openOutputStream(data.getData(), "wt")) {
                    out.write(all.toString().getBytes("UTF-8"));
                }
            } else {
                JSONObject all;
                try (Scanner in = new Scanner(getContentResolver().openInputStream(data.getData()), "UTF-8")) {
                    all = new JSONObject(in.useDelimiter("\\A").next());
                }
                for (String name : FILES) all.getJSONObject(name);
                for (String name : FILES) {
                    JSONObject o = all.getJSONObject(name);
                    SharedPreferences.Editor edit = getSharedPreferences(name, 0).edit().clear();
                    for (Iterator<String> keys = o.keys(); keys.hasNext(); ) {
                        String k = keys.next();
                        Object v = o.get(k);
                        if (v instanceof Boolean) edit.putBoolean(k, (Boolean) v);
                        else if (v instanceof Integer) edit.putInt(k, (Integer) v);
                        else if (v instanceof String) edit.putString(k, (String) v);
                    }
                    edit.apply();
                }
            }
            Toast.makeText(this, code == 1 ? "Backup saved" : "Settings restored", Toast.LENGTH_SHORT).show();
        } catch (IOException | JSONException | RuntimeException e) {
            Toast.makeText(this, "That didn't work. Check the file.", Toast.LENGTH_LONG).show();
        }
    }
}
