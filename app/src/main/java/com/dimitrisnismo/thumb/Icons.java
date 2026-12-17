package com.dimitrisnismo.thumb;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.util.List;

/** Pictures the launcher makes itself. */
final class Icons {
    private Icons() {}

    /** A folder: a soft plate with its first four apps on it, two by two. */
    static Bitmap folder(List<AppEntry> members, int px) {
        Bitmap out = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint plate = Ui.fill();
        plate.setColor(0xFF39424F);
        float r = px * 0.26f;
        RectF box = new RectF(0f, 0f, px, px);
        c.drawRoundRect(box, r, r, plate);
        Paint line = Ui.stroke(Math.max(1f, px / 48f));
        line.setColor(0xFF566070);
        box.inset(line.getStrokeWidth() / 2f, line.getStrokeWidth() / 2f);
        c.drawRoundRect(box, r, r, line);

        Paint bitmap = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float pad = px * 0.13f;
        float gap = px * 0.06f;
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
}
