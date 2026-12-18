package com.dimitrisnismo.thumb;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Build;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import com.dimitrisnismo.thumb.core.Metrics;

/**
 * The whole home screen, back to front: the veil over the wallpaper, the app zone with its bar,
 * a scrim that dims the apps while the dock is pulled down, the widget dock, and an open folder
 * on top of everything. It works out the screen's metrics (size, status and navigation bars,
 * which hand) and hands them to every layer, and it runs the opening and closing of the menu.
 */
final class HomeView extends FrameLayout {
    interface Listener {
        void onMetrics(Metrics metrics);
    }

    final Backdrop backdrop;
    final AppsView apps;
    final DockLayer dock;
    final FolderView folder;
    private final View scrim;
    private final float density;

    private Listener listener;
    private Metrics metrics;
    private boolean leftHanded;
    private int topPx;
    private int bottomPx;
    private boolean pulled;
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

        scrim = new View(context);
        scrim.setBackgroundColor(Ui.fade(Ui.BG, 0.62f));
        scrim.setAlpha(0f);
        scrim.setVisibility(GONE);
        // A tap or a swipe anywhere beside the widgets sends them back up.
        scrim.setOnTouchListener(new OnTouchListener() {
            private float downX;
            private float downY;
            private boolean done;

            @Override
            @SuppressLint("ClickableViewAccessibility")
            public boolean onTouch(View v, MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    downX = e.getX();
                    downY = e.getY();
                    done = false;
                } else if (!done && (action == MotionEvent.ACTION_UP || (action == MotionEvent.ACTION_MOVE
                        && Math.hypot(e.getX() - downX, e.getY() - downY) > 32f * density))) {
                    done = true;
                    setPulled(false, true);
                }
                return true;
            }
        });
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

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
        folder.setMetrics(next);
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
        if (pulled != value) Log.i("ThumbLauncher", "widgets " + (value ? "down" : "up"));
        pulled = value;
        dock.setPulled(value);
        float y = value ? metrics.shift * density : 0f;
        dock.animate().cancel();
        scrim.animate().cancel();
        // The widgets get the place to themselves: the apps step aside as they come down.
        stepAside(animate);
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

    /** The search is open over the home screen: the apps step aside for it, as they do for the widgets. */
    void setSearching(boolean value) {
        if (searching == value) return;
        searching = value;
        stepAside(true);
    }

    /**
     * Whatever comes in front of the apps and would only be cluttered by them (the widgets brought
     * down, the search with its results) has the place to itself: the apps fade out, and come
     * back when it goes. The bar is not theirs to take along.
     */
    private void stepAside(boolean animate) {
        final float target = pulled || searching ? 0f : 1f;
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
        // The pace is even; each thing eases in by itself as its turn comes (see Bloom).
        menuAnimator = ValueAnimator.ofFloat(from, target);
        menuAnimator.setDuration(open ? 300 : 200);
        menuAnimator.setInterpolator(new LinearInterpolator());
        menuAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                applyMenu((Float) a.getAnimatedValue());
            }
        });
        menuAnimator.start();
    }

    private void applyMenu(float t) {
        apps.setOpen(t);
        backdrop.setMenu(t);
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
    }
}
