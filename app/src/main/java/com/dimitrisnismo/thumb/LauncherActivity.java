package com.dimitrisnismo.thumb;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.role.RoleManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.UserHandle;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.TextView;
import android.widget.Toast;

import com.dimitrisnismo.thumb.core.GridPlanner;
import com.dimitrisnismo.thumb.core.Metrics;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * The home screen. It owns the saved settings, the list of apps and the widget host, and turns
 * what the two layers report (an app tapped, a widget dropped) into real actions.
 */
public final class LauncherActivity extends Activity implements AppsView.Host, DockLayer.Host {
    private static final String TAG = "ThumbLauncher";
    private static final int HOST_ID = 0x7468;
    private static final int REQ_BIND = 11;
    private static final int REQ_CONFIG = 12;
    private static final int REQ_ROLE = 13;
    private static final int DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;

    private static final String P_LAYOUT = "layout";
    private static final String P_LEFT = "left";
    private static final String P_REACH = "reach";
    private static final String P_NEXT_ID = "nextId";
    private static final String P_PENDING = "pending";
    private static final String P_ASKED_HOME = "askedHome";

    private SharedPreferences prefs;
    private HomeView home;
    private AppRepo repo;
    private LauncherApps launcherApps;
    private AppWidgetManager widgetManager;
    private AppWidgetHost widgetHost;
    private float density;

    private List<AppEntry> rankedApps = Collections.emptyList();
    private Metrics metrics;
    private boolean dockLoaded;
    private int pendingWidgetId = -1;
    private boolean awaitingResult;
    private Dialog dialog;
    /** Work that needs the screen's metrics but arrived before the first layout. */
    private Runnable afterMetrics;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("launcher", MODE_PRIVATE);
        density = getResources().getDisplayMetrics().density;
        setUpWindow();

        launcherApps = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        widgetManager = AppWidgetManager.getInstance(getApplicationContext());
        widgetHost = new AppWidgetHost(getApplicationContext(), HOST_ID);
        pendingWidgetId = prefs.getInt(P_PENDING, -1);

        home = new HomeView(this);
        home.apps.setHost(this);
        home.dock.setHost(this);
        home.setLeftHanded(prefs.getBoolean(P_LEFT, false));
        home.apps.setLayout(prefs.getString(P_LAYOUT, AppsView.CLOUD));
        home.apps.setShowReach(prefs.getBoolean(P_REACH, true));
        home.setListener(new HomeView.Listener() {
            @Override
            public void onMetrics(Metrics m) {
                metrics = m;
                if (!dockLoaded) {
                    dockLoaded = true;
                    loadDock();
                } else {
                    refitDock();
                }
                Log.i(TAG, describe(m));
                if (afterMetrics != null) {
                    Runnable r = afterMetrics;
                    afterMetrics = null;
                    r.run();
                }
            }
        });
        setContentView(home);

        repo = new AppRepo(this, prefs, Math.round(60f * density));
        repo.start(new AppRepo.Listener() {
            @Override
            public void onApps(List<AppEntry> ranked, List<AppEntry> alpha) {
                rankedApps = ranked;
                home.apps.setApps(ranked, alpha);
            }
        });

        if (!prefs.getBoolean(P_ASKED_HOME, false)) {
            home.post(new Runnable() {
                @Override
                public void run() {
                    offerToBeHome();
                }
            });
        }
    }

    /** Draw behind the status and navigation bars; the layout keeps clear of them itself. */
    @SuppressWarnings("deprecation")
    private void setUpWindow() {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
            w.setStatusBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        try {
            widgetHost.startListening();
        } catch (RuntimeException e) {
            Log.w(TAG, "widget host did not start", e);
        }
        if (repo.orderIsStale()) repo.reload();
    }

    @Override
    protected void onStop() {
        super.onStop();
        try {
            widgetHost.stopListening();
        } catch (RuntimeException e) {
            Log.w(TAG, "widget host did not stop", e);
        }
        if (!awaitingResult) {
            // Coming back from an app always finds the launcher in its resting state.
            home.apps.resetTransient();
            home.setPulled(false, false);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // Home pressed while already home: back to the resting state.
        if (intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
                && intent.hasCategory(Intent.CATEGORY_HOME)) {
            closeDialog();
            home.setPulled(false, true);
            home.apps.resetTransient();
        }
    }

    @Override
    protected void onDestroy() {
        closeDialog();
        repo.stop();
        super.onDestroy();
    }

    /** A home screen never closes on Back; Back only undoes what is open. */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (home.isPulled()) {
            home.setPulled(false, true);
        } else {
            home.apps.clearFilter();
        }
    }

    // ---- small helpers ------------------------------------------------------------------------

    /** One line for the log with where things are, in pixels. The emulator check reads it. */
    private String describe(Metrics m) {
        float d = density;
        return "metrics"
                + " w=" + Math.round(m.w * d) + " h=" + Math.round(m.h * d)
                + " top=" + Math.round(m.insetTop * d) + " bottom=" + Math.round(m.insetBottom * d)
                + " rows=" + m.rows + " scale=" + Math.round(m.scale * 1000f)
                + " switchLeft=" + Math.round(m.switchLeft * d) + " switchTop=" + Math.round(m.switchTop * d)
                + " switchW=" + Math.round(m.switchW * d) + " switchH=" + Math.round(m.switchH * d)
                + " handleX=" + Math.round((m.handleLeft() + m.handleRight()) / 2f * d)
                + " handleY=" + Math.round((m.handleTop + 15f) * d)
                + " addX=" + Math.round((m.addLeft() + m.addRight()) / 2f * d)
                + " shift=" + Math.round(m.shift * d)
                + " cellW=" + Math.round(m.cellW * d) + " cellH=" + Math.round(m.cellH * d)
                + " gap=" + Math.round(Metrics.GAP * d) + " side=" + Math.round(Metrics.SIDE * d)
                + " dockTop=" + Math.round(m.dockTop * d)
                + " hingeX=" + Math.round(m.hingeX() * d) + " hingeY=" + Math.round(m.hingeY() * d)
                + " artX0=" + Math.round(m.x(0f) * d) + " artY0=" + Math.round(m.y(0f) * d)
                + " artUnit=" + Math.round(m.scale * d * 1000f);
    }

    private void toast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private void closeDialog() {
        if (dialog != null) {
            try {
                dialog.dismiss();
            } catch (RuntimeException e) {
                Log.w(TAG, "dialog already gone", e);
            }
            dialog = null;
        }
    }

    /** Shows a dialog at the bottom of the screen, where the thumb is. */
    private void show(Dialog d) {
        if (isFinishing() || isDestroyed()) return;
        closeDialog();
        dialog = d;
        Window w = d.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.y = Math.round(28f * density);
            w.setAttributes(lp);
        }
        try {
            d.show();
            keepInReach(d);
        } catch (RuntimeException e) {
            Log.w(TAG, "dialog not shown", e);
            dialog = null;
        }
    }

    /** A long list would fill the screen; keep the dialog in the lower part, where the thumb is. */
    private void keepInReach(final Dialog d) {
        final Window w = d.getWindow();
        if (w == null) return;
        final View decor = w.getDecorView();
        final int max = Math.round(getResources().getDisplayMetrics().heightPixels * 0.58f);
        decor.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override
            public void onGlobalLayout() {
                if (decor.getHeight() <= 0) return;
                decor.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                if (d.isShowing() && decor.getHeight() > max) w.setLayout(decor.getWidth(), max);
            }
        });
    }

    private void safeStart(Intent intent) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.w(TAG, "nothing to open " + intent, e);
            toast(R.string.not_supported);
        }
    }

    // ---- what the app zone asks for -------------------------------------------------------------

    @Override
    public void open(AppEntry app, Rect from) {
        try {
            Bundle options = null;
            if (from != null && !from.isEmpty()) {
                int[] at = new int[2];
                home.getLocationOnScreen(at);
                options = ActivityOptions.makeClipRevealAnimation(home, from.left - at[0], from.top - at[1],
                        from.width(), from.height()).toBundle();
            }
            launcherApps.startMainActivity(app.component, app.user, from, options);
            repo.recordLaunch(app);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not open " + app.key, e);
            toast(R.string.cant_open);
        }
    }

    @Override
    public void appMenu(final AppEntry app) {
        CharSequence[] items = {getString(R.string.app_info), getString(R.string.app_uninstall)};
        show(new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(app.label)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            try {
                                launcherApps.startAppDetailsActivity(app.component, app.user, null, null);
                            } catch (RuntimeException e) {
                                toast(R.string.not_supported);
                            }
                        } else {
                            Intent i = new Intent(Intent.ACTION_DELETE,
                                    Uri.fromParts("package", app.component.getPackageName(), null));
                            i.putExtra(Intent.EXTRA_USER, app.user);
                            safeStart(i);
                        }
                    }
                })
                .create());
    }

    @Override
    public void optionsMenu() {
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        final boolean left = prefs.getBoolean(P_LEFT, false);
        final boolean reach = prefs.getBoolean(P_REACH, true);

        labels.add(getString(R.string.menu_add_widget));
        actions.add(new Runnable() {
            @Override
            public void run() {
                addWidget();
            }
        });
        labels.add(getString(left ? R.string.menu_right : R.string.menu_left));
        actions.add(new Runnable() {
            @Override
            public void run() {
                prefs.edit().putBoolean(P_LEFT, !left).apply();
                home.setLeftHanded(!left);
            }
        });
        labels.add(getString(reach ? R.string.menu_reach_off : R.string.menu_reach_on));
        actions.add(new Runnable() {
            @Override
            public void run() {
                prefs.edit().putBoolean(P_REACH, !reach).apply();
                home.apps.setShowReach(!reach);
            }
        });
        labels.add(getString(R.string.menu_resort));
        actions.add(new Runnable() {
            @Override
            public void run() {
                repo.resortNow();
            }
        });
        if (!isDefaultHome()) {
            labels.add(getString(R.string.menu_home));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    askToBeHome();
                }
            });
        }
        show(new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(R.string.app_name)
                .setItems(labels.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which >= 0 && which < actions.size()) actions.get(which).run();
                    }
                })
                .create());
    }

    @Override
    public void search() {
        if (isFinishing() || isDestroyed()) return;
        closeDialog();
        dialog = new SearchDialog(this, rankedApps, new SearchDialog.Listener() {
            @Override
            public void onPick(AppEntry app) {
                open(app, null);
            }
        });
        try {
            dialog.show();
        } catch (RuntimeException e) {
            Log.w(TAG, "search not shown", e);
            dialog = null;
        }
    }

    /** Pulls the notification shade down, so the top of the screen never has to be reached. */
    @Override
    @SuppressLint("WrongConstant")
    public void notifications() {
        try {
            Object service = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(service);
        } catch (Throwable t) {
            Log.w(TAG, "cannot open notifications", t);
            toast(R.string.not_supported);
        }
    }

    @Override
    public void systemSettings() {
        safeStart(new Intent(Settings.ACTION_SETTINGS));
    }

    @Override
    public void layoutPicked(String layout) {
        prefs.edit().putString(P_LAYOUT, layout).apply();
    }

    // ---- being the home app -----------------------------------------------------------------------

    private boolean isDefaultHome() {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo r = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Once, on the first start: offer to become the home screen. It stays in the menu afterwards. */
    private void offerToBeHome() {
        prefs.edit().putBoolean(P_ASKED_HOME, true).apply();
        if (isDefaultHome()) return;
        show(new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(R.string.home_prompt_title)
                .setMessage(R.string.home_prompt_text)
                .setNegativeButton(R.string.home_prompt_no, null)
                .setPositiveButton(R.string.home_prompt_yes, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        askToBeHome();
                    }
                })
                .create());
    }

    private void askToBeHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                RoleManager roles = getSystemService(RoleManager.class);
                if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME)
                        && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                    awaitingResult = true;
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_ROLE);
                    return;
                }
            } catch (RuntimeException e) {
                awaitingResult = false;
                Log.w(TAG, "role request failed", e);
            }
        }
        try {
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (RuntimeException e) {
            safeStart(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    // ---- what the dock asks for ---------------------------------------------------------------------

    @Override
    public void togglePulled() {
        home.setPulled(!home.isPulled(), true);
    }

    @Override
    public void widgetsChanged() {
        saveDock();
    }

    @Override
    public void removeWidget(DockItem item) {
        home.dock.removeItem(item);
        drop(item);
        saveDock();
    }

    @Override
    public void tileTapped(DockItem item) {
        // Only the built-in tiles open something; a hosted widget handles its own taps.
        if (item.isApp()) return;
        Intent i = DockItem.CLOCK.equals(item.kind)
                ? new Intent(AlarmClock.ACTION_SHOW_ALARMS)
                : new Intent(Intent.ACTION_POWER_USAGE_SUMMARY);
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            Log.w(TAG, "tile has nothing to open", e);
        }
    }

    // ---- the dock's contents ---------------------------------------------------------------------------

    private int nextId() {
        int id = prefs.getInt(P_NEXT_ID, 1);
        prefs.edit().putInt(P_NEXT_ID, id + 1).apply();
        return id;
    }

    private void saveDock() {
        DockItem.save(prefs, home.dock.items());
        StringBuilder b = new StringBuilder("dock");
        for (DockItem it : home.dock.items()) {
            b.append(' ').append(it.kind).append('@').append(it.c).append(',').append(it.r)
                    .append(':').append(it.w).append('x').append(it.h);
        }
        Log.i(TAG, b.toString());
    }

    private static GridPlanner.Item find(List<GridPlanner.Item> items, int id) {
        for (GridPlanner.Item it : items) {
            if (it.id == id) return it;
        }
        return null;
    }

    /** First run: a clock and the battery, so there is something to hold and move straight away. */
    private List<DockItem> defaults() {
        List<DockItem> out = new ArrayList<>();
        out.add(new DockItem(nextId(), DockItem.CLOCK, -1, 0, 0, 2, Math.min(2, metrics.rows)));
        out.add(new DockItem(nextId(), DockItem.BATTERY, -1, 2, 0, 1, 1));
        return out;
    }

    private View contentFor(DockItem it) {
        if (DockItem.CLOCK.equals(it.kind)) return new ClockTile(this);
        if (DockItem.BATTERY.equals(it.kind)) return new BatteryTile(this);
        try {
            AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(it.widgetId);
            if (info == null) return null;
            AppWidgetHostView view = widgetHost.createView(this, it.widgetId, info);
            view.setPadding(0, 0, 0, 0);
            return view;
        } catch (RuntimeException e) {
            Log.w(TAG, "widget " + it.widgetId + " could not be shown", e);
            return null;
        }
    }

    /** Forgets a widget for good, releasing its id with the system. */
    private void drop(DockItem it) {
        if (!it.isApp() || it.widgetId < 0) return;
        try {
            widgetHost.deleteAppWidgetId(it.widgetId);
        } catch (RuntimeException e) {
            Log.w(TAG, "widget id not released", e);
        }
    }

    private void loadDock() {
        List<DockItem> saved = DockItem.load(prefs);
        if (saved == null) saved = defaults();
        List<GridPlanner.Item> fitted = GridPlanner.fit(DockItem.toItems(saved), Metrics.COLS, metrics.rows);
        for (DockItem it : saved) {
            GridPlanner.Item f = find(fitted, it.id);
            View content = f == null ? null : contentFor(it);
            if (content == null) {
                drop(it);
                continue;
            }
            it.c = f.c;
            it.r = f.r;
            it.w = f.w;
            it.h = f.h;
            home.dock.addItem(it, content);
        }
        releaseOrphans();
        saveDock();
    }

    /** The grid changed shape (another hand does not change it, another screen size can). */
    private void refitDock() {
        List<DockItem> items = new ArrayList<>(home.dock.items());
        List<GridPlanner.Item> fitted = GridPlanner.fit(DockItem.toItems(items), Metrics.COLS, metrics.rows);
        boolean changed = false;
        for (DockItem it : items) {
            GridPlanner.Item f = find(fitted, it.id);
            if (f == null) {
                home.dock.removeItem(it);
                drop(it);
                changed = true;
            } else if (f.c != it.c || f.r != it.r || f.w != it.w || f.h != it.h) {
                it.c = f.c;
                it.r = f.r;
                it.w = f.w;
                it.h = f.h;
                changed = true;
            }
        }
        if (changed) {
            home.dock.relayout();
            saveDock();
        }
    }

    /** Releases widget ids the system still holds for us but that are in no card. */
    private void releaseOrphans() {
        try {
            int[] ids = widgetHost.getAppWidgetIds();
            if (ids == null) return;
            for (int id : ids) {
                if (id == pendingWidgetId) continue;
                boolean used = false;
                for (DockItem it : home.dock.items()) {
                    if (it.widgetId == id) used = true;
                }
                if (!used) widgetHost.deleteAppWidgetId(id);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "orphan check failed", e);
        }
    }

    /** Finds room for a new card, moving the others as little as possible. False when the dock is full. */
    private boolean place(DockItem item, View content) {
        List<DockItem> items = home.dock.items();
        List<GridPlanner.Item> plan = GridPlanner.insert(DockItem.toItems(items), item.toItem(), Metrics.COLS, metrics.rows);
        if (plan == null) return false;
        DockItem.apply(items, plan);
        GridPlanner.Item mine = find(plan, item.id);
        if (mine != null) {
            item.c = mine.c;
            item.r = mine.r;
        }
        home.dock.addItem(item, content);
        home.dock.relayout();
        saveDock();
        return true;
    }

    private boolean hasRoomFor(int w, int h) {
        return GridPlanner.insert(DockItem.toItems(home.dock.items()),
                new GridPlanner.Item(-1, 0, 0, w, h), Metrics.COLS, metrics.rows) != null;
    }

    /** How many cells a widget needs here, from the smallest size it says it can be. */
    private int[] spanOf(AppWidgetProviderInfo info) {
        float minW = info.minWidth / density;
        float minH = info.minHeight / density;
        int sx = (int) Math.ceil((minW + Metrics.GAP) / (metrics.cellW + Metrics.GAP));
        int sy = (int) Math.ceil((minH + Metrics.GAP) / (metrics.cellH + Metrics.GAP));
        if (Build.VERSION.SDK_INT >= 31) {
            if (info.minWidth <= 0 && info.targetCellWidth > 0) sx = info.targetCellWidth;
            if (info.minHeight <= 0 && info.targetCellHeight > 0) sy = info.targetCellHeight;
        }
        return new int[] {Math.max(1, Math.min(Metrics.COLS, sx)), Math.max(1, Math.min(metrics.rows, sy))};
    }

    // ---- adding a widget ------------------------------------------------------------------------------------

    private static final class Choice {
        String title;
        String detail;
        String tile;
        AppWidgetProviderInfo info;
    }

    @Override
    public void addWidget() {
        if (metrics == null) return;
        final List<Choice> choices = widgetChoices();
        BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return choices.size();
            }

            @Override
            public Object getItem(int position) {
                return choices.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = convertView != null ? convertView
                        : LayoutInflater.from(parent.getContext()).inflate(android.R.layout.simple_list_item_2, parent, false);
                Choice c = choices.get(position);
                TextView first = row.findViewById(android.R.id.text1);
                TextView second = row.findViewById(android.R.id.text2);
                if (first != null) first.setText(c.title);
                if (second != null) second.setText(c.detail);
                return row;
            }
        };
        show(new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(R.string.pick_widget)
                .setAdapter(adapter, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which < 0 || which >= choices.size()) return;
                        Choice c = choices.get(which);
                        if (c.tile != null) {
                            addTile(c.tile);
                        } else {
                            addAppWidget(c.info);
                        }
                    }
                })
                .create());
    }

    private List<Choice> widgetChoices() {
        List<Choice> out = new ArrayList<>();
        boolean hasClock = false;
        boolean hasBattery = false;
        for (DockItem it : home.dock.items()) {
            if (DockItem.CLOCK.equals(it.kind)) hasClock = true;
            if (DockItem.BATTERY.equals(it.kind)) hasBattery = true;
        }
        String own = getString(R.string.app_name);
        if (!hasClock) {
            Choice c = new Choice();
            c.title = getString(R.string.tile_clock);
            c.detail = own + " \u00b7 2 \u00d7 " + Math.min(2, metrics.rows);
            c.tile = DockItem.CLOCK;
            out.add(c);
        }
        if (!hasBattery) {
            Choice c = new Choice();
            c.title = getString(R.string.tile_battery);
            c.detail = own + " \u00b7 1 \u00d7 1";
            c.tile = DockItem.BATTERY;
            out.add(c);
        }

        List<Choice> fromApps = new ArrayList<>();
        PackageManager pm = getPackageManager();
        List<UserHandle> users = null;
        try {
            users = launcherApps.getProfiles();
        } catch (RuntimeException e) {
            Log.w(TAG, "no profiles", e);
        }
        if (users == null || users.isEmpty()) users = Collections.singletonList(Process.myUserHandle());
        for (UserHandle user : users) {
            List<AppWidgetProviderInfo> infos;
            try {
                infos = widgetManager.getInstalledProvidersForProfile(user);
            } catch (RuntimeException e) {
                Log.w(TAG, "widgets of a profile not readable", e);
                continue;
            }
            if (infos == null) continue;
            for (AppWidgetProviderInfo info : infos) {
                try {
                    if (info == null || info.provider == null) continue;
                    Choice c = new Choice();
                    String label = info.loadLabel(pm);
                    String app;
                    try {
                        app = String.valueOf(pm.getApplicationLabel(
                                pm.getApplicationInfo(info.provider.getPackageName(), 0)));
                    } catch (PackageManager.NameNotFoundException e) {
                        app = info.provider.getPackageName();
                    }
                    int[] span = spanOf(info);
                    c.title = label == null || label.trim().isEmpty() ? app : label;
                    c.detail = app + " \u00b7 " + span[0] + " \u00d7 " + span[1];
                    c.info = info;
                    fromApps.add(c);
                } catch (RuntimeException e) {
                    Log.w(TAG, "skipping a widget", e);
                }
            }
        }
        final Collator collator = Collator.getInstance();
        Collections.sort(fromApps, new Comparator<Choice>() {
            @Override
            public int compare(Choice a, Choice b) {
                int c = collator.compare(a.detail, b.detail);
                return c != 0 ? c : collator.compare(a.title, b.title);
            }
        });
        out.addAll(fromApps);
        return out;
    }

    private void addTile(String kind) {
        boolean clock = DockItem.CLOCK.equals(kind);
        int w = clock ? 2 : 1;
        int h = clock ? Math.min(2, metrics.rows) : 1;
        DockItem item = new DockItem(nextId(), kind, -1, 0, 0, w, h);
        if (!place(item, contentFor(item))) toast(R.string.no_room);
    }

    private void setPending(int id) {
        pendingWidgetId = id;
        prefs.edit().putInt(P_PENDING, id).apply();
    }

    private void abandon(int id) {
        if (id >= 0) {
            try {
                widgetHost.deleteAppWidgetId(id);
            } catch (RuntimeException e) {
                Log.w(TAG, "widget id not released", e);
            }
        }
        setPending(-1);
    }

    /** Step 1: reserve an id and ask the system to bind the widget to it (it may ask the user). */
    private void addAppWidget(AppWidgetProviderInfo info) {
        int[] span = spanOf(info);
        if (!hasRoomFor(span[0], span[1])) {
            toast(R.string.no_room);
            return;
        }
        int id;
        try {
            id = widgetHost.allocateAppWidgetId();
        } catch (RuntimeException e) {
            Log.w(TAG, "no widget id", e);
            toast(R.string.cant_add);
            return;
        }
        setPending(id);
        boolean bound = false;
        try {
            bound = widgetManager.bindAppWidgetIdIfAllowed(id, info.getProfile(), info.provider, null);
        } catch (RuntimeException e) {
            Log.w(TAG, "bind refused", e);
        }
        if (bound) {
            configureOrFinish(id);
            return;
        }
        Intent ask = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
        ask.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        ask.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider);
        ask.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile());
        try {
            awaitingResult = true;
            startActivityForResult(ask, REQ_BIND);
        } catch (RuntimeException e) {
            awaitingResult = false;
            Log.w(TAG, "cannot ask to bind", e);
            abandon(id);
            toast(R.string.cant_add);
        }
    }

    /** Step 2: some widgets have a set-up screen of their own. */
    private void configureOrFinish(int id) {
        AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
        if (info == null) {
            abandon(id);
            toast(R.string.cant_add);
            return;
        }
        boolean optional = Build.VERSION.SDK_INT >= 28
                && (info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
        if (info.configure != null && !optional) {
            try {
                awaitingResult = true;
                widgetHost.startAppWidgetConfigureActivityForResult(this, id, 0, REQ_CONFIG, null);
                return;
            } catch (RuntimeException e) {
                awaitingResult = false;
                Log.w(TAG, "set-up screen did not open; adding as is", e);
            }
        }
        finishAdd(id, info);
    }

    /** Step 3: make the view and put it in the dock. */
    private void finishAdd(int id, AppWidgetProviderInfo info) {
        if (metrics == null) {
            abandon(id);
            return;
        }
        int[] span = spanOf(info);
        DockItem item = new DockItem(nextId(), DockItem.APP, id, 0, 0, span[0], span[1]);
        View content = contentFor(item);
        if (content == null) {
            abandon(id);
            toast(R.string.cant_add);
            return;
        }
        if (!place(item, content)) {
            abandon(id);
            toast(R.string.no_room);
            return;
        }
        setPending(-1);
    }

    @Override
    protected void onActivityResult(final int requestCode, final int resultCode, final Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        awaitingResult = false;
        if (requestCode != REQ_BIND && requestCode != REQ_CONFIG) return;
        if (metrics == null) {
            // The activity was rebuilt while the system's screen was up; finish once laid out.
            afterMetrics = new Runnable() {
                @Override
                public void run() {
                    onActivityResult(requestCode, resultCode, data);
                }
            };
            return;
        }
        int id = pendingWidgetId;
        if (data != null) id = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        if (id < 0) return;
        if (resultCode != RESULT_OK) {
            abandon(id);
            return;
        }
        if (requestCode == REQ_BIND) {
            configureOrFinish(id);
        } else {
            AppWidgetProviderInfo info = widgetManager.getAppWidgetInfo(id);
            if (info == null) {
                abandon(id);
                toast(R.string.cant_add);
            } else {
                finishAdd(id, info);
            }
        }
    }
}
