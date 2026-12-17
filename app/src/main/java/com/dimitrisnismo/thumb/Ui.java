package com.dimitrisnismo.thumb;

import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.text.TextUtils;

/** Colours, type and a few drawing helpers shared by every view. */
final class Ui {
    static final int BG = 0xFF101318;
    static final int TEXT = 0xFFF2F4F7;
    static final int TEXT_SOFT = 0xFFE6E9EE;
    static final int TEXT_2 = 0xFFC9CFD8;
    static final int TEXT_3 = 0xFFA4ACB9;
    static final int MUTED = 0xFF8B94A3;
    static final int DIM = 0xFF7D8694;

    static final int CARD = 0xFF161B22;
    static final int CARD_LINE = 0xFF262D38;
    static final int ROW_LINE = 0xFF222933;
    static final int PILL = 0xFF1A1F27;
    static final int PILL_LINE = 0xFF333B47;

    static final int ACCENT = 0xFFFFB547;
    static final int DANGER = 0xFFFF8A7A;

    private static Typeface medium;
    private static Typeface bold;

    private Ui() {}

    static Typeface medium() {
        if (medium == null) medium = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        return medium;
    }

    static Typeface bold() {
        if (bold == null) bold = Typeface.create("sans-serif", Typeface.BOLD);
        return bold;
    }

    static Paint fill() {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.FILL);
        return p;
    }

    static Paint stroke(float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        return p;
    }

    static TextPaint text(Typeface face, Paint.Align align) {
        TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(face);
        p.setTextAlign(align);
        return p;
    }

    /** The colour with its opacity scaled by {@code alpha} (0..1). */
    static int fade(int color, float alpha) {
        int a = Math.round((color >>> 24) * Math.max(0f, Math.min(1f, alpha)));
        return (a << 24) | (color & 0x00FFFFFF);
    }

    /** Text shortened with an ellipsis so it fits {@code width}. Never null. */
    static String fit(String s, TextPaint paint, float width) {
        if (s == null || width <= 0f) return "";
        if (paint.measureText(s) <= width) return s;
        CharSequence out = TextUtils.ellipsize(s, paint, width, TextUtils.TruncateAt.END);
        return out == null ? "" : out.toString();
    }

    /** Baseline that centres text of this paint on {@code cy}. */
    static float baseline(Paint paint, float cy) {
        Paint.FontMetrics fm = paint.getFontMetrics();
        return cy - (fm.ascent + fm.descent) / 2f;
    }

    static GradientDrawable card(float radiusPx, int fillColor, int lineColor, int linePx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setCornerRadius(radiusPx);
        g.setColor(fillColor);
        if (linePx > 0) g.setStroke(linePx, lineColor);
        return g;
    }

    static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
