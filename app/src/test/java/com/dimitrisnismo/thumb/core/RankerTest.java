package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class RankerTest {
    private static Map<String, Float> scores(Object... kv) {
        Map<String, Float> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], ((Number) kv[i + 1]).floatValue());
        }
        return m;
    }

    @Test
    public void mostUsedComesFirst() {
        List<String> out = Ranker.sort(Arrays.asList("a", "b", "c", "d"), scores("a", 1, "b", 9, "c", 4), null);
        assertEquals(Arrays.asList("b", "c", "a", "d"), out);
    }

    @Test
    public void tiesKeepTheirOldPlaces() {
        List<String> out = Ranker.sort(Arrays.asList("a", "b", "c", "d"), scores("d", 2),
                Arrays.asList("c", "b", "a"));
        assertEquals(Arrays.asList("d", "c", "b", "a"), out);
        assertEquals(Arrays.asList("a", "b"), Ranker.sort(Arrays.asList("a", "b", "a"), scores(), null));
    }

    @Test
    public void duringTheDayNothingMoves() {
        List<String> out = Ranker.merge(Arrays.asList("a", "b", "c", "new1", "new2"),
                scores("a", 50, "new2", 3, "new1", 1), Arrays.asList("c", "gone", "b", "a"));
        assertEquals(Arrays.asList("c", "b", "a", "new2", "new1"), out);
    }

    @Test
    public void firstRunHasNoHistory() {
        assertEquals(Arrays.asList("b", "a"), Ranker.merge(Arrays.asList("a", "b"), scores("b", 1), null));
        assertEquals(0, Ranker.merge(Arrays.<String>asList(), scores(), Arrays.asList("x")).size());
    }
}
