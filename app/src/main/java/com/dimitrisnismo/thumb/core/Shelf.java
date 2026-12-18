package com.dimitrisnismo.thumb.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the user has arranged by hand: the apps and folders put on the home screen and the ones
 * taken off it, the folders and what is in them, the hidden apps, and the tab chosen for an app
 * when the automatic one was wrong. Everything is kept by app key, so it survives an app being
 * away for a while. Which place each thing has on the home screen is kept elsewhere (see
 * {@link Library#settle}): this only says what belongs there.
 * Pure logic, no Android.
 */
public final class Shelf {
    /** Folder ids start with this; app keys never do. */
    public static final String FOLDER = "f:";

    public static final class Folder {
        public final String id;
        public String name;
        /** App keys, in the order they were added. */
        public final List<String> apps = new ArrayList<>();

        Folder(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private final List<String> pins = new ArrayList<>();
    /**
     * The pins kept at the far end of the home screen, after the most used apps instead of in
     * front of them. In {@link #pins} they are always the last ones.
     */
    private final Set<String> far = new HashSet<>();
    /** Taken off the home screen by hand: being used a lot never brings these back there. */
    private final Set<String> away = new LinkedHashSet<>();
    private final List<Folder> folders = new ArrayList<>();
    private final Set<String> hidden = new LinkedHashSet<>();
    private final Map<String, String> tabs = new LinkedHashMap<>();
    private int nextFolder = 1;

    public static boolean isFolder(String id) {
        return id != null && id.startsWith(FOLDER);
    }

    // ---- pins -----------------------------------------------------------------------------------

    public List<String> pins() {
        return Collections.unmodifiableList(pins);
    }

    public boolean isPinned(String id) {
        return pins.contains(id);
    }

    /**
     * Puts something on the home screen to stay: it is there however little it is used. In the
     * line of pins it comes after the ones already there and before the far ones.
     */
    public boolean pin(String id) {
        if (id == null || pins.contains(id)) return false;
        away.remove(id);
        pins.add(firstFar(), id);
        return true;
    }

    /**
     * Pins at the far end of the home screen: the last place, behind the most used apps. Nothing
     * that is already there moves; only the least used app makes room. For things that arrive
     * from outside (a shortcut another app asked to add) rather than being put first by hand.
     */
    public boolean pinFar(String id) {
        if (id == null || pins.contains(id)) return false;
        away.remove(id);
        pins.add(id);
        far.add(id);
        return true;
    }

    /** True for a pin that sits behind the most used apps. */
    public boolean isFar(String id) {
        return far.contains(id);
    }

    public boolean unpin(String id) {
        far.remove(id);
        return pins.remove(id);
    }

    /**
     * Takes something off the home screen for good: it stops being pinned, and however much it
     * is used it does not come back by itself. Only putting it there again by hand undoes this.
     */
    public boolean sendAway(String id) {
        if (id == null) return false;
        boolean was = unpin(id);
        return away.add(id) || was;
    }

    /** True for something the user took off the home screen. */
    public boolean isAway(String id) {
        return away.contains(id);
    }

    /** Where the far pins begin in {@link #pins}; its size when there are none. */
    private int firstFar() {
        for (int i = 0; i < pins.size(); i++) {
            if (far.contains(pins.get(i))) return i;
        }
        return pins.size();
    }

    // ---- folders --------------------------------------------------------------------------------

    public List<Folder> folders() {
        return Collections.unmodifiableList(folders);
    }

    public Folder folder(String id) {
        for (Folder f : folders) {
            if (f.id.equals(id)) return f;
        }
        return null;
    }

    public Folder folderOf(String appKey) {
        for (Folder f : folders) {
            if (f.apps.contains(appKey)) return f;
        }
        return null;
    }

    /**
     * A new folder holding one app. It appears exactly where the app was: in the app's pinned
     * place when it was pinned, and otherwise wherever the app's use puts it (see Library).
     */
    public Folder newFolder(String name, String appKey) {
        Folder f = new Folder(FOLDER + nextFolder++, clean(name));
        folders.add(f);
        int at = pins.indexOf(appKey);
        boolean wasFar = far.contains(appKey);
        take(appKey);
        f.apps.add(appKey);
        if (at >= 0) {
            pins.add(Math.min(at, pins.size()), f.id);
            if (wasFar) far.add(f.id);
        }
        return f;
    }

    /** Puts an app in a folder; it leaves any other folder and stops being pinned on its own. */
    public boolean addToFolder(String folderId, String appKey) {
        Folder f = folder(folderId);
        if (f == null || appKey == null || f.apps.contains(appKey)) return false;
        take(appKey);
        f.apps.add(appKey);
        return true;
    }

    /** Takes an app out of its folder. A folder left empty goes away. */
    public boolean removeFromFolder(String appKey) {
        Folder f = folderOf(appKey);
        if (f == null) return false;
        f.apps.remove(appKey);
        if (f.apps.isEmpty()) deleteFolder(f.id);
        return true;
    }

    /** Removes the folder; its apps go back among the others. */
    public boolean deleteFolder(String id) {
        Folder f = folder(id);
        if (f == null) return false;
        folders.remove(f);
        unpin(id);
        away.remove(id);
        return true;
    }

    public boolean rename(String id, String name) {
        Folder f = folder(id);
        String n = clean(name);
        if (f == null || n.isEmpty() || n.equals(f.name)) return false;
        f.name = n;
        return true;
    }

    /** Frees an app from wherever it is (its own pin, another folder) before it goes somewhere new. */
    private void take(String appKey) {
        unpin(appKey);
        Folder old = folderOf(appKey);
        if (old != null) {
            old.apps.remove(appKey);
            if (old.apps.isEmpty()) deleteFolder(old.id);
        }
    }

    private static String clean(String name) {
        return name == null ? "" : name.replace('\n', ' ').replace('\t', ' ').trim();
    }

    // ---- hidden apps and tabs ---------------------------------------------------------------------

    public Set<String> hidden() {
        return Collections.unmodifiableSet(hidden);
    }

    public boolean isHidden(String appKey) {
        return hidden.contains(appKey);
    }

    /** A hidden app leaves the home screen and its folder; search still finds it. */
    public boolean hide(String appKey) {
        if (appKey == null || !hidden.add(appKey)) return false;
        take(appKey);
        return true;
    }

    public boolean unhide(String appKey) {
        return hidden.remove(appKey);
    }

    /** Drops every trace of something that is gone for good (a shortcut the user removed). */
    public boolean forget(String key) {
        boolean any = unpin(key);
        any |= away.remove(key);
        any |= removeFromFolder(key);
        any |= hidden.remove(key);
        any |= tabs.remove(key) != null;
        return any;
    }

    /** The tab the user chose for this app, or null when the automatic one stands. */
    public String tabOf(String appKey) {
        return tabs.get(appKey);
    }

    public void setTab(String appKey, String tab) {
        if (appKey == null) return;
        if (tab == null || tab.isEmpty()) {
            tabs.remove(appKey);
        } else {
            tabs.put(appKey, tab);
        }
    }

    // ---- saving -----------------------------------------------------------------------------------

    /** One line per fact, tab-separated; names are escaped so any text is safe. */
    public String encode() {
        StringBuilder b = new StringBuilder("v1\n");
        b.append("N\t").append(nextFolder).append('\n');
        for (Folder f : folders) {
            b.append("F\t").append(f.id).append('\t').append(escape(f.name));
            for (String a : f.apps) b.append('\t').append(escape(a));
            b.append('\n');
        }
        // "P" in front of the most used apps, "Q" behind them; a version that knows no "Q" skips it.
        for (String p : pins) b.append(far.contains(p) ? "Q\t" : "P\t").append(escape(p)).append('\n');
        // "X": taken off the home screen. A version that knows no "X" skips it and loses nothing else.
        for (String x : away) b.append("X\t").append(escape(x)).append('\n');
        for (String h : hidden) b.append("H\t").append(escape(h)).append('\n');
        for (Map.Entry<String, String> t : tabs.entrySet()) {
            b.append("T\t").append(escape(t.getKey())).append('\t').append(escape(t.getValue())).append('\n');
        }
        return b.toString();
    }

    /** Reads what {@link #encode} wrote. Anything it does not understand is skipped, never fatal. */
    public static Shelf decode(String text) {
        Shelf s = new Shelf();
        if (text == null || text.isEmpty()) return s;
        int maxFolder = 0;
        List<String> farRead = new ArrayList<>();
        for (String line : text.split("\n")) {
            if (line.isEmpty() || line.equals("v1")) continue;
            String[] p = line.split("\t", -1);
            for (int i = 1; i < p.length; i++) p[i] = unescape(p[i]);
            try {
                if (p[0].equals("N") && p.length >= 2) {
                    s.nextFolder = Math.max(1, Integer.parseInt(p[1]));
                } else if (p[0].equals("F") && p.length >= 3 && isFolder(p[1]) && s.folder(p[1]) == null) {
                    int number = Integer.parseInt(p[1].substring(FOLDER.length()));
                    Folder f = new Folder(p[1], clean(p[2]));
                    for (int i = 3; i < p.length; i++) {
                        if (!p[i].isEmpty() && !f.apps.contains(p[i]) && s.folderOf(p[i]) == null) f.apps.add(p[i]);
                    }
                    if (!f.apps.isEmpty()) {
                        s.folders.add(f);
                        maxFolder = Math.max(maxFolder, number);
                    }
                } else if (p[0].equals("P") && p.length >= 2 && !p[1].isEmpty() && !s.pins.contains(p[1])) {
                    s.pins.add(p[1]);
                } else if (p[0].equals("Q") && p.length >= 2 && !p[1].isEmpty() && !farRead.contains(p[1])) {
                    farRead.add(p[1]);
                } else if (p[0].equals("X") && p.length >= 2 && !p[1].isEmpty()) {
                    s.away.add(p[1]);
                } else if (p[0].equals("H") && p.length >= 2 && !p[1].isEmpty()) {
                    s.hidden.add(p[1]);
                } else if (p[0].equals("T") && p.length >= 3 && !p[1].isEmpty() && !p[2].isEmpty()) {
                    s.tabs.put(p[1], p[2]);
                }
            } catch (NumberFormatException e) {
                // A damaged line: leave it out and keep the rest.
            }
        }
        // The far pins go last whatever order the lines came in.
        for (String id : farRead) {
            if (!s.pins.contains(id)) {
                s.pins.add(id);
                s.far.add(id);
            }
        }
        // Tidy up whatever a damaged save could leave behind.
        for (int i = s.pins.size() - 1; i >= 0; i--) {
            String id = s.pins.get(i);
            if (isFolder(id) ? s.folder(id) == null : s.folderOf(id) != null || s.hidden.contains(id)) s.unpin(id);
        }
        for (String h : new ArrayList<>(s.hidden)) {
            Folder f = s.folderOf(h);
            if (f != null) s.removeFromFolder(h);
        }
        // Nothing is both on the home screen to stay and taken off it; a folder that is gone is neither.
        for (String x : new ArrayList<>(s.away)) {
            if (s.pins.contains(x) || (isFolder(x) && s.folder(x) == null)) s.away.remove(x);
        }
        s.nextFolder = Math.max(s.nextFolder, maxFolder + 1);
        return s;
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder(s.length() + 4);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') {
                b.append("\\\\");
            } else if (c == '\t') {
                b.append("\\t");
            } else if (c == '\n') {
                b.append("\\n");
            } else if (c == '\r') {
                b.append(' ');
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                b.append(n == 't' ? '\t' : n == 'n' ? '\n' : n);
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }
}
