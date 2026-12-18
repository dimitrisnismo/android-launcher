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
    public void aFarPinTakesTheLastPlaceAndNothingElseMoves() {
        Shelf s = new Shelf();
        s.pinFar("tv");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 4, true);
        assertEquals("the three most used stay where they were", Arrays.asList("phone", "chat", "maps", "tv"), l.home);
        assertEquals("the menu goes on from the home screen",
                Arrays.asList("phone", "chat", "maps", "tv", "game", "mail", "bank", "notes"), l.ranked);

        // A near pin in front, a far pin at the end, the most used in between.
        s.pin("bank");
        l = Library.build(RANKED, s, cats(), Categories.ALL, 4, true);
        assertEquals(Arrays.asList("bank", "phone", "chat", "tv"), l.home);
        assertEquals(Arrays.asList("bank", "phone", "chat", "tv", "maps", "game", "mail", "notes"), l.ranked);

        // Two far pins keep their order at the end.
        s.pinFar("notes");
        l = Library.build(RANKED, s, cats(), Categories.ALL, 4, true);
        assertEquals(Arrays.asList("bank", "phone", "tv", "notes"), l.home);

        // More pins than places: the near ones first, then the far ones, and no room to fill.
        s.pin("game");
        s.pin("mail");
        l = Library.build(RANKED, s, cats(), Categories.ALL, 4, true);
        assertEquals(Arrays.asList("bank", "game", "mail", "tv"), l.home);
        assertEquals(Arrays.asList("bank", "game", "mail", "tv", "notes", "phone", "chat", "maps"), l.ranked);
    }

    @Test
    public void farPinsWithoutFillingAndOnASmallOrEmptyHome() {
        Shelf s = new Shelf();
        s.pin("bank");
        s.pinFar("tv");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 4, false);
        assertEquals("only the pins, the near one first", Arrays.asList("bank", "tv"), l.home);
        assertEquals(Arrays.asList("bank", "tv", "phone", "chat", "maps", "game", "mail", "notes"), l.ranked);

        l = Library.build(RANKED, s, cats(), Categories.ALL, 0, true);
        assertTrue(l.home.isEmpty());
        assertEquals(8, l.ranked.size());

        // Fewer apps than places: everything shows, the far pin still last on the home screen.
        l = Library.build(Arrays.asList("phone", "tv", "chat"), s, cats(), Categories.ALL, 6, true);
        assertEquals(Arrays.asList("phone", "chat", "tv"), l.home);

        // A far pin that is not installed takes no place.
        s.pinFar("gone");
        l = Library.build(RANKED, s, cats(), Categories.ALL, 3, true);
        assertEquals(Arrays.asList("bank", "phone", "tv"), l.home);
        assertEquals(2, Library.pinnedOnHome(RANKED, s));

        // A tab is a plain list by kind; far or near makes no difference there.
        l = Library.build(RANKED, s, cats(), Categories.MEDIA, 3, true);
        assertEquals(Collections.singletonList("tv"), l.ranked);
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

    @Test
    public void whatWasTakenOffTheHomeScreenNeverFillsAPlaceAgain() {
        Shelf s = new Shelf();
        s.sendAway("chat");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 3, true);
        assertEquals("the next most used app comes instead", Arrays.asList("phone", "maps", "game"), l.home);
        assertEquals("in the menu it keeps its place by use among what is not on the home screen",
                Arrays.asList("phone", "maps", "game", "chat", "mail", "bank", "notes", "tv"), l.ranked);
        assertEquals("the menu starts with what the home screen shows", l.home, l.ranked.subList(0, 3));

        // With every other app away, the home screen simply has fewer apps.
        for (String k : RANKED) {
            if (!k.equals("tv")) s.sendAway(k);
        }
        l = Library.build(RANKED, s, cats(), Categories.ALL, 3, true);
        assertEquals(Collections.singletonList("tv"), l.home);
        assertEquals(8, l.ranked.size());

        // Put back by hand, it is there to stay.
        s.pin("chat");
        l = Library.build(RANKED, s, cats(), Categories.ALL, 3, true);
        assertEquals(Arrays.asList("chat", "tv"), l.home);

        // A folder can be taken off the home screen like an app.
        Shelf t = new Shelf();
        Shelf.Folder f = t.newFolder("Stuff", "phone");
        t.sendAway(f.id);
        l = Library.build(RANKED, t, cats(), Categories.ALL, 3, true);
        assertEquals(Arrays.asList("chat", "maps", "game"), l.home);
        assertTrue(l.ranked.contains(f.id));
    }

    @Test
    public void everythingKeepsItsPlaceAndOnlyWhatIsNewTakesTheFreeOnes() {
        List<String> before = Arrays.asList("a", "b", "c", "d", "e");
        // Nothing changed: nothing moves, whatever order the list comes in.
        assertEquals(before, Library.settle(Arrays.asList("e", "d", "c", "b", "a"), before));

        // One app left and another came: it stands exactly where the first stood.
        assertEquals(Arrays.asList("a", "b", "x", "d", "e"),
                Library.settle(Arrays.asList("x", "a", "b", "d", "e"), before));

        // Two left, two came: they take the free places in the order they are listed.
        assertEquals(Arrays.asList("x", "b", "c", "y", "e"),
                Library.settle(Arrays.asList("x", "y", "b", "c", "e"), before));

        // One left and nothing came instead: the last one steps into the gap, the others stay.
        assertEquals(Arrays.asList("a", "e", "c", "d"), Library.settle(Arrays.asList("a", "c", "d", "e"), before));

        // More places than before: what is new goes after everything that was there.
        assertEquals(Arrays.asList("a", "b", "c", "d", "e", "x", "y"),
                Library.settle(Arrays.asList("x", "a", "b", "y", "c", "d", "e"), before));

        // A smaller home screen: whoever lost its place takes the first free one.
        assertEquals(Arrays.asList("a", "e", "c"), Library.settle(Arrays.asList("e", "a", "c"), before));

        // The first time there is nothing to keep, and the list stands as it comes.
        assertEquals(Arrays.asList("p", "q"), Library.settle(Arrays.asList("p", "q"), Collections.<String>emptyList()));
        assertEquals(0, Library.settle(Collections.<String>emptyList(), before).size());

        // A list saved twice over, or naming things that are gone, does no harm.
        assertEquals(Arrays.asList("a", "b", "c"),
                Library.settle(Arrays.asList("c", "b", "a"), Arrays.asList("a", "gone", "c", "a", "b")));
    }

    @Test
    public void addingRemovingAndMovingOnTheHomeScreenDisturbsNothingElse() {
        // The whole path the home screen takes: build what belongs there, then settle it on what was.
        Shelf s = new Shelf();
        List<String> home = Library.settle(Library.build(RANKED, s, cats(), Categories.ALL, 5, true).home,
                Collections.<String>emptyList());
        assertEquals(Arrays.asList("phone", "chat", "maps", "game", "mail"), home);

        // An app is added from the menu: the least used one makes room, and that is its place.
        s.pin("tv");
        home = Library.settle(Library.build(RANKED, s, cats(), Categories.ALL, 5, true).home, home);
        assertEquals(Arrays.asList("phone", "chat", "maps", "game", "tv"), home);

        // One is carried to another place (the list is saved swapped and the app pinned).
        home = Arrays.asList("game", "chat", "maps", "phone", "tv");
        s.pin("game");
        home = Library.settle(Library.build(RANKED, s, cats(), Categories.ALL, 5, true).home, home);
        assertEquals(Arrays.asList("game", "chat", "maps", "phone", "tv"), home);

        // One goes into a new folder: the folder stands where the app stood.
        Shelf.Folder f = s.newFolder("Talk", "chat");
        home = Library.settle(Library.build(RANKED, s, cats(), Categories.ALL, 5, true).home, home);
        assertEquals(Arrays.asList("game", f.id, "maps", "phone", "tv"), home);

        // One is removed from the home screen: the next most used app comes in its place.
        s.sendAway("maps");
        home = Library.settle(Library.build(RANKED, s, cats(), Categories.ALL, 5, true).home, home);
        assertEquals(Arrays.asList("game", f.id, "mail", "phone", "tv"), home);

        // One is hidden, one uninstalled: the same again, and nothing else moves.
        s.hide("phone");
        List<String> fewer = Arrays.asList("chat", "maps", "game", "mail", "bank", "notes");
        home = Library.settle(Library.build(fewer, s, cats(), Categories.ALL, 5, true).home, home);
        assertEquals("tv is gone and phone hidden", Arrays.asList("game", f.id, "mail", "bank", "notes"), home);

        // The order by use changing does not move anything that is still among the most used.
        List<String> reranked = Arrays.asList("notes", "bank", "mail", "game", "maps", "chat");
        home = Library.settle(Library.build(reranked, s, cats(), Categories.ALL, 5, true).home, home);
        assertEquals(Arrays.asList("game", f.id, "mail", "bank", "notes"), home);
    }

    @Test
    public void theMenuStartsWithTheHomeScreenAsItStands() {
        Shelf s = new Shelf();
        s.pin("tv");
        Library.Lists l = Library.build(RANKED, s, cats(), Categories.ALL, 4, true);
        assertEquals(Arrays.asList("tv", "phone", "chat", "maps"), l.home);
        // The user had carried things about: the home screen shows them in another order.
        List<String> placed = Library.settle(l.home, Arrays.asList("maps", "phone", "tv", "chat"));
        assertEquals(Arrays.asList("maps", "phone", "tv", "chat"), placed);
        List<String> all = Library.lineUp(l, placed);
        assertEquals("the home screen's part place for place, then the rest by use",
                Arrays.asList("maps", "phone", "tv", "chat", "game", "mail", "bank", "notes"), all);
        assertEquals("nobody is listed twice or left out", l.ranked.size(), all.size());
        assertTrue(all.containsAll(l.ranked));

        // With nothing moved it is the list as built.
        assertEquals(l.ranked, Library.lineUp(l, l.home));
        // An empty home screen (nothing added, filling off) leaves the list as it is.
        Library.Lists bare = Library.build(RANKED, new Shelf(), cats(), Categories.ALL, 4, false);
        assertEquals(RANKED, Library.lineUp(bare, Library.settle(bare.home, placed)));
    }
}
