package com.toasteralley.emberwatch.startup

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.StatsReport
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.StatsActivity
import com.toasteralley.emberwatch.ui.StatsPanelView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Opens the full-screen Stats panel from the real pause menu and checks Live stats ON / OFF. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class StatsPanelRobolectricTest {
    private fun game(live: Boolean): GameActivity {
        EmberwatchApp.instance.save.liveStats = live
        return Robolectric.buildActivity(GameActivity::class.java).setup().get()
    }
    private fun engine(g: GameActivity): GameEngine = ReflectionHelpers.getField(g, "engine")
    private fun View.tagged(t: String): View = findViewWithTag(t)
    private fun root(g: GameActivity): View = g.findViewById(android.R.id.content)
    private fun paused(g: GameActivity) = synchronized(engine(g)) { engine(g).paused }
    private fun texts(v: View): List<String> =
        if (v is TextView) listOf(v.text.toString()) else (v as? android.view.ViewGroup)?.let { vg -> (0 until vg.childCount).flatMap { texts(vg.getChildAt(it)) } } ?: emptyList()

    /** Pause menu is how the user reaches the item, so pause first (back button) like a player would. */
    private fun openFromPauseMenu(g: GameActivity) {
        g.onBackPressedDispatcher.onBackPressed()
        assertTrue("pause menu shown", root(g).tagged("pausePanel").visibility == View.VISIBLE)
        root(g).tagged("Stats").performClick()
    }

    @Test(timeout = 60_000) fun liveOffPausesShowsSnapshotAndResumesOnClose() {
        val g = game(live = false)
        assertFalse(paused(g))
        g.openStats()                                        // chart icon path (engine running)
        val panel = root(g).tagged("statsPanel")
        assertEquals(View.VISIBLE, panel.visibility)
        assertTrue("OFF: opening pauses the run", paused(g))
        assertEquals("pause menu stays hidden behind the panel", View.GONE, root(g).tagged("pausePanel").visibility)
        val t0 = engine(g).time
        repeat(30) { synchronized(engine(g)) { engine(g).advance(0.1f) } }
        assertEquals("frozen while open", t0, engine(g).time, 0f)
        g.closeStats()
        assertEquals(View.GONE, panel.visibility)
        assertFalse("OFF: closing resumes", paused(g))
    }

    @Test(timeout = 60_000) fun liveOnKeepsRunningBehindPanel() {
        val g = game(live = true)
        g.openStats()
        assertEquals(View.VISIBLE, root(g).tagged("statsPanel").visibility)
        assertFalse("ON: opening does not pause", paused(g))
        g.closeStats()
        assertFalse(paused(g))
    }

    @Test(timeout = 60_000) fun openFromPauseMenuKeepsPausedAndShowsEverySection() {
        val g = game(live = true)
        openFromPauseMenu(g)
        val panel = root(g).tagged("statsPanel") as StatsPanelView
        assertEquals(View.VISIBLE, panel.visibility)
        assertTrue("was paused by the player; stays paused", paused(g))
        for (tab in StatsPanelView.Tab.entries) {
            panel.tab = tab; panel.refresh()
            if (tab == StatsPanelView.Tab.HISTORY) continue
            val shown = texts(panel).joinToString("\n")
            for (title in StatsReport.SECTIONS) assertTrue("${tab.label} has section $title", shown.contains(title))
        }
        // collapsing hides a section's rows
        panel.tab = StatsPanelView.Tab.RUN; panel.refresh()
        root(g).tagged("statsSection:Combat").performClick()
        assertTrue(StatsPanelView.collapsed.contains("Combat"))
        StatsPanelView.collapsed.clear()
        // X closes; the player's own pause is preserved
        root(g).tagged("statsClose").performClick()
        assertEquals(View.GONE, panel.visibility)
        assertTrue(paused(g))
    }

    @Test(timeout = 60_000) fun backButtonClosesPanelBeforePausing() {
        val g = game(live = false)
        g.openStats()
        g.onBackPressedDispatcher.onBackPressed()
        assertEquals(View.GONE, root(g).tagged("statsPanel").visibility)
        assertFalse(paused(g))
    }

    @Test(timeout = 60_000) fun standaloneActivityShowsLifetimeSections() {
        val a = Robolectric.buildActivity(StatsActivity::class.java).setup().get()
        val shown = texts(a.findViewById(android.R.id.content)).joinToString("\n")
        for (title in StatsReport.SECTIONS) assertTrue("Lifetime has $title", shown.contains(title))
        assertNotNull(a)
    }
}
