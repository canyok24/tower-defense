package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ghost Garrison: research gating, toggle persistence, and the host that keeps the engine ticking while backgrounded. */
class BackgroundPlayTest {
    private val min = 60_000L; private val hour = 60 * min; private val day = 24 * hour
    private var now = 1_000_000L
    private val clock = Clock { now }
    @After fun cleanup() { RunRegistry.reclaim(); StatsSession.current = null }

    private fun save(level: Int) = SaveData().apply { research[ResearchProject.GHOST_GARRISON.saveKey] = level }
    private fun engine(s: SaveData, stage: Int = 1) = GameEngine(s, UltimateLoadout.from(s), 1.0, stage = stage, seed = 11)
    private fun host(s: SaveData, e: GameEngine = engine(s), limit: Long = BackgroundPlay.limitMs(s) ?: 0L,
                     finished: Boolean = false, countdown: AutoRestart.Countdown? = null) =
        BackgroundRunHost(s, e, { st -> engine(s, st) }, clock = clock, limitMs = limit, initialCountdown = countdown, finished = finished)
    private fun fall(e: GameEngine) { val f = GameEngine::class.java.getDeclaredField("gameOver"); f.isAccessible = true; f.setBoolean(e, true) }
    private fun runFor(h: BackgroundRunHost, seconds: Int) { repeat(seconds * 60) { h.tick(1f / 60) } }

    // ---- unlock gating ----
    @Test fun lockedByDefaultAndLeavingTheAppStillPauses() {
        val s = SaveData().apply { liveStats = false }
        assertEquals(0, BackgroundPlay.level(s)); assertFalse(BackgroundPlay.isUnlocked(s)); assertFalse(BackgroundPlay.isActive(s))
        assertNull(BackgroundPlay.limitMs(s))
        assertTrue("today's behaviour: pause", BackgroundPlay.pauseWhenBackgrounded(s))
    }

    @Test fun unlockedAndOnKeepsTheRunGoingEvenWithLiveStatsOff() {
        val s = save(1).apply { liveStats = false }
        assertTrue(s.backgroundPlay); assertTrue("default ON once unlocked", BackgroundPlay.isActive(s))
        assertFalse(BackgroundPlay.pauseWhenBackgrounded(s))
    }

    @Test fun toggleOffRestoresThePause() {
        val s = save(3).apply { liveStats = false; backgroundPlay = false }
        assertTrue(BackgroundPlay.isUnlocked(s)); assertFalse(BackgroundPlay.isActive(s))
        assertTrue(BackgroundPlay.pauseWhenBackgrounded(s))
    }

    @Test fun liveStatsOnKeepsItsOwnHistoricalBehaviour() {
        assertFalse(BackgroundPlay.pauseWhenBackgrounded(SaveData().apply { liveStats = true }))
    }

    @Test fun limitsGrowWithLevelAndLevelFiveIsUnlimited() {
        val expected = listOf(30 * min, 2 * hour, 6 * hour, 12 * hour)
        for (l in 1..4) assertEquals("L$l", expected[l - 1], BackgroundPlay.limitMs(l))
        assertTrue(BackgroundPlay.isUnlimited(5)); assertEquals(Long.MAX_VALUE, BackgroundPlay.limitMs(5))
        assertEquals(BackgroundPlay.limitMs(5), BackgroundPlay.limitMs(99))   // clamped
        assertNull(BackgroundPlay.limitMs(0)); assertNull(BackgroundPlay.limitMs(-2))
        assertEquals("30 min", BackgroundPlay.limitText(30 * min)); assertEquals("6 h", BackgroundPlay.limitText(6 * hour))
        assertEquals("no limit", BackgroundPlay.limitText(Long.MAX_VALUE))
    }

    // ---- research line ----
    @Test fun researchLineIsOnTheMainTabWithFiveLevelsAndAnEvocativeName() {
        val p = ResearchProject.GHOST_GARRISON
        assertEquals("Ghost Garrison", p.label); assertEquals(5, p.maxLevel); assertEquals(ResearchTab.CORE, p.tab); assertFalse(p.isRetired)
        assertEquals(12, p.gateWave)
        assertFalse(p.label.contains("background", ignoreCase = true))
        var prevD = 0L; var prevC = 0.0
        for (l in 0 until 5) {
            assertTrue("time rises", p.durationMs(l) > prevD); assertTrue("cost rises", p.emberCost(l) > prevC)
            prevD = p.durationMs(l); prevC = p.emberCost(l)
        }
        assertEquals(hour, p.durationMs(0)); assertEquals(3 * day, p.durationMs(4))
        assertEquals(1_000_000.0, p.emberCost(0), 0.0); assertEquals(81_000_000.0, p.emberCost(4), 0.0)
        // documented table (README)
        assertEquals(listOf(60L, 175L, 509L, 1483L, 4320L), (0..4).map { p.durationMs(it) / min })
    }

    @Test fun researchBayRunsItThroughTheNormalFlowAndGatesAtWave12() {
        val s = SaveData().apply { ember = 1e12; bestWave = 12; legacyUnlockedStage = 5 }
        val bay = ResearchBay(s)
        assertEquals(ResearchBay.StartResult.Ok, bay.startBulk(ResearchProject.GHOST_GARRISON, BulkTier.X1))
        bay.completeAllNow()
        assertEquals(1, BackgroundPlay.level(s)); assertEquals(30 * min, BackgroundPlay.limitMs(s))
        assertTrue(BackgroundPlay.isActive(s))
        val blocked = ResearchBay(SaveData().apply { ember = 1e12; bestWave = 11; legacyUnlockedStage = 5 }).check(ResearchProject.GHOST_GARRISON)
        assertTrue(blocked is ResearchBay.StartResult.Blocked)
    }

    @Test fun toggleAndLevelPersistAndOldSavesLoadAsOn() {
        val s = save(4); s.backgroundPlay = false
        val back = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(4, BackgroundPlay.level(back)); assertFalse(back.backgroundPlay)
        s.backgroundPlay = true
        assertTrue(SaveStore.fromJson(SaveStore.toJson(s)).backgroundPlay)
        val json = SaveStore.toJson(save(2)); json.remove("backgroundPlay")
        assertTrue("old save without the key loads ON", SaveStore.fromJson(json).backgroundPlay)
        assertEquals(SaveData.CURRENT_VERSION, SaveStore.fromJson(json).version)
    }

    // ---- the engine really advances while backgrounded ----
    @Test fun engineAdvancesWhileTheHostOwnsIt() {
        val s = save(1); val e = engine(s)
        val h = host(s, e)
        assertEquals(0f, e.time, 0f)
        runFor(h, 20)
        assertTrue("engine ticked ${e.time}s", e.time > 19f)
        assertTrue(h.state == BackgroundRunHost.State.RUNNING || h.state == BackgroundRunHost.State.ENDED)
        h.stop()
    }

    @Test fun aPausedEngineDoesNotAdvanceSoWithoutTheHostLeavingWouldFreezeTheRun() {
        val s = save(1); val e = engine(s); e.paused = true
        runFor(host(s, e), 5)
        assertEquals(0f, e.time, 0f)
    }

    @Test fun hostThreadStepsTheEngineInRealTimeAndGivesItBack() {
        val s = save(2); val e = engine(s)
        val h = host(s, e); RunRegistry.park(h)
        assertTrue(RunRegistry.isParked)
        val t0 = System.currentTimeMillis()
        while (e.time < 1f && System.currentTimeMillis() - t0 < 10_000) Thread.sleep(25)
        assertTrue("thread stepped the engine (${e.time}s)", e.time >= 1f)
        val back = RunRegistry.reclaim()!!
        assertFalse(RunRegistry.isParked); assertSame(e, back.engine); assertEquals(BackgroundRunHost.State.RUNNING, back.state)
        val frozen = e.time; Thread.sleep(150)
        assertEquals("stopped after hand-back", frozen, e.time, 0f)
        assertNull(RunRegistry.reclaim())
    }

    @Test fun timeAwayIsLimitedByLevelAndThenTheRunPausesWithoutLosingProgress() {
        val s = save(1); val e = engine(s)
        val h = host(s, e)
        runFor(h, 3)
        now += 29 * min; h.tick(1f / 60); assertEquals(BackgroundRunHost.State.RUNNING, h.state)
        assertEquals(1 * min, h.remainingMs()!!)
        now += 2 * min; h.tick(1f / 60)
        assertEquals(BackgroundRunHost.State.LIMIT_REACHED, h.state)
        assertTrue("paused, not lost", e.paused); assertFalse(e.gameOver)
        val t = e.time; runFor(h, 2); assertEquals(t, e.time, 0f)
    }

    @Test fun unlimitedLevelNeverHitsTheLimit() {
        val s = save(5); val e = engine(s)
        val h = host(s, e); assertNull(h.remainingMs())
        now += 400 * day; h.tick(1f / 60)
        assertEquals(BackgroundRunHost.State.RUNNING, h.state); assertFalse(e.paused)
    }

    // ---- Auto Restart interoperation ----
    @Test fun towerFallingInTheBackgroundSettlesOnceAndAutoRestartsOnTheSameStage() {
        val s = save(1).apply { research[ResearchProject.AUTO_RESTART.saveKey] = 10; stageBestWave[1] = StageDefinitions.get(2).unlockWave }
        val e = engine(s, 2); val h = host(s, e, limit = Long.MAX_VALUE)
        runFor(h, 2); fall(e); h.tick(1f / 60)
        assertEquals(BackgroundRunHost.State.RESTARTING, h.state)
        assertEquals(1, s.lifetime.history.size); assertTrue(RunSettlement.isSettled(e))
        assertEquals("Auto restart in 0:25", h.restartText())
        now += 10_000; h.tick(0.01f); assertEquals(BackgroundRunHost.State.RESTARTING, h.state)
        now += 16_000; h.tick(0.01f)
        assertEquals(BackgroundRunHost.State.RUNNING, h.state); assertEquals(1, h.restarts)
        assertNotSame(e, h.engine); assertEquals(2, h.engine.stage); assertFalse(h.engine.gameOver)
        runFor(h, 3); assertTrue(h.engine.time > 2.9f)
        assertSame(h.engine.runStats, StatsSession.current)
        // a second fall lands in History too
        fall(h.engine); h.tick(1f / 60)
        assertEquals(2, s.lifetime.history.size); assertTrue(s.lifetime.history.all { it.stage == 2 })
    }

    @Test fun towerFallingWithAutoRestartOffOrLockedJustEndsTheRun() {
        // Auto Restart researched but switched off
        val off = save(1).apply { research[ResearchProject.AUTO_RESTART.saveKey] = 5; autoRestart = false }
        val e1 = engine(off); val h1 = host(off, e1); fall(e1); h1.tick(1f / 60)
        assertEquals(BackgroundRunHost.State.ENDED, h1.state); assertEquals(1, off.lifetime.history.size)
        // Auto Restart never researched
        val locked = save(1)
        val e2 = engine(locked); val h2 = host(locked, e2); fall(e2); h2.tick(1f / 60)
        assertEquals(BackgroundRunHost.State.ENDED, h2.state); assertEquals(1, locked.lifetime.history.size)
        // researched and on: restarts
        val on = save(1).apply { research[ResearchProject.AUTO_RESTART.saveKey] = 5 }
        val e3 = engine(on); val h3 = host(on, e3); fall(e3); h3.tick(1f / 60)
        assertEquals(BackgroundRunHost.State.RESTARTING, h3.state)
    }

    @Test fun pendingCountdownHandedOverFromTheScreenKeepsCountingInTheBackground() {
        val s = save(1).apply { research[ResearchProject.AUTO_RESTART.saveKey] = 10 }
        val e = engine(s); fall(e); RunSettlement.settle(s, e, now)
        val c = AutoRestart.begin(s, clock)!!
        val h = host(s, e, limit = Long.MAX_VALUE, finished = true, countdown = c)
        assertEquals(BackgroundRunHost.State.RESTARTING, h.state)
        now += 26_000; h.tick(0.01f)
        assertEquals(BackgroundRunHost.State.RUNNING, h.state); assertNotSame(e, h.engine)
        assertEquals(1, s.lifetime.history.size)
    }

    @Test fun settleIsOncePerEngine() {
        val s = save(1); val e = engine(s); fall(e)
        assertNotNull(RunSettlement.settle(s, e, now)); assertNull(RunSettlement.settle(s, e, now))
        assertEquals(1, s.lifetime.history.size)
    }

    @Test fun backgroundWavesAreTalliedIntoTheStats() {
        val s = save(1).apply { liveStats = true }
        val e = engine(s, 1); val h = host(s, e)
        runFor(h, 60)
        val h2 = h.stop()
        assertTrue("background ms counted", h2.engine.runStats.r4.bgMs >= 0)
    }

    // ---- notification text ----
    @Test fun notificationDescribesWaveTimeLeftAndEndStates() {
        val s = save(1); val e = engine(s); val h = host(s, e)
        val (t, text) = com.toasteralley.emberwatch.service.BackgroundPlayService.describe(h)
        assertEquals("Emberwatch is running", t)
        assertTrue(text, text.contains("Wave ${e.wave}") && text.contains("pauses in 30:00") && text.contains("tap to return"))
        now += 31 * min; h.tick(0.01f)
        val (t2, text2) = com.toasteralley.emberwatch.service.BackgroundPlayService.describe(h)
        assertEquals("Run paused", t2); assertTrue(text2.contains("Tap to resume"))
        assertEquals("No run in progress", com.toasteralley.emberwatch.service.BackgroundPlayService.describe(null).second)
        assertEquals("1:00:00", BackgroundPlay.clock(hour)); assertEquals("0:05", BackgroundPlay.clock(5_000))
    }
}
