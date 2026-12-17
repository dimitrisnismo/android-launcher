package com.dimitrisnismo.thumb;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;

/** Calls whose shape depends on the Android version. */
final class Compat {
    private Compat() {}

    /** Registers for system broadcasts only (time, battery); nothing outside the system can send to it. */
    static Intent registerSystem(Context context, BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= 33) {
            return context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        }
        return context.registerReceiver(receiver, filter);
    }
}
