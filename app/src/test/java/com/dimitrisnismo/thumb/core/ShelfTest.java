package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class ShelfTest {
    @Test
    public void pinsKeepTheirOrderAndMoveOnePlaceAtATime() {
        Shelf s = new Shelf();
        assertTrue(s.pin("a"));
        assertTrue(s.pin("b"));
        assertTrue(s.pin("c"));
        assertFalse("pinning twice changes nothing", s.pin("b"));
        assertEquals(Arrays.asList("a", "b", "c"), s.pins());
        assertTrue(s.move("c", -1));
        assertEquals(Arrays.asList("a", "c", "b"), s.pins());
        assertFalse("the nearest cannot get nearer", s.move("a", -1));
        assertFalse(s.move("zzz", 1));
        assertFalse("two steps at once is not a move", s.move("a", 2));
        assertTrue(s.unpin("a"));
        assertFalse(s.isPinned("a"));
        assertEquals(Arrays.asList("c", "b"), s.pins());
    }

    @Test
    public void aPinCanSitBehindTheMostUsedAppsAndStepAcrossThem() {
        Shelf s = new Shelf();
        s.pin("a");
        s.pin("b");
        assertTrue(s.pinFar("page"));
        assertFalse("pinning twice changes nothing", s.pinFar("page"));
        assertFalse(s.pin("page"));
        assertTrue(s.isPinned("page"));
        assertTrue(s.isFar("page"));
        assertFalse(s.isFar("a"));
        assertEquals(Arrays.asList("a", "b", "page"), s.pins());

        // A new near pin goes after the near ones, never behind a far one.
        s.pin("c");
        assertEquals(Arrays.asList("a", "b", "c", "page"), s.pins());
        assertFalse(s.isFar("c"));

        // The very last cannot go farther; one step nearer brings it in front of the most used apps.
        assertFalse(s.move("page", 1));
        assertTrue(s.move("page", -1));
        assertFalse(s.isFar("page"));
        assertEquals("it becomes the last of the near pins", Arrays.asList("a", "b", "c", "page"), s.pins());
        assertTrue(s.move("page", -1));
        assertEquals(Arrays.asList("a", "b", "page", "c"), s.pins());

        // The last near pin steps to the far end, and from there no farther.
        assertTrue(s.move("c", 1));
        assertTrue(s.isFar("c"));
        assertEquals(Arrays.asList("a", "b", "page", "c"), s.pins());
        assertFalse(s.move("c", 1));

        // Two at the far end swap like any two pins; the nearer of them steps in front.
        s.pinFar("d");
        assertEquals(Arrays.asList("a", "b", "page", "c", "d"), s.pins());
        assertTrue(s.move("d", -1));
        assertEquals(Arrays.asList("a", "b", "page", "d", "c"), s.pins());
        assertTrue(s.isFar("d"));
        assertTrue(s.move("d", -1));
        assertFalse(s.isFar("d"));
        assertTrue(s.isFar("c"));

        assertTrue(s.unpin("c"));
        assertFalse(s.isFar("c"));
        assertTrue("pinned again the usual way it is a near pin", s.pin("c"));
        assertFalse(s.isFar("c"));
    }

    @Test
    public void farPinsAreSavedAndKeptLast() {
        Shelf s = new Shelf();
        s.pin("a");
        s.pinFar("page");
        s.pin("b");
        s.pinFar("other");
        Shelf back = Shelf.decode(s.encode());
        assertEquals(Arrays.asList("a", "b", "page", "other"), back.pins());
        assertTrue(back.isFar("page"));
        assertTrue(back.isFar("other"));
        assertFalse(back.isFar("a"));
        assertFalse(back.isFar("b"));

        // Lines in an order this version never writes: the far ones still end up last.
        Shelf odd = Shelf.decode("v1\nQ\tpage\nP\ta\nQ\tpage\nP\tb\n");
        assertEquals(Arrays.asList("a", "b", "page"), odd.pins());
        assertTrue(odd.isFar("page"));
        // Named both ways: the first mention wins, and it is one pin.
        Shelf both = Shelf.decode("v1\nP\ta\nQ\ta\n");
        assertEquals(Arrays.asList("a"), both.pins());
        assertFalse(both.isFar("a"));
    }

    @Test
    public void aFolderMadeFromAFarPinStaysAtTheFarEnd() {
        Shelf s = new Shelf();
        s.pin("a");
        s.pinFar("page");
        Shelf.Folder f = s.newFolder("Pages", "page");
        assertEquals(Arrays.asList("a", f.id), s.pins());
        assertTrue(s.isFar(f.id));
        assertFalse(s.isPinned("page"));
        assertFalse(s.isFar("page"));
        assertTrue(s.deleteFolder(f.id));
        assertFalse(s.isFar(f.id));
        assertEquals(Arrays.asList("a"), s.pins());

        s.pinFar("x");
        assertTrue(s.hide("x"));
        assertFalse("a hidden thing is pinned nowhere", s.isFar("x"));
        s.pinFar("y");
        Shelf.Folder g = s.newFolder("G", "a");
        s.addToFolder(g.id, "y");
        assertFalse("inside a folder it is not pinned by itself", s.isFar("y"));
        assertFalse(s.isPinned("y"));
    }

    @Test
    public void aNewFolderTakesThePlaceOfItsFirstApp() {
        Shelf s = new Shelf();
        s.pin("a");
        s.pin("b");
        s.pin("c");
        Shelf.Folder f = s.newFolder("Work", "b");
        assertTrue(Shelf.isFolder(f.id));
        assertEquals(Arrays.asList("a", f.id, "c"), s.pins());
        assertEquals(Arrays.asList("b"), f.apps);
        assertEquals(f, s.folderOf("b"));

        Shelf.Folder g = s.newFolder("Fun", "x");
        assertEquals("a folder for an app that was not pinned is not pinned either",
                Arrays.asList("a", f.id, "c"), s.pins());
        assertFalse(f.id.equals(g.id));
    }

    @Test
    public void anAppLivesInOnePlaceOnly() {
        Shelf s = new Shelf();
        s.pin("a");
        Shelf.Folder f = s.newFolder("One", "x");
        Shelf.Folder g = s.newFolder("Two", "y");
        assertTrue(s.addToFolder(f.id, "a"));
        assertFalse("its own pin is gone once it is in a folder", s.isPinned("a"));
        assertFalse(s.addToFolder(f.id, "a"));
        assertTrue(s.addToFolder(g.id, "a"));
        assertEquals(Arrays.asList("x"), f.apps);
        assertEquals(Arrays.asList("y", "a"), g.apps);
        // Moving the last app out of a folder removes the folder and its pin.
        s.pin(f.id);
        assertTrue(s.addToFolder(g.id, "x"));
        assertNull(s.folder(f.id));
        assertFalse(s.isPinned(f.id));
        assertFalse(s.addToFolder("f:999", "a"));
    }

    @Test
    public void removingAndDeleting() {
        Shelf s = new Shelf();
        Shelf.Folder f = s.newFolder("Bank", "a");
        s.addToFolder(f.id, "b");
        assertTrue(s.removeFromFolder("a"));
        assertNull(s.folderOf("a"));
        assertNotNull(s.folder(f.id));
        assertTrue(s.removeFromFolder("b"));
        assertNull("an empty folder goes away", s.folder(f.id));
        assertFalse(s.removeFromFolder("b"));

        Shelf.Folder g = s.newFolder("Travel", "c");
        s.addToFolder(g.id, "d");
        s.pin(g.id);
        assertTrue(s.deleteFolder(g.id));
        assertNull(s.folderOf("c"));
        assertFalse(s.isPinned(g.id));
        assertFalse(s.deleteFolder(g.id));
    }

    @Test
    public void renameAndHide() {
        Shelf s = new Shelf();
        Shelf.Folder f = s.newFolder("  Old\tname\n", "a");
        assertEquals("Old name", f.name);
        assertTrue(s.rename(f.id, "New"));
        assertFalse("an empty name is refused", s.rename(f.id, "   "));
        assertFalse(s.rename(f.id, "New"));
        assertEquals("New", f.name);

        s.pin("p");
        assertTrue(s.hide("p"));
        assertFalse(s.hide("p"));
        assertFalse("a hidden app is not pinned", s.isPinned("p"));
        assertTrue(s.hide("a"));
        assertNull("hiding the only app of a folder removes the folder", s.folder(f.id));
        assertTrue(s.isHidden("a"));
        assertTrue(s.unhide("a"));
        assertFalse(s.isHidden("a"));
    }

    @Test
    public void tabChoices() {
        Shelf s = new Shelf();
        assertNull(s.tabOf("a"));
        s.setTab("a", Categories.GAMES);
        assertEquals(Categories.GAMES, s.tabOf("a"));
        s.setTab("a", null);
        assertNull(s.tabOf("a"));
    }

    @Test
    public void savesAndLoadsEverything() {
        Shelf s = new Shelf();
        s.pin("com.a/.Main#0");
        Shelf.Folder f = s.newFolder("Tab\there \\ and \"quotes\"", "com.b/.Main#0");
        s.rename(f.id, "\u0394\u03bf\u03c5\u03bb\u03b5\u03b9\u03ac & co");
        s.addToFolder(f.id, "com.c/.Main#10");
        s.pin("com.d/.Main#0");
        s.hide("com.e/.Main#0");
        s.setTab("com.d/.Main#0", Categories.WORK);

        Shelf t = Shelf.decode(s.encode());
        assertEquals(s.pins(), t.pins());
        assertEquals(1, t.folders().size());
        assertEquals("\u0394\u03bf\u03c5\u03bb\u03b5\u03b9\u03ac & co", t.folders().get(0).name);
        assertEquals(f.apps, t.folders().get(0).apps);
        assertTrue(t.isHidden("com.e/.Main#0"));
        assertEquals(Categories.WORK, t.tabOf("com.d/.Main#0"));
        assertEquals(s.encode(), t.encode());

        // New folders after loading never reuse an id.
        Shelf.Folder g = t.newFolder("Next", "com.z/.Main#0");
        assertFalse(g.id.equals(f.id));
    }

    @Test
    public void escapingSurvivesOddNames() {
        for (String name : new String[] {"a\\b", "tab\there", "back\\\\slash", "\\t literal", "end\\"}) {
            assertEquals(name, Shelf.unescape(Shelf.escape(name)));
            assertFalse(Shelf.escape(name).contains("\t"));
        }
    }

    @Test
    public void damagedSavesNeverCrashAndAreTidied() {
        assertEquals(0, Shelf.decode(null).pins().size());
        assertEquals(0, Shelf.decode("").pins().size());
        Shelf s = Shelf.decode("v1\nN\tnot-a-number\nF\tf:2\tGhost\nF\tf:x\tBad\ta\nP\tf:9\nP\tb\nP\tb\nH\tb\n"
                + "F\tf:3\tReal\tq\tq\tr\nP\tq\nrubbish line\n\nT\tk\n");
        assertEquals("an empty folder is dropped", null, s.folder("f:2"));
        assertEquals(Arrays.asList("q", "r"), s.folder("f:3").apps);
        assertEquals("pins to missing folders, hidden apps and foldered apps are dropped", 0, s.pins().size());
        assertTrue(s.isHidden("b"));
        assertEquals("f:4", s.newFolder("After", "z").id);
    }

    @Test
    public void arrangingByHandPinsTheFirstPlacesInThatOrder() {
        Shelf s = new Shelf();
        s.pin("a");
        s.pin("b");
        s.pinFar("z");
        // The home screen showed a, b, then two of the most used apps, then z; the user swapped the
        // first and the fourth.
        s.arrange(Arrays.asList("u2", "b", "u1", "a"));
        assertEquals(Arrays.asList("u2", "b", "u1", "a", "z"), s.pins());
        assertFalse(s.isFar("u2"));
        assertTrue("what was not touched stays at the far end", s.isFar("z"));

        // Moving the far one to the front takes it out of the far end.
        s.arrange(Arrays.asList("z", "b", "u1", "a", "u2"));
        assertEquals(Arrays.asList("z", "b", "u1", "a", "u2"), s.pins());
        assertFalse(s.isFar("z"));

        // Pins beyond the arranged places keep their order behind them.
        Shelf t = new Shelf();
        t.pin("a");
        t.pin("b");
        t.pin("c");
        t.arrange(Arrays.asList("b", "a"));
        assertEquals(Arrays.asList("b", "a", "c"), t.pins());
        t.arrange(Arrays.asList("c", "c", null, "x"));
        assertEquals("doubles and gaps are ignored", Arrays.asList("c", "x", "b", "a"), t.pins());

        // It survives saving.
        assertEquals(s.pins(), Shelf.decode(s.encode()).pins());
    }
}
