package com.dimitrisnismo.thumb;

import android.content.Context;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.UserHandle;
import android.os.UserManager;
import android.util.Log;

import com.dimitrisnismo.thumb.core.Keys;
import com.dimitrisnismo.thumb.core.Shelf;

import java.util.ArrayList;
import java.util.List;

/**
 * Putting a shortcut on this launcher and taking it off again. A shortcut gets here in three
 * ways: another app asks for it ("Add to home screen" in a browser, see PinActivity), the user
 * picks one that an app offers to make (a direct dial, a setting), or the user pins one of the
 * shortcuts an app shows on a long press. Android keeps the list of what is pinned; the launcher
 * only says what to add and what to drop, and remembers where each one sits like it does for apps.
 */
final class Shortcuts {
    private static final String TAG = "ThumbLauncher";

    private Shortcuts() {}

    /** Android shows shortcuts to the phone's home app and to nobody else. */
    static boolean allowed(LauncherApps apps) {
        try {
            return apps != null && apps.hasShortcutHostPermission();
        } catch (RuntimeException e) {
            Log.w(TAG, "shortcut access unknown", e);
            return false;
        }
    }

    static long serial(Context ctx, UserHandle user) {
        try {
            UserManager users = (UserManager) ctx.getSystemService(Context.USER_SERVICE);
            return users == null || user == null ? 0L : users.getSerialNumberForUser(user);
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    /** The ids of an app's shortcuts that are on this launcher right now. */
    static List<String> pinnedIds(LauncherApps apps, String pkg, UserHandle user) {
        List<String> out = new ArrayList<>();
        LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
        q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
        q.setPackage(pkg);
        List<ShortcutInfo> found = apps.getShortcuts(q, user);
        if (found != null) {
            for (ShortcutInfo s : found) {
                if (s != null && s.getId() != null && !out.contains(s.getId())) out.add(s.getId());
            }
        }
        return out;
    }

    /** Says yes to an app's request to pin a shortcut. Returns the line to tell the user. */
    static int accept(Context ctx, LauncherApps.PinItemRequest request) {
        ShortcutInfo info;
        try {
            info = request.getShortcutInfo();
            if (info == null || !request.isValid() || !request.accept()) return R.string.pin_failed;
        } catch (RuntimeException e) {
            Log.w(TAG, "pin not accepted", e);
            return R.string.pin_failed;
        }
        return adopt(ctx, Keys.shortcut(info.getPackage(), info.getId(), serial(ctx, info.getUserHandle())));
    }

    /** Pins one of the shortcuts an app shows on a long press. Returns the line to tell the user. */
    static int pin(Context ctx, LauncherApps apps, ShortcutInfo info) {
        try {
            List<String> ids = pinnedIds(apps, info.getPackage(), info.getUserHandle());
            if (!ids.contains(info.getId())) ids.add(info.getId());
            apps.pinShortcuts(info.getPackage(), ids, info.getUserHandle());
        } catch (RuntimeException e) {
            Log.w(TAG, "shortcut not pinned", e);
            return R.string.pin_failed;
        }
        return adopt(ctx, Keys.shortcut(info.getPackage(), info.getId(), serial(ctx, info.getUserHandle())));
    }

    /** Takes a shortcut off this launcher for good. */
    static boolean remove(LauncherApps apps, AppEntry shortcut) {
        try {
            List<String> ids = pinnedIds(apps, shortcut.shortcutPackage, shortcut.user);
            ids.remove(shortcut.shortcutId);
            apps.pinShortcuts(shortcut.shortcutPackage, ids, shortcut.user);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "shortcut not removed", e);
            return false;
        }
    }

    /**
     * A shortcut that just arrived gets the last place on the home screen when there is one, so
     * that nothing already there moves; "Move closer to the thumb" in its menu brings it in front.
     * Either way it is among the apps from now on. Returns the line that says where it went.
     */
    static int adopt(Context ctx, String key) {
        Store store = Store.of(ctx);
        Shelf shelf = store.shelf;
        LauncherActivity home = LauncherActivity.current();
        shelf.unhide(key);
        boolean onHome = shelf.isPinned(key);
        if (!onHome && shelf.folderOf(key) == null) {
            int taken = home != null ? home.pinnedOnHome() : shelf.pins().size();
            int places = home != null ? home.homePlacesNow() : store.setup().places();
            if (taken < places) {
                shelf.pinFar(key);
                onHome = true;
            }
        }
        store.saveShelf();
        Log.i(TAG, "shortcut added " + key + (onHome ? " on home" : " among the apps"));
        if (home != null) home.shortcutsChanged();
        return onHome ? R.string.pin_done : R.string.pin_done_apps;
    }
}
