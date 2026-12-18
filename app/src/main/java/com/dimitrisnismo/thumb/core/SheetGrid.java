package com.dimitrisnismo.thumb.core;

/**
 * The Cloud's menu: a sheet that comes up from the bottom to just under the widgets, with every
 * app in rows of four, each with its name, from A to Z. It is what a phone's app drawer looks
 * like, kept to the part of the screen a thumb reaches. The rows scroll; a rail of first letters
 * on the thumb's side jumps along them. A list too short to fill the sheet gets a sheet only as
 * tall as its rows, so they sit down by the thumb. Pure math, no Android; positions in dp.
 */
public final class SheetGrid {
    public static final int COLS = 4;
    public static final float ICON = 52f;
    public static final float CELL_H = 88f;
    /** From the top of a cell to its icon, and from the icon to the middle of the name. */
    public static final float ICON_TOP = 6f;
    public static final float LABEL_DROP = 13f;
    /** Above the first row: the grabber and a little air. */
    public static final float HEAD = 24f;
    public static final float PAD = 8f;
    public static final float RAIL_W = 26f;
    /** Under the last row, so it can be brought clear of the bar. */
    private static final float END = 14f;
    private static final float RAIL_PITCH = 24f;

    /** The sheet's top edge when it is fully up: lower for a list of a row or two than for a long one. */
    public final float top;
    /** Where that edge is for a list long enough to scroll. */
    public final float fullTop;
    /** Top of the first row before any scrolling. */
    public final float gridTop;
    /** Rows are not drawn below this line: the bar comes next. */
    public final float viewBottom;
    /** The cells' left and right edges. */
    public final float left;
    public final float right;
    public final float cellW;
    public final float railLeft;
    public final float railRight;
    public final int count;
    public final int rows;
    private final boolean leftHanded;

    public SheetGrid(Metrics m, int count) {
        this.count = Math.max(0, count);
        leftHanded = m.leftHanded;
        rows = (this.count + COLS - 1) / COLS;
        // Just under the widgets, and never higher than a thumb can be asked to go.
        fullTop = Math.max(m.clipTop + 2f, m.h * 0.30f);
        viewBottom = m.barTop - 8f;
        float needed = HEAD + Math.max(1, rows) * CELL_H + END;
        top = Math.max(fullTop, viewBottom - needed);
        gridTop = top + HEAD;
        if (leftHanded) {
            railLeft = PAD;
            railRight = PAD + RAIL_W;
            left = railRight + 2f;
            right = m.w - PAD;
        } else {
            railRight = m.w - PAD;
            railLeft = railRight - RAIL_W;
            left = PAD;
            right = railLeft - 2f;
        }
        cellW = (right - left) / COLS;
    }

    public float viewHeight() {
        return viewBottom - gridTop;
    }

    public float maxScroll() {
        return Math.max(0f, rows * CELL_H + END - viewHeight());
    }

    public float clamp(float scroll) {
        return Math.max(0f, Math.min(maxScroll(), scroll));
    }

    /** Apps read left to right whichever hand holds the phone; only the rail changes sides. */
    public float cx(int i) {
        return left + cellW * (i % COLS + 0.5f);
    }

    public float cellTop(int i, float scroll) {
        return gridTop + (i / COLS) * CELL_H - scroll;
    }

    /** Middle of app i's icon. */
    public float iconY(int i, float scroll) {
        return cellTop(i, scroll) + ICON_TOP + ICON / 2f;
    }

    /** Middle of the line its name is written on. */
    public float labelY(int i, float scroll) {
        return cellTop(i, scroll) + ICON_TOP + ICON + LABEL_DROP;
    }

    /** App under a point of the fully open sheet, or -1. */
    public int indexAt(float x, float y, float scroll) {
        if (x < left || x >= right || y < gridTop - 4f || y > viewBottom) return -1;
        int row = (int) Math.floor((y - gridTop + scroll) / CELL_H);
        if (row < 0) return -1;
        int col = Math.min(COLS - 1, (int) ((x - left) / cellW));
        int i = row * COLS + col;
        return i < count ? i : -1;
    }

    /** First and last app with any part of its row in view. */
    public int firstVisible(float scroll) {
        int row = Math.max(0, (int) Math.floor(scroll / CELL_H));
        return Math.min(Math.max(0, count - 1), row * COLS);
    }

    public int lastVisible(float scroll) {
        int row = (int) Math.floor((scroll + viewHeight()) / CELL_H);
        return Math.max(0, Math.min(count - 1, row * COLS + COLS - 1));
    }

    /**
     * Where to scroll to so that app i can be pressed in comfort: its row comes a quarter of the
     * way down the sheet when there are rows enough to allow it.
     */
    public float scrollFor(int i) {
        return clamp((i / COLS) * CELL_H - 0.22f * viewHeight());
    }

    // ---- the rail of first letters -------------------------------------------------------------------

    /** The rail is for jumping along rows that scroll; a list that is all in view has none. */
    public boolean hasRail() {
        return count > 0 && maxScroll() > 0f;
    }

    public float railX() {
        return (railLeft + railRight) / 2f;
    }

    private float railTop() {
        return gridTop + 2f;
    }

    private float railBottom() {
        return viewBottom - 4f;
    }

    /** Distance between two letters: close together when there are few, squeezed when there are many. */
    public float railPitch(int letters) {
        if (letters <= 0) return RAIL_PITCH;
        return Math.min(RAIL_PITCH, (railBottom() - railTop()) / letters);
    }

    /** Middle of letter k of n. The letters sit together half way up the rail. */
    public float railY(int k, int letters) {
        float pitch = railPitch(letters);
        float blockTop = railTop() + (railBottom() - railTop() - letters * pitch) / 2f;
        return blockTop + pitch * (k + 0.5f);
    }

    /** A touch here is on the rail: its strip, out to the edge of the screen. */
    public boolean inRail(float x, float y) {
        if (!hasRail() || y < gridTop - 6f || y > viewBottom + 6f) return false;
        return leftHanded ? x <= railRight + 3f : x >= railLeft - 3f;
    }

    /** The letter level with a finger; above the first it is the first, below the last the last. */
    public int railIndex(float y, int letters) {
        if (letters <= 0) return -1;
        float pitch = railPitch(letters);
        float blockTop = railTop() + (railBottom() - railTop() - letters * pitch) / 2f;
        int k = (int) Math.floor((y - blockTop) / pitch);
        return Math.max(0, Math.min(letters - 1, k));
    }
}
