package com.j8glass.launcher.core;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Central app catalogue. All UI-facing callbacks are delivered on the main thread. */
public final class LauncherRepository {
    public interface Listener {
        void onAppsChanged(List<AppEntry> apps);
    }

    public static final class AppEntry {
        public final ComponentName component;
        public final UserHandle user;
        public final String label;
        public final String packageName;

        AppEntry(LauncherActivityInfo info) {
            component = info.getComponentName();
            user = info.getUser();
            label = String.valueOf(info.getLabel());
            packageName = component.getPackageName();
        }

        public String key() { return component.flattenToString(); }
    }

    private final Context context;
    private final LauncherApps launcherApps;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Listener> listeners = new ArrayList<>();
    private final LauncherApps.Callback callback = new LauncherApps.Callback() {
        @Override public void onPackageRemoved(String p, UserHandle u) { reloadAndNotify(); }
        @Override public void onPackageAdded(String p, UserHandle u) { reloadAndNotify(); }
        @Override public void onPackageChanged(String p, UserHandle u) { reloadAndNotify(); }
        @Override public void onPackagesAvailable(String[] p, UserHandle u, boolean replacing) { reloadAndNotify(); }
        @Override public void onPackagesUnavailable(String[] p, UserHandle u, boolean replacing) { reloadAndNotify(); }
        @Override public void onPackagesSuspended(String[] p, UserHandle u) { reloadAndNotify(); }
        @Override public void onPackagesUnsuspended(String[] p, UserHandle u) { reloadAndNotify(); }
        @Override public void onShortcutsChanged(String p, List<android.content.pm.ShortcutInfo> s, UserHandle u) { }
    };
    private List<AppEntry> snapshot = new ArrayList<>();
    private boolean registered;

    public LauncherRepository(Context context) {
        this.context = context.getApplicationContext();
        launcherApps = (LauncherApps) this.context.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        reload();
    }

    public synchronized void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) listeners.add(l);
    }
    public synchronized void removeListener(Listener l) { listeners.remove(l); }

    public synchronized void start() {
        if (!registered && launcherApps != null) {
            launcherApps.registerCallback(callback, main);
            registered = true;
        }
        reloadAndNotify();
    }
    public synchronized void stop() {
        if (registered && launcherApps != null) {
            launcherApps.unregisterCallback(callback);
            registered = false;
        }
    }

    public synchronized List<AppEntry> getApps() {
        return new ArrayList<>(snapshot);
    }

    public void reloadAndNotify() {
        reload();
        final List<AppEntry> copy = getApps();
        main.post(() -> {
            List<Listener> copyListeners;
            synchronized (LauncherRepository.this) { copyListeners = new ArrayList<>(listeners); }
            for (Listener l : copyListeners) l.onAppsChanged(copy);
        });
    }

    private synchronized void reload() {
        List<AppEntry> result = new ArrayList<>();
        if (launcherApps != null) {
            try {
                for (UserHandle profile : launcherApps.getProfiles()) {
                    for (LauncherActivityInfo info : launcherApps.getActivityList(null, profile)) {
                        result.add(new AppEntry(info));
                    }
                }
            } catch (RuntimeException ignored) { }
        }
        final Collator collator = Collator.getInstance(Locale.getDefault());
        Collections.sort(result, (a, b) -> {
            int c = collator.compare(a.label, b.label);
            return c != 0 ? c : a.key().compareTo(b.key());
        });
        snapshot = result;
    }

    public boolean launch(AppEntry app) {
        if (app == null || launcherApps == null) return false;
        try {
            launcherApps.startMainActivity(app.component, app.user, null, null);
            return true;
        } catch (RuntimeException e) { return false; }
    }

    public void showAppInfo(AppEntry app) {
        if (app == null) return;
        try { launcherApps.startAppDetailsActivity(app.component, app.user, null, null); }
        catch (RuntimeException ignored) { }
    }
}
