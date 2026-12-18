package com.dimitrisnismo.thumb;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** The handful of line icons the launcher draws itself, on a 24-unit box like the design's. */
final class Glyphs {
    static final int SEARCH = 0;
    static final int BELL = 1;
    static final int SLIDERS = 2;
    static final int MORE = 3;
    static final int CHEVRON_DOWN = 4;
    static final int CHEVRON_UP = 5;
    static final int PLUS = 6;
    static final int CROSS = 7;
    static final int BATTERY = 8;
    static final int GEAR = 9;
    static final int GRID = 10;
    static final int WIDGETS = 11;

    private static final Paint LINE = Ui.stroke(1.75f);
    private static final Paint DOT = Ui.fill();
    private static final Path PATH = new Path();
    private static final RectF OVAL = new RectF();

    private Glyphs() {}

    /** Draws the glyph centred on (cx, cy), {@code size} across. */
    static void draw(Canvas c, int kind, float cx, float cy, float size, int color, float weight) {
        c.save();
        c.translate(cx - size / 2f, cy - size / 2f);
        c.scale(size / 24f, size / 24f);
        LINE.setColor(color);
        LINE.setStrokeWidth(weight);
        DOT.setColor(color);
        PATH.rewind();
        switch (kind) {
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.5f, LINE);
                c.drawLine(15.5f, 15.5f, 20f, 20f, LINE);
                break;
            case BELL:
                PATH.moveTo(6f, 16.5f);
                PATH.lineTo(6f, 11f);
                OVAL.set(6f, 5f, 18f, 17f);
                PATH.arcTo(OVAL, 180f, 180f);
                PATH.lineTo(18f, 16.5f);
                PATH.lineTo(19.5f, 18.5f);
                PATH.lineTo(4.5f, 18.5f);
                PATH.close();
                c.drawPath(PATH, LINE);
                OVAL.set(10f, 19f, 14f, 23f);
                c.drawArc(OVAL, 180f, -180f, false, LINE);
                break;
            case SLIDERS:
                c.drawLine(4f, 7f, 13f, 7f, LINE);
                c.drawLine(17f, 7f, 20f, 7f, LINE);
                c.drawLine(4f, 17f, 7f, 17f, LINE);
                c.drawLine(11f, 17f, 20f, 17f, LINE);
                c.drawCircle(15f, 7f, 2f, LINE);
                c.drawCircle(9f, 17f, 2f, LINE);
                break;
            case MORE:
                c.drawCircle(5.5f, 12f, 1.6f, DOT);
                c.drawCircle(12f, 12f, 1.6f, DOT);
                c.drawCircle(18.5f, 12f, 1.6f, DOT);
                break;
            case CHEVRON_DOWN:
                PATH.moveTo(6f, 9.5f);
                PATH.lineTo(12f, 15.5f);
                PATH.lineTo(18f, 9.5f);
                c.drawPath(PATH, LINE);
                break;
            case CHEVRON_UP:
                PATH.moveTo(6f, 14.5f);
                PATH.lineTo(12f, 8.5f);
                PATH.lineTo(18f, 14.5f);
                c.drawPath(PATH, LINE);
                break;
            case PLUS:
                c.drawLine(12f, 5f, 12f, 19f, LINE);
                c.drawLine(5f, 12f, 19f, 12f, LINE);
                break;
            case CROSS:
                c.drawLine(6f, 6f, 18f, 18f, LINE);
                c.drawLine(18f, 6f, 6f, 18f, LINE);
                break;
            case BATTERY:
                OVAL.set(2.5f, 8.5f, 19f, 15.5f);
                c.drawRoundRect(OVAL, 1.5f, 1.5f, LINE);
                c.drawLine(21.5f, 10.5f, 21.5f, 13.5f, LINE);
                break;
            case GEAR:
                c.drawCircle(12f, 12f, 3f, LINE);
                c.drawCircle(12f, 12f, 7f, LINE);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4.0;
                    float cos = (float) Math.cos(a);
                    float sin = (float) Math.sin(a);
                    c.drawLine(12f + 7f * cos, 12f + 7f * sin, 12f + 9.6f * cos, 12f + 9.6f * sin, LINE);
                }
                break;
            case GRID:
                for (int row = 0; row < 3; row++) {
                    for (int col = 0; col < 3; col++) {
                        c.drawCircle(5.5f + 6.5f * col, 5.5f + 6.5f * row, 1.7f, DOT);
                    }
                }
                break;
            case WIDGETS:
                // Three small tiles and one turned on its corner: the sign phones use for widgets.
                OVAL.set(4f, 4f, 10.2f, 10.2f);
                c.drawRoundRect(OVAL, 1.4f, 1.4f, LINE);
                OVAL.set(4f, 13.8f, 10.2f, 20f);
                c.drawRoundRect(OVAL, 1.4f, 1.4f, LINE);
                OVAL.set(13.8f, 13.8f, 20f, 20f);
                c.drawRoundRect(OVAL, 1.4f, 1.4f, LINE);
                PATH.moveTo(16.9f, 2.9f);
                PATH.lineTo(21.1f, 7.1f);
                PATH.lineTo(16.9f, 11.3f);
                PATH.lineTo(12.7f, 7.1f);
                PATH.close();
                c.drawPath(PATH, LINE);
                break;
            default:
                break;
        }
        c.restore();
    }

    /** The same on a wallpaper: a soft dark copy just under it keeps it readable on a bright picture. */
    static void drawOnPhoto(Canvas c, int kind, float cx, float cy, float size, int color, float weight) {
        draw(c, kind, cx, cy + 1f, size, Ui.fade(Ui.SHADOW, (color >>> 24) / 255f * 0.7f), weight + 0.6f);
        draw(c, kind, cx, cy, size, color, weight);
    }
}
