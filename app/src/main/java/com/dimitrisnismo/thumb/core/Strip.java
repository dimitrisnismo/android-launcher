package com.dimitrisnismo.thumb.core;

/**
 * A row of chips that scrolls sideways inside a window: where each one sits, which one is under
 * a finger, and how far to scroll to bring one fully into view. Pure math, no Android.
 */
public final class Strip {
    public final float[] widths;
    public final float gap;
    public final float window;
    /** Left edge of each chip before scrolling. */
    private final float[] lefts;
    public final float total;

    public Strip(float[] widths, float gap, float window) {
        this.widths = widths.clone();
        this.gap = gap;
        this.window = Math.max(0f, window);
        lefts = new float[widths.length];
        float x = 0f;
        for (int i = 0; i < widths.length; i++) {
            lefts[i] = x;
            x += widths[i] + gap;
        }
        total = widths.length == 0 ? 0f : x - gap;
    }

    public int count() {
        return widths.length;
    }

    public float maxScroll() {
        return Math.max(0f, total - window);
    }

    public float clamp(float scroll) {
        return Math.max(0f, Math.min(maxScroll(), scroll));
    }

    /** Chips that fit are centred in the window; otherwise they start at its left edge. */
    public float offset() {
        return total < window ? (window - total) / 2f : 0f;
    }

    /** Left edge of chip i inside the window, for this scroll. */
    public float left(int i, float scroll) {
        return offset() + lefts[i] - scroll;
    }

    /** Chip under x (measured from the window's left edge), or -1. Gaps belong to no chip. */
    public int indexAt(float x, float scroll) {
        if (x < 0f || x > window) return -1;
        for (int i = 0; i < widths.length; i++) {
            float l = left(i, scroll);
            if (x >= l - gap / 2f && x <= l + widths[i] + gap / 2f) return i;
        }
        return -1;
    }

    /** The scroll that shows chip i whole, with a little of its neighbours, moving as little as possible. */
    public float reveal(int i, float scroll) {
        if (i < 0 || i >= widths.length) return clamp(scroll);
        float peek = 18f;
        float l = lefts[i] - peek;
        float r = lefts[i] + widths[i] + peek;
        float s = scroll;
        if (l < s) s = l;
        if (r > s + window) s = r - window;
        return clamp(s);
    }
}
