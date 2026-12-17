package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

public class KeysTest {
    @Test
    public void aShortcutKeyNamesItsAppItsIdAndItsProfile() {
        assertEquals("sc:com.android.chrome/webapp-1f2e#0", Keys.shortcut("com.android.chrome", "webapp-1f2e", 0));
        assertEquals("sc:com.whatsapp/30691234567%40s.whatsapp.net#10",
                Keys.shortcut("com.whatsapp", "30691234567@s.whatsapp.net", 10));
        assertTrue(Keys.isShortcut(Keys.shortcut("a.b", "x", 0)));
        assertFalse(Keys.isShortcut("com.android.chrome/.Main#0"));
        assertFalse("a folder is not a shortcut", Keys.isShortcut("f:3"));
        assertFalse(Keys.isShortcut(null));
    }

    @Test
    public void anyIdAnAppMayChooseStaysOnOneLineAndApartFromTheOthers() {
        String odd = Keys.shortcut("a.b", "line one\nline\ttwo \\ # / % \u03b1\u03b2", 0);
        assertFalse(odd.contains("\n"));
        assertFalse(odd.contains("\t"));
        assertFalse(odd.contains(" "));
        assertFalse(odd.contains("\\"));
        assertEquals("only the profile mark is a #", odd.indexOf('#'), odd.lastIndexOf('#'));
        assertEquals("sc:a.b/line%20one%0Aline%09two%20%5C%20%23%20%2F%20%25%20%CE%B1%CE%B2#0", odd);
        // Ids that differ only in what gets rewritten must not meet.
        assertNotEquals(Keys.shortcut("a.b", "x y", 0), Keys.shortcut("a.b", "x%20y", 0));
        assertNotEquals(Keys.shortcut("a.b", "x/y", 0), Keys.shortcut("a.b/x", "y", 0));
        assertNotEquals(Keys.shortcut("a.b", "x", 0), Keys.shortcut("a.b", "x", 10));
        assertEquals("sc:a.b/#0", Keys.shortcut("a.b", "", 0));
        assertEquals("sc:a.b/#0", Keys.shortcut("a.b", null, 0));
    }

    @Test
    public void aShortcutIsArrangedAndSavedLikeAnApp() {
        String sc = Keys.shortcut("com.android.chrome", "page 1\n", 0);
        Shelf s = new Shelf();
        s.pin("app/.Main#0");
        s.pin(sc);
        s.setTab(sc, Categories.WORK);
        Shelf back = Shelf.decode(s.encode());
        assertEquals(Arrays.asList("app/.Main#0", sc), back.pins());
        assertEquals(Categories.WORK, back.tabOf(sc));
        Shelf.Folder f = back.newFolder("Pages", sc);
        Shelf.Folder read = Shelf.decode(back.encode()).folderOf(sc);
        assertNotNull("a shortcut can sit in a folder", read);
        assertEquals(f.id, read.id);
        assertEquals("Pages", read.name);
    }

    @Test
    public void aRemovedShortcutLeavesNothingBehind() {
        String sc = Keys.shortcut("com.android.chrome", "page", 0);
        Shelf s = new Shelf();
        s.pin(sc);
        s.setTab(sc, Categories.WORK);
        assertTrue(s.forget(sc));
        assertFalse(s.isPinned(sc));
        assertEquals(null, s.tabOf(sc));
        assertFalse("nothing left to forget", s.forget(sc));

        Shelf.Folder f = s.newFolder("Pages", sc);
        s.addToFolder(f.id, "app/.Main#0");
        assertTrue(s.forget(sc));
        assertEquals(null, s.folderOf(sc));
        assertEquals("the folder keeps its other app", f, s.folderOf("app/.Main#0"));

        s.hide(sc);
        assertTrue(s.forget(sc));
        assertFalse(s.isHidden(sc));

        Shelf alone = new Shelf();
        Shelf.Folder only = alone.newFolder("Solo", sc);
        assertTrue(alone.forget(sc));
        assertEquals("a folder left empty goes away", null, alone.folder(only.id));
    }
}
