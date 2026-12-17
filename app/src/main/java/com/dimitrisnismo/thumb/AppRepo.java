package com.dimitrisnismo.thumb;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.provider.Telephony;
import android.text.TextUtils;
import android.util.Log;

import com.dimitrisnismo.thumb.core.Categories;
import com.dimitrisnismo.thumb.core.Initials;
import com.dimitrisnismo.thumb.core.Keys;
import com.dimitrisnismo.thumb.core.Ranker;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The installed apps, the shortcuts the user put on this launcher, and how they all rank. They
 * load on a background thread; the order follows how often each is opened from this launcher
 * and is refreshed once a day so things stay where the thumb expects them.
 */
final class AppRepo {
    interface Listener {
        /** Called on the main thread. {@code ranked} is most used first, {@code alpha} is A to Z. */
        void onApps(List<AppEntry> ranked, List<AppEntry> alpha);
    }

    private static final String TAG = "ThumbApps";
    private static final String COUNT = "n:";
    private static final String ORDER = "order";
    private static final String ORDER_DAY = "orderDay";
    private static final String DECAY_DAY = "decayDay";
    private static final long RELOAD_DELAY_MS = 400L;

    private final Context ctx;
    private final SharedPreferences prefs;
    private final LauncherApps launcherApps;
    private final UserManager userManager;
    private final int iconPx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Map<String, Float> counts = new HashMap<>();
    private Listener listener;
    private int generation;
    private boolean started;
    private boolean forceSort;
    private boolean loading;

    /** What the last finished load produced, by key: an app that did not change keeps its entry and its icon. */
    private final Map<String, AppEntry> cache = new HashMap<>();
    /** Packages the system said changed since the last load that was delivered. */
    private final Set<String> changed = new HashSet<>();
    private boolean reloadPosted;

    private final Runnable reloadLater = new Runnable() {
        @Override
        public void run() {
            reloadPosted = false;
            if (started) reload();
        }
    };

    private final LauncherApps.Callback callback = new LauncherApps.Callback() {
        @Override
        public void onPackageRemoved(String packageName, UserHandle user) {
            packagesChanged(packageName);
        }

        @Override
        public void onPackageAdded(String packageName, UserHandle user) {
            packagesChanged(packageName);
        }

        @Override
        public void onPackageChanged(String packageName, UserHandle user) {
            packagesChanged(packageName);
        }

        @Override
        public void onPackagesAvailable(String[] packageNames, UserHandle user, boolean replacing) {
            packagesChanged(packageNames);
        }

        @Override
        public void onPackagesUnavailable(String[] packageNames, UserHandle user, boolean replacing) {
            packagesChanged(packageNames);
        }

        /**
         * Apps touch their shortcuts all the time (a chat app does on every message). Only the ones
         * on this launcher call for another look: one that is pinned now, or one the last load showed.
         */
        @Override
        public void onShortcutsChanged(String packageName, List<ShortcutInfo> shortcuts, UserHandle user) {
            if (packageName == null) return;
            boolean ours = false;
            if (shortcuts != null) {
                for (ShortcutInfo s : shortcuts) {
                    if (s != null && s.isPinned()) {
                        ours = true;
                        break;
                    }
                }
            }
            if (!ours) {
                for (AppEntry a : cache.values()) {
                    if (a.isShortcut() && packageName.equals(a.shortcutPackage)) {
                        ours = true;
                        break;
                    }
                }
            }
            // Nothing is marked as changed: a shortcut says itself when it was last touched (see addShortcuts).
            if (ours) packagesChanged();
        }
    };

    /**
     * The system reports changes in bursts (an update touches a package several times, a first
     * launch flips its components). Wait for the burst to pass, then read the list once.
     */
    private void packagesChanged(String... packageNames) {
        if (packageNames != null) {
            for (String p : packageNames) {
                if (p != null) changed.add(p);
            }
        }
        if (reloadPosted) return;
        reloadPosted = true;
        main.postDelayed(reloadLater, RELOAD_DELAY_MS);
    }

    AppRepo(Context context, SharedPreferences prefs, int iconPx) {
        this.ctx = context.getApplicationContext();
        this.prefs = prefs;
        this.iconPx = Math.max(48, iconPx);
        this.launcherApps = (LauncherApps) ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE);
        this.userManager = (UserManager) ctx.getSystemService(Context.USER_SERVICE);
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            if (e.getKey().startsWith(COUNT) && e.getValue() instanceof Float) {
                counts.put(e.getKey().substring(COUNT.length()), (Float) e.getValue());
            }
        }
    }

    void start(Listener l) {
        listener = l;
        if (!started) {
            started = true;
            try {
                launcherApps.registerCallback(callback, main);
            } catch (RuntimeException e) {
                Log.w(TAG, "no package callbacks", e);
            }
        }
        reload();
    }

    void stop() {
        listener = null;
        main.removeCallbacks(reloadLater);
        reloadPosted = false;
        if (started) {
            started = false;
            try {
                launcherApps.unregisterCallback(callback);
            } catch (RuntimeException e) {
                Log.w(TAG, "unregister failed", e);
            }
        }
        io.shutdownNow();
    }

    /** Reads the app list again; the listener hears about it when it is ready. */
    void reload() {
        fadeOldHabits();
        loading = true;
        final int gen = ++generation;
        final Map<String, Float> snapshot = new HashMap<>(counts);
        final Map<String, AppEntry> known = new HashMap<>(cache);
        final Set<String> stale = new HashSet<>(changed);
        final boolean force = forceSort;
        forceSort = false;
        try {
            io.execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        final Loaded loaded = load(snapshot, force, known, stale);
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                // A newer load is on its way; it still carries these changed packages.
                                if (gen != generation) return;
                                loading = false;
                                changed.removeAll(stale);
                                cache.clear();
                                for (AppEntry a : loaded.ranked) cache.put(a.key, a);
                                if (listener != null) listener.onApps(loaded.ranked, loaded.alpha);
                            }
                        });
                    } catch (Throwable t) {
                        Log.e(TAG, "loading apps failed", t);
                    }
                }
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "reload after stop", e);
        }
    }

    /** Once a day every count shrinks a little, so apps you stopped using drift outwards. */
    private void fadeOldHabits() {
        long day = today();
        if (counts.isEmpty() || prefs.getLong(DECAY_DAY, day) == day) {
            if (!prefs.contains(DECAY_DAY)) prefs.edit().putLong(DECAY_DAY, day).apply();
            return;
        }
        SharedPreferences.Editor edit = prefs.edit();
        for (Map.Entry<String, Float> e : counts.entrySet()) {
            float v = e.getValue() * 0.97f;
            e.setValue(v);
            edit.putFloat(COUNT + e.getKey(), v);
        }
        edit.putLong(DECAY_DAY, day).apply();
    }

    /** Order by use right now instead of waiting for tomorrow. */
    void resortNow() {
        forceSort = true;
        reload();
    }

    /** True when the saved order is from an earlier day and a reload would refresh it. */
    boolean orderIsStale() {
        return !loading && prefs.getLong(ORDER_DAY, -1L) != today();
    }

    void recordLaunch(AppEntry app) {
        Float old = counts.get(app.key);
        float now = (old == null ? 0f : old) + 1f;
        counts.put(app.key, now);
        prefs.edit().putFloat(COUNT + app.key, now).apply();
    }

    // ---- background work -----------------------------------------------------------------------

    private static final class Loaded {
        final List<AppEntry> ranked;
        final List<AppEntry> alpha;

        Loaded(List<AppEntry> ranked, List<AppEntry> alpha) {
            this.ranked = ranked;
            this.alpha = alpha;
        }
    }

    private Loaded load(Map<String, Float> launches, boolean force, Map<String, AppEntry> known, Set<String> stale) {
        List<AppEntry> apps = new ArrayList<>();
        List<UserHandle> users = null;
        try {
            users = launcherApps.getProfiles();
        } catch (RuntimeException e) {
            Log.w(TAG, "no profiles", e);
        }
        if (users == null || users.isEmpty()) {
            users = Collections.singletonList(Process.myUserHandle());
        }
        // Android hands shortcuts only to the phone's home app; anywhere else there are none to show.
        boolean shortcuts = false;
        try {
            shortcuts = launcherApps.hasShortcutHostPermission();
        } catch (RuntimeException e) {
            Log.w(TAG, "shortcut access unknown", e);
        }
        String self = ctx.getPackageName();
        for (UserHandle user : users) {
            List<LauncherActivityInfo> infos;
            long serial;
            try {
                infos = launcherApps.getActivityList(null, user);
                serial = userManager.getSerialNumberForUser(user);
            } catch (RuntimeException e) {
                Log.w(TAG, "profile not readable", e);
                continue;
            }
            if (infos == null) continue;
            for (LauncherActivityInfo info : infos) {
                try {
                    ComponentName cn = info.getComponentName();
                    if (cn == null || self.equals(cn.getPackageName())) continue;
                    CharSequence raw = info.getLabel();
                    String label = raw == null ? "" : raw.toString().trim();
                    if (TextUtils.isEmpty(label)) label = cn.getPackageName();
                    String key = cn.flattenToShortString() + "#" + serial;
                    AppEntry same = known.get(key);
                    if (same != null && same.label.equals(label) && !stale.contains(cn.getPackageName())) {
                        apps.add(same);
                    } else {
                        apps.add(new AppEntry(cn, user, label, key, render(info), categoryOf(info, cn, label)));
                    }
                } catch (RuntimeException e) {
                    Log.w(TAG, "skipping an app", e);
                }
            }
            if (shortcuts) addShortcuts(apps, user, serial, known, stale);
        }

        List<AppEntry> alpha = new ArrayList<>(apps);
        Collections.sort(alpha, alphaOrder());

        Map<String, AppEntry> byKey = new HashMap<>();
        List<String> keys = new ArrayList<>();
        for (AppEntry a : alpha) {
            if (byKey.put(a.key, a) == null) keys.add(a.key);
        }
        Map<String, Float> seeds = seeds();
        Map<String, Float> score = new HashMap<>();
        for (AppEntry a : alpha) {
            Float n = launches.get(a.key);
            Float s = a.component == null ? null : seeds.get(a.component.getPackageName());
            score.put(a.key, (n == null ? 0f : n) + (s == null ? 0f : s));
        }

        List<String> previous = readOrder();
        long day = today();
        boolean fresh = force || previous == null || prefs.getLong(ORDER_DAY, -1L) != day;
        List<String> order = fresh ? Ranker.sort(keys, score, previous) : Ranker.merge(keys, score, previous);
        if (fresh || !order.equals(previous)) {
            prefs.edit().putString(ORDER, TextUtils.join("\n", order)).putLong(ORDER_DAY, day).apply();
        }

        List<AppEntry> ranked = new ArrayList<>(order.size());
        for (String k : order) {
            AppEntry a = byKey.get(k);
            if (a != null) ranked.add(a);
        }
        List<AppEntry> alphaUnique = new ArrayList<>(keys.size());
        for (String k : keys) alphaUnique.add(byKey.get(k));
        return new Loaded(ranked, alphaUnique);
    }

    /**
     * The shortcuts the user put on this launcher: "Add to home screen" in a browser, a contact,
     * something inside an app. Android keeps the list; each one sits among the apps of its profile
     * and starts out in the tab of the app it comes from.
     */
    private void addShortcuts(List<AppEntry> into, UserHandle user, long serial, Map<String, AppEntry> known,
            Set<String> stale) {
        List<ShortcutInfo> pinned;
        try {
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
            pinned = launcherApps.getShortcuts(q, user);
        } catch (RuntimeException e) {
            Log.w(TAG, "shortcuts not readable", e);
            return;
        }
        if (pinned == null || pinned.isEmpty()) return;
        Map<String, String> tabOfPackage = new HashMap<>();
        for (AppEntry a : into) {
            if (a.component != null && !tabOfPackage.containsKey(a.component.getPackageName())) {
                tabOfPackage.put(a.component.getPackageName(), a.category);
            }
        }
        Set<String> seen = new HashSet<>();
        for (ShortcutInfo s : pinned) {
            try {
                if (s == null || s.getPackage() == null || s.getId() == null) continue;
                String key = Keys.shortcut(s.getPackage(), s.getId(), serial);
                if (!seen.add(key)) continue;
                String label = text(s.getShortLabel());
                if (label.isEmpty()) label = text(s.getLongLabel());
                if (label.isEmpty()) label = s.getPackage();
                // An app may touch its shortcuts many times a day; one it did not change keeps its entry.
                long stamp = s.getLastChangedTimestamp();
                AppEntry same = known.get(key);
                if (same != null && same.label.equals(label) && same.stamp == stamp && !stale.contains(s.getPackage())) {
                    into.add(same);
                } else {
                    String tab = tabOfPackage.get(s.getPackage());
                    into.add(AppEntry.shortcut(s.getPackage(), s.getId(), user, label, key, render(s),
                            tab == null ? Categories.MORE : tab, stamp));
                }
            } catch (RuntimeException e) {
                Log.w(TAG, "skipping a shortcut", e);
            }
        }
    }

    private static String text(CharSequence value) {
        return value == null ? "" : value.toString().trim();
    }

    /** A to Z by first letter then name, in the phone's language; names that start with no letter go last. */
    static Comparator<AppEntry> alphaOrder() {
        final Collator collator = Collator.getInstance();
        collator.setStrength(Collator.PRIMARY);
        return new Comparator<AppEntry>() {
            @Override
            public int compare(AppEntry a, AppEntry b) {
                boolean ha = "#".equals(a.initial);
                boolean hb = "#".equals(b.initial);
                if (ha != hb) return ha ? 1 : -1;
                int c = collator.compare(a.initial, b.initial);
                if (c != 0) return c;
                c = collator.compare(a.label, b.label);
                return c != 0 ? c : a.key.compareTo(b.key);
            }
        };
    }

    /** The tab an app falls into by itself, from what it declares and what it is called. */
    private static String categoryOf(LauncherActivityInfo info, ComponentName cn, String label) {
        int declared = Categories.A_UNDEFINED;
        boolean game = false;
        try {
            ApplicationInfo ai = info.getApplicationInfo();
            if (ai != null) {
                declared = ai.category;
                game = (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "no application info", e);
        }
        return Categories.of(declared, game, cn.getPackageName(), Initials.fold(label));
    }

    private List<String> readOrder() {
        String saved = prefs.getString(ORDER, null);
        if (TextUtils.isEmpty(saved)) return null;
        List<String> out = new ArrayList<>();
        Collections.addAll(out, saved.split("\n"));
        return out;
    }

    private static long today() {
        long now = System.currentTimeMillis();
        return (now + TimeZone.getDefault().getOffset(now)) / 86400000L;
    }

    private Bitmap render(LauncherActivityInfo info) {
        Drawable d = null;
        try {
            d = info.getBadgedIcon(0);
        } catch (RuntimeException e) {
            Log.w(TAG, "icon failed", e);
        }
        return draw(d);
    }

    /** A shortcut's own picture with the small mark of the app it comes from; that app's icon when it has none. */
    private Bitmap render(ShortcutInfo s) {
        Drawable d = null;
        try {
            d = launcherApps.getShortcutBadgedIconDrawable(s, ctx.getResources().getDisplayMetrics().densityDpi);
        } catch (RuntimeException e) {
            Log.w(TAG, "shortcut icon failed", e);
        }
        if (d == null) {
            try {
                d = ctx.getPackageManager().getApplicationIcon(s.getPackage());
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                Log.w(TAG, "no icon for " + s.getPackage(), e);
            }
        }
        return draw(d);
    }

    private Bitmap draw(Drawable d) {
        if (d == null) d = ctx.getPackageManager().getDefaultActivityIcon();
        Bitmap b = Bitmap.createBitmap(iconPx, iconPx, Bitmap.Config.ARGB_8888);
        try {
            Canvas c = new Canvas(b);
            d.setBounds(0, 0, iconPx, iconPx);
            d.draw(c);
        } catch (RuntimeException e) {
            Log.w(TAG, "icon draw failed", e);
        }
        return b;
    }

    /**
     * Before the launcher has seen any use, the usual suspects (phone, messages, browser, camera...)
     * get a small head start so the first screen looks sensible. A few real launches outweigh it.
     */
    private Map<String, Float> seeds() {
        Map<String, Float> out = new HashMap<>();
        PackageManager pm = ctx.getPackageManager();
        List<String> packages = new ArrayList<>();
        packages.add(resolve(pm, new Intent(Intent.ACTION_DIAL)));
        String sms = null;
        try {
            sms = Telephony.Sms.getDefaultSmsPackage(ctx);
        } catch (RuntimeException e) {
            Log.w(TAG, "no sms default", e);
        }
        packages.add(sms != null ? sms : resolve(pm, selector(Intent.CATEGORY_APP_MESSAGING)));
        packages.add(resolve(pm, new Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"))));
        packages.add(resolve(pm, new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)));
        packages.add(resolve(pm, new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0"))));
        packages.add(resolve(pm, selector(Intent.CATEGORY_APP_MUSIC)));
        packages.add(resolve(pm, new Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))));
        packages.add(resolve(pm, selector(Intent.CATEGORY_APP_GALLERY)));
        packages.add(resolve(pm, selector(Intent.CATEGORY_APP_CALENDAR)));
        packages.add(resolve(pm, new Intent(AlarmClock.ACTION_SHOW_ALARMS)));
        packages.add(resolve(pm, selector(Intent.CATEGORY_APP_CALCULATOR)));
        packages.add(resolve(pm, new Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI)));
        packages.add(resolve(pm, new Intent(Settings.ACTION_SETTINGS)));
        float value = 3f;
        for (String p : packages) {
            if (p != null && !out.containsKey(p)) out.put(p, value);
            value -= 0.2f;
        }
        return out;
    }

    private static Intent selector(String category) {
        return Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category);
    }

    private static String resolve(PackageManager pm, Intent intent) {
        try {
            ResolveInfo best = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY);
            if (best != null && best.activityInfo != null && !"android".equals(best.activityInfo.packageName)) {
                return best.activityInfo.packageName;
            }
            List<ResolveInfo> all = pm.queryIntentActivities(intent, 0);
            if (all != null) {
                for (ResolveInfo r : all) {
                    if (r.activityInfo != null && !"android".equals(r.activityInfo.packageName)) {
                        return r.activityInfo.packageName;
                    }
                }
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "resolve failed", e);
        }
        return null;
    }
}
