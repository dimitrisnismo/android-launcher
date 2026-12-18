package com.dimitrisnismo.thumb.pinhelper;

import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.lang.reflect.Method;

/**
 * A finger with real timing, for the emulator check. "adb shell input swipe" waits for the app to
 * finish with each touch before it sends the next, so on a slow emulator its touches come far
 * apart, and Android takes a finger whose last touch is more than 40 ms before the lift to have
 * stopped: such a swipe can never be a flick. A touch screen reports a finger every few
 * milliseconds whatever the app is doing. This does the same: it sends its touches on a clock.
 *
 * It is no part of the helper app's screens. The check runs it the way the "input" command itself
 * is run, as the shell:
 *
 *   CLASSPATH=/data/local/tmp/helper.apk app_process /system/bin \
 *       com.dimitrisnismo.thumb.pinhelper.Finger swipe x1 y1 x2 y2 moveMs [restMs]
 *
 * The finger goes down at the first point, travels to the second in moveMs, rests there for
 * restMs (0 unless given) and lifts.
 */
public final class Finger {
    private static final int ASYNC = 0;
    private static final int WAIT_FOR_FINISH = 2;
    private static final long STEP = 8;

    private Finger() {}

    public static void main(String[] args) {
        try {
            if (args.length < 6 || !"swipe".equals(args[0])) {
                System.out.println("finger: usage: swipe x1 y1 x2 y2 moveMs [restMs]");
                return;
            }
            float x1 = Float.parseFloat(args[1]);
            float y1 = Float.parseFloat(args[2]);
            float x2 = Float.parseFloat(args[3]);
            float y2 = Float.parseFloat(args[4]);
            long move = Math.max(STEP * 2, Long.parseLong(args[5]));
            long rest = args.length > 6 ? Math.max(0, Long.parseLong(args[6])) : 0;
            swipe(x1, y1, x2, y2, move, rest);
        } catch (Throwable t) {
            System.out.println("finger: failed: " + t);
            Throwable cause = t.getCause();
            if (cause != null) System.out.println("finger: cause: " + cause);
        }
    }

    @SuppressWarnings("deprecation")
    private static void swipe(float x1, float y1, float x2, float y2, long move, long rest) throws Exception {
        try {
            Looper.prepareMainLooper();
        } catch (Throwable ignored) {
            // Already there, or not needed on this version.
        }
        Object manager = inputManager();
        Method inject = manager.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
        int device = touchScreen();

        int sent = 0;
        long down = SystemClock.uptimeMillis();
        send(manager, inject, down, down, MotionEvent.ACTION_DOWN, x1, y1, device, ASYNC);
        sent++;
        // Where the finger is depends on the clock alone. If this program is held up for a
        // moment, the touches it missed are simply missing, as when a screen skips a report;
        // sending them late in a burst would describe a finger that leapt and then crawled.
        long lastMove = down;
        long late = 0;
        while (true) {
            long now = SystemClock.uptimeMillis();
            long next = lastMove + STEP;
            if (next > now) {
                Thread.sleep(next - now);
                now = SystemClock.uptimeMillis();
            }
            late = Math.max(late, now - next);
            float t = Math.min(1f, (float) (now - down) / move);
            lastMove = now;
            send(manager, inject, down, now, MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * t, y1 + (y2 - y1) * t, device, ASYNC);
            sent++;
            if (t >= 1f) break;
        }
        // A finger lifts a moment after its last touch was reported, or after it rested.
        Thread.sleep(rest > 0 ? rest : STEP);
        long up = SystemClock.uptimeMillis();
        send(manager, inject, down, up, MotionEvent.ACTION_UP, x2, y2, device, WAIT_FOR_FINISH);
        sent++;
        System.out.println("finger: sent=" + sent + " took=" + (up - down) + "ms lift_after=" + (up - lastMove)
                + "ms longest_gap=" + (STEP + late) + "ms");
    }

    /** The class that injects touches: one name from Android 14 on, another before. */
    private static Object inputManager() throws Exception {
        Class<?> c;
        try {
            c = Class.forName("android.hardware.input.InputManagerGlobal");
        } catch (ClassNotFoundException e) {
            c = Class.forName("android.hardware.input.InputManager");
        }
        return c.getDeclaredMethod("getInstance").invoke(null);
    }

    private static int touchScreen() {
        try {
            for (int id : InputDevice.getDeviceIds()) {
                InputDevice d = InputDevice.getDevice(id);
                if (d != null && d.supportsSource(InputDevice.SOURCE_TOUCHSCREEN)) return id;
            }
        } catch (Throwable ignored) {
            // The default device will do.
        }
        return 0;
    }

    private static void send(Object manager, Method inject, long down, long when, int action, float x, float y,
            int device, int mode) throws Exception {
        MotionEvent.PointerProperties[] props = {new MotionEvent.PointerProperties()};
        props[0].id = 0;
        props[0].toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords[] coords = {new MotionEvent.PointerCoords()};
        coords[0].x = x;
        coords[0].y = y;
        coords[0].pressure = action == MotionEvent.ACTION_UP ? 0f : 1f;
        coords[0].size = 1f;
        MotionEvent e = MotionEvent.obtain(down, when, action, 1, props, coords, 0, 0, 1f, 1f, device, 0,
                InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            MotionEvent.class.getMethod("setDisplayId", int.class).invoke(e, 0);
        } catch (Throwable ignored) {
            // Without it the touch goes to the display in front, which is the same one here.
        }
        inject.invoke(manager, e, mode);
        e.recycle();
    }
}
