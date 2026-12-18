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
        /**
         * What belongs on the home screen, in the order it would have by itself: what the user
         * put there, then the most used apps. {@link #settle} gives each its place.
         */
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
        // in front of the ones that do not fit. What the user took off the home screen never fills
        // a free place again, however much it is used.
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
        int free = fill ? Math.max(0, places - pinned) : 0;
        List<String> filling = new ArrayList<>();
        List<String> others = new ArrayList<>();
        for (String id : byUse) {
            (filling.size() < free && !shelf.isAway(id) ? filling : others).add(id);
        }
        List<String> top = new ArrayList<>(near);
        top.addAll(filling);
        top.addAll(far);
        top.addAll(others);

        int homeSize = Math.min(places, pinned + filling.size());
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

    /**
     * The home screen with everything that stood on it before still in its place. Only what is
     * new takes the places that came free, in the order given, so nothing moves that the user
     * did not move: an app put on the home screen takes the place of the one that made room for
     * it, and when an app leaves, the one that comes instead stands where it stood. Something
     * whose place no longer exists (the home screen got smaller) takes the first free one.
     *
     * @param home what belongs on the home screen now, as {@link #build} lists it
     * @param before what stood there last time, place by place
     */
    public static List<String> settle(List<String> home, List<String> before) {
        int n = home.size();
        String[] at = new String[n];
        Set<String> now = new HashSet<>(home);
        Set<String> placed = new HashSet<>();
        for (int i = 0; i < n && i < before.size(); i++) {
            String id = before.get(i);
            if (now.contains(id) && placed.add(id)) at[i] = id;
        }
        int next = 0;
        for (String id : home) {
            if (!placed.add(id)) continue;
            while (next < n && at[next] != null) next++;
            if (next >= n) break;
            at[next] = id;
        }
        List<String> out = new ArrayList<>(n);
        for (String id : at) {
            if (id != null) out.add(id);
        }
        return out;
    }

    /**
     * The "all" list with the home screen's part in the order the home screen shows it. The
     * layouts whose menu grows out of the home screen (the Fan, the Column) start from exactly
     * what is already there, so nothing jumps when the menu opens.
     *
     * @param lists what {@link #build} made for the "all" tab
     * @param placed its home list after {@link #settle}
     */
    public static List<String> lineUp(Lists lists, List<String> placed) {
        List<String> out = new ArrayList<>(placed);
        Set<String> there = new HashSet<>(placed);
        for (String id : lists.ranked) {
            if (there.add(id)) out.add(id);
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
