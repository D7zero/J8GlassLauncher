package com.j8glass.launcher;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.view.animation.*;
import android.widget.*;
import com.j8glass.launcher.clock.*;
import com.j8glass.launcher.folder.*;
import com.j8glass.launcher.icons.*;
import java.util.*;
import java.util.function.IntConsumer;
import org.json.*;

/** Home screen: pages, drag and drop, widgets, expandable folders, app drawer, gestures. */
public class MainActivity extends Activity {
    private int COLS = 4, ROWS = 6;
    private static final int PAGES = 6, BIND = 1, CONFIG = 2, PHOTO = 3;
    private final List<String> all = new ArrayList<>(), rows = new ArrayList<>();
    private final Map<String, String> labels = new HashMap<>();
    private final Page[] pages = new Page[PAGES];
    private SharedPreferences prefs;
    private JSONArray items;
    private AppWidgetHost host;
    private AppWidgetManager widgets;
    private AppWidgetProviderInfo pending;
    private int pendingId;
    private FrameLayout root;
    private Pager pager;
    private LinearLayout drawer;
    private View overlay;
    private EditText search;
    private GridView list;
    private ListView gallery;
    private BaseAdapter shelf;
    private TextView tabApps, tabWidgets;
    private final List<AppWidgetProviderInfo> shown = new ArrayList<>();
    private MusicCard music;
    private Bitmap fx;
    private float[] dragFrom;
    private boolean dragging, flipped;
    private long flipAt;
    private BaseAdapter adapter;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("home", 0);
        host = new AppWidgetHost(this, 1024);
        widgets = AppWidgetManager.getInstance(this);
        root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        pager = new Pager(this);
        LinearLayout strip = new LinearLayout(this);
        for (int i = 0; i < PAGES; i++) strip.addView(pages[i] = new Page(i), getResources().getDisplayMetrics().widthPixels, -1);
        pager.addView(strip, -2, -1);
        pager.setFillViewport(true);
        pager.setHorizontalScrollBarEnabled(false);
        root.addView(pager);
        music = new MusicCard(this);
        music.setForeground(new Glass(dp(1), dp(30), 0));
        buildDrawer();
        setContentView(root);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        String perm = android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{perm}, 9);
    }
    @Override protected void onStart() { super.onStart(); host.startListening(); }
    @Override protected void onStop() { super.onStop(); host.stopListening(); }

    @Override protected void onResume() {
        super.onResume();
        PackageManager pm = getPackageManager();
        List<ResolveInfo> found = pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0);
        Collections.sort(found, new ResolveInfo.DisplayNameComparator(pm));
        all.clear();
        for (ResolveInfo r : found) {
            if (r.activityInfo.packageName.equals(getPackageName())) continue;
            String key = new ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString();
            all.add(key);
            labels.put(key, r.loadLabel(pm).toString());
        }
        labels.keySet().retainAll(all);
        try { items = new JSONArray(prefs.getString("items", "[]")); } catch (JSONException e) { items = new JSONArray(); }
        if (!prefs.contains("left")) {  // page 0 is now the left page
            if (!prefs.contains("items")) firstLayout();
            else for (int i = 0; i < items.length(); i++) put(items.optJSONObject(i), "p", items.optJSONObject(i).optInt("p") + 1);
            place(item("music", 4, 3), 0, 0, 0);
            prefs.edit().putBoolean("left", true).apply();
            save();
        }
        COLS = prefs.getInt("cols", 4);
        ROWS = prefs.getInt("rows", 6);
        fx = null;
        render();
        paintHome();
        filter();
    }

    private void firstLayout() {
        place(item("clock", 4, 2), 1, 0, 0);
        List<String> google = new ArrayList<>();
        for (String k : all) if (k.startsWith("com.google.") && google.size() < 9) google.add(k);
        if (google.size() > 1) place(put(put(item("folder", 2, 2), "name", "Google"), "apps", new JSONArray(google)), 1, 0, 2);
        String[] wanted = {"com.samsung.android.dialer/", "com.samsung.android.messaging/", "com.android.chrome/", "com.sec.android.app.camera/",
                "com.google.android.youtube/", "com.whatsapp/", "com.android.vending/", "com.sec.android.gallery3d/"};
        int n = 0;
        for (String w : wanted) for (String k : all) if (k.startsWith(w) && n < 8) {
            place(put(item("app", 1, 1), "app", k), 1, n % 4, 5 - n / 4);
            n++;
            break;
        }
        save();
    }

    // ---- item storage ----
    private static JSONObject put(JSONObject o, String k, Object v) {
        try { return o.put(k, v); } catch (JSONException e) { throw new IllegalStateException(e); }
    }
    private static JSONObject item(String type, int w, int h) { return put(put(put(new JSONObject(), "t", type), "w", w), "h", h); }
    private static List<String> apps(JSONObject o) {
        List<String> out = new ArrayList<>();
        JSONArray a = o.optJSONArray("apps");
        for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i));
        return out;
    }
    private void place(JSONObject o, int p, int x, int y) { put(put(put(o, "p", p), "x", x), "y", y); items.put(o); }
    private void save() { prefs.edit().putString("items", items.toString()).apply(); }
    private void remove(JSONObject o) {
        for (int i = 0; i < items.length(); i++) if (items.opt(i) == o) { items.remove(i); return; }
    }
    private boolean free(int p, double x, double y, int w, int h, JSONObject except) {
        if (x < 0 || y < 0 || x + w > COLS || y + h > ROWS) return false;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o != except && o.optInt("p") == p && x < o.optDouble("x") + o.optInt("w") && o.optDouble("x") < x + w
                    && y < o.optDouble("y") + o.optInt("h") && o.optDouble("y") < y + h) return false;
        }
        return true;
    }
    private boolean findSpace(JSONObject o, int p) {
        for (int y = 0; y < ROWS; y++) for (int x = 0; x < COLS; x++)
            if (free(p, x, y, o.optInt("w"), o.optInt("h"), o)) { put(put(put(o, "p", p), "x", x), "y", y); return true; }
        return false;
    }
    private boolean add(JSONObject o) {
        for (int i = 0; i < PAGES; i++) {
            int p = (pager.page + i) % PAGES;
            if (findSpace(o, p)) { items.put(o); save(); render(); pager.go(p); return true; }
        }
        toast("Home screen is full");
        return false;
    }

    // ---- drawing ----
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
    private void pick(String title, String[] names, IntConsumer use) {
        new AlertDialog.Builder(this).setTitle(title).setItems(names, (d, i) -> use.accept(i)).show();
    }
    private Drawable glass(int style) {
        if (style == 0) return new ColorDrawable(0);
        if (style == 1) return new Glass(dp(1), dp(26), (10 + prefs.getInt("tint", 30) * 16 / 10) << 24 | 0xFFFFFF);
        int[] c = style == 1 ? new int[]{0x70FFFFFF, 0x18FFFFFF, 0x38FFFFFF} : style == 2 ? new int[]{0xA0FFFFFF, 0x80FFFFFF} : new int[]{0xB0101018, 0x80101018};
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, c);
        g.setCornerRadius(dp(26));
        g.setStroke(dp(1), 0x66FFFFFF);
        return g;
    }
    private Drawable blurred() {
        try {
            if (fx == null) fx = effect(prefs.getInt("fx", 0), prefs.getInt("blur", 60), getResources().getDisplayMetrics().widthPixels / 2, getResources().getDisplayMetrics().heightPixels / 2);
            BitmapDrawable out = new BitmapDrawable(getResources(), fx);
            out.setColorFilter(0x33000000, PorterDuff.Mode.SRC_ATOP);
            return out;
        } catch (RuntimeException e) { return new ColorDrawable(0xE6101426); }
    }
    private Bitmap effect(int kind, int amount, int w, int h) {
        Drawable d = WallpaperManager.getInstance(this).getDrawable();
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, w, h);
        d.draw(new Canvas(b));
        int div = 1 + amount / 8;
        b = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(b, w / div, h / div, true), w, h, true);
        if (kind == 0) return b;
        int[] in = new int[w * h], out = new int[w * h];
        b.getPixels(in, 0, w, 0, 0, w, h);
        Random random = new Random(7);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int sx = x, sy = y;
            if (kind == 1) { sx += (int) (9 * Math.sin(y / 17.0 + x / 41.0)); sy += (int) (9 * Math.sin(x / 23.0 + y / 53.0)); }
            else if (kind == 2) sx += x % 28 - 14;
            else { sx += random.nextInt(9) - 4; sy += random.nextInt(9) - 4; }
            int c = in[Math.max(0, Math.min(h - 1, sy)) * w + Math.max(0, Math.min(w - 1, sx))];
            out[y * w + x] = kind == 2 && x % 28 < 2 ? c | 0x505050 : c;
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
    }
    private TextView appView(String key, int size) {
        TextView t = new TextView(this);
        BitmapDrawable d = new BitmapDrawable(getResources(), IconStyle.render(this, key, labels.get(key)));
        d.setBounds(0, 0, dp(size), dp(size));
        t.setCompoundDrawables(null, d, null, null);
        t.setText(IconStyle.showLabel(IconStyle.get(this, key)) ? labels.get(key) : "");
        t.setTextColor(Color.WHITE);
        t.setTextSize(12);
        t.setShadowLayer(4, 0, 2, Color.BLACK);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }
    private void render() {
        for (Page p : pages) p.removeAllViews();
        showPages();

        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            View v = view(o);
            if (v == null) continue;
            Cell c = new Cell(o);
            c.addView(v, -1, -1);
            pages[o.optInt("p")].addView(c);
        }
        paintLeft();
    }
    private void showPages() {
        int last = 1;
        for (int i = 0; i < items.length(); i++) last = Math.max(last, items.optJSONObject(i).optInt("p"));
        if (dragging) last++;
        for (int i = 0; i < PAGES; i++) pages[i].setVisibility(i <= last ? View.VISIBLE : View.GONE);
    }
    private ImageView folderIcon(String key) {
        ImageView icon = new ImageView(this);
        icon.setImageBitmap(IconStyle.render(this, key, labels.get(key)));
        icon.setPadding(dp(4), dp(4), dp(4), dp(4));
        return icon;
    }
    private View cellFor(JSONObject o) {
        for (Page p : pages) for (int i = 0; i < p.getChildCount(); i++) if (p.getChildAt(i).getTag() == o) return p.getChildAt(i);
        return null;
    }
    private View view(JSONObject o) {
        String type = o.optString("t");
        int cw = getResources().getDisplayMetrics().widthPixels / COLS, w = o.optInt("w"), h = o.optInt("h");
        if (type.equals("app")) {
            if (!labels.containsKey(o.optString("app"))) return null;
            TextView t = appView(o.optString("app"), prefs.getInt("icon", 52));
            if (!prefs.getBoolean("names", true)) t.setText("");
            return t;
        }
        if (type.equals("music")) {
            if (music.getParent() != null) ((ViewGroup) music.getParent()).removeView(music);
            return music;
        }
        if (type.equals("clock")) return new ClockView(this);
        if (type.equals("widget")) {
            AppWidgetProviderInfo info = widgets.getAppWidgetInfo(o.optInt("id"));
            if (info == null) return null;
            AppWidgetHostView v = host.createView(this, o.optInt("id"), info);
            float dens = getResources().getDisplayMetrics().density;
            int wd = (int) (w * cw / dens), hd = (int) (h * cw * 1.1f / dens);
            v.updateAppWidgetSize(null, wd, hd, wd, hd);
            final int radius = dp(o.optInt("round"));
            v.setOutlineProvider(new ViewOutlineProvider() {
                @Override public void getOutline(View view, Outline out) { out.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius); }
            });
            v.setClipToOutline(radius > 0);
            v.setAlpha(1 - o.optInt("fade") / 100f);
            return v;
        }
        boolean big = w > 1 || h > 1;
        int cols = w > h ? Math.min(4, w) : 2, lines = h == 1 && w > 1 ? 1 : h > w ? 4 : 2;
        int row = pages[0].getHeight() > 0 ? pages[0].getHeight() / ROWS : (int) (cw * 1.1f);
        int cell = Math.min(dp(120), Math.min((w * cw - dp(20)) / cols, (h * row - dp(30)) / lines));
        GridLayout g = new GridLayout(this);
        g.setColumnCount(cols);
        List<String> keys = apps(o);
        keys.retainAll(labels.keySet());
        int slots = cols * lines;
        for (int i = 0; i < Math.min(slots, keys.size()); i++) {
            if (big && i == slots - 1 && keys.size() > slots) {
                GridLayout mini = new GridLayout(this);
                mini.setColumnCount(2);
                for (int j = i; j < Math.min(i + 4, keys.size()); j++) mini.addView(folderIcon(keys.get(j)), cell / 2, cell / 2);
                g.addView(mini, cell, cell);
            } else {
                String key = keys.get(i);
                ImageView icon = folderIcon(key);
                if (big) icon.setOnClickListener(v -> launch(key));
                g.addView(icon, cell, cell);
            }
        }
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.addView(g, -2, -2);
        TextView name = new TextView(this);
        name.setText(o.optString("name"));
        name.setTextColor(Color.WHITE);
        name.setTextSize(11);
        name.setGravity(Gravity.CENTER);
        col.addView(name);
        return col;
    }

    /** One item on the home grid: press bounce, tap, long-press to drag. */
    private class Cell extends FrameLayout {
        private final JSONObject o;
        private boolean held;
        private float downX, downY;
        private final GestureDetector press;
        Cell(JSONObject o) {
            super(MainActivity.this);
            this.o = o;
            setTag(o);
            String t = o.optString("t");
            int style = o.optInt("style", t.equals("folder") ? 1 : 0);
            setBackground(new InsetDrawable(glass(style), dp(4)));
            press = new GestureDetector(MainActivity.this, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public void onLongPress(MotionEvent e) {
                    held = true;
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    setAlpha(.35f);
                    dragging = true;
                    flipped = false;
                    dragFrom = null;
                    flipAt = System.currentTimeMillis();
                    showPages();
                    startDragAndDrop(ClipData.newPlainText("", ""), new DragShadowBuilder(Cell.this), o, 0);
                }
            });
        }
        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) animate().scaleX(.93f).scaleY(.93f).setDuration(90);
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)
                animate().scaleX(1).scaleY(1).setDuration(260).setInterpolator(new OvershootInterpolator(3));
            return super.dispatchTouchEvent(e);
        }
        @Override public void requestDisallowInterceptTouchEvent(boolean disallow) {
            if (disallow) {  // a scrolling widget: don't start a drag or open the drawer
                childScroll = true;
                MotionEvent cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0, 0, 0);
                press.onTouchEvent(cancel);
                cancel.recycle();
            }
            super.requestDisallowInterceptTouchEvent(disallow);
        }
        @Override public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { held = false; downX = e.getRawX(); downY = e.getRawY(); }
            press.onTouchEvent(e);
            return held;
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            press.onTouchEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_UP && !held && e.getEventTime() - e.getDownTime() < 500
                    && Math.hypot(e.getRawX() - downX, e.getRawY() - downY) < dp(14)) tap(o);
            return true;
        }
    }

    private class Page extends ViewGroup {
        private final int n;
                Page(int n) {
            super(MainActivity.this);
            this.n = n;
            setOnLongClickListener(v -> { homeMenu(); return true; });
            setOnDragListener((v, e) -> {
                if (e.getAction() == DragEvent.ACTION_DRAG_LOCATION) {
                    if (dragFrom == null) dragFrom = new float[]{e.getX(), e.getY()};
                    int step = e.getX() > getWidth() - dp(28) ? 1 : e.getX() < dp(28) ? -1 : 0;
                    if (step != 0 && System.currentTimeMillis() - flipAt > 800) {
                        flipAt = System.currentTimeMillis();
                        flipped = true;
                        pager.go(this.n + step);
                    }
                }
                if (e.getAction() == DragEvent.ACTION_DROP) drop((JSONObject) e.getLocalState(), this, e.getX(), e.getY());
                if (e.getAction() == DragEvent.ACTION_DRAG_ENDED) { dragging = false; if (n == 0) root.post(() -> render()); }
                return true;
            });
        }
        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
            setMeasuredDimension(w, h);
            for (int i = 0; i < getChildCount(); i++) {
                JSONObject o = (JSONObject) getChildAt(i).getTag();
                getChildAt(i).measure(MeasureSpec.makeMeasureSpec(o.optInt("w") * (w / COLS), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(o.optInt("h") * (h / ROWS), MeasureSpec.EXACTLY));
            }
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int cw = (r - l) / COLS, ch = (b - t) / ROWS;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                JSONObject o = (JSONObject) v.getTag();
                int x = (int) (o.optDouble("x") * cw), y = (int) (o.optDouble("y") * ch);
                v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            }
        }
    }

    private class Pager extends HorizontalScrollView {
        int page = 1;
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (changed) scrollTo(page * getWidth(), 0);
        }
        Pager(Context c) { super(c); }
        void go(int p) {
            int max = PAGES - 1;
            while (max > 0 && pages[max].getVisibility() != View.VISIBLE) max--;
            page = Math.max(0, Math.min(max, p));
            post(() -> smoothScrollTo(page * getWidth(), 0));
        }
        @Override public void fling(int velocity) { }
        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean r = super.onTouchEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                int d = getScrollX() - page * getWidth();
                go(page + (d > getWidth() / 6 ? 1 : d < -getWidth() / 6 ? -1 : 0));
            }
            return r;
        }
        @Override protected void onScrollChanged(int l, int t, int ol, int ot) {
            super.onScrollChanged(l, t, ol, ot);
            for (int i = 0; i < PAGES; i++) {
                float off = Math.min(1, Math.abs(l - i * getWidth()) / (float) Math.max(1, getWidth()));
                pages[i].setAlpha(1 - off * .6f);
                pages[i].setScaleX(1 - off * .12f);
                pages[i].setScaleY(1 - off * .12f);
            }
        }
    }

    // ---- actions ----
    private void launch(String key) {
        try {
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName.unflattenFromString(key))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
        } catch (RuntimeException e) { toast("Can't open this app"); }
    }
    private void open(Class<?> screen) { startActivity(new Intent(this, screen)); }
    private void editIcon(String key) { startActivity(new Intent(this, IconActivity.class).putExtra("edit", key)); }
    private void tap(JSONObject o) {
        String t = o.optString("t");
        if (t.equals("app")) launch(o.optString("app"));
        if (t.equals("folder")) openFolder(o);
        if (t.equals("clock")) open(ClockSettingsActivity.class);
    }

    private void drop(JSONObject o, Page page, float x, float y) {
        if (!flipped && (dragFrom == null || Math.hypot(x - dragFrom[0], y - dragFrom[1]) < dp(20))) { crop(o); return; }
        int cw = page.getWidth() / COLS, ch = page.getHeight() / ROWS;
        JSONObject target = null;
        for (int i = 0; i < items.length(); i++) {
            JSONObject t = items.optJSONObject(i);
            double cx = x / cw - t.optDouble("x"), cy = y / ch - t.optDouble("y");
            if (t != o && t.optInt("p") == page.n && cx >= 0 && cy >= 0 && cx < t.optInt("w") && cy < t.optInt("h")) target = t;
        }
        String into = target == null ? "" : target.optString("t");
        if (o.optString("t").equals("app") && (into.equals("app") || into.equals("folder"))) {
            LinkedHashSet<String> set = new LinkedHashSet<>(apps(target));
            if (into.equals("app")) {
                set.add(target.optString("app"));
                put(put(target, "t", "folder"), "name", "Folder");
                target.remove("app");
            }
            set.add(o.optString("app"));
            put(target, "apps", new JSONArray(set));
            remove(o);
        } else {
            int w = o.optInt("w"), h = o.optInt("h");
            double nx = Math.max(0, Math.min(COLS - w, Math.round((x / cw - w / 2f) * 2) / 2.0));
            double ny = Math.max(0, Math.min(ROWS - h, Math.round((y / ch - h / 2f) * 2) / 2.0));
            if (free(page.n, nx, ny, w, h, o)) put(put(put(o, "p", page.n), "x", nx), "y", ny);
            else toast("No space there");
        }
        save();
    }

    private void itemMenu(JSONObject o) {
        String type = o.optString("t");
        String third = type.equals("app") ? "Edit icon" : type.equals("folder") ? "Rename" : type.equals("clock") ? "Customise clock" : type.equals("widget") ? "Edit widget" : type.equals("music") ? "Player options" : null;
        String[] menu = third == null ? new String[]{"Glass style", "Remove"} : new String[]{"Glass style", "Remove", third};
        pick("Edit item", menu, i -> {
            if (i == 0) pick("Glass style", new String[]{"Clear", "Liquid glass", "Frosted", "Dark glass"}, n -> { put(o, "style", n); save(); render(); });
            else if (i == 1) {
                if (type.equals("widget")) host.deleteAppWidgetId(o.optInt("id"));
                remove(o);
                save();
                render();
            } else if (type.equals("app")) editIcon(o.optString("app"));
            else if (type.equals("clock")) open(ClockSettingsActivity.class);
            else if (type.equals("widget")) editWidget(o);
            else if (type.equals("music")) musicOptions();
            else {
                EditText e = new EditText(this);
                e.setText(o.optString("name"));
                form("Rename", () -> { put(o, "name", e.getText().toString()); save(); render(); }, e);
            }
        });
    }

    private void move(View v, int left, int top, int w, int h) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h);
        p.leftMargin = left;
        p.topMargin = top;
        v.setLayoutParams(p);
    }
    /** Resize frame with two corner handles, like cropping a photo. */
    private void crop(JSONObject o) {
        close();
        int cw = pages[0].getWidth() / COLS, ch = pages[0].getHeight() / ROWS;
        FrameLayout shade = new FrameLayout(this);
        shade.setBackgroundColor(0x44000000);
        shade.setOnClickListener(v -> close());
        View box = new View(this);
        GradientDrawable line = new GradientDrawable();
        line.setStroke(dp(2), Color.WHITE);
        line.setCornerRadius(dp(20));
        box.setBackground(line);
        View start = new View(this), end = new View(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(Color.WHITE);
        start.setBackground(dot);
        end.setBackground(dot);
        shade.addView(box);
        shade.addView(start);
        shade.addView(end);
        Runnable frame = () -> {
            int l = (int) (o.optDouble("x") * cw), top = (int) (o.optDouble("y") * ch), w = o.optInt("w") * cw, h = o.optInt("h") * ch;
            move(box, l, top, w, h);
            move(start, l, top, dp(28), dp(28));
            move(end, l + w - dp(28), top + h - dp(28), dp(28), dp(28));
        };
        frame.run();
        View.OnTouchListener drag = (v, e) -> {
            if (e.getActionMasked() != MotionEvent.ACTION_MOVE) return true;
            int[] at = new int[2];
            shade.getLocationOnScreen(at);
            double col = Math.round((e.getRawX() - at[0]) / cw * 2) / 2.0, row = Math.round((e.getRawY() - at[1]) / ch * 2) / 2.0;
            double x = o.optDouble("x"), y = o.optDouble("y"), r = x + o.optInt("w"), b = y + o.optInt("h");
            int w = Math.max(1, (int) Math.round(v == start ? r - col : col - x)), h = Math.max(1, (int) Math.round(v == start ? b - row : row - y));
            if (v == start) { x = r - w; y = b - h; }
            boolean changed = x != o.optDouble("x") || y != o.optDouble("y") || w != o.optInt("w") || h != o.optInt("h");
            if (changed && free(o.optInt("p"), x, y, w, h, o)) {
                put(put(put(put(o, "x", x), "y", y), "w", w), "h", h);
                save();
                render();
                frame.run();
            }
            return true;
        };
        start.setOnTouchListener(drag);
        end.setOnTouchListener(drag);
        Button more = new Button(this);
        more.setText("Options");
        more.setOnClickListener(v -> { close(); itemMenu(o); });
        shade.addView(more, new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        root.addView(overlay = shade);
    }

    private void form(String title, Runnable done, View... views) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(20), dp(8), dp(20), 0);
        for (View v : views) l.addView(v);
        new AlertDialog.Builder(this).setTitle(title).setView(l).setPositiveButton("Save", (d, w) -> done.run()).show();
    }
    private CheckBox check(String text, String key, boolean def) {
        CheckBox c = new CheckBox(this);
        c.setText(text);
        c.setChecked(prefs.getBoolean(key, def));
        return c;
    }
    private SeekBar bar(int min, int max, int value) {
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgress(value);
        return s;
    }
    private void paintHome() {
        List<Drawable> layers = new ArrayList<>();
        if (prefs.getBoolean("onHome", false)) layers.add(blurred());
        if (prefs.getBoolean("spread", true)) layers.add(music.home);
        root.setBackground(layers.isEmpty() ? null : new LayerDrawable(layers.toArray(new Drawable[0])));
    }

    private void musicOptions() {
        boolean lock = prefs.getBoolean("lockcard", false);
        String[] names = {"Player style", lock ? "Lock screen player: ON" : "Lock screen player: OFF", "Home: card only", "Home: full-screen album art",
                "Page: transparent", "Page: black", "Page: pick a colour", "Page: album colour", "Page: glass wallpaper"};
        pick("Music", names, n -> {
            if (n == 0) pick("Player style", MusicCard.STYLES, s -> { prefs.edit().putInt("player", s).apply(); music.restyle(); });
            else if (n == 1) { prefs.edit().putBoolean("lockcard", !lock).apply(); toast(lock ? "Lock screen player off" : "Lock screen player on (needs notification access)"); }
            else if (n < 4) { prefs.edit().putBoolean("spread", n == 3).apply(); paintHome(); }
            else if (n == 6) ColorPick.show(this, c -> { prefs.edit().putInt("leftcolour", c).putInt("leftbg", 2).apply(); paintLeft(); });
            else { prefs.edit().putInt("leftbg", n == 4 ? 0 : n == 5 ? 1 : n == 7 ? 3 : 4).apply(); paintLeft(); }
        });
    }
    private void dynamicWallpaper() {
        pick("Change wallpaper at every screen off", new String[]{"Choose photos", "Turn off"}, i -> {
            if (i == 1) { prefs.edit().putBoolean("rotate", false).apply(); return; }
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), 4);
        });
    }
    private void savePhotos(Intent data) {
        ClipData clip = data.getClipData();
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < (clip == null ? 1 : clip.getItemCount()); i++) {
            android.net.Uri u = clip == null ? data.getData() : clip.getItemAt(i).getUri();
            getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            all.append(u).append('\n');
        }
        prefs.edit().putString("photos", all.toString()).putBoolean("rotate", true).apply();
        MusicAccess.nextWallpaper(this);
        toast("Saved. Allow notification access so it can change by itself.");
    }
    private void copyLockWallpaper() {
        WallpaperManager wm = WallpaperManager.getInstance(this);
        try (android.os.ParcelFileDescriptor lock = wm.getWallpaperFile(WallpaperManager.FLAG_LOCK)) {
            if (lock == null) { toast("Android shares no separate lock wallpaper here"); return; }
            wm.setStream(new java.io.FileInputStream(lock.getFileDescriptor()), null, true, WallpaperManager.FLAG_SYSTEM);
            fx = null;
            paintHome();
            toast("Copied to home screen");
        } catch (Exception e) { toast("Couldn't read the lock wallpaper"); }
    }

    // ---- settings ----
    private LinearLayout group;
    private long lastPreview;
    private void homeMenu() { openSettings(); }
    private TextView text(String s, int size) {
        TextView v = new TextView(this);
        v.setText(s);
        v.setTextColor(Color.WHITE);
        v.setTextSize(size);
        v.setPadding(dp(6), dp(8), dp(6), dp(8));
        return v;
    }
    private void section(LinearLayout body, String name) {
        body.addView(text(name, 18));
        group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(new Glass(dp(1), dp(24), 0x22FFFFFF));
        group.setPadding(dp(14), dp(8), dp(14), dp(8));
        body.addView(group);
    }
    private void link(String icon, String title, String sub, Runnable action) {
        TextView v = text(title + "\n" + sub, 15);
        int[] kinds = {Icons.GRID, Icons.CLOCK, Icons.NOTE, Icons.LIBRARY, Icons.FOLDER, Icons.SHAPES, Icons.BACKUP, Icons.GESTURE, Icons.IMAGE};
        Icons drawn = new Icons(kinds[Math.max(0, "▦◷♫▤▣◉⇪↥🖼".indexOf(icon))], Color.WHITE);
        drawn.setBounds(0, 0, dp(28), dp(28));
        v.setCompoundDrawables(drawn, null, null, null);
        v.setCompoundDrawablePadding(dp(14));
        v.setOnClickListener(x -> { close(); action.run(); });
        group.addView(v);
    }
    private void toggle(String label, String key, boolean def, Runnable after) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextColor(Color.WHITE);
        s.setPadding(dp(6), dp(10), dp(6), dp(10));
        s.setChecked(prefs.getBoolean(key, def));
        s.setOnCheckedChangeListener((b, on) -> { prefs.edit().putBoolean(key, on).apply(); after.run(); });
        group.addView(s);
    }
    private void slide(String label, String key, int min, int max, int def, Runnable live) {
        group.addView(text(label, 14));
        SeekBar s = bar(min, max, prefs.getInt(key, def));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar x, int v, boolean user) {
                prefs.edit().putInt(key, v).apply();
                if (System.currentTimeMillis() - lastPreview > 90) { live.run(); lastPreview = System.currentTimeMillis(); }
            }
            public void onStartTrackingTouch(SeekBar x) {}
            public void onStopTrackingTouch(SeekBar x) { live.run(); }
        });
        group.addView(s);
    }
    private void chooser(Bitmap[] images, String[] names, int selected, IntConsumer use) {
        LinearLayout row = new LinearLayout(this);
        for (int i = 0; i < names.length; i++) {
            int n = i;
            TextView v = text(names[i], 12);
            v.setGravity(Gravity.CENTER);
            BitmapDrawable d = new BitmapDrawable(getResources(), images[i]);
            d.setBounds(0, 0, dp(62), dp(96));
            v.setCompoundDrawables(null, d, null, null);
            if (i == selected) v.setBackground(new Glass(dp(1), dp(16), 0x44FFFFFF));
            v.setOnClickListener(x -> use.accept(n));
            row.addView(v, dp(84), -2);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.addView(row);
        group.addView(scroll);
    }
    private Bitmap gridPicture(int cols, int rows) {
        Bitmap b = Bitmap.createBitmap(124, 192, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x55FFFFFF);
        c.drawRoundRect(0, 0, 124, 192, 18, 18, p);
        p.setColor(Color.WHITE);
        float cw = 112f / cols, ch = 180f / rows;
        for (int x = 0; x < cols; x++) for (int y = 0; y < rows; y++)
            c.drawCircle(6 + cw * (x + .5f), 6 + ch * (y + .5f), Math.min(cw, ch) * .3f, p);
        return b;
    }
    private void reflow() {
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            int w = Math.min(o.optInt("w"), COLS), h = Math.min(o.optInt("h"), ROWS);
            put(put(o, "w", w), "h", h);
            if (!free(o.optInt("p"), o.optDouble("x"), o.optDouble("y"), w, h, o))
                for (int p = o.optInt("p"); p < PAGES && !findSpace(o, p); p++) { }
        }
        save();
    }
    private void openSettings() {
        close();
        boolean black = prefs.getBoolean("amoled", false);
        ScrollView sheet = new ScrollView(this);
        sheet.setBackground(black ? new ColorDrawable(Color.BLACK) : blurred());
        sheet.setClickable(true);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(12), dp(16), dp(40));
        sheet.addView(body);
        body.addView(text("Settings", 30));

        section(body, "Home screen");
        int[][] grids = {{4, 4}, {4, 5}, {4, 6}, {5, 5}, {5, 6}};
        String[] gridNames = new String[5];
        Bitmap[] gridImages = new Bitmap[5];
        int chosen = -1;
        for (int i = 0; i < 5; i++) {
            gridNames[i] = grids[i][0] + "×" + grids[i][1];
            gridImages[i] = gridPicture(grids[i][0], grids[i][1]);
            if (grids[i][0] == COLS && grids[i][1] == ROWS) chosen = i;
        }
        chooser(gridImages, gridNames, chosen, n -> {
            COLS = grids[n][0];
            ROWS = grids[n][1];
            prefs.edit().putInt("cols", COLS).putInt("rows", ROWS).apply();
            reflow();
            render();
            openSettings();
        });
        toggle("App names", "names", true, this::render);
        slide("Icon size", "icon", 36, 72, 52, this::render);
        link("▦", "Add widget", "Browse the widget gallery", this::addWidget);
        link("◷", "Add clock", "Long-press a clock to customise it", () -> add(item("clock", 4, 2)));
        link("♫", "Add music card", "Long-press the card for glow and page", () -> {
            for (int n = 0; n < items.length(); n++)
                if (items.optJSONObject(n).optString("t").equals("music")) { toast("Already added"); return; }
            add(item("music", 4, 3));
        });

        section(body, "Wallpaper and blur");
        ImageView preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setImageDrawable(blurred());
        group.addView(preview, -1, dp(150));
        Runnable live = () -> {
            fx = null;
            preview.setImageDrawable(blurred());
            if (!black) sheet.setBackground(blurred());
            paintHome();
        };
        String[] effects = {"Soft", "Water", "Reeded", "Frosted"};
        Bitmap[] thumbs = new Bitmap[4];
        for (int i = 0; i < 4; i++) {
            try { thumbs[i] = effect(i, 24, 124, 192); }
            catch (RuntimeException e) { thumbs[i] = gridPicture(1, 1); }
        }
        chooser(thumbs, effects, prefs.getInt("fx", 0), n -> {
            prefs.edit().putInt("fx", n).apply();
            live.run();
            openSettings();
        });
        slide("Blur intensity", "blur", 0, 100, 60, live);
        toggle("Blur home screen", "onHome", false, this::paintHome);
        toggle("Blur app drawer", "drawerBlur", true, () -> {});
        toggle("Blur behind folders", "folderBlur", true, () -> {});
        link("🖼", "Change wallpaper", "Photo or phone wallpapers", this::wallpaperMenu);

        link("🖼", "Dynamic wallpaper", "Your photos, same on home and lock", this::dynamicWallpaper);
        link("🖼", "Copy lock wallpaper to home", "Then blur it on home", this::copyLockWallpaper);
        link("♫", "Music player", "12 styles, lock screen, background", this::musicOptions);
        section(body, "Glass and style");
        slide("Liquid glass: clear to tinted", "tint", 0, 100, 30, this::render);
        toggle("AMOLED black settings", "amoled", false, this::openSettings);

        section(body, "Apps and clock");
        link("◉", "Icon style", "Shapes, colours and presets", () -> open(IconActivity.class));
        link("◷", "Clock style", "15 analogue and 15 digital", () -> open(ClockSettingsActivity.class));
        link("▤", "App Library", "Apps by category", () -> open(AppLibraryActivity.class));
        link("▣", "Folder studio", "Separate folder previews", () -> open(FolderActivity.class));

        section(body, "General");
        link("⇪", "Backup and restore", "Save your settings to a file", () -> open(BackupActivity.class));
        link("↥", "Gesture navigation", "Samsung swipe-from-bottom help", () -> new AlertDialog.Builder(this)
                .setMessage("Settings > Display > Navigation bar > Full screen gestures. Ignore the greyed-out More options.")
                .setPositiveButton("Open Display settings", (d, w) -> startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)))
                .show());
        root.addView(overlay = sheet);
        sheet.setAlpha(0);
        sheet.setScaleX(1.06f);
        sheet.setScaleY(1.06f);
        sheet.animate().alpha(1).scaleX(1).scaleY(1).setDuration(260).setInterpolator(new DecelerateInterpolator(2));
    }

    // ---- left page ----
    private int playingColour;
    void musicColour(int colour) { playingColour = colour; paintLeft(); paintHome(); }
    private void paintLeft() {
        int mode = prefs.getInt("leftbg", 0), c = 0;
        if (mode == 4) { pages[0].setBackground(blurred()); return; }
        if (mode == 1) c = 0xF0000000;
        if (mode == 2) c = prefs.getInt("leftcolour", 0xFF203050) & 0xFFFFFF | 0xD0000000;
        if (mode == 3 && playingColour != 0) c = playingColour & 0xFFFFFF | 0x99000000;
        pages[0].setBackgroundColor(c);
    }

    // ---- wallpaper ----
    private void wallpaperMenu() {
        pick("Change wallpaper", new String[]{"Choose a photo", "Phone's wallpapers"}, i -> {
            if (i == 0) startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), PHOTO);
            else startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper"));
        });
    }
    private void applyPhoto(android.net.Uri photo) {
        int[] where = {WallpaperManager.FLAG_SYSTEM, WallpaperManager.FLAG_LOCK, WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK};
        pick("Use photo on", new String[]{"Home screen", "Lock screen", "Both"}, i -> new Thread(() -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(photo)) {
                WallpaperManager.getInstance(this).setStream(in, null, true, where[i]);
                runOnUiThread(() -> { fx = null; paintHome(); render(); toast("Wallpaper changed"); });
            } catch (java.io.IOException | RuntimeException e) {
                runOnUiThread(() -> toast("Couldn't set that photo"));
            }
        }).start());
    }

    // ---- widgets ----
    private void editWidget(JSONObject o) {
        TextView a = new TextView(this), b = new TextView(this);
        a.setText("Transparency");
        b.setText("Corner rounding");
        SeekBar fade = bar(0, 80, o.optInt("fade")), round = bar(0, 40, o.optInt("round"));
        Button own = new Button(this);
        own.setText("Widget's own settings");
        AppWidgetProviderInfo info = widgets.getAppWidgetInfo(o.optInt("id"));
        own.setEnabled(info != null && info.configure != null);
        own.setOnClickListener(v -> {
            try { host.startAppWidgetConfigureActivityForResult(this, o.optInt("id"), 0, 0, null); }
            catch (RuntimeException e) { toast("This widget can't reopen its settings"); }
        });
        form("Edit widget", () -> {
            put(o, "fade", fade.getProgress());
            put(o, "round", round.getProgress());
            save();
            render();
        }, a, fade, b, round, own);
    }
    private void addWidget() { openDrawer(); showTab(true); }
    private void bindWidget(AppWidgetProviderInfo info) {
        pending = info;
        pendingId = host.allocateAppWidgetId();
        if (widgets.bindAppWidgetIdIfAllowed(pendingId, info.provider)) configure();
        else startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider), BIND);
    }
    private String widgetName(AppWidgetProviderInfo info) {
        PackageManager pm = getPackageManager();
        String app = info.provider.getPackageName();
        try { app = pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString(); }
        catch (PackageManager.NameNotFoundException ignored) { }
        return app + " · " + info.loadLabel(pm);
    }
    private int span(int px) {
        int cw = getResources().getDisplayMetrics().widthPixels / COLS;
        return Math.max(1, Math.min(4, (px + cw - 1) / cw));
    }
    private void filterWidgets() {
        String q = search.getText().toString().trim().toLowerCase();
        shown.clear();
        for (AppWidgetProviderInfo info : widgets.getInstalledProviders())
            if (widgetName(info).toLowerCase().contains(q)) shown.add(info);
        Collections.sort(shown, (a, b) -> widgetName(a).compareToIgnoreCase(widgetName(b)));
        shelf.notifyDataSetChanged();
    }
    private TextView tab(LinearLayout row, String text, Runnable action) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, dp(12), 0, dp(12));
        t.setOnClickListener(v -> action.run());
        row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        return t;
    }
    private void showTab(boolean widgetPage) {
        list.setVisibility(widgetPage ? View.GONE : View.VISIBLE);
        gallery.setVisibility(widgetPage ? View.VISIBLE : View.GONE);
        tabApps.setAlpha(widgetPage ? .5f : 1);
        tabWidgets.setAlpha(widgetPage ? 1 : .5f);
        if (widgetPage) filterWidgets();
    }
    private void configure() {
        if (pending.configure != null) {
            try { host.startAppWidgetConfigureActivityForResult(this, pendingId, 0, CONFIG, null); return; }
            catch (ActivityNotFoundException | SecurityException ignored) { }
        }
        placeWidget();
    }
    private void placeWidget() {
        int cw = getResources().getDisplayMetrics().widthPixels / COLS;
        int w = Math.max(1, Math.min(COLS, (pending.minWidth + cw - 1) / cw));
        int h = Math.max(1, Math.min(4, (pending.minHeight + cw - 1) / cw));
        if (!add(put(item("widget", w, h), "id", pendingId))) host.deleteAppWidgetId(pendingId);
    }
    @Override protected void onActivityResult(int code, int result, Intent data) {
        if (code == 4) { if (result == RESULT_OK && data != null) savePhotos(data); return; }
        if (code == PHOTO) { if (result == RESULT_OK && data != null) applyPhoto(data.getData()); return; }
        if (code != BIND && code != CONFIG) return;
        if (result != RESULT_OK || pending == null) host.deleteAppWidgetId(pendingId);
        else if (code == BIND) configure();
        else {
            // onResume has not run yet, so the item list is still current
            placeWidget();
        }
    }

    // ---- folder overlay ----
    private void openFolder(JSONObject o) {
        FrameLayout shade = new FrameLayout(this);
        shade.setBackground(prefs.getBoolean("folderBlur", true) ? blurred() : new ColorDrawable(0xB0000000));
        shade.setOnClickListener(v -> close());
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(16), dp(16), dp(16));
        panel.setBackground(glass(o.optInt("style", 1)));
        panel.setClickable(true);
        TextView title = new TextView(this);
        title.setText(o.optString("name"));
        title.setTextColor(Color.WHITE);
        title.setTextSize(22);
        title.setGravity(Gravity.CENTER);
        panel.addView(title);
        GridLayout g = new GridLayout(this);
        g.setColumnCount(3);
        for (String key : apps(o)) {
            if (!labels.containsKey(key)) continue;
            TextView t = appView(key, 54);
            t.setPadding(0, dp(12), 0, 0);
            t.setOnClickListener(v -> { close(); launch(key); });
            t.setOnLongClickListener(v -> {
                pick(labels.get(key), new String[]{"Move to home", "Edit icon"}, i -> {
                    if (i == 1) { editIcon(key); return; }
                    if (!add(put(item("app", 1, 1), "app", key))) return;
                    List<String> rest = apps(o);
                    rest.remove(key);
                    put(o, "apps", new JSONArray(rest));
                    if (rest.isEmpty()) remove(o);
                    save();
                    render();
                    close();
                });
                return true;
            });
            g.addView(t, dp(92), -2);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(g);
        panel.addView(scroll);
        shade.addView(panel, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        root.addView(overlay = shade);
        View from = cellFor(o);
        shade.setAlpha(0);
        panel.post(() -> {
            float dx = 0, dy = 0, s = .5f;
            if (from != null) {
                int[] a = new int[2], b = new int[2];
                from.getLocationOnScreen(a);
                panel.getLocationOnScreen(b);
                s = from.getWidth() / (float) panel.getWidth();
                dx = a[0] + from.getWidth() / 2f - b[0] - panel.getWidth() / 2f;
                dy = a[1] + from.getHeight() / 2f - b[1] - panel.getHeight() / 2f;
            }
            shade.setTag(new float[]{dx, dy, s});
            panel.setTranslationX(dx);
            panel.setTranslationY(dy);
            panel.setScaleX(s);
            panel.setScaleY(s);
            shade.animate().alpha(1).setDuration(220);
            panel.animate().translationX(0).translationY(0).scaleX(1).scaleY(1).setDuration(480).setInterpolator(new OvershootInterpolator(.9f));
            for (int i = 0; i < g.getChildCount(); i++) {
                View child = g.getChildAt(i);
                child.setScaleX(.5f);
                child.setScaleY(.5f);
                child.animate().scaleX(1).scaleY(1).setStartDelay(60 + i * 28).setDuration(380).setInterpolator(new OvershootInterpolator(2));
            }
        });
    }

    // ---- app drawer ----
    private void buildDrawer() {
        drawer = new LinearLayout(this);
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setClickable(true);
        drawer.setVisibility(View.GONE);
        search = new EditText(this);
        search.setHint("Search apps");
        search.setSingleLine();
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0xCCFFFFFF);
        search.setBackground(glass(1));
        search.setPadding(dp(18), dp(12), dp(18), dp(12));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { filter(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(14), dp(10), dp(14), dp(6));
        drawer.addView(search, lp);
        LinearLayout tabs = new LinearLayout(this);
        tabApps = tab(tabs, "Apps", () -> showTab(false));
        tabWidgets = tab(tabs, "Widgets", () -> showTab(true));
        tab(tabs, "Library", () -> open(AppLibraryActivity.class));
        drawer.addView(tabs);
        list = new GridView(this);
        list.setNumColumns(4);
        list.setVerticalSpacing(dp(14));
        adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) { return appView(rows.get(i), 54); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((a, v, i, id) -> {
            if (rows.get(i).contains("/")) { launch(rows.get(i)); close(); }
        });
        list.setOnItemLongClickListener((a, v, i, id) -> {
            String key = rows.get(i);
            if (key.contains("/")) pick(labels.get(key), new String[]{"Add to home", "Edit icon"}, n -> {
                if (n == 1) editIcon(key);
                else if (add(put(item("app", 1, 1), "app", key))) close();
            });
            return true;
        });
        AnimationSet in = new AnimationSet(true);
        in.addAnimation(new TranslateAnimation(0, 0, dp(40), 0));
        in.addAnimation(new AlphaAnimation(0, 1));
        in.setDuration(260);
        list.setLayoutAnimation(new GridLayoutAnimationController(in, .06f, .06f));
        drawer.addView(list);
        gallery = new ListView(this);
        gallery.setDivider(null);
        gallery.setVisibility(View.GONE);
        shelf = new BaseAdapter() {
            public int getCount() { return shown.size(); }
            public Object getItem(int i) { return shown.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) {
                TextView card = old != null ? (TextView) old : new TextView(MainActivity.this);
                AppWidgetProviderInfo info = shown.get(i);
                Drawable p = info.loadPreviewImage(MainActivity.this, 0);
                if (p == null) p = info.loadIcon(MainActivity.this, 0);
                if (p != null) {
                    float w = Math.max(1, p.getIntrinsicWidth()), h = Math.max(1, p.getIntrinsicHeight());
                    float s = Math.min(dp(260) / w, dp(110) / h);
                    p.setBounds(0, 0, (int) (w * s), (int) (h * s));
                }
                card.setCompoundDrawables(null, p, null, null);
                card.setText(widgetName(info) + "  " + span(info.minWidth) + "×" + span(info.minHeight));
                card.setTextColor(Color.WHITE);
                card.setGravity(Gravity.CENTER);
                card.setBackground(new InsetDrawable(glass(1), dp(8)));
                card.setPadding(dp(16), dp(20), dp(16), dp(20));
                return card;
            }
        };
        gallery.setAdapter(shelf);
        gallery.setOnItemClickListener((a, v, i, id) -> {
            AppWidgetProviderInfo info = shown.get(i);
            close();
            bindWidget(info);
        });
        drawer.addView(gallery);
        root.addView(drawer);
    }
    private void filter() {
        String q = search.getText().toString().trim().toLowerCase();
        rows.clear();
        for (String key : all) if (labels.get(key).toLowerCase().contains(q)) rows.add(key);
        adapter.notifyDataSetChanged();
        if (gallery.getVisibility() == View.VISIBLE) filterWidgets();
    }
    private void openDrawer() {
        showTab(false);
        search.setText("");
        drawer.setBackground(prefs.getBoolean("drawerBlur", true) ? blurred() : new ColorDrawable(0xB0000000));
        drawer.setVisibility(View.VISIBLE);
        drawer.setTranslationY(root.getHeight());
        drawer.animate().translationY(0).setDuration(340).setInterpolator(new DecelerateInterpolator(2.2f)).withEndAction(null);
        list.setSelection(0);
        list.scheduleLayoutAnimation();
    }
    private void close() {
        if (overlay != null) {
            View v = overlay;
            overlay = null;
            if (v.getTag() instanceof float[]) {
                float[] f = (float[]) v.getTag();
                ((ViewGroup) v).getChildAt(0).animate().translationX(f[0]).translationY(f[1]).scaleX(f[2]).scaleY(f[2]).setDuration(260);
            }
            v.animate().alpha(0).setDuration(260).withEndAction(() -> root.removeView(v));
        } else if (drawer.getVisibility() == View.VISIBLE) {
            ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(search.getWindowToken(), 0);
            drawer.animate().translationY(root.getHeight()).setDuration(240).withEndAction(() -> drawer.setVisibility(View.GONE));
        }
    }

    // ---- gestures ----
    private GestureDetector swipes;
    private boolean childScroll;
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (swipes == null) swipes = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (drawer.getVisibility() == View.VISIBLE && a != null && Math.abs(b.getX() - a.getX()) > dp(90) && Math.abs(vx) > Math.abs(vy) * 1.5f) {
                    showTab(vx < 0);
                    return true;
                }
                if (childScroll || a == null || Math.abs(b.getY() - a.getY()) < dp(90) || Math.abs(vy) < Math.abs(vx) * 1.5f) return false;
                if (drawer.getVisibility() == View.VISIBLE) {
                    if (vy > 0 && !(gallery.getVisibility() == View.VISIBLE ? gallery : list).canScrollVertically(-1)) close();
                } else if (vy < 0) openDrawer();
                else notifications();
                return true;
            }
        });
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) childScroll = false;
        if (overlay == null) swipes.onTouchEvent(e);
        return super.dispatchTouchEvent(e);
    }
    private void notifications() {
        try { Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(getSystemService("statusbar")); }
        catch (Exception e) { toast("Pull down from the top edge"); }
    }
    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); close(); pager.go(1); }
    /** Home must never close itself on Back. */
    @Override public void onBackPressed() { close(); }
}
