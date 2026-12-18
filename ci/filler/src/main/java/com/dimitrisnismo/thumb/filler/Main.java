package com.dimitrisnismo.thumb.filler;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

/** An app that is only its name: something for a launcher to list, find and open. */
public final class Main extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView text = new TextView(this);
        text.setText(getApplicationInfo().loadLabel(getPackageManager()));
        text.setTextSize(28f);
        text.setGravity(Gravity.CENTER);
        setContentView(text);
    }
}
