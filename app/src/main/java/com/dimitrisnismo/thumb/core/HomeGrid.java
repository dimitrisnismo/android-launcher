package com.dimitrisnismo.thumb.core;

import java.util.ArrayList;
import java.util.List;

/**
 * The home screen's apps in the Grid layout: full rows of icons with their names, as on any
 * phone, but standing on the bar and growing upwards, so the thumb never has to leave the lower
 * part of the screen. Place p is in row p / cols (0 is the lowest) and p % cols steps away from
 * the thumb's side: a row added on top never renumbers the places under it. Pure math, no
 * Android; positions in dp.
 */
public final class HomeGrid {
    /** From the screen's edge to the first column. */
    public static final float PAD = 8f;
    public static final float ICON_MAX = 60f;
    public static final float ICON_MIN = 44f;
    /** An icon, and the name under it. */
    public static final float LABEL_GAP = 5f;
    public static final float LABEL_H = 16f;
    /** From the bottom of one row's names to the top of the next row's icons. */
    public static final float ROW_GAP = 7f;

    /** Columns of the cluster this grid took over from: its places are handed on four across. */
    public static final int CLUSTER_COLS = 4;
    /**
     * Where each place of the old cluster of eleven went: the same row, the nearest column. The
     * cluster leaned towards the thumb, so its places are named by rows from the bottom and by
     * steps from the thumb's side, as this grid's are.
     */
    private static final int[] FROM_CLUSTER = {9, 12, 6, 5, 10, 13, 7, 8, 1, 2, 0};

    public final int cols;
    public final int rows;
    public final float icon;
    /** From one icon to the next along a row, and from one row up to the next. */
    public final float pitchX;
    public final float pitchY;
    /** The widest a name is drawn. */
    public final float labelW;
    /** Centre of the lowest row's icons. */
    public final float baseY;
    private final boolean leftHanded;

    /**
     * @param w width of the screen
     * @param floor the line the lowest row's names end on
     */
    public HomeGrid(float w, float floor, int cols, int rows, boolean leftHanded) {
        this.cols = Math.max(1, cols);
        this.rows = Math.max(1, rows);
        this.leftHanded = leftHanded;
        pitchX = (w - 2f * PAD) / this.cols;
        icon = iconFor(w, this.cols);
        pitchY = pitchY(icon);
        labelW = pitchX - 6f;
        baseY = floor - LABEL_H - LABEL_GAP - icon / 2f;
    }

    /** An icon as large as a column allows, between the smallest that is easy to hit and the usual size. */
    public static float iconFor(float w, int cols) {
        float pitch = (w - 2f * PAD) / Math.max(1, cols);
        return Math.max(ICON_MIN, Math.min(ICON_MAX, pitch - 20f));
    }

    public static float pitchY(float icon) {
        return icon + LABEL_GAP + LABEL_H + ROW_GAP;
    }

    /** How high this many rows stand above the floor: up to the top of the highest icons. */
    public static float height(float icon, int rows) {
        return rows * pitchY(icon) - ROW_GAP;
    }

    public int places() {
        return cols * rows;
    }

    public int row(int place) {
        return place / cols;
    }

    /** Steps from the thumb's side: 0 is the column nearest the hand that holds the phone. */
    public int fromThumb(int place) {
        return place % cols;
    }

    /** Column counted from the left edge of the screen. */
    private int column(int place) {
        int t = place % cols;
        return leftHanded ? t : cols - 1 - t;
    }

    public float x(int place) {
        return PAD + pitchX * (column(place) + 0.5f);
    }

    public float y(int place) {
        return baseY - row(place) * pitchY;
    }

    /** Top of the highest row's icons. */
    public float top() {
        return baseY - (rows - 1) * pitchY - icon / 2f;
    }

    /** Bottom of the lowest row's names. */
    public float floor() {
        return baseY + icon / 2f + LABEL_GAP + LABEL_H;
    }

    private int placeOf(int row, int columnFromLeft) {
        int t = leftHanded ? columnFromLeft : cols - 1 - columnFromLeft;
        return row * cols + t;
    }

    /**
     * The place under a point, counting its icon and the name beneath, or -1. Only the first
     * {@code count} places are looked at: the ones that hold something. The thin strips between
     * rows belong to nobody, so a finger there is a finger on the wallpaper.
     */
    public int at(float px, float py, int count) {
        float fx = (px - PAD) / pitchX;
        if (fx < 0f || fx >= cols) return -1;
        // Measured upwards from the bottom of the lowest names; each row owns its icon and its name.
        float up = floor() - py;
        if (up < -4f) return -1;
        int r = (int) Math.floor(Math.max(0f, up) / pitchY);
        if (r >= rows) return -1;
        float inRow = up - r * pitchY;
        if (inRow > pitchY - ROW_GAP + 3f) return -1;
        int place = placeOf(r, (int) fx);
        return place < Math.min(count, places()) ? place : -1;
    }

    /**
     * The place something carried by a finger would land on: the cell the finger is over, for as
     * long as it is over the grid or a little outside it. -1 away from the grid, and over a place
     * beyond the first {@code count}: places fill up in order, with no gaps.
     */
    public int nearest(float px, float py, int count) {
        float fx = (px - PAD) / pitchX;
        if (fx < -0.4f || fx > cols + 0.4f) return -1;
        float fy = (baseY + pitchY / 2f - py) / pitchY;
        if (fy < -0.5f || fy > rows + 0.3f) return -1;
        int c = Math.max(0, Math.min(cols - 1, (int) Math.floor(fx)));
        int r = Math.max(0, Math.min(rows - 1, (int) Math.floor(fy)));
        int place = placeOf(r, c);
        return place < Math.min(count, places()) ? place : -1;
    }

    // ---- places saved under another arrangement -------------------------------------------------

    /**
     * The places of the cluster of eight or eleven the home screen used to be, as places of a
     * grid four across: everything stays in its row, in the column it was nearest to. Free
     * places come back as empty strings; whatever is new takes them.
     */
    public static List<String> fromCluster(List<String> old) {
        int size = 0;
        for (int i = 0; i < old.size() && i < FROM_CLUSTER.length; i++) size = Math.max(size, FROM_CLUSTER[i] + 1);
        List<String> out = blanks(size);
        List<String> rest = new ArrayList<>();
        for (int i = 0; i < old.size(); i++) {
            String id = old.get(i);
            if (id == null || id.isEmpty()) continue;
            if (i < FROM_CLUSTER.length) {
                out.set(FROM_CLUSTER[i], id);
            } else {
                rest.add(id);
            }
        }
        return withRest(out, rest);
    }

    /**
     * The same places in a grid with another number of columns: every app keeps its row and its
     * distance from the thumb's side. What stood in a column that no longer exists takes the first
     * free place.
     */
    public static List<String> recols(List<String> places, int from, int to) {
        if (from <= 0 || to <= 0 || from == to) return new ArrayList<>(places);
        int rowsUsed = (places.size() + from - 1) / from;
        List<String> out = blanks(rowsUsed * to);
        List<String> rest = new ArrayList<>();
        for (int i = 0; i < places.size(); i++) {
            String id = places.get(i);
            if (id == null || id.isEmpty()) continue;
            int t = i % from;
            if (t < to) {
                out.set((i / from) * to + t, id);
            } else {
                rest.add(id);
            }
        }
        return withRest(out, rest);
    }

    private static List<String> blanks(int n) {
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add("");
        return out;
    }

    private static List<String> withRest(List<String> out, List<String> rest) {
        int next = 0;
        for (String id : rest) {
            while (next < out.size() && !out.get(next).isEmpty()) next++;
            if (next < out.size()) {
                out.set(next, id);
            } else {
                out.add(id);
            }
        }
        return out;
    }
}
