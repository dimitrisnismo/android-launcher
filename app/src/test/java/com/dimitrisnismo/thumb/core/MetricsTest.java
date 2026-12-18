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
        {360, 800, 28, 16},
        {384, 824, 32, 20},
        {393, 873, 36, 20},
        {448, 998, 50, 24},
        {411, 891, 30, 0},
        {320, 640, 24, 48}
    };

    @Test
    public void reproducesTheArtboard() {
        Metrics m = new Metrics(412, 915, 44, 0, false);
        assertEquals(1f, m.scale, 0.001f);
        assertEquals(3, m.rows);
        assertEquals(62f, m.cellH, 0.001f);
        assertEquals(87f, m.cellW, 0.001f);
        assertEquals(56f, m.dockTop, 0.001f);
        assertEquals(258f, m.gridBottom, 0.001f);
        assertEquals(266f, m.hintTop, 0.001f);
        assertEquals(290f, m.handleTop, 0.001f);
        assertEquals(308f, m.handleLeft(), 0.001f);
        assertEquals(392f, m.handleRight(), 0.001f);
        assertEquals(20f, m.addLeft(), 0.001f);
        assertEquals(380f, m.shift, 0.001f);
        assertEquals(869f, m.barTop, 0.001f);
        assertEquals(38f, m.barH, 0.001f);
        assertEquals(249f, m.x(249), 0.001f);
        assertEquals(600f, m.y(600), 0.001f);
        assertEquals(210f, m.cellX(2), 0.001f);
        assertEquals(196f, m.cellY(2), 0.001f);
        assertEquals(182f, m.spanW(2), 0.001f);
        assertEquals(132f, m.spanH(2), 0.001f);
    }

    @Test
    public void everyScreenKeepsItsParts() {
        for (float[] s : SCREENS) {
            String name = (int) s[0] + "x" + (int) s[1];
            Metrics m = new Metrics(s[0], s[1], s[2], s[3], false);
            assertTrue(name + " scale " + m.scale, m.scale >= 0.6f && m.scale <= 1f);
            assertTrue(name + " rows", m.rows >= 1 && m.rows <= 3);
            assertEquals(name + " grid width", s[0] - 20f, m.cellX(3) + m.cellW, 0.01f);
            if (m.scale > 0.6f) {
                // The reach line starts where the dock ends: nothing in the app zone runs into widgets.
                assertTrue(name + " reach clears dock", m.y(Metrics.ART_HY - Metrics.REACH) >= m.gridBottom + 24f);
                assertTrue(name + " left edge on screen " + m.x(16), m.x(16) >= -0.5f);
            }
            assertTrue(name + " bar above nav bar", m.barTop + m.barH <= m.bottom - 7.9f);
            assertTrue(name + " column clears bar", m.y(855) <= m.barTop - 4f);
            assertTrue(name + " cloud clears bar", m.y(816) <= m.barTop);
            assertTrue(name + " shift", m.shift >= 0f);
            assertTrue(name + " pulled dock in reach", m.handleBottom + m.shift <= m.bottom - 214.9f);
            assertTrue(name + " handle under dock", m.handleTop > m.gridBottom);
            assertEquals(name + " x round trip", 137f, m.ax(m.x(137f)), 0.01f);
            assertEquals(name + " y round trip", 512f, m.ay(m.y(512f)), 0.01f);

            Metrics l = new Metrics(s[0], s[1], s[2], s[3], true);
            assertEquals(name + " mirror", s[0] - m.x(200f), l.x(200f), 0.01f);
            assertEquals(name + " mirror round trip", 137f, l.ax(l.x(137f)), 0.01f);
            assertEquals(name + " mirror hinge", -20f, l.hingeX(), 0.01f);
            assertEquals(name + " mirror handle", 20f, l.handleLeft(), 0.01f);
            assertEquals(name + " same scale", m.scale, l.scale, 0.0001f);
        }
    }

    @Test
    public void picksTheDockThatFits() {
        Metrics pixel = new Metrics(412, 915, 45, 24, false);
        assertEquals(3, pixel.rows);
        assertEquals(62f, pixel.cellH, 0.001f);
        assertTrue(pixel.scale > 0.9f);

        Metrics small = new Metrics(360, 780, 30, 20, false);
        assertEquals(2, small.rows);
        assertTrue("small scale " + small.scale, small.scale > 0.8f);

        Metrics ultra = new Metrics(384, 824, 32, 20, false);
        assertEquals(3, ultra.rows);
        assertEquals(50f, ultra.cellH, 0.001f);

        Metrics big = new Metrics(448, 998, 50, 24, false);
        assertEquals(1f, big.scale, 0.001f);
        assertEquals(3, big.rows);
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
        assertEquals(1, m.rowAt(130f, 1));
        assertEquals(2, m.rowAt(900f, 1));
        assertEquals(1, m.rowAt(900f, 2));
        assertEquals(0, m.rowAt(900f, 3));
    }

    @Test
    public void theCloudsClusterKeepsItsSizeAndStaysOnTheScreen() {
        for (float[] s : SCREENS) {
            for (boolean left : new boolean[] {false, true}) {
                Metrics m = new Metrics(s[0], s[1], s[2], s[3], left);
                String tag = (int) s[0] + "x" + (int) s[1] + (left ? " left" : " right");
                // Real size on every phone that is at least 360 wide.
                if (s[0] >= 360f) assertEquals(tag, 1f, m.cloudScale, 0.021f);
                assertTrue(tag, m.cloudScale >= 0.7f && m.cloudScale <= 1f);
                float half = CloudSlots.ICON * m.cloudScale / 2f;
                float name = CloudSlots.LABEL_W * m.cloudScale / 2f;
                for (int i = 0; i < CloudSlots.HOME; i++) {
                    float x = m.cx(CloudSlots.x(i));
                    float y = m.cy(CloudSlots.y(i));
                    assertTrue(tag + " place " + i + " sideways", x - name >= 4f && x + name <= m.w - 4f);
                    assertTrue(tag + " place " + i + " under the dock", y - half >= m.clipTop);
                    float low = y + half + (CloudSlots.LABEL_GAP + CloudSlots.LABEL_H) * m.cloudScale;
                    assertTrue(tag + " place " + i + " above the bar", low <= m.barTop - 8f);
                    // There and back again.
                    assertEquals(CloudSlots.x(i), m.cax(x), 0.01f);
                    assertEquals(CloudSlots.y(i), m.cay(y), 0.01f);
                }
                // The other hand is the mirror image.
                Metrics o = new Metrics(s[0], s[1], s[2], s[3], !left);
                assertEquals(tag, m.w - m.cx(CloudSlots.x(0)), o.cx(CloudSlots.x(0)), 0.01f);
            }
        }
    }
}
