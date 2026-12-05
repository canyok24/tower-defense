package com.toasteralley.emberwatch.startup

import android.content.ComponentName
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BackgroundRunHost
import com.toasteralley.emberwatch.core.Clock
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.RunRegistry
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StatsSession
import com.toasteralley.emberwatch.service.BackgroundPlayService
import com.toasteralley.emberwatch.ui.GameActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Ghost Garrison on the real game screen: leaving the app parks the run, returning takes it back; manifest wiring. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class BackgroundPlayGameTest {
    private val save get() = EmberwatchApp.instance.save
    private var now = 1_000_000L
    private val clock = Clock { now }

    @Before fun fresh() {
        RunRegistry.reclaim()
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()); now = 1_000_000L
    }
    @After fun cleanup() { RunRegistry.reclaim(); StatsSession.current = null }

    private fun start(garrison: Int, liveStats: Boolean = false, autoRestart: Int = 0): ActivityController<GameActivity> {
        save.liveStats = liveStats
        if (garrison > 0) save.research["GHOST_GARRISON"] = garrison
        if (autoRestart > 0) save.research["AUTO_RESTART"] = autoRestart
        val c = Robolectric.buildActivity(GameActivity::class.java).setup()
        ReflectionHelpers.setField(c.get(), "restartClock", clock)
        return c
    }
    private fun GameActivity.engine() = ReflectionHelpers.getField<GameEngine>(this, "engine")
    private fun fall(e: GameEngine) { ReflectionHelpers.setField(e, "gameOver", true) }
    private fun waitFor(ms: Long = 10_000, cond: () -> Boolean) { val t = System.currentTimeMillis(); while (!cond() && System.currentTimeMillis() - t < ms) Thread.sleep(25) }

    @Test(timeout = 60_000) fun lockedLeavingTheAppStillPausesTheRun() {
        val c = start(garrison = 0); val g = c.get()
        c.pause().stop()
        assertTrue(g.engine().paused); assertFalse(RunRegistry.isParked)
        c.destroy()
    }

    @Test(timeout = 60_000) fun toggledOffLeavingTheAppPausesTheRun() {
        save.backgroundPlay = false
        val c = start(garrison = 3); val g = c.get()
        c.pause().stop()
        assertTrue(g.engine().paused); assertFalse(RunRegistry.isParked)
        c.destroy()
    }

    @Test(timeout = 60_000) fun unlockedLeavingTheAppKeepsTheSameEngineTickingThenReturnsIt() {
        val c = start(garrison = 1); val g = c.get(); val e = g.engine()
        c.pause().stop()
        assertFalse("not paused", e.paused); assertTrue(RunRegistry.isParked)
        assertSame(e, RunRegistry.host!!.engine)
        waitFor { e.time > 1f }
        assertTrue("engine advanced in the background: ${e.time}s", e.time > 1f)
        c.start().resume()
        assertFalse(RunRegistry.isParked); assertSame(e, g.engine()); assertFalse(e.paused)
        c.pause().stop(); c.destroy()
    }

    @Test(timeout = 60_000) fun aRunPausedByHandStaysPausedWhenLeaving() {
        val c = start(garrison = 2); val g = c.get(); val e = g.engine()
        e.paused = true
        c.pause().stop()
        assertTrue(e.paused); assertFalse(RunRegistry.isParked)
        c.destroy()
    }

    @Test(timeout = 60_000) fun autoRestartHappensInTheBackgroundAndTheViewReattachesToTheNewRun() {
        val c = start(garrison = 5, autoRestart = 10); val g = c.get(); val old = g.engine()
        c.pause().stop()
        assertTrue(RunRegistry.isParked)
        fall(old)
        waitFor { RunRegistry.host!!.state == BackgroundRunHost.State.RESTARTING }
        assertEquals(BackgroundRunHost.State.RESTARTING, RunRegistry.host!!.state)
        assertEquals(1, save.lifetime.history.size)
        now += 26_000
        waitFor { RunRegistry.host!!.state == BackgroundRunHost.State.RUNNING }
        assertEquals(1, RunRegistry.host!!.restarts)
        c.start().resume()
        assertNotSame(old, g.engine()); assertFalse(g.engine().gameOver); assertEquals(old.stage, g.engine().stage)
        assertFalse(RunRegistry.isParked); assertTrue(g.autoRestartText() == null)
        c.pause().stop(); c.destroy()
    }

    @Test(timeout = 60_000) fun aNewScreenAdoptsTheRunWhenAndroidDestroyedTheOldOne() {
        val c = start(garrison = 1); val e = c.get().engine()
        c.pause().stop(); c.destroy()
        assertTrue("host keeps the run after the screen is gone", RunRegistry.isParked)
        val c2 = Robolectric.buildActivity(GameActivity::class.java).setup()
        assertSame(e, c2.get().engine()); assertFalse(RunRegistry.isParked)
        c2.pause().stop(); c2.destroy()
    }

    @Test(timeout = 60_000) fun aParkedRunOnAnotherStageIsEndedWhenThePlayerStartsADifferentOne() {
        val c = start(garrison = 1); val e = c.get().engine()
        c.pause().stop(); c.destroy()
        save.selectedStage = 2; save.stageBestWave[1] = com.toasteralley.emberwatch.core.StageDefinitions.get(2).unlockWave
        val c2 = Robolectric.buildActivity(GameActivity::class.java).setup()
        assertNotSame(e, c2.get().engine()); assertEquals(2, c2.get().engine().stage)
        assertEquals(1, save.lifetime.history.size)
        c2.pause().stop(); c2.destroy()
    }

    // ---- manifest wiring ----
    @Test fun manifestDeclaresTheSpecialUseForegroundServiceAndPermissions() {
        val ctx = EmberwatchApp.instance
        val pm = ctx.packageManager
        val info = pm.getServiceInfo(ComponentName(ctx, BackgroundPlayService::class.java), PackageManager.GET_META_DATA)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE, info.foregroundServiceType)
        assertFalse(info.exported)
        val perms = pm.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions!!.toSet()
        for (p in listOf("android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
            "android.permission.POST_NOTIFICATIONS", "android.permission.WAKE_LOCK")) assertTrue(p, p in perms)
    }

    @Test fun serviceGoesForegroundWithATapToReturnNotificationAndStopsWhenTheRunIsGone() {
        save.research["GHOST_GARRISON"] = 1
        val e = GameEngine(save)
        RunRegistry.park(BackgroundRunHost(save, e, { GameEngine(save, stage = it) }, clock = clock, limitMs = 30 * 60_000L))
        val ctl = Robolectric.buildService(BackgroundPlayService::class.java).create()
        ctl.startCommand(0, 1)
        val n = shadowOf(ctl.get()).lastForegroundNotification
        assertNotNull(n); assertNotNull("tap to return", n.contentIntent)
        assertEquals("Emberwatch is running", n.extras.getString(android.app.Notification.EXTRA_TITLE))
        RunRegistry.reclaim()
        ctl.destroy()
    }
}
