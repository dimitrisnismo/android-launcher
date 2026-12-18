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
    /** How far a finger travels, in dp, before it is decided whether its stroke runs up and down or sideways. */
    public static final float LOCK = 14f;
    /** A stroke this fast (dp a second) is a flick: it counts though it was short. */
    public static final float FLICK = 500f;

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

    /**
     * Whether a stroke that has just set off runs sideways rather than up or down. A thumb's
     * stroke up or down leans, because the thumb turns about its joint; so a stroke is only
     * sideways when it is clearly flatter than it is steep.
     */
    public static boolean flat(float dx, float dy) {
        return Math.abs(dx) > Math.abs(dy) * 1.3f;
    }

    /**
     * Whether a stroke that names one action has gone far enough to mean it: the usual distance,
     * or less than half of it when the finger was flicked.
     *
     * @param dist how far along its direction the finger is from where it went down, dp
     * @param speed how fast it was going that way when it let go, dp a second; 0 while it is still down
     */
    public static boolean armed(float dist, float speed, float min) {
        return dist >= min || (dist >= min * 0.45f && speed >= FLICK);
    }

    /**
     * Whether something that was following the finger (the sheet of every app, the widgets)
     * carries on to the end when the finger lets go, or goes back. A flick decides by its
     * direction alone; a slow finger by how far it has brought the thing.
     *
     * @param dist how far the finger brought it, dp
     * @param way how far it has to go in all, dp
     * @param speed speed along the way when the finger let go, dp a second; negative when going back
     */
    public static boolean carriesOn(float dist, float way, float speed) {
        if (speed >= FLICK) return dist > 0f;
        if (speed <= -FLICK) return false;
        return dist >= Math.min(way * 0.3f, 110f);
    }

    public static boolean isDoubleTap(long firstUp, float x1, float y1, long secondUp, float x2, float y2) {
        long dt = secondUp - firstUp;
        return dt > 0L && dt <= DOUBLE_MS && Math.hypot(x2 - x1, y2 - y1) <= DOUBLE_DP;
    }
}
