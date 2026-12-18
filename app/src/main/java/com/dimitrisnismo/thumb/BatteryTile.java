package com.dimitrisnismo.thumb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.BatteryManager;
import android.text.TextPaint;
import android.util.Log;
import android.view.View;

/**
 * Built-in battery widget: a battery outline that fills with the charge, and the percentage,
 * written straight onto the wallpaper like the clock.
 */
final class BatteryTile extends View {
    private final float density;
    private final TextPaint text;
    private final Paint bar = Ui.fill();
    private int percent = -1;
    private boolean charging;
    private boolean registered;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            read(intent);
        }
    };

    BatteryTile(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        text = Ui.onPhoto(Ui.medium(), Paint.Align.CENTER, density);
    }

    private void read(Intent intent) {
        if (intent == null) return;
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        percent = level < 0 || scale <= 0 ? -1 : Math.round(level * 100f / scale);
        charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL;
        invalidate();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (registered) return;
        try {
            // This broadcast is sticky: registering hands back the current state straight away.
            read(Compat.registerSystem(getContext(), receiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED)));
            registered = true;
        } catch (RuntimeException e) {
            Log.w("ThumbBattery", "no battery updates", e);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (!registered) return;
        registered = false;
        try {
            getContext().unregisterReceiver(receiver);
        } catch (RuntimeException e) {
            Log.w("ThumbBattery", "unregister failed", e);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth() / density;
        float h = getHeight() / density;
        if (w <= 0f || h <= 0f) return;
        c.save();
        c.scale(density, density);
        float icon = 24f;
        float gap = 4f;
        float textH = 18f;
        float top = (h - (icon + gap + textH)) / 2f;
        float cx = w / 2f;
        float cy = top + icon / 2f;
        int color = charging ? Ui.ACCENT : Ui.ON_PHOTO;
        Glyphs.drawOnPhoto(c, Glyphs.BATTERY, cx, cy, icon, color, 1.6f);
        if (percent >= 0) {
            // Fill the outline from the left, in the glyph's own 24-unit box.
            float unit = icon / 24f;
            float left = cx - icon / 2f + 4.4f * unit;
            float full = 12.7f * unit;
            bar.setColor(Ui.fade(color, 0.92f));
            c.drawRect(left, cy - 1.7f * unit, left + full * Math.max(0.06f, percent / 100f), cy + 1.7f * unit, bar);
        }
        text.setTextSize(14f);
        Ui.photoText(c, percent < 0 ? "\u2013" : percent + "%", cx, Ui.baseline(text, top + icon + gap + textH / 2f),
                text, density);
        c.restore();
    }
}
