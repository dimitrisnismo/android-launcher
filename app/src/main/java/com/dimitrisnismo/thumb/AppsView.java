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

import com.dimitrisnismo.thumb.core.CloudSlots;
import com.dimitrisnismo.thumb.core.ColumnMath;
import com.dimitrisnismo.thumb.core.FanMath;
import com.dimitrisnismo.thumb.core.Metrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The app zone: everything under the widget dock. It draws one of three layouts (Cloud, Fan,
 * Column) around the thumb's hinge and handles their gestures. All positions are worked out in
 * the design's artboard units and mapped to the screen by {@link Metrics}.
 */
final class AppsView extends View {
    interface Host {
        void open(AppEntry app, Rect fromPx);

        void appMenu(AppEntry app);

        void optionsMenu();

        void search();

        void notifications();

        void systemSettings();

        void layoutPicked(String layout);
    }

    static final String CLOUD = "cloud";
    static final String FAN = "fan";
    static final String COLUMN = "column";
    private static final String[] LAYOUTS = {CLOUD, FAN, COLUMN};

    private static final int K_NONE = 0;
    private static final int K_SWITCH = 1;
    private static final int K_CLOUD = 2;
    private static final int K_FAN = 3;
    private static final int K_WHEEL = 4;
    private static final int K_RIM = 5;
    private static final int K_STRIP = 6;
    private static final int K_COLUMN = 7;
    private static final int K_EMPTY = 8;

    private static final int[] TOOL_GLYPHS = {Glyphs.SEARCH, Glyphs.BELL, Glyphs.SLIDERS, Glyphs.MORE};

    /** Stands for the search bubble when something is pressed or hit. */
    private static final Object SEARCH = new Object();

    private final float density;
    private final float slop;
    private final int holdMs;
    private final String[] layoutLabels;
    private final String[] captions;
    private final String chipAll;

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

    private Host host;
    private Metrics m;
    private String layout = CLOUD;
    private boolean showReach = true;

    private List<AppEntry> ranked = Collections.emptyList();
    private List<AppEntry> alpha = Collections.emptyList();
    private final List<String> letters = new ArrayList<>();
    /** For each letter, the index in {@link #alpha} of its first app. */
    private final List<Integer> letterStart = new ArrayList<>();
    private List<AppEntry> column = Collections.emptyList();
    private boolean[] lit = new boolean[0];
    private String chipHead = "";

    private float[][] slots = new float[0][];
    private float[] panLimits = {-40f, 130f, -10f, 250f};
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
    private float pan0x;
    private float pan0y;
    private float rot0;
    private float angle0;
    private float scroll0;
    private String letterBefore;
    private int segment;
    private Object pressed;
    private boolean scrubbing;
    private float scrubAy;
    private int rimPicked = -1;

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
        layoutLabels = new String[] {
            res.getString(R.string.layout_cloud), res.getString(R.string.layout_fan), res.getString(R.string.layout_column)
        };
        Locale locale = Locale.getDefault();
        captions = new String[] {
            res.getString(R.string.caption_tools).toUpperCase(locale),
            res.getString(R.string.caption_favs).toUpperCase(locale),
            res.getString(R.string.caption_all).toUpperCase(locale)
        };
        chipAll = res.getString(R.string.chip_all);
        reach.setColor(Ui.fade(Ui.ACCENT, 0.5f));
        reach.setPathEffect(new DashPathEffect(new float[] {2f, 7f}, 0f));
        strong.setLetterSpacing(0.02f);
        setHapticFeedbackEnabled(true);
    }

    // ---- state set from outside -----------------------------------------------------------------

    void setHost(Host h) {
        host = h;
    }

    void setMetrics(Metrics metrics) {
        m = metrics;
        reachPath.rewind();
        reachPath.addCircle(m.hingeX(), m.hingeY(), Metrics.REACH * m.scale, Path.Direction.CW);
        rebuildCloud();
        invalidate();
    }

    void setApps(List<AppEntry> rankedApps, List<AppEntry> alphaApps) {
        ranked = rankedApps;
        alpha = alphaApps;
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
        rebuildColumn();
        rebuildCloud();
        rot = FanMath.clampRot(rot, alpha.size());
        invalidate();
    }

    void setLayout(String value) {
        layout = FAN.equals(value) ? FAN : COLUMN.equals(value) ? COLUMN : CLOUD;
        resetTransient();
    }

    String layout() {
        return layout;
    }

    void setShowReach(boolean show) {
        showReach = show;
        invalidate();
    }

    /** Back to the resting state: nothing dragged, scrolled, spun or filtered. */
    void resetTransient() {
        stopMotion();
        removeCallbacks(hold);
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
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
        CloudSlots.Zone zone = new CloudSlots.Zone(m.ax(0f), m.ay(m.clipTop), m.ax(m.w), m.ay(m.switchTop - 10f),
                new float[] {Math.min(h1, h2), m.ay(m.handleTop), Math.max(h1, h2), m.ay(m.handleBottom)});
        slots = CloudSlots.build(ranked.size(), zone);
        panLimits = CloudSlots.panLimits(slots);
        panX = Ui.clamp(panX, panLimits[0], panLimits[1]);
        panY = Ui.clamp(panY, panLimits[2], panLimits[3]);
    }

    private void rebuildColumn() {
        if (letter == null) {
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

    // ---- drawing ------------------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas c) {
        if (m == null) return;
        c.save();
        c.scale(density, density);
        c.save();
        c.clipRect(0f, m.clipTop, m.w, m.h);
        if (showReach) c.drawPath(reachPath, reach);
        if (FAN.equals(layout)) {
            drawFan(c);
        } else if (COLUMN.equals(layout)) {
            drawColumn(c);
        } else {
            // A dragged cloud never runs under the layout switch or the navigation bar.
            c.clipRect(0f, m.clipTop, m.w, cloudBottom());
            drawCloud(c);
        }
        c.restore();
        drawSwitch(c);
        c.restore();
    }

    private float cloudBottom() {
        return m.switchTop - 4f;
    }

    private void drawIcon(Canvas c, AppEntry app, float cx, float cy, float size, float alphaValue) {
        if (app.icon == null) return;
        float half = size / 2f;
        rect.set(cx - half, cy - half, cx + half, cy + half);
        bitmap.setAlpha(Math.round(255f * alphaValue));
        c.drawBitmap(app.icon, null, rect, bitmap);
    }

    private void drawCloud(Canvas c) {
        int n = Math.min(ranked.size(), slots.length);
        for (int i = n - 1; i >= 0; i--) {
            float[] s = slots[i];
            drawBubble(c, ranked.get(i), s[0] + panX, s[1] + panY, s[2]);
        }
        float[] s = CloudSlots.search();
        drawBubble(c, null, s[0] + panX, s[1] + panY, s[2]);
    }

    /** One bubble; {@code app == null} draws the search bubble. */
    private void drawBubble(Canvas c, AppEntry app, float ax, float ay, float d) {
        float cx = m.x(ax);
        float cy = m.y(ay);
        float r = d * m.scale / 2f;
        if (cx + r < 0f || cx - r > m.w || cy + r < m.clipTop || cy - r > cloudBottom()) return;
        boolean inReach = FanMath.dist(ax, ay) <= Metrics.REACH;
        float a = inReach ? 1f : 0.5f;
        boolean top = d >= 96f;
        boolean down = app == null ? pressed == SEARCH : pressed == app;
        float pr = down ? r * 0.94f : r;

        if (app == null) {
            fill.setColor(down ? 0xFF1B2029 : Ui.BG);
            line.setColor(Ui.fade(Ui.ACCENT, a));
        } else {
            fill.setColor(Ui.fade(down ? 0xFF303947 : top ? 0xFF242B36 : 0xFF1D232C, a));
            line.setColor(Ui.fade(top ? 0xFF3F4856 : 0xFF2A313C, a));
        }
        line.setStrokeWidth(1f);
        c.drawCircle(cx, cy, pr, fill);
        c.drawCircle(cx, cy, pr - 0.5f, line);
        if (app == null) {
            Glyphs.draw(c, Glyphs.SEARCH, cx, cy, d * 0.42f * m.scale, Ui.fade(Ui.ACCENT, a), 1.75f);
            return;
        }

        boolean named = d >= 76f;
        float icon = (named ? 0.42f : d >= 60f ? 0.6f : 0.66f) * d * m.scale;
        if (!named) {
            drawIcon(c, app, cx, cy, icon, a);
            return;
        }
        float gap = 4f * m.scale;
        float textH = 14f * m.scale;
        float topY = cy - (icon + gap + textH) / 2f;
        drawIcon(c, app, cx, topY + icon / 2f, icon, a);
        label.setTextSize((top ? 12.5f : 11.5f) * m.scale);
        label.setColor(Ui.fade(Ui.TEXT_2, a));
        String text = Ui.fit(app.label, label, (d - 18f) * m.scale);
        c.drawText(text, cx, Ui.baseline(label, topY + icon + gap + textH / 2f), label);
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
        line.setStrokeWidth(1.25f);
        line.setColor(0xFF262D38);
        c.drawCircle(hx, hy, FanMath.R_TOOLS * m.scale, line);
        c.drawCircle(hx, hy, FanMath.R_WHEEL * m.scale, line);
        line.setColor(0xFF333B47);
        c.drawCircle(hx, hy, FanMath.R_FAVS * m.scale, line);

        // The wheel: every app from A to Z, the ones in view only.
        int n = alpha.size();
        int from = Math.max(0, (int) Math.ceil((FanMath.WHEEL_FROM - 104f - rot) / FanMath.STEP));
        int to = Math.min(n - 1, (int) Math.floor((FanMath.WHEEL_TO - 104f - rot) / FanMath.STEP));
        java.util.Arrays.fill(lit, false);
        label.setTextSize(9.5f * m.scale);
        for (int i = from; i <= to; i++) {
            float deg = FanMath.wheelDeg(i, rot);
            float a = FanMath.wheelAlpha(deg);
            if (a <= 0f) continue;
            AppEntry app = alpha.get(i);
            if (a >= 0.9f) {
                int li = letters.indexOf(app.initial);
                if (li >= 0) lit[li] = true;
            }
            float cx = m.x(FanMath.px(FanMath.R_WHEEL, deg));
            float cy = m.y(FanMath.py(FanMath.R_WHEEL, deg));
            boolean down = pressed == app;
            drawTile(c, cx, cy, FanMath.WHEEL_SIZE, 18f, down ? 0xFF2B3340 : 0xFF1A2029, 0xFF2A313C, a);
            drawIcon(c, app, cx, cy, 32f * m.scale, a);
            if (a >= 0.8f) {
                label.setColor(Ui.fade(Ui.MUTED, a));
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
            strong.setColor(picked ? Ui.ACCENT : lit[i] ? Ui.TEXT : Ui.DIM);
            c.drawText(letters.get(i), cx, Ui.baseline(strong, cy), strong);
        }

        // Favourites: the six most used, the top three in the middle of the arc.
        for (int i = 0; i < FanMath.FAVS; i++) {
            int rank = FanMath.favRank(i);
            if (rank >= ranked.size()) continue;
            AppEntry app = ranked.get(rank);
            float cx = m.x(FanMath.px(FanMath.R_FAVS, FanMath.favDeg(i)));
            float cy = m.y(FanMath.py(FanMath.R_FAVS, FanMath.favDeg(i)));
            drawTile(c, cx, cy, FanMath.FAV_SIZE, 20f, pressed == app ? 0xFF303947 : 0xFF232A35, 0xFF3F4856, 1f);
            drawIcon(c, app, cx, cy, 36f * m.scale, 1f);
        }

        // Tools, nearest the hinge.
        for (int i = 0; i < FanMath.TOOLS; i++) {
            float cx = m.x(FanMath.px(FanMath.R_TOOLS, FanMath.toolDeg(i)));
            float cy = m.y(FanMath.py(FanMath.R_TOOLS, FanMath.toolDeg(i)));
            boolean down = pressed instanceof Integer && (Integer) pressed == i;
            float r = FanMath.TOOL_SIZE * m.scale / 2f;
            fill.setColor(down ? 0xFF262D38 : Ui.CARD);
            c.drawCircle(cx, cy, r, fill);
            line.setStrokeWidth(1f);
            line.setColor(0xFF3A4250);
            c.drawCircle(cx, cy, r - 0.5f, line);
            Glyphs.draw(c, TOOL_GLYPHS[i], cx, cy, 22f * m.scale, Ui.TEXT_2, 1.75f);
        }

        drawCaption(c, captions[0], 293f, 818f);
        drawCaption(c, captions[1], 201f, 832f);
        drawCaption(c, captions[2], 109f, 848f);
    }

    private void drawCaption(Canvas c, String text, float ax, float ay) {
        strong.setTextSize(10f * m.scale);
        strong.setLetterSpacing(0.1f);
        float cx = m.x(ax);
        float cy = m.y(ay);
        float half = strong.measureText(text) / 2f + 6f * m.scale;
        // Keep the whole caption on the screen whichever hand it is drawn for.
        cx = Ui.clamp(cx, half + 2f, m.w - half - 2f);
        rect.set(cx - half, cy - 8f * m.scale, cx + half, cy + 8f * m.scale);
        fill.setColor(Ui.BG);
        c.drawRoundRect(rect, 6f * m.scale, 6f * m.scale, fill);
        strong.setColor(Ui.MUTED);
        c.drawText(text, cx, Ui.baseline(strong, cy), strong);
        strong.setLetterSpacing(0.02f);
    }

    private void drawColumn(Canvas c) {
        float winTop = m.y(ColumnMath.WIN_TOP);
        float winBottom = m.y(ColumnMath.WIN_BOTTOM);
        float left = Math.min(m.x(ColumnMath.ROW_LEFT), m.x(ColumnMath.ROW_LEFT + ColumnMath.ROW_W));
        float right = Math.max(m.x(ColumnMath.ROW_LEFT), m.x(ColumnMath.ROW_LEFT + ColumnMath.ROW_W));
        float s = m.scale;

        c.save();
        c.clipRect(0f, winTop, m.w, winBottom);
        int n = column.size();
        int from = Math.max(0, (int) Math.ceil((ColumnMath.FIRST_TOP + scroll - 870f) / ColumnMath.PITCH));
        int to = Math.min(n - 1, (int) Math.floor((ColumnMath.FIRST_TOP + scroll - 268f) / ColumnMath.PITCH));
        // With a long filtered list the "show all" chip stays at the top; rows stop short of it.
        boolean pinned = letter != null && n > 0
                && ColumnMath.rowTop(n - 1, scroll) - 36f < ColumnMath.WIN_TOP + 4f;
        if (pinned) {
            c.save();
            c.clipRect(0f, m.y(ColumnMath.WIN_TOP + 38f), m.w, winBottom);
        }
        name.setTextSize(18f * s);
        for (int k = from; k <= to; k++) {
            float topArt = ColumnMath.rowTop(k, scroll);
            float a = ColumnMath.rowAlpha(topArt);
            if (a <= 0f) continue;
            AppEntry app = column.get(k);
            float top = m.y(topArt);
            float bottom = m.y(topArt + ColumnMath.ROW_H);
            rect.set(left, top, right, bottom);
            fill.setColor(Ui.fade(pressed == app ? 0xFF222933 : Ui.CARD, a));
            c.drawRoundRect(rect, 20f * s, 20f * s, fill);
            line.setStrokeWidth(1f);
            line.setColor(Ui.fade(Ui.ROW_LINE, a));
            rect.inset(0.5f, 0.5f);
            c.drawRoundRect(rect, 20f * s, 20f * s, line);

            float cy = (top + bottom) / 2f;
            float chip = 42f * s;
            float chipLeft = left + 10f * s;
            rect.set(chipLeft, cy - chip / 2f, chipLeft + chip, cy + chip / 2f);
            fill.setColor(Ui.fade(0xFF222A35, a));
            c.drawRoundRect(rect, 14f * s, 14f * s, fill);
            line.setColor(Ui.fade(0xFF323B48, a));
            rect.inset(0.5f, 0.5f);
            c.drawRoundRect(rect, 14f * s, 14f * s, line);
            drawIcon(c, app, chipLeft + chip / 2f, cy, 30f * s, a);

            float textLeft = chipLeft + chip + 14f * s;
            name.setColor(Ui.fade(Ui.TEXT, a));
            c.drawText(Ui.fit(app.label, name, right - 16f * s - textLeft), textLeft, Ui.baseline(name, cy), name);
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

        // First letters, on the thumb's side.
        int count = letters.size();
        float pitch = ColumnMath.stripPitch(count);
        float stripTop = ColumnMath.stripTop(count);
        float cx = m.x(ColumnMath.STRIP_CENTER);
        for (int i = 0; i < count; i++) {
            boolean on = letters.get(i).equals(letter);
            strong.setTextSize((on ? 15f : pitch < 22f ? 10f : 11f) * s);
            strong.setColor(on ? Ui.ACCENT : Ui.MUTED);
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

    private void drawSwitch(Canvas c) {
        rect.set(m.switchLeft, m.switchTop, m.switchLeft + m.switchW, m.switchTop + m.switchH);
        fill.setColor(Ui.CARD);
        c.drawRoundRect(rect, 18f, 18f, fill);
        line.setStrokeWidth(1f);
        line.setColor(Ui.CARD_LINE);
        rect.inset(0.5f, 0.5f);
        c.drawRoundRect(rect, 18f, 18f, line);

        float segW = (m.switchW - 6f - 4f) / 3f;
        strong.setTextSize(12.5f);
        float cy = m.switchTop + m.switchH / 2f;
        for (int i = 0; i < 3; i++) {
            float l = m.switchLeft + 3f + i * (segW + 2f);
            boolean on = LAYOUTS[i].equals(layout);
            if (on) {
                rect.set(l, m.switchTop + 3f, l + segW, m.switchTop + m.switchH - 3f);
                fill.setColor(Ui.ACCENT);
                c.drawRoundRect(rect, 15f, 15f, fill);
            }
            strong.setColor(on ? Ui.BG : Ui.TEXT_2);
            c.drawText(Ui.fit(layoutLabels[i], strong, segW - 6f), l + segW / 2f, Ui.baseline(strong, cy), strong);
        }
    }

    // ---- what is under a finger ------------------------------------------------------------------------

    private int segmentAt(float x, float y) {
        if (x < m.switchLeft || x > m.switchLeft + m.switchW) return -1;
        // A little taller than it looks, so it is easy to hit.
        if (y < m.switchTop - 6f || y > m.switchTop + m.switchH + 8f) return -1;
        return Math.max(0, Math.min(2, (int) ((x - m.switchLeft) / (m.switchW / 3f))));
    }

    private Object cloudHit(float ax, float ay) {
        float[] s = CloudSlots.search();
        if (Math.hypot(ax - s[0] - panX, ay - s[1] - panY) <= s[2] / 2f) return SEARCH;
        int n = Math.min(ranked.size(), slots.length);
        for (int i = 0; i < n; i++) {
            float[] b = slots[i];
            // Small bubbles get a slightly larger target than they look.
            float r = Math.max(b[2] / 2f, 23f);
            if (Math.hypot(ax - b[0] - panX, ay - b[1] - panY) <= r) return ranked.get(i);
        }
        return null;
    }

    private Object fanHit(float ax, float ay) {
        for (int i = 0; i < FanMath.TOOLS; i++) {
            if (Math.hypot(ax - FanMath.px(FanMath.R_TOOLS, FanMath.toolDeg(i)),
                    ay - FanMath.py(FanMath.R_TOOLS, FanMath.toolDeg(i))) <= FanMath.TOOL_SIZE / 2f + 4f) {
                return i;
            }
        }
        for (int i = 0; i < FanMath.FAVS; i++) {
            int rank = FanMath.favRank(i);
            if (rank >= ranked.size()) continue;
            if (Math.hypot(ax - FanMath.px(FanMath.R_FAVS, FanMath.favDeg(i)),
                    ay - FanMath.py(FanMath.R_FAVS, FanMath.favDeg(i))) <= FanMath.FAV_SIZE / 2f + 4f) {
                return ranked.get(rank);
            }
        }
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

    /** Screen rectangle of whatever shows this app, for the opening animation. */
    private Rect boundsOf(AppEntry app) {
        float cx = downX;
        float cy = downY;
        float half = 24f;
        if (CLOUD.equals(layout)) {
            int i = ranked.indexOf(app);
            if (i >= 0 && i < slots.length) {
                cx = m.x(slots[i][0] + panX);
                cy = m.y(slots[i][1] + panY);
                half = slots[i][2] * m.scale / 2f;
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
                onUp(x, y);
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
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        downX = x;
        downY = y;
        downAx = ax;
        downAy = ay;

        int seg = segmentAt(x, y);
        if (seg >= 0) {
            kind = K_SWITCH;
            segment = seg;
        } else if (y < m.clipTop) {
            kind = K_EMPTY;
            postDelayed(hold, holdMs);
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
                if (!letters.get(si).equals(letter)) setLetter(letters.get(si));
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
        }
        if (kind == K_STRIP) {
            scrubAy = ay;
            int i = ColumnMath.stripIndexClamped(ay, letters.size());
            if (i >= 0 && !letters.get(i).equals(letter)) setLetter(letters.get(i));
            invalidate();
            return;
        }
        if (kind == K_RIM) {
            pickRim(FanMath.rimIndex(FanMath.angle(ax, ay), letters.size()), false);
            return;
        }
        if (!moved) return;
        if (kind == K_CLOUD) {
            panX = Ui.clamp(pan0x + ax - downAx, panLimits[0], panLimits[1]);
            panY = Ui.clamp(pan0y + ay - downAy, panLimits[2], panLimits[3]);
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
            scroll = ColumnMath.clampScroll(scroll0 + ay - downAy, column.size());
            if (tracker != null) tracker.addMovement(e);
        }
        invalidate();
    }

    private void onUp(float x, float y) {
        removeCallbacks(hold);
        int k = kind;
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        invalidate();

        if (k == K_STRIP) {
            // A tap on the letter that was already chosen clears it.
            if (!moved && letterBefore != null && letterBefore.equals(letter)) setLetter(null);
            return;
        }
        if (k == K_NONE || k == K_RIM || k == K_EMPTY) return;
        if (moved) {
            if (k == K_COLUMN && tracker != null) {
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

        if (k == K_SWITCH) {
            if (segmentAt(x, y) == segment && !LAYOUTS[segment].equals(layout)) {
                setLayout(LAYOUTS[segment]);
                host.layoutPicked(layout);
            }
        } else if (k == K_CLOUD) {
            Object hit = cloudHit(downAx, downAy);
            if (hit == SEARCH) {
                host.search();
            } else if (hit instanceof AppEntry) {
                host.open((AppEntry) hit, boundsOf((AppEntry) hit));
            }
        } else if (k == K_FAN || k == K_WHEEL) {
            Object hit = fanHit(downAx, downAy);
            if (hit instanceof Integer) {
                int tool = (Integer) hit;
                if (tool == 0) {
                    host.search();
                } else if (tool == 1) {
                    host.notifications();
                } else if (tool == 2) {
                    host.systemSettings();
                } else {
                    host.optionsMenu();
                }
            } else if (hit instanceof AppEntry) {
                host.open((AppEntry) hit, boundsOf((AppEntry) hit));
            }
        } else if (k == K_COLUMN) {
            if (letter != null && chipRect.contains(downX, downY)) {
                setLetter(null);
                return;
            }
            AppEntry hit = columnHit(downAx, downAy);
            if (hit != null) host.open(hit, boundsOf(hit));
        }
    }

    private void onCancel() {
        removeCallbacks(hold);
        kind = K_NONE;
        pressed = null;
        scrubbing = false;
        rimPicked = -1;
        recycleTracker();
        invalidate();
    }

    /** A finger has rested in one place: an app shows its menu, empty space shows the launcher's. */
    private void onHold() {
        if (moved || host == null) return;
        if (kind != K_CLOUD && kind != K_FAN && kind != K_WHEEL && kind != K_COLUMN && kind != K_EMPTY) return;
        Object hit = pressed;
        // Holding the search bubble or a tool is just a slow tap.
        if (hit == SEARCH || hit instanceof Integer) return;
        kind = K_NONE;
        pressed = null;
        recycleTracker();
        invalidate();
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        if (hit instanceof AppEntry) {
            host.appMenu((AppEntry) hit);
        } else {
            host.optionsMenu();
        }
    }

    private void pickRim(int index, boolean animate) {
        if (index < 0 || index >= letterStart.size()) return;
        if (index == rimPicked && !animate) return;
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
        recycleTracker();
    }
}
