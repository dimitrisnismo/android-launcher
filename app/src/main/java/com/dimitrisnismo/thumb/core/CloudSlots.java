package com.dimitrisnismo.thumb.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Cloud layout: where each app's bubble sits, in artboard units. The most used apps get the
 * biggest bubbles in the easiest places; size and distance from the thumb both follow rank.
 * The first 22 places are hand-tuned; further apps become small bubbles packed around them,
 * first into free room on the screen, then off its far edges, where a drag brings them in.
 * Pure logic, no Android.
 */
public final class CloudSlots {
    public static final float COMFORT_X = 250f;
    public static final float COMFORT_Y = 600f;

    /** x, y, diameter, most used first. */
    private static final float[][] BASE = {
        {249, 600, 96}, {306, 513, 96}, {192, 687, 96},
        {288, 687, 76}, {153, 600, 76}, {210, 513, 76}, {99, 669, 76},
        {249, 753, 60}, {249, 447, 60}, {366, 450, 60}, {144, 759, 60},
        {309, 411, 60}, {132, 525, 60},
        {198, 792, 48}, {84, 738, 48}, {186, 447, 48}, {81, 600, 48},
        {201, 315, 40}, {159, 342, 40}, {114, 378, 40}, {69, 426, 40}, {36, 471, 40}
    };

    /** The search bubble: always there, next to the biggest ones. */
    private static final float[] SEARCH = {336, 594, 60};

    public static final float EXTRA_D = 40f;
    private static final float GAP = 6f;
    private static final float STEP = 6f;
    private static final float HIDDEN_PENALTY = 2000f;
    /** Right next to its own base the thumb cannot press comfortably; nothing goes there. */
    private static final float TOO_CLOSE = 110f;

    private CloudSlots() {}

    public static int baseCount() {
        return BASE.length;
    }

    public static float[] search() {
        return SEARCH.clone();
    }

    /** What the packer needs to know about the screen, in artboard units. */
    public static final class Zone {
        public final float left;
        public final float top;
        public final float right;
        public final float bottom;
        /** A rectangle to keep clear (the Widgets handle): left, top, right, bottom. Null for none. */
        public final float[] avoid;

        public Zone(float left, float top, float right, float bottom, float[] avoid) {
            this.left = Math.min(left, right);
            this.right = Math.max(left, right);
            this.top = top;
            this.bottom = bottom;
            this.avoid = avoid;
        }
    }

    /** Places for {@code n} apps: {@code [i] = {x, y, diameter}} for the app with rank i. */
    public static float[][] build(int n, Zone zone) {
        float[][] out = new float[Math.max(0, n)][];
        int fixed = Math.min(out.length, BASE.length);
        for (int i = 0; i < fixed; i++) {
            out[i] = BASE[i].clone();
        }
        if (out.length <= BASE.length) return out;

        List<float[]> placed = new ArrayList<>();
        for (float[] b : BASE) placed.add(b);
        placed.add(SEARCH);

        final float r = EXTRA_D / 2f;
        List<float[]> cands = new ArrayList<>();
        float x0 = zone.left - 504f;
        float y0 = zone.top - 402f;
        for (float y = y0; y <= zone.bottom - r; y += STEP) {
            for (float x = x0; x <= zone.right - r - 4f; x += STEP) {
                if (Math.hypot(x - Metrics.ART_HX, y - Metrics.ART_HY) < TOO_CLOSE) continue;
                boolean visible = x - r >= zone.left + 4f && y - r >= zone.top + 4f;
                float cost = (float) Math.hypot(x - COMFORT_X, y - COMFORT_Y) + (visible ? 0f : HIDDEN_PENALTY);
                cands.add(new float[] {x, y, cost});
            }
        }
        Collections.sort(cands, new Comparator<float[]>() {
            @Override
            public int compare(float[] a, float[] b) {
                int c = Float.compare(a[2], b[2]);
                if (c != 0) return c;
                c = Float.compare(a[1], b[1]);
                return c != 0 ? c : Float.compare(a[0], b[0]);
            }
        });

        int next = BASE.length;
        for (float[] c : cands) {
            if (next >= out.length) break;
            if (zone.avoid != null && c[0] + r > zone.avoid[0] - GAP && c[0] - r < zone.avoid[2] + GAP
                    && c[1] + r > zone.avoid[1] - GAP && c[1] - r < zone.avoid[3] + GAP) {
                continue;
            }
            boolean clear = true;
            for (int k = placed.size() - 1; k >= 0; k--) {
                float[] p = placed.get(k);
                float min = (p[2] + EXTRA_D) / 2f + GAP;
                float dx = p[0] - c[0];
                float dy = p[1] - c[1];
                if (dx * dx + dy * dy < min * min) {
                    clear = false;
                    break;
                }
            }
            if (!clear) continue;
            float[] slot = {c[0], c[1], EXTRA_D};
            placed.add(slot);
            out[next++] = slot;
        }
        // Out of room (hundreds of apps): stack what is left further out to the far side.
        for (int k = 0; next < out.length; next++, k++) {
            out[next] = new float[] {x0 - 46f * (1 + k / 12), y0 + 46f * (k % 12), EXTRA_D};
        }
        return out;
    }

    /**
     * How far the cloud may be dragged: {@code {minX, maxX, minY, maxY}}. Enough to bring the
     * farthest bubble to the comfortable spot, and a little the other way.
     */
    public static float[] panLimits(float[][] slots) {
        float maxX = 130f;
        float maxY = 250f;
        for (float[] s : slots) {
            if (s == null) continue;
            maxX = Math.max(maxX, COMFORT_X - s[0]);
            maxY = Math.max(maxY, COMFORT_Y - s[1]);
        }
        return new float[] {-40f, maxX, -10f, maxY};
    }
}
