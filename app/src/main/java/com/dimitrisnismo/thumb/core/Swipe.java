package com.dimitrisnismo.thumb.core;

/** Tells a swipe from a wobble, and a double tap from two taps. Pure logic, no Android. */
public final class Swipe {
    public static final int NONE = 0;
    public static final int UP = 1;
    public static final int DOWN = 2;
    public static final int LEFT = 3;
    public static final int RIGHT = 4;

    /** How far a finger has to travel, in dp, before it counts as a swipe. */
    public static final float MIN = 56f;
    /** A pull down on the bar is shorter: the screen ends a finger's width below it. */
    public static final float MIN_PULL = 28f;
    /** Two taps count as one double tap when they are this close in time (ms) and place (dp). */
    public static final long DOUBLE_MS = 300L;
    public static final float DOUBLE_DP = 44f;

    private Swipe() {}

    /**
     * Direction of a stroke that has moved (dx, dy) dp from where it started. It has to be long
     * enough and clearly along one axis; a diagonal is nothing.
     */
    public static int of(float dx, float dy, float min) {
        float ax = Math.abs(dx);
        float ay = Math.abs(dy);
        if (Math.max(ax, ay) < min) return NONE;
        if (ay >= ax * 1.4f) return dy < 0f ? UP : DOWN;
        if (ax >= ay * 1.4f) return dx < 0f ? LEFT : RIGHT;
        return NONE;
    }

    /**
     * Whether a drag that has only just begun is heading sideways. Asked once, as the finger
     * leaves the spot it went down on, to choose between "this turns the page" and "this moves
     * what is under the finger".
     */
    public static boolean sideways(float dx, float dy) {
        return Math.abs(dx) > Math.abs(dy) * 1.5f;
    }

    public static boolean isDoubleTap(long firstUp, float x1, float y1, long secondUp, float x2, float y2) {
        long dt = secondUp - firstUp;
        return dt > 0L && dt <= DOUBLE_MS && Math.hypot(x2 - x1, y2 - y1) <= DOUBLE_DP;
    }
}
