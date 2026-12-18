package com.dimitrisnismo.thumb;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Toast;

/**
 * Answers another app's "Add to home screen". Android starts this over the app that asked, with
 * the shortcut it wants kept. The user says yes or no at the bottom of the screen, where the
 * thumb is; on yes the shortcut is pinned and takes a place on the home screen.
 */
public final class PinActivity extends Activity {
    private static final String TAG = "ThumbLauncher";

    private Dialog dialog;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ui.init(this);
        // The app that asked stays in view behind the question, its status bar included.
        Window own = getWindow();
        own.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        own.setStatusBarColor(Color.TRANSPARENT);
        own.setNavigationBarColor(Color.TRANSPARENT);
        final LauncherApps apps = (LauncherApps) getSystemService(Context.LAUNCHER_APPS_SERVICE);
        LauncherApps.PinItemRequest found = null;
        ShortcutInfo info = null;
        try {
            found = apps == null ? null : apps.getPinItemRequest(getIntent());
            if (found != null && found.isValid()
                    && found.getRequestType() == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT) {
                info = found.getShortcutInfo();
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "pin request not readable", e);
        }
        if (info == null) {
            finish();
            return;
        }
        final LauncherApps.PinItemRequest request = found;

        CharSequence label = info.getShortLabel();
        if (label == null || label.length() == 0) label = info.getLongLabel();
        if (label == null || label.length() == 0) label = info.getPackage();
        Drawable icon = null;
        try {
            icon = apps.getShortcutBadgedIconDrawable(info, getResources().getDisplayMetrics().densityDpi);
        } catch (RuntimeException e) {
            Log.w(TAG, "no picture for the shortcut", e);
        }
        Log.i(TAG, "pin request " + info.getPackage() + " \"" + label + "\"");

        AlertDialog d = new AlertDialog.Builder(this, LauncherActivity.DIALOG_THEME)
                .setTitle(R.string.pin_title)
                .setMessage(label)
                .setIcon(icon)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.pin_add, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dlg, int which) {
                        int said = Shortcuts.accept(PinActivity.this, request);
                        Toast.makeText(getApplicationContext(), said, Toast.LENGTH_SHORT).show();
                    }
                })
                .create();
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override
            public void onDismiss(DialogInterface dlg) {
                dialog = null;
                finish();
            }
        });
        Window w = d.getWindow();
        if (w != null) {
            w.setGravity(Gravity.BOTTOM);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.y = Math.round(28f * getResources().getDisplayMetrics().density);
            w.setAttributes(lp);
        }
        dialog = d;
        try {
            d.show();
        } catch (RuntimeException e) {
            Log.w(TAG, "pin question not shown", e);
            dialog = null;
            finish();
        }
    }

    @Override
    protected void onDestroy() {
        Dialog d = dialog;
        dialog = null;
        if (d != null) {
            try {
                d.setOnDismissListener(null);
                d.dismiss();
            } catch (RuntimeException e) {
                Log.w(TAG, "pin question already gone", e);
            }
        }
        super.onDestroy();
    }
}
