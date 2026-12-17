package com.dimitrisnismo.thumb.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Orders apps by how much they are used. The order only changes once a day, so a bubble that
 * was under the thumb this morning is still there this evening. Pure logic, no Android.
 */
public final class Ranker {
    private Ranker() {}

    /**
     * A fresh order: highest score first. Equal scores keep the order they had in
     * {@code previous} (when given), then the order of {@code keys}.
     */
    public static List<String> sort(List<String> keys, final Map<String, Float> score, List<String> previous) {
        final Map<String, Integer> tie = new HashMap<>();
        int n = 0;
        if (previous != null) {
            for (String k : previous) {
                if (!tie.containsKey(k)) tie.put(k, n++);
            }
        }
        for (String k : keys) {
            if (!tie.containsKey(k)) tie.put(k, n++);
        }
        List<String> out = new ArrayList<>(new java.util.LinkedHashSet<>(keys));
        Collections.sort(out, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int c = Float.compare(value(score, b), value(score, a));
                return c != 0 ? c : tie.get(a) - tie.get(b);
            }
        });
        return out;
    }

    /**
     * The same order as before: apps that are gone drop out, new ones join at the end
     * (highest score first among themselves).
     */
    public static List<String> merge(List<String> keys, Map<String, Float> score, List<String> previous) {
        Set<String> present = new HashSet<>(keys);
        Set<String> seen = new HashSet<>();
        List<String> out = new ArrayList<>(keys.size());
        if (previous != null) {
            for (String k : previous) {
                if (present.contains(k) && seen.add(k)) out.add(k);
            }
        }
        List<String> fresh = new ArrayList<>();
        for (String k : keys) {
            if (!seen.contains(k) && !fresh.contains(k)) fresh.add(k);
        }
        out.addAll(sort(fresh, score, null));
        return out;
    }

    private static float value(Map<String, Float> score, String key) {
        Float v = score.get(key);
        return v == null ? 0f : v;
    }
}
