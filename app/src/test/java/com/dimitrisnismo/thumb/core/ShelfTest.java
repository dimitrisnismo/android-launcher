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
        assertFalse("the farthest cannot get farther", s.move("b", 1));
        assertFalse(s.move("zzz", 1));
        assertTrue(s.unpin("a"));
        assertFalse(s.isPinned("a"));
        assertEquals(Arrays.asList("c", "b"), s.pins());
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
}
