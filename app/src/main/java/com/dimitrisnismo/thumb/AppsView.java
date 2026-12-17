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
import com.dimitrisnismo.thumb.core.Swipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The app zone: everything under the widget dock. At rest it shows the home screen's few apps
 * around the thumb and the bar along the bottom. Opened (the Apps button, or a swipe up) it
 * shows every app, in one of three layouts: Cloud, Fan or Column. All positions are worked out
 * in the design's artboard units and mapped to the screen by {@link Metrics}.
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

        void settings();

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
    private static final int K_CLOUD = 2;
    private static final int K_FAN = 3;
    private static final int K_WHEEL = 4;
    private static final int K_RIM = 5;
    private static final int K_STRIP = 6;
    private static final int K_COLUMN = 7;
    private static final int K_EMPTY = 8;
    private static final int K_HOME = 9;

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
    private final TextPaint label = Ui.text(Ui.medium(), Paint.Align.CENTER);
    private final TextPaint name = Ui.text(Ui.medium(), Paint.Align.LEFT);
    private final TextPaint strong = Ui.text(Ui.bold(), Paint.Align.CENTER);
    private final TextPaint strongLeft = Ui.text(Ui.bold(), Paint.Align.LEFT);
    private final RectF rect = new RectF();
    private final RectF chipRect = new RectF();
    private final Path reachPath = new Path();
    private final BarUi bar;

    private Host host;
    private Metrics m;
    private String layout = CLOUD;
    private boolean showReach = true;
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
    /** Which side the new tab's apps slide in from: +1 the right, -1 the left, 0 they only fade in. */
    private int slideDir;
    private int nextSlide;

    private float[][] slots = new float[0][];
    private float[] panLimits = {-40f, 130f, -10f, 250f};
    private float bloomFar = 500f;
    private float panX;
    private float panY;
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
    private float pan0x;
    private float pan0y;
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
        rebuildCloud();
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
        rebuildCloud();
        rot = fadeIn ? 0f : FanMath.clampRot(rot, alpha.size());
        if (fadeIn) {
            stopMotion();
            panX = 0f;
            panY = 0f;
            scroll = 0f;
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
                panX = 0f;
                panY = 0f;
                rot = 0f;
                scroll = 0f;
                letter = null;
            }
            rebuildColumn();
        }
        invalidate();
    }

    float open() {
        return open;
    }

    /** Back to the resting state: nothing dragged, scrolled, spun or filtered. */
    void resetTransient() {
        stopMotion();
        removeCallbacks(hold);
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        chipsScrolling = false;
        bar.pressed = Bar.NONE;
        bar.pressedChip = -1;
        panX = 0f;
        panY = 0f;
        rot = 0f;
        scroll = 0f;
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

    private void rebuildCloud() {
        if (m == null) return;
        float h1 = m.ax(m.handleLeft());
        float h2 = m.ax(m.handleRight());
        CloudSlots.Zone zone = new CloudSlots.Zone(m.ax(0f), m.ay(m.clipTop), m.ax(m.w), m.ay(m.barTop - 10f),
                new float[] {Math.min(h1, h2), m.ay(m.handleTop), Math.max(h1, h2), m.ay(m.handleBottom)});
        slots = CloudSlots.build(Math.max(ranked.size(), home.size()), zone);
        panLimits = CloudSlots.panLimits(slots);
        panX = Ui.clamp(panX, panLimits[0], panLimits[1]);
        panY = Ui.clamp(panY, panLimits[2], panLimits[3]);
        // The opening spreads over the bubbles that are on the screen; the rest are already there when dragged in.
        float far = 200f;
        for (float[] s : slots) {
            if (s[0] >= zone.left && s[1] >= zone.top) far = Math.max(far, FanMath.dist(s[0], s[1]));
        }
        bloomFar = far;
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

    /** How far something at this distance from the hinge has appeared while the menu opens. */
    private float appear(float dist) {
        if (open >= 1f) return 1f;
        return Bloom.item(open, Bloom.delay(dist, 150f, bloomFar));
    }

    @Override
    protected void onDraw(Canvas c) {
        if (m == null) return;
        c.save();
        c.scale(density, density);
        c.save();
        c.clipRect(0f, m.clipTop, m.w, m.h);
        if (showReach) c.drawPath(reachPath, reach);
        if (FAN.equals(layout)) {
            // The arcs are whole circles; they stop at the bar.
            c.save();
            c.clipRect(0f, m.clipTop, m.w, cloudBottom());
            drawFan(c);
            c.restore();
        } else if (COLUMN.equals(layout)) {
            drawColumn(c);
        } else {
            // A dragged cloud never runs under the bar or the navigation bar.
            c.clipRect(0f, m.clipTop, m.w, cloudBottom());
            drawCloud(c);
        }
        if (open <= 0f && home.isEmpty() && !ranked.isEmpty()) drawEmptyHint(c);
        c.restore();
        bar.draw(c, plan(), barAlpha());
        c.restore();
    }

    private float cloudBottom() {
        return m.barTop - 4f;
    }

    private void drawEmptyHint(Canvas c) {
        label.setTextSize(13f);
        label.setColor(Ui.TEXT_2);
        float cy = m.y(CloudSlots.COMFORT_Y + 60f);
        c.drawText(Ui.fit(emptyHint, label, m.w - 48f), m.w / 2f, Ui.baseline(label, cy), label);
    }

    private void drawIcon(Canvas c, AppEntry app, float cx, float cy, float size, float alphaValue) {
        if (app.icon == null) return;
        float half = size / 2f;
        rect.set(cx - half, cy - half, cx + half, cy + half);
        bitmap.setAlpha(Math.round(255f * Ui.clamp(alphaValue, 0f, 1f)));
        c.drawBitmap(app.icon, null, rect, bitmap);
    }

    private void drawCloud(Canvas c) {
        List<AppEntry> list = placed();
        boolean menu = open > 0f;
        int n = Math.min(list.size(), menu ? slots.length : CloudSlots.HOME);
        int still = menu ? lead : n;
        for (int i = n - 1; i >= 0; i--) {
            float[] s = slots[i];
            float p = i < still ? 1f : appear(FanMath.dist(s[0], s[1])) * swap;
            if (p <= 0f) continue;
            drawBubble(c, list.get(i), s[0] + panX, s[1] + panY, s[2], p, i < still ? 0f : slide());
        }
    }

    /** How far, in dp, a new tab's apps still have to slide to reach their places. */
    private float slide() {
        return slideDir * (1f - swap) * 34f;
    }

    /** One bubble. {@code p} is how far it has appeared: it grows out from near the thumb. */
    private void drawBubble(Canvas c, AppEntry app, float ax, float ay, float d, float p, float shift) {
        float bx = ax + (CloudSlots.COMFORT_X - ax) * 0.16f * (1f - p);
        float by = ay + (CloudSlots.COMFORT_Y - ay) * 0.16f * (1f - p);
        float cx = m.x(bx) + shift;
        float cy = m.y(by);
        float grow = 0.6f + 0.4f * p;
        float r = d * m.scale / 2f;
        if (cx + r < 0f || cx - r > m.w || cy + r < m.clipTop || cy - r > cloudBottom()) return;
        boolean inReach = FanMath.dist(ax, ay) <= Metrics.REACH;
        float a = (inReach ? 1f : 0.5f) * p;
        boolean top = d >= 96f;
        boolean down = pressed == app;
        float pr = down ? r * 0.94f : r;

        c.save();
        if (grow < 1f) {
            c.translate(cx, cy);
            c.scale(grow, grow);
            c.translate(-cx, -cy);
        }
        fill.setColor(Ui.fade(down ? 0xFF303947 : top ? 0xFF242B36 : 0xFF1D232C, a));
        line.setColor(Ui.fade(top ? 0xFF3F4856 : 0xFF2A313C, a));
        line.setStrokeWidth(1f);
        c.drawCircle(cx, cy, pr, fill);
        c.drawCircle(cx, cy, pr - 0.5f, line);

        boolean named = d >= 76f;
        float icon = (named ? 0.42f : d >= 60f ? 0.6f : 0.66f) * d * m.scale;
        if (!named) {
            drawIcon(c, app, cx, cy, icon, a);
        } else {
            float gap = 4f * m.scale;
            float textH = 14f * m.scale;
            float topY = cy - (icon + gap + textH) / 2f;
            drawIcon(c, app, cx, topY + icon / 2f, icon, a);
            label.setTextSize((top ? 12.5f : 11.5f) * m.scale);
            label.setColor(Ui.fade(Ui.TEXT_2, a));
            String text = Ui.fit(app.label, label, (d - 18f) * m.scale);
            c.drawText(text, cx, Ui.baseline(label, topY + icon + gap + textH / 2f), label);
        }
        c.restore();
    }

    private void drawTile(Canvas c, float cx, float cy, float size, float radius, int fillColor, int lineColor, float a) {
        float half = size * m.scale / 2f;
        float rr = radius * m.scale;
        rect.set(cx - half, cy - half, cx + half, cy + half);
        fill.setColor(Ui.fade(fillColor, a));
        c.drawRoundRect(rect, rr, rr, fill);
        line.setColor(Ui.fade(lineColor, a));
        line.setStrokeWidth(1f);
        rect.inset(0.5f, 0.5f);
        c.drawRoundRect(rect, rr, rr, line);
    }

    private void drawFan(Canvas c) {
        float hx = m.hingeX();
        float hy = m.hingeY();
        float wheelShow = open >= 1f ? 1f : Bloom.ease(open);
        line.setStrokeWidth(1.25f);
        line.setColor(0xFF262D38);
        c.drawCircle(hx, hy, FanMath.R_INNER * m.scale, line);
        line.setColor(0xFF333B47);
        c.drawCircle(hx, hy, FanMath.R_FAVS * m.scale, line);

        if (wheelShow > 0f) {
            line.setColor(Ui.fade(0xFF262D38, wheelShow));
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
                drawTile(c, cx, cy, FanMath.WHEEL_SIZE, 18f, down ? 0xFF2B3340 : 0xFF1A2029, 0xFF2A313C, a);
                drawIcon(c, app, cx, cy, 32f * m.scale, a);
                if (edge >= 0.8f) {
                    label.setColor(Ui.fade(Ui.TEXT_3, a));
                    // No wider than the tile, so a long name never runs under the next app on the arc.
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
            AppEntry app = list.get(rank);
            float cx = m.x(at[0]) + (rank < still ? 0f : slide());
            float cy = m.y(at[1]);
            boolean big = at[2] >= FanMath.FAV_SIZE;
            drawTile(c, cx, cy, at[2] * (0.7f + 0.3f * p), big ? 20f : 17f,
                    pressed == app ? 0xFF303947 : 0xFF232A35, 0xFF3F4856, p);
            drawIcon(c, app, cx, cy, (big ? 36f : 30f) * m.scale * (0.7f + 0.3f * p), p);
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
            AppEntry app = column.get(k);
            float top = m.y(topArt);
            float bottom = m.y(topArt + ColumnMath.ROW_H);
            float shift = k < still ? 0f : slide();
            rect.set(left + shift, top, right + shift, bottom);
            fill.setColor(Ui.fade(pressed == app ? 0xFF222933 : Ui.CARD, a * 0.94f));
            c.drawRoundRect(rect, 20f * s, 20f * s, fill);
            line.setStrokeWidth(1f);
            line.setColor(Ui.fade(Ui.ROW_LINE, a));
            rect.inset(0.5f, 0.5f);
            c.drawRoundRect(rect, 20f * s, 20f * s, line);

            float cy = (top + bottom) / 2f;
            float chip = 42f * s;
            float chipLeft = left + shift + 10f * s;
            rect.set(chipLeft, cy - chip / 2f, chipLeft + chip, cy + chip / 2f);
            fill.setColor(Ui.fade(0xFF222A35, a));
            c.drawRoundRect(rect, 14f * s, 14f * s, fill);
            line.setColor(Ui.fade(0xFF323B48, a));
            rect.inset(0.5f, 0.5f);
            c.drawRoundRect(rect, 14f * s, 14f * s, line);
            drawIcon(c, app, chipLeft + chip / 2f, cy, 30f * s, a);

            float textLeft = chipLeft + chip + 14f * s;
            name.setTextSize(18f * s);
            name.setColor(Ui.fade(Ui.TEXT, a));
            c.drawText(Ui.fit(app.label, name, right + shift - 16f * s - textLeft), textLeft, Ui.baseline(name, cy), name);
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

    private AppEntry cloudHit(float ax, float ay) {
        List<AppEntry> list = placed();
        int n = Math.min(list.size(), open > 0f ? slots.length : CloudSlots.HOME);
        for (int i = 0; i < n; i++) {
            float[] b = slots[i];
            // Small bubbles get a slightly larger target than they look.
            float r = Math.max(b[2] / 2f, 23f);
            if (Math.hypot(ax - b[0] - panX, ay - b[1] - panY) <= r) return list.get(i);
        }
        return null;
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

    private AppEntry hitAt(float ax, float ay) {
        if (FAN.equals(layout)) return fanHit(ax, ay);
        if (COLUMN.equals(layout)) return columnHit(ax, ay);
        return cloudHit(ax, ay);
    }

    /** Screen rectangle of whatever shows this app, for the opening animation. */
    private Rect boundsOf(AppEntry app) {
        float cx = downX;
        float cy = downY;
        float half = 24f;
        int i = placed().indexOf(app);
        if (CLOUD.equals(layout)) {
            if (i >= 0 && i < slots.length) {
                cx = m.x(slots[i][0] + panX);
                cy = m.y(slots[i][1] + panY);
                half = slots[i][2] * m.scale / 2f;
            }
        } else if (FAN.equals(layout) && i >= 0 && i < FanMath.HOME
                && FanMath.dist(downAx, downAy) < FanMath.R_WHEEL - FanMath.WHEEL_SIZE / 2f - 6f) {
            float[] at = FanMath.home(i);
            cx = m.x(at[0]);
            cy = m.y(at[1]);
            half = at[2] * m.scale / 2f;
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
        chipsScrolling = false;
        bar.pressed = Bar.NONE;
        bar.pressedChip = -1;
        barChip = -1;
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
            pressed = hitAt(ax, ay);
            postDelayed(hold, holdMs);
        } else if (open < 1f) {
            kind = K_NONE;
        } else if (CLOUD.equals(layout)) {
            kind = K_CLOUD;
            pan0x = panX;
            pan0y = panY;
            pressed = cloudHit(ax, ay);
            postDelayed(hold, holdMs);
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
        } else if (kind == K_CLOUD) {
            if (startedSideways(dx, dy)) {
                tabSwipe(dx, dy);
            } else {
                panX = Ui.clamp(pan0x + ax - downAx, panLimits[0], panLimits[1]);
                panY = Ui.clamp(pan0y + ay - downAy, panLimits[2], panLimits[3]);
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
        // A quick flick can lift before any of its moves was long enough; judge it by where it ended.
        if (moved && !fired && !chipsScrolling) {
            float dx = x - downX;
            float dy = y - downY;
            if (kind == K_BAR) {
                swipe(dx, dy, true);
            } else if (kind == K_HOME || kind == K_EMPTY) {
                swipe(dx, dy, false);
            } else if (kind == K_FAN || ((kind == K_CLOUD || kind == K_COLUMN) && sideLock)) {
                tabSwipe(dx, dy);
            }
        }
        int k = kind;
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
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
        if (k == K_NONE || k == K_RIM) return;
        if (moved) {
            if (k == K_COLUMN && tracker != null && !sideLock) {
                tracker.computeCurrentVelocity(1000);
                float v = tracker.getYVelocity() / density / m.scale;
                if (Math.abs(v) > 80f) {
                    flinging = K_COLUMN;
                    scroller.fling(0, Math.round(scroll), 0, Math.round(v), 0, 0, 0,
                            Math.round(ColumnMath.maxScroll(column.size())));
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
            tapOnNothing(e, x, y);
            return;
        }
        if (k == K_COLUMN && letter != null && chipRect.contains(downX, downY)) {
            setLetter(null);
            return;
        }
        AppEntry hit = hitAt(downAx, downAy);
        if (hit != null) {
            host.open(hit, boundsOf(hit));
        } else {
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
                host.settings();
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
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        chipsScrolling = false;
        bar.pressed = Bar.NONE;
        bar.pressedChip = -1;
        recycleTracker();
        invalidate();
    }

    /** A finger has rested in one place: an app or a folder shows its menu; empty space is a gesture of its own. */
    private void onHold() {
        if (moved || host == null) return;
        if (kind != K_CLOUD && kind != K_FAN && kind != K_WHEEL && kind != K_COLUMN && kind != K_EMPTY
                && kind != K_HOME) {
            return;
        }
        Object hit = pressed;
        kind = K_NONE;
        pressed = null;
        recycleTracker();
        invalidate();
        if (hit instanceof AppEntry) {
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            host.appMenu((AppEntry) hit);
        } else {
            // No buzz here: the hold may be set to do nothing, and then nothing should be felt either.
            host.gesture(G_HOLD);
        }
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
            flinging = 0;
            return;
        }
        if (flinging == K_COLUMN) {
            scroll = ColumnMath.clampScroll(scroller.getCurrY(), column.size());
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
        recycleTracker();
    }
}
