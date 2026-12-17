package com.dimitrisnismo.thumb.core;

import java.nio.charset.StandardCharsets;

/**
 * The ids of the things in the app zone that are not apps. An app's id is its component and
 * profile ("pkg/.Main#0"), a folder's starts with "f:" (see Shelf), a pinned shortcut's with "sc:".
 * Pure logic, no Android.
 */
public final class Keys {
    public static final String SHORTCUT = "sc:";

    private Keys() {}

    /**
     * A shortcut the user put on the launcher: the app it comes from, its id in that app and the
     * profile. Apps choose their shortcut ids freely, so the id is written in a form that is safe
     * on one line of text whatever it holds.
     */
    public static String shortcut(String pkg, String id, long profile) {
        return SHORTCUT + pkg + "/" + safe(id) + "#" + profile;
    }

    public static boolean isShortcut(String key) {
        return key != null && key.startsWith(SHORTCUT);
    }

    /** Letters, digits, dot, dash and underscore stay; every other byte of the UTF-8 text becomes %XX. */
    static String safe(String s) {
        if (s == null) return "";
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        StringBuilder b = new StringBuilder(bytes.length + 8);
        for (byte raw : bytes) {
            int c = raw & 0xff;
            boolean plain = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '.' || c == '-' || c == '_';
            if (plain) {
                b.append((char) c);
            } else {
                b.append('%').append(HEX[c >> 4]).append(HEX[c & 15]);
            }
        }
        return b.toString();
    }

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();
}
