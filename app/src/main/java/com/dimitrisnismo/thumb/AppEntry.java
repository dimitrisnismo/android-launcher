package com.dimitrisnismo.thumb;

import android.content.ComponentName;
import android.graphics.Bitmap;
import android.os.UserHandle;

import com.dimitrisnismo.thumb.core.Initials;

/** One launchable app as the launcher shows it. */
final class AppEntry {
    final ComponentName component;
    final UserHandle user;
    final String label;
    /** Stable id for counting launches: component plus profile. */
    final String key;
    final String initial;
    /** Lower case, no accents, for search. */
    final String folded;
    final Bitmap icon;

    AppEntry(ComponentName component, UserHandle user, String label, String key, Bitmap icon) {
        this.component = component;
        this.user = user;
        this.label = label;
        this.key = key;
        this.icon = icon;
        this.initial = Initials.of(label);
        this.folded = Initials.fold(label);
    }

    @Override
    public String toString() {
        return label;
    }
}
