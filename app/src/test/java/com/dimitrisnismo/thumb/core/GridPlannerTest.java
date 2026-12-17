package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.dimitrisnismo.thumb.core.GridPlanner.Item;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.Test;

public class GridPlannerTest {
    private static final int CLOCK = 1;
    private static final int WEATHER = 2;
    private static final int BATTERY = 3;
    private static final int MUSIC = 4;

    /** The four widgets of the design, where the design puts them. */
    private static List<Item> design() {
        return new ArrayList<>(Arrays.asList(
                new Item(CLOCK, 0, 0, 2, 2),
                new Item(WEATHER, 2, 0, 2, 1),
                new Item(BATTERY, 2, 1, 1, 1),
                new Item(MUSIC, 0, 2, 3, 1)));
    }

    private static Item find(List<Item> items, int id) {
        for (Item it : items) {
            if (it.id == id) return it;
        }
        throw new AssertionError("missing " + id);
    }

    /** Smallest possible total move, by trying everything. */
    private static int bruteForce(List<Item> items, int id, int col, int row, int cols, int rows) {
        Item me = find(items, id);
        if (col < 0 || row < 0 || col + me.w > cols || row + me.h > rows) return -1;
        List<Item> rest = new ArrayList<>();
        for (Item it : items) {
            if (it.id != id) rest.add(it);
        }
        List<Item> set = new ArrayList<>();
        set.add(me.at(col, row));
        int best = walk(rest, 0, set, 0, cols, rows, Integer.MAX_VALUE);
        return best == Integer.MAX_VALUE ? -1 : best;
    }

    private static int walk(List<Item> rest, int i, List<Item> set, int cost, int cols, int rows, int best) {
        if (i == rest.size()) return Math.min(best, cost);
        Item w = rest.get(i);
        for (int r = 0; r + w.h <= rows; r++) {
            for (int c = 0; c + w.w <= cols; c++) {
                Item cand = w.at(c, r);
                boolean clash = false;
                for (Item o : set) {
                    if (cand.overlaps(o)) clash = true;
                }
                if (clash) continue;
                set.add(cand);
                best = walk(rest, i + 1, set, cost + Math.abs(c - w.c) + Math.abs(r - w.r), cols, rows, best);
                set.remove(set.size() - 1);
            }
        }
        return best;
    }

    @Test
    public void neighbourStepsAside() {
        List<Item> p = GridPlanner.plan(design(), WEATHER, 2, 1, 4, 3);
        assertNotNull(p);
        assertTrue(GridPlanner.valid(p, 4, 3));
        assertEquals(2, find(p, WEATHER).c);
        assertEquals(1, find(p, WEATHER).r);
        assertEquals(2, find(p, BATTERY).c);
        assertEquals(0, find(p, BATTERY).r);
        assertEquals(1, GridPlanner.moved(design(), p, WEATHER));
        assertEquals(0, find(p, CLOCK).c);
        assertEquals(2, find(p, MUSIC).r);
    }

    @Test
    public void nothingMovesWhenThereIsRoom() {
        List<Item> p = GridPlanner.plan(design(), MUSIC, 1, 2, 4, 3);
        assertNotNull(p);
        assertEquals(0, GridPlanner.moved(design(), p, MUSIC));
        assertEquals(1, find(p, MUSIC).c);
        assertTrue(GridPlanner.valid(p, 4, 3));
    }

    @Test
    public void bigWidgetPushesTwoOthers() {
        List<Item> p = GridPlanner.plan(design(), CLOCK, 2, 0, 4, 3);
        assertNotNull(p);
        assertTrue(GridPlanner.valid(p, 4, 3));
        assertEquals(bruteForce(design(), CLOCK, 2, 0, 4, 3), GridPlanner.moved(design(), p, CLOCK));
    }

    @Test
    public void keepsTheOrderOfTheList() {
        List<Item> p = GridPlanner.plan(design(), BATTERY, 0, 0, 4, 3);
        assertNotNull(p);
        assertEquals(CLOCK, p.get(0).id);
        assertEquals(WEATHER, p.get(1).id);
        assertEquals(BATTERY, p.get(2).id);
        assertEquals(MUSIC, p.get(3).id);
    }

    @Test
    public void refusesWhatCannotFit() {
        List<Item> tight = new ArrayList<>(Arrays.asList(
                new Item(1, 0, 0, 4, 2), new Item(2, 0, 2, 2, 1), new Item(3, 2, 2, 2, 1)));
        assertNull(GridPlanner.plan(tight, 2, 1, 2, 4, 3));
        assertNull(GridPlanner.plan(design(), CLOCK, 3, 0, 4, 3));
        assertNull(GridPlanner.plan(design(), CLOCK, 0, 2, 4, 3));
        assertNull(GridPlanner.plan(design(), CLOCK, -1, 0, 4, 3));
        assertNull(GridPlanner.plan(design(), 99, 0, 0, 4, 3));
    }

    @Test
    public void matchesAnExhaustiveSearch() {
        Random rnd = new Random(7);
        int checked = 0;
        int accepted = 0;
        for (int round = 0; round < 160; round++) {
            List<Item> items = new ArrayList<>();
            int want = 2 + rnd.nextInt(4);
            for (int tries = 0; tries < 60 && items.size() < want; tries++) {
                int w = 1 + rnd.nextInt(3);
                int h = 1 + rnd.nextInt(2);
                Item cand = new Item(items.size() + 1, rnd.nextInt(5 - w), rnd.nextInt(4 - h), w, h);
                List<Item> probe = new ArrayList<>(items);
                probe.add(cand);
                if (GridPlanner.valid(probe, 4, 3)) items.add(cand);
            }
            for (Item it : items) {
                for (int r = 0; r < 3; r++) {
                    for (int c = 0; c < 4; c++) {
                        int expect = bruteForce(items, it.id, c, r, 4, 3);
                        List<Item> p = GridPlanner.plan(items, it.id, c, r, 4, 3);
                        checked++;
                        if (expect < 0) {
                            assertNull("should refuse " + items + " move " + it.id + " to " + c + "," + r, p);
                            continue;
                        }
                        accepted++;
                        assertNotNull("should accept " + items + " move " + it.id + " to " + c + "," + r, p);
                        assertTrue(GridPlanner.valid(p, 4, 3));
                        assertEquals(items.size(), p.size());
                        assertEquals(c, find(p, it.id).c);
                        assertEquals(r, find(p, it.id).r);
                        assertEquals("cost for " + items + " move " + it.id + " to " + c + "," + r,
                                expect, GridPlanner.moved(items, p, it.id));
                    }
                }
            }
        }
        assertTrue("checked " + checked, checked > 4000);
        assertTrue("accepted " + accepted, accepted > 1000);
    }

    @Test
    public void addsInTheFirstFreePlace() {
        List<Item> p = GridPlanner.insert(design(), new Item(9, 0, 0, 1, 1), 4, 3);
        assertNotNull(p);
        assertEquals(5, p.size());
        assertEquals(3, find(p, 9).c);
        assertEquals(1, find(p, 9).r);
        assertEquals(0, GridPlanner.moved(design(), p, 9));
    }

    @Test
    public void makesRoomForANewWidget() {
        // Only (3,1) and (3,2) are free: a 1 x 2 fits as it is, a 2 x 1 needs something to move.
        List<Item> tall = GridPlanner.insert(design(), new Item(9, 0, 0, 1, 2), 4, 3);
        assertNotNull(tall);
        assertEquals(0, GridPlanner.moved(design(), tall, 9));
        List<Item> wide = GridPlanner.insert(design(), new Item(9, 0, 0, 2, 1), 4, 3);
        assertNotNull(wide);
        assertTrue(GridPlanner.valid(wide, 4, 3));
        assertTrue(GridPlanner.moved(design(), wide, 9) > 0);
        assertNull(GridPlanner.insert(design(), new Item(9, 0, 0, 2, 2), 4, 3));
        assertNull(GridPlanner.insert(design(), new Item(9, 0, 0, 5, 1), 4, 3));
    }

    @Test
    public void fitsASmallerGrid() {
        List<Item> p = GridPlanner.fit(design(), 4, 2);
        assertTrue(GridPlanner.valid(p, 4, 2));
        assertEquals(3, p.size());
        List<Item> one = GridPlanner.fit(design(), 4, 1);
        assertTrue(GridPlanner.valid(one, 4, 1));
        assertTrue(one.size() >= 2);
        assertEquals(4, GridPlanner.fit(design(), 4, 3).size());
    }

    @Test
    public void staysFastOnAFullGrid() {
        List<Item> full = new ArrayList<>();
        for (int i = 0; i < 12; i++) full.add(new Item(i + 1, i % 4, i / 4, 1, 1));
        long t0 = System.nanoTime();
        List<Item> p = GridPlanner.plan(full, 1, 3, 2, 4, 3);
        long ms = (System.nanoTime() - t0) / 1000000L;
        assertNotNull(p);
        assertTrue(GridPlanner.valid(p, 4, 3));
        assertEquals(5, GridPlanner.moved(full, p, 1));
        assertTrue("took " + ms + " ms", ms < 1500);

        List<Item> eleven = new ArrayList<>(full.subList(0, 11));
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 4; c++) {
                List<Item> q = GridPlanner.plan(eleven, 6, c, r, 4, 3);
                assertNotNull(q);
                assertTrue(GridPlanner.valid(q, 4, 3));
            }
        }
    }
}
