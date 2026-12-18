package com.dimitrisnismo.thumb;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.TextPaint;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.OverScroller;

import com.dimitrisnismo.thumb.core.Bar;
import com.dimitrisnismo.thumb.core.Bloom;
import com.dimitrisnismo.thumb.core.CloudSlots;
import com.dimitrisnismo.thumb.core.ColumnMath;
import com.dimitrisnismo.thumb.core.FanMath;
import com.dimitrisnismo.thumb.core.Metrics;
import com.dimitrisnismo.thumb.core.SheetGrid;
import com.dimitrisnismo.thumb.core.Swipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The app zone: everything under the widget dock. At rest it shows the home screen's few apps
 * around the thumb and the bar along the bottom. Opened (the Apps button, or a swipe up) it
 * shows every app, in one of three layouts. The Cloud is a cluster of ordinary icons with their
 * names, and its menu a sheet of every app from A to Z; the Fan and the Column are their own
 * shapes. Positions are worked out in the design's artboard units and mapped to the screen by
 * {@link Metrics}; the sheet is laid out directly in dp by {@link SheetGrid}.
 *
 * Whatever is drawn straight onto the wallpaper (icons at rest, their names) is bare and white
 * with a soft shadow, as on any phone, so the user's own picture stays the background.
 */
final class AppsView extends View {
    interface Host {
        void open(AppEntry app, Rect fromPx);

        /** A finger rested on an app or a folder. */
        void appMenu(AppEntry app);

        /** One of the G_ gestures happened on the home screen. */
        void gesture(int kind);

        void toggleMenu();

        void closeMenu();

        void search();

        /** The round button of the bar: bring the widgets down into reach. */
        void widgets();

        /** An app that was held is now being carried by the finger: its menu goes away. */
        void carryStarted();

        /** An app was carried from one place of the home screen and let go on another. */
        void homeMoved(int from, int to);

        void tabPicked(String id);

        /** A sideways swipe over the open menu: the next tab (+1) or the one before (-1). */
        void tabStep(int delta);
    }

    static final String CLOUD = "cloud";
    static final String FAN = "fan";
    static final String COLUMN = "column";

    static final int G_UP = 1;
    static final int G_DOWN = 2;
    static final int G_DOUBLE = 3;
    static final int G_HOLD = 4;
    static final int G_LEFT = 5;
    static final int G_RIGHT = 6;

    private static final int K_NONE = 0;
    private static final int K_BAR = 1;
    private static final int K_SHEET = 2;
    private static final int K_FAN = 3;
    private static final int K_WHEEL = 4;
    private static final int K_RIM = 5;
    private static final int K_STRIP = 6;
    private static final int K_COLUMN = 7;
    private static final int K_EMPTY = 8;
    private static final int K_HOME = 9;
    private static final int K_RAIL = 10;
    private static final int K_LIFT = 11;

    /** A sheet pulled down this far (dp) and let go closes; less, and it comes back up. */
    private static final float PULL_TO_CLOSE = 90f;
    /** How far a finger that holds an app has to move (dp) before it carries the app along. */
    private static final float CARRY_SLOP = 10f;
    /** Corners of the sheet. */
    private static final float SHEET_ROUND = 28f;

    private final float density;
    private final float slop;
    private final int holdMs;
    private final String caption;
    private final String chipAll;
    private final String emptyHint;

    private final Paint fill = Ui.fill();
    private final Paint line = Ui.stroke(1f);
    private final Paint reach = Ui.stroke(1.5f);
    private final Paint bitmap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint photo;
    private final TextPaint photoLeft;
    private final TextPaint label = Ui.text(Ui.medium(), Paint.Align.CENTER);
    private final TextPaint cell = Ui.text(Ui.regular(), Paint.Align.CENTER);
    private final TextPaint name = Ui.text(Ui.medium(), Paint.Align.LEFT);
    private final TextPaint strong = Ui.text(Ui.bold(), Paint.Align.CENTER);
    private final TextPaint strongLeft = Ui.text(Ui.bold(), Paint.Align.LEFT);
    private final RectF rect = new RectF();
    private final RectF chipRect = new RectF();
    private final Path reachPath = new Path();
    private final BarUi bar;
    private final IconShadows shadows;

    private Host host;
    private Metrics m;
    private String layout = CLOUD;
    private boolean showReach;
    private boolean always;
    private boolean tabsOn = true;

    /** The home screen's apps and folders, nearest the thumb first. */
    private List<AppEntry> home = Collections.emptyList();
    /** The open menu in the chosen tab: nearest first, and A to Z. */
    private List<AppEntry> ranked = Collections.emptyList();
    private List<AppEntry> alpha = Collections.emptyList();
    /** How many places at the start of {@link #ranked} hold the same thing as the home screen. */
    private int lead;
    private final List<String> letters = new ArrayList<>();
    /** For each letter, the index in {@link #alpha} of its first app. */
    private final List<Integer> letterStart = new ArrayList<>();
    private List<AppEntry> column = Collections.emptyList();
    private boolean[] lit = new boolean[0];
    private String chipHead = "";

    /** 0 the home screen, 1 the menu fully open; in between while it opens or closes. */
    private float open;
    /** 0 to 1 after the menu's list was swapped for another tab's: the new one fades in. */
    private float swap = 1f;
    private ValueAnimator swapAnimator;
    /** How far the sheet's top edge still is from where the new list puts it, when a tab was just changed. */
    private float topGap;
    /** How many touches the rows were moved by in this gesture, and when the last one was: for the log. */
    private int moveCount;
    private long lastMoveTime;
    private int flingFrames;
    /** 1 when the apps show as usual, 0 when they have stepped aside for the widgets brought down over them. */
    private float zoneShow = 1f;
    /** Which side the new tab's apps slide in from: +1 the right, -1 the left, 0 they only fade in. */
    private int slideDir;
    private int nextSlide;

    // The Cloud's sheet.
    private SheetGrid grid;
    private float sheetScroll;
    /** How far the open sheet has been dragged down by a finger, dp. */
    private float pull;
    private float pull0;
    private ValueAnimator pullAnimator;
    private int railPicked = -1;
    private float railY;

    // The Fan and the Column.
    private float rot;
    private float scroll;
    private String letter;

    // The gesture in progress.
    private int kind = K_NONE;
    private float downX;
    private float downY;
    private float downAx;
    private float downAy;
    private boolean moved;
    private boolean fired;
    /** Decided once per drag: it began sideways over the open menu, so it turns tabs and moves nothing. */
    private boolean lockDecided;
    private boolean sideLock;
    private float rot0;
    private float angle0;
    private float scroll0;
    private String letterBefore;
    private Object pressed;
    private boolean scrubbing;
    private float scrubAy;
    private int rimPicked = -1;
    private int barTarget;
    private int barChip = -1;
    private float chipScroll0;
    private boolean chipsScrolling;

    // An app of the home screen held, then carried to another place.
    private AppEntry lifted;
    private boolean carrying;
    private int liftFrom = -1;
    private int liftOver = -1;
    private float liftX;
    private float liftY;
    /** 0 to 1 while the app that makes room glides to the place the carried one left. */
    private float settle = 1f;
    private ValueAnimator settleAnimator;

    private long lastTapTime;
    private float lastTapX;
    private float lastTapY;

    private final OverScroller scroller;
    private int flinging;
    private VelocityTracker tracker;
    private float lastAngle;
    private long lastAngleTime;
    private float angleSpeed;
    private ValueAnimator rotAnimator;

    private final Runnable hold = new Runnable() {
        @Override
        public void run() {
            onHold();
        }
    };

    AppsView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop() / density;
        holdMs = Math.max(350, ViewConfiguration.getLongPressTimeout());
        scroller = new OverScroller(context);
        Resources res = getResources();
        caption = res.getString(R.string.caption_all).toUpperCase(Locale.getDefault());
        chipAll = res.getString(R.string.chip_all);
        emptyHint = res.getString(R.string.hint_home_empty);
        bar = new BarUi(res);
        shadows = new IconShadows(density);
        photo = Ui.onPhoto(Ui.regular(), Paint.Align.CENTER, density);
        photoLeft = Ui.onPhoto(Ui.medium(), Paint.Align.LEFT, density);
        reach.setColor(Ui.fade(Ui.ACCENT, 0.5f));
        reach.setPathEffect(new DashPathEffect(new float[] {2f, 7f}, 0f));
        strong.setLetterSpacing(0.02f);
        setHapticFeedbackEnabled(true);
    }

    /** How many apps and folders the home screen has room for in a layout. */
    static int homeCapacity(String layout) {
        return FAN.equals(layout) ? FanMath.HOME : COLUMN.equals(layout) ? ColumnMath.HOME : CloudSlots.HOME;
    }

    // ---- state set from outside -----------------------------------------------------------------

    void setHost(Host h) {
        host = h;
    }

    void setMetrics(Metrics metrics) {
        m = metrics;
        reachPath.rewind();
        reachPath.addCircle(m.hingeX(), m.hingeY(), Metrics.REACH * m.scale, Path.Direction.CW);
        bar.setMetrics(metrics);
        rebuildSheet();
        invalidate();
    }

    /**
     * @param homeApps what the home screen shows
     * @param rankedApps what the open menu shows in the chosen tab, nearest the thumb first
     * @param alphaApps the same from A to Z
     * @param fadeIn true when the menu's list was swapped for another (a tab was picked)
     */
    void setContent(List<AppEntry> homeApps, List<AppEntry> rankedApps, List<AppEntry> alphaApps, boolean fadeIn) {
        home = homeApps;
        ranked = rankedApps;
        alpha = alphaApps;
        lead = 0;
        while (lead < home.size() && lead < ranked.size() && home.get(lead) == ranked.get(lead)) lead++;
        letters.clear();
        letterStart.clear();
        for (int i = 0; i < alpha.size(); i++) {
            String ch = alpha.get(i).initial;
            if (!letters.contains(ch)) {
                letters.add(ch);
                letterStart.add(i);
            }
        }
        if (letter != null && !letters.contains(letter)) letter = null;
        lit = new boolean[letters.size()];
        railPicked = -1;
        // The places changed under a carried app: it goes back to being an ordinary one.
        dropLift();
        if (kind == K_LIFT || kind == K_RAIL) kind = K_NONE;
        // A finger resting on an app stays on that app when the lists are refreshed under it.
        Object was = pressed;
        pressed = null;
        if (was instanceof AppEntry) {
            String key = ((AppEntry) was).key;
            for (AppEntry a : placed()) {
                if (a.key.equals(key)) {
                    pressed = a;
                    break;
                }
            }
            if (pressed == null) {
                for (AppEntry a : alpha) {
                    if (a.key.equals(key)) {
                        pressed = a;
                        break;
                    }
                }
            }
        }
        rebuildColumn();
        rebuildSheet();
        rot = fadeIn ? 0f : FanMath.clampRot(rot, alpha.size());
        if (fadeIn) {
            stopMotion();
            scroll = 0f;
            sheetScroll = 0f;
            slideDir = nextSlide;
            startSwap();
        }
        nextSlide = 0;
        invalidate();
    }

    void setLayout(String value) {
        layout = FAN.equals(value) ? FAN : COLUMN.equals(value) ? COLUMN : CLOUD;
        resetTransient();
        rebuildColumn();
    }

    String layout() {
        return layout;
    }

    /**
     * How much of the apps shows: 1 as usual, 0 while the widgets are down over them. The bar
     * stays; what dims it is the veil the widgets come with.
     */
    float zoneShow() {
        return zoneShow;
    }

    void setZoneShow(float value) {
        float v = Ui.clamp(value, 0f, 1f);
        if (v == zoneShow) return;
        zoneShow = v;
        invalidate();
    }

    void setShowReach(boolean show) {
        showReach = show;
        invalidate();
    }

    /** @param alwaysOpen there is no home screen and menu, only the menu; @param tabs the bar shows tabs */
    void setBarMode(boolean alwaysOpen, boolean tabs) {
        always = alwaysOpen;
        tabsOn = tabs;
        invalidate();
    }

    void setTabs(List<String> ids, List<String> labels, String selected) {
        bar.setTabs(ids, labels, selected);
        invalidate();
    }

    /** Where the tabs are right now, for the log: "id@x" in pixels. */
    String describeTabs() {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < bar.count() && m != null; i++) {
            if (b.length() > 0) b.append(' ');
            b.append(bar.idAt(i)).append('@').append(Math.round(bar.chipCentre(i) * density));
        }
        return b.toString();
    }

    /**
     * Where the Cloud's parts are right now, for the log, in pixels: its home places as "x,y"
     * pairs, then the sheet (its top, the first cell, the steps from cell to cell, how far it is
     * scrolled and can scroll, and the rail). The emulator check taps by these numbers.
     */
    String describeCloud() {
        if (m == null) return "";
        StringBuilder b = new StringBuilder("places=");
        for (int i = 0; i < CloudSlots.HOME; i++) {
            if (i > 0) b.append(';');
            b.append(Math.round(m.cx(CloudSlots.x(i)) * density)).append(',')
                    .append(Math.round(m.cy(CloudSlots.y(i)) * density));
        }
        if (grid != null) {
            int n = grid.hasRail() ? letters.size() : 0;
            b.append(" sheetTop=").append(Math.round(grid.top * density))
                    .append(" cellX=").append(Math.round(grid.cx(0) * density))
                    .append(" cellY=").append(Math.round(grid.iconY(0, 0f) * density))
                    .append(" stepX=").append(Math.round(grid.cellW * density))
                    .append(" stepY=").append(Math.round(SheetGrid.CELL_H * density))
                    .append(" viewBottom=").append(Math.round(grid.viewBottom * density))
                    .append(" scroll=").append(Math.round(sheetScroll * density))
                    .append(" maxScroll=").append(Math.round(grid.maxScroll() * density))
                    .append(" count=").append(grid.count)
                    .append(" railX=").append(Math.round(grid.railX() * density))
                    .append(" railFirstY=").append(n == 0 ? 0 : Math.round(grid.railY(0, n) * density))
                    .append(" railLastY=").append(n == 0 ? 0 : Math.round(grid.railY(n - 1, n) * density))
                    .append(" letters=").append(n);
        }
        return b.toString();
    }

    /** 0 is the home screen, 1 the menu fully open. The home view animates this. */
    void setOpen(float t) {
        float next = Ui.clamp(t, 0f, 1f);
        if (next == open) return;
        boolean wasHome = open <= 0f;
        boolean isHome = next <= 0f;
        open = next;
        if (wasHome != isHome) {
            if (isHome) {
                stopMotion();
                rot = 0f;
                scroll = 0f;
                sheetScroll = 0f;
                pull = 0f;
                railPicked = -1;
                letter = null;
            } else {
                // The menu comes up over whatever was being held.
                dropLift();
                if (kind == K_LIFT) kind = K_NONE;
            }
            rebuildColumn();
        }
        invalidate();
    }

    float open() {
        return open;
    }

    /** Back to the resting state: nothing dragged, scrolled, spun, carried or filtered. */
    void resetTransient() {
        stopMotion();
        removeCallbacks(hold);
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        railPicked = -1;
        chipsScrolling = false;
        bar.pressed = Bar.NONE;
        bar.pressedChip = -1;
        dropLift();
        rot = 0f;
        scroll = 0f;
        sheetScroll = 0f;
        pull = 0f;
        if (letter != null) {
            letter = null;
            rebuildColumn();
        }
        invalidate();
    }

    /** True when there is something for the back button to undo. */
    boolean clearFilter() {
        if (letter == null) return false;
        setLetter(null);
        return true;
    }

    private void rebuildSheet() {
        if (m == null) return;
        float was = grid == null ? Float.NaN : grid.top;
        grid = new SheetGrid(m, alpha.size());
        sheetScroll = grid.clamp(sheetScroll);
        // A list of another length has a sheet of another height: its top edge travels there
        // while the new rows come in, instead of jumping.
        topGap = Float.isNaN(was) ? 0f : was - grid.top;
    }

    /** The list the Column draws: the home screen's rows at rest, the tab's apps when open. */
    private void rebuildColumn() {
        if (open <= 0f) {
            column = home.size() > ColumnMath.HOME ? home.subList(0, ColumnMath.HOME) : home;
        } else if (letter == null) {
            column = ranked;
        } else {
            List<AppEntry> out = new ArrayList<>();
            for (AppEntry a : ranked) {
                if (letter.equals(a.initial)) out.add(a);
            }
            column = out;
        }
        chipHead = letter == null ? ""
                : getResources().getQuantityString(R.plurals.chip_count, column.size(), letter, column.size());
        scroll = ColumnMath.clampScroll(scroll, column.size());
    }

    private void setLetter(String value) {
        letter = value;
        scroll = 0f;
        rebuildColumn();
        invalidate();
    }

    private void startSwap() {
        if (swapAnimator != null) swapAnimator.cancel();
        swap = 0f;
        swapAnimator = ValueAnimator.ofFloat(0f, 1f);
        swapAnimator.setDuration(200);
        swapAnimator.setInterpolator(new DecelerateInterpolator());
        swapAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                swap = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        swapAnimator.start();
    }

    // ---- the bar ----------------------------------------------------------------------------------

    private Bar plan() {
        return Bar.plan(open >= 0.5f, always, tabsOn);
    }

    /** The bar fades out and back in as it changes between its two faces. */
    private float barAlpha() {
        return always ? 1f : Math.abs(2f * open - 1f);
    }

    // ---- drawing ----------------------------------------------------------------------------------

    /** The list in the places around the thumb: the home screen's at rest, the tab's once the menu opens. */
    private List<AppEntry> placed() {
        return open > 0f ? ranked : home;
    }

    /** How many of the home screen's places hold something in this layout. */
    private int homeCount() {
        return Math.min(home.size(), homeCapacity(layout));
    }

    /**
     * Which of the home screen's entries shows at a place. While an app is being carried, it and
     * the one whose place it is over have changed places, so the result of letting go is on show.
     */
    private int shown(int place) {
        if (!carrying || liftOver < 0 || liftOver == liftFrom) return place;
        return place == liftFrom ? liftOver : place == liftOver ? liftFrom : place;
    }

    /** How far something at this distance from the hinge has appeared while the menu opens. */
    private float appear(float dist) {
        if (open >= 1f) return 1f;
        return Bloom.item(open, Bloom.delay(dist, 150f, 420f));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (m == null) return;
        c.save();
        c.scale(density, density);
        if (zoneShow > 0f) {
            // Stepping aside for the widgets, the apps fade as one picture, not icon by icon.
            if (zoneShow < 1f) {
                c.saveLayerAlpha(0f, m.clipTop, m.w, m.h, Math.round(255f * zoneShow));
            } else {
                c.save();
            }
            c.clipRect(0f, m.clipTop, m.w, m.h);
            if (showReach) c.drawPath(reachPath, reach);
            if (FAN.equals(layout)) {
                // The arcs are whole circles; they stop at the bar.
                c.save();
                c.clipRect(0f, m.clipTop, m.w, m.barTop - 4f);
                drawFan(c);
                c.restore();
            } else if (COLUMN.equals(layout)) {
                drawColumn(c);
            } else {
                drawCloud(c);
            }
            if (open <= 0f && home.isEmpty() && !ranked.isEmpty()) drawEmptyHint(c);
            c.restore();
        }
        bar.draw(c, plan(), barAlpha());
        if (carrying && lifted != null) {
            // The carried app, a little larger, just above the finger so that it can be seen.
            drawPhotoIcon(c, lifted, liftX, liftY - 34f, CloudSlots.ICON * 1.14f, 0.96f);
        }
        c.restore();
    }

    private void drawEmptyHint(Canvas c) {
        photo.setTextSize(13f);
        Ui.photoAlpha(photo, 1f, density);
        float cy = m.cy(CloudSlots.COMFORT_Y + 60f);
        Ui.photoText(c, Ui.fit(emptyHint, photo, m.w - 48f), m.w / 2f, Ui.baseline(photo, cy), photo, density);
    }

    private void drawIcon(Canvas c, AppEntry app, float cx, float cy, float size, float alphaValue) {
        if (app.icon == null) return;
        float half = size / 2f;
        rect.set(cx - half, cy - half, cx + half, cy + half);
        bitmap.setAlpha(Math.round(255f * Ui.clamp(alphaValue, 0f, 1f)));
        c.drawBitmap(app.icon, null, rect, bitmap);
    }

    /** An icon that stands straight on the wallpaper: its soft shadow first, then the icon. */
    private void drawPhotoIcon(Canvas c, AppEntry app, float cx, float cy, float size, float alphaValue) {
        shadows.draw(c, app.icon, cx, cy, size, alphaValue);
        drawIcon(c, app, cx, cy, size, alphaValue);
    }

    /** Where the carried app would land: a faint ring the size of an icon. */
    private void drawLanding(Canvas c, float cx, float cy, float r) {
        fill.setColor(0x24FFFFFF);
        c.drawCircle(cx, cy, r, fill);
        line.setStrokeWidth(1.5f);
        line.setColor(0x99FFFFFF);
        c.drawCircle(cx, cy, r - 0.75f, line);
    }

    // ---- the Cloud: a cluster of icons at rest, a sheet of every app when open -------------------------

    /** Top edge of the sheet right now: below the screen at rest, at its place when open, lower while pulled. */
    private float sheetY() {
        return sheetBase() + topGap * (1f - swap);
    }

    /** The same without the short trip its edge makes from one tab's height to the next. */
    private float sheetBase() {
        float e = open >= 1f ? 1f : Bloom.ease(open);
        return grid.top + (m.h - grid.top) * (1f - e) + pull;
    }

    private void drawCloud(Canvas c) {
        if (grid == null) return;
        float y = sheetY();
        float gone = Ui.clamp((sheetBase() - grid.top) / (m.h - grid.top), 0f, 1f);
        if (gone > 0f && !always) drawCluster(c, Math.min(1f, gone * 1.25f));
        if (gone < 1f) drawSheet(c, y);
    }

    private void drawCluster(Canvas c, float a) {
        int n = homeCount();
        float s = m.cloudScale;
        for (int place = n - 1; place >= 0; place--) {
            AppEntry app = home.get(shown(place));
            float cx = m.cx(CloudSlots.x(place));
            float cy = m.cy(CloudSlots.y(place));
            if (carrying && app == lifted) {
                drawLanding(c, cx, cy, CloudSlots.ICON * s / 2f);
                continue;
            }
            if (carrying && place == liftFrom && liftOver != liftFrom && liftOver >= 0 && settle < 1f) {
                // The app that makes room is still on its way here from the place it gave up.
                cx += (m.cx(CloudSlots.x(liftOver)) - cx) * (1f - settle);
                cy += (m.cy(CloudSlots.y(liftOver)) - cy) * (1f - settle);
            }
            boolean down = pressed == app;
            boolean up = lifted == app && !carrying;
            float size = CloudSlots.ICON * s * (up ? 1.1f : down ? 0.92f : 1f);
            drawPhotoIcon(c, app, cx, cy, size, a * (down ? 0.82f : 1f));
            photo.setTextSize(Math.max(11f, 12.5f * s));
            Ui.photoAlpha(photo, a, density);
            float labelY = cy + (CloudSlots.ICON / 2f + CloudSlots.LABEL_GAP + CloudSlots.LABEL_H / 2f) * s;
            Ui.photoText(c, Ui.fit(app.label, photo, CloudSlots.LABEL_W * s), cx, Ui.baseline(photo, labelY), photo, density);
        }
    }

    private void drawSheet(Canvas c, float y) {
        float off = y - grid.top;
        rect.set(0f, y, m.w, m.h + SHEET_ROUND + 12f);
        fill.setColor(Ui.CARD);
        c.drawRoundRect(rect, SHEET_ROUND, SHEET_ROUND, fill);
        // The little handle every sheet has: it can be pulled down.
        rect.set(m.w / 2f - 16f, y + 9f, m.w / 2f + 16f, y + 13f);
        fill.setColor(Ui.fade(Ui.TEXT_3, 0.45f));
        c.drawRoundRect(rect, 2f, 2f, fill);

        float clipTop = y + 16f;
        float clipBottom = grid.viewBottom;
        if (clipBottom <= clipTop) return;
        c.save();
        c.clipRect(0f, clipTop, m.w, clipBottom);
        int n = alpha.size();
        String picked = railPicked >= 0 && railPicked < letters.size() && kind == K_RAIL ? letters.get(railPicked) : null;
        cell.setTextSize(12f);
        if (n > 0) {
            int from = grid.firstVisible(sheetScroll);
            int to = grid.lastVisible(sheetScroll);
            float shift = slide();
            for (int i = from; i <= to; i++) {
                AppEntry app = alpha.get(i);
                float cx = grid.cx(i) + shift;
                float iy = grid.iconY(i, sheetScroll) + off;
                // Rows fade in as they come up from behind the bar and fade out under the sheet's top.
                float a = swap * Ui.clamp((clipBottom - iy + 10f) / 36f, 0f, 1f)
                        * Ui.clamp((iy + 22f - clipTop) / 30f, 0f, 1f);
                if (picked != null && !picked.equals(app.initial)) a *= 0.28f;
                if (a <= 0f) continue;
                if (pressed == app) {
                    float top = grid.cellTop(i, sheetScroll) + off;
                    rect.set(cx - grid.cellW / 2f + 4f, top + 1f, cx + grid.cellW / 2f - 4f, top + SheetGrid.CELL_H - 5f);
                    fill.setColor(Ui.fade(Ui.PRESS, a));
                    c.drawRoundRect(rect, 18f, 18f, fill);
                }
                drawIcon(c, app, cx, iy, SheetGrid.ICON, a);
                cell.setColor(Ui.fade(Ui.TEXT_2, a));
                c.drawText(Ui.fit(app.label, cell, grid.cellW - 8f), cx,
                        Ui.baseline(cell, grid.labelY(i, sheetScroll) + off), cell);
            }
        }
        c.restore();
        drawRail(c, off);
    }

    /** First letters on the thumb's side: bright for the rows in view, the accent under a finger. */
    private void drawRail(Canvas c, float off) {
        int count = letters.size();
        if (count == 0 || !grid.hasRail()) return;
        int from = grid.firstVisible(sheetScroll);
        int to = grid.lastVisible(sheetScroll);
        float pitch = grid.railPitch(count);
        float x = grid.railX();
        c.save();
        c.clipRect(0f, grid.top + off + 16f, m.w, grid.viewBottom + 4f);
        for (int k = 0; k < count; k++) {
            int first = letterStart.get(k);
            int last = (k + 1 < count ? letterStart.get(k + 1) : alpha.size()) - 1;
            boolean inView = last >= from && first <= to;
            boolean on = k == railPicked;
            strong.setTextSize(on ? 13f : pitch < 15f ? 9.5f : 11f);
            strong.setColor(on ? Ui.ACCENT : inView ? Ui.TEXT : Ui.MUTED);
            c.drawText(letters.get(k), x, Ui.baseline(strong, grid.railY(k, count) + off), strong);
        }
        c.restore();
        if (kind == K_RAIL && railPicked >= 0 && railPicked < count) {
            // The letter under the finger, large, beside the thumb where it is not covered.
            float by = Ui.clamp(railY, grid.gridTop + 26f, grid.viewBottom - 26f);
            float bx = m.leftHanded ? grid.railRight + 40f : grid.railLeft - 40f;
            fill.setColor(Ui.ACCENT);
            c.drawCircle(bx, by, 26f, fill);
            strong.setTextSize(24f);
            strong.setColor(Ui.BG);
            c.drawText(letters.get(railPicked), bx, Ui.baseline(strong, by), strong);
        }
    }

    /** How far, in dp, a new tab's apps still have to slide to reach their places. */
    private float slide() {
        return slideDir * (1f - swap) * 34f;
    }

    // ---- the Fan -------------------------------------------------------------------------------------

    private void drawFan(Canvas c) {
        float hx = m.hingeX();
        float hy = m.hingeY();
        float wheelShow = open >= 1f ? 1f : Bloom.ease(open);
        // The arcs the apps sit on, faint: tracks on the wallpaper, not a drawing over it.
        line.setStrokeWidth(1f);
        line.setColor(0x1FFFFFFF);
        c.drawCircle(hx, hy, FanMath.R_INNER * m.scale, line);
        line.setColor(0x29FFFFFF);
        c.drawCircle(hx, hy, FanMath.R_FAVS * m.scale, line);

        if (wheelShow > 0f) {
            line.setColor(Ui.fade(0x29FFFFFF, wheelShow));
            c.drawCircle(hx, hy, FanMath.R_WHEEL * m.scale, line);

            // The wheel: every app of the tab from A to Z, the ones in view only.
            int n = alpha.size();
            int from = Math.max(0, (int) Math.ceil((FanMath.WHEEL_FROM - 104f - rot) / FanMath.STEP));
            int to = Math.min(n - 1, (int) Math.floor((FanMath.WHEEL_TO - 104f - rot) / FanMath.STEP));
            java.util.Arrays.fill(lit, false);
            label.setTextSize(9.5f * m.scale);
            // It slides out from behind the favourites as it appears.
            float wheelR = FanMath.R_WHEEL - 26f * (1f - wheelShow);
            for (int i = from; i <= to; i++) {
                float deg = FanMath.wheelDeg(i, rot);
                float edge = FanMath.wheelAlpha(deg);
                if (edge <= 0f) continue;
                float a = edge * wheelShow * swap;
                AppEntry app = alpha.get(i);
                if (edge >= 0.9f) {
                    int li = letters.indexOf(app.initial);
                    if (li >= 0) lit[li] = true;
                }
                float cx = m.x(FanMath.px(wheelR, deg));
                float cy = m.y(FanMath.py(wheelR, deg));
                boolean down = pressed == app;
                drawIcon(c, app, cx, cy, (down ? 37f : 40f) * m.scale, a * (down ? 0.82f : 1f));
                if (edge >= 0.8f) {
                    label.setColor(Ui.fade(Ui.TEXT_2, a));
                    // No wider than its place, so a long name never runs under the next app on the arc.
                    String text = Ui.fit(app.label, label, 54f * m.scale);
                    c.drawText(text, cx, cy + (FanMath.WHEEL_SIZE / 2f + 11.5f) * m.scale, label);
                }
            }

            // Letters on the rim: bright when their apps are on the wheel right now.
            int count = letters.size();
            for (int i = 0; i < count; i++) {
                float deg = FanMath.rimDeg(i, count);
                float cx = m.x(FanMath.px(FanMath.R_RIM, deg));
                float cy = m.y(FanMath.py(FanMath.R_RIM, deg));
                boolean picked = i == rimPicked;
                strong.setTextSize((picked ? 17f : 11f) * m.scale);
                strong.setColor(Ui.fade(picked ? Ui.ACCENT : lit[i] ? Ui.TEXT : Ui.TEXT_3, wheelShow * swap));
                c.drawText(letters.get(i), cx, Ui.baseline(strong, cy), strong);
            }
        }

        // The two arcs of favourites: the easiest places hold the first of the list.
        List<AppEntry> list = placed();
        boolean menu = open > 0f;
        int n = Math.min(list.size(), FanMath.HOME);
        int still = menu ? lead : n;
        for (int rank = n - 1; rank >= 0; rank--) {
            float[] at = FanMath.home(rank);
            float p = rank < still ? 1f : appear(FanMath.dist(at[0], at[1])) * swap;
            if (p <= 0f) continue;
            AppEntry app = list.get(menu ? rank : shown(rank));
            float cx = m.x(at[0]) + (rank < still ? 0f : slide());
            float cy = m.y(at[1]);
            float size = at[2] * 0.88f * m.scale * (0.7f + 0.3f * p);
            if (carrying && app == lifted) {
                drawLanding(c, cx, cy, size / 2f);
                continue;
            }
            boolean down = pressed == app;
            boolean up = lifted == app && !carrying;
            drawPhotoIcon(c, app, cx, cy, size * (up ? 1.1f : down ? 0.92f : 1f), p * (down ? 0.82f : 1f));
        }

        if (wheelShow > 0f) drawCaption(c, caption, 109f, 848f, wheelShow);
    }

    private void drawCaption(Canvas c, String text, float ax, float ay, float a) {
        strong.setTextSize(10f * m.scale);
        strong.setLetterSpacing(0.1f);
        float cx = m.x(ax);
        float cy = m.y(ay);
        float half = strong.measureText(text) / 2f + 6f * m.scale;
        // Keep the whole caption on the screen whichever hand it is drawn for.
        cx = Ui.clamp(cx, half + 2f, m.w - half - 2f);
        rect.set(cx - half, cy - 8f * m.scale, cx + half, cy + 8f * m.scale);
        fill.setColor(Ui.fade(Ui.BG, a));
        c.drawRoundRect(rect, 6f * m.scale, 6f * m.scale, fill);
        strong.setColor(Ui.fade(Ui.MUTED, a));
        c.drawText(text, cx, Ui.baseline(strong, cy), strong);
        strong.setLetterSpacing(0.02f);
    }

    // ---- the Column ------------------------------------------------------------------------------------

    private void drawColumn(Canvas c) {
        float winTop = m.y(ColumnMath.WIN_TOP);
        float winBottom = m.y(ColumnMath.WIN_BOTTOM);
        float left = Math.min(m.x(ColumnMath.ROW_LEFT), m.x(ColumnMath.ROW_LEFT + ColumnMath.ROW_W));
        float right = Math.max(m.x(ColumnMath.ROW_LEFT), m.x(ColumnMath.ROW_LEFT + ColumnMath.ROW_W));
        float s = m.scale;
        boolean menu = open > 0f;
        float show = open >= 1f ? 1f : Bloom.ease(open);

        c.save();
        c.clipRect(0f, winTop, m.w, winBottom);
        int n = column.size();
        int still = menu ? (letter == null ? lead : 0) : n;
        int from = Math.max(0, (int) Math.ceil((ColumnMath.FIRST_TOP + scroll - 870f) / ColumnMath.PITCH));
        int to = Math.min(n - 1, (int) Math.floor((ColumnMath.FIRST_TOP + scroll - 268f) / ColumnMath.PITCH));
        // With a long filtered list the "show all" chip stays at the top; rows stop short of it.
        boolean pinned = letter != null && n > 0
                && ColumnMath.rowTop(n - 1, scroll) - 36f < ColumnMath.WIN_TOP + 4f;
        if (pinned) {
            c.save();
            c.clipRect(0f, m.y(ColumnMath.WIN_TOP + 38f), m.w, winBottom);
        }
        for (int k = from; k <= to; k++) {
            // Rows beyond the home screen's rise into place one after another as the menu opens.
            float p = k < still ? 1f
                    : (open >= 1f ? 1f : Bloom.item(open, Math.min(Bloom.MAX_DELAY, 0.07f * (k - still)))) * swap;
            if (p <= 0f) continue;
            float topArt = ColumnMath.rowTop(k, scroll) + 26f * (1f - p);
            float a = ColumnMath.rowAlpha(topArt) * p;
            if (a <= 0f) continue;
            AppEntry app = column.get(menu ? k : shown(k));
            float top = m.y(topArt);
            float bottom = m.y(topArt + ColumnMath.ROW_H);
            float shift = k < still ? 0f : slide();
            float cy = (top + bottom) / 2f;
            float icon = 42f * s;
            float iconLeft = left + shift + 10f * s;
            if (carrying && app == lifted) {
                drawLanding(c, iconLeft + icon / 2f, cy, icon / 2f);
                continue;
            }
            if (pressed == app || (lifted == app && !carrying)) {
                rect.set(left + shift, top, right + shift, bottom);
                fill.setColor(Ui.fade(0x26FFFFFF, a));
                c.drawRoundRect(rect, 20f * s, 20f * s, fill);
            }
            drawPhotoIcon(c, app, iconLeft + icon / 2f, cy, icon, a);
            float textLeft = iconLeft + icon + 14f * s;
            photoLeft.setTextSize(18f * s);
            Ui.photoAlpha(photoLeft, a, density);
            Ui.photoText(c, Ui.fit(app.label, photoLeft, right + shift - 16f * s - textLeft), textLeft,
                    Ui.baseline(photoLeft, cy), photoLeft, density);
        }

        if (pinned) c.restore();
        chipRect.setEmpty();
        if (letter != null && n > 0) {
            float topArt = Math.max(ColumnMath.rowTop(n - 1, scroll) - 36f, ColumnMath.WIN_TOP + 4f);
            float top = m.y(topArt);
            float h = 28f * s;
            String head = chipHead;
            strongLeft.setTextSize(12.5f * s);
            name.setTextSize(12.5f * s);
            float headW = strongLeft.measureText(head);
            float tailW = name.measureText(chipAll);
            float w = 12f * s + headW + 8f * s + tailW + 12f * s;
            chipRect.set(left, top, left + w, top + h);
            fill.setColor(Ui.BG);
            c.drawRoundRect(chipRect, 14f * s, 14f * s, fill);
            line.setStrokeWidth(1f);
            line.setColor(Ui.ACCENT);
            rect.set(chipRect);
            rect.inset(0.5f, 0.5f);
            c.drawRoundRect(rect, 14f * s, 14f * s, line);
            float cy = top + h / 2f;
            strongLeft.setColor(Ui.ACCENT);
            c.drawText(head, left + 12f * s, Ui.baseline(strongLeft, cy), strongLeft);
            name.setColor(Ui.TEXT_3);
            c.drawText(chipAll, left + 12f * s + headW + 8f * s, Ui.baseline(name, cy), name);
        }
        c.restore();

        if (show <= 0f) return;
        // First letters, on the thumb's side.
        int count = letters.size();
        float pitch = ColumnMath.stripPitch(count);
        float stripTop = ColumnMath.stripTop(count);
        float cx = m.x(ColumnMath.STRIP_CENTER);
        for (int i = 0; i < count; i++) {
            boolean on = letters.get(i).equals(letter);
            strong.setTextSize((on ? 15f : pitch < 22f ? 10f : 11f) * s);
            strong.setColor(Ui.fade(on ? Ui.ACCENT : Ui.TEXT_3, show));
            float cy = m.y(stripTop + pitch * (i + 0.5f));
            c.drawText(letters.get(i), cx, Ui.baseline(strong, cy), strong);
        }
        if (scrubbing && letter != null) {
            float by = m.y(Ui.clamp(scrubAy, stripTop + 10f, ColumnMath.STRIP_BOTTOM - 10f));
            float bx = m.x(ColumnMath.STRIP_CENTER - 58f);
            fill.setColor(Ui.ACCENT);
            c.drawCircle(bx, by, 24f * s, fill);
            strong.setTextSize(22f * s);
            strong.setColor(Ui.BG);
            c.drawText(letter, bx, Ui.baseline(strong, by), strong);
        }
    }

    // ---- what is under a finger ------------------------------------------------------------------------

    /** The Cloud: an app of the cluster at rest, of the sheet when it is fully up. Screen dp. */
    private AppEntry cloudHit(float x, float y) {
        if (open <= 0f) {
            int place = CloudSlots.at(m.cax(x), m.cay(y), homeCount());
            return place < 0 ? null : home.get(place);
        }
        if (open < 1f || grid == null || pull > 4f) return null;
        int i = grid.indexAt(x, y, sheetScroll);
        return i < 0 || i >= alpha.size() ? null : alpha.get(i);
    }

    private AppEntry fanHit(float ax, float ay) {
        List<AppEntry> list = placed();
        int n = Math.min(list.size(), FanMath.HOME);
        for (int rank = 0; rank < n; rank++) {
            float[] at = FanMath.home(rank);
            if (Math.hypot(ax - at[0], ay - at[1]) <= at[2] / 2f + 4f) return list.get(rank);
        }
        if (open < 1f) return null;
        for (int i = 0; i < alpha.size(); i++) {
            float deg = FanMath.wheelDeg(i, rot);
            if (deg > FanMath.WHEEL_TO) break;
            if (FanMath.wheelAlpha(deg) <= 0.4f) continue;
            if (Math.hypot(ax - FanMath.px(FanMath.R_WHEEL, deg), ay - FanMath.py(FanMath.R_WHEEL, deg))
                    <= FanMath.WHEEL_SIZE / 2f + 4f) {
                return alpha.get(i);
            }
        }
        return null;
    }

    private AppEntry columnHit(float ax, float ay) {
        // Rows are mirrored for the left hand, so test in artboard units where they never move.
        int k = ColumnMath.rowAt(ax, ay, scroll, column.size());
        return k < 0 ? null : column.get(k);
    }

    /** The app or folder under a point of the screen (dp), in whatever layout is showing. */
    private AppEntry hitAt(float x, float y) {
        if (FAN.equals(layout)) return fanHit(m.ax(x), m.ay(y));
        if (COLUMN.equals(layout)) return columnHit(m.ax(x), m.ay(y));
        return cloudHit(x, y);
    }

    /** The place of the home screen something carried to this point (dp) would land on, or -1. */
    private int homeNear(float x, float y) {
        int n = homeCount();
        if (FAN.equals(layout)) {
            float ax = m.ax(x);
            float ay = m.ay(y);
            int best = -1;
            float bestDist = 46f;
            for (int i = 0; i < n; i++) {
                float[] at = FanMath.home(i);
                float d = (float) Math.hypot(ax - at[0], ay - at[1]);
                if (d <= bestDist) {
                    bestDist = d;
                    best = i;
                }
            }
            return best;
        }
        if (COLUMN.equals(layout)) {
            // The nearest row, the small gaps between rows included: a carried app is always over one of them.
            float ax = m.ax(x);
            if (ax < ColumnMath.ROW_LEFT - 20f || ax > ColumnMath.ROW_LEFT + ColumnMath.ROW_W + 20f) return -1;
            int k = Math.round((ColumnMath.FIRST_TOP + ColumnMath.ROW_H / 2f - m.ay(y)) / ColumnMath.PITCH);
            return k >= 0 && k < n ? k : -1;
        }
        return CloudSlots.nearest(m.cax(x), m.cay(y), n);
    }

    /** Screen rectangle of whatever shows this app, for the opening animation. */
    private Rect boundsOf(AppEntry app) {
        float cx = downX;
        float cy = downY;
        float half = 24f;
        if (CLOUD.equals(layout)) {
            if (open <= 0f) {
                int i = home.indexOf(app);
                if (i >= 0 && i < CloudSlots.HOME) {
                    cx = m.cx(CloudSlots.x(i));
                    cy = m.cy(CloudSlots.y(i));
                    half = CloudSlots.ICON * m.cloudScale / 2f;
                }
            } else if (grid != null) {
                int i = alpha.indexOf(app);
                if (i >= 0) {
                    cx = grid.cx(i);
                    cy = grid.iconY(i, sheetScroll);
                    half = SheetGrid.ICON / 2f;
                }
            }
        } else if (FAN.equals(layout)) {
            int i = placed().indexOf(app);
            if (i >= 0 && i < FanMath.HOME
                    && FanMath.dist(downAx, downAy) < FanMath.R_WHEEL - FanMath.WHEEL_SIZE / 2f - 6f) {
                float[] at = FanMath.home(i);
                cx = m.x(at[0]);
                cy = m.y(at[1]);
                half = at[2] * m.scale / 2f;
            }
        }
        int[] at = new int[2];
        getLocationOnScreen(at);
        return new Rect(at[0] + Math.round((cx - half) * density), at[1] + Math.round((cy - half) * density),
                at[0] + Math.round((cx + half) * density), at[1] + Math.round((cy + half) * density));
    }

    // ---- touch -----------------------------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (m == null) return false;
        float x = e.getX() / density;
        float y = e.getY() / density;
        float ax = m.ax(x);
        float ay = m.ay(y);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                onDown(e, x, y, ax, ay);
                return true;
            case MotionEvent.ACTION_MOVE:
                onMove(e, x, y, ax, ay);
                return true;
            case MotionEvent.ACTION_UP:
                onUp(e, x, y);
                return true;
            case MotionEvent.ACTION_CANCEL:
                onCancel();
                return true;
            default:
                return true;
        }
    }

    private void onDown(MotionEvent e, float x, float y, float ax, float ay) {
        removeCallbacks(hold);
        stopMotion();
        kind = K_NONE;
        moved = false;
        fired = false;
        lockDecided = false;
        sideLock = false;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        railPicked = -1;
        chipsScrolling = false;
        bar.pressed = Bar.NONE;
        bar.pressedChip = -1;
        barChip = -1;
        dropLift();
        downX = x;
        downY = y;
        downAx = ax;
        downAy = ay;

        if (Bar.inBar(m, y)) {
            // Anywhere along the bar, even between its buttons: a swipe may start here.
            kind = K_BAR;
            barTarget = barAlpha() > 0.5f ? Bar.target(m, plan().pill, x, y) : Bar.NONE;
            bar.pressed = barTarget;
            if (barTarget == Bar.CHIPS) {
                barChip = bar.chipAt(x);
                bar.pressedChip = barChip;
                chipScroll0 = bar.scroll();
            }
        } else if (y < m.clipTop) {
            kind = K_EMPTY;
            postDelayed(hold, holdMs);
        } else if (open <= 0f) {
            // The home screen: a tap opens, a hold shows the menu, any drag is a gesture.
            kind = K_HOME;
            pressed = hitAt(x, y);
            postDelayed(hold, holdMs);
        } else if (open < 1f) {
            kind = K_NONE;
        } else if (CLOUD.equals(layout)) {
            if (grid == null || y < grid.top + pull) {
                // Beside the sheet, above it: a tap there puts it away.
                kind = K_EMPTY;
            } else if (pull <= 0f && !letters.isEmpty() && grid.inRail(x, y)) {
                kind = K_RAIL;
                railY = y;
                pickRail(grid.railIndex(y, letters.size()));
            } else {
                kind = K_SHEET;
                scroll0 = sheetScroll;
                pull0 = pull;
                moveCount = 0;
                lastMoveTime = e.getEventTime();
                pressed = cloudHit(x, y);
                tracker = VelocityTracker.obtain();
                tracker.addMovement(e);
                postDelayed(hold, holdMs);
            }
        } else if (FAN.equals(layout)) {
            float d = FanMath.dist(ax, ay);
            float deg = FanMath.angle(ax, ay);
            if (FanMath.inRimBand(d, deg) && !letters.isEmpty()) {
                kind = K_RIM;
                pickRim(FanMath.rimIndex(deg, letters.size()), true);
            } else {
                kind = FanMath.inWheelBand(d) ? K_WHEEL : K_FAN;
                angle0 = deg;
                rot0 = rot;
                lastAngle = deg;
                lastAngleTime = e.getEventTime();
                angleSpeed = 0f;
                pressed = fanHit(ax, ay);
                postDelayed(hold, holdMs);
            }
        } else {
            int si = ColumnMath.stripIndex(ax, ay, letters.size());
            if (si >= 0) {
                kind = K_STRIP;
                letterBefore = letter;
                scrubbing = true;
                scrubAy = ay;
                if (!letters.get(si).equals(letter)) {
                    setLetter(letters.get(si));
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                }
            } else {
                kind = K_COLUMN;
                scroll0 = scroll;
                pressed = columnHit(ax, ay);
                tracker = VelocityTracker.obtain();
                tracker.addMovement(e);
                postDelayed(hold, holdMs);
            }
        }
        invalidate();
    }

    private void onMove(MotionEvent e, float x, float y, float ax, float ay) {
        if (kind == K_NONE) return;
        if (kind == K_LIFT) {
            carry(x, y);
            return;
        }
        if (!moved && Math.hypot(x - downX, y - downY) > slop) {
            moved = true;
            removeCallbacks(hold);
            pressed = null;
            bar.pressed = Bar.NONE;
            bar.pressedChip = -1;
        }
        if (kind == K_STRIP) {
            scrubAy = ay;
            int i = ColumnMath.stripIndexClamped(ay, letters.size());
            if (i >= 0 && !letters.get(i).equals(letter)) {
                setLetter(letters.get(i));
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            invalidate();
            return;
        }
        if (kind == K_RIM) {
            pickRim(FanMath.rimIndex(FanMath.angle(ax, ay), letters.size()), false);
            return;
        }
        if (kind == K_RAIL) {
            railY = y;
            pickRail(grid.railIndex(y, letters.size()));
            invalidate();
            return;
        }
        if (!moved) return;
        float dx = x - downX;
        float dy = y - downY;
        if (kind == K_BAR) {
            if (barTarget == Bar.CHIPS && !fired && !chipsScrolling && Math.abs(dx) > Math.abs(dy)) {
                chipsScrolling = true;
            }
            if (chipsScrolling) {
                bar.setScroll(chipScroll0 - dx);
            } else {
                swipe(dx, dy, true);
            }
        } else if (kind == K_HOME || kind == K_EMPTY) {
            swipe(dx, dy, false);
        } else if (kind == K_SHEET) {
            if (startedSideways(dx, dy)) {
                tabSwipe(dx, dy);
            } else {
                // The rows follow the finger; once they are at their start, pulling on moves the sheet itself.
                float want = scroll0 - dy - pull0;
                if (want < 0f && !always) {
                    sheetScroll = 0f;
                    pull = -want;
                } else {
                    sheetScroll = grid.clamp(want);
                    pull = 0f;
                }
                if (tracker != null) tracker.addMovement(e);
                moveCount += 1 + e.getHistorySize();
                lastMoveTime = e.getEventTime();
            }
        } else if (kind == K_FAN) {
            // Between the hinge and the wheel nothing moves with the finger, so any sideways swipe turns the tab.
            tabSwipe(dx, dy);
        } else if (kind == K_WHEEL) {
            float deg = FanMath.angle(ax, ay);
            rot = FanMath.clampRot(rot0 + deg - angle0, alpha.size());
            long t = e.getEventTime();
            if (t > lastAngleTime) {
                float v = (deg - lastAngle) * 1000f / (t - lastAngleTime);
                angleSpeed = angleSpeed * 0.6f + v * 0.4f;
                lastAngle = deg;
                lastAngleTime = t;
            }
        } else if (kind == K_COLUMN) {
            if (startedSideways(dx, dy)) {
                tabSwipe(dx, dy);
            } else {
                scroll = ColumnMath.clampScroll(scroll0 + ay - downAy, column.size());
                if (tracker != null) tracker.addMovement(e);
            }
        }
        invalidate();
    }

    /** There is more than one tab to swipe between. */
    private boolean tabsSwipeable() {
        return tabsOn && bar.count() > 1;
    }

    /**
     * Asked on every move of a drag over the open menu; decided on the first one. A drag that
     * sets off sideways turns the tab and leaves the apps where they are; any other drag moves
     * them (and may then wander sideways as much as it likes).
     */
    private boolean startedSideways(float dx, float dy) {
        if (!lockDecided) {
            lockDecided = true;
            sideLock = tabsSwipeable() && Swipe.sideways(dx, dy);
        }
        return sideLock;
    }

    /** A sideways swipe over the open menu: to the left is the next tab, to the right the one before. */
    private void tabSwipe(float dx, float dy) {
        if (fired || host == null || !tabsSwipeable()) return;
        int s = Swipe.of(dx, dy, Swipe.MIN);
        if (s != Swipe.LEFT && s != Swipe.RIGHT) return;
        fired = true;
        nextSlide = s == Swipe.LEFT ? 1 : -1;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        host.tabStep(nextSlide);
    }

    /** A drag that is not moving anything: once it is clearly up or down, it is a gesture. */
    private void swipe(float dx, float dy, boolean fromBar) {
        if (fired || host == null) return;
        // The bar sits at the very bottom: there is little screen left under it, so a short pull is a pull.
        int s = Swipe.of(dx, dy, fromBar && dy > 0f ? Swipe.MIN_PULL : Swipe.MIN);
        if (s == Swipe.NONE) return;
        fired = true;
        if (s == Swipe.UP) {
            host.gesture(G_UP);
        } else if (s == Swipe.DOWN) {
            // Pulling the bar down while the menu is open puts the menu away.
            if (fromBar && open >= 1f && !always) {
                host.closeMenu();
            } else {
                host.gesture(G_DOWN);
            }
        } else if (open >= 1f) {
            // Sideways with every app showing: the tabs.
            fired = false;
            tabSwipe(dx, dy);
        } else {
            host.gesture(s == Swipe.LEFT ? G_LEFT : G_RIGHT);
        }
    }

    private void onUp(MotionEvent e, float x, float y) {
        removeCallbacks(hold);
        // The lift counts for the speed too: a finger that rested before letting go is not flinging.
        if (tracker != null) tracker.addMovement(e);
        if (kind == K_LIFT) {
            int from = liftFrom;
            int to = liftOver;
            boolean carried = carrying;
            kind = K_NONE;
            dropLift();
            invalidate();
            if (carried && host != null && from >= 0 && to >= 0 && to != from) {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                host.homeMoved(from, to);
            }
            return;
        }
        // A quick flick can lift before any of its moves was long enough; judge it by where it ended.
        if (moved && !fired && !chipsScrolling) {
            float dx = x - downX;
            float dy = y - downY;
            if (kind == K_BAR) {
                swipe(dx, dy, true);
            } else if (kind == K_HOME || kind == K_EMPTY) {
                swipe(dx, dy, false);
            } else if (kind == K_FAN || ((kind == K_SHEET || kind == K_COLUMN) && sideLock)) {
                tabSwipe(dx, dy);
            }
        }
        int k = kind;
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        railPicked = -1;
        chipsScrolling = false;
        bar.pressed = Bar.NONE;
        bar.pressedChip = -1;
        invalidate();

        if (k == K_BAR) {
            if (!moved && host != null) barTap(x, y);
            return;
        }
        if (k == K_STRIP) {
            // A tap on the letter that was already chosen clears it.
            if (!moved && letterBefore != null && letterBefore.equals(letter)) setLetter(null);
            return;
        }
        if (k == K_RAIL) logSheet("rail");
        if (k == K_NONE || k == K_RIM || k == K_RAIL) return;
        if (moved) {
            if (k == K_SHEET && !sideLock) {
                float v = 0f;
                if (tracker != null) {
                    tracker.computeCurrentVelocity(1000);
                    v = tracker.getYVelocity() / density;
                }
                // What the finger was doing when it let go, in pixels. The emulator check reads it.
                Log.i("ThumbLauncher", "sheet lift v=" + Math.round(v * density) + " scroll=" + Math.round(sheetScroll * density)
                        + " pull=" + Math.round(pull * density) + " y=" + Math.round(y * density) + " downY=" + Math.round(downY * density)
                        + " moves=" + moveCount + " gap=" + (e.getEventTime() - lastMoveTime));
                if (pull > 0f) {
                    // Let go of a sheet that was pulled down: far enough or fast enough and it closes.
                    if ((pull >= PULL_TO_CLOSE || (v > 700f && pull > 24f)) && host != null) {
                        host.closeMenu();
                    } else {
                        animatePull(0f);
                    }
                } else if (Math.abs(v) > 80f) {
                    // The scroller counts in pixels, as it does for every list on the phone: a
                    // flick carries exactly as far here as it does anywhere else.
                    flinging = K_SHEET;
                    flingFrames = 0;
                    scroller.fling(0, Math.round(sheetScroll * density), 0, Math.round(-v * density), 0, 0, 0,
                            Math.round(grid.maxScroll() * density));
                    postInvalidateOnAnimation();
                } else {
                    logSheet("drag");
                }
            } else if (k == K_COLUMN && tracker != null && !sideLock) {
                tracker.computeCurrentVelocity(1000);
                float v = tracker.getYVelocity() / density / m.scale;
                if (Math.abs(v) > 80f) {
                    flinging = K_COLUMN;
                    float px = density * m.scale;
                    scroller.fling(0, Math.round(scroll * px), 0, Math.round(v * px), 0, 0, 0,
                            Math.round(ColumnMath.maxScroll(column.size()) * px));
                    postInvalidateOnAnimation();
                }
            } else if (k == K_WHEEL && Math.abs(angleSpeed) > 25f) {
                flinging = K_WHEEL;
                scroller.fling(Math.round(rot * 100f), 0, Math.round(angleSpeed * 100f), 0,
                        Math.round(FanMath.rotMin(alpha.size()) * 100f), 0, 0, 0);
                postInvalidateOnAnimation();
            }
            recycleTracker();
            return;
        }
        recycleTracker();
        if (host == null) return;

        if (k == K_EMPTY) {
            if (open >= 1f && !always && CLOUD.equals(layout)) {
                // A tap beside an open sheet puts it away, as with any sheet.
                host.closeMenu();
            } else {
                tapOnNothing(e, x, y);
            }
            return;
        }
        if (k == K_COLUMN && letter != null && chipRect.contains(downX, downY)) {
            setLetter(null);
            return;
        }
        if (k == K_SHEET && pull > 0f) {
            animatePull(0f);
            return;
        }
        AppEntry hit = hitAt(downX, downY);
        if (hit != null) {
            host.open(hit, boundsOf(hit));
        } else if (k != K_SHEET) {
            tapOnNothing(e, x, y);
        }
    }

    private void barTap(float x, float y) {
        Bar plan = plan();
        int target = Bar.target(m, plan.pill, x, y);
        if (target != barTarget || target == Bar.NONE) return;
        if (target == Bar.FAR) {
            if (plan.far == Bar.FAR_CLOSE) {
                host.closeMenu();
            } else {
                host.widgets();
            }
        } else if (target == Bar.SEARCH) {
            host.search();
        } else if (target == Bar.APPS) {
            host.toggleMenu();
        } else if (target == Bar.CHIPS) {
            int chip = bar.chipAt(x);
            String id = chip == barChip ? bar.idAt(chip) : null;
            if (id != null && !id.equals(bar.selected())) host.tabPicked(id);
        }
    }

    /** A tap that hit nothing; two of them close together are a double tap. */
    private void tapOnNothing(MotionEvent e, float x, float y) {
        long now = e.getEventTime();
        if (Swipe.isDoubleTap(lastTapTime, lastTapX, lastTapY, now, x, y)) {
            lastTapTime = 0L;
            host.gesture(G_DOUBLE);
        } else {
            lastTapTime = now;
            lastTapX = x;
            lastTapY = y;
        }
    }

    private void onCancel() {
        removeCallbacks(hold);
        if (kind == K_SHEET && pull > 0f) animatePull(0f);
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        railPicked = -1;
        chipsScrolling = false;
        bar.pressed = Bar.NONE;
        bar.pressedChip = -1;
        dropLift();
        recycleTracker();
        invalidate();
    }

    /** A finger has rested in one place: an app or a folder shows its menu; empty space is a gesture of its own. */
    private void onHold() {
        if (moved || host == null) return;
        if (kind != K_SHEET && kind != K_FAN && kind != K_WHEEL && kind != K_COLUMN && kind != K_EMPTY
                && kind != K_HOME) {
            return;
        }
        Object hit = pressed;
        int was = kind;
        // A finger resting on the sheet between two apps is still a finger that may scroll it.
        if (was == K_SHEET && !(hit instanceof AppEntry)) return;
        kind = K_NONE;
        pressed = null;
        recycleTracker();
        invalidate();
        if (hit instanceof AppEntry) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            AppEntry app = (AppEntry) hit;
            int place = was == K_HOME ? home.indexOf(app) : -1;
            if (place >= 0 && place < homeCount()) {
                // On the home screen the finger may stay down and carry the app to another place.
                kind = K_LIFT;
                lifted = app;
                carrying = false;
                liftFrom = place;
                liftOver = place;
                liftX = downX;
                liftY = downY;
            }
            host.appMenu(app);
        } else {
            // No buzz here: the hold may be set to do nothing, and then nothing should be felt either.
            host.gesture(G_HOLD);
        }
    }

    // ---- carrying an app to another place of the home screen ------------------------------------------

    private void carry(float x, float y) {
        if (lifted == null) return;
        if (!carrying) {
            if (Math.hypot(x - downX, y - downY) <= Math.max(slop, CARRY_SLOP)) return;
            carrying = true;
            moved = true;
            if (host != null) host.carryStarted();
        }
        liftX = x;
        liftY = y;
        int over = homeNear(x, y);
        if (over < 0) over = liftFrom;
        if (over != liftOver) {
            liftOver = over;
            if (over != liftFrom) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            startSettle();
        }
        invalidate();
    }

    private void startSettle() {
        if (settleAnimator != null) settleAnimator.cancel();
        settle = 0f;
        settleAnimator = ValueAnimator.ofFloat(0f, 1f);
        settleAnimator.setDuration(150);
        settleAnimator.setInterpolator(new DecelerateInterpolator());
        settleAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                settle = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        settleAnimator.start();
    }

    private void dropLift() {
        if (settleAnimator != null) settleAnimator.cancel();
        settle = 1f;
        lifted = null;
        carrying = false;
        liftFrom = -1;
        liftOver = -1;
    }

    // ---- the sheet's rail, the Fan's rim ------------------------------------------------------------------

    private void pickRail(int index) {
        if (grid == null || index < 0 || index >= letterStart.size() || index == railPicked) return;
        railPicked = index;
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        sheetScroll = grid.scrollFor(letterStart.get(index));
        invalidate();
    }

    /** Where the rows came to rest after a finger moved them, in pixels. The emulator check reads it. */
    private void logSheet(String how) {
        if (grid == null) return;
        Log.i("ThumbLauncher", "sheet " + how + " scroll=" + Math.round(sheetScroll * density)
                + " max=" + Math.round(grid.maxScroll() * density)
                + " first=" + grid.firstVisible(sheetScroll) + " last=" + grid.lastVisible(sheetScroll));
    }

    private void animatePull(float target) {
        if (pullAnimator != null) pullAnimator.cancel();
        pullAnimator = ValueAnimator.ofFloat(pull, target);
        pullAnimator.setDuration(160);
        pullAnimator.setInterpolator(new DecelerateInterpolator());
        pullAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                pull = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        pullAnimator.start();
    }

    private void pickRim(int index, boolean animate) {
        if (index < 0 || index >= letterStart.size()) return;
        if (index == rimPicked && !animate) return;
        if (index != rimPicked) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        rimPicked = index;
        float target = FanMath.rotFor(letterStart.get(index), alpha.size());
        if (animate) {
            animateRot(target);
        } else {
            if (rotAnimator != null) rotAnimator.cancel();
            rot = target;
        }
        invalidate();
    }

    private void animateRot(float target) {
        if (rotAnimator != null) rotAnimator.cancel();
        rotAnimator = ValueAnimator.ofFloat(rot, target);
        rotAnimator.setDuration(180);
        rotAnimator.setInterpolator(new DecelerateInterpolator());
        rotAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                rot = (Float) a.getAnimatedValue();
                invalidate();
            }
        });
        rotAnimator.start();
    }

    private void stopMotion() {
        if (flinging != 0) {
            scroller.forceFinished(true);
            flinging = 0;
        }
        if (rotAnimator != null) rotAnimator.cancel();
        if (pullAnimator != null) pullAnimator.cancel();
    }

    private void recycleTracker() {
        if (tracker != null) {
            tracker.recycle();
            tracker = null;
        }
    }

    @Override
    public void computeScroll() {
        if (flinging == 0) return;
        if (!scroller.computeScrollOffset()) {
            if (flinging == K_SHEET) logSheet("fling");
            flinging = 0;
            return;
        }
        if (flinging == K_SHEET && flingFrames < 3) {
            flingFrames++;
            Log.i("ThumbLauncher", "sheet flinging y=" + scroller.getCurrY() + " final=" + scroller.getFinalY()
                    + " v=" + Math.round(scroller.getCurrVelocity()));
        }
        if (flinging == K_COLUMN) {
            scroll = ColumnMath.clampScroll(scroller.getCurrY() / (density * m.scale), column.size());
        } else if (flinging == K_SHEET) {
            sheetScroll = grid == null ? 0f : grid.clamp(scroller.getCurrY() / density);
        } else {
            rot = FanMath.clampRot(scroller.getCurrX() / 100f, alpha.size());
        }
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(hold);
        stopMotion();
        if (swapAnimator != null) swapAnimator.cancel();
        if (settleAnimator != null) settleAnimator.cancel();
        recycleTracker();
    }
}
