package com.dimitrisnismo.thumb;

import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import com.dimitrisnismo.thumb.core.Bar;
import com.dimitrisnismo.thumb.core.Categories;
import com.dimitrisnismo.thumb.core.Metrics;
import com.dimitrisnismo.thumb.core.Strip;

import java.util.Collections;
import java.util.List;

/**
 * Draws the bar along the bottom and keeps its tabs: which there are, which is chosen, how far
 * they are scrolled. Not a view of its own; the app zone draws it on top of itself and tells it
 * what is pressed. All positions in dp.
 */
final class BarUi {
    private static final float CHIP_PAD = 13f;
    private static final float CHIP_GAP = 2f;

    private final Paint fill = Ui.fill();
    private final Paint line = Ui.stroke(1f);
    private final TextPaint text = Ui.text(Ui.medium(), Paint.Align.LEFT);
    private final TextPaint strong = Ui.text(Ui.bold(), Paint.Align.LEFT);
    private final RectF rect = new RectF();
    private final String search;
    private final String searchApps;
    private final String apps;
    private final String close;

    private Metrics m;
    private List<String> ids = Collections.emptyList();
    private List<String> labels = Collections.emptyList();
    private String selected = Categories.ALL;
    private Strip strip = new Strip(new float[0], CHIP_GAP, 0f);
    private float scroll;

    /** What a finger is on right now, for the pressed look: one of {@link Bar}'s targets. */
    int pressed = Bar.NONE;
    int pressedChip = -1;

    BarUi(Resources res) {
        search = res.getString(R.string.bar_search);
        searchApps = res.getString(R.string.search_hint);
        apps = res.getString(R.string.bar_apps);
        close = res.getString(R.string.bar_close);
    }

    void setMetrics(Metrics metrics) {
        m = metrics;
        measure();
    }

    void setTabs(List<String> tabIds, List<String> tabLabels, String selectedId) {
        ids = tabIds;
        labels = tabLabels;
        selected = ids.contains(selectedId) ? selectedId : Categories.ALL;
        measure();
    }

    private void measure() {
        if (m == null) return;
        strong.setTextSize(12.5f);
        float[] widths = new float[labels.size()];
        for (int i = 0; i < widths.length; i++) {
            widths[i] = strong.measureText(labels.get(i)) + 2f * CHIP_PAD;
        }
        strip = new Strip(widths, CHIP_GAP, Bar.chipsRight(m) - Bar.chipsLeft(m));
        scroll = strip.reveal(ids.indexOf(selected), strip.clamp(scroll));
    }

    String selected() {
        return selected;
    }

    int count() {
        return ids.size();
    }

    String idAt(int chip) {
        return chip >= 0 && chip < ids.size() ? ids.get(chip) : null;
    }

    /** Tab under a finger at screen x (dp), or -1. */
    int chipAt(float x) {
        if (m == null) return -1;
        return strip.indexAt(x - Bar.chipsLeft(m), scroll);
    }

    /** Screen x (dp) of the middle of a tab, as it is scrolled now. */
    float chipCentre(int chip) {
        return Bar.chipsLeft(m) + strip.left(chip, scroll) + strip.widths[chip] / 2f;
    }

    float scroll() {
        return scroll;
    }

    void setScroll(float value) {
        scroll = strip.clamp(value);
    }

    // ---- drawing --------------------------------------------------------------------------------

    void draw(Canvas c, Bar plan, float alpha) {
        if (m == null || alpha <= 0f) return;
        float top = m.barTop;
        float h = m.barH;
        float cy = top + h / 2f;
        float round = h / 2f;

        // The round button on the far side: settings, or close while the menu is open.
        float fx = (Bar.farLeft(m) + Bar.farRight(m)) / 2f;
        fill.setColor(Ui.fade(pressed == Bar.FAR ? 0xFF262D38 : Ui.CARD, alpha));
        c.drawCircle(fx, cy, round, fill);
        line.setStrokeWidth(1f);
        line.setColor(Ui.fade(Ui.PILL_LINE, alpha));
        c.drawCircle(fx, cy, round - 0.5f, line);
        Glyphs.draw(c, plan.far == Bar.FAR_CLOSE ? Glyphs.CHEVRON_DOWN : Glyphs.GEAR, fx, cy, 20f,
                Ui.fade(Ui.TEXT_2, alpha), 1.75f);

        // The pill.
        float left = Bar.pillLeft(m);
        float right = Bar.pillRight(m);
        rect.set(left, top, right, top + h);
        fill.setColor(Ui.fade(Ui.CARD, alpha));
        c.drawRoundRect(rect, round, round, fill);

        if (plan.pill == Bar.PILL_TABS) {
            drawTabs(c, top, h, cy, alpha);
        } else if (plan.pill == Bar.PILL_SEARCH) {
            pressedPart(c, left, right, top, h, round, pressed == Bar.SEARCH, alpha);
            group(c, Glyphs.SEARCH, searchApps, (left + right) / 2f, cy, right - left - 24f, Ui.TEXT_2, Ui.TEXT_2, false, alpha);
        } else {
            float sl = Bar.searchLeft(m, plan.pill);
            float sr = Bar.searchRight(m, plan.pill);
            float al = Bar.appsLeft(m);
            float ar = Bar.appsRight(m);
            pressedPart(c, sl, sr, top, h, round, pressed == Bar.SEARCH, alpha);
            pressedPart(c, al, ar, top, h, round, pressed == Bar.APPS, alpha);
            float mid = Bar.pillMid(m);
            line.setColor(Ui.fade(Ui.PILL_LINE, alpha));
            c.drawLine(mid, top + 9f, mid, top + h - 9f, line);
            group(c, Glyphs.SEARCH, search, (sl + sr) / 2f, cy, sr - sl - 20f, Ui.TEXT_2, Ui.TEXT_2, false, alpha);
            group(c, plan.appsCloses ? Glyphs.CHEVRON_DOWN : Glyphs.GRID, plan.appsCloses ? close : apps,
                    (al + ar) / 2f, cy, ar - al - 20f, Ui.ACCENT, Ui.TEXT, true, alpha);
        }

        rect.set(left + 0.5f, top + 0.5f, right - 0.5f, top + h - 0.5f);
        line.setColor(Ui.fade(Ui.PILL_LINE, alpha));
        c.drawRoundRect(rect, round, round, line);
    }

    /** A lighter fill over one part of the pill while a finger is on it. */
    private void pressedPart(Canvas c, float l, float r, float top, float h, float round, boolean on, float alpha) {
        if (!on) return;
        c.save();
        c.clipRect(l, top, r, top + h);
        rect.set(Bar.pillLeft(m), top, Bar.pillRight(m), top + h);
        fill.setColor(Ui.fade(0xFF262D38, alpha));
        c.drawRoundRect(rect, round, round, fill);
        c.restore();
    }

    /** An icon and a word, centred together on cx. */
    private void group(Canvas c, int glyph, String word, float cx, float cy, float room, int glyphColor,
            int textColor, boolean bold, float alpha) {
        TextPaint p = bold ? strong : text;
        p.setTextSize(13.5f);
        float icon = 18f;
        float gap = 7f;
        String shown = Ui.fit(word, p, Math.max(0f, room - icon - gap));
        float w = icon + (shown.isEmpty() ? 0f : gap + p.measureText(shown));
        float x = cx - w / 2f;
        Glyphs.draw(c, glyph, x + icon / 2f, cy, icon, Ui.fade(glyphColor, alpha), 1.75f);
        if (!shown.isEmpty()) {
            p.setColor(Ui.fade(textColor, alpha));
            c.drawText(shown, x + icon + gap, Ui.baseline(p, cy), p);
        }
    }

    private void drawTabs(Canvas c, float top, float h, float cy, float alpha) {
        float sl = Bar.searchLeft(m, Bar.PILL_TABS);
        float sr = Bar.searchRight(m, Bar.PILL_TABS);
        pressedPart(c, sl, sr, top, h, h / 2f, pressed == Bar.SEARCH, alpha);
        Glyphs.draw(c, Glyphs.SEARCH, (sl + sr) / 2f, cy, 18f, Ui.fade(Ui.TEXT_2, alpha), 1.75f);
        float edge = m.leftHanded ? sl : sr;
        line.setStrokeWidth(1f);
        line.setColor(Ui.fade(Ui.PILL_LINE, alpha));
        c.drawLine(edge, top + 9f, edge, top + h - 9f, line);

        float cl = Bar.chipsLeft(m);
        float cr = Bar.chipsRight(m);
        c.save();
        c.clipRect(cl, top, cr, top + h);
        strong.setTextSize(12.5f);
        text.setTextSize(12.5f);
        for (int i = 0; i < labels.size(); i++) {
            float l = cl + strip.left(i, scroll);
            float w = strip.widths[i];
            if (l + w < cl || l > cr) continue;
            boolean on = ids.get(i).equals(selected);
            if (on || pressedChip == i) {
                rect.set(l, top + 5f, l + w, top + h - 5f);
                fill.setColor(Ui.fade(on ? Ui.ACCENT : 0xFF262D38, alpha));
                c.drawRoundRect(rect, (h - 10f) / 2f, (h - 10f) / 2f, fill);
            }
            TextPaint p = on ? strong : text;
            p.setColor(Ui.fade(on ? Ui.BG : Ui.TEXT_2, alpha));
            c.drawText(labels.get(i), l + (w - p.measureText(labels.get(i))) / 2f, Ui.baseline(p, cy), p);
        }
        c.restore();
    }
}
