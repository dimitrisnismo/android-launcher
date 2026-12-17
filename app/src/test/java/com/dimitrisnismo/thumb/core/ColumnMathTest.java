package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ColumnMathTest {
    @Test
    public void rowsStackUpFromTheBottom() {
        assertEquals(795f, ColumnMath.rowTop(0, 0), 0.001f);
        assertEquals(333f, ColumnMath.rowTop(7, 0), 0.001f);
        assertEquals(861f, ColumnMath.rowTop(0, 66), 0.001f);
        assertEquals(990f, ColumnMath.maxScroll(22), 0.001f);
        assertEquals(0f, ColumnMath.maxScroll(5), 0.001f);
        assertEquals(990f, ColumnMath.clampScroll(5000f, 22), 0.001f);
        assertEquals(0f, ColumnMath.clampScroll(-5f, 22), 0.001f);
    }

    @Test
    public void findsTheRowUnderAFinger() {
        assertEquals(0, ColumnMath.rowAt(100, 800, 0, 22));
        assertEquals(1, ColumnMath.rowAt(100, 759, 0, 22));
        assertEquals(-1, ColumnMath.rowAt(100, 858, 0, 22));
        assertEquals(-1, ColumnMath.rowAt(100, 792, 0, 22));
        assertEquals(-1, ColumnMath.rowAt(10, 800, 0, 22));
        assertEquals(-1, ColumnMath.rowAt(380, 800, 0, 22));
        assertEquals(1, ColumnMath.rowAt(100, 800, 66, 22));
        assertEquals(-1, ColumnMath.rowAt(100, 300, 0, 22));
        assertEquals(-1, ColumnMath.rowAt(100, 400, 0, 3));
        assertEquals(6, ColumnMath.rowAt(100, 420, 0, 22));
        // With the list scrolled to its end, the last app is the top row in view.
        float end = ColumnMath.maxScroll(22);
        assertEquals(21, ColumnMath.rowAt(100, ColumnMath.rowTop(21, end) + 30, end, 22));
        assertTrue(ColumnMath.rowTop(21, end) >= ColumnMath.WIN_TOP);
    }

    @Test
    public void rowsFadeTowardsTheTop() {
        assertEquals(0f, ColumnMath.rowAlpha(300f), 0.001f);
        assertEquals(0.5f, ColumnMath.rowAlpha(335f), 0.001f);
        assertEquals(1f, ColumnMath.rowAlpha(500f), 0.001f);
        assertTrue(ColumnMath.rowVisible(333f));
        assertTrue(!ColumnMath.rowVisible(267f));
    }

    @Test
    public void stripMatchesTheDesignForElevenLetters() {
        assertEquals(38f, ColumnMath.stripPitch(11), 0.001f);
        assertEquals(446f, ColumnMath.stripTop(11), 0.001f);
        assertEquals(0, ColumnMath.stripIndex(400, 446, 11));
        assertEquals(10, ColumnMath.stripIndex(400, 863, 11));
        assertEquals(3, ColumnMath.stripIndex(380, 446 + 38 * 3 + 5, 11));
        assertEquals(-1, ColumnMath.stripIndex(300, 500, 11));
        assertEquals(-1, ColumnMath.stripIndex(400, 445, 11));
        assertEquals(-1, ColumnMath.stripIndex(400, 864, 11));
        assertEquals(0, ColumnMath.stripIndexClamped(100, 11));
        assertEquals(10, ColumnMath.stripIndexClamped(2000, 11));
    }

    @Test
    public void stripSqueezesForManyLetters() {
        assertEquals(524f / 30f, ColumnMath.stripPitch(30), 0.001f);
        assertEquals(340f, ColumnMath.stripTop(30), 0.01f);
        assertEquals(0, ColumnMath.stripIndex(400, 340.5f, 30));
        assertEquals(29, ColumnMath.stripIndex(400, 863.9f, 30));
        assertEquals(-1, ColumnMath.stripIndex(400, 500, 0));
        assertEquals(-1, ColumnMath.stripIndexClamped(500, 0));
        for (int i = 0; i < 30; i++) {
            float mid = ColumnMath.stripTop(30) + ColumnMath.stripPitch(30) * (i + 0.5f);
            assertEquals(i, ColumnMath.stripIndex(400, mid, 30));
        }
    }
}
