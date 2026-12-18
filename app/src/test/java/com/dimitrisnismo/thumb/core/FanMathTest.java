package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FanMathTest {
    @Test
    public void placesMatchTheDesign() {
        assertEquals(361.58f, FanMath.px(150, FanMath.innerDeg(0)), 0.05f);
        assertEquals(592.56f, FanMath.py(150, FanMath.innerDeg(0)), 0.05f);
        assertEquals(240.33f, FanMath.px(240, FanMath.favDeg(2)), 0.05f);
        assertEquals(580.56f, FanMath.py(240, FanMath.favDeg(2)), 0.05f);
        assertEquals(104f, FanMath.wheelDeg(0, 0), 0.001f);
        assertEquals(129.2f, FanMath.wheelDeg(2, 0), 0.001f);
    }

    @Test
    public void homePlacesAreEighteenAndTheEasiestComeFirst() {
        assertEquals(10, FanMath.NEAR);
        assertEquals(18, FanMath.HOME);
        // The outer arc's first place is in its middle, on the wheel's own stops.
        assertEquals(FanMath.px(FanMath.R_WHEEL, FanMath.outerDeg(3)), FanMath.home(10)[0], 0.01f);
        assertEquals(FanMath.OUTER_SIZE, FanMath.home(17)[2], 0.001f);
        // Rank 0 is in the middle of the favourites arc.
        float[] best = FanMath.home(0);
        assertEquals(FanMath.px(240, FanMath.favDeg(2)), best[0], 0.01f);
        assertEquals(FanMath.py(240, FanMath.favDeg(2)), best[1], 0.01f);
        assertEquals(FanMath.FAV_SIZE, best[2], 0.001f);
        // Ranks 6 to 9 are on the inner arc, the middle two first.
        assertEquals(FanMath.px(150, FanMath.innerDeg(1)), FanMath.home(6)[0], 0.01f);
        assertEquals(FanMath.px(150, FanMath.innerDeg(2)), FanMath.home(7)[0], 0.01f);
        assertEquals(FanMath.INNER_SIZE, FanMath.home(9)[2], 0.001f);
        // No two places touch.
        for (int a = 0; a < FanMath.HOME; a++) {
            for (int b = a + 1; b < FanMath.HOME; b++) {
                float[] p = FanMath.home(a);
                float[] q = FanMath.home(b);
                double d = Math.hypot(p[0] - q[0], p[1] - q[1]);
                assertTrue("places " + a + " and " + b + " touch: " + d, d >= (p[2] + q[2]) / 2f + 6f);
            }
        }
    }

    @Test
    public void angleIsTheInverseOfPlacing() {
        for (float deg = 5; deg < 360; deg += 23) {
            assertEquals(deg, FanMath.angle(FanMath.px(300, deg), FanMath.py(300, deg)), 0.01f);
            assertEquals(300f, FanMath.dist(FanMath.px(300, deg), FanMath.py(300, deg)), 0.01f);
        }
    }

    @Test
    public void wheelStopsAtBothEnds() {
        assertEquals(-176.4f, FanMath.rotMin(22), 0.01f);
        assertEquals(0f, FanMath.rotMin(5), 0.001f);
        assertEquals(0f, FanMath.rotMin(0), 0.001f);
        assertEquals(0f, FanMath.clampRot(40f, 22), 0.001f);
        assertEquals(-176.4f, FanMath.clampRot(-900f, 22), 0.01f);
        // With the wheel turned all the way, the last app is still on the visible arc.
        float last = FanMath.wheelDeg(119, FanMath.rotMin(120));
        assertTrue(FanMath.wheelAlpha(last) >= 0.99f);
        assertTrue(FanMath.wheelAlpha(FanMath.wheelDeg(0, 0)) >= 0.99f);
    }

    @Test
    public void wheelFadesAtItsEnds() {
        assertEquals(0f, FanMath.wheelAlpha(91f), 0.001f);
        assertEquals(0.5f, FanMath.wheelAlpha(96.5f), 0.001f);
        assertEquals(1f, FanMath.wheelAlpha(150f), 0.001f);
        assertEquals(1f, FanMath.wheelAlpha(193f), 0.001f);
        assertEquals(0.5f, FanMath.wheelAlpha(195f), 0.001f);
        assertEquals(0f, FanMath.wheelAlpha(198f), 0.001f);
    }

    @Test
    public void jumpingToAnAppBringsItIntoView() {
        for (int n : new int[] {3, 22, 120}) {
            for (int i = 0; i < n; i++) {
                float deg = FanMath.wheelDeg(i, FanMath.rotFor(i, n));
                assertTrue("app " + i + " of " + n + " at " + deg, FanMath.wheelAlpha(deg) >= 0.99f);
            }
        }
        assertEquals(140f, FanMath.wheelDeg(60, FanMath.rotFor(60, 120)), 0.01f);
    }

    @Test
    public void rimLettersRoundTrip() {
        assertEquals(8.6f, FanMath.rimStep(11), 0.001f);
        assertEquals(94f / 39f, FanMath.rimStep(40), 0.001f);
        for (int letters : new int[] {1, 2, 11, 26, 40}) {
            for (int i = 0; i < letters; i++) {
                assertEquals(i, FanMath.rimIndex(FanMath.rimDeg(i, letters), letters));
            }
            assertEquals(0, FanMath.rimIndex(20f, letters));
            assertEquals(letters - 1, FanMath.rimIndex(300f, letters));
            assertTrue(FanMath.rimDeg(letters - 1, letters) <= 197.01f);
        }
    }

    @Test
    public void favouritesUseEachRankOnce() {
        boolean[] seen = new boolean[FanMath.FAVS];
        for (int i = 0; i < FanMath.FAVS; i++) {
            assertFalse(seen[FanMath.favRank(i)]);
            seen[FanMath.favRank(i)] = true;
        }
        assertEquals(0, FanMath.favRank(2));
    }

    @Test
    public void bandsDoNotOverlap() {
        assertTrue(FanMath.inWheelBand(330f));
        assertFalse(FanMath.inWheelBand(392f));
        assertFalse(FanMath.inWheelBand(240f));
        assertTrue(FanMath.inRimBand(392f, 150f));
        assertFalse(FanMath.inRimBand(330f, 150f));
        assertFalse(FanMath.inRimBand(392f, 60f));
        // Everything on the three arcs is inside the thumb's reach.
        assertTrue(FanMath.R_RIM + 18f < Metrics.REACH);
        assertTrue(FanMath.R_WHEEL + FanMath.WHEEL_SIZE / 2f < 364f);
    }
}
