package com.dimitrisnismo.thumb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/**
 * What lies between the phone's wallpaper and the launcher. The wallpaper is the user's own
 * picture and stays what it is: only a light veil over the whole of it (theirs to set, down to
 * none), and a soft shadow at the top and bottom so that the status bar, the names under the
 * icons and the bar stay readable on a bright picture. While the menu is open the veil deepens:
 * a little behind the Cloud's sheet, a lot where apps are spread straight over the wallpaper.
 */
final class Backdrop extends View {
    /** The Fan and the Column lay every app over the wallpaper; the Cloud's sheet has a surface of its own. */
    static final float MENU_OPEN = 0.8f;
    static final float MENU_SHEET = 0.36f;

    private final GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x59000000, 0x00000000});
    private final GradientDrawable bottom = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[] {0x73000000, 0x33000000, 0x00000000});
    private final float density;
    private boolean wallpaper = true;
    private float rest = 0.15f;
    private float menuVeil = MENU_OPEN;
    private float menu;

    Backdrop(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
    }

    /** @param dimPercent how dark the wallpaper is at rest, 0 to 80 */
    void set(boolean showWallpaper, int dimPercent) {
        wallpaper = showWallpaper;
        rest = Math.max(0, Math.min(80, dimPercent)) / 100f;
        invalidate();
    }

    /** How dark the wallpaper gets behind the open menu, 0 to 1. */
    void setMenuVeil(float value) {
        menuVeil = Math.max(0f, Math.min(1f, value));
        invalidate();
    }

    /** 0 at rest, 1 with the menu fully open. */
    void setMenu(float t) {
        menu = Math.max(0f, Math.min(1f, t));
        invalidate();
    }

    float veil() {
        if (!wallpaper) return 1f;
        return rest + (Math.max(rest, menuVeil) - rest) * menu;
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(Ui.fade(Ui.BG, veil()));
        if (!wallpaper) return;
        int w = getWidth();
        int h = getHeight();
        top.setBounds(0, 0, w, Math.round(96f * density));
        top.draw(c);
        bottom.setBounds(0, h - Math.round(260f * density), w, h);
        bottom.draw(c);
    }
}
