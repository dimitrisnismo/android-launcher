package com.dimitrisnismo.thumb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.util.Log;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Built-in clock widget: the time, and the date when there is room. Redraws every minute. */
final class ClockTile extends View {
    private final float density;
    private final TextPaint time = Ui.text(Typeface.create("sans-serif-medium", Typeface.NORMAL), Paint.Align.LEFT);
    private final TextPaint date = Ui.text(Typeface.create("sans-serif", Typeface.NORMAL), Paint.Align.LEFT);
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
        time.setColor(Ui.TEXT);
        time.setLetterSpacing(-0.03f);
        date.setColor(Ui.TEXT_3);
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
        float pad = 16f;
        boolean tall = h >= 100f;
        float size = tall ? Math.min(52f, h * 0.42f) : Math.min(34f, h * 0.56f);
        time.setTextSize(size);
        float room = w - 2f * pad;
        float measured = time.measureText(clock);
        if (measured > room && measured > 0f) {
            size = size * room / measured;
            time.setTextSize(size);
        }
        if (tall) {
            date.setTextSize(13f);
            float gap = 8f;
            float block = size + gap + 18f;
            float top = (h - block) / 2f;
            c.drawText(clock, pad, top + size * 0.86f, time);
            c.drawText(Ui.fit(day, date, room), pad, Ui.baseline(date, top + size + gap + 9f), date);
        } else {
            c.drawText(clock, pad, Ui.baseline(time, h / 2f), time);
            float used = pad + time.measureText(clock) + 12f;
            date.setTextSize(12f);
            String shortDay = new SimpleDateFormat("EEE d MMM", locale).format(now);
            if (w - pad - used >= date.measureText(shortDay)) {
                c.drawText(shortDay, used, Ui.baseline(date, h / 2f), date);
            }
        }
        c.restore();
    }
}
