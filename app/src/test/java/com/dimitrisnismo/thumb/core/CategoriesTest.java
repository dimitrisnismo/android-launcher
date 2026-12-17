package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CategoriesTest {
    private static String of(String pkg, String label) {
        return Categories.of(Categories.A_UNDEFINED, false, pkg, Initials.fold(label));
    }

    @Test
    public void wellKnownAppsLandWhereYouWouldLook() {
        assertEquals(Categories.SOCIAL, of("com.whatsapp", "WhatsApp"));
        assertEquals(Categories.SOCIAL, of("com.viber.voip", "Viber"));
        assertEquals(Categories.SOCIAL, of("com.facebook.orca", "Messenger"));
        assertEquals(Categories.SOCIAL, of("com.google.android.gm", "Gmail"));
        assertEquals(Categories.SOCIAL, of("com.google.android.dialer", "Phone"));
        assertEquals(Categories.MEDIA, of("com.spotify.music", "Spotify"));
        assertEquals(Categories.MEDIA, of("com.google.android.youtube", "YouTube"));
        assertEquals(Categories.MEDIA, of("com.google.android.apps.photos", "Photos"));
        assertEquals(Categories.GAMES, of("com.supercell.clashofclans", "Clash of Clans"));
        assertEquals(Categories.GAMES, of("com.king.candycrushsaga", "Candy Crush"));
        assertEquals(Categories.WORK, of("com.google.android.apps.docs.editors.sheets", "Sheets"));
        assertEquals(Categories.WORK, of("com.atlassian.android.jira.core", "Jira"));
        assertEquals(Categories.WORK, of("com.microsoft.teams", "Teams"));
        assertEquals(Categories.WORK, of("com.Slack", "Slack"));
        assertEquals(Categories.TOOLS, of("com.android.settings", "Settings"));
        assertEquals(Categories.TOOLS, of("com.android.chrome", "Chrome"));
        assertEquals(Categories.TOOLS, of("com.google.android.apps.maps", "Maps"));
        assertEquals(Categories.TOOLS, of("com.android.vending", "Play Store"));
    }

    @Test
    public void theLongestKnownPrefixWins() {
        // Outlook is mail (social) even though it lives under Microsoft Office (work).
        assertEquals(Categories.SOCIAL, of("com.microsoft.office.outlook", "Outlook"));
        assertEquals(Categories.WORK, of("com.microsoft.office.word", "Word"));
        // A prefix has to end at a dot: this is not Viber.
        assertEquals(Categories.MORE, of("com.viberx", "Zzz"));
    }

    @Test
    public void whatTheAppDeclaresIsUsedWhenItIsNotKnown() {
        assertEquals(Categories.GAMES, Categories.of(Categories.A_GAME, false, "org.example.x", "x"));
        assertEquals(Categories.GAMES, Categories.of(Categories.A_UNDEFINED, true, "org.example.x", "x"));
        assertEquals(Categories.MEDIA, Categories.of(Categories.A_AUDIO, false, "org.example.x", "x"));
        assertEquals(Categories.MEDIA, Categories.of(Categories.A_NEWS, false, "org.example.x", "x"));
        assertEquals(Categories.SOCIAL, Categories.of(Categories.A_SOCIAL, false, "org.example.x", "x"));
        assertEquals(Categories.WORK, Categories.of(Categories.A_PRODUCTIVITY, false, "org.example.x", "x"));
        assertEquals(Categories.TOOLS, Categories.of(Categories.A_MAPS, false, "org.example.x", "x"));
        // A known app keeps its place whatever it declares.
        assertEquals(Categories.SOCIAL, Categories.of(Categories.A_PRODUCTIVITY, false, "com.whatsapp", "WhatsApp"));
    }

    @Test
    public void unknownAppsAreGuessedFromTheirNames() {
        assertEquals(Categories.GAMES, of("org.example.supergame", "Zzz"));
        assertEquals(Categories.MEDIA, of("org.example.musicbox", "Zzz"));
        assertEquals(Categories.TOOLS, of("org.example.calculator", "Zzz"));
        assertEquals(Categories.WORK, of("org.example.x", "Notes"));
        assertEquals(Categories.TOOLS, of("org.example.x", "\u03a1\u03c5\u03b8\u03bc\u03af\u03c3\u03b5\u03b9\u03c2"));
        assertEquals(Categories.MEDIA, of("org.example.x", "\u039a\u03ac\u03bc\u03b5\u03c1\u03b1"));
        assertEquals(Categories.MORE, of("org.example.x", "Eurobank"));
        assertEquals(Categories.MORE, of(null, null));
    }

    @Test
    public void aWordHasToStartAWordOfTheName() {
        assertEquals("Headphones is not a phone", Categories.MORE, of("org.example.x", "Headphones"));
        assertEquals(Categories.SOCIAL, of("org.example.x", "My Phone"));
    }

    @Test
    public void everyResultIsARealTab() {
        assertTrue(Categories.isKnown(Categories.ALL));
        assertFalse(Categories.isKnown("nonsense"));
        assertEquals(6, Categories.ORDER.size());
        for (int cat = -1; cat <= 9; cat++) {
            assertTrue(Categories.ORDER.contains(Categories.of(cat, false, "org.example.x", "x")));
        }
    }
}
