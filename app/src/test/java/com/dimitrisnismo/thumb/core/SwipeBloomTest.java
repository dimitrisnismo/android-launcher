package com.dimitrisnismo.thumb.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SwipeBloomTest {
    @Test
    public void aSwipeIsLongAndAlongOneAxis() {
        assertEquals(Swipe.UP, Swipe.of(5, -80, Swipe.MIN));
        assertEquals(Swipe.DOWN, Swipe.of(-20, 90, Swipe.MIN));
        assertEquals(Swipe.LEFT, Swipe.of(-70, 10, Swipe.MIN));
        assertEquals(Swipe.RIGHT, Swipe.of(70, -10, Swipe.MIN));
        assertEquals("too short", Swipe.NONE, Swipe.of(0, -40, Swipe.MIN));
        assertEquals("a diagonal is nothing", Swipe.NONE, Swipe.of(70, -75, Swipe.MIN));
        assertEquals(Swipe.NONE, Swipe.of(0, 0, Swipe.MIN));
        assertEquals("the bar's short pull", Swipe.DOWN, Swipe.of(3, 30, Swipe.MIN_PULL));
        assertEquals(Swipe.NONE, Swipe.of(3, 30, Swipe.MIN));
        assertEquals("a slip of the thumb is not a pull", Swipe.NONE, Swipe.of(2, 18, Swipe.MIN_PULL));
    }

    @Test
    public void aDragIsSidewaysOnlyWhenItClearlyIs() {
        assertTrue(Swipe.sideways(12, 3));
        assertTrue(Swipe.sideways(-12, -3));
        assertFalse(Swipe.sideways(12, 9));
        assertFalse(Swipe.sideways(2, 12));
        assertFalse(Swipe.sideways(0, 0));
    }

    @Test
    public void aDoubleTapIsQuickAndInOnePlace() {
        assertTrue(Swipe.isDoubleTap(1000, 100, 100, 1200, 110, 95));
        assertFalse("too slow", Swipe.isDoubleTap(1000, 100, 100, 1400, 100, 100));
        assertFalse("too far apart", Swipe.isDoubleTap(1000, 100, 100, 1100, 200, 100));
        assertFalse("the same tap is not two", Swipe.isDoubleTap(1000, 100, 100, 1000, 100, 100));
    }

    @Test
    public void easingStartsFastAndEndsExactly() {
        assertEquals(0f, Bloom.ease(0f), 0f);
        assertEquals(1f, Bloom.ease(1f), 0f);
        assertEquals(0f, Bloom.ease(-3f), 0f);
        assertEquals(1f, Bloom.ease(7f), 0f);
        assertTrue(Bloom.ease(0.5f) > 0.8f);
        for (float x = 0.05f; x <= 1f; x += 0.05f) {
            assertTrue(Bloom.ease(x) >= Bloom.ease(x - 0.05f));
        }
    }

    @Test
    public void nearThingsAppearFirstAndEverythingArrives() {
        float near = Bloom.delay(120, 120, 500);
        float mid = Bloom.delay(300, 120, 500);
        float far = Bloom.delay(500, 120, 500);
        assertEquals(0f, near, 0f);
        assertEquals(Bloom.MAX_DELAY, far, 0.0001f);
        assertTrue(near < mid && mid < far);
        assertEquals("one item alone does not wait", 0f, Bloom.delay(200, 200, 200), 0f);

        for (float t = 0f; t <= 1.0001f; t += 0.1f) {
            float a = Bloom.item(t, near);
            float b = Bloom.item(t, mid);
            float c = Bloom.item(t, far);
            assertTrue("at " + t, a >= b && b >= c);
            assertTrue(a >= 0f && a <= 1f && c >= 0f && c <= 1f);
        }
        assertEquals(0f, Bloom.item(0f, near), 0f);
        assertEquals("the farthest has not started when the nearest is well on its way", 0f, Bloom.item(0.4f, far), 0f);
        assertEquals(1f, Bloom.item(1f, far), 0f);
        assertEquals(1f, Bloom.item(1f, 99f), 0f);
    }
}
