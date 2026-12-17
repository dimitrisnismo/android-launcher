package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class StripBarTest {
    @Test
    public void chipsThatFitAreCentredAndDoNotScroll() {
        Strip s = new Strip(new float[] {40, 60, 50}, 4, 300);
        assertEquals(158f, s.total, 0.001f);
        assertEquals(0f, s.maxScroll(), 0f);
        assertEquals(71f, s.left(0, 0), 0.001f);
        assertEquals(115f, s.left(1, 0), 0.001f);
        assertEquals(0, s.indexAt(75, 0));
        assertEquals(1, s.indexAt(150, 0));
        assertEquals(2, s.indexAt(200, 0));
        assertEquals(-1, s.indexAt(20, 0));
        assertEquals(-1, s.indexAt(301, 0));
        assertEquals(0f, s.reveal(2, 0), 0f);
    }

    @Test
    public void aLongRowScrollsJustEnoughToShowAChip() {
        Strip s = new Strip(new float[] {60, 60, 60, 60, 60, 60}, 4, 200);
        assertEquals(380f, s.total, 0.001f);
        assertEquals(180f, s.maxScroll(), 0.001f);
        assertEquals(0f, s.left(0, 0), 0f);
        assertEquals(-50f, s.left(0, 50), 0.001f);
        assertEquals(0f, s.clamp(-10), 0f);
        assertEquals(180f, s.clamp(999), 0f);
        // Chip 3 spans 192..252: it has to come in from the right, with a peek of the next one.
        assertEquals(70f, s.reveal(3, 0), 0.001f);
        // Already in view: no movement.
        assertEquals(70f, s.reveal(2, 70), 0.001f);
        // The last chip stops at the end of the row.
        assertEquals(180f, s.reveal(5, 0), 0.001f);
        // Going back to the first.
        assertEquals(0f, s.reveal(0, 180), 0.001f);
        assertEquals(3, s.indexAt(130, 70));
        assertEquals(0, new Strip(new float[0], 4, 100).count());
        assertEquals(-1, new Strip(new float[0], 4, 100).indexAt(10, 0));
    }

    @Test
    public void theBarChangesWithTheMenu() {
        Bar home = Bar.plan(false, false, true);
        assertEquals(Bar.FAR_SETTINGS, home.far);
        assertEquals(Bar.PILL_SPLIT, home.pill);
        assertFalse(home.appsCloses);

        Bar open = Bar.plan(true, false, true);
        assertEquals(Bar.FAR_CLOSE, open.far);
        assertEquals(Bar.PILL_TABS, open.pill);

        Bar openNoTabs = Bar.plan(true, false, false);
        assertEquals(Bar.FAR_SETTINGS, openNoTabs.far);
        assertEquals(Bar.PILL_SPLIT, openNoTabs.pill);
        assertTrue("with no tabs the Apps half closes the menu", openNoTabs.appsCloses);

        assertEquals(Bar.PILL_TABS, Bar.plan(false, true, true).pill);
        assertEquals(Bar.FAR_SETTINGS, Bar.plan(true, true, true).far);
        assertEquals(Bar.PILL_SEARCH, Bar.plan(false, true, false).pill);
    }

    @Test
    public void appsIsOnTheThumbsSide() {
        Metrics r = new Metrics(412, 915, 44, 0, false);
        float y = r.barTop + 19f;
        assertEquals(20f, Bar.farLeft(r), 0.001f);
        assertEquals(66f, Bar.pillLeft(r), 0.001f);
        assertEquals(392f, Bar.pillRight(r), 0.001f);
        assertEquals(Bar.FAR, Bar.target(r, Bar.PILL_SPLIT, 39, y));
        assertEquals(Bar.SEARCH, Bar.target(r, Bar.PILL_SPLIT, 150, y));
        assertEquals(Bar.APPS, Bar.target(r, Bar.PILL_SPLIT, 310, y));
        assertEquals(Bar.APPS, Bar.target(r, Bar.PILL_SPLIT, 396, y));
        assertEquals(Bar.NONE, Bar.target(r, Bar.PILL_SPLIT, 310, r.barTop - 30));
        assertEquals(Bar.SEARCH, Bar.target(r, Bar.PILL_TABS, 80, y));
        assertEquals(Bar.CHIPS, Bar.target(r, Bar.PILL_TABS, 200, y));
        assertEquals(Bar.SEARCH, Bar.target(r, Bar.PILL_SEARCH, 380, y));
        assertTrue(Bar.chipsLeft(r) >= Bar.searchRight(r, Bar.PILL_TABS) - 0.001f);

        Metrics l = new Metrics(412, 915, 44, 0, true);
        assertEquals(Bar.FAR, Bar.target(l, Bar.PILL_SPLIT, 373, y));
        assertEquals(Bar.APPS, Bar.target(l, Bar.PILL_SPLIT, 100, y));
        assertEquals(Bar.APPS, Bar.target(l, Bar.PILL_SPLIT, 14, y));
        assertEquals(Bar.SEARCH, Bar.target(l, Bar.PILL_SPLIT, 260, y));
        assertEquals(Bar.SEARCH, Bar.target(l, Bar.PILL_TABS, 330, y));
        assertEquals(Bar.CHIPS, Bar.target(l, Bar.PILL_TABS, 100, y));
        // Mirror images of each other.
        assertEquals(412f - Bar.appsRight(r), Bar.appsLeft(l), 0.001f);
        assertEquals(412f - Bar.farRight(r), Bar.farLeft(l), 0.001f);
    }

    @Test
    public void theBarFitsEveryScreen() {
        float[][] screens = {{320, 568, 24, 48}, {360, 780, 30, 20}, {412, 915, 44, 0}, {480, 1040, 50, 24}};
        for (float[] s : screens) {
            for (int hand = 0; hand < 2; hand++) {
                Metrics m = new Metrics(s[0], s[1], s[2], s[3], hand == 1);
                assertTrue(Bar.farLeft(m) >= 0f && Bar.farRight(m) <= m.w);
                assertTrue(Bar.pillLeft(m) >= 0f && Bar.pillRight(m) <= m.w);
                assertTrue("room for tabs", Bar.chipsRight(m) - Bar.chipsLeft(m) >= 180f);
                assertTrue("halves wide enough to hit", Bar.appsRight(m) - Bar.appsLeft(m) >= 110f);
            }
        }
    }
}
