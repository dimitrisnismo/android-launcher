package com.dimitrisnismo.thumb;

import android.appwidget.AppWidgetHost;
import android.content.Context;
import android.util.Log;

/**
 * The one widget host of the whole app. Android keys a host by its id, so two home screens alive
 * at once (the one opened from the app's icon, and the one the system starts as Home) must not
 * each start and stop it: the one going away would silence the widgets of the one arriving.
 * Here listening starts with the first screen that needs it and stops with the last.
 */
final class Widgets {
    static final int HOST_ID = 0x7468;
    private static final String TAG = "ThumbWidgets";

    private static AppWidgetHost host;
    private static int users;

    private Widgets() {}

    static synchronized AppWidgetHost host(Context context) {
        if (host == null) host = new AppWidgetHost(context.getApplicationContext(), HOST_ID);
        return host;
    }

    static synchronized void start(Context context) {
        if (users++ > 0) return;
        try {
            host(context).startListening();
        } catch (RuntimeException e) {
            Log.w(TAG, "widget host did not start", e);
        }
    }

    static synchronized void stop() {
        if (users == 0 || --users > 0 || host == null) return;
        try {
            host.stopListening();
        } catch (RuntimeException e) {
            Log.w(TAG, "widget host did not stop", e);
        }
    }
}
