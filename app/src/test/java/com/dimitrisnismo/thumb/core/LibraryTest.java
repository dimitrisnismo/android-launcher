package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LibraryTest {
    private static final List<String> RANKED = Arrays.asList("phone", "chat", "maps", "game", "mail", "bank", "notes", "tv");

    private static Map<String, String> cats() {
        Map<String, String> c = new HashMap<>();
        c.put("phone", Categories.SOCIAL);
        c.put("chat", Categories.SOCIAL);
        c.put("mail", Categories.SOCIAL);
        c.put("maps", Categories.TOOLS);
        c.put("game", Categories.GAMES);
        c.put("notes", Categories.WORK);
        c.put("tv", Categories.MEDIA);
        // "bank" has no category on purpose.
        return c;
    }

    @Test
    public void withNothingArrangedHomeIsTheMostUsed() {
        Library.Lists l = Library.build(RANKED, new Shelf(), cats(), Categories.ALL, 3, true);
        assertEquals(Arrays.asList("phone", "chat", "maps"), l.home);
        assertEquals(RANKED, l.ranked);
    }

    @Test
    public void pinsComeFirstThenTheRestByUse() {
        Shelf s = new Shelf();
        s.pin("bank");
        s.pin("tv");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 4, true);
        assertEquals(Arrays.asList("bank", "tv", "phone", "chat"), l.home);
        assertEquals(Arrays.asList("bank", "tv", "phone", "chat", "maps", "game", "mail", "notes"), l.ranked);
        // The menu starts with exactly what the home screen shows, so nothing jumps when it opens.
        assertEquals(l.home, l.ranked.subList(0, l.home.size()));
    }

    @Test
    public void withoutFillingHomeShowsPinsOnly() {
        Shelf s = new Shelf();
        s.pin("mail");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 6, false);
        assertEquals(Collections.singletonList("mail"), l.home);
        assertEquals(0, Library.build(RANKED, new Shelf(), cats(), Categories.ALL, 6, false).home.size());
        assertEquals(8, l.ranked.size());
    }

    @Test
    public void aFolderStandsWhereItsMostUsedAppWould() {
        Shelf s = new Shelf();
        Shelf.Folder f = s.newFolder("Stuff", "game");
        s.addToFolder(f.id, "bank");
        assertTrue("a new folder is not pinned by itself", !s.isPinned(f.id));
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 8, true);
        assertEquals(Arrays.asList("phone", "chat", "maps", f.id, "mail", "notes", "tv"), l.ranked);
        assertEquals(Arrays.asList("game", "bank"), Library.members(f, RANKED, s));
        // Pinned, it comes first.
        s.pin(f.id);
        assertEquals(f.id, Library.build(RANKED, s, cats(), Categories.ALL, 8, true).home.get(0));
    }

    @Test
    public void aTabListsEveryAppOfItsKindFoldersOrNot() {
        Shelf s = new Shelf();
        Shelf.Folder f = s.newFolder("People", "chat");
        s.addToFolder(f.id, "mail");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.SOCIAL, 4, true);
        assertEquals(Arrays.asList("phone", "chat", "mail"), l.ranked);
        assertEquals("home does not depend on the tab; the folder stands where chat was",
                Arrays.asList("phone", f.id, "maps", "game"), l.home);
        // No category means the last tab.
        assertEquals(Collections.singletonList("bank"),
                Library.build(RANKED, s, cats(), Categories.MORE, 4, true).ranked);
    }

    @Test
    public void theUsersTabWinsOverTheAutomaticOne() {
        Shelf s = new Shelf();
        s.setTab("bank", Categories.WORK);
        assertEquals(Categories.WORK, Library.category("bank", s, cats()));
        assertEquals(Arrays.asList("bank", "notes"), Library.build(RANKED, s, cats(), Categories.WORK, 4, true).ranked);
        assertEquals(Arrays.asList(Categories.ALL, Categories.SOCIAL, Categories.MEDIA, Categories.GAMES,
                Categories.WORK, Categories.TOOLS), Library.tabs(RANKED, s, cats()));
    }

    @Test
    public void hiddenAppsAreNowhere() {
        Shelf s = new Shelf();
        s.pin("phone");
        s.hide("phone");
        s.hide("game");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 8, true);
        assertTrue(!l.ranked.contains("phone") && !l.ranked.contains("game") && !l.home.contains("phone"));
        assertEquals(6, l.ranked.size());
        assertEquals("a tab with only hidden apps is not offered",
                false, Library.tabs(RANKED, s, cats()).contains(Categories.GAMES));
        assertEquals(0, Library.build(RANKED, s, cats(), Categories.GAMES, 8, true).ranked.size());
    }

    @Test
    public void missingAppsDoNotBreakAnything() {
        Shelf s = new Shelf();
        s.pin("uninstalled");
        Shelf.Folder gone = s.newFolder("Gone", "also-uninstalled");
        s.pin(gone.id);
        Shelf.Folder half = s.newFolder("Half", "maps");
        s.addToFolder(half.id, "uninstalled-too");
        s.pin(half.id);
        s.pin("chat");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 3, true);
        assertEquals(Arrays.asList(half.id, "chat", "phone"), l.home);
        assertTrue(!l.ranked.contains(gone.id) && !l.ranked.contains("uninstalled"));
        assertEquals(Collections.singletonList("maps"), Library.members(half, RANKED, s));
        assertEquals(2, Library.pinnedOnHome(RANKED, s));
        assertEquals(0, Library.build(Collections.<String>emptyList(), s, cats(), Categories.ALL, 3, true).ranked.size());
    }
}
