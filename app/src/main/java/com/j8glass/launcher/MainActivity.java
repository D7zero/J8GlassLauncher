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
    private static final int COLS = 4, ROWS = 6, PAGES = 6, BIND = 1, CONFIG = 2, PHOTO = 3;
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
        buildDrawer();
        setContentView(root);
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
    private boolean free(int p, int x, int y, int w, int h, JSONObject except) {
        if (x < 0 || y < 0 || x + w > COLS || y + h > ROWS) return false;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o != except && o.optInt("p") == p && x < o.optInt("x") + o.optInt("w") && o.optInt("x") < x + w
                    && y < o.optInt("y") + o.optInt("h") && o.optInt("y") < y + h) return false;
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
        int[] c = style == 1 ? new int[]{0x70FFFFFF, 0x18FFFFFF, 0x38FFFFFF} : style == 2 ? new int[]{0xA0FFFFFF, 0x80FFFFFF} : new int[]{0xB0101018, 0x80101018};
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, c);
        g.setCornerRadius(dp(26));
        g.setStroke(dp(1), 0x66FFFFFF);
        return g;
    }
    private Drawable blurred() {
        try {
            if (fx == null) fx = effect();
            BitmapDrawable out = new BitmapDrawable(getResources(), fx);
            out.setColorFilter(0x33000000, PorterDuff.Mode.SRC_ATOP);
            return out;
        } catch (RuntimeException e) { return new ColorDrawable(0xE6101426); }
    }
    private Bitmap effect() {
        Drawable d = WallpaperManager.getInstance(this).getDrawable();
        int w = getResources().getDisplayMetrics().widthPixels / 2, h = getResources().getDisplayMetrics().heightPixels / 2;
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        d.setBounds(0, 0, w, h);
        d.draw(new Canvas(b));
        int div = 1 + prefs.getInt("blur", 60) / 8, kind = prefs.getInt("fx", 0);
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
            return v;
        }
        boolean big = w > 1 || h > 1;
        int cols = big ? w + 1 : 2, lines = big ? h + 1 : 2;
        int cell = Math.min((w * cw - dp(20)) / cols, (int) (h * cw * 1.1f - dp(26)) / lines);
        GridLayout g = new GridLayout(this);
        g.setColumnCount(cols);
        int n = 0;
        for (String key : apps(o)) {
            if (!labels.containsKey(key) || n++ >= cols * lines) continue;
            ImageView icon = new ImageView(this);
            icon.setImageBitmap(IconStyle.render(this, key, labels.get(key)));
            icon.setPadding(dp(3), dp(3), dp(3), dp(3));
            if (big) icon.setOnClickListener(v -> launch(key));
            g.addView(icon, cell, cell);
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
                int x = o.optInt("x") * cw, y = o.optInt("y") * ch;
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
            int cx = (int) x / cw - t.optInt("x"), cy = (int) y / ch - t.optInt("y");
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
            int nx = Math.max(0, Math.min(COLS - w, Math.round(x / cw - w / 2f)));
            int ny = Math.max(0, Math.min(ROWS - h, Math.round(y / ch - h / 2f)));
            if (free(page.n, nx, ny, w, h, o)) put(put(put(o, "p", page.n), "x", nx), "y", ny);
            else toast("No space there");
        }
        save();
    }

    private void itemMenu(JSONObject o) {
        String type = o.optString("t");
        String third = type.equals("app") ? "Edit icon" : type.equals("folder") ? "Rename" : type.equals("clock") ? "Customise clock" : null;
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
            int l = o.optInt("x") * cw, top = o.optInt("y") * ch, w = o.optInt("w") * cw, h = o.optInt("h") * ch;
            move(box, l, top, w, h);
            move(start, l, top, dp(28), dp(28));
            move(end, l + w - dp(28), top + h - dp(28), dp(28), dp(28));
        };
        frame.run();
        View.OnTouchListener drag = (v, e) -> {
            if (e.getActionMasked() != MotionEvent.ACTION_MOVE) return true;
            int[] at = new int[2];
            shade.getLocationOnScreen(at);
            int col = Math.round((e.getRawX() - at[0]) / cw), row = Math.round((e.getRawY() - at[1]) / ch);
            int x = o.optInt("x"), y = o.optInt("y"), r = x + o.optInt("w"), b = y + o.optInt("h");
            if (v == start) { x = Math.min(col, r - 1); y = Math.min(row, b - 1); }
            else { r = Math.max(col, x + 1); b = Math.max(row, y + 1); }
            boolean changed = x != o.optInt("x") || y != o.optInt("y") || r - x != o.optInt("w") || b - y != o.optInt("h");
            if (changed && free(o.optInt("p"), x, y, r - x, b - y, o)) {
                put(put(put(put(o, "x", x), "y", y), "w", r - x), "h", b - y);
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
        if (prefs.getBoolean("spread", false)) layers.add(music.home);
        root.setBackground(layers.isEmpty() ? null : new LayerDrawable(layers.toArray(new Drawable[0])));
    }

    private void homeMenu() {
        String[] names = {"Add widget", "Add clock", "Add music card", "Icons and names", "Wallpaper and blur", "Left page background",
                "Music glow", "Clock style", "Icon style", "App Library", "Folder studio", "Backup", "Gesture navigation", "Change wallpaper"};
        pick("Home screen", names, i -> {
            if (i == 0) addWidget();
            if (i == 1) add(item("clock", 4, 2));
            if (i == 2) {
                for (int n = 0; n < items.length(); n++)
                    if (items.optJSONObject(n).optString("t").equals("music")) { toast("Already added"); return; }
                add(item("music", 4, 3));
            }
            if (i == 3) {
                CheckBox show = check("Show app names", "names", true);
                SeekBar size = bar(36, 72, prefs.getInt("icon", 52));
                form("Icons and names (slider: size)", () -> {
                    prefs.edit().putBoolean("names", show.isChecked()).putInt("icon", size.getProgress()).apply();
                    render();
                }, show, size);
            }
            if (i == 4) {
                NumberPicker wheel = new NumberPicker(this);
                wheel.setMaxValue(3);
                wheel.setDisplayedValues(new String[]{"Soft blur", "Water glass", "Reeded glass", "Frosted grain"});
                wheel.setValue(prefs.getInt("fx", 0));
                wheel.setDescendantFocusability(NumberPicker.FOCUS_BLOCK_DESCENDANTS);
                SeekBar amount = bar(0, 100, prefs.getInt("blur", 60));
                CheckBox onHome = check("Also use on home wallpaper", "onHome", false);
                form("Glass effect and intensity", () -> {
                    prefs.edit().putInt("fx", wheel.getValue()).putInt("blur", amount.getProgress()).putBoolean("onHome", onHome.isChecked()).apply();
                    fx = null;
                    paintHome();
                    render();
                }, wheel, amount, onHome);
            }
            if (i == 5) pick("Left page background", new String[]{"Transparent", "Black", "Pick a colour", "Follow music colour", "Glass wallpaper"}, n -> {
                if (n == 2) ColorPick.show(this, c -> { prefs.edit().putInt("leftcolour", c).putInt("leftbg", 2).apply(); paintLeft(); });
                else { prefs.edit().putInt("leftbg", n).apply(); paintLeft(); }
            });
            if (i == 6) pick("Music glow", new String[]{"Card only", "Whole home screen"}, n -> { prefs.edit().putBoolean("spread", n == 1).apply(); paintHome(); });
            if (i == 7) open(ClockSettingsActivity.class);
            if (i == 8) open(IconActivity.class);
            if (i == 9) open(AppLibraryActivity.class);
            if (i == 10) open(FolderActivity.class);
            if (i == 11) open(BackupActivity.class);
            if (i == 13) wallpaperMenu();
            if (i == 12) new AlertDialog.Builder(this).setTitle("Gesture navigation").setMessage(
                    "One UI 2.0 blocks side-swipe gestures for other launchers. Samsung's swipe-from-bottom style still works: Settings > Display > Navigation bar > Full screen gestures. Ignore the greyed-out More options.\n\nSwipe up left = Recents, middle = Home, right = Back.")
                    .setNeutralButton("Open Display settings", (d, w) -> startActivity(new Intent(android.provider.Settings.ACTION_DISPLAY_SETTINGS)))
                    .setPositiveButton("OK", null).show();
        });
    }

    // ---- left page ----
    private int playingColour;
    void musicColour(int colour) { playingColour = colour; paintLeft(); }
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
    private void addWidget() {
        List<AppWidgetProviderInfo> found = widgets.getInstalledProviders();
        PackageManager pm = getPackageManager();
        Map<String, AppWidgetProviderInfo> sorted = new TreeMap<>();
        for (AppWidgetProviderInfo info : found) {
            String app = info.provider.getPackageName();
            try { app = pm.getApplicationLabel(pm.getApplicationInfo(app, 0)).toString(); }
            catch (PackageManager.NameNotFoundException ignored) { }
            sorted.put(app + " · " + info.loadLabel(pm) + (sorted.containsKey(app + " · " + info.loadLabel(pm)) ? " (" + info.provider.getShortClassName() + ")" : ""), info);
        }
        String[] names = sorted.keySet().toArray(new String[0]);
        pick("Widgets", names, i -> {
            pending = sorted.get(names[i]);
            pendingId = host.allocateAppWidgetId();
            if (widgets.bindAppWidgetIdIfAllowed(pendingId, pending.provider)) configure();
            else startActivityForResult(new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, pending.provider), BIND);
        });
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
        shade.setBackground(blurred());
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
        shade.setAlpha(0);
        shade.animate().alpha(1).setDuration(180);
        panel.setScaleX(.6f);
        panel.setScaleY(.6f);
        panel.animate().scaleX(1).scaleY(1).setDuration(320).setInterpolator(new OvershootInterpolator(1.4f));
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
        Button library = new Button(this);
        library.setText("Advanced drawer");
        library.setAllCaps(false);
        library.setTextColor(Color.WHITE);
        library.setBackground(null);
        library.setOnClickListener(v -> {
            close();
            startActivity(new Intent(this, com.j8glass.launcher.drawer.AppDrawerActivity.class));
        });
        drawer.addView(library);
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
        root.addView(drawer);
    }
    private void filter() {
        String q = search.getText().toString().trim().toLowerCase();
        rows.clear();
        for (String key : all) if (labels.get(key).toLowerCase().contains(q)) rows.add(key);
        adapter.notifyDataSetChanged();
    }
    private void openDrawer() {
        search.setText("");
        drawer.setBackground(blurred());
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
            v.animate().alpha(0).setDuration(150).withEndAction(() -> root.removeView(v));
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
                if (childScroll || a == null || Math.abs(b.getY() - a.getY()) < dp(90) || Math.abs(vy) < Math.abs(vx) * 1.5f) return false;
                if (drawer.getVisibility() == View.VISIBLE) {
                    if (vy > 0 && !list.canScrollVertically(-1)) close();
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
