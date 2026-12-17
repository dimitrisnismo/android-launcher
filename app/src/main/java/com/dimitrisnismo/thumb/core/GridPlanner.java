package com.dimitrisnismo.thumb.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Widgets snap to a small grid. When one is dropped on a cell, the others make room for it,
 * moving as little as possible in total. Pure logic, no Android.
 */
public final class GridPlanner {
    /** Stop searching after this many tries and keep the best arrangement found so far. */
    private static final int BUDGET = 60000;

    private GridPlanner() {}

    public static final class Item {
        public final int id;
        public final int c;
        public final int r;
        public final int w;
        public final int h;

        public Item(int id, int c, int r, int w, int h) {
            this.id = id;
            this.c = c;
            this.r = r;
            this.w = w;
            this.h = h;
        }

        public Item at(int col, int row) {
            return new Item(id, col, row, w, h);
        }

        public boolean overlaps(Item o) {
            return c < o.c + o.w && o.c < c + w && r < o.r + o.h && o.r < r + h;
        }

        @Override
        public String toString() {
            return id + "@" + c + "," + r + " " + w + "x" + h;
        }
    }

    /** True when every item is inside the grid and none overlap. */
    public static boolean valid(List<Item> items, int cols, int rows) {
        for (int i = 0; i < items.size(); i++) {
            Item a = items.get(i);
            if (a.w < 1 || a.h < 1 || a.c < 0 || a.r < 0 || a.c + a.w > cols || a.r + a.h > rows) return false;
            for (int j = i + 1; j < items.size(); j++) {
                if (a.overlaps(items.get(j))) return false;
            }
        }
        return true;
    }

    /**
     * Where everything ends up if item {@code id} is put at (col, row): that item exactly there,
     * the rest moved by the smallest total number of cells. Null when it cannot fit.
     * The result keeps the order of {@code items}.
     */
    public static List<Item> plan(List<Item> items, int id, int col, int row, int cols, int rows) {
        Item me = null;
        for (Item it : items) {
            if (it.id == id) me = it;
        }
        if (me == null || col < 0 || row < 0 || col + me.w > cols || row + me.h > rows) return null;

        final List<Item> rest = new ArrayList<>();
        for (Item it : items) {
            if (it.id != id) rest.add(it);
        }
        // Biggest first: they have the fewest places to go.
        Collections.sort(rest, new Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return b.w * b.h - a.w * a.h;
            }
        });

        Search s = new Search(rest, cols, rows);
        s.mark(col, row, me.w, me.h, true);
        s.walk(0, 0);
        if (s.best == null) return null;

        List<Item> out = new ArrayList<>(items.size());
        for (Item it : items) {
            if (it.id == id) {
                out.add(it.at(col, row));
            } else {
                int k = rest.indexOf(it);
                out.add(it.at(s.best[k][0], s.best[k][1]));
            }
        }
        return out;
    }

    /** Total number of cells the items moved between two arrangements of the same items. */
    public static int moved(List<Item> before, List<Item> after, int exceptId) {
        int sum = 0;
        for (Item a : before) {
            if (a.id == exceptId) continue;
            for (Item b : after) {
                if (b.id == a.id) sum += Math.abs(a.c - b.c) + Math.abs(a.r - b.r);
            }
        }
        return sum;
    }

    /**
     * Adds a new item, in the first free place if there is one, otherwise wherever the others
     * have to move least. Null when the grid is too full. {@code fresh.c/r} are ignored.
     */
    public static List<Item> insert(List<Item> items, Item fresh, int cols, int rows) {
        if (fresh.w > cols || fresh.h > rows) return null;
        List<Item> all = new ArrayList<>(items);
        all.add(fresh);
        List<Item> bestPlan = null;
        int bestCost = Integer.MAX_VALUE;
        for (int r = 0; r + fresh.h <= rows; r++) {
            for (int c = 0; c + fresh.w <= cols; c++) {
                List<Item> p = plan(all, fresh.id, c, r, cols, rows);
                if (p == null) continue;
                int cost = moved(all, p, fresh.id);
                if (cost < bestCost) {
                    bestCost = cost;
                    bestPlan = p;
                    if (cost == 0) return bestPlan;
                }
            }
        }
        return bestPlan;
    }

    /**
     * Fits saved items into a grid that may have fewer rows than when they were saved.
     * Items keep their place when they can; the rest are re-inserted; those that fit nowhere are dropped.
     */
    public static List<Item> fit(List<Item> items, int cols, int rows) {
        List<Item> out = new ArrayList<>();
        List<Item> later = new ArrayList<>();
        for (Item it : items) {
            Item clipped = new Item(it.id, it.c, it.r, Math.min(it.w, cols), Math.min(it.h, rows));
            List<Item> probe = new ArrayList<>(out);
            probe.add(clipped);
            if (valid(probe, cols, rows)) {
                out.add(clipped);
            } else {
                later.add(clipped);
            }
        }
        for (Item it : later) {
            List<Item> p = insert(out, it, cols, rows);
            if (p != null) out = p;
        }
        return out;
    }

    private static final class Search {
        final List<Item> rest;
        final int cols;
        final int rows;
        final boolean[][] used;
        final int[][][] order;
        final int[][] pos;
        int[][] best;
        int bestCost = Integer.MAX_VALUE;
        int nodes;

        Search(List<Item> rest, int cols, int rows) {
            this.rest = rest;
            this.cols = cols;
            this.rows = rows;
            used = new boolean[rows][cols];
            pos = new int[rest.size()][2];
            order = new int[rest.size()][][];
            for (int i = 0; i < rest.size(); i++) {
                order[i] = candidates(rest.get(i));
            }
        }

        /** Every place the item could go, nearest to where it is now first. */
        int[][] candidates(final Item w) {
            List<int[]> list = new ArrayList<>();
            for (int r = 0; r + w.h <= rows; r++) {
                for (int c = 0; c + w.w <= cols; c++) {
                    list.add(new int[] {c, r, Math.abs(c - w.c) + Math.abs(r - w.r)});
                }
            }
            Collections.sort(list, new Comparator<int[]>() {
                @Override
                public int compare(int[] a, int[] b) {
                    if (a[2] != b[2]) return a[2] - b[2];
                    if (a[1] != b[1]) return a[1] - b[1];
                    return a[0] - b[0];
                }
            });
            return list.toArray(new int[0][]);
        }

        boolean free(int c, int r, int w, int h) {
            for (int y = r; y < r + h; y++) {
                for (int x = c; x < c + w; x++) {
                    if (used[y][x]) return false;
                }
            }
            return true;
        }

        void mark(int c, int r, int w, int h, boolean on) {
            for (int y = r; y < r + h; y++) {
                for (int x = c; x < c + w; x++) {
                    used[y][x] = on;
                }
            }
        }

        void walk(int i, int cost) {
            if (cost >= bestCost) return;
            if (i == rest.size()) {
                bestCost = cost;
                best = new int[pos.length][2];
                for (int k = 0; k < pos.length; k++) {
                    best[k][0] = pos[k][0];
                    best[k][1] = pos[k][1];
                }
                return;
            }
            if (++nodes > BUDGET) return;
            Item w = rest.get(i);
            for (int[] cand : order[i]) {
                if (cost + cand[2] >= bestCost) break;
                if (!free(cand[0], cand[1], w.w, w.h)) continue;
                mark(cand[0], cand[1], w.w, w.h, true);
                pos[i][0] = cand[0];
                pos[i][1] = cand[1];
                walk(i + 1, cost + cand[2]);
                mark(cand[0], cand[1], w.w, w.h, false);
            }
        }
    }
}
