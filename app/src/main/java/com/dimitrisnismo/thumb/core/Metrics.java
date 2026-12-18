package com.dimitrisnismo.thumb.core;

/**
 * Where everything sits on one screen, in dp. Pure math, no Android.
 *
 * The app zone is designed on a 412 x 915 "artboard" whose thumb hinge is at (432, 725):
 * 20 past the edge of the screen on the thumb's side and 190 above the bottom. Everything in the
 * app zone is positioned in artboard units and mapped to the real screen by {@link #x} / {@link #y},
 * scaled about the hinge, and mirrored for the left hand. The Cloud's cluster of icons is mapped
 * the same way but keeps its real size ({@link #cx} / {@link #cy}): it is small enough to fit any
 * phone as it is. The widget dock is laid out directly in dp.
 */
public final class Metrics {
    public static final float ART_HX = 432f;
    public static final float ART_HY = 725f;
    /** How far the thumb reaches from its hinge, in artboard units. */
    public static final float REACH = 440f;

    public static final int COLS = 4;
    public static final float GAP = 8f;
    public static final float SIDE = 20f;
    /** Width of the Widgets handle and of the Add pill: room for their words in any language. */
    public static final float HANDLE_W = 84f;
    public static final float ADD_W = 112f;

    private static final int[] ROW_OPTIONS = {3, 3, 3, 2, 2, 1};
    private static final float[] CELL_OPTIONS = {62f, 56f, 50f, 62f, 56f, 62f};

    public final float w;
    public final float h;
    public final float insetTop;
    public final float insetBottom;
    public final boolean leftHanded;

    /** Lowest usable line: the screen bottom minus the navigation bar. */
    public final float bottom;
    /** Hinge for the right hand, in dp. */
    public final float hx;
    public final float hy;
    /** Artboard units to dp. */
    public final float scale;
    /** The same for the Cloud's cluster of icons: 1 on any ordinary phone. */
    public final float cloudScale;

    public final int rows;
    public final float cellW;
    public final float cellH;
    public final float dockTop;
    public final float gridBottom;
    public final float hintTop;
    public final float handleTop;
    public final float handleBottom;
    /** How far the dock comes down when pulled into reach. */
    public final float shift;

    /** The bar along the bottom: settings, search and the Apps button; tabs while the menu is open. */
    public final float barTop;
    public final float barH;

    /** Apps are never drawn above this line (it is where the dock ends). */
    public final float clipTop;

    public Metrics(float w, float h, float insetTop, float insetBottom, boolean leftHanded) {
        this.w = w;
        this.h = h;
        this.insetTop = insetTop;
        this.insetBottom = insetBottom;
        this.leftHanded = leftHanded;

        bottom = h - insetBottom;
        hx = w + 20f;
        hy = bottom - 190f;
        dockTop = insetTop + 12f;
        cellW = (w - 2f * SIDE - (COLS - 1) * GAP) / COLS;

        // The leftmost thing on the artboard sits 416 units from the hinge; keep it on the screen.
        float byWidth = Math.min(1f, (w + 16f) / 416f);

        int pickRows = 1;
        float pickCell = 62f;
        float pickScale = 0f;
        for (int i = 0; i < ROW_OPTIONS.length; i++) {
            float gb = dockTop + ROW_OPTIONS[i] * CELL_OPTIONS[i] + (ROW_OPTIONS[i] - 1) * GAP;
            float byHeight = (hy - (gb + 24f) - 3f) / REACH;
            pickRows = ROW_OPTIONS[i];
            pickCell = CELL_OPTIONS[i];
            pickScale = Math.min(byWidth, byHeight);
            // Take the tallest dock that costs the app zone no more than 12% of its size.
            if (byHeight >= byWidth - 0.12f) break;
        }
        rows = pickRows;
        cellH = pickCell;
        scale = Math.max(0.6f, Math.min(1f, pickScale));

        gridBottom = dockTop + rows * cellH + (rows - 1) * GAP;
        hintTop = gridBottom + 8f;
        handleTop = gridBottom + 32f;
        handleBottom = handleTop + 30f;
        clipTop = gridBottom + 27f;
        shift = Math.max(0f, (bottom - 215f) - handleBottom);

        barH = 38f;
        barTop = bottom - 46f;

        // The cluster has to stay on the screen sideways and under the dock; nothing else limits it.
        float sideways = (hx - 6f) / (ART_HX - CloudSlots.leftmost());
        float upwards = (hy - clipTop - 4f) / (ART_HY - CloudSlots.highest());
        cloudScale = Math.max(0.7f, Math.min(1f, Math.min(sideways, upwards)));
    }

    // ---- artboard <-> dp ------------------------------------------------------------------

    public float x(float ax) {
        float d = (ART_HX - ax) * scale;
        return leftHanded ? d - 20f : hx - d;
    }

    public float y(float ay) {
        return hy + (ay - ART_HY) * scale;
    }

    public float ax(float x) {
        return leftHanded ? ART_HX - (x + 20f) / scale : ART_HX - (hx - x) / scale;
    }

    public float ay(float y) {
        return ART_HY + (y - hy) / scale;
    }

    // ---- the same for the Cloud's cluster -------------------------------------------------------

    public float cx(float ax) {
        float d = (ART_HX - ax) * cloudScale;
        return leftHanded ? d - 20f : hx - d;
    }

    public float cy(float ay) {
        return hy + (ay - ART_HY) * cloudScale;
    }

    public float cax(float x) {
        return leftHanded ? ART_HX - (x + 20f) / cloudScale : ART_HX - (hx - x) / cloudScale;
    }

    public float cay(float y) {
        return ART_HY + (y - hy) / cloudScale;
    }

    /** Hinge on this screen, whichever hand. */
    public float hingeX() {
        return x(ART_HX);
    }

    public float hingeY() {
        return hy;
    }

    // ---- dock grid --------------------------------------------------------------------------

    public float cellX(int c) {
        return SIDE + c * (cellW + GAP);
    }

    public float cellY(int r) {
        return dockTop + r * (cellH + GAP);
    }

    public float spanW(int cells) {
        return cells * cellW + (cells - 1) * GAP;
    }

    public float spanH(int cells) {
        return cells * cellH + (cells - 1) * GAP;
    }

    /** Column whose left edge is nearest to x, for a widget this many cells wide. */
    public int colAt(float x, int spanCols) {
        int c = Math.round((x - SIDE) / (cellW + GAP));
        return Math.max(0, Math.min(COLS - spanCols, c));
    }

    /** Row whose top edge is nearest to y, for a widget this many cells tall. */
    public int rowAt(float y, int spanRows) {
        int r = Math.round((y - dockTop) / (cellH + GAP));
        return Math.max(0, Math.min(rows - spanRows, r));
    }

    // ---- handle and pills -------------------------------------------------------------------

    /** "Widgets" handle: on the thumb's side, just under the dock. */
    public float handleLeft() {
        return leftHanded ? SIDE : w - SIDE - HANDLE_W;
    }

    public float handleRight() {
        return handleLeft() + HANDLE_W;
    }

    /** "Add widget" pill: on the other side of the same row. */
    public float addLeft() {
        return leftHanded ? w - SIDE - ADD_W : SIDE;
    }

    public float addRight() {
        return addLeft() + ADD_W;
    }

    /** "Remove" target shown while a widget is held: centred on the hint row. */
    public float removeLeft() {
        return w / 2f - 62f;
    }

    public float removeRight() {
        return w / 2f + 62f;
    }

    public float removeTop() {
        return gridBottom + 4f;
    }

    public float removeBottom() {
        return gridBottom + 30f;
    }

    public boolean sameAs(Metrics o) {
        return o != null && w == o.w && h == o.h && insetTop == o.insetTop
                && insetBottom == o.insetBottom && leftHanded == o.leftHanded;
    }
}
