package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HubModelTest {
    @Test fun sidebarStartsClosedAndOpensAndCloses() {
        val s = HubSidebarState()
        assertTrue(s.isClosed); assertFalse(s.targetOpen)
        s.open(); assertTrue(s.isOpen); assertTrue(s.targetOpen)
        s.close(); assertTrue(s.isClosed); assertFalse(s.targetOpen)
        s.toggle(); assertTrue(s.isOpen)
        s.toggle(); assertTrue(s.isClosed)
    }

    @Test fun dragFollowsTheFingerAndIsClamped() {
        val s = HubSidebarState()
        s.beginDrag()
        s.dragBy(75f, 300f); assertEquals(0.25f, s.progress, 1e-5f); assertTrue(s.dragging)
        s.dragBy(75f, 300f); assertEquals(0.5f, s.progress, 1e-5f)
        s.dragBy(900f, 300f); assertEquals(1f, s.progress, 1e-5f)
        s.dragBy(-3000f, 300f); assertEquals(0f, s.progress, 1e-5f)
    }

    @Test fun releaseSnapsToTheNearerSide() {
        val s = HubSidebarState()
        s.dragBy(120f, 300f); assertFalse(s.release(0f)); s.settle(); assertTrue(s.isClosed)
        s.dragBy(180f, 300f); assertTrue(s.release(0f)); s.settle(); assertTrue(s.isOpen)
    }

    @Test fun flingWinsOverPosition() {
        val s = HubSidebarState()
        s.dragBy(60f, 300f)   // only 20% open
        assertTrue("fast rightward fling opens", s.release(1500f))
        s.open()
        s.dragBy(-60f, 300f)  // 80% open
        assertFalse("fast leftward swipe closes", s.release(-1500f))
    }

    @Test fun iconsRevealTopDown() {
        val s = HubSidebarState()
        s.setProgress(0.3f)
        val r = (0 until 4).map { s.iconReveal(it, 4) }
        for (i in 1 until 4) assertTrue("icon " + i + " lags the one above: " + r, r[i] <= r[i - 1])
        assertTrue("top icon leads", r[0] > r[3])
        s.setProgress(1f); (0 until 4).forEach { assertEquals(1f, s.iconReveal(it, 4), 1e-5f) }
        s.setProgress(0f); (0 until 4).forEach { assertEquals(0f, s.iconReveal(it, 4), 1e-5f) }
    }

    @Test fun tierNavigationStepsWithoutWrapping() {
        assertEquals(1, HubTierNav.previous(1)); assertEquals(2, HubTierNav.next(1))
        assertEquals(5, HubTierNav.next(5)); assertEquals(4, HubTierNav.previous(5))
        assertFalse(HubTierNav.canGoPrevious(1)); assertTrue(HubTierNav.canGoNext(1))
        assertTrue(HubTierNav.canGoPrevious(5)); assertFalse(HubTierNav.canGoNext(5))
    }
}
