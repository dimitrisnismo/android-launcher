package com.dimitrisnismo.thumb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Built-in clock widget: the time, and the date when there is room. Redraws every minute. It is
 * written straight onto the wallpaper, as a phone's own clock is; the card around it only shows
 * while the widgets are being arranged.
 */
final class ClockTile extends View {
    private final float density;
    private final TextPaint time;
    private final TextPaint date;
    private boolean registered;

    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            invalidate();
        }
    };

    ClockTile(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        time = Ui.onPhoto(Ui.regular(), Paint.Align.LEFT, density);
        date = Ui.onPhoto(Ui.regular(), Paint.Align.LEFT, density);
        time.setLetterSpacing(-0.02f);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (registered) return;
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_LOCALE_CHANGED);
        try {
            Compat.registerSystem(getContext(), tick, f);
            registered = true;
        } catch (RuntimeException e) {
            Log.w("ThumbClock", "no time updates", e);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (!registered) return;
        registered = false;
        try {
            getContext().unregisterReceiver(tick);
        } catch (RuntimeException e) {
            Log.w("ThumbClock", "unregister failed", e);
        }
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE) invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth() / density;
        float h = getHeight() / density;
        if (w <= 0f || h <= 0f) return;
        Date now = new Date();
        Locale locale = Locale.getDefault();
        String clock = new SimpleDateFormat(DateFormat.is24HourFormat(getContext()) ? "HH:mm" : "h:mm", locale).format(now);
        String day = new SimpleDateFormat("EEEE, d MMM", locale).format(now);

        c.save();
        c.scale(density, density);
        float pad = 10f;
        boolean tall = h >= 100f;
        float size = tall ? Math.min(58f, h * 0.46f) : Math.min(34f, h * 0.56f);
        time.setTextSize(size);
        float room = w - 2f * pad;
        float measured = time.measureText(clock);
        if (measured > room && measured > 0f) {
            size = size * room / measured;
            time.setTextSize(size);
        }
        if (tall) {
            date.setTextSize(14.5f);
            float gap = 6f;
            float block = size + gap + 20f;
            float top = (h - block) / 2f;
            Ui.photoText(c, clock, pad, top + size * 0.86f, time, density);
            Ui.photoText(c, Ui.fit(day, date, room), pad + 2f, Ui.baseline(date, top + size + gap + 10f), date, density);
        } else {
            Ui.photoText(c, clock, pad, Ui.baseline(time, h / 2f), time, density);
            float used = pad + time.measureText(clock) + 12f;
            date.setTextSize(13f);
            String shortDay = new SimpleDateFormat("EEE d MMM", locale).format(now);
            if (w - pad - used >= date.measureText(shortDay)) {
                Ui.photoText(c, shortDay, used, Ui.baseline(date, h / 2f), date, density);
            }
        }
        c.restore();
    }
}
