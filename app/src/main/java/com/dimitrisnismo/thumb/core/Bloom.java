package com.dimitrisnismo.thumb.core;

/**
 * The opening of the menu: things near the thumb appear first and the rest follow outwards,
 * so it reads as growing out of the hand. Pure math, no Android.
 */
public final class Bloom {
    /** The latest any item starts, as a share of the whole opening. */
    public static final float MAX_DELAY = 0.45f;

    private Bloom() {}

    /** Fast at first, settling at the end. */
    public static float ease(float x) {
        float c = Math.max(0f, Math.min(1f, x));
        float inv = 1f - c;
        return 1f - inv * inv * inv;
    }

    /**
     * How far along the opening has to be for {@link #ease} to give this much: what a finger that
     * is dragging the menu open asks for, so that the menu's edge stays under it.
     */
    public static float unease(float eased) {
        float c = Math.max(0f, Math.min(1f, eased));
        return 1f - (float) Math.cbrt(1f - c);
    }

    /** When an item at this distance from the hinge starts, given the nearest and farthest items. */
    public static float delay(float dist, float nearest, float farthest) {
        if (farthest - nearest < 1f) return 0f;
        float share = (dist - nearest) / (farthest - nearest);
        return MAX_DELAY * Math.max(0f, Math.min(1f, share));
    }

    /** How far along (0..1) an item is when the whole opening is at {@code t} (0..1). */
    public static float item(float t, float delay) {
        if (t >= 1f) return 1f;
        if (t <= 0f) return 0f;
        float d = Math.max(0f, Math.min(MAX_DELAY, delay));
        return ease((t - d) / (1f - MAX_DELAY));
    }
}
