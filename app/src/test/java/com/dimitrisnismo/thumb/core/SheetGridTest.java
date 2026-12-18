package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SheetGridTest {
    private static final Metrics RIGHT = new Metrics(412, 915, 45, 24, false);
    private static final Metrics LEFT = new Metrics(412, 915, 45, 24, true);
    private static final float[][] SCREENS = {
        {412, 915, 45, 24}, {360, 800, 28, 24}, {360, 640, 24, 48}, {393, 873, 40, 16}, {480, 1040, 36, 0}, {320, 568, 24, 48}
    };

    @Test
    public void theSheetStaysInTheThumbsPartOfTheScreen() {
        for (float[] s : SCREENS) {
            Metrics m = new Metrics(s[0], s[1], s[2], s[3], false);
            SheetGrid g = new SheetGrid(m, 100);
            String tag = (int) s[0] + "x" + (int) s[1];
            // The widgets step aside for it; it still never goes higher than a thumb is asked to.
            assertTrue(tag + " low enough", g.top >= m.h * 0.30f - 0.01f && g.top >= m.openTop);
            // The first row can be pressed without stretching past two thirds of the screen.
            assertTrue(tag + " first row at " + g.iconY(0, 0f), g.iconY(0, 0f) >= m.h / 3f);
            assertTrue(tag + " rows end above the bar", g.viewBottom < m.barTop);
            assertTrue(tag + " at least three rows show", g.viewHeight() >= 3 * SheetGrid.CELL_H - 10f);
        }
    }

    @Test
    public void fourAcrossReadingLeftToRightForEitherHand() {
        for (Metrics m : new Metrics[] {RIGHT, LEFT}) {
            SheetGrid g = new SheetGrid(m, 30);
            assertEquals(8, g.rows);
            assertTrue(g.cx(0) < g.cx(1) && g.cx(1) < g.cx(2) && g.cx(2) < g.cx(3));
            assertEquals(g.cx(0), g.cx(4), 0.001f);
            assertEquals(SheetGrid.CELL_H, g.iconY(4, 0f) - g.iconY(0, 0f), 0.001f);
            assertTrue("cells keep clear of the screen's edges", g.left >= 8f && g.right <= m.w - 8f);
            assertTrue("a cell is wide enough for a name", g.cellW >= 70f);
        }
        // The rail is on the thumb's side.
        SheetGrid r = new SheetGrid(RIGHT, 30);
        SheetGrid l = new SheetGrid(LEFT, 30);
        assertTrue(r.railLeft >= r.right);
        assertTrue(l.railRight <= l.left);
        assertEquals(RIGHT.w - r.railX(), l.railX(), 0.001f);
    }

    @Test
    public void scrollingEndsWithTheLastRowClearOfTheBar() {
        SheetGrid few = new SheetGrid(RIGHT, 8);
        assertEquals(0f, few.maxScroll(), 0f);
        assertEquals(0f, few.clamp(120f), 0f);
        SheetGrid many = new SheetGrid(RIGHT, 150);
        assertEquals(38, many.rows);
        float max = many.maxScroll();
        assertTrue(max > 0f);
        assertEquals(max, many.clamp(1e6f), 0f);
        assertEquals(0f, many.clamp(-50f), 0f);
        // At the end the last app's name is above the line where the rows stop.
        assertTrue(many.labelY(149, max) + 8f <= many.viewBottom);
        assertTrue(many.labelY(149, max) + 8f >= many.viewBottom - 30f);
    }

    @Test
    public void aFingerFindsEveryAppWhereItIsDrawn() {
        for (Metrics m : new Metrics[] {RIGHT, LEFT}) {
            SheetGrid g = new SheetGrid(m, 61);
            for (float scroll : new float[] {0f, 37f, g.maxScroll() / 2f, g.maxScroll()}) {
                for (int i = 0; i < 61; i++) {
                    float y = g.iconY(i, scroll);
                    if (y < g.gridTop || y > g.viewBottom) continue;
                    assertEquals("app " + i + " at scroll " + scroll, i, g.indexAt(g.cx(i), y, scroll));
                    if (g.labelY(i, scroll) < g.viewBottom) {
                        assertEquals(i, g.indexAt(g.cx(i) + 10f, g.labelY(i, scroll), scroll));
                    }
                }
            }
            // The empty cells after the last app, the rail, the grabber and the bar are not apps.
            assertEquals(-1, g.indexAt(g.cx(3), g.iconY(63, g.maxScroll()), g.maxScroll()));
            assertEquals(-1, g.indexAt(g.railX(), g.iconY(0, 0f), 0f));
            assertEquals(-1, g.indexAt(g.cx(1), g.top + 6f, 0f));
            assertEquals(-1, g.indexAt(g.cx(1), g.viewBottom + 12f, 0f));
        }
    }

    @Test
    public void whatIsInView() {
        SheetGrid g = new SheetGrid(RIGHT, 100);
        assertEquals(0, g.firstVisible(0f));
        int last = g.lastVisible(0f);
        assertTrue(last >= 19 && last <= 27);
        assertEquals(8, g.firstVisible(2 * SheetGrid.CELL_H + 5f));
        assertEquals(99, g.lastVisible(g.maxScroll()));
        SheetGrid none = new SheetGrid(RIGHT, 0);
        assertEquals(0, none.firstVisible(0f));
        assertEquals(0, none.lastVisible(0f));
        assertEquals(0f, none.maxScroll(), 0f);
    }

    @Test
    public void jumpingToAnAppBringsItsRowDownIntoComfort() {
        SheetGrid g = new SheetGrid(RIGHT, 200);
        assertEquals("the first rows cannot come lower than they are", 0f, g.scrollFor(0), 0f);
        float s = g.scrollFor(100);
        float y = g.iconY(100, s);
        assertTrue("its row shows", y > g.gridTop && y < g.viewBottom);
        assertTrue("and not at the very top, where the thumb has to stretch", y - g.gridTop >= 0.2f * g.viewHeight());
        assertEquals("the last rows stop at the end", g.maxScroll(), g.scrollFor(199), 0f);
    }

    @Test
    public void theRailOfLetters() {
        SheetGrid g = new SheetGrid(RIGHT, 100);
        // Few letters sit together, half way up; many share the rail's whole height.
        assertEquals(24f, g.railPitch(8), 0.001f);
        assertEquals(24f, g.railY(1, 8) - g.railY(0, 8), 0.001f);
        float mid = (g.railY(0, 8) + g.railY(7, 8)) / 2f;
        assertEquals((g.gridTop + g.viewBottom) / 2f, mid, 4f);
        assertTrue(g.railPitch(45) < 24f);
        assertTrue("45 letters fit", g.railY(0, 45) > g.gridTop && g.railY(44, 45) < g.viewBottom);
        for (int n : new int[] {1, 8, 26, 45}) {
            for (int k = 0; k < n; k++) {
                assertEquals(k, g.railIndex(g.railY(k, n), n));
            }
            assertEquals(0, g.railIndex(g.gridTop - 40f, n));
            assertEquals(n - 1, g.railIndex(g.viewBottom + 40f, n));
        }
        assertEquals(-1, g.railIndex(400f, 0));

        assertTrue(g.inRail(g.railX(), g.railY(3, 8)));
        assertTrue("out to the edge of the screen", g.inRail(RIGHT.w - 1f, g.railY(3, 8)));
        assertFalse(g.inRail(g.cx(3), g.railY(3, 8)));
        assertFalse("above the sheet", g.inRail(g.railX(), g.top - 30f));
        SheetGrid l = new SheetGrid(LEFT, 100);
        assertTrue(l.inRail(1f, l.railY(3, 8)));
        assertFalse(l.inRail(l.cx(0), l.railY(3, 8)));
    }

    @Test
    public void aShortListGetsAShortSheetDownByTheThumb() {
        for (float[] s : SCREENS) {
            Metrics m = new Metrics(s[0], s[1], s[2], s[3], false);
            String tag = (int) s[0] + "x" + (int) s[1];
            SheetGrid full = new SheetGrid(m, 200);
            assertEquals(tag, full.fullTop, full.top, 0f);
            assertTrue(tag, full.hasRail());

            // One row: the sheet is just tall enough for it, and the row sits right above the bar.
            SheetGrid one = new SheetGrid(m, 3);
            assertEquals(1, one.rows);
            assertTrue(tag + " lower than a full sheet", one.top > full.top + SheetGrid.CELL_H);
            assertEquals(tag + " nothing to scroll", 0f, one.maxScroll(), 0f);
            assertFalse(tag + " and so no rail", one.hasRail());
            assertFalse(one.inRail(one.railX(), one.iconY(0, 0f)));
            float rowBottom = one.cellTop(0, 0f) + SheetGrid.CELL_H;
            assertTrue(tag + " the row ends just above the bar: " + (one.viewBottom - rowBottom),
                    one.viewBottom - rowBottom >= 0f && one.viewBottom - rowBottom <= 20f);
            for (int i = 0; i < 3; i++) {
                assertEquals(tag, i, one.indexAt(one.cx(i), one.iconY(i, 0f), 0f));
            }
            assertEquals("above the short sheet there is nothing to press", -1,
                    one.indexAt(one.cx(0), full.gridTop + 20f, 0f));
            assertEquals(one.fullTop, full.fullTop, 0f);

            // The columns stand where they stand in a long list: changing tab moves nothing sideways.
            assertEquals(full.cx(2), one.cx(2), 0f);

            // An empty list still has a sheet to show.
            SheetGrid none = new SheetGrid(m, 0);
            assertTrue(none.top < none.viewBottom - SheetGrid.CELL_H);
            assertFalse(none.hasRail());

            // As rows are added the sheet grows, up to its full height and no further.
            float last = one.top;
            boolean reachedFull = false;
            for (int n = 5; n <= 80; n += 4) {
                SheetGrid g = new SheetGrid(m, n);
                assertTrue(tag + " " + n, g.top <= last && g.top >= full.top);
                assertEquals(tag + " " + n + " scrolls only when it is full height", g.maxScroll() > 0f, g.hasRail());
                if (g.maxScroll() > 0f) assertEquals(full.top, g.top, 0f);
                if (g.top == full.top) reachedFull = true;
                last = g.top;
            }
            assertTrue(tag, reachedFull);
        }
    }
}
