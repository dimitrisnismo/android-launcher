package com.dimitrisnismo.thumb.core;

import java.text.Normalizer;
import java.util.Locale;

/** First letters and search-friendly text for app names, in any alphabet. Pure logic, no Android. */
public final class Initials {
    public static final String OTHER = "#";

    private Initials() {}

    /** Upper-case first letter without accents, or "#" when the name does not start with a letter. */
    public static String of(String label) {
        if (label == null) return OTHER;
        for (int i = 0; i < label.length(); ) {
            int cp = label.codePointAt(i);
            if (Character.isLetter(cp)) {
                String ch = stripMarks(new String(Character.toChars(cp))).toUpperCase(Locale.ROOT);
                if (ch.isEmpty()) return OTHER;
                return new String(Character.toChars(ch.codePointAt(0)));
            }
            if (Character.isDigit(cp)) return OTHER;
            i += Character.charCount(cp);
        }
        return OTHER;
    }

    /** Lower case, no accents: "Ρυθμίσεις" and "ρυθμισεις" compare equal. */
    public static String fold(String s) {
        if (s == null) return "";
        String t = stripMarks(s).toLowerCase(Locale.ROOT);
        // Greek final sigma folds to the ordinary one so a search matches either.
        return t.replace('\u03c2', '\u03c3').trim();
    }

    private static String stripMarks(String s) {
        String d = Normalizer.normalize(s, Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(d.length());
        for (int i = 0; i < d.length(); ) {
            int cp = d.codePointAt(i);
            int type = Character.getType(cp);
            if (type != Character.NON_SPACING_MARK && type != Character.ENCLOSING_MARK
                    && type != Character.COMBINING_SPACING_MARK) {
                b.appendCodePoint(cp);
            }
            i += Character.charCount(cp);
        }
        return b.toString();
    }

    /**
     * How well a folded name matches a folded query: 0 no match, 3 the name starts with it,
     * 2 a word in the name starts with it, 1 it appears somewhere inside.
     */
    public static int match(String foldedName, String foldedQuery) {
        if (foldedQuery.isEmpty()) return 0;
        int at = foldedName.indexOf(foldedQuery);
        if (at < 0) return 0;
        if (at == 0) return 3;
        while (at >= 0) {
            char before = foldedName.charAt(at - 1);
            if (!Character.isLetterOrDigit(before)) return 2;
            at = foldedName.indexOf(foldedQuery, at + 1);
            if (at == 0) return 3;
        }
        return 1;
    }
}
