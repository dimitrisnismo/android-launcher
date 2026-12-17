package com.dimitrisnismo.thumb.core;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides what is shown where: which apps and folders sit on the home screen, and what the open
 * menu lists in each tab. Pure logic, no Android.
 */
public final class Library {
    private Library() {}

    public static final class Lists {
        /** The home screen: apps and folders, nearest the thumb first. */
        public final List<String> home = new ArrayList<>();
        /** The open menu in the chosen tab, nearest the thumb first. */
        public final List<String> ranked = new ArrayList<>();
    }

    /**
     * @param rankedKeys every installed app, most used first
     * @param categories each app's automatic tab
     * @param tab the tab to list; {@link Categories#ALL} for everything, arranged the user's way
     * @param homeCount how many places the home screen has in the current layout
     * @param fill whether free places on the home screen fill up with the most used apps
     */
    public static Lists build(List<String> rankedKeys, Shelf shelf, Map<String, String> categories,
            String tab, int homeCount, boolean fill) {
        Lists out = new Lists();
        Set<String> present = new HashSet<>();
        for (String k : rankedKeys) {
            if (!shelf.isHidden(k)) present.add(k);
        }

        // Everything at the top level. The pins the user put in front come first, then everything
        // else by use, with a folder standing where its most used app would. The pins kept at the
        // far end take the last places of the home screen: behind the most used apps that fill it,
        // in front of the ones that do not fit.
        List<String> near = new ArrayList<>();
        List<String> far = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String id : shelf.pins()) {
            if (!usable(id, shelf, present) || !seen.add(id)) continue;
            (shelf.isFar(id) ? far : near).add(id);
        }
        List<String> byUse = new ArrayList<>();
        for (String k : rankedKeys) {
            if (!present.contains(k)) continue;
            Shelf.Folder f = shelf.folderOf(k);
            String id = f == null ? k : f.id;
            if (seen.add(id)) byUse.add(id);
        }
        int pinned = near.size() + far.size();
        int places = Math.max(0, homeCount);
        int filled = fill ? Math.min(byUse.size(), Math.max(0, places - pinned)) : 0;
        List<String> top = new ArrayList<>(near);
        top.addAll(byUse.subList(0, filled));
        top.addAll(far);
        top.addAll(byUse.subList(filled, byUse.size()));

        int homeSize = Math.min(places, fill ? top.size() : pinned);
        out.home.addAll(top.subList(0, homeSize));

        if (tab == null || Categories.ALL.equals(tab)) {
            out.ranked.addAll(top);
        } else {
            // A tab is a plain view by kind: every app of that kind, folders or not.
            for (String k : rankedKeys) {
                if (present.contains(k) && tab.equals(category(k, shelf, categories))) out.ranked.add(k);
            }
        }
        return out;
    }

    private static boolean usable(String id, Shelf shelf, Set<String> present) {
        if (Shelf.isFolder(id)) {
            Shelf.Folder f = shelf.folder(id);
            if (f == null) return false;
            for (String a : f.apps) {
                if (present.contains(a)) return true;
            }
            return false;
        }
        return present.contains(id) && shelf.folderOf(id) == null;
    }

    /** The tab an app belongs to: the user's choice when there is one, the automatic one otherwise. */
    public static String category(String key, Shelf shelf, Map<String, String> categories) {
        String own = shelf.tabOf(key);
        if (own != null) return own;
        String auto = categories.get(key);
        return auto == null ? Categories.MORE : auto;
    }

    /** The tabs worth showing, in their fixed order: "all" first, then every kind that has an app. */
    public static List<String> tabs(List<String> rankedKeys, Shelf shelf, Map<String, String> categories) {
        Set<String> used = new HashSet<>();
        for (String k : rankedKeys) {
            if (!shelf.isHidden(k)) used.add(category(k, shelf, categories));
        }
        List<String> out = new ArrayList<>();
        out.add(Categories.ALL);
        for (String c : Categories.ORDER) {
            if (used.contains(c)) out.add(c);
        }
        return out;
    }

    /** A folder's apps that are installed and not hidden, most used first. */
    public static List<String> members(Shelf.Folder folder, List<String> rankedKeys, Shelf shelf) {
        List<String> out = new ArrayList<>();
        if (folder == null) return out;
        for (String k : rankedKeys) {
            if (folder.apps.contains(k) && !shelf.isHidden(k)) out.add(k);
        }
        return out;
    }

    /** How many pins are really on show; a full home screen cannot take another. */
    public static int pinnedOnHome(List<String> rankedKeys, Shelf shelf) {
        Set<String> present = new HashSet<>();
        for (String k : rankedKeys) {
            if (!shelf.isHidden(k)) present.add(k);
        }
        int n = 0;
        for (String id : shelf.pins()) {
            if (usable(id, shelf, present)) n++;
        }
        return n;
    }
}
