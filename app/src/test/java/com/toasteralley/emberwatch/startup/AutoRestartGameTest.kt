package com.toasteralley.emberwatch.startup

import android.view.View
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.AutoRestart
import com.toasteralley.emberwatch.core.Clock
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.HeadlessRunner
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.ui.GameActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Auto Restart on the results screen: countdown, Cancel, Restart now, same stage, toggle, background, History. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class AutoRestartGameTest {
    private val save get() = EmberwatchApp.instance.save
    private var now = 1_000_000L
    private val clock = Clock { now }

    @Before fun fresh() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()); now = 1_000_000L }

    private fun start(level: Int, stage: Int = 1): ActivityController<GameActivity> {
        save.research["AUTO_RESTART"] = level
        if (stage > 1) save.stageBestWave[stage - 1] = StageDefinitions.get(stage).unlockWave
        save.selectedStage = stage
        val c = Robolectric.buildActivity(GameActivity::class.java).setup()
        ReflectionHelpers.setField(c.get(), "restartClock", clock)
        return c
    }
    private fun GameActivity.engine() = ReflectionHelpers.getField<GameEngine>(this, "engine")
    private fun GameActivity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }
    /** The tower falls: the engine flags game over and the view reports the end of the run. */
    private fun GameActivity.towerFalls() { ReflectionHelpers.setField(engine(), "gameOver", true); onRunEnded() }

    @Test(timeout = 60_000) fun countdownShowsOnTheResultsScreenWithCancelAndRestartNow() {
        val g = start(10).get()
        assertEquals(View.GONE, g.v("autoRestartPanel").visibility)
        g.towerFalls()
        assertEquals(View.VISIBLE, g.v("autoRestartPanel").visibility)
        assertEquals("Auto restart in 0:25", (g.v("autoRestartText") as TextView).text.toString())
        assertEquals("Cancel", (g.v("autoRestartCancel") as TextView).text.toString())
        assertEquals("Restart now", (g.v("autoRestartNow") as TextView).text.toString())
        now += 10_000; g.pollAutoRestart()
        assertEquals("Auto restart in 0:15", (g.v("autoRestartText") as TextView).text.toString())
    }

    @Test(timeout = 60_000) fun countdownEndsInARestartOnTheSameStage() {
        val g = start(level = 10, stage = 2).get()
        val old = g.engine(); assertEquals(2, old.stage)
        g.towerFalls()
        now += 24_000; g.pollAutoRestart()
        assertSame("not yet", old, g.engine())
        now += 1_500; g.pollAutoRestart()
        val fresh = g.engine()
        assertNotSame(old, fresh); assertEquals("same stage", 2, fresh.stage); assertEquals(2, save.selectedStage)
        assertFalse(fresh.gameOver); assertEquals(1, fresh.wave)
        assertEquals(View.GONE, g.v("autoRestartPanel").visibility); assertNull(g.autoRestartText())
        // the old run was recorded once; the new run is live and fires no second restart
        now += 60_000; g.pollAutoRestart(); assertSame(fresh, g.engine())
    }

    @Test(timeout = 60_000) fun restartNowSkipsTheWait() {
        val g = start(level = 1, stage = 3).get()
        g.towerFalls()
        assertEquals("Auto restart in 60:00", (g.v("autoRestartText") as TextView).text.toString())
        val old = g.engine()
        g.v("autoRestartNow").performClick()
        assertNotSame(old, g.engine()); assertEquals(3, g.engine().stage); assertNull(g.autoRestartText())
    }

    @Test(timeout = 60_000) fun cancelStopsTheRestartForThisRun() {
        val g = start(5).get()
        g.towerFalls(); val old = g.engine()
        g.v("autoRestartCancel").performClick()
        assertEquals(View.GONE, g.v("autoRestartPanel").visibility)
        now += 3_600_000; g.pollAutoRestart(); g.restartNow()
        assertSame(old, g.engine())
    }

    @Test(timeout = 60_000) fun lockedFeatureNeverRestarts() {
        val g = start(0).get()
        g.towerFalls()
        assertNull(g.autoRestartText()); assertEquals(View.GONE, g.v("autoRestartPanel").visibility)
        val old = g.engine(); now += 10 * 24 * 3_600_000L; g.pollAutoRestart()
        assertSame(old, g.engine())
    }

    @Test(timeout = 60_000) fun toggleOffPreventsTheRestartEvenWhenResearched() {
        save.autoRestart = false
        val g = start(10).get()
        g.towerFalls()
        assertNull(g.autoRestartText()); assertEquals(View.GONE, g.v("autoRestartPanel").visibility)
        val old = g.engine(); now += 3_600_000; g.pollAutoRestart()
        assertSame(old, g.engine())
    }

    @Test(timeout = 60_000) fun everyAutoRestartedRunLandsInHistoryAndLifetime() {
        val g = start(10).get()
        g.towerFalls(); assertEquals(1, save.lifetime.history.size)
        now += 26_000; g.pollAutoRestart()
        g.towerFalls(); assertEquals(2, save.lifetime.history.size)
        now += 26_000; g.pollAutoRestart()
        g.towerFalls(); assertEquals(3, save.lifetime.history.size)
        assertTrue(save.lifetime.history.all { it.stage == 1 })
    }

    @Test(timeout = 60_000) fun backgroundedRunRestartsAndKeepsRunningHeadlessWithLiveStats() {
        assertTrue(save.liveStats)
        val c = start(10); val g = c.get()
        g.towerFalls(); assertEquals(1, save.lifetime.history.size)
        c.pause().stop()                                           // app goes to the background during the countdown
        now += 26_000; g.pollAutoRestart()
        val fresh = g.engine(); assertFalse(fresh.gameOver)
        val runner = ReflectionHelpers.getField<HeadlessRunner?>(g, "headless")
        assertNotNull("new run is stepped headless", runner); assertTrue(runner!!.isRunning)
        c.destroy()
    }

    @Test(timeout = 60_000) fun backgroundedRestartHoldsTheRunPausedWhenLiveStatsIsOff() {
        save.liveStats = false
        val c = start(10); val g = c.get()
        g.towerFalls(); c.pause().stop()
        now += 26_000; g.pollAutoRestart()
        assertTrue("held until the player returns", g.engine().paused)
        assertNull(ReflectionHelpers.getField<HeadlessRunner?>(g, "headless"))
        c.destroy()
    }

    @Test(timeout = 60_000) fun delaysFollowTheResearchedLevelOnTheResultsScreen() {
        for (l in listOf(1, 4, 7, 8, 10)) {
            ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
            val g = start(l).get(); g.towerFalls()
            assertEquals("Auto restart in ${AutoRestart.clock(AutoRestart.delayMs(l)!!)}", g.autoRestartText())
        }
    }
}
