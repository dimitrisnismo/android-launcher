package com.dimitrisnismo.thumb;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import com.dimitrisnismo.thumb.core.Metrics;

/**
 * The whole home screen, back to front: the veil over the wallpaper, the app zone with its bar,
 * the widget dock, and an open folder on top of everything. It works out the screen's metrics
 * (size, status and navigation bars, which hand, how the user shared the screen out) and hands
 * them to every layer.
 *
 * The apps and the widgets share one screen and make way for each other: it runs the widgets
 * coming down over the apps, and the menu of every app coming up while the widgets step aside.
 * Either can be driven by a finger, step by step, or sent on its way to finish by itself.
 */
final class HomeView extends FrameLayout {
    interface Listener {
        void onMetrics(Metrics metrics);
    }

    final Backdrop backdrop;
    final AppsView apps;
    final DockLayer dock;
    final FolderView folder;
    private final float density;

    private Listener listener;
    private Metrics metrics;
    private Metrics.Setup setup = Metrics.DEFAULT;
    private boolean leftHanded;
    private int topPx;
    private int bottomPx;
    /** Where the widgets are headed: down in reach, or up in their place. */
    private boolean pulled;
    /** Where they are right now: 0 up, 1 down. */
    private float pullT;
    private ValueAnimator pullAnimator;
    private boolean searching;
    private ValueAnimator asideAnimator;
    private boolean menuOpen;
    private boolean always;
    private ValueAnimator menuAnimator;

    HomeView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;

        backdrop = new Backdrop(context);
        addView(backdrop, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        apps = new AppsView(context);
        addView(apps, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        dock = new DockLayer(context);
        addView(dock, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        folder = new FolderView(context);
        addView(folder, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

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

    /** One of the three layouts. Each has its own way of showing every app, and its own depth of veil behind it. */
    void setLayout(String layout) {
        apps.setLayout(layout);
        backdrop.setMenuVeil(AppsView.CLOUD.equals(apps.layout()) ? Backdrop.MENU_SHEET : Backdrop.MENU_OPEN);
    }

    void setLeftHanded(boolean left) {
        if (leftHanded == left) return;
        leftHanded = left;
        recompute();
    }

    /** How the user shared the screen out between apps and widgets, and in which layout. */
    void setSetup(Metrics.Setup value) {
        if (value == null || value.sameAs(setup)) return;
        setup = value;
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
        Metrics next = new Metrics(w / density, h / density, topPx / density, bottomPx / density, leftHanded, setup);
        if (next.sameAs(metrics)) return;
        metrics = next;
        apps.setMetrics(next);
        dock.setMetrics(next);
        folder.setMetrics(next);
        // The pulled position depends on the metrics; put the dock where it now belongs.
        if (pullAnimator != null) pullAnimator.cancel();
        applyPull(pulled ? 1f : 0f);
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
        if (pulled != value) Log.i("ThumbLauncher", "widgets " + (value ? "down" : "up"));
        pulled = value;
        if (pullAnimator != null) pullAnimator.cancel();
        float target = value ? 1f : 0f;
        if (!animate || pullT == target) {
            applyPull(target);
            return;
        }
        // From wherever a finger left them: the less there is to go, the sooner it is over.
        pullAnimator = ValueAnimator.ofFloat(pullT, target);
        pullAnimator.setDuration(Math.max(90, Math.round(200f * Math.abs(target - pullT))));
        pullAnimator.setInterpolator(new DecelerateInterpolator());
        pullAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                applyPull((Float) a.getAnimatedValue());
            }
        });
        pullAnimator.start();
    }

    /** A finger is drawing the widgets down or back up: they are this far down, 0 to 1. */
    void dragPull(float t) {
        if (metrics == null || dock.isMoving()) return;
        if (pullAnimator != null) pullAnimator.cancel();
        applyPull(Math.max(0f, Math.min(1f, t)));
    }

    /**
     * The widgets this far down. They get the place to themselves as they come: the apps make
     * way and what is left of the screen dims, both by as much as the widgets have come.
     */
    private void applyPull(float t) {
        pullT = t;
        if (metrics == null) return;
        dock.setTranslationY(t * metrics.shift * density);
        // Their cards and the pills for arranging them show for as long as they are off their place.
        dock.setPulled(t > 0f);
        apps.setWidgetsDown(t);
    }

    /** The search is open over the home screen: the apps step aside for it, as they do for the widgets. */
    void setSearching(boolean value) {
        if (searching == value) return;
        searching = value;
        stepAside(true);
    }

    /**
     * The search with its results stands in front of the apps and would only be cluttered by
     * them: they fade out, and come back when it goes. The bar is not theirs to take along.
     */
    private void stepAside(boolean animate) {
        final float target = searching ? 0f : 1f;
        if (asideAnimator != null) asideAnimator.cancel();
        float from = apps.zoneShow();
        if (!animate || from == target) {
            apps.setZoneShow(target);
            return;
        }
        asideAnimator = ValueAnimator.ofFloat(from, target);
        asideAnimator.setDuration(180);
        asideAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                apps.setZoneShow((Float) a.getAnimatedValue());
            }
        });
        asideAnimator.start();
    }

    // ---- the menu with every app ------------------------------------------------------------------

    /** With "always", every app is on the home screen all the time and there is nothing to open. */
    void setAlways(boolean value) {
        always = value;
        if (menuAnimator != null) menuAnimator.cancel();
        menuOpen = value;
        applyMenu(value ? 1f : 0f);
    }

    boolean isMenuOpen() {
        return menuOpen && !always;
    }

    void setMenu(boolean open, boolean animate) {
        if (always) return;
        if (menuAnimator != null) menuAnimator.cancel();
        menuOpen = open;
        float target = open ? 1f : 0f;
        float from = apps.open();
        if (!animate || from == target) {
            applyMenu(target);
            return;
        }
        // The pace is even; each thing eases in by itself as its turn comes (see Bloom). A menu a
        // finger has already drawn part of the way has only the rest to go.
        menuAnimator = ValueAnimator.ofFloat(from, target);
        menuAnimator.setDuration(Math.max(90, Math.round((open ? 300f : 200f) * Math.abs(target - from))));
        menuAnimator.setInterpolator(new LinearInterpolator());
        menuAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                applyMenu((Float) a.getAnimatedValue());
            }
        });
        menuAnimator.start();
    }

    /** A finger is drawing the menu open: it is this far along, 0 to 1. Letting go is {@link #setMenu}. */
    void dragMenu(float t) {
        if (always || menuOpen) return;
        if (menuAnimator != null) menuAnimator.cancel();
        applyMenu(Math.max(0f, Math.min(1f, t)));
    }

    private void applyMenu(float t) {
        apps.setOpen(t);
        backdrop.setMenu(t);
        // Every app is being asked for: the widgets step aside and leave them the screen. Not
        // when every app is on the home screen for good; then both are always there.
        float show = always ? 1f : Math.max(0f, 1f - t * 2.2f);
        dock.setAlpha(show);
        dock.setVisibility(show <= 0f ? INVISIBLE : VISIBLE);
    }

    // ---- folders ------------------------------------------------------------------------------------

    void showFolder(AppEntry entry, Rect fromPx) {
        folder.show(entry, fromPx, true);
    }

    void hideFolder(boolean animate) {
        folder.hide(animate);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (menuAnimator != null) menuAnimator.cancel();
        if (asideAnimator != null) asideAnimator.cancel();
        if (pullAnimator != null) pullAnimator.cancel();
    }
}
