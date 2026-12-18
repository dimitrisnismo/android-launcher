package com.dimitrisnismo.thumb;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.ColorDrawable;
import android.util.Log;

import java.util.List;

/** Pictures the launcher makes itself. */
final class Icons {
    private Icons() {}

    /**
     * A folder: a soft plate with its first four apps on it, two by two. The plate is see-through
     * white, like frosted glass, so it sits as well on a wallpaper as on a dark sheet, and it has
     * the shape this phone gives its app icons (a circle on one, a rounded square on another), so
     * a folder among apps looks like one of them.
     */
    static Bitmap folder(List<AppEntry> members, int px) {
        Bitmap out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint plate = Ui.fill();
        plate.setColor(0x47FFFFFF);
        Path shape = phoneShape(px);
        RectF box = new RectF(0f, 0f, px, px);
        float r = px * 0.3f;
        if (shape != null) {
            c.drawPath(shape, plate);
            c.clipPath(shape);
        } else {
            c.drawRoundRect(box, r, r, plate);
        }

        Paint bitmap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float pad = px * 0.15f;
        float gap = px * 0.05f;
        float cell = (px - 2f * pad - gap) / 2f;
        RectF dst = new RectF();
        int n = Math.min(4, members.size());
        for (int i = 0; i < n; i++) {
            Bitmap icon = members.get(i).icon;
            if (icon == null) continue;
            float left;
            float top;
            float size = cell;
            if (n == 1) {
                // One app alone sits in the middle, a little larger.
                size = px * 0.52f;
                left = (px - size) / 2f;
                top = left;
            } else if (n == 2) {
                // Two sit side by side, half way up.
                left = pad + i * (cell + gap);
                top = (px - cell) / 2f;
            } else {
                left = pad + (i % 2) * (cell + gap);
                top = pad + (i / 2) * (cell + gap);
            }
            dst.set(left, top, left + size, top + size);
            c.drawBitmap(icon, null, dst, bitmap);
        }
        return out;
    }

    /** The outline this phone cuts its app icons to, {@code px} across; null when it cannot be had. */
    private static Path phoneShape(int px) {
        try {
            AdaptiveIconDrawable d = new AdaptiveIconDrawable(new ColorDrawable(0), new ColorDrawable(0));
            d.setBounds(0, 0, px, px);
            Path mask = d.getIconMask();
            return mask == null || mask.isEmpty() ? null : new Path(mask);
        } catch (RuntimeException e) {
            Log.w("ThumbLauncher", "no icon shape", e);
            return null;
        }
    }
}
