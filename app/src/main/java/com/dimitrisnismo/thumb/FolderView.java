package com.dimitrisnismo.thumb;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import com.dimitrisnismo.thumb.core.FolderGrid;
import com.dimitrisnismo.thumb.core.Metrics;
import com.dimitrisnismo.thumb.core.Swipe;

/**
 * An open folder: a card just above the bar with the folder's apps, the most used nearest the
 * thumb. It covers the whole screen so that a touch anywhere else closes it.
 */
final class FolderView extends View {
    interface Host {
        void open(AppEntry app, Rect fromPx);

        void appMenu(AppEntry app);

        /** The name at the top of the card was tapped. */
        void folderMenu(AppEntry folder);

        void closeFolder();
    }

    private final float density;
    private final float slop;
    private final int holdMs;
    private final Paint fill = Ui.fill();
    private final Paint line = Ui.stroke(1f);
    private final Paint bitmap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final TextPaint title = Ui.text(Ui.bold(), Paint.Align.LEFT);
    private final TextPaint label = Ui.text(Ui.medium(), Paint.Align.CENTER);
    private final RectF rect = new RectF();

    private Host host;
    private Metrics m;
    private AppEntry folder;
    private FolderGrid grid;
    private float scroll;
    /** 0 closed .. 1 open. */
    private float shown;
    private boolean showing;
    private float originX;
    private float originY;
    private ValueAnimator animator;

    private boolean down;
    private boolean moved;
    private float downX;
    private float downY;
    private float scroll0;
    private int pressed = -1;
    private boolean pressedHeader;

    private final Runnable hold = new Runnable() {
        @Override
        public void run() {
            onHold();
        }
    };

    FolderView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        slop = ViewConfiguration.get(context).getScaledTouchSlop() / density;
        holdMs = Math.max(350, ViewConfiguration.getLongPressTimeout());
        setVisibility(GONE);
        setHapticFeedbackEnabled(true);
    }

    void setHost(Host h) {
        host = h;
    }

    void setMetrics(Metrics metrics) {
        m = metrics;
        if (folder != null) grid = new FolderGrid(m, folder.members.size());
        invalidate();
    }

    boolean isShowing() {
        return showing;
    }

    AppEntry folder() {
        return showing ? folder : null;
    }

    /** Where things are right now, for the log, in pixels: the card and the centre of its first app. */
    String describe() {
        if (grid == null) return "";
        return "left=" + Math.round(grid.left * density) + " top=" + Math.round(grid.top * density)
                + " right=" + Math.round(grid.right * density) + " bottom=" + Math.round(grid.bottom * density)
                + " firstX=" + Math.round(grid.cx(0) * density) + " firstY=" + Math.round(grid.cy(0, scroll) * density)
                + " titleY=" + Math.round((grid.top + FolderGrid.HEADER / 2f) * density)
                + " count=" + grid.count;
    }

    /** Opens the folder, growing out of the place it was tapped (screen pixels), or from the middle. */
    void show(AppEntry entry, Rect fromPx, boolean animate) {
        if (m == null || entry == null || !entry.isFolder()) return;
        folder = entry;
        grid = new FolderGrid(m, entry.members.size());
        scroll = 0f;
        pressed = -1;
        pressedHeader = false;
        down = false;
        showing = true;
        if (fromPx != null && !fromPx.isEmpty()) {
            int[] at = new int[2];
            getLocationOnScreen(at);
            originX = (fromPx.exactCenterX() - at[0]) / density;
            originY = (fromPx.exactCenterY() - at[1]) / density;
        } else {
            originX = (grid.left + grid.right) / 2f;
            originY = grid.bottom;
        }
        setVisibility(VISIBLE);
        animateTo(1f, animate);
    }

    /** The folder changed while open (an app left, the name changed). */
    void update(AppEntry entry) {
        if (!showing || entry == null || !entry.isFolder() || m == null) return;
        folder = entry;
        grid = new FolderGrid(m, entry.members.size());
        scroll = grid.clamp(scroll);
        pressed = -1;
        invalidate();
    }

    void hide(boolean animate) {
        if (!showing) return;
        showing = false;
        removeCallbacks(hold);
        down = false;
        animateTo(0f, animate);
    }

    private void animateTo(final float target, boolean animate) {
        if (animator != null) animator.cancel();
        if (!animate) {
            shown = target;
            if (target <= 0f) setVisibility(GONE);
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(shown, target);
        animator.setDuration(190);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                shown = (Float) a.getAnimatedValue();
                if (shown <= 0f && !showing) setVisibility(GONE);
                invalidate();
            }
        });
        animator.start();
    }

    // ---- drawing --------------------------------------------------------------------------------

    @Override
    protected void onDraw(Canvas c) {
        if (m == null || grid == null || folder == null || shown <= 0f) return;
        float a = Ui.clamp(shown, 0f, 1f);
        c.save();
        c.scale(density, density);
        // Everything behind steps back.
        fill.setColor(Ui.fade(0xC2101318, a));
        c.drawRect(0f, 0f, m.w, m.h, fill);

        // The card grows out of where the folder was tapped.
        float grow = 0.72f + 0.28f * a;
        c.translate(originX, originY);
        c.scale(grow, grow);
        c.translate(-originX, -originY);

        rect.set(grid.left, grid.top, grid.right, grid.bottom);
        fill.setColor(Ui.fade(Ui.CARD, a));
        c.drawRoundRect(rect, 26f, 26f, fill);
        line.setStrokeWidth(1f);
        line.setColor(Ui.fade(Ui.PILL_LINE, a));
        rect.inset(0.5f, 0.5f);
        c.drawRoundRect(rect, 26f, 26f, line);

        // The name, and three dots on the thumb's side: tap for rename and delete.
        float headCy = grid.top + FolderGrid.HEADER / 2f + 3f;
        if (pressedHeader) {
            rect.set(grid.left + 8f, grid.top + 8f, grid.right - 8f, grid.gridTop - 2f);
            fill.setColor(Ui.fade(0xFF222933, a));
            c.drawRoundRect(rect, 18f, 18f, fill);
        }
        float dotsX = m.leftHanded ? grid.left + 30f : grid.right - 30f;
        Glyphs.draw(c, Glyphs.MORE, dotsX, headCy, 22f, Ui.fade(Ui.TEXT_3, a), 1.75f);
        title.setTextSize(17f);
        title.setColor(Ui.fade(Ui.TEXT, a));
        float room = grid.right - grid.left - 22f - 56f;
        String shownName = Ui.fit(folder.label, title, room);
        float nameX = m.leftHanded ? grid.right - 22f - title.measureText(shownName) : grid.left + 22f;
        c.drawText(shownName, nameX, Ui.baseline(title, headCy), title);

        c.save();
        c.clipRect(grid.left, grid.gridTop, grid.right, grid.gridBottom());
        label.setTextSize(11.5f);
        int n = folder.members.size();
        for (int i = 0; i < n; i++) {
            float cx = grid.cx(i);
            float cy = grid.cy(i, scroll);
            if (cy + FolderGrid.CELL_H / 2f < grid.gridTop || cy - FolderGrid.CELL_H / 2f > grid.gridBottom()) continue;
            AppEntry app = folder.members.get(i);
            if (i == pressed) {
                rect.set(cx - grid.cellW / 2f + 3f, cy - FolderGrid.CELL_H / 2f + 3f,
                        cx + grid.cellW / 2f - 3f, cy + FolderGrid.CELL_H / 2f - 3f);
                fill.setColor(Ui.fade(0xFF222933, a));
                c.drawRoundRect(rect, 18f, 18f, fill);
            }
            if (app.icon != null) {
                rect.set(cx - 24f, cy - 34f, cx + 24f, cy + 14f);
                bitmap.setAlpha(Math.round(255f * a));
                c.drawBitmap(app.icon, null, rect, bitmap);
            }
            label.setColor(Ui.fade(Ui.TEXT_2, a));
            c.drawText(Ui.fit(app.label, label, grid.cellW - 8f), cx, Ui.baseline(label, cy + 27f), label);
        }
        c.restore();
        c.restore();
    }

    // ---- touch ------------------------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (m == null || grid == null || !showing) return getVisibility() == VISIBLE;
        float x = e.getX() / density;
        float y = e.getY() / density;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(hold);
                down = true;
                moved = false;
                downX = x;
                downY = y;
                scroll0 = scroll;
                pressed = grid.indexAt(x, y, scroll);
                pressedHeader = grid.inHeader(x, y);
                if (pressed >= 0) postDelayed(hold, holdMs);
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!down) return true;
                if (!moved && Math.hypot(x - downX, y - downY) > slop) {
                    moved = true;
                    removeCallbacks(hold);
                    pressed = -1;
                    pressedHeader = false;
                }
                if (moved) {
                    if (scrolls()) {
                        scroll = grid.clamp(scroll0 + y - downY);
                    } else {
                        closeOnSwipeDown(x, y);
                    }
                }
                invalidate();
                return true;
            case MotionEvent.ACTION_UP:
                removeCallbacks(hold);
                // A quick flick can lift before any of its moves was long enough; judge it by where it ended.
                if (down && moved && !scrolls()) closeOnSwipeDown(x, y);
                boolean wasDown = down;
                down = false;
                pressed = -1;
                pressedHeader = false;
                invalidate();
                if (!wasDown || moved || host == null) return true;
                int i = grid.indexAt(downX, downY, scroll);
                if (i >= 0) {
                    host.open(folder.members.get(i), boundsOf(i));
                } else if (grid.inHeader(downX, downY)) {
                    host.folderMenu(folder);
                } else if (!grid.inCard(downX, downY)) {
                    host.closeFolder();
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                removeCallbacks(hold);
                down = false;
                pressed = -1;
                pressedHeader = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    /** A drag that began on the apps of a folder too long to show whole moves them; any other may close it. */
    private boolean scrolls() {
        return grid.maxScroll() > 0f && grid.inCard(downX, downY) && !grid.inHeader(downX, downY);
    }

    /** A swipe down anywhere (on a long folder: on its name) puts the folder away. */
    private void closeOnSwipeDown(float x, float y) {
        if (!down || host == null || Swipe.of(x - downX, y - downY, Swipe.MIN) != Swipe.DOWN) return;
        down = false;
        host.closeFolder();
    }

    private void onHold() {
        if (!down || moved || pressed < 0 || host == null || folder == null) return;
        AppEntry app = pressed < folder.members.size() ? folder.members.get(pressed) : null;
        down = false;
        pressed = -1;
        invalidate();
        if (app == null) return;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        host.appMenu(app);
    }

    private Rect boundsOf(int i) {
        int[] at = new int[2];
        getLocationOnScreen(at);
        float cx = grid.cx(i);
        float cy = grid.cy(i, scroll) - 10f;
        return new Rect(at[0] + Math.round((cx - 24f) * density), at[1] + Math.round((cy - 24f) * density),
                at[0] + Math.round((cx + 24f) * density), at[1] + Math.round((cy + 24f) * density));
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(hold);
        if (animator != null) animator.cancel();
    }
}
