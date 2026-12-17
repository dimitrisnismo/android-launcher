package com.dimitrisnismo.thumb;

import android.content.SharedPreferences;
import android.util.Log;

import com.dimitrisnismo.thumb.core.GridPlanner;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One widget in the dock: what it is and which cells it covers. */
final class DockItem {
    static final String CLOCK = "clock";
    static final String BATTERY = "battery";
    static final String APP = "app";

    private static final String KEY = "widgets";

    /** The launcher's own id for this card, stable across restarts. */
    final int id;
    final String kind;
    /** The system's id for a hosted widget; -1 for the built-in tiles. */
    final int widgetId;
    int c;
    int r;
    int w;
    int h;

    /** The card on screen, once there is one. */
    WidgetFrame frame;
    /** Last size told to a hosted widget, in dp, so it is only told when it changes. */
    int toldW;
    int toldH;

    DockItem(int id, String kind, int widgetId, int c, int r, int w, int h) {
        this.id = id;
        this.kind = kind;
        this.widgetId = widgetId;
        this.c = c;
        this.r = r;
        this.w = w;
        this.h = h;
    }

    boolean isApp() {
        return APP.equals(kind);
    }

    GridPlanner.Item toItem() {
        return new GridPlanner.Item(id, c, r, w, h);
    }

    static List<GridPlanner.Item> toItems(List<DockItem> items) {
        List<GridPlanner.Item> out = new ArrayList<>(items.size());
        for (DockItem it : items) out.add(it.toItem());
        return out;
    }

    /** Copies the cells of a plan back onto the items it was made from. */
    static void apply(List<DockItem> items, List<GridPlanner.Item> plan) {
        for (GridPlanner.Item p : plan) {
            for (DockItem it : items) {
                if (it.id == p.id) {
                    it.c = p.c;
                    it.r = p.r;
                    it.w = p.w;
                    it.h = p.h;
                }
            }
        }
    }

    /** The saved dock, or null when nothing has ever been saved. */
    static List<DockItem> load(SharedPreferences prefs) {
        String json = prefs.getString(KEY, null);
        if (json == null) return null;
        List<DockItem> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String kind = o.optString("kind", APP);
                if (!CLOCK.equals(kind) && !BATTERY.equals(kind) && !APP.equals(kind)) continue;
                out.add(new DockItem(o.getInt("id"), kind, o.optInt("widget", -1),
                        o.optInt("c", 0), o.optInt("r", 0), Math.max(1, o.optInt("w", 1)), Math.max(1, o.optInt("h", 1))));
            }
        } catch (JSONException e) {
            Log.w("ThumbDock", "saved dock unreadable", e);
        }
        return out;
    }

    static void save(SharedPreferences prefs, List<DockItem> items) {
        JSONArray arr = new JSONArray();
        try {
            for (DockItem it : items) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("kind", it.kind);
                o.put("widget", it.widgetId);
                o.put("c", it.c);
                o.put("r", it.r);
                o.put("w", it.w);
                o.put("h", it.h);
                arr.put(o);
            }
        } catch (JSONException e) {
            Log.w("ThumbDock", "dock not saved", e);
            return;
        }
        prefs.edit().putString(KEY, arr.toString()).apply();
    }
}
