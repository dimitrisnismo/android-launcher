package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CloudSlotsTest {
    @Test
    public void theFirstPlacesAreWhereTheyAlwaysWere() {
        assertEquals(11, CloudSlots.HOME);
        assertEquals(249f, CloudSlots.x(0), 0.001f);
        assertEquals(600f, CloudSlots.y(0), 0.001f);
        assertEquals(306f, CloudSlots.x(1), 0.001f);
        assertEquals(513f, CloudSlots.y(1), 0.001f);
        assertEquals(192f, CloudSlots.x(2), 0.001f);
        assertEquals(687f, CloudSlots.y(2), 0.001f);
    }

    @Test
    public void theThreeEasiestPlacesLieOnOneArcOfTheThumb() {
        float first = FanMath.dist(CloudSlots.x(0), CloudSlots.y(0));
        for (int i = 1; i < 3; i++) {
            assertEquals("place " + i, first, FanMath.dist(CloudSlots.x(i), CloudSlots.y(i)), 30f);
        }
    }

    @Test
    public void iconsAndNamesNeverRunIntoEachOther() {
        float half = CloudSlots.ICON / 2f;
        for (int i = 0; i < CloudSlots.HOME; i++) {
            for (int j = i + 1; j < CloudSlots.HOME; j++) {
                float dx = Math.abs(CloudSlots.x(i) - CloudSlots.x(j));
                float dy = Math.abs(CloudSlots.y(i) - CloudSlots.y(j));
                if (dy < 1f) {
                    // Same row: a whole name's width apart, so two long names do not touch.
                    assertTrue("places " + i + " and " + j + " share a row too closely", dx >= CloudSlots.LABEL_W + 4f);
                } else {
                    // Another row: the upper one's name ends before the lower one's icon begins.
                    assertTrue("rows of " + i + " and " + j,
                            dy >= half + CloudSlots.LABEL_GAP + CloudSlots.LABEL_H + half + 4f);
                }
            }
        }
    }

    @Test
    public void everyPlaceIsWithinTheThumbsReachAndClearOfItsBase() {
        for (int i = 0; i < CloudSlots.HOME; i++) {
            float d = FanMath.dist(CloudSlots.x(i), CloudSlots.y(i));
            assertTrue("place " + i + " is out of reach: " + d, d + CloudSlots.ICON / 2f <= Metrics.REACH);
            assertTrue("place " + i + " is under the thumb's base: " + d, d >= 110f);
        }
    }

    @Test
    public void aFingerFindsThePlaceByItsIconOrItsName() {
        for (int i = 0; i < CloudSlots.HOME; i++) {
            float x = CloudSlots.x(i);
            float y = CloudSlots.y(i);
            assertEquals(i, CloudSlots.at(x, y, CloudSlots.HOME));
            assertEquals(i, CloudSlots.at(x - 25f, y - 25f, CloudSlots.HOME));
            assertEquals("on the name", i, CloudSlots.at(x + 20f, y + 44f, CloudSlots.HOME));
        }
        assertEquals(-1, CloudSlots.at(30f, 420f, CloudSlots.HOME));
        assertEquals("between two rows, well to the side", -1, CloudSlots.at(30f, 560f, CloudSlots.HOME));
        // A place that holds nothing is not there to be pressed.
        assertEquals(-1, CloudSlots.at(CloudSlots.x(10), CloudSlots.y(10), 10));
        assertEquals(-1, CloudSlots.at(CloudSlots.x(0), CloudSlots.y(0), 0));
    }

    @Test
    public void everyPointBelongsToOnePlaceAtMost() {
        for (float y = 440f; y < 860f; y += 3f) {
            for (float x = 20f; x < 412f; x += 3f) {
                int hit = CloudSlots.at(x, y, CloudSlots.HOME);
                if (hit < 0) continue;
                float mine = (float) Math.hypot(x - CloudSlots.x(hit), y - CloudSlots.y(hit));
                for (int i = 0; i < CloudSlots.HOME; i++) {
                    if (i == hit) continue;
                    float dx = Math.abs(x - CloudSlots.x(i));
                    float dy = y - CloudSlots.y(i);
                    boolean inside = dx <= CloudSlots.ICON / 2f && Math.abs(dy) <= CloudSlots.ICON / 2f;
                    assertTrue("(" + x + "," + y + ") is on icon " + i + " but counts for " + hit, !inside
                            || mine <= Math.hypot(dx, dy));
                }
            }
        }
    }

    @Test
    public void somethingCarriedLandsOnTheNearestPlace() {
        for (int i = 0; i < CloudSlots.HOME; i++) {
            assertEquals(i, CloudSlots.nearest(CloudSlots.x(i) + 10f, CloudSlots.y(i) + 12f, CloudSlots.HOME));
        }
        assertEquals("far from every place", -1, CloudSlots.nearest(40f, 400f, CloudSlots.HOME));
        assertEquals("only places that hold something", -1,
                CloudSlots.nearest(CloudSlots.x(10), CloudSlots.y(10), 8));
        // Half way between two neighbours of a row it is one of the two, never nothing.
        int between = CloudSlots.nearest((CloudSlots.x(0) + CloudSlots.x(4)) / 2f, CloudSlots.y(0), CloudSlots.HOME);
        assertTrue(between == 0 || between == 4);
    }

    @Test
    public void theClusterKeepsToItsPartOfTheScreen() {
        assertEquals(483f, CloudSlots.highest(), 0.001f);
        assertEquals(825f, CloudSlots.lowest(), 0.001f);
        assertEquals(51f, CloudSlots.leftmost(), 0.001f);
        // On the artboard the bar begins at 869: the lowest name ends well above it.
        assertTrue(CloudSlots.lowest() < 869f - 20f);
    }
}
