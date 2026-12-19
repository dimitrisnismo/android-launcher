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
import android.content.IntentSender;
import android.content.SharedPreferences;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.AlarmClock;
import android.provider.Settings;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.dimitrisnismo.thumb.core.Bar;
import com.dimitrisnismo.thumb.core.Categories;
import com.dimitrisnismo.thumb.core.GridPlanner;
import com.dimitrisnismo.thumb.core.HomeGrid;
import com.dimitrisnismo.thumb.core.Library;
import com.dimitrisnismo.thumb.core.Metrics;
import com.dimitrisnismo.thumb.core.Shelf;

import java.lang.ref.WeakReference;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The home screen. It owns the saved settings, the list of apps and the widget host, decides
 * what the app zone shows (the home screen's few apps, the menu, a tab, a folder), and turns
 * what the layers report (an app tapped, a swipe, a widget dropped) into real actions.
 */
public final class LauncherActivity extends Activity
        implements AppsView.Host, DockLayer.Host, FolderView.Host, SettingsSheet.Host {
    private static final String TAG = "ThumbLauncher";
    private static final int REQ_BIND = 11;
    private static final int REQ_CONFIG = 12;
    private static final int REQ_ROLE = 13;
    private static final int REQ_SHORTCUT = 14;
    static final int DIALOG_THEME = android.R.style.Theme_DeviceDefault_Dialog_Alert;
    /** How many of an app's own shortcuts its menu lists to open, and how many it offers to pin. */
    private static final int MAX_SHORTCUTS = 4;
    private static final int MAX_PINNABLE = 12;

    private static final String P_NEXT_ID = "nextId";
    private static final String P_PENDING = "pending";
    /** Whether the welcome with the tips has been shown. */
    private static final String P_WELCOMED = "welcomed2";
    /** Whether someone who knew the launcher before its present look has been told what changed. */
    private static final String P_NEWS = "news4";
    /** On the way from the launcher's own icon to the home screen: when the icon was tapped, to show the settings. */
    private static final String EXTRA_SETTINGS_AT = "com.dimitrisnismo.thumb.SETTINGS_AT";

    private SharedPreferences prefs;
    private Store store;
    private HomeView home;
    private AppRepo repo;
    private LauncherApps launcherApps;
    private AppWidgetManager widgetManager;
    private AppWidgetHost widgetHost;
    private float density;

    /** Every installed app as the repo last reported it, most used first. */
    private List<AppEntry> allRanked = Collections.emptyList();
    private final List<String> rankedKeys = new ArrayList<>();
    private final Map<String, AppEntry> byKey = new HashMap<>();
    private final Map<String, String> categories = new HashMap<>();
    /** The folders as the app zone shows them right now, by folder id. */
    private final Map<String, AppEntry> folderEntries = new HashMap<>();
    /** The tab the open menu is on. */
    private String tab = Categories.ALL;

    /**
     * The home screen that is alive. There can be two for a moment: the one opened from the app's
     * icon, and the one the system starts when Home is pressed. The newer one takes over.
     */
    private static WeakReference<LauncherActivity> live;

    /** What the app zone was last given, so a reload that changes nothing touches nothing. */
    private List<AppEntry> shownHome = Collections.emptyList();
    private List<AppEntry> shownRanked = Collections.emptyList();
    private List<String> shownTabs = Collections.emptyList();
    private String shownTab = "";
    private boolean listening;

    private Metrics metrics;
    private boolean dockLoaded;
    /** How many places the home screen had when it was last worked out. */
    private int builtPlaces = -1;
    /**
     * Widgets the dock has no room for right now: it had more rows when they were put there. They
     * keep everything that is theirs and come back as soon as there is room again.
     */
    private final List<DockItem> parked = new ArrayList<>();
    private int pendingWidgetId = -1;
    private boolean awaitingResult;
    private Dialog dialog;
    /** Work that needs the screen's metrics but arrived before the first layout. */
    private Runnable afterMetrics;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        Intent startedBy = getIntent();
        boolean asHome = startedBy != null && startedBy.hasCategory(Intent.CATEGORY_HOME);
        if (!asHome && isDefaultHome()) {
            // Already the phone's home screen, and this is its own icon tapped among the apps: go to
            // the real one and show the settings there, which is what a launcher's own icon is for.
            try {
                startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .putExtra(EXTRA_SETTINGS_AT, SystemClock.uptimeMillis())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException e) {
                Log.w(TAG, "home did not open", e);
            }
            finish();
            return;
        }
        LauncherActivity older = live == null ? null : live.get();
        if (older != null && older != this && !older.isFinishing() && !older.isDestroyed()) {
            Log.i(TAG, "a newer home screen takes over");
            older.finishAndRemoveTask();
        }
        live = new WeakReference<>(this);

        prefs = getSharedPreferences(Store.FILE, MODE_PRIVATE);
        store = Store.of(this);
        density = getResources().getDisplayMetrics().density;
        setUpWindow();

        launcherApps = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        widgetManager = AppWidgetManager.getInstance(getApplicationContext());
        widgetHost = Widgets.host(this);
        pendingWidgetId = prefs.getInt(P_PENDING, -1);

        home = new HomeView(this);
        home.apps.setHost(this);
        home.dock.setHost(this);
        home.folder.setHost(this);
        home.setLeftHanded(store.left());
        home.setLayout(store.layout());
        home.setSetup(store.setup());
        home.apps.setShowReach(store.reach());
        home.apps.setBarMode(store.always(), store.tabs());
        home.backdrop.set(store.wallpaper(), store.dim());
        home.setAlways(store.always());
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
                // A screen that holds another number of apps than was counted on: count again.
                if (builtPlaces >= 0 && builtPlaces != m.homePlaces) rebuild(false);
                Log.i(TAG, describe(m));
                logTabs();
                logCloud();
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
                allRanked = ranked;
                rankedKeys.clear();
                byKey.clear();
                categories.clear();
                for (AppEntry a : ranked) {
                    rankedKeys.add(a.key);
                    byKey.put(a.key, a);
                    categories.put(a.key, a.category);
                }
                rebuild(false);
            }
        });

        if (!prefs.getBoolean(P_WELCOMED, false)) {
            home.post(new Runnable() {
                @Override
                public void run() {
                    welcome();
                }
            });
        } else if (!prefs.getBoolean(P_NEWS, false)) {
            home.post(new Runnable() {
                @Override
                public void run() {
                    whatChanged();
                }
            });
        } else {
            settingsIfAsked(startedBy);
        }
    }

    /** Opens the settings when this start came from the launcher's own icon a moment ago. */
    private void settingsIfAsked(Intent intent) {
        if (intent == null || home == null) return;
        long at = intent.getLongExtra(EXTRA_SETTINGS_AT, 0L);
        if (at <= 0L || Math.abs(SystemClock.uptimeMillis() - at) > 5000L) return;
        home.post(new Runnable() {
            @Override
            public void run() {
                settings();
            }
        });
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
        if (repo == null) return;
        if (!listening) {
            listening = true;
            Widgets.start(this);
        }
        if (repo.orderIsStale()) repo.reload();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (repo == null) return;
        if (listening) {
            listening = false;
            Widgets.stop();
        }
        if (!awaitingResult) {
            // Coming back from an app always finds the launcher at rest: the home screen, nothing open.
            home.hideFolder(false);
            home.apps.resetTransient();
            home.setPulled(false, false);
            closeMenu(false);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (home == null || intent == null || !Intent.ACTION_MAIN.equals(intent.getAction())) return;
        boolean homeKey = intent.hasCategory(Intent.CATEGORY_HOME);
        // The launcher's own icon, tapped among the apps while it is the home screen: its settings.
        boolean ownIcon = !homeKey && intent.hasCategory(Intent.CATEGORY_LAUNCHER) && isDefaultHome();
        if (!homeKey && !ownIcon) return;
        // Home pressed while already home: back to the resting state.
        backHome();
        if (ownIcon) {
            Log.i(TAG, "own icon: settings");
            settings();
        } else {
            settingsIfAsked(intent);
        }
    }

    @Override
    protected void onDestroy() {
        closeDialog();
        if (repo != null) repo.stop();
        if (listening) {
            listening = false;
            Widgets.stop();
        }
        if (live != null && live.get() == this) live = null;
        super.onDestroy();
    }

    /** A home screen never closes on Back; Back only undoes what is open, the newest first. */
    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (home == null) return;
        if (home.folder.isShowing()) {
            home.hideFolder(true);
        } else if (home.isPulled()) {
            home.setPulled(false, true);
        } else if (home.apps.clearFilter()) {
            Log.i(TAG, "filter cleared");
        } else if (home.isMenuOpen()) {
            closeMenu(true);
        } else if (!Categories.ALL.equals(tab)) {
            tab = Categories.ALL;
            rebuild(true);
        }
    }

    // ---- small helpers ------------------------------------------------------------------------

    /** One line for the log with where things are, in pixels. The emulator check reads it. */
    private String describe(Metrics m) {
        float d = density;
        return "metrics"
                + " w=" + Math.round(m.w * d) + " h=" + Math.round(m.h * d)
                + " top=" + Math.round(m.insetTop * d) + " bottom=" + Math.round(m.insetBottom * d)
                + " rows=" + m.rows + " places=" + m.homePlaces + " zoneTop=" + Math.round(m.zoneTop * d)
                + " clipTop=" + Math.round(m.clipTop * d) + " scale=" + Math.round(m.scale * 1000f)
                + " barY=" + Math.round((m.barTop + m.barH / 2f) * d)
                + " farX=" + Math.round((Bar.farLeft(m) + Bar.farRight(m)) / 2f * d)
                + " searchX=" + Math.round((Bar.searchLeft(m, Bar.PILL_SPLIT) + Bar.searchRight(m, Bar.PILL_SPLIT)) / 2f * d)
                + " appsX=" + Math.round((Bar.appsLeft(m) + Bar.appsRight(m)) / 2f * d)
                + " tabSearchX=" + Math.round((Bar.searchLeft(m, Bar.PILL_TABS) + Bar.searchRight(m, Bar.PILL_TABS)) / 2f * d)
                + " handleX=" + Math.round((m.handleLeft() + m.handleRight()) / 2f * d)
                + " handleY=" + Math.round((m.handleTop + 15f) * d)
                + " addX=" + Math.round((m.addLeft() + m.addRight()) / 2f * d)
                + " shift=" + Math.round(m.shift * d)
                + " cellW=" + Math.round(m.cellW * d) + " cellH=" + Math.round(m.cellH * d)
                + " gap=" + Math.round(Metrics.GAP * d) + " side=" + Math.round(Metrics.SIDE * d)
                + " dockTop=" + Math.round(m.dockTop * d)
                + " hingeX=" + Math.round(m.hingeX() * d) + " hingeY=" + Math.round(m.hingeY() * d)
                + " artX0=" + Math.round(m.x(0f) * d) + " artY0=" + Math.round(m.y(0f) * d)
                + " artUnit=" + Math.round(m.scale * d * 1000f)
                + " left=" + (m.leftHanded ? 1 : 0);
    }

    private void logTabs() {
        if (metrics != null) Log.i(TAG, "tabs " + home.apps.describeTabs() + " now=" + tab);
    }

    /** Where the Cloud's places and its sheet are, in pixels. The emulator check taps by these. */
    private void logCloud() {
        if (metrics != null) Log.i(TAG, "cloud " + home.apps.describeCloud());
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

    /** A list of choices at the bottom of the screen. The last one is the nearest to the thumb. */
    private void menu(CharSequence title, final List<CharSequence> labels, final List<Runnable> actions) {
        AlertDialog d = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(title)
                .setItems(labels.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int which) {
                        if (which >= 0 && which < actions.size()) actions.get(which).run();
                    }
                })
                .create();
        // When the list is too long to show whole, it is its end that shows: the choices by the thumb.
        // The dialog is cut down to the reachable part of the screen after it first lays out, so the
        // list is sent to its end again every time its height changes.
        final ListView list = d.getListView();
        if (list != null) {
            list.setStackFromBottom(true);
            list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int left, int top, int right, int bottom,
                        int oldLeft, int oldTop, int oldRight, int oldBottom) {
                    if (bottom - top == oldBottom - oldTop) return;
                    list.post(new Runnable() {
                        @Override
                        public void run() {
                            if (list.getCount() > 0) list.setSelection(list.getCount() - 1);
                        }
                    });
                }
            });
        }
        show(d);
    }

    /** Asks for a name, with the keyboard up and the text ready to be typed over. */
    private void askName(int title, String initial, int confirm, final NameTaker taker) {
        final EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        edit.setText(initial);
        edit.setSelectAllOnFocus(true);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        FrameLayout box = new FrameLayout(this);
        int pad = Math.round(20f * density);
        box.setPadding(pad, Math.round(8f * density), pad, 0);
        box.addView(edit, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        AlertDialog d = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(title)
                .setView(box)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(confirm, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int which) {
                        taker.take(edit.getText() == null ? "" : edit.getText().toString().trim());
                    }
                })
                .create();
        Window w = d.getWindow();
        if (w != null) w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        show(d);
        edit.requestFocus();
    }

    private interface NameTaker {
        void take(String name);
    }

    // ---- what the app zone shows -----------------------------------------------------------------

    /** The saved arrangement changed: remember it and show it. */
    private void changed() {
        store.saveShelf();
        rebuild(false);
    }

    /**
     * Works out again what the home screen, the menu and the tabs hold, from the installed apps
     * and the user's arrangement, and hands it to the app zone.
     */
    private void rebuild(boolean fadeIn) {
        Shelf shelf = store.shelf;
        List<String> tabs = Library.tabs(rankedKeys, shelf, categories);
        if (!store.tabs() || !tabs.contains(tab)) tab = Categories.ALL;
        String layout = store.layout();
        Metrics.Setup setup = store.setup();
        builtPlaces = homePlaces();
        Library.Lists lists = Library.build(rankedKeys, shelf, categories, tab, builtPlaces, store.fill());
        // Everything on the home screen keeps the place it had; only what is new takes the places
        // that came free. Before the apps are read there is nothing to place, and nothing to forget.
        List<String> homeIds = lists.home;
        if (!rankedKeys.isEmpty()) {
            boolean known = store.hasPlaces(layout);
            List<String> before = store.places(layout);
            boolean handedOn = false;
            if (AppsView.CLOUD.equals(layout)) {
                int across = store.placesCols();
                if (!known) {
                    // Nothing placed yet: the grid starts as it is.
                    across = setup.cols;
                } else if (across == 0) {
                    // These are still the places of the cluster the grid took over from: whatever
                    // stood in it stays in its row, in the column it was nearest to, and the new
                    // places fill up around it.
                    before = HomeGrid.fromCluster(before);
                    across = HomeGrid.CLUSTER_COLS;
                    handedOn = true;
                }
                if (across != setup.cols) {
                    before = HomeGrid.recols(before, across, setup.cols);
                    handedOn = true;
                }
            }
            homeIds = Library.settle(lists.home, before);
            if (!known || handedOn || !homeIds.equals(before)) {
                store.savePlaces(layout, homeIds);
                if (AppsView.CLOUD.equals(layout)) store.setPlacesCols(setup.cols);
            }
        }

        // A folder keeps its entry (and its picture) for as long as its name and apps stay the same.
        Map<String, AppEntry> folders = new HashMap<>();
        int iconPx = Math.round(60f * density);
        for (Shelf.Folder f : shelf.folders()) {
            List<AppEntry> members = entries(Library.members(f, rankedKeys, shelf));
            if (members.isEmpty()) continue;
            AppEntry old = folderEntries.get(f.id);
            folders.put(f.id, old != null && old.label.equals(f.name) && old.members.equals(members)
                    ? old : AppEntry.folder(f.id, f.name, Icons.folder(members, iconPx), members));
        }
        folderEntries.clear();
        folderEntries.putAll(folders);

        List<AppEntry> homeList = entries(homeIds);
        // In "all", the menu's list begins with the home screen as it stands, place for place.
        List<AppEntry> rankedList = entries(Categories.ALL.equals(tab) ? Library.lineUp(lists, homeIds) : lists.ranked);
        // Apps come and go in bursts of system notices; most reloads change nothing that is on show.
        boolean same = !fadeIn && homeList.equals(shownHome) && rankedList.equals(shownRanked)
                && tabs.equals(shownTabs) && tab.equals(shownTab);
        if (!same) {
            shownHome = homeList;
            shownRanked = rankedList;
            shownTabs = tabs;
            shownTab = tab;
            List<AppEntry> alphaList = new ArrayList<>(rankedList);
            Collections.sort(alphaList, AppRepo.alphaOrder());
            home.apps.setContent(homeList, rankedList, alphaList, fadeIn);

            List<String> labels = new ArrayList<>(tabs.size());
            for (String id : tabs) labels.add(tabLabel(id));
            home.apps.setTabs(tabs, labels, tab);

            StringBuilder b = new StringBuilder("home");
            for (AppEntry a : homeList) {
                b.append(" [").append(a.label);
                if (a.isFolder()) b.append(':').append(a.members.size());
                if (a.isShortcut()) b.append('*');
                b.append(']');
            }
            Log.i(TAG, b.append(" menu=").append(rankedList.size()).append(" tab=").append(tab).toString());
            logTabs();
            logCloud();
        }

        // An open folder follows its contents, and closes when it is gone.
        AppEntry showing = home.folder.folder();
        if (showing != null) {
            AppEntry now = folderEntries.get(showing.key);
            if (now == null) {
                home.hideFolder(true);
            } else if (now != showing) {
                home.folder.update(now);
            }
        }
    }

    /**
     * How many apps and folders the home screen holds: what this screen has room for, once that
     * is known for the way the user has it set up, and what was asked for until then.
     */
    private int homePlaces() {
        Metrics.Setup setup = store.setup();
        Metrics m = home == null ? null : home.metrics();
        return m != null && m.setup.sameAs(setup) ? m.homePlaces : setup.places();
    }

    int homePlacesNow() {
        return homePlaces();
    }

    /** Ids to what the app zone draws: an app, or a folder made of its apps. Ids that are gone drop out. */
    private List<AppEntry> entries(List<String> ids) {
        List<AppEntry> out = new ArrayList<>(ids.size());
        for (String id : ids) {
            AppEntry e = Shelf.isFolder(id) ? folderEntries.get(id) : byKey.get(id);
            if (e != null) out.add(e);
        }
        return out;
    }

    private String tabLabel(String id) {
        int res = Categories.SOCIAL.equals(id) ? R.string.tab_social
                : Categories.MEDIA.equals(id) ? R.string.tab_media
                : Categories.GAMES.equals(id) ? R.string.tab_games
                : Categories.WORK.equals(id) ? R.string.tab_work
                : Categories.MONEY.equals(id) ? R.string.tab_money
                : Categories.TOOLS.equals(id) ? R.string.tab_tools
                : Categories.MORE.equals(id) ? R.string.tab_more : R.string.tab_all;
        return getString(res);
    }

    private void openMenu() {
        if (store.always() || home.isMenuOpen()) return;
        home.setMenu(true, true);
        Log.i(TAG, "menu open");
        logCloud();
    }

    @Override
    public void closeMenu() {
        closeMenu(true);
    }

    /** Back to the home screen. The menu always opens on "all" the next time. */
    private void closeMenu(boolean animate) {
        if (!Categories.ALL.equals(tab)) {
            tab = Categories.ALL;
            rebuild(false);
        }
        if (store.always() || !home.isMenuOpen()) return;
        home.setMenu(false, animate);
        Log.i(TAG, "menu closed");
    }

    @Override
    public void toggleMenu() {
        if (home.isMenuOpen()) {
            closeMenu(true);
        } else {
            openMenu();
        }
    }

    @Override
    public void tabPicked(String id) {
        if (id == null || id.equals(tab)) return;
        tab = id;
        rebuild(true);
    }

    /** A sideways swipe over the menu: the tab after this one, or the one before. The ends are the ends. */
    @Override
    public void tabStep(int delta) {
        int at = shownTabs.indexOf(tab);
        int to = at + delta;
        if (at < 0 || to < 0 || to >= shownTabs.size()) return;
        tabPicked(shownTabs.get(to));
    }

    // ---- what the app zone asks for -------------------------------------------------------------

    @Override
    public void open(AppEntry app, Rect from) {
        if (app.isFolder()) {
            home.showFolder(app, from);
            Log.i(TAG, "folder " + home.folder.describe());
            return;
        }
        try {
            Bundle options = null;
            if (from != null && !from.isEmpty()) {
                int[] at = new int[2];
                home.getLocationOnScreen(at);
                options = ActivityOptions.makeClipRevealAnimation(home, from.left - at[0], from.top - at[1],
                        from.width(), from.height()).toBundle();
            }
            if (app.isShortcut()) {
                launcherApps.startShortcut(app.shortcutPackage, app.shortcutId, from, options, app.user);
            } else {
                launcherApps.startMainActivity(app.component, app.user, from, options);
            }
            repo.recordLaunch(app);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not open " + app.key, e);
            toast(R.string.cant_open);
        }
    }

    private static String gestureKey(int kind) {
        return kind == AppsView.G_UP ? Store.G_UP : kind == AppsView.G_DOWN ? Store.G_DOWN
                : kind == AppsView.G_LEFT ? Store.G_LEFT : kind == AppsView.G_RIGHT ? Store.G_RIGHT
                : kind == AppsView.G_DOUBLE ? Store.G_DOUBLE : kind == AppsView.G_HOLD ? Store.G_HOLD : "gDownAgain";
    }

    /** What the user chose for a gesture. */
    private String actionOf(int kind) {
        if (kind == AppsView.G_DOWN_AGAIN) {
            // The widgets are down already, and the finger pulls down once more: on to what is
            // above them. Whoever keeps the stroke down for the top of the screen (the widgets,
            // the notifications, the quick settings) gets the notifications or the quick
            // settings; a stroke down that is for something else is not for here.
            String down = store.gesture(Store.G_DOWN);
            return Store.QUICK.equals(down) ? Store.QUICK
                    : Store.WIDGETS.equals(down) || Store.NOTIFICATIONS.equals(down) ? Store.NOTIFICATIONS : Store.NONE;
        }
        return store.gesture(gestureKey(kind));
    }

    private int actionLabel(String action) {
        return Store.NOTIFICATIONS.equals(action) ? R.string.act_notifications
                : Store.HOME.equals(action) ? R.string.act_home
                : Store.QUICK.equals(action) ? R.string.act_quick
                : Store.APPS.equals(action) ? R.string.act_apps
                : Store.SEARCH.equals(action) ? R.string.act_search
                : Store.WIDGETS.equals(action) ? R.string.handle_widgets
                : Store.MENU.equals(action) ? R.string.act_menu
                : Store.SETTINGS.equals(action) ? R.string.act_settings : R.string.act_none;
    }

    /**
     * What a stroke does while it is being made. Up for every app and down for the widgets move
     * the way the finger does, so they come along with it; anything else is one action, named
     * beside the finger and done when it lets go.
     */
    @Override
    public int gestureEffect(int kind) {
        String action = actionOf(kind);
        if (Store.NONE.equals(action)) return AppsView.FX_NONE;
        if (Store.APPS.equals(action)) {
            // With every app on the home screen for good there is nothing to open.
            if (store.always()) return AppsView.FX_NONE;
            return kind == AppsView.G_UP ? AppsView.FX_MENU : AppsView.FX_ACT;
        }
        if (Store.WIDGETS.equals(action) && kind == AppsView.G_DOWN) return AppsView.FX_WIDGETS;
        return AppsView.FX_ACT;
    }

    @Override
    public String gestureLabel(int kind) {
        String action = actionOf(kind);
        if (Store.NONE.equals(action)) return getString(R.string.gesture_unset);
        return getString(actionLabel(action));
    }

    @Override
    public void menuDrag(float t) {
        if (store.always() || home.isMenuOpen()) return;
        home.dragMenu(t);
    }

    @Override
    public void menuDrop(boolean open) {
        if (store.always() || home.isMenuOpen()) return;
        Log.i(TAG, "menu drawn " + (open ? "open" : "back"));
        if (open) {
            openMenu();
        } else {
            home.setMenu(false, true);
        }
    }

    @Override
    public void widgetsDrag(float t) {
        home.dragPull(t);
    }

    @Override
    public void widgetsDrop(boolean down) {
        home.setPulled(down, true);
    }

    /** A swipe, a double tap or a hold on the home screen: do what the user chose for it. */
    @Override
    public void gesture(int kind) {
        String which = gestureKey(kind);
        String action = actionOf(kind);
        Log.i(TAG, "gesture " + which + " -> " + action);
        if (kind == AppsView.G_HOLD && !Store.NONE.equals(action)) {
            home.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
        if (Store.NOTIFICATIONS.equals(action)) {
            expandPanel("expandNotificationsPanel");
        } else if (Store.QUICK.equals(action)) {
            expandPanel("expandSettingsPanel");
        } else if (Store.APPS.equals(action)) {
            openMenu();
        } else if (Store.SEARCH.equals(action)) {
            search();
        } else if (Store.SETTINGS.equals(action)) {
            settings();
        } else if (Store.WIDGETS.equals(action)) {
            home.setPulled(true, true);
        } else if (Store.MENU.equals(action)) {
            homeMenu();
        } else if (Store.HOME.equals(action)) {
            backHome();
        }
    }

    /** True when a stroke this way (a G_ direction) is set to take everything back to the home screen. */
    @Override
    public boolean goesHome(int kind) {
        return Store.HOME.equals(actionOf(kind));
    }

    /** Whatever is open (a dialog, a folder, the widgets brought down, the apps) closes. */
    private void backHome() {
        closeDialog();
        home.hideFolder(true);
        home.setPulled(false, true);
        closeMenu(true);
        home.apps.resetTransient();
    }

    /**
     * What every phone shows when an empty spot of the home screen is held: the wallpaper, the
     * widgets, the launcher's settings. The last line is the nearest to the thumb.
     */
    @Override
    public void homeMenu() {
        Log.i(TAG, "menu of the home screen");
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.set_wallpaper_change));
        actions.add(new Runnable() {
            @Override
            public void run() {
                pickWallpaper();
            }
        });
        labels.add(getString(R.string.set_add_shortcut));
        actions.add(new Runnable() {
            @Override
            public void run() {
                addShortcut();
            }
        });
        labels.add(getString(R.string.handle_widgets));
        actions.add(new Runnable() {
            @Override
            public void run() {
                home.setPulled(true, true);
            }
        });
        labels.add(getString(R.string.settings_title));
        actions.add(new Runnable() {
            @Override
            public void run() {
                settings();
            }
        });
        menu(getString(R.string.set_home), labels, actions);
    }

    /** The round button of the bar: the widgets come down to the thumb, or go back up. */
    @Override
    public void widgets() {
        home.setPulled(!home.isPulled(), true);
    }

    /** A held app is being carried away from under its menu: the menu has had its chance. */
    @Override
    public void carryStarted() {
        closeDialog();
        Log.i(TAG, "carry started");
    }

    /**
     * An app or folder was carried from one place of the home screen and let go on another: the
     * two change places, and nothing else moves. What was put somewhere by hand also stays on the
     * home screen from then on, however little it is used.
     */
    @Override
    public void homeMoved(int from, int to) {
        Shelf shelf = store.shelf;
        // The places as the app zone has them right now: that is what the finger moved.
        List<String> ids = new ArrayList<>(shownHome.size());
        for (AppEntry a : shownHome) ids.add(a.key);
        if (from < 0 || to < 0 || from == to || from >= ids.size() || to >= ids.size()) return;
        String moved = ids.get(from);
        Collections.swap(ids, from, to);
        store.savePlaces(store.layout(), ids);
        shelf.pin(moved);
        Log.i(TAG, "home moved " + from + "<->" + to);
        changed();
    }

    /** Pulls the notification shade (or the quick settings) down, so the top of the screen never has to be reached. */
    @SuppressLint("WrongConstant")
    private void expandPanel(String method) {
        try {
            Object service = getSystemService("statusbar");
            Class.forName("android.app.StatusBarManager").getMethod(method).invoke(service);
        } catch (Throwable t) {
            Log.w(TAG, "cannot open the panel", t);
            toast(R.string.not_supported);
        }
    }

    @Override
    public void search() {
        if (isFinishing() || isDestroyed()) return;
        closeDialog();
        // Search looks through everything installed, hidden apps and apps inside folders included.
        dialog = new SearchDialog(this, allRanked, new SearchDialog.Listener() {
            @Override
            public void onPick(AppEntry app) {
                open(app, null);
            }

            @Override
            public void onWeb(String query) {
                Intent i = new Intent(Intent.ACTION_WEB_SEARCH);
                i.putExtra("query", query);
                safeStart(i);
            }
        });
        // Its results stand over the home screen's apps; those step aside until it is gone.
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface d) {
                if (home != null) home.setSearching(false);
            }
        });
        try {
            dialog.show();
            home.setSearching(true);
        } catch (RuntimeException e) {
            Log.w(TAG, "search not shown", e);
            dialog = null;
        }
    }

    public void settings() {
        if (isFinishing() || isDestroyed()) return;
        closeDialog();
        dialog = new SettingsSheet(this, store, this);
        try {
            dialog.show();
        } catch (RuntimeException e) {
            Log.w(TAG, "settings not shown", e);
            dialog = null;
        }
    }

    // ---- an app's menu, a folder's menu -----------------------------------------------------------

    @Override
    public void appMenu(final AppEntry app) {
        if (app.isFolder()) {
            folderMenu(app);
            return;
        }
        if (app.isShortcut()) {
            shortcutMenu(app);
            return;
        }
        final Shelf shelf = store.shelf;
        final String key = app.key;
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();

        labels.add(getString(R.string.app_uninstall));
        actions.add(new Runnable() {
            @Override
            public void run() {
                Intent i = new Intent(Intent.ACTION_DELETE,
                        Uri.fromParts("package", app.component.getPackageName(), null));
                i.putExtra(Intent.EXTRA_USER, app.user);
                safeStart(i);
            }
        });
        labels.add(getString(R.string.app_info));
        actions.add(new Runnable() {
            @Override
            public void run() {
                try {
                    launcherApps.startAppDetailsActivity(app.component, app.user, null, null);
                } catch (RuntimeException e) {
                    toast(R.string.not_supported);
                }
            }
        });
        labels.add(getString(R.string.app_hide));
        actions.add(new Runnable() {
            @Override
            public void run() {
                shelf.hide(key);
                changed();
                toast(R.string.hidden_done);
            }
        });
        if (store.tabs()) {
            labels.add(getString(R.string.app_tab));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    pickTab(app);
                }
            });
        }
        final List<ShortcutInfo> own = shortcutsOf(app, MAX_PINNABLE);
        if (!own.isEmpty()) {
            labels.add(getString(R.string.app_pin_shortcut));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    pickShortcutToPin(app, own);
                }
            });
        }
        for (final ShortcutInfo s : own.subList(0, Math.min(MAX_SHORTCUTS, own.size()))) {
            CharSequence name = s.getShortLabel();
            if (name == null || name.length() == 0) continue;
            labels.add(name);
            actions.add(new Runnable() {
                @Override
                public void run() {
                    try {
                        launcherApps.startShortcut(s, null, null);
                    } catch (RuntimeException e) {
                        toast(R.string.cant_open);
                    }
                }
            });
        }

        final Shelf.Folder inside = shelf.folderOf(key);
        if (inside != null) {
            labels.add(getString(R.string.app_from_folder, inside.name));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    shelf.removeFromFolder(key);
                    changed();
                }
            });
        }
        labels.add(getString(R.string.app_to_folder));
        actions.add(new Runnable() {
            @Override
            public void run() {
                pickFolder(app);
            }
        });
        if (inside == null) addPinChoices(key, labels, actions);
        menu(app.label, labels, actions);
    }

    /**
     * A shortcut's menu: what an app's menu has, without the lines that are about the app itself.
     * Removing it is what uninstalling is to an app.
     */
    private void shortcutMenu(final AppEntry shortcut) {
        final Shelf shelf = store.shelf;
        final String key = shortcut.key;
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.shortcut_remove));
        actions.add(new Runnable() {
            @Override
            public void run() {
                removeShortcut(shortcut);
            }
        });
        labels.add(getString(R.string.app_hide));
        actions.add(new Runnable() {
            @Override
            public void run() {
                shelf.hide(key);
                changed();
                toast(R.string.hidden_done);
            }
        });
        if (store.tabs()) {
            labels.add(getString(R.string.app_tab));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    pickTab(shortcut);
                }
            });
        }
        final Shelf.Folder inside = shelf.folderOf(key);
        if (inside != null) {
            labels.add(getString(R.string.app_from_folder, inside.name));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    shelf.removeFromFolder(key);
                    changed();
                }
            });
        }
        labels.add(getString(R.string.app_to_folder));
        actions.add(new Runnable() {
            @Override
            public void run() {
                pickFolder(shortcut);
            }
        });
        if (inside == null) addPinChoices(key, labels, actions);
        menu(shortcut.label, labels, actions);
    }

    private void removeShortcut(AppEntry shortcut) {
        if (!Shortcuts.remove(launcherApps, shortcut)) {
            toast(R.string.not_supported);
            return;
        }
        Log.i(TAG, "shortcut removed " + shortcut.key);
        // Gone from what is on show at once; the list read from the system follows.
        List<AppEntry> rest = new ArrayList<>(allRanked);
        rest.remove(shortcut);
        allRanked = rest;
        rankedKeys.remove(shortcut.key);
        byKey.remove(shortcut.key);
        categories.remove(shortcut.key);
        store.shelf.forget(shortcut.key);
        changed();
        repo.reload();
        toast(R.string.shortcut_removed);
    }

    /** One of the shortcuts the app shows on a long press, to keep on the launcher like an app of its own. */
    private void pickShortcutToPin(AppEntry app, List<ShortcutInfo> own) {
        List<String> already;
        try {
            already = Shortcuts.pinnedIds(launcherApps, app.component.getPackageName(), app.user);
        } catch (RuntimeException e) {
            already = new ArrayList<>();
        }
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        for (final ShortcutInfo s : own) {
            CharSequence name = s.getShortLabel();
            if (name == null || name.length() == 0 || already.contains(s.getId())) continue;
            labels.add(name);
            actions.add(new Runnable() {
                @Override
                public void run() {
                    toast(Shortcuts.pin(LauncherActivity.this, launcherApps, s));
                }
            });
        }
        if (labels.isEmpty()) {
            toast(R.string.shortcut_all_pinned);
            return;
        }
        menu(getString(R.string.app_pin_shortcut_title, app.label), labels, actions);
    }

    // ---- what the small "add to home screen" screen and the shortcut helpers ask for --------------

    /** The home screen that is alive, if there is one. */
    static LauncherActivity current() {
        LauncherActivity a = live == null ? null : live.get();
        return a == null || a.isFinishing() || a.isDestroyed() ? null : a;
    }

    int pinnedOnHome() {
        return Library.pinnedOnHome(rankedKeys, store.shelf);
    }

    /** A shortcut came or went: read the list again. */
    void shortcutsChanged() {
        if (repo != null) repo.reload();
    }

    /**
     * On the home screen or not, as on any phone: what is there can be removed, what is not can
     * be added. Where it stands is changed by carrying it.
     */
    private void addPinChoices(final String id, List<CharSequence> labels, List<Runnable> actions) {
        final Shelf shelf = store.shelf;
        boolean there = shelf.isPinned(id);
        for (AppEntry a : shownHome) there |= a.key.equals(id);
        if (there) {
            labels.add(getString(R.string.app_unpin));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    shelf.sendAway(id);
                    changed();
                    // From the list of apps the home screen is out of sight: say that it happened.
                    if (home.isMenuOpen()) toast(R.string.unpin_done);
                }
            });
            return;
        }
        labels.add(getString(R.string.app_pin));
        actions.add(new Runnable() {
            @Override
            public void run() {
                if (Library.pinnedOnHome(rankedKeys, shelf) >= homePlaces()) {
                    toast(R.string.home_full);
                    return;
                }
                shelf.pin(id);
                changed();
                if (home.isMenuOpen()) toast(R.string.pin_done);
            }
        });
    }

    /** The shortcuts an app offers on a long press ("New message", "Navigate home"), when the system lets us see them. */
    private List<ShortcutInfo> shortcutsOf(AppEntry app, int limit) {
        List<ShortcutInfo> out = new ArrayList<>();
        try {
            if (app.component == null || !launcherApps.hasShortcutHostPermission()) return out;
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST);
            q.setPackage(app.component.getPackageName());
            q.setActivity(app.component);
            List<ShortcutInfo> found = launcherApps.getShortcuts(q, app.user);
            if (found == null) return out;
            List<ShortcutInfo> sorted = new ArrayList<>(found);
            Collections.sort(sorted, new Comparator<ShortcutInfo>() {
                @Override
                public int compare(ShortcutInfo a, ShortcutInfo b) {
                    if (a.isDeclaredInManifest() != b.isDeclaredInManifest()) return a.isDeclaredInManifest() ? -1 : 1;
                    return a.getRank() - b.getRank();
                }
            });
            for (ShortcutInfo s : sorted) {
                if (s.isEnabled() && out.size() < limit) out.add(s);
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "no shortcuts for " + app.key, e);
        }
        return out;
    }

    private void pickTab(final AppEntry app) {
        final Shelf shelf = store.shelf;
        String current = Library.category(app.key, shelf, categories);
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        for (final String id : Categories.ORDER) {
            labels.add((id.equals(current) ? "\u2713  " : "     ") + tabLabel(id));
            actions.add(new Runnable() {
                @Override
                public void run() {
                    // Choosing the tab it would be in anyway clears the choice.
                    shelf.setTab(app.key, id.equals(app.category) ? null : id);
                    changed();
                }
            });
        }
        menu(getString(R.string.app_tab_title, app.label), labels, actions);
    }

    private void pickFolder(final AppEntry app) {
        final Shelf shelf = store.shelf;
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        Shelf.Folder inside = shelf.folderOf(app.key);
        for (final Shelf.Folder f : shelf.folders()) {
            if (f == inside) continue;
            labels.add(f.name);
            actions.add(new Runnable() {
                @Override
                public void run() {
                    shelf.addToFolder(f.id, app.key);
                    changed();
                }
            });
        }
        labels.add(getString(R.string.folder_new_item));
        actions.add(new Runnable() {
            @Override
            public void run() {
                String suggestion = Categories.MORE.equals(app.category) || app.category == null
                        ? getString(R.string.folder_default) : tabLabel(app.category);
                askName(R.string.folder_new, suggestion, R.string.folder_create, new NameTaker() {
                    @Override
                    public void take(String name) {
                        shelf.newFolder(name.isEmpty() ? getString(R.string.folder_default) : name, app.key);
                        changed();
                    }
                });
            }
        });
        if (labels.size() == 1) {
            // No folder yet: go straight to naming the first one.
            actions.get(0).run();
            return;
        }
        menu(getString(R.string.app_to_folder), labels, actions);
    }

    @Override
    public void folderMenu(final AppEntry entry) {
        final Shelf shelf = store.shelf;
        final String id = entry.key;
        if (shelf.folder(id) == null) return;
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.folder_delete));
        actions.add(new Runnable() {
            @Override
            public void run() {
                shelf.deleteFolder(id);
                changed();
            }
        });
        labels.add(getString(R.string.folder_rename));
        actions.add(new Runnable() {
            @Override
            public void run() {
                askName(R.string.folder_rename, entry.label, R.string.save, new NameTaker() {
                    @Override
                    public void take(String name) {
                        if (shelf.rename(id, name)) changed();
                    }
                });
            }
        });
        addPinChoices(id, labels, actions);
        menu(entry.label, labels, actions);
    }

    @Override
    public void closeFolder() {
        home.hideFolder(true);
        Log.i(TAG, "folder closed");
    }

    // ---- what the settings sheet asks for ---------------------------------------------------------

    @Override
    public void settingChanged(String what) {
        if (SettingsSheet.LAYOUT.equals(what)) {
            home.setLayout(store.layout());
            home.setSetup(store.setup());
            rebuild(false);
        } else if (SettingsSheet.ROOM.equals(what)) {
            // Rows of apps for rows of widgets, or the other way: the one screen is shared out again.
            home.setSetup(store.setup());
            rebuild(false);
        } else if (SettingsSheet.HAND.equals(what)) {
            home.setLeftHanded(store.left());
        } else if (SettingsSheet.HOME.equals(what) || SettingsSheet.TABS.equals(what)) {
            tab = Categories.ALL;
            home.apps.setBarMode(store.always(), store.tabs());
            home.setAlways(store.always());
            home.setSetup(store.setup());
            rebuild(false);
        } else if (SettingsSheet.BACKDROP.equals(what)) {
            home.backdrop.set(store.wallpaper(), store.dim());
        } else if (SettingsSheet.REACH.equals(what)) {
            home.apps.setShowReach(store.reach());
        } else if (SettingsSheet.FILL.equals(what)) {
            rebuild(false);
        }
        Log.i(TAG, "setting " + what + " layout=" + store.layout() + " left=" + store.left()
                + " always=" + store.always() + " tabs=" + store.tabs() + " wallpaper=" + store.wallpaper()
                + " dim=" + store.dim() + " fill=" + store.fill() + " room=" + store.room() + " cols=" + store.cols());
    }

    /** What the user's choice of room comes to on this screen, for the settings to say under it. */
    @Override
    public String roomSummary() {
        Metrics m = home.metrics();
        if (m == null) return "";
        int apps = m.homePlaces;
        return getResources().getQuantityString(R.plurals.room_apps, apps, apps) + " \u00b7 "
                + getResources().getQuantityString(R.plurals.room_rows, m.rows, m.rows);
    }

    @Override
    public void pickWallpaper() {
        closeDialog();
        try {
            startActivity(Intent.createChooser(new Intent(Intent.ACTION_SET_WALLPAPER),
                    getString(R.string.set_wallpaper_change)));
        } catch (RuntimeException e) {
            Log.w(TAG, "no wallpaper picker", e);
            toast(R.string.not_supported);
        }
    }

    @Override
    public void resortNow() {
        repo.resortNow();
        toast(R.string.resort_done);
    }

    @Override
    public int hiddenCount() {
        int n = 0;
        for (String key : store.shelf.hidden()) {
            if (byKey.containsKey(key)) n++;
        }
        return n;
    }

    @Override
    public void showHiddenApps() {
        final Shelf shelf = store.shelf;
        final List<CharSequence> labels = new ArrayList<>();
        final List<Runnable> actions = new ArrayList<>();
        for (final AppEntry a : allRanked) {
            if (!shelf.isHidden(a.key)) continue;
            labels.add(a.label);
            actions.add(new Runnable() {
                @Override
                public void run() {
                    shelf.unhide(a.key);
                    changed();
                    toast(R.string.unhide_done);
                }
            });
        }
        if (labels.isEmpty()) {
            toast(R.string.set_hidden_none);
            return;
        }
        menu(getString(R.string.hidden_title), labels, actions);
    }

    @Override
    public void becomeHome() {
        closeDialog();
        askToBeHome();
    }

    /**
     * Shortcuts that apps offer to make on request: a direct dial, one setting, a route. The app
     * shows its own screen to choose the details and hands the shortcut back.
     */
    @Override
    public void addShortcut() {
        if (!Shortcuts.allowed(launcherApps)) {
            toast(R.string.shortcut_needs_home);
            return;
        }
        final List<Choice> choices = new ArrayList<>();
        PackageManager pm = getPackageManager();
        List<UserHandle> users = null;
        try {
            users = launcherApps.getProfiles();
        } catch (RuntimeException e) {
            Log.w(TAG, "no profiles", e);
        }
        if (users == null || users.isEmpty()) users = Collections.singletonList(Process.myUserHandle());
        for (UserHandle user : users) {
            List<LauncherActivityInfo> makers;
            try {
                makers = launcherApps.getShortcutConfigActivityList(null, user);
            } catch (RuntimeException e) {
                Log.w(TAG, "shortcut makers of a profile not readable", e);
                continue;
            }
            if (makers == null) continue;
            for (LauncherActivityInfo maker : makers) {
                try {
                    if (maker == null || maker.getComponentName() == null) continue;
                    Choice c = new Choice();
                    CharSequence label = maker.getLabel();
                    CharSequence app = maker.getApplicationInfo() == null ? null : pm.getApplicationLabel(maker.getApplicationInfo());
                    c.title = label == null || label.length() == 0 ? String.valueOf(app) : label.toString();
                    c.detail = app == null ? maker.getComponentName().getPackageName() : app.toString();
                    c.maker = maker;
                    choices.add(c);
                } catch (RuntimeException e) {
                    Log.w(TAG, "skipping a shortcut maker", e);
                }
            }
        }
        if (choices.isEmpty()) {
            toast(R.string.shortcut_none);
            return;
        }
        final Collator collator = Collator.getInstance();
        Collections.sort(choices, new Comparator<Choice>() {
            @Override
            public int compare(Choice a, Choice b) {
                int c = collator.compare(a.detail, b.detail);
                return c != 0 ? c : collator.compare(a.title, b.title);
            }
        });
        show(new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(R.string.set_add_shortcut)
                .setAdapter(twoLines(choices), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which < 0 || which >= choices.size()) return;
                        makeShortcut(choices.get(which).maker);
                    }
                })
                .create());
    }

    private void makeShortcut(LauncherActivityInfo maker) {
        try {
            IntentSender sender = launcherApps.getShortcutConfigActivityIntent(maker);
            if (sender == null) {
                toast(R.string.not_supported);
                return;
            }
            awaitingResult = true;
            startIntentSenderForResult(sender, REQ_SHORTCUT, null, 0, 0, 0);
        } catch (IntentSender.SendIntentException | RuntimeException e) {
            awaitingResult = false;
            Log.w(TAG, "shortcut maker did not open", e);
            toast(R.string.not_supported);
        }
    }

    @Override
    public String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return "";
        }
    }

    // ---- being the home app -----------------------------------------------------------------------

    @Override
    public boolean isDefaultHome() {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo r = getPackageManager().resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY);
            return r != null && r.activityInfo != null && getPackageName().equals(r.activityInfo.packageName);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Once, for someone who used the launcher before it looked as it does now: where things went. */
    private void whatChanged() {
        prefs.edit().putBoolean(P_NEWS, true).apply();
        AlertDialog.Builder b = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(R.string.news_title)
                .setPositiveButton(R.string.welcome_ok, null);
        if (AppsView.CLOUD.equals(store.layout())) {
            b.setMessage(R.string.news_text);
        } else {
            // The new home screen is the Cloud's. Someone who chose another layout keeps it, is
            // told, and can have a look with one tap.
            b.setMessage(getString(R.string.news_text) + "\n" + getString(R.string.news_layout));
            b.setNegativeButton(R.string.news_try, new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    store.setLayout(AppsView.CLOUD);
                    settingChanged(SettingsSheet.LAYOUT);
                }
            });
        }
        show(b.create());
    }

    /** Once, on the first start: the few things worth knowing, and the offer to become the home screen. */
    private void welcome() {
        prefs.edit().putBoolean(P_WELCOMED, true).putBoolean(P_NEWS, true).apply();
        AlertDialog.Builder b = new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(R.string.welcome_title)
                .setMessage(R.string.welcome_text);
        if (isDefaultHome()) {
            b.setPositiveButton(R.string.welcome_ok, null);
        } else {
            b.setNegativeButton(R.string.home_prompt_no, null)
                    .setPositiveButton(R.string.home_prompt_yes, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int which) {
                            askToBeHome();
                        }
                    });
        }
        show(b.create());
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
        List<DockItem> all = new ArrayList<>(home.dock.items());
        all.addAll(parked);
        DockItem.save(prefs, all);
        StringBuilder b = new StringBuilder("dock");
        for (DockItem it : home.dock.items()) {
            b.append(' ').append(it.kind).append('@').append(it.c).append(',').append(it.r)
                    .append(':').append(it.w).append('x').append(it.h);
        }
        if (!parked.isEmpty()) b.append(" waiting=").append(parked.size());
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
        parked.clear();
        for (DockItem it : saved) {
            GridPlanner.Item f = find(fitted, it.id);
            if (f == null) {
                // No room on this screen as it is shared out now: it waits, and is not thrown away.
                parked.add(it);
                continue;
            }
            View content = contentFor(it);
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

    /**
     * The grid changed shape: the user gave the widgets more rows or fewer, or the screen changed
     * size (another hand does not change it). What no longer fits waits; what waited and fits
     * again comes back, in its old place when that is still free.
     */
    private void refitDock() {
        List<DockItem> shown = new ArrayList<>(home.dock.items());
        List<DockItem> all = new ArrayList<>(shown);
        all.addAll(parked);
        List<GridPlanner.Item> fitted = GridPlanner.fit(DockItem.toItems(all), Metrics.COLS, metrics.rows);
        boolean changed = false;
        int sent = 0;
        for (DockItem it : all) {
            GridPlanner.Item f = find(fitted, it.id);
            boolean wasShown = shown.contains(it);
            if (f == null) {
                if (wasShown) {
                    home.dock.removeItem(it);
                    parked.add(it);
                    sent++;
                    changed = true;
                }
                continue;
            }
            if (f.c != it.c || f.r != it.r || f.w != it.w || f.h != it.h) {
                it.c = f.c;
                it.r = f.r;
                it.w = f.w;
                it.h = f.h;
                changed = true;
            }
            if (!wasShown) {
                parked.remove(it);
                View content = contentFor(it);
                if (content == null) {
                    drop(it);
                } else {
                    home.dock.addItem(it, content);
                }
                changed = true;
            }
        }
        if (changed) {
            home.dock.relayout();
            saveDock();
        }
        if (sent > 0) toast(R.string.widgets_waiting);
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
                for (DockItem it : parked) {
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
        /** For the list of shortcuts apps offer to make. */
        LauncherActivityInfo maker;
    }

    /** A list with a name and a smaller line under it. */
    private BaseAdapter twoLines(final List<Choice> choices) {
        return new BaseAdapter() {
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
    }

    @Override
    public void addWidget() {
        if (metrics == null) return;
        final List<Choice> choices = widgetChoices();
        show(new AlertDialog.Builder(this, DIALOG_THEME)
                .setTitle(R.string.pick_widget)
                .setAdapter(twoLines(choices), new DialogInterface.OnClickListener() {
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
        if (requestCode == REQ_SHORTCUT) {
            if (resultCode != RESULT_OK || data == null) return;
            LauncherApps.PinItemRequest request = null;
            try {
                request = launcherApps.getPinItemRequest(data);
            } catch (RuntimeException e) {
                Log.w(TAG, "no shortcut in the answer", e);
            }
            if (request == null || request.getRequestType() != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) {
                // The app answered the way apps did before Android 8, which this launcher does not keep.
                toast(R.string.shortcut_unsupported);
                return;
            }
            toast(Shortcuts.accept(this, request));
            return;
        }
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
