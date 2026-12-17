package com.dimitrisnismo.thumb;

import android.content.Context;
import android.graphics.Insets;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import com.dimitrisnismo.thumb.core.Metrics;

/**
 * The whole home screen: the app zone at the back, the widget dock in front, and between them a
 * scrim that dims the apps while the dock is pulled down. It works out the screen's metrics
 * (size, status and navigation bars, which hand) and hands them to both layers.
 */
final class HomeView extends FrameLayout {
    interface Listener {
        void onMetrics(Metrics metrics);
    }

    final AppsView apps;
    final DockLayer dock;
    private final View scrim;
    private final float density;

    private Listener listener;
    private Metrics metrics;
    private boolean leftHanded;
    private int topPx;
    private int bottomPx;
    private boolean pulled;

    HomeView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        setBackgroundColor(Ui.BG);

        apps = new AppsView(context);
        addView(apps, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        scrim = new View(context);
        scrim.setBackgroundColor(0xCC101318);
        scrim.setAlpha(0f);
        scrim.setVisibility(GONE);
        scrim.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setPulled(false, true);
            }
        });
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        dock = new DockLayer(context);
        addView(dock, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        setOnApplyWindowInsetsListener(new OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                readInsets(insets);
                return insets;
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void readInsets(WindowInsets insets) {
        int top;
        int bottom;
        if (Build.VERSION.SDK_INT >= 30) {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            top = bars.top;
            bottom = bars.bottom;
        } else {
            top = insets.getSystemWindowInsetTop();
            bottom = insets.getSystemWindowInsetBottom();
        }
        if (top != topPx || bottom != bottomPx) {
            topPx = top;
            bottomPx = bottom;
            recompute();
        }
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setLeftHanded(boolean left) {
        if (leftHanded == left) return;
        leftHanded = left;
        recompute();
    }

    Metrics metrics() {
        return metrics;
    }

    boolean isPulled() {
        return pulled;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestApplyInsets();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        recompute();
    }

    private void recompute() {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;
        Metrics next = new Metrics(w / density, h / density, topPx / density, bottomPx / density, leftHanded);
        if (next.sameAs(metrics)) return;
        metrics = next;
        apps.setMetrics(next);
        dock.setMetrics(next);
        // The pulled position depends on the metrics; put the dock where it now belongs.
        dock.animate().cancel();
        dock.setTranslationY(pulled ? next.shift * density : 0f);
        // Told after this layout pass: the listener adds and removes widget cards.
        removeCallbacks(tell);
        post(tell);
    }

    private final Runnable tell = new Runnable() {
        @Override
        public void run() {
            if (listener != null && metrics != null) listener.onMetrics(metrics);
        }
    };

    /** Brings the dock down into the thumb's reach, or sends it back up. */
    void setPulled(boolean value, boolean animate) {
        if (metrics == null) return;
        if (dock.isMoving()) return;
        pulled = value;
        dock.setPulled(value);
        float y = value ? metrics.shift * density : 0f;
        dock.animate().cancel();
        scrim.animate().cancel();
        if (!animate) {
            dock.setTranslationY(y);
            scrim.setAlpha(value ? 1f : 0f);
            scrim.setVisibility(value ? VISIBLE : GONE);
            return;
        }
        dock.animate().translationY(y).setDuration(180).start();
        if (value) {
            scrim.setVisibility(VISIBLE);
            scrim.animate().alpha(1f).setDuration(180).withEndAction(null).start();
        } else {
            scrim.animate().alpha(0f).setDuration(180).withEndAction(new Runnable() {
                @Override
                public void run() {
                    scrim.setVisibility(GONE);
                }
            }).start();
        }
    }
}
