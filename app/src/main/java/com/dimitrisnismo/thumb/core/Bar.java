package com.dimitrisnismo.thumb.core;

/**
 * The bar along the bottom of the screen. At rest it is a round button that brings the widgets
 * down into reach, and one wide pill split in two: Search, and Apps on the thumb's side. With the
 * menu open the pill turns into the tabs and the round button closes the menu. Pure logic, no
 * Android; positions in dp.
 */
public final class Bar {
    public static final int NONE = 0;
    public static final int FAR = 1;
    public static final int SEARCH = 2;
    public static final int APPS = 3;
    public static final int CHIPS = 4;

    public static final int FAR_WIDGETS = 0;
    public static final int FAR_CLOSE = 1;

    /** Search | Apps. */
    public static final int PILL_SPLIT = 0;
    /** A small search button, then the tabs. */
    public static final int PILL_TABS = 1;
    /** Search alone, the whole width. */
    public static final int PILL_SEARCH = 2;

    public static final float BUTTON = 38f;
    public static final float GAP = 8f;
    /** Width of the small search button that stays next to the tabs. */
    public static final float SEARCH_W = 46f;

    public final int far;
    public final int pill;
    /** The Apps half reads "Close" (menu open, no tabs to show). */
    public final boolean appsCloses;

    private Bar(int far, int pill, boolean appsCloses) {
        this.far = far;
        this.pill = pill;
        this.appsCloses = appsCloses;
    }

    /**
     * @param open the menu with every app is showing
     * @param always the menu is always showing (there is nothing to open or close)
     * @param tabs the user wants tabs
     */
    public static Bar plan(boolean open, boolean always, boolean tabs) {
        if (always) return new Bar(FAR_WIDGETS, tabs ? PILL_TABS : PILL_SEARCH, false);
        if (!open) return new Bar(FAR_WIDGETS, PILL_SPLIT, false);
        return tabs ? new Bar(FAR_CLOSE, PILL_TABS, false) : new Bar(FAR_WIDGETS, PILL_SPLIT, true);
    }

    // ---- where things are; the far button is on the side away from the thumb ---------------------

    public static float farLeft(Metrics m) {
        return m.leftHanded ? m.w - Metrics.SIDE - BUTTON : Metrics.SIDE;
    }

    public static float farRight(Metrics m) {
        return farLeft(m) + BUTTON;
    }

    public static float pillLeft(Metrics m) {
        return m.leftHanded ? Metrics.SIDE : Metrics.SIDE + BUTTON + GAP;
    }

    public static float pillRight(Metrics m) {
        return m.leftHanded ? m.w - Metrics.SIDE - BUTTON - GAP : m.w - Metrics.SIDE;
    }

    public static float pillMid(Metrics m) {
        return (pillLeft(m) + pillRight(m)) / 2f;
    }

    /** The part of the pill that opens search: half of it, the whole of it, or the small button by the tabs. */
    public static float searchLeft(Metrics m, int pill) {
        if (pill == PILL_SEARCH) return pillLeft(m);
        if (pill == PILL_TABS) return m.leftHanded ? pillRight(m) - SEARCH_W : pillLeft(m);
        return m.leftHanded ? pillMid(m) : pillLeft(m);
    }

    public static float searchRight(Metrics m, int pill) {
        if (pill == PILL_SEARCH) return pillRight(m);
        if (pill == PILL_TABS) return m.leftHanded ? pillRight(m) : pillLeft(m) + SEARCH_W;
        return m.leftHanded ? pillRight(m) : pillMid(m);
    }

    /** The Apps half: the thumb's side of the pill. */
    public static float appsLeft(Metrics m) {
        return m.leftHanded ? pillLeft(m) : pillMid(m);
    }

    public static float appsRight(Metrics m) {
        return m.leftHanded ? pillMid(m) : pillRight(m);
    }

    /** The window the tabs scroll in. */
    public static float chipsLeft(Metrics m) {
        return m.leftHanded ? pillLeft(m) + 6f : pillLeft(m) + SEARCH_W;
    }

    public static float chipsRight(Metrics m) {
        return m.leftHanded ? pillRight(m) - SEARCH_W : pillRight(m) - 6f;
    }

    /** True for a touch on the bar or just around it; it is a little taller than it looks. */
    public static boolean inBar(Metrics m, float y) {
        return y >= m.barTop - 7f && y <= m.barTop + m.barH + 8f;
    }

    /** What is under a finger on the bar. */
    public static int target(Metrics m, int pill, float x, float y) {
        if (!inBar(m, y)) return NONE;
        if (x >= farLeft(m) - 8f && x <= farRight(m) + 4f) return FAR;
        if (x < pillLeft(m) - 8f || x > pillRight(m) + 8f) return NONE;
        if (pill == PILL_SEARCH) return SEARCH;
        if (x >= searchLeft(m, pill) && x <= searchRight(m, pill)) return SEARCH;
        return pill == PILL_TABS ? CHIPS : APPS;
    }
}
