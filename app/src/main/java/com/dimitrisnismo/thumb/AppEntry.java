package com.dimitrisnismo.thumb;

import android.content.ComponentName;
import android.graphics.Bitmap;
import android.os.UserHandle;

import com.dimitrisnismo.thumb.core.Initials;

import java.util.Collections;
import java.util.List;

/** One thing the launcher shows in the app zone: a launchable app, or a folder of them. */
final class AppEntry {
    /** Null for a folder. */
    final ComponentName component;
    final UserHandle user;
    final String label;
    /** Stable id: component plus profile for an app, the folder's id for a folder. */
    final String key;
    final String initial;
    /** Lower case, no accents, for search. */
    final String folded;
    final Bitmap icon;
    /** The tab the app falls into by itself; null for a folder. */
    final String category;
    /** A folder's apps, most used first; null for an app. */
    final List<AppEntry> members;

    AppEntry(ComponentName component, UserHandle user, String label, String key, Bitmap icon, String category) {
        this(component, user, label, key, icon, category, null);
    }

    private AppEntry(ComponentName component, UserHandle user, String label, String key, Bitmap icon,
            String category, List<AppEntry> members) {
        this.component = component;
        this.user = user;
        this.label = label;
        this.key = key;
        this.icon = icon;
        this.category = category;
        this.members = members;
        this.initial = Initials.of(label);
        this.folded = Initials.fold(label);
    }

    static AppEntry folder(String id, String name, Bitmap icon, List<AppEntry> members) {
        return new AppEntry(null, null, name, id, icon, null, Collections.unmodifiableList(members));
    }

    boolean isFolder() {
        return members != null;
    }

    @Override
    public String toString() {
        return label;
    }
}
