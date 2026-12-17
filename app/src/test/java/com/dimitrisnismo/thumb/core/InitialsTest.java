package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class InitialsTest {
    @Test
    public void firstLetterInAnyAlphabet() {
        assertEquals("C", Initials.of("Chrome"));
        assertEquals("C", Initials.of("chrome"));
        assertEquals("E", Initials.of("\u00e9clair"));
        assertEquals("\u0391", Initials.of("\u0386\u03bb\u03bc\u03c0\u03bf\u03c5\u03bc"));
        assertEquals("\u03a1", Initials.of("\u03a1\u03c5\u03b8\u03bc\u03af\u03c3\u03b5\u03b9\u03c2"));
        assertEquals("W", Initials.of("\u200eWhatsApp"));
        assertEquals("M", Initials.of("  My Files"));
        assertEquals("X", Initials.of("(x) Notes"));
    }

    @Test
    public void everythingElseIsHash() {
        assertEquals("#", Initials.of("9GAG"));
        assertEquals("#", Initials.of("1Password"));
        assertEquals("#", Initials.of(""));
        assertEquals("#", Initials.of("   "));
        assertEquals("#", Initials.of(null));
        assertEquals("#", Initials.of("+++"));
    }

    @Test
    public void foldIgnoresCaseAndAccents() {
        assertEquals(Initials.fold("\u03c1\u03c5\u03b8\u03bc\u03b9\u03c3\u03b5\u03b9\u03c3"),
                Initials.fold("\u03a1\u03c5\u03b8\u03bc\u03af\u03c3\u03b5\u03b9\u03c2"));
        assertEquals("cafe", Initials.fold(" Caf\u00e9 "));
        assertEquals("", Initials.fold(null));
    }

    @Test
    public void matchRanksWhereTheQueryIsFound() {
        assertEquals(3, Initials.match("google maps", "goo"));
        assertEquals(2, Initials.match("google maps", "ma"));
        assertEquals(1, Initials.match("google maps", "ap"));
        assertEquals(0, Initials.match("google maps", "xyz"));
        assertEquals(0, Initials.match("google maps", ""));
        assertEquals(2, Initials.match("coca-cola", "cola"));
        assertEquals(1, Initials.match("banana", "ana"));
        assertEquals(3, Initials.match("anagram", "ana"));
    }
}
