package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MetricsTest {
    /** Width, height, status bar, navigation bar: phones the layout has to work on. */
    private static final float[][] SCREENS = {
        {412, 915, 45, 24},
        {412, 915, 45, 48},
        {360, 780, 30, 20},
        {360, 780, 30, 48},
        {360, 800, 28, 16},
        {384, 824, 32, 20},
        {393, 873, 36, 20},
        {448, 998, 50, 24},
        {411, 891, 30, 0},
        {320, 640, 24, 48}
    };

    private static Metrics of(float[] s, boolean left, int layout, boolean always, int room, int cols) {
        return new Metrics(s[0], s[1], s[2], s[3], left, new Metrics.Setup(layout, always, room, cols));
    }

    @Test
    public void everyWayOfSharingTheScreenKeepsItsParts() {
        for (float[] s : SCREENS) {
            for (int layout = 0; layout < 3; layout++) {
                for (int room = 0; room < 3; room++) {
                    for (boolean always : new boolean[] {false, true}) {
                        for (int cols = 4; cols <= 5; cols++) {
                            Metrics m = of(s, false, layout, always, room, cols);
                            String name = (int) s[0] + "x" + (int) s[1] + "+" + (int) s[3] + " layout " + layout
                                    + " room " + room + (always ? " always" : "") + " cols " + cols;
                            assertTrue(name + " scale " + m.scale, m.scale >= 0.6f && m.scale <= 1f);
                            assertTrue(name + " rows " + m.rows, m.rows >= 1 && m.rows <= Metrics.MAX_ROWS);
                            assertTrue(name + " cell " + m.cellH, m.cellH >= Metrics.CELL_LEAST && m.cellH <= Metrics.CELL_MAX);
                            assertEquals(name + " grid width", s[0] - 20f, m.cellX(3) + m.cellW, 0.01f);
                            assertTrue(name + " places " + m.homePlaces, m.homePlaces >= 5);
                            // The widgets end before the apps begin: nothing runs into anything.
                            if (!(always && layout == Metrics.GRID)) {
                                assertTrue(name + " widgets clear the apps " + m.clipTop + " " + m.zoneTop,
                                        m.clipTop <= m.zoneTop + 0.5f);
                            }
                            assertTrue(name + " bar above nav bar", m.barTop + m.barH <= m.bottom - 7.9f);
                            assertTrue(name + " shift", m.shift >= 0f);
                            // Pulled, the widgets come all the way down to just above the bar.
                            assertTrue(name + " pulled dock above the bar", m.handleBottom + m.shift <= m.barTop - 9.9f);
                            assertTrue(name + " handle under dock", m.handleTop > m.gridBottom);
                            assertTrue(name + " the sheet stays low", m.sheetTop >= m.h * 0.30f - 0.01f);
                            if (layout == Metrics.GRID) {
                                HomeGrid g = m.grid;
                                assertTrue(name + " grid", g != null);
                                assertEquals(name, g.places(), m.homePlaces);
                                assertTrue(name + " grid above the bar", g.floor() <= m.barTop - 8f);
                                for (int p = 0; p < g.places(); p++) {
                                    assertTrue(name + " place " + p + " on screen",
                                            g.x(p) - g.labelW / 2f >= 0f && g.x(p) + g.labelW / 2f <= m.w);
                                }
                            } else {
                                assertTrue(name + " no grid", m.grid == null);
                                assertEquals(name + " x round trip", 137f, m.ax(m.x(137f)), 0.01f);
                                assertEquals(name + " y round trip", 512f, m.ay(m.y(512f)), 0.01f);
                                assertTrue(name + " column clears bar", m.y(855) <= m.barTop - 4f);
                            }

                            Metrics l = of(s, true, layout, always, room, cols);
                            assertEquals(name + " mirror", s[0] - m.x(200f), l.x(200f), 0.01f);
                            assertEquals(name + " mirror hinge", -20f, l.hingeX(), 0.01f);
                            assertEquals(name + " mirror handle", 20f, l.handleLeft(), 0.01f);
                            assertEquals(name + " same rows", m.rows, l.rows);
                            assertEquals(name + " same places", m.homePlaces, l.homePlaces);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void theHomeScreenHoldsMoreOfBothThanItUsedTo() {
        // A 360 x 780 phone had two rows of widgets and eleven apps; the Pixel three rows and eleven.
        Metrics small = of(new float[] {360, 780, 30, 20}, false, Metrics.GRID, false, Metrics.ROOM_EVEN, 4);
        assertTrue("small places " + small.homePlaces, small.homePlaces >= 16);
        assertTrue("small rows " + small.rows, small.rows >= 3);
        Metrics pixel = of(new float[] {412, 915, 45, 24}, false, Metrics.GRID, false, Metrics.ROOM_EVEN, 4);
        assertTrue("pixel places " + pixel.homePlaces, pixel.homePlaces >= 16);
        assertTrue("pixel rows " + pixel.rows, pixel.rows >= 5);
        // Five across: more again, still with room for widgets.
        Metrics five = of(new float[] {360, 780, 30, 20}, false, Metrics.GRID, false, Metrics.ROOM_EVEN, 5);
        assertEquals(20, five.homePlaces);
        assertTrue(five.rows >= 3);
    }

    @Test
    public void theRoomGoesToWhoeverIsAskedFor() {
        for (float[] s : SCREENS) {
            for (int layout = 0; layout < 3; layout++) {
                Metrics w = of(s, false, layout, false, Metrics.ROOM_WIDGETS, 4);
                Metrics e = of(s, false, layout, false, Metrics.ROOM_EVEN, 4);
                Metrics a = of(s, false, layout, false, Metrics.ROOM_APPS, 4);
                String name = (int) s[0] + "x" + (int) s[1] + " layout " + layout;
                assertTrue(name + " apps", w.homePlaces <= e.homePlaces && e.homePlaces <= a.homePlaces);
                assertTrue(name + " widgets", w.rows >= e.rows && e.rows >= a.rows);
            }
        }
    }

    @Test
    public void theWidgetsTakeTheRoomAboveTheApps() {
        Metrics m = of(new float[] {360, 780, 30, 20}, false, Metrics.GRID, false, Metrics.ROOM_EVEN, 4);
        // No band of empty screen is left between them: less than a row of widgets.
        assertTrue("gap " + (m.zoneTop - m.clipTop), m.zoneTop - m.clipTop < Metrics.CELL_MIN + Metrics.GAP);
    }

    @Test
    public void snapsToTheNearestCell() {
        Metrics m = new Metrics(412, 915, 44, 0, false);
        assertEquals(0, m.colAt(-50f, 2));
        assertEquals(0, m.colAt(60f, 2));
        assertEquals(1, m.colAt(70f, 2));
        assertEquals(2, m.colAt(400f, 2));
        assertEquals(3, m.colAt(400f, 1));
        assertEquals(0, m.rowAt(0f, 1));
        assertEquals(1, m.rowAt(m.cellY(1) + 3f, 1));
        assertEquals(m.rows - 1, m.rowAt(2000f, 1));
        assertEquals(m.rows - 2, m.rowAt(2000f, 2));
    }

    @Test
    public void theSetupIsComparedWhole() {
        Metrics a = new Metrics(412, 915, 44, 0, false, new Metrics.Setup(Metrics.GRID, false, 1, 4));
        Metrics b = new Metrics(412, 915, 44, 0, false, new Metrics.Setup(Metrics.GRID, false, 2, 4));
        Metrics c = new Metrics(412, 915, 44, 0, false, new Metrics.Setup(Metrics.GRID, false, 1, 4));
        assertTrue(!a.sameAs(b));
        assertTrue(a.sameAs(c));
    }
}
