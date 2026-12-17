package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CloudSlotsTest {
    private static CloudSlots.Zone zone() {
        return new CloudSlots.Zone(0, 286, 412, 836, new float[] {322, 290, 392, 320});
    }

    private static void assertNoOverlap(float[][] slots) {
        for (int i = 0; i < slots.length; i++) {
            assertNotNull("slot " + i, slots[i]);
            for (int j = i + 1; j < slots.length; j++) {
                float d = (float) Math.hypot(slots[i][0] - slots[j][0], slots[i][1] - slots[j][1]);
                float min = (slots[i][2] + slots[j][2]) / 2f;
                assertTrue("slots " + i + " and " + j + " overlap: " + d + " < " + min, d >= min + 2.9f);
            }
        }
    }

    @Test
    public void firstPlacesAreTheDesign() {
        float[][] s = CloudSlots.build(23, zone());
        assertEquals(23, s.length);
        assertEquals(23, CloudSlots.baseCount());
        assertEquals(249f, s[0][0], 0.001f);
        assertEquals(600f, s[0][1], 0.001f);
        assertEquals(96f, s[0][2], 0.001f);
        // The eighth place, the last one the home screen shows, is the one right beside the thumb.
        assertEquals(8, CloudSlots.HOME);
        assertEquals(336f, s[7][0], 0.001f);
        assertEquals(594f, s[7][1], 0.001f);
        assertEquals(60f, s[7][2], 0.001f);
        assertEquals(36f, s[22][0], 0.001f);
        assertEquals(40f, s[22][2], 0.001f);
        assertEquals(5, CloudSlots.build(5, zone()).length);
        assertEquals(0, CloudSlots.build(0, zone()).length);
        assertNoOverlap(s);
    }

    @Test
    public void biggerBubblesForMoreUsedApps() {
        float[][] s = CloudSlots.build(80, zone());
        for (int i = 1; i < s.length; i++) {
            assertTrue("rank " + i, s[i][2] <= s[i - 1][2]);
        }
    }

    @Test
    public void extraAppsNeverOverlap() {
        assertNoOverlap(CloudSlots.build(60, zone()));
        assertNoOverlap(CloudSlots.build(150, zone()));
        assertNoOverlap(CloudSlots.build(320, zone()));
    }

    @Test
    public void extraAppsKeepClearOfTheHandle() {
        float[][] s = CloudSlots.build(150, zone());
        for (int i = 23; i < s.length; i++) {
            boolean inX = s[i][0] + 20 > 322 && s[i][0] - 20 < 392;
            boolean inY = s[i][1] + 20 > 290 && s[i][1] - 20 < 320;
            assertTrue("slot " + i + " under the handle", !(inX && inY));
        }
    }

    @Test
    public void freeRoomOnScreenFillsFirst() {
        float[][] s = CloudSlots.build(150, zone());
        int visible = 0;
        boolean hiddenSeen = false;
        for (int i = 23; i < s.length; i++) {
            boolean v = s[i][0] - 20 >= 4 && s[i][1] - 20 >= 290 && s[i][0] + 20 <= 408 && s[i][1] + 20 <= 836;
            if (v) {
                assertTrue("a visible place was left for later than a hidden one (slot " + i + ")", !hiddenSeen);
                visible++;
            } else {
                hiddenSeen = true;
            }
        }
        assertTrue("visible extras: " + visible, visible >= 4);
    }

    @Test
    public void nothingRightNextToTheThumbsBase() {
        float[][] s = CloudSlots.build(200, zone());
        for (int i = 0; i < s.length; i++) {
            assertTrue("slot " + i + " is too close to the hinge",
                    Math.hypot(s[i][0] - Metrics.ART_HX, s[i][1] - Metrics.ART_HY) >= 109.9);
        }
    }

    @Test
    public void sameAnswerEveryTime() {
        float[][] a = CloudSlots.build(90, zone());
        float[][] b = CloudSlots.build(90, zone());
        float[][] longer = CloudSlots.build(120, zone());
        for (int i = 0; i < a.length; i++) {
            assertEquals(a[i][0], b[i][0], 0f);
            assertEquals(a[i][1], b[i][1], 0f);
            // Installing more apps never moves the ones already placed.
            assertEquals(a[i][0], longer[i][0], 0f);
            assertEquals(a[i][1], longer[i][1], 0f);
        }
    }

    @Test
    public void everyBubbleCanBeDraggedIntoReach() {
        float[][] s = CloudSlots.build(150, zone());
        float[] lim = CloudSlots.panLimits(s);
        assertTrue(lim[0] <= -40f && lim[2] <= -10f);
        for (float[] b : s) {
            assertTrue(CloudSlots.COMFORT_X - b[0] <= lim[1] + 0.001f);
            assertTrue(CloudSlots.COMFORT_Y - b[1] <= lim[3] + 0.001f);
        }
        float[] base = CloudSlots.panLimits(CloudSlots.build(23, zone()));
        assertEquals(214f, base[1], 0.001f);
        assertEquals(285f, base[3], 0.001f);
    }

    @Test
    public void worksMirroredAndOnSmallScreens() {
        Metrics m = new Metrics(360, 780, 30, 20, true);
        CloudSlots.Zone z = new CloudSlots.Zone(m.ax(0), m.ay(m.clipTop), m.ax(m.w), m.ay(m.barTop - 10),
                new float[] {Math.min(m.ax(m.handleLeft()), m.ax(m.handleRight())), m.ay(m.handleTop),
                        Math.max(m.ax(m.handleLeft()), m.ax(m.handleRight())), m.ay(m.handleBottom)});
        assertTrue(z.left < z.right);
        assertNoOverlap(CloudSlots.build(120, z));
    }
}
