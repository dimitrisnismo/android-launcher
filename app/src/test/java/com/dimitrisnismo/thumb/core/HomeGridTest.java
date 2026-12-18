package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class HomeGridTest {
    @Test
    public void placesStandOnTheFloorAndGrowUpwardsFromTheThumb() {
        HomeGrid g = new HomeGrid(412f, 820f, 4, 4, false);
        assertEquals(16, g.places());
        assertEquals(820f, g.floor(), 0.01f);
        // Place 0 is in the lowest row, on the thumb's side.
        assertTrue(g.x(0) > g.x(1) && g.x(1) > g.x(2) && g.x(2) > g.x(3));
        assertEquals(g.y(0), g.y(3), 0.01f);
        assertTrue(g.y(4) < g.y(0));
        assertEquals(g.y(0) - g.pitchY, g.y(4), 0.01f);
        HomeGrid l = new HomeGrid(412f, 820f, 4, 4, true);
        assertEquals(412f - g.x(0), l.x(0), 0.01f);
    }

    @Test
    public void aFingerFindsThePlaceItIsOn() {
        for (boolean left : new boolean[] {false, true}) {
            HomeGrid g = new HomeGrid(360f, 700f, 4, 4, left);
            for (int p = 0; p < g.places(); p++) {
                assertEquals(p, g.at(g.x(p), g.y(p), 16));
                assertEquals("name of " + p, p, g.at(g.x(p), g.y(p) + g.icon / 2f + 12f, 16));
                assertEquals(p, g.nearest(g.x(p) + 10f, g.y(p) - 10f, 16));
            }
            // An empty place is nothing to tap, and nothing to land on.
            assertEquals(-1, g.at(g.x(10), g.y(10), 10));
            assertEquals(-1, g.nearest(g.x(10), g.y(10), 10));
            // Above the grid there is no place.
            assertEquals(-1, g.at(g.x(0), g.top() - 20f, 16));
        }
    }

    @Test
    public void theClustersPlacesKeepTheirRows() {
        List<String> old = new ArrayList<>();
        for (int i = 0; i < 11; i++) old.add("a" + i);
        List<String> grid = HomeGrid.fromCluster(old);
        // The easiest place of the cluster is in the third row from the bottom, next to the thumb's column.
        assertEquals("a0", grid.get(9));
        // Its bottom row of three is the grid's bottom row.
        assertEquals("a10", grid.get(0));
        assertEquals("a8", grid.get(1));
        assertEquals("a9", grid.get(2));
        assertEquals("", grid.get(3));
        // Nothing is lost and nothing doubled.
        List<String> seen = new ArrayList<>();
        for (String id : grid) if (!id.isEmpty()) seen.add(id);
        assertEquals(11, seen.size());
        assertTrue(seen.containsAll(old));
        // Eight places, as it was before that: the first eight keep theirs.
        List<String> eight = HomeGrid.fromCluster(old.subList(0, 8));
        assertEquals("a0", eight.get(9));
        assertEquals("a7", eight.get(8));
    }

    @Test
    public void anotherNumberOfColumnsKeepsRowsAndTheThumbsSide() {
        List<String> four = Arrays.asList("a", "b", "c", "d", "e", "f", "g", "h");
        List<String> five = HomeGrid.recols(four, 4, 5);
        assertEquals(Arrays.asList("a", "b", "c", "d", "", "e", "f", "g", "h", ""), five);
        List<String> back = HomeGrid.recols(five, 5, 4);
        assertEquals(four, back);
        // From five to four: what stood in the fifth column takes the first free place.
        List<String> narrow = HomeGrid.recols(Arrays.asList("a", "b", "c", "d", "e"), 5, 4);
        assertEquals(Arrays.asList("a", "b", "c", "d", "e"), narrow);
    }

    @Test
    public void iconsStayEasyToHit() {
        assertEquals(60f, HomeGrid.iconFor(412f, 4), 0.01f);
        assertTrue(HomeGrid.iconFor(360f, 5) >= HomeGrid.ICON_MIN);
        assertTrue(HomeGrid.iconFor(320f, 5) >= HomeGrid.ICON_MIN);
    }
}
