package com.dimitrisnismo.thumb;

import android.content.ComponentName;
import android.graphics.Bitmap;
import android.os.UserHandle;

import com.dimitrisnismo.thumb.core.Initials;

import java.util.Collections;
import java.util.List;

/**
 * One thing the launcher shows in the app zone: a launchable app, a shortcut the user put there
 * (a web page, a contact, something inside an app), or a folder of these.
 */
final class AppEntry {
    /** Null for a folder and for a shortcut. */
    final ComponentName component;
    final UserHandle user;
    final String label;
    /** Stable id: component plus profile for an app, see Keys for a shortcut, the folder's id for a folder. */
    final String key;
    final String initial;
    /** Lower case, no accents, for search. */
    final String folded;
    final Bitmap icon;
    /** The tab the app falls into by itself; null for a folder. */
    final String category;
    /** A folder's apps, most used first; null for an app. */
    final List<AppEntry> members;
    /** For a shortcut: the app it comes from and its id there. Null for anything else. */
    final String shortcutPackage;
    final String shortcutId;
    /** For a shortcut: when its app last changed anything about it, so an unchanged one keeps its picture. */
    final long stamp;

    AppEntry(ComponentName component, UserHandle user, String label, String key, Bitmap icon, String category) {
        this(component, user, label, key, icon, category, null, null, null, 0L);
    }

    private AppEntry(ComponentName component, UserHandle user, String label, String key, Bitmap icon,
            String category, List<AppEntry> members, String shortcutPackage, String shortcutId, long stamp) {
        this.component = component;
        this.user = user;
        this.label = label;
        this.key = key;
        this.icon = icon;
        this.category = category;
        this.members = members;
        this.shortcutPackage = shortcutPackage;
        this.shortcutId = shortcutId;
        this.stamp = stamp;
        this.initial = Initials.of(label);
        this.folded = Initials.fold(label);
    }

    static AppEntry folder(String id, String name, Bitmap icon, List<AppEntry> members) {
        return new AppEntry(null, null, name, id, icon, null, Collections.unmodifiableList(members), null, null, 0L);
    }

    static AppEntry shortcut(String pkg, String id, UserHandle user, String label, String key, Bitmap icon,
            String category, long stamp) {
        return new AppEntry(null, user, label, key, icon, category, null, pkg, id, stamp);
    }

    boolean isFolder() {
        return members != null;
    }

    boolean isShortcut() {
        return shortcutId != null;
    }

    @Override
    public String toString() {
        return label;
    }
}
