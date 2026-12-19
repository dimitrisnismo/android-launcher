package com.dimitrisnismo.thumb;

import android.content.Context;
import android.content.SharedPreferences;

import com.dimitrisnismo.thumb.core.Metrics;
import com.dimitrisnismo.thumb.core.Shelf;

import java.util.ArrayList;
import java.util.List;

/** Everything the launcher remembers about how the user set it up. */
final class Store {
    static final String NONE = "none";
    static final String NOTIFICATIONS = "notifications";
    static final String QUICK = "quick";
    static final String APPS = "apps";
    static final String SEARCH = "search";
    static final String SETTINGS = "settings";
    static final String WIDGETS = "widgets";
    /** The short menu every home screen has: wallpaper, widgets, settings. */
    static final String MENU = "menu";
    /**
     * Back to the plain home screen from whatever is open: the apps, the widgets brought down, a
     * folder. Done from there too, not only from the home screen at rest.
     */
    static final String HOME = "home";
    /** Every action a gesture can do, in the order the picker lists them. */
    static final String[] ACTIONS = {NONE, HOME, NOTIFICATIONS, QUICK, APPS, SEARCH, WIDGETS, MENU, SETTINGS};

    static final String G_DOWN = "gDown";
    static final String G_UP = "gUp";
    static final String G_LEFT = "gLeft";
    static final String G_RIGHT = "gRight";
    static final String G_DOUBLE = "gDouble";
    static final String G_HOLD = "gHold";

    private static final String LAYOUT = "layout";
    private static final String LEFT = "left";
    private static final String REACH = "reach";
    private static final String ALWAYS = "always";
    private static final String WALLPAPER = "wallpaper";
    private static final String DIM = "dim";
    private static final String TABS = "tabs";
    private static final String FILL = "fill";
    private static final String SHELF = "shelf";
    private static final String PLACES = "places_";
    private static final String PLACES_COLS = "places_cols";
    private static final String ROOM = "room";
    private static final String COLS = "cols";

    /** How much the wallpaper is darkened until the user says otherwise: enough for white names to read on most pictures. */
    static final int DIM_DEFAULT = 15;

    /** The file every setting lives in. */
    static final String FILE = "launcher";

    private static Store shared;

    private final SharedPreferences prefs;
    final Shelf shelf;

    /**
     * The one store of this process. The home screen and the small screen that answers "add to
     * home screen" both arrange the same things, so they must look at the same copy.
     */
    static synchronized Store of(Context context) {
        if (shared == null) {
            shared = new Store(context.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE));
        }
        return shared;
    }

    private Store(SharedPreferences prefs) {
        this.prefs = prefs;
        Shelf loaded;
        try {
            loaded = Shelf.decode(prefs.getString(SHELF, null));
        } catch (RuntimeException e) {
            loaded = new Shelf();
        }
        shelf = loaded;
    }

    void saveShelf() {
        prefs.edit().putString(SHELF, shelf.encode()).apply();
    }

    /**
     * The home screen as it last stood in a layout, place by place. Each layout keeps its own:
     * they have different numbers of places, and what was arranged in one is not undone by a
     * look at another. Empty when that layout was never shown.
     */
    List<String> places(String layout) {
        List<String> out = new ArrayList<>();
        String text = prefs.getString(PLACES + layout, null);
        if (text == null) return out;
        // Ids never hold a line break: an app's is its component, a shortcut's is written safe for one line.
        for (String id : text.split("\n")) {
            if (!id.isEmpty() && !out.contains(id)) out.add(id);
        }
        return out;
    }

    void savePlaces(String layout, List<String> ids) {
        StringBuilder b = new StringBuilder();
        for (String id : ids) b.append(id).append('\n');
        prefs.edit().putString(PLACES + layout, b.toString()).apply();
    }

    boolean hasPlaces(String layout) {
        return prefs.contains(PLACES + layout);
    }

    /**
     * How many columns the Grid's saved places are counted in. 0 while they are still the places
     * of the cluster the grid took over from, or while nothing has been placed at all.
     */
    int placesCols() {
        return prefs.getInt(PLACES_COLS, 0);
    }

    void setPlacesCols(int cols) {
        prefs.edit().putInt(PLACES_COLS, cols).apply();
    }

    /** Who gets the room of the one screen: one of Metrics.ROOM_. Even-handed until the user says otherwise. */
    int room() {
        return Math.max(Metrics.ROOM_WIDGETS, Math.min(Metrics.ROOM_APPS, prefs.getInt(ROOM, Metrics.ROOM_EVEN)));
    }

    void setRoom(int value) {
        prefs.edit().putInt(ROOM, value).apply();
    }

    /** Columns of the Grid's home screen: four, or five. */
    int cols() {
        return prefs.getInt(COLS, 4) >= 5 ? 5 : 4;
    }

    void setCols(int value) {
        prefs.edit().putInt(COLS, value >= 5 ? 5 : 4).apply();
    }

    /** Everything chosen here that decides where things sit on the screen. */
    Metrics.Setup setup() {
        String layout = layout();
        int kind = AppsView.FAN.equals(layout) ? Metrics.FAN : AppsView.COLUMN.equals(layout) ? Metrics.COLUMN : Metrics.GRID;
        return new Metrics.Setup(kind, always(), room(), cols());
    }

    String layout() {
        return prefs.getString(LAYOUT, AppsView.CLOUD);
    }

    void setLayout(String value) {
        prefs.edit().putString(LAYOUT, value).apply();
    }

    boolean left() {
        return prefs.getBoolean(LEFT, false);
    }

    void setLeft(boolean value) {
        prefs.edit().putBoolean(LEFT, value).apply();
    }

    /** The dotted line that marks how far the thumb reaches. Off unless asked for: a home screen is not a diagram. */
    boolean reach() {
        return prefs.getBoolean(REACH, false);
    }

    void setReach(boolean value) {
        prefs.edit().putBoolean(REACH, value).apply();
    }

    /** Every app on the home screen all the time, instead of behind the Apps button. */
    boolean always() {
        return prefs.getBoolean(ALWAYS, false);
    }

    void setAlways(boolean value) {
        prefs.edit().putBoolean(ALWAYS, value).apply();
    }

    boolean wallpaper() {
        return prefs.getBoolean(WALLPAPER, true);
    }

    void setWallpaper(boolean value) {
        prefs.edit().putBoolean(WALLPAPER, value).apply();
    }

    /** How much the wallpaper is darkened, 0 to 80 percent. */
    int dim() {
        return Math.max(0, Math.min(80, prefs.getInt(DIM, DIM_DEFAULT)));
    }

    void setDim(int percent) {
        prefs.edit().putInt(DIM, Math.max(0, Math.min(80, percent))).apply();
    }

    boolean tabs() {
        return prefs.getBoolean(TABS, true);
    }

    void setTabs(boolean value) {
        prefs.edit().putBoolean(TABS, value).apply();
    }

    /** Free places on the home screen fill up with the most used apps. */
    boolean fill() {
        return prefs.getBoolean(FILL, true);
    }

    void setFill(boolean value) {
        prefs.edit().putBoolean(FILL, value).apply();
    }

    String gesture(String which) {
        // From the home screen, each stroke fetches what lies that way: up for every app, which
        // are below; down for the notifications, which are above. Nothing lies to the sides of a
        // home screen that is one screen, so a stroke sideways does nothing until the user gives
        // it something to do. Holding an empty spot shows the home screen's menu, as on any phone.
        String fallback = G_DOWN.equals(which) ? NOTIFICATIONS : G_UP.equals(which) ? APPS
                : G_RIGHT.equals(which) ? HOME : G_HOLD.equals(which) ? MENU : NONE;
        String value = prefs.getString(which, fallback);
        for (String a : ACTIONS) {
            if (a.equals(value)) return a;
        }
        return fallback;
    }

    void setGesture(String which, String action) {
        prefs.edit().putString(which, action).apply();
    }

    /** True when any gesture does something other than what it does on a new phone. */
    boolean gesturesChanged() {
        for (String which : new String[] {G_UP, G_DOWN, G_LEFT, G_RIGHT, G_DOUBLE, G_HOLD}) {
            if (prefs.contains(which)) return true;
        }
        return false;
    }

    /** Back to what the gestures do on a new phone. */
    void resetGestures() {
        prefs.edit().remove(G_UP).remove(G_DOWN).remove(G_LEFT).remove(G_RIGHT).remove(G_DOUBLE).remove(G_HOLD).apply();
    }
}
