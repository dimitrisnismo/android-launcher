package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FolderGridTest {
    private static final Metrics RIGHT = new Metrics(412, 915, 44, 0, false);
    private static final Metrics LEFT = new Metrics(412, 915, 44, 0, true);

    @Test
    public void theCardSitsJustAboveTheBarAndGrowsWithItsApps() {
        FolderGrid one = new FolderGrid(RIGHT, 1);
        assertEquals(RIGHT.barTop - 12f, one.bottom, 0.001f);
        assertEquals(1, one.rows);
        assertEquals(one.bottom - 10f - 84f - 48f, one.top, 0.001f);
        FolderGrid five = new FolderGrid(RIGHT, 5);
        assertEquals(2, five.rows);
        assertEquals(84f, one.top - five.top, 0.001f);
        FolderGrid many = new FolderGrid(RIGHT, 30);
        assertEquals(8, many.rows);
        assertEquals("never taller than three rows", 3 * 84f, many.gridBottom() - many.gridTop, 0.001f);
        assertEquals(5 * 84f, many.maxScroll(), 0.001f);
        assertEquals(0f, five.maxScroll(), 0f);
        // Even the tallest card stays within the thumb's part of the screen.
        assertTrue(many.top >= RIGHT.h / 3f);
    }

    @Test
    public void theMostUsedAppIsInTheBottomRowOnTheThumbsSide() {
        FolderGrid g = new FolderGrid(RIGHT, 6);
        assertTrue(g.cx(0) > g.cx(1) && g.cx(1) > g.cx(2) && g.cx(2) > g.cx(3));
        assertEquals(g.cx(0), g.cx(4), 0.001f);
        assertTrue("the fifth app starts the row above", g.cy(4, 0) < g.cy(0, 0));
        FolderGrid l = new FolderGrid(LEFT, 6);
        assertTrue(l.cx(0) < l.cx(1));
        assertEquals(412f - g.cx(0), l.cx(0), 0.001f);
    }

    @Test
    public void everyAppIsFoundUnderItsOwnCentre() {
        for (Metrics m : new Metrics[] {RIGHT, LEFT}) {
            for (int n : new int[] {1, 4, 5, 11, 12}) {
                FolderGrid g = new FolderGrid(m, n);
                for (int i = 0; i < n; i++) {
                    assertEquals("app " + i + " of " + n, i, g.indexAt(g.cx(i), g.cy(i, 0), 0));
                    assertTrue(g.inCard(g.cx(i), g.cy(i, 0)));
                }
            }
        }
        FolderGrid g = new FolderGrid(RIGHT, 5);
        assertEquals("an empty cell is nothing", -1, g.indexAt(g.cx(3), g.cy(4, 0), 0));
        assertEquals(-1, g.indexAt(g.cx(0), g.top + 10f, 0));
        assertTrue(g.inHeader(g.cx(0), g.top + 10f));
        assertFalse(g.inHeader(g.cx(0), g.cy(0, 0)));
        assertFalse(g.inCard(g.cx(0), g.bottom + 5f));
    }

    @Test
    public void aLongFolderScrolls() {
        FolderGrid g = new FolderGrid(RIGHT, 30);
        assertEquals(-1, g.indexAt(g.cx(0), g.cy(16, 0), 0));
        float s = g.clamp(999f);
        assertEquals(g.maxScroll(), s, 0f);
        // Scrolled to the end, the last row is the top row on show.
        int last = 29;
        float y = g.cy(last, s);
        assertTrue(y > g.gridTop && y < g.gridBottom());
        assertEquals(last, g.indexAt(g.cx(last), y, s));
        assertEquals(0f, g.clamp(-5f), 0f);
    }
}
