package com.dimitrisnismo.thumb.core;

/**
 * Fan layout: three arcs around the thumb's hinge, in artboard units. Two arcs of favourites
 * (six on the easy one, four more inside it), then a wheel holding every app from A to Z with its
 * letters on the rim. The wheel and its letters only show while the menu is open; at rest its arc
 * can hold eight more of the home screen's apps, which give it back when the menu opens.
 * Angles are in degrees, 90 straight up from the hinge and 180 straight across the screen.
 * Pure math, no Android.
 */
public final class FanMath {
    public static final float R_INNER = 150f;
    public static final float R_FAVS = 240f;
    public static final float R_WHEEL = 330f;
    public static final float R_RIM = 392f;

    public static final float INNER_SIZE = 48f;
    public static final float FAV_SIZE = 58f;
    public static final float WHEEL_SIZE = 52f;

    /** The part of the wheel that is in view; apps fade in and out at its two ends. */
    public static final float WHEEL_FROM = 92f;
    public static final float WHEEL_TO = 197f;

    /** Degrees between neighbours on the wheel. */
    public static final float STEP = 12.6f;
    public static final int INNER = 4;
    public static final int FAVS = 6;
    /** Places on the two arcs of favourites: they stay where they are when the menu opens. */
    public static final int NEAR = FAVS + INNER;
    /** Places on the wheel's arc while the menu is closed. */
    public static final int OUTER = 8;
    public static final float OUTER_SIZE = 46f;
    /** Places on the home screen when all three arcs hold apps. */
    public static final int HOME = NEAR + OUTER;

    /** Which rank sits at each favourite position: the most used go in the middle of the arc. */
    private static final int[] FAV_RANK = {3, 1, 0, 2, 4, 5};
    /** The same for the inner arc, counted after the six favourites. */
    private static final int[] INNER_RANK = {2, 0, 1, 3};
    /** And for the outer arc, counted after the ten favourites: the middle of the arc first. */
    private static final int[] OUTER_RANK = {6, 4, 2, 0, 1, 3, 5, 7};

    private FanMath() {}

    public static float px(float r, float deg) {
        return Metrics.ART_HX + r * (float) Math.cos(Math.toRadians(deg));
    }

    public static float py(float r, float deg) {
        return Metrics.ART_HY - r * (float) Math.sin(Math.toRadians(deg));
    }

    /** Angle of a point seen from the hinge, 0 to 360. */
    public static float angle(float ax, float ay) {
        float a = (float) Math.toDegrees(Math.atan2(Metrics.ART_HY - ay, ax - Metrics.ART_HX));
        return a < 0f ? a + 360f : a;
    }

    public static float dist(float ax, float ay) {
        return (float) Math.hypot(ax - Metrics.ART_HX, ay - Metrics.ART_HY);
    }

    public static float innerDeg(int i) {
        return 118f + 28f * i;
    }

    /** Where the app with this rank sits on the two arcs: {x, y, tile size}. Rank 0 is the easiest place. */
    public static float[] home(int rank) {
        if (rank < FAVS) {
            for (int i = 0; i < FAVS; i++) {
                if (FAV_RANK[i] == rank) {
                    return new float[] {px(R_FAVS, favDeg(i)), py(R_FAVS, favDeg(i)), FAV_SIZE};
                }
            }
        }
        for (int i = 0; i < INNER; i++) {
            if (FAVS + INNER_RANK[i] == rank) {
                return new float[] {px(R_INNER, innerDeg(i)), py(R_INNER, innerDeg(i)), INNER_SIZE};
            }
        }
        for (int i = 0; i < OUTER; i++) {
            if (NEAR + OUTER_RANK[i] == rank) {
                return new float[] {px(R_WHEEL, outerDeg(i)), py(R_WHEEL, outerDeg(i)), OUTER_SIZE};
            }
        }
        throw new IllegalArgumentException("no place for rank " + rank);
    }

    /** Where the outer arc's places are: the wheel's own stops, so the wheel takes over from them in place. */
    public static float outerDeg(int i) {
        return 104f + STEP * i;
    }

    public static float favDeg(int i) {
        return 108f + 17.5f * i;
    }

    /** Rank of the app shown at favourite position i. */
    public static int favRank(int i) {
        return FAV_RANK[i];
    }

    public static float wheelDeg(int index, float rot) {
        return 104f + STEP * index + rot;
    }

    /** 0 when the wheel position is out of sight, fading in and out at the two ends. */
    public static float wheelAlpha(float deg) {
        if (deg < WHEEL_FROM || deg > WHEEL_TO) return 0f;
        if (deg < 101f) return (deg - WHEEL_FROM) / (101f - WHEEL_FROM);
        if (deg > 193f) return (WHEEL_TO - deg) / (WHEEL_TO - 193f);
        return 1f;
    }

    /** The wheel turns between this (last app in view) and 0 (first app in view). */
    public static float rotMin(int n) {
        return -Math.max(0f, (n - 1) * STEP - 88.2f);
    }

    public static float clampRot(float rot, int n) {
        return Math.max(rotMin(n), Math.min(0f, rot));
    }

    /** Rotation that brings the app at {@code index} to the middle of the visible arc. */
    public static float rotFor(int index, int n) {
        return clampRot(36f - STEP * index, n);
    }

    public static float rimStep(int letters) {
        return letters <= 1 ? 0f : Math.min(8.6f, 94f / (letters - 1));
    }

    public static float rimDeg(int i, int letters) {
        return 103f + rimStep(letters) * i;
    }

    /** Letter nearest to an angle on the rim. */
    public static int rimIndex(float deg, int letters) {
        if (letters <= 1) return 0;
        int i = Math.round((deg - 103f) / rimStep(letters));
        return Math.max(0, Math.min(letters - 1, i));
    }

    /** Dragging here spins the wheel. */
    public static boolean inWheelBand(float d) {
        return d >= 286f && d < 364f;
    }

    /** Touching here picks a letter. */
    public static boolean inRimBand(float d, float deg) {
        return d >= 364f && d <= 428f && deg >= 96f && deg <= 204f;
    }
}
