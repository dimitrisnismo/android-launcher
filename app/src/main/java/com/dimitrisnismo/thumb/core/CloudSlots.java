package com.dimitrisnismo.thumb.core;

/**
 * Cloud layout: the home screen's apps as one small cluster of icons around the thumb. Every
 * icon is the same size and has its name under it, as on any phone; what follows rank is how
 * easy a place is to reach. The first three places lie on the arc the thumb sweeps without
 * stretching or curling, the rest fill in around them, row by row, and the rows lean with the
 * thumb. Positions are in artboard units (see {@link Metrics}). Pure logic, no Android.
 */
public final class CloudSlots {
    /** Where the thumb rests: the middle of the cluster. */
    public static final float COMFORT_X = 250f;
    public static final float COMFORT_Y = 600f;

    /** An icon, and the name under it. */
    public static final float ICON = 60f;
    public static final float LABEL_GAP = 5f;
    public static final float LABEL_H = 16f;
    public static final float LABEL_W = 90f;

    /** From one icon to the next along a row, and from one row to the next. */
    public static final float PITCH_X = 96f;
    public static final float PITCH_Y = 87f;

    /** Centre of each place's icon, the easiest place first. */
    private static final float[][] AT = {
        {249, 600}, {306, 513}, {192, 687},
        {288, 687}, {153, 600}, {210, 513}, {96, 687}, {345, 600},
        {231, 774}, {135, 774}, {327, 774}
    };

    /** How many apps and folders the home screen holds. */
    public static final int HOME = AT.length;
    /** How many places the Cloud's home screen had before it had this many; they are the first ones still. */
    public static final int HOME_BEFORE = 8;

    /** A finger counts as on a place this far to the side of its icon's centre, above it and below it. */
    private static final float HIT_SIDE = 40f;
    private static final float HIT_ABOVE = 36f;
    private static final float HIT_BELOW = 50f;
    /** Something dragged lands on the place whose middle is within this distance. */
    private static final float DROP_REACH = 54f;

    private CloudSlots() {}

    public static float x(int place) {
        return AT[place][0];
    }

    public static float y(int place) {
        return AT[place][1];
    }

    /** The lowest point any place draws at: the bottom of the lowest name. */
    public static float lowest() {
        float low = 0f;
        for (float[] p : AT) low = Math.max(low, p[1]);
        return low + ICON / 2f + LABEL_GAP + LABEL_H;
    }

    /** The highest: the top of the top row's icons. */
    public static float highest() {
        float high = Float.MAX_VALUE;
        for (float[] p : AT) high = Math.min(high, p[1]);
        return high - ICON / 2f;
    }

    /** The farthest a name reaches away from the thumb's side. */
    public static float leftmost() {
        float left = Float.MAX_VALUE;
        for (float[] p : AT) left = Math.min(left, p[0]);
        return left - LABEL_W / 2f;
    }

    /**
     * The place under a point, counting its icon and the name beneath, or -1. Only the first
     * {@code count} places are looked at: the ones that hold something.
     */
    public static int at(float ax, float ay, int count) {
        int n = Math.min(count, AT.length);
        int best = -1;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float dx = ax - AT[i][0];
            float dy = ay - AT[i][1];
            if (Math.abs(dx) > HIT_SIDE || dy < -HIT_ABOVE || dy > HIT_BELOW) continue;
            float d = dx * dx + dy * dy;
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }

    /**
     * The place something carried by a finger would land on: the nearest of the first
     * {@code count}, or -1 when the finger is not near any of them.
     */
    public static int nearest(float ax, float ay, int count) {
        int n = Math.min(count, AT.length);
        int best = -1;
        float bestDist = DROP_REACH * DROP_REACH;
        for (int i = 0; i < n; i++) {
            float dx = ax - AT[i][0];
            // The middle of a place is a little under its icon's centre: the name belongs to it too.
            float dy = ay - (AT[i][1] + 8f);
            float d = dx * dx + dy * dy;
            if (d <= bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best;
    }
}
