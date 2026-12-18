package com.dimitrisnismo.thumb;

import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.Log;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * The soft shadow a home screen gives its icons, so that a white icon keeps its edge on a pale
 * wallpaper. Each shadow is the icon's own outline, blurred; it is made the first time the icon
 * is drawn on the wallpaper and kept for as long as the icon itself is.
 */
final class IconShadows {
    private static final class Shadow {
        final Bitmap shape;
        final int dx;
        final int dy;

        Shadow(Bitmap shape, int dx, int dy) {
            this.shape = shape;
            this.dx = dx;
            this.dy = dy;
        }
    }

    private static final Shadow NONE = new Shadow(null, 0, 0);

    private final Map<Bitmap, Shadow> made = new WeakHashMap<>();
    private final Paint blur = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF rect = new RectF();
    private final int[] offset = new int[2];

    IconShadows(float density) {
        blur.setMaskFilter(new BlurMaskFilter(Math.max(1f, 3.5f * density), BlurMaskFilter.Blur.NORMAL));
    }

    /**
     * Draws the shadow of an icon that is about to be drawn {@code size} across with its middle at
     * (cx, cy), on a canvas in dp. {@code alpha} is how visible the icon itself is, 0 to 1.
     */
    void draw(Canvas c, Bitmap icon, float cx, float cy, float size, float alpha) {
        if (icon == null || alpha <= 0f || icon.getWidth() <= 0) return;
        Shadow s = made.get(icon);
        if (s == null) {
            s = make(icon);
            made.put(icon, s);
        }
        if (s.shape == null) return;
        // One pixel of the icon's picture is this many dp on the canvas right now.
        float k = size / icon.getWidth();
        float left = cx - size / 2f + s.dx * k;
        float top = cy - size / 2f + s.dy * k + 1.5f;
        rect.set(left, top, left + s.shape.getWidth() * k, top + s.shape.getHeight() * k);
        tint.setColor(Ui.fade(0x4D000000, alpha));
        c.drawBitmap(s.shape, null, rect, tint);
    }

    private Shadow make(Bitmap icon) {
        try {
            Bitmap shape = icon.extractAlpha(blur, offset);
            return shape == null ? NONE : new Shadow(shape, offset[0], offset[1]);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w("ThumbLauncher", "no shadow for an icon", e);
            return NONE;
        }
    }
}
