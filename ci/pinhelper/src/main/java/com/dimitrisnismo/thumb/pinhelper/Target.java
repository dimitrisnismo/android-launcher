package com.dimitrisnismo.thumb.pinhelper;

import android.app.Activity;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.widget.TextView;

/** The screen the helper's shortcut opens, so the check can see that the shortcut works. */
public final class Target extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView text = new TextView(this);
        text.setText("Pin helper target");
        text.setTextSize(22f);
        text.setGravity(Gravity.CENTER);
        setContentView(text);
        Log.i("ThumbPinHelper", "target opened");
    }
}
