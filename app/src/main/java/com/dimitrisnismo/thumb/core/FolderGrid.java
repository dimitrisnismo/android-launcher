package com.dimitrisnismo.thumb.core;

/**
 * An open folder: a card just above the bar, where the thumb already is, with the folder's apps
 * in rows of four. The most used app is in the bottom row on the thumb's side, and the rows
 * climb from there; a long folder scrolls. Pure math, no Android; positions in dp.
 */
public final class FolderGrid {
    public static final int COLS = 4;
    public static final int ROWS_SHOWN = 3;
    public static final float HEADER = 48f;
    public static final float CELL_H = 84f;
    public static final float PAD = 10f;

    public final float left;
    public final float right;
    public final float top;
    public final float bottom;
    public final float gridTop;
    public final float cellW;
    public final int count;
    public final int rows;
    private final boolean leftHanded;

    public FolderGrid(Metrics m, int count) {
        this.count = Math.max(0, count);
        leftHanded = m.leftHanded;
        left = Metrics.SIDE;
        right = m.w - Metrics.SIDE;
        rows = Math.max(1, (this.count + COLS - 1) / COLS);
        int shown = Math.min(ROWS_SHOWN, rows);
        bottom = m.barTop - 12f;
        gridTop = bottom - PAD - shown * CELL_H;
        top = gridTop - HEADER;
        cellW = (right - left - 2f * PAD) / COLS;
    }

    public float gridBottom() {
        return bottom - PAD;
    }

    public float maxScroll() {
        return Math.max(0f, (rows - ROWS_SHOWN) * CELL_H);
    }

    public float clamp(float scroll) {
        return Math.max(0f, Math.min(maxScroll(), scroll));
    }

    /** Centre of app i. Scrolling by a positive amount brings the higher rows down into view. */
    public float cx(int i) {
        int col = i % COLS;
        float fromLeft = leftHanded ? col : COLS - 1 - col;
        return left + PAD + cellW * (fromLeft + 0.5f);
    }

    public float cy(int i, float scroll) {
        int row = i / COLS;
        return gridBottom() - CELL_H * (row + 0.5f) + scroll;
    }

    public boolean inCard(float x, float y) {
        return x >= left && x <= right && y >= top && y <= bottom;
    }

    public boolean inHeader(float x, float y) {
        return x >= left && x <= right && y >= top && y < gridTop;
    }

    /** App under a point, or -1. */
    public int indexAt(float x, float y, float scroll) {
        if (x < left + PAD || x >= right - PAD || y < gridTop || y > gridBottom()) return -1;
        int fromLeft = Math.min(COLS - 1, (int) ((x - left - PAD) / cellW));
        int col = leftHanded ? fromLeft : COLS - 1 - fromLeft;
        int row = (int) Math.floor((gridBottom() + scroll - y) / CELL_H);
        if (row < 0) return -1;
        int i = row * COLS + col;
        return i < count ? i : -1;
    }
}
