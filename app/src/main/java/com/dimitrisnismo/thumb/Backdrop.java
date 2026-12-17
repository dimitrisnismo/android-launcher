package com.dimitrisnismo.thumb;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/**
 * What lies between the phone's wallpaper and the launcher: a veil that darkens the wallpaper
 * (a little at rest, a lot while the menu is open so the apps read clearly), and a soft shadow
 * at the top and bottom so the status bar and the bar stay legible on a bright picture.
 */
final class Backdrop extends View {
    private static final float MENU_VEIL = 0.8f;

    private final GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0x66000000, 0x00000000});
    private final GradientDrawable bottom = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[] {0x73000000, 0x00000000});
    private final float density;
    private boolean wallpaper = true;
    private float rest = 0.3f;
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

    /** 0 at rest, 1 with the menu fully open. */
    void setMenu(float t) {
        menu = Math.max(0f, Math.min(1f, t));
        invalidate();
    }

    float veil() {
        if (!wallpaper) return 1f;
        return rest + (Math.max(rest, MENU_VEIL) - rest) * menu;
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(Ui.fade(Ui.BG, veil()));
        if (!wallpaper) return;
        int w = getWidth();
        int h = getHeight();
        top.setBounds(0, 0, w, Math.round(96f * density));
        top.draw(c);
        bottom.setBounds(0, h - Math.round(150f * density), w, h);
        bottom.draw(c);
    }
}
