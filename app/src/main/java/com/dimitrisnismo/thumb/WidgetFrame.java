package com.dimitrisnismo.thumb;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.ViewParent;
import android.widget.FrameLayout;

/**
 * The card around one widget. A short tap goes through to the widget as usual; a finger that
 * rests on the card lifts it, and from then on the card follows the finger until it is let go.
 */
final class WidgetFrame extends FrameLayout {
    interface Host {
        void onHoldStart(WidgetFrame frame, float rawX, float rawY);

        void onDragMove(float rawX, float rawY);

        void onDragEnd(boolean cancelled);

        /** A tap that the widget inside did not use itself. */
        void onTap(WidgetFrame frame);
    }

    private static final int HOLD_MS = 380;

    private final Host host;
    private final float slopPx;
    private final float density;
    private final GradientDrawable card;
    private final int linePx;

    private int outline = Ui.CARD_LINE;
    private boolean tracking;
    private boolean moved;
    private boolean dragging;
    private boolean ownsStream;
    private float startRawX;
    private float startRawY;
    private float lastRawX;
    private float lastRawY;

    private final Runnable fire = new Runnable() {
        @Override
        public void run() {
            if (!tracking || moved || dragging) return;
            dragging = true;
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            ViewParent parent = getParent();
            if (parent != null) parent.requestDisallowInterceptTouchEvent(true);
            host.onHoldStart(WidgetFrame.this, lastRawX, lastRawY);
        }
    };

    WidgetFrame(Context context, Host host) {
        super(context);
        this.host = host;
        density = getResources().getDisplayMetrics().density;
        slopPx = ViewConfiguration.get(context).getScaledTouchSlop();
        linePx = Math.max(1, Math.round(density));
        card = Ui.card(18f * density, Ui.CARD, Ui.CARD_LINE, linePx);
        setBackground(card);
        setClipToOutline(true);
        setHapticFeedbackEnabled(true);
    }

    /** Lifted: accent border, a shadow, slightly bigger. */
    void setLifted(boolean lifted) {
        outline = lifted ? Ui.ACCENT : Ui.CARD_LINE;
        card.setStroke(linePx, outline);
        setElevation(lifted ? 16f * density : 0f);
        animate().scaleX(lifted ? 1.04f : 1f).scaleY(lifted ? 1.04f : 1f).setDuration(120).start();
    }

    /** Outline colour while lifted. */
    void setOutline(int color) {
        if (color == outline) return;
        outline = color;
        card.setStroke(linePx, color);
    }

    boolean isDragging() {
        return dragging;
    }

    private void begin(MotionEvent e) {
        tracking = true;
        moved = false;
        dragging = false;
        startRawX = e.getRawX();
        startRawY = e.getRawY();
        lastRawX = startRawX;
        lastRawY = startRawY;
        removeCallbacks(fire);
        postDelayed(fire, HOLD_MS);
    }

    private void track(MotionEvent e) {
        lastRawX = e.getRawX();
        lastRawY = e.getRawY();
        if (!dragging && !moved && Math.hypot(lastRawX - startRawX, lastRawY - startRawY) > slopPx) {
            moved = true;
            removeCallbacks(fire);
        }
    }

    private void finish(boolean cancelled) {
        removeCallbacks(fire);
        tracking = false;
        if (dragging) {
            dragging = false;
            host.onDragEnd(cancelled);
        }
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                begin(e);
                ownsStream = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                track(e);
                // Once lifted, the widget inside stops getting the touch and this card takes over.
                // The event that makes the switch is not delivered again, so use it here.
                if (dragging) host.onDragMove(lastRawX, lastRawY);
                return dragging;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (!dragging) removeCallbacks(fire);
                return dragging;
            case MotionEvent.ACTION_UP: {
                boolean wasDragging = dragging;
                track(e);
                if (dragging) host.onDragMove(lastRawX, lastRawY);
                finish(false);
                return wasDragging;
            }
            case MotionEvent.ACTION_CANCEL:
                finish(true);
                return false;
            default:
                return false;
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (!tracking) begin(e);
                ownsStream = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                track(e);
                if (dragging) host.onDragMove(lastRawX, lastRawY);
                return true;
            case MotionEvent.ACTION_UP: {
                track(e);
                if (dragging) host.onDragMove(lastRawX, lastRawY);
                boolean tap = ownsStream && !dragging && !moved;
                finish(false);
                if (tap) host.onTap(this);
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                finish(true);
                return true;
            default:
                return true;
        }
    }

    @Override
    public void requestDisallowInterceptTouchEvent(boolean disallow) {
        // The widget inside has started its own gesture (scrolling a list, say): no lift.
        if (disallow && !dragging) removeCallbacks(fire);
        super.requestDisallowInterceptTouchEvent(disallow);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(fire);
        tracking = false;
        dragging = false;
    }
}
