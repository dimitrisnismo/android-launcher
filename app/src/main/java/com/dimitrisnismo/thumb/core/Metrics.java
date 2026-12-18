package com.dimitrisnismo.thumb.core;

/**
 * Where everything sits on one screen, in dp. Pure math, no Android.
 *
 * The screen is one home screen in two parts: the apps stand on the bar at the bottom, as far up
 * as the user asked for, and the widgets take everything above them. Neither is in the other's
 * way when it is needed whole: the widgets come down over the apps when they are pulled, and step
 * aside when every app is asked for.
 *
 * The Fan and the Column are designed on a 412 x 915 "artboard" whose thumb hinge is at
 * (432, 725): 20 past the edge of the screen on the thumb's side and 190 above the bottom. They
 * are positioned in artboard units and mapped to the real screen by {@link #x} / {@link #y},
 * scaled about the hinge, and mirrored for the left hand. The Grid and the widgets are laid out
 * directly in dp.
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

    /** The three layouts of the app zone. */
    public static final int GRID = 0;
    public static final int FAN = 1;
    public static final int COLUMN = 2;

    /** Who gets the room of the one screen: the widgets, both alike, or the apps. */
    public static final int ROOM_WIDGETS = 0;
    public static final int ROOM_EVEN = 1;
    public static final int ROOM_APPS = 2;

    /** A row of widgets is never asked to be lower than this, and never drawn taller than that. */
    public static final float CELL_MIN = 56f;
    public static final float CELL_MAX = 64f;
    /** On a screen too small for even one such row, a row may shrink to this. */
    public static final float CELL_LEAST = 44f;
    public static final int MAX_ROWS = 6;
    /** From the last row of widgets to the first thing of the apps. */
    public static final float UNDER_DOCK = 27f;

    private static final int[] GRID_ROWS = {3, 4, 5};
    private static final int[] COLUMN_ROWS = {5, 6, 7};

    private static final int[] ROW_OPTIONS = {3, 3, 3, 2, 2, 1};
    private static final float[] CELL_OPTIONS = {62f, 56f, 50f, 62f, 56f, 62f};

    /** What the user chose that decides where things sit. */
    public static final class Setup {
        public final int layout;
        /** Every app is on show all the time; there is no home screen apart from the menu. */
        public final boolean always;
        public final int room;
        /** Columns of the Grid's home screen: four or five. */
        public final int cols;

        public Setup(int layout, boolean always, int room, int cols) {
            this.layout = layout == FAN ? FAN : layout == COLUMN ? COLUMN : GRID;
            this.always = always;
            this.room = Math.max(ROOM_WIDGETS, Math.min(ROOM_APPS, room));
            this.cols = cols >= 5 ? 5 : 4;
        }

        public boolean sameAs(Setup o) {
            return o != null && layout == o.layout && always == o.always && room == o.room && cols == o.cols;
        }

        /** How many apps and folders the home screen is asked to hold, before any screen is known. */
        public int places() {
            if (layout == FAN) return always || room == ROOM_WIDGETS ? FanMath.NEAR : FanMath.HOME;
            if (layout == COLUMN) return COLUMN_ROWS[room];
            return cols * GRID_ROWS[room];
        }
    }

    public static final Setup DEFAULT = new Setup(GRID, false, ROOM_EVEN, 4);

    public final float w;
    public final float h;
    public final float insetTop;
    public final float insetBottom;
    public final boolean leftHanded;
    public final Setup setup;

    /** Lowest usable line: the screen bottom minus the navigation bar. */
    public final float bottom;
    /** Hinge for the right hand, in dp. */
    public final float hx;
    public final float hy;
    /** Artboard units to dp. */
    public final float scale;

    /** The Grid's home screen; null in the other layouts. */
    public final HomeGrid grid;
    /** How many apps and folders the home screen holds on this screen. */
    public final int homePlaces;
    /** Top of what the home screen shows of the apps. */
    public final float zoneTop;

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

    /** The bar along the bottom: widgets, search and the Apps button; tabs while the menu is open. */
    public final float barTop;
    public final float barH;

    /** On the home screen, apps are never drawn above this line (it is where the dock ends). */
    public final float clipTop;
    /** With every app showing, they may go up to this line: the widgets have stepped aside. */
    public final float openTop;
    /** Top edge of the Grid's sheet of every app when it is fully up. */
    public final float sheetTop;

    public Metrics(float w, float h, float insetTop, float insetBottom, boolean leftHanded) {
        this(w, h, insetTop, insetBottom, leftHanded, DEFAULT);
    }

    public Metrics(float w, float h, float insetTop, float insetBottom, boolean leftHanded, Setup setup) {
        this.w = w;
        this.h = h;
        this.insetTop = insetTop;
        this.insetBottom = insetBottom;
        this.leftHanded = leftHanded;
        this.setup = setup == null ? DEFAULT : setup;
        Setup s = this.setup;

        bottom = h - insetBottom;
        hx = w + 20f;
        hy = bottom - 190f;
        dockTop = insetTop + 12f;
        cellW = (w - 2f * SIDE - (COLS - 1) * GAP) / COLS;
        barH = 38f;
        barTop = bottom - 46f;

        // The leftmost thing on the artboard sits 416 units from the hinge; keep it on the screen.
        float byWidth = Math.min(1f, (w + 16f) / 416f);
        // With every app showing nothing is in the way up to the status bar.
        float roof = insetTop + 8f;
        float full = Math.max(0.6f, Math.min(1f, Math.min(byWidth, (hy - roof) / REACH)));

        int pickRows;
        float pickCell;
        float pickScale = full;
        HomeGrid pickGrid = null;
        float top;
        int places;

        if (s.always && s.layout != GRID) {
            // Every app is on show all the time: the Fan or the Column has to fit under the widgets
            // for good, so the widgets take what costs it no more than 12% of its size.
            pickRows = 1;
            pickCell = 62f;
            for (int i = 0; i < ROW_OPTIONS.length; i++) {
                float gb = dockTop + ROW_OPTIONS[i] * CELL_OPTIONS[i] + (ROW_OPTIONS[i] - 1) * GAP;
                float byHeight = (hy - (gb + 24f) - 3f) / REACH;
                pickRows = ROW_OPTIONS[i];
                pickCell = CELL_OPTIONS[i];
                pickScale = Math.max(0.6f, Math.min(1f, Math.min(byWidth, byHeight)));
                if (byHeight >= byWidth - 0.12f) break;
            }
            top = dockTop + pickRows * pickCell + (pickRows - 1) * GAP + UNDER_DOCK;
            places = s.layout == FAN ? FanMath.NEAR : COLUMN_ROWS[s.room];
        } else {
            if (s.layout == GRID) {
                // As many rows as were asked for, fewer only on a screen that cannot keep a row of widgets beside them.
                float floor = barTop - 12f;
                float icon = HomeGrid.iconFor(w, s.cols);
                int r = GRID_ROWS[s.room];
                while (r > 2 && floor - HomeGrid.height(icon, r) - 8f - UNDER_DOCK - dockTop < CELL_MIN) r--;
                pickGrid = new HomeGrid(w, floor, s.cols, r, leftHanded);
                top = pickGrid.top() - 8f;
                places = pickGrid.places();
            } else if (s.layout == FAN) {
                int arcs = s.room == ROOM_WIDGETS ? 2 : 3;
                top = fanTop(full, arcs);
                if (s.room == ROOM_EVEN && rowsIn(top - UNDER_DOCK - dockTop) < 3) {
                    // Even-handed: a fan a little smaller, if that is what buys the widgets a third row.
                    float smaller = Math.max(0.6f, full * 0.92f);
                    float t = fanTop(smaller, arcs);
                    if (rowsIn(t - UNDER_DOCK - dockTop) > rowsIn(top - UNDER_DOCK - dockTop)) {
                        pickScale = smaller;
                        top = t;
                    }
                }
                // A screen too short for a row of widgets above three arcs keeps the two it always had.
                if (arcs == 3 && top - UNDER_DOCK - dockTop < CELL_LEAST) {
                    arcs = 2;
                    pickScale = full;
                    top = fanTop(full, arcs);
                }
                places = arcs == 3 ? FanMath.HOME : FanMath.NEAR;
            } else {
                int r = COLUMN_ROWS[s.room];
                while (r > 3 && columnTop(full, r) - UNDER_DOCK - dockTop < CELL_LEAST) r--;
                top = columnTop(full, r);
                places = r;
            }
            float room = top - UNDER_DOCK - dockTop;
            pickRows = rowsIn(room);
            pickCell = Math.max(CELL_LEAST, Math.min(CELL_MAX, (room - (pickRows - 1) * GAP) / pickRows));
        }

        rows = pickRows;
        cellH = pickCell;
        scale = pickScale;
        grid = pickGrid;
        homePlaces = places;
        zoneTop = top;

        gridBottom = dockTop + rows * cellH + (rows - 1) * GAP;
        hintTop = gridBottom + 8f;
        handleTop = gridBottom + 32f;
        handleBottom = handleTop + 30f;
        clipTop = gridBottom + UNDER_DOCK;
        // Pulled, the widgets come all the way down: their last row ends up just above the bar,
        // and however many rows there are, the highest is as low as it can be.
        shift = Math.max(0f, (barTop - 10f) - handleBottom);

        openTop = s.always ? clipTop : roof;
        // Never higher than a thumb can be asked to go; and under the widgets when they are there for good.
        sheetTop = s.always ? Math.max(clipTop + 2f, h * 0.30f) : Math.max(insetTop + 48f, h * 0.30f);
    }

    /** How many rows of widgets a height has room for: at least one, each as tall as a widget needs. */
    private static int rowsIn(float room) {
        int r = (int) Math.floor((room + GAP) / (CELL_MIN + GAP));
        return Math.max(1, Math.min(MAX_ROWS, r));
    }

    /** Top of the Fan's home screen at a scale: its outermost arc of icons, and a little air. */
    private float fanTop(float s, int arcs) {
        float r = arcs == 3 ? FanMath.R_WHEEL + FanMath.OUTER_SIZE / 2f : FanMath.R_FAVS + FanMath.FAV_SIZE / 2f;
        return hy - (r + 8f) * s;
    }

    /** Top of the Column's home screen at a scale: its highest row. */
    private float columnTop(float s, int count) {
        return hy + (ColumnMath.rowTop(count - 1, 0f) - ART_HY) * s - 8f;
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
                && insetBottom == o.insetBottom && leftHanded == o.leftHanded && setup.sameAs(o.setup);
    }
}
