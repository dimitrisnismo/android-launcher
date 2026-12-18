package com.dimitrisnismo.thumb;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Log;

/**
 * Colours, type and a few drawing helpers shared by every view.
 *
 * The colours are the phone's own where it has them: since Android 12 every phone carries a
 * palette drawn from its wallpaper or chosen in its settings, and the system's own panels use
 * it. Taking the same palette makes the launcher's sheets and buttons look like part of the
 * phone. Older phones get a neutral dark set.
 */
final class Ui {
    /** The darkest surface: the plain background, and what is written on the accent colour. */
    static int BG = 0xFF101318;
    /** Sheets and cards. */
    static int CARD = 0xFF171B22;
    static int CARD_LINE = 0xFF262D38;
    /** A field or a row inside a card. */
    static int FIELD = 0xFF1D232C;
    static int FIELD_LINE = 0xFF2A313C;
    static int ROW_LINE = 0xFF222933;
    /** The bar and the small pills. */
    static int PILL = 0xFF1A1F27;
    static int PILL_LINE = 0xFF333B47;
    /** A surface with a finger on it. */
    static int PRESS = 0xFF262D38;
    /** A switch that is off: its track and its knob. */
    static int OFF_TRACK = 0xFF3A4250;
    static int OFF_KNOB = 0xFFB5BCC8;

    static int TEXT = 0xFFF2F4F7;
    static int TEXT_SOFT = 0xFFE6E9EE;
    static int TEXT_2 = 0xFFC9CFD8;
    static int TEXT_3 = 0xFFA4ACB9;
    static int MUTED = 0xFF8B94A3;
    static int DIM = 0xFF7D8694;

    static int ACCENT = 0xFFA8C7FA;
    static final int DANGER = 0xFFFF8A7A;

    /** Straight onto the wallpaper: white, with a soft shadow to stay readable on a bright picture. */
    static final int ON_PHOTO = 0xFFFFFFFF;
    static final int SHADOW = 0x99000000;

    private static Typeface regular;
    private static Typeface medium;
    private static Typeface bold;
    private static boolean themed;

    private Ui() {}

    /** Reads the phone's palette, once. Safe to call from every screen before it builds anything. */
    static void init(Context context) {
        if (themed) return;
        themed = true;
        if (Build.VERSION.SDK_INT < 31) return;
        try {
            Resources r = context.getResources();
            Resources.Theme t = context.getTheme();
            int n900 = r.getColor(android.R.color.system_neutral1_900, t);
            int n800 = r.getColor(android.R.color.system_neutral1_800, t);
            int n700 = r.getColor(android.R.color.system_neutral1_700, t);
            int v600 = r.getColor(android.R.color.system_neutral2_600, t);
            BG = mix(n900, 0xFF000000, 0.3f);
            CARD = n900;
            CARD_LINE = mix(n900, n700, 0.45f);
            FIELD = mix(n900, n800, 0.5f);
            FIELD_LINE = mix(n800, n700, 0.4f);
            ROW_LINE = mix(n900, n700, 0.3f);
            PILL = mix(n900, n800, 0.35f);
            PILL_LINE = mix(n800, n700, 0.7f);
            PRESS = mix(n800, n700, 0.45f);
            OFF_TRACK = n700;
            OFF_KNOB = r.getColor(android.R.color.system_neutral2_300, t);
            TEXT = r.getColor(android.R.color.system_neutral1_50, t);
            TEXT_SOFT = r.getColor(android.R.color.system_neutral1_100, t);
            TEXT_2 = r.getColor(android.R.color.system_neutral2_200, t);
            TEXT_3 = r.getColor(android.R.color.system_neutral2_300, t);
            MUTED = r.getColor(android.R.color.system_neutral2_400, t);
            DIM = mix(r.getColor(android.R.color.system_neutral2_500, t), v600, 0.3f);
            ACCENT = r.getColor(android.R.color.system_accent1_200, t);
        } catch (RuntimeException e) {
            Log.w("ThumbLauncher", "no system palette", e);
        }
    }

    /** {@code a} with a share {@code t} (0..1) of {@code b} mixed in. Both opaque. */
    static int mix(int a, int b, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int r = Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * k);
        int g = Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * k);
        int bl = Math.round((a & 255) + ((b & 255) - (a & 255)) * k);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    static Typeface regular() {
        if (regular == null) regular = Typeface.create("sans-serif", Typeface.NORMAL);
        return regular;
    }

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

    /**
     * A paint for text that is written straight onto the wallpaper: white, with a soft shadow.
     * The shadow is given in pixels, and {@link #photoText} draws with the canvas at its natural
     * scale, so the shadow comes out the same on every version of Android.
     */
    static TextPaint onPhoto(Typeface face, Paint.Align align, float density) {
        TextPaint p = text(face, align);
        photoAlpha(p, 1f, density);
        return p;
    }

    /** Sets how visible such a paint's text and shadow are, 0 to 1. */
    static void photoAlpha(TextPaint p, float alpha, float density) {
        float a = Math.max(0f, Math.min(1f, alpha));
        p.setColor(fade(ON_PHOTO, a));
        p.setShadowLayer(3f * density, 0f, density, fade(SHADOW, a * a));
    }

    /**
     * Draws wallpaper text at (x, y) on a canvas that is scaled to dp, with the paint's size in dp
     * too. Sizes and places are turned into pixels here and the scale is taken off for the call.
     */
    static void photoText(Canvas c, String s, float x, float y, TextPaint p, float density) {
        float size = p.getTextSize();
        c.save();
        c.scale(1f / density, 1f / density);
        p.setTextSize(size * density);
        c.drawText(s, x * density, y * density, p);
        p.setTextSize(size);
        c.restore();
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
