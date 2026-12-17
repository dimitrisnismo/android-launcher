package com.dimitrisnismo.thumb.core;

/**
 * Column layout: one full-width row per app, stacked up from the bottom with the most used
 * lowest, and a strip of first letters on the thumb's side. Artboard units. Pure math, no Android.
 */
public final class ColumnMath {
    public static final float PITCH = 66f;
    public static final float ROW_H = 60f;
    public static final float ROW_LEFT = 20f;
    public static final float ROW_W = 352f;
    public static final float FIRST_TOP = 795f;
    public static final float WIN_TOP = 328f;
    public static final float WIN_BOTTOM = 861f;

    public static final float STRIP_LEFT = 374f;
    public static final float STRIP_CENTER = 392f;
    public static final float STRIP_BOTTOM = 864f;
    public static final float STRIP_SPAN = 524f;
    public static final float STRIP_PITCH = 38f;

    /** Rows on the home screen, before the menu is opened. */
    public static final int HOME = 6;

    /** Rows that fit in the window before the list has to scroll. */
    private static final int ROWS_IN_VIEW = 7;

    private ColumnMath() {}

    public static float rowTop(int k, float scroll) {
        return FIRST_TOP - PITCH * k + scroll;
    }

    public static float maxScroll(int n) {
        return Math.max(0f, PITCH * (n - ROWS_IN_VIEW));
    }

    public static float clampScroll(float scroll, int n) {
        return Math.max(0f, Math.min(maxScroll(n), scroll));
    }

    /** Rows fade out as they near the top of the window. */
    public static float rowAlpha(float top) {
        return Math.max(0f, Math.min(1f, (top - 300f) / 70f));
    }

    public static boolean rowVisible(float top) {
        return top >= 268f && top <= 870f;
    }

    /** Row under a point, or -1. */
    public static int rowAt(float ax, float ay, float scroll, int n) {
        if (ay < WIN_TOP || ay > WIN_BOTTOM || ax < ROW_LEFT || ax > ROW_LEFT + ROW_W) return -1;
        int k = (int) Math.floor((FIRST_TOP + ROW_H + scroll - ay) / PITCH);
        if (k < 0 || k >= n) return -1;
        float top = rowTop(k, scroll);
        return ay >= top && ay <= top + ROW_H ? k : -1;
    }

    public static float stripPitch(int letters) {
        return letters <= 0 ? STRIP_PITCH : Math.min(STRIP_PITCH, STRIP_SPAN / letters);
    }

    public static float stripTop(int letters) {
        return STRIP_BOTTOM - stripPitch(letters) * letters;
    }

    /** Letter under a point on the strip, or -1 when the point is not on it. */
    public static int stripIndex(float ax, float ay, int letters) {
        if (letters <= 0 || ax < STRIP_LEFT) return -1;
        float top = stripTop(letters);
        if (ay < top || ay >= STRIP_BOTTOM) return -1;
        return Math.min(letters - 1, (int) Math.floor((ay - top) / stripPitch(letters)));
    }

    /** Letter level with a height, clamped to the ends of the strip. */
    public static int stripIndexClamped(float ay, int letters) {
        if (letters <= 0) return -1;
        float top = stripTop(letters);
        int i = (int) Math.floor((ay - top) / stripPitch(letters));
        return Math.max(0, Math.min(letters - 1, i));
    }
}
