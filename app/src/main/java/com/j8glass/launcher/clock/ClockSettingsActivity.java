package com.j8glass.launcher.clock;

import android.app.*;
import android.app.role.RoleManager;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import com.j8glass.launcher.icons.ColorPick;
import java.io.*;
import java.nio.file.*;

public class ClockSettingsActivity extends Activity {
    private SharedPreferences s;
    private ClockView clock;
    private LinearLayout list;
    private TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        s = getSharedPreferences("clock", MODE_PRIVATE);
        LinearLayout root = column();
        root.setBackgroundColor(0xFF27324A);
        root.setFitsSystemWindows(true);
        clock = new ClockView(this);
        root.addView(clock, -1, (int) (220 * getResources().getDisplayMetrics().density));
        list = column();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        root.addView(scroll, -1, -1);
        setContentView(root);

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        list.addView(status);
        button("Set as Default Launcher", this::setHome);
        button("Open system Home settings", this::homeSettings);
        button("Analogue / Digital", () -> { save("analog", !s.getBoolean("analog", false)); recreate(); });
        button("Style gallery", this::gallery);
        button("Colour", () -> ColorPick.show(this, c -> save("color", c)));
        button("Gradient second colour", () -> ColorPick.show(this, c -> save("color2", c)));
        button("Remove gradient", () -> save("color2", 0));
        button("Date format", () -> choose(new String[]{"Fri, 18 Dec","18/12/2026","18 December 2026","Hide date"}, i -> save("date", i)));
        button("12 / 24 hour (digital)", () -> save("h24", !s.getBoolean("h24", android.text.format.DateFormat.is24HourFormat(this))));
        button("Horizontal position", () -> choose(new String[]{"Left","Centre","Right"}, i -> save("alignX", i)));
        button("Vertical position", () -> choose(new String[]{"Top","Middle","Bottom"}, i -> save("alignY", i)));
        button("Choose custom font (.ttf / .otf)", () -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 2));
        slider("Size", "size", 30, 100, 70);
        slider("Weight", "weight", 0, 100, 0);
        slider("Spacing", "spacing", 0, 100, 0);
        slider("Background opacity", "bg", 0, 100, 0);
        slider("Clock transparency", "fade", 0, 90, 0);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    private void button(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        list.addView(b);
    }
    private void slider(String label, String key, int min, int max, int def) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(Color.WHITE);
        list.addView(t);
        SeekBar bar = new SeekBar(this);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(s.getInt(pre() + key, def));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar x, int v, boolean user) { if (user) save(key, v); }
            public void onStartTrackingTouch(SeekBar x) {}
            public void onStopTrackingTouch(SeekBar x) {}
        });
        list.addView(bar);
    }
    private interface Pick { void at(int i); }
    private void choose(String[] items, Pick pick) {
        new AlertDialog.Builder(this).setItems(items, (d, i) -> pick.at(i)).show();
    }
    private void save(String key, int v) { s.edit().putInt(pre() + key, v).apply(); clock.restart(); }
    private void save(String key, boolean v) { s.edit().putBoolean(key, v).apply(); clock.restart(); }

    private String pre() { return s.getBoolean("analog", false) ? "a_" : "d_"; }
    private void gallery() {
        boolean analog = s.getBoolean("analog", false);
        float dp = getResources().getDisplayMetrics().density;
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        ScrollView sc = new ScrollView(this);
        sc.addView(g);
        AlertDialog d = new AlertDialog.Builder(this).setView(sc).create();
        for (int i = 0; i < 15; i++) {
            int n = i;
            LinearLayout cell = column();
            ClockView v = new ClockView(this);
            v.preview(i, analog);
            cell.addView(v, (int) (96 * dp), (int) (80 * dp));
            TextView t = new TextView(this);
            t.setText((analog ? ClockView.ANALOG : ClockView.DIGITAL)[i]);
            t.setGravity(android.view.Gravity.CENTER);
            cell.addView(t, (int) (96 * dp), -2);
            cell.setOnClickListener(x -> { save("style", n); d.dismiss(); });
            g.addView(cell);
        }
        d.show();
    }
    private boolean isHome() { return getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_HOME); }
    private void setHome() {
        RoleManager r = getSystemService(RoleManager.class);
        if (r.isRoleAvailable(RoleManager.ROLE_HOME) && !isHome())
            startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_HOME), 1);
        else homeSettings();
    }
    private void homeSettings() {
        try { startActivity(new Intent(Settings.ACTION_HOME_SETTINGS)); }
        catch (ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
    }
    @Override protected void onResume() {
        super.onResume();
        status.setText(isHome() ? "J8 Glass Launcher is your default Home app" : "J8 Glass Launcher is not your default Home app");
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code != 2 || result != RESULT_OK || data == null) return;
        File tmp = new File(getFilesDir(), "font.tmp");
        try (InputStream in = getContentResolver().openInputStream(data.getData())) {
            Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Typeface.createFromFile(tmp);
            if (!tmp.renameTo(new File(getFilesDir(), "clock.ttf"))) throw new IOException();
            save("analog", false);
            save("style", 14);
            recreate();
        } catch (IOException | RuntimeException e) {
            Toast.makeText(this, "Could not load that font. Pick a .ttf or .otf file.", Toast.LENGTH_LONG).show();
        }
    }
}
