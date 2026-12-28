package com.j8glass.launcher.icons;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.widget.*;

public final class ColorPick {
    public static void show(Context c, java.util.function.IntConsumer use) {
        int[] v = {0, Color.WHITE, Color.BLACK, 0xFF3D7BFF, 0xFF20A68A, 0xFFE09A20, 0xFFD94F6B, 0xFF8A5CF0};
        String[] names = {"Custom hex code", "White", "Black", "Blue", "Green", "Amber", "Rose", "Violet"};
        new AlertDialog.Builder(c).setItems(names, (d, i) -> {
            if (i > 0) { use.accept(v[i]); return; }
            EditText e = new EditText(c);
            e.setHint("FF8800");
            new AlertDialog.Builder(c).setView(e).setPositiveButton("Use", (x, w) -> {
                try { use.accept(Color.parseColor("#" + e.getText().toString().trim().replace("#", ""))); }
                catch (IllegalArgumentException bad) { Toast.makeText(c, "Enter 6 hex digits", Toast.LENGTH_SHORT).show(); }
            }).show();
        }).show();
    }
}
