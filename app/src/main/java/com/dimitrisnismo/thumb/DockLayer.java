package com.dimitrisnismo.thumb;

import android.appwidget.AppWidgetHostView;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.util.Log;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.dimitrisnismo.thumb.core.GridPlanner;
import com.dimitrisnismo.thumb.core.Metrics;

import java.util.ArrayList;
import java.util.List;

/**
 * The widget dock: a small grid at the top of the screen, above the thumb's reach, that comes
 * down into reach when asked (the round button of the bar, or a swipe). Widgets snap to cells;
 * hold one to move it and the others make room. At rest nothing of the dock itself is drawn:
 * the widgets stand on the wallpaper. Brought down, each gets a card to be taken hold of, and
 * two pills appear under them: add a widget, and send them back up. The layer covers the whole
 * screen but only takes touches that land on a widget or on those pills.
 */
final class DockLayer extends ViewGroup implements WidgetFrame.Host {
    interface Host {
        void togglePulled();

        void addWidget();

        /** Widgets moved; time to save. */
        void widgetsChanged();

        /** The user dropped this widget on Remove. */
        void removeWidget(DockItem item);

        void tileTapped(DockItem item);
    }

    private static final int TAP_NONE = 0;
    private static final int TAP_HANDLE = 1;
    private static final int TAP_ADD = 2;

    private final float density;
    private final List<DockItem> items = new ArrayList<>();
    private final Paint fill = Ui.fill();
    private final Paint line = Ui.stroke(1f);
    private final Paint dashed = Ui.stroke(1f);
    private final TextPaint hintPaint = Ui.text(Ui.medium(), Paint.Align.LEFT);
    private final TextPaint pillPaint = Ui.text(Ui.bold(), Paint.Align.LEFT);
    private final RectF rect = new RectF();
    private final int[] onScreen = new int[2];
    private final String textClose;
    private final String textAdd;
    private final String textRemove;
    private final String textHint;
    private final String textEmpty;

    private Host host;
    private Metrics m;
    private boolean pulled;
    private int tapTarget = TAP_NONE;

    // The widget being moved, if any.
    private DockItem held;
    private float grabDx;
    private float grabDy;
    private float heldLeft;
    private float heldTop;
    private int targetCol;
    private int targetRow;
    private List<GridPlanner.Item> plan;
    private boolean overRemove;

    DockLayer(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        setClipChildren(false);
        setMotionEventSplittingEnabled(false);
        setHapticFeedbackEnabled(true);
        textClose = context.getString(R.string.handle_close);
        textAdd = context.getString(R.string.add_widget);
        textRemove = context.getString(R.string.remove);
        textHint = context.getString(R.string.hint_hold);
        textEmpty = context.getString(R.string.hint_empty);
        dashed.setPathEffect(new DashPathEffect(new float[] {4f, 4f}, 0f));
    }

    void setHost(Host h) {
        host = h;
    }

    void setMetrics(Metrics metrics) {
        m = metrics;
        for (DockItem it : items) {
            if (it.frame != null) {
                it.frame.animate().cancel();
                it.frame.setTranslationX(0f);
                it.frame.setTranslationY(0f);
            }
        }
        requestLayout();
        invalidate();
    }

    void setPulled(boolean value) {
        if (pulled == value) return;
        pulled = value;
        plates();
        invalidate();
    }

    /** The cards show while the widgets are down to be arranged, and while one of them is held. */
    private void plates() {
        for (DockItem it : items) {
            if (it.frame != null) it.frame.setPlate(pulled || held != null);
        }
    }

    List<DockItem> items() {
        return items;
    }

    boolean isMoving() {
        return held != null;
    }

    /** Puts a widget's view in a card and shows it at the item's cells. */
    void addItem(DockItem item, View content) {
        WidgetFrame frame = new WidgetFrame(getContext(), this);
        frame.addView(content, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        frame.setPlate(pulled || held != null);
        item.frame = frame;
        item.toldW = 0;
        item.toldH = 0;
        items.add(item);
        addView(frame);
        requestLayout();
        invalidate();
    }

    void removeItem(DockItem item) {
        items.remove(item);
        if (item.frame != null) {
            removeView(item.frame);
            item.frame = null;
        }
        requestLayout();
        invalidate();
    }

    /** Cells changed without a drag (a new widget made the others move): slide to the new places. */
    void relayout() {
        requestLayout();
        invalidate();
    }

    private DockItem itemOf(WidgetFrame frame) {
        for (DockItem it : items) {
            if (it.frame == frame) return it;
        }
        return null;
    }

    private int px(float dp) {
        return Math.round(dp * density);
    }

    // ---- layout ---------------------------------------------------------------------------------

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
        if (m == null) return;
        for (DockItem it : items) {
            if (it.frame == null) continue;
            it.frame.measure(MeasureSpec.makeMeasureSpec(px(m.spanW(it.w)), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(px(m.spanH(it.h)), MeasureSpec.EXACTLY));
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (m == null) return;
        for (DockItem it : items) {
            if (it.frame == null) continue;
            int left = px(m.cellX(it.c));
            int top = px(m.cellY(it.r));
            it.frame.layout(left, top, left + it.frame.getMeasuredWidth(), top + it.frame.getMeasuredHeight());
            tellSize(it);
        }
    }

    /** Hosted widgets lay themselves out for the size they are told they have. */
    private void tellSize(DockItem it) {
        if (!it.isApp() || it.frame.getChildCount() == 0) return;
        int w = Math.round(m.spanW(it.w));
        int h = Math.round(m.spanH(it.h));
        if (w == it.toldW && h == it.toldH) return;
        it.toldW = w;
        it.toldH = h;
        View child = it.frame.getChildAt(0);
        if (child instanceof AppWidgetHostView) {
            try {
                ((AppWidgetHostView) child).updateAppWidgetSize(null, w, h, w, h);
            } catch (RuntimeException e) {
                Log.w("ThumbDock", "widget size not accepted", e);
            }
        }
    }

    // ---- drawing --------------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas c) {
        if (m == null) return;
        c.save();
        c.scale(density, density);
        if (held != null) {
            dashed.setStrokeWidth(1f);
            dashed.setColor(0x3DFFFFFF);
            for (int r = 0; r < m.rows; r++) {
                for (int col = 0; col < Metrics.COLS; col++) {
                    rect.set(m.cellX(col), m.cellY(r), m.cellX(col) + m.cellW, m.cellY(r) + m.cellH);
                    rect.inset(0.5f, 0.5f);
                    c.drawRoundRect(rect, 16f, 16f, dashed);
                }
            }
            if (!overRemove) {
                boolean fits = plan != null;
                rect.set(m.cellX(targetCol), m.cellY(targetRow),
                        m.cellX(targetCol) + m.spanW(held.w), m.cellY(targetRow) + m.spanH(held.h));
                fill.setColor(fits ? 0x0AFFFFFF : 0x14FF8A7A);
                c.drawRoundRect(rect, 18f, 18f, fill);
                dashed.setStrokeWidth(2f);
                dashed.setColor(fits ? Ui.ACCENT : Ui.DANGER);
                rect.inset(1f, 1f);
                c.drawRoundRect(rect, 17f, 17f, dashed);
            }
        } else if (pulled) {
            // Over a wallpaper the hint would be clutter; it shows while the dock is down to be arranged.
            hintPaint.setTextSize(11.5f);
            hintPaint.setColor(Ui.MUTED);
            String hint = items.isEmpty() ? textEmpty : textHint;
            float room = m.w - 48f - Metrics.HANDLE_W - 8f;
            String shown = Ui.fit(hint, hintPaint, room);
            float baseline = Ui.baseline(hintPaint, m.hintTop + 8f);
            if (m.leftHanded) {
                c.drawText(shown, m.w - 24f - hintPaint.measureText(shown), baseline, hintPaint);
            } else {
                c.drawText(shown, 24f, baseline, hintPaint);
            }
        }
        if (pulled) {
            drawPill(c, m.handleLeft(), m.handleTop, m.handleRight(), m.handleBottom, Glyphs.CHEVRON_UP, textClose,
                    Ui.PILL, Ui.PILL_LINE, Ui.ACCENT, Ui.TEXT_SOFT);
            if (held == null) {
                drawPill(c, m.addLeft(), m.handleTop, m.addRight(), m.handleBottom, Glyphs.PLUS, textAdd,
                        Ui.PILL, Ui.PILL_LINE, Ui.ACCENT, Ui.TEXT_SOFT);
            }
        }
        c.restore();
    }

    /** The Remove target is drawn over the cards, so it stays visible under a held widget. */
    @Override
    protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);
        if (m == null || held == null) return;
        c.save();
        c.scale(density, density);
        drawPill(c, m.removeLeft(), m.removeTop(), m.removeRight(), m.removeBottom(), Glyphs.CROSS, textRemove,
                overRemove ? 0xFF3A2422 : Ui.PILL, overRemove ? Ui.DANGER : Ui.PILL_LINE,
                overRemove ? Ui.DANGER : Ui.TEXT_2, overRemove ? Ui.DANGER : Ui.TEXT_SOFT);
        c.restore();
    }

    private void drawPill(Canvas c, float left, float top, float right, float bottom, int glyph, String text,
            int fillColor, int lineColor, int glyphColor, int textColor) {
        float radius = (bottom - top) / 2f;
        rect.set(left, top, right, bottom);
        fill.setColor(fillColor);
        c.drawRoundRect(rect, radius, radius, fill);
        line.setStrokeWidth(1f);
        line.setColor(lineColor);
        rect.inset(0.5f, 0.5f);
        c.drawRoundRect(rect, radius, radius, line);

        pillPaint.setTextSize(11.5f);
        pillPaint.setColor(textColor);
        float glyphSize = 14f;
        float gap = 4f;
        String shown = Ui.fit(text, pillPaint, right - left - glyphSize - gap - 14f);
        float width = glyphSize + gap + pillPaint.measureText(shown);
        float x = (left + right - width) / 2f;
        float cy = (top + bottom) / 2f;
        Glyphs.draw(c, glyph, x + glyphSize / 2f, cy, glyphSize, glyphColor, 2.4f);
        c.drawText(shown, x + glyphSize + gap, Ui.baseline(pillPaint, cy), pillPaint);
    }

    // ---- taps on the handle and the pills --------------------------------------------------------

    private boolean inHandle(float x, float y) {
        return x >= m.handleLeft() - 10f && x <= m.handleRight() + 10f
                && y >= m.handleTop - 8f && y <= m.handleBottom + 10f;
    }

    private boolean inAdd(float x, float y) {
        return x >= m.addLeft() - 10f && x <= m.addRight() + 10f
                && y >= m.handleTop - 8f && y <= m.handleBottom + 10f;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (m == null || held != null) return false;
        float x = e.getX() / density;
        float y = e.getY() / density;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (pulled && inHandle(x, y)) {
                    tapTarget = TAP_HANDLE;
                } else if (pulled && inAdd(x, y)) {
                    tapTarget = TAP_ADD;
                } else {
                    tapTarget = TAP_NONE;
                }
                // Anything else falls through to the apps underneath.
                return tapTarget != TAP_NONE;
            case MotionEvent.ACTION_UP: {
                int target = tapTarget;
                tapTarget = TAP_NONE;
                if (host != null) {
                    if (target == TAP_HANDLE && inHandle(x, y)) {
                        host.togglePulled();
                    } else if (target == TAP_ADD && inAdd(x, y)) {
                        host.addWidget();
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                tapTarget = TAP_NONE;
                return true;
            default:
                return tapTarget != TAP_NONE;
        }
    }

    // ---- moving a widget ----------------------------------------------------------------------------

    private float localX(float rawX) {
        getLocationOnScreen(onScreen);
        return (rawX - onScreen[0]) / density;
    }

    private float localY(float rawY) {
        getLocationOnScreen(onScreen);
        return (rawY - onScreen[1]) / density;
    }

    @Override
    public void onHoldStart(WidgetFrame frame, float rawX, float rawY) {
        DockItem it = itemOf(frame);
        if (it == null || m == null) return;
        held = it;
        heldLeft = m.cellX(it.c);
        heldTop = m.cellY(it.r);
        grabDx = localX(rawX) - heldLeft;
        grabDy = localY(rawY) - heldTop;
        targetCol = it.c;
        targetRow = it.r;
        plan = DockItem.toItems(items);
        overRemove = false;
        plates();
        frame.setLifted(true);
        invalidate();
    }

    @Override
    public void onDragMove(float rawX, float rawY) {
        DockItem it = held;
        if (it == null || it.frame == null || m == null) return;
        float x = localX(rawX);
        float y = localY(rawY);
        heldLeft = x - grabDx;
        heldTop = y - grabDy;
        it.frame.setTranslationX((heldLeft - m.cellX(it.c)) * density);
        it.frame.setTranslationY((heldTop - m.cellY(it.r)) * density);
        overRemove = x >= m.removeLeft() - 14f && x <= m.removeRight() + 14f
                && y >= m.removeTop() - 10f && y <= m.removeBottom() + 12f;
        it.frame.setAlpha(overRemove ? 0.5f : 1f);
        int col = m.colAt(heldLeft, it.w);
        int row = m.rowAt(heldTop, it.h);
        if (col != targetCol || row != targetRow) {
            targetCol = col;
            targetRow = row;
            plan = GridPlanner.plan(DockItem.toItems(items), it.id, col, row, Metrics.COLS, m.rows);
            preview();
            // A small tick each time the widget finds a new cell it fits in.
            if (plan != null) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        // The card itself shows whether it can land here: its outline turns red when it cannot.
        it.frame.setOutline(plan == null && !overRemove ? Ui.DANGER : Ui.ACCENT);
        invalidate();
    }

    /** While a widget is held, the others slide to where they would go if it were dropped now. */
    private void preview() {
        for (DockItem o : items) {
            if (o == held || o.frame == null) continue;
            int c = o.c;
            int r = o.r;
            if (plan != null) {
                for (GridPlanner.Item p : plan) {
                    if (p.id == o.id) {
                        c = p.c;
                        r = p.r;
                    }
                }
            }
            o.frame.animate()
                    .translationX((m.cellX(c) - m.cellX(o.c)) * density)
                    .translationY((m.cellY(r) - m.cellY(o.r)) * density)
                    .setDuration(180).start();
        }
    }

    @Override
    public void onDragEnd(boolean cancelled) {
        DockItem it = held;
        if (it == null) return;
        held = null;
        if (it.frame != null) {
            it.frame.setLifted(false);
            it.frame.setAlpha(1f);
        }
        plates();

        if (!cancelled && overRemove) {
            overRemove = false;
            plan = null;
            settle();
            invalidate();
            if (host != null) host.removeWidget(it);
            return;
        }
        boolean commit = false;
        if (!cancelled && plan != null && m != null) {
            // Keep every card where it is on screen right now, then let it glide to its new cell.
            for (DockItem o : items) {
                if (o.frame == null) continue;
                o.frame.animate().cancel();
                float visibleX = m.cellX(o.c) * density + o.frame.getTranslationX();
                float visibleY = m.cellY(o.r) * density + o.frame.getTranslationY();
                for (GridPlanner.Item p : plan) {
                    if (p.id == o.id && (p.c != o.c || p.r != o.r)) {
                        o.c = p.c;
                        o.r = p.r;
                        commit = true;
                    }
                }
                o.frame.setTranslationX(visibleX - m.cellX(o.c) * density);
                o.frame.setTranslationY(visibleY - m.cellY(o.r) * density);
            }
            if (commit) requestLayout();
        }
        plan = null;
        overRemove = false;
        settle();
        invalidate();
        if (commit) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        if (commit && host != null) host.widgetsChanged();
    }

    /** Every card glides to exactly its cell. */
    private void settle() {
        for (DockItem o : items) {
            if (o.frame == null) continue;
            o.frame.animate().translationX(0f).translationY(0f).setDuration(180).start();
        }
    }

    @Override
    public void onTap(WidgetFrame frame) {
        DockItem it = itemOf(frame);
        if (it != null && host != null) host.tileTapped(it);
    }
}
