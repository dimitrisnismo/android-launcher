package com.dimitrisnismo.thumb.pinhelper;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

/** Asks the phone's home app to pin one shortcut, logs what Android answered, and leaves. */
public final class Ask extends Activity {
    private static final String TAG = "ThumbPinHelper";

    private final Handler main = new Handler(Looper.getMainLooper());
    private boolean asked;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (asked) return;
        asked = true;
        // Android takes such a request only from an app that is in front; give it a moment to be.
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                ask();
                finish();
            }
        }, 400);
    }

    private void ask() {
        try {
            ShortcutManager shortcuts = getSystemService(ShortcutManager.class);
            boolean supported = shortcuts != null && shortcuts.isRequestPinShortcutSupported();
            Log.i(TAG, "supported=" + supported);
            if (!supported) return;
            Intent open = new Intent(Intent.ACTION_VIEW).setClass(this, Target.class);
            ShortcutInfo info = new ShortcutInfo.Builder(this, "demo page / 1")
                    .setShortLabel("Demo page")
                    .setLongLabel("Demo page from the pin helper")
                    .setIcon(Icon.createWithResource(this, android.R.drawable.star_big_on))
                    .setIntent(open)
                    .build();
            Log.i(TAG, "asked=" + shortcuts.requestPinShortcut(info, null));
        } catch (RuntimeException e) {
            Log.w(TAG, "asking failed", e);
        }
    }
}
