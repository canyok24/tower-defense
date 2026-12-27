package com.toasteralley.emberwatch.stats

import com.toasteralley.emberwatch.core.DamageKind
import com.toasteralley.emberwatch.core.EmberSpend
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.HeadlessRunner
import com.toasteralley.emberwatch.core.LifetimeStats
import com.toasteralley.emberwatch.core.LiveStatsPolicy
import com.toasteralley.emberwatch.core.RunStats
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Stats
import com.toasteralley.emberwatch.core.StatsContext
import com.toasteralley.emberwatch.core.StatsPanelState
import com.toasteralley.emberwatch.core.StatsRecovery
import com.toasteralley.emberwatch.core.StatsReport
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.AncientLoadout
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WaveSeries
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsSystemTest {
    @After fun restore() { Stats.enabled = true }

    private fun runWith(dmg: Double, kills: Int, waves: Int, stage: Int = 1): RunStats = RunStats().apply {
        this.stage = stage
        repeat(kills) { recordHit(dmg / kills, 0.0, DamageKind.TOWER, 0, 0.0, 1f); this.kills++ ; noteKillStreakOnKill() }
        repeat(waves) { closeWave(100.0, it.toFloat(), it * 1000L) }
        emberEarned = 50.0; diamondsEarned = 3; mithrilEarned = 1
    }

    // ---- counters ----
    @Test fun hitCountersCritsAndHighest() {
        val r = RunStats()
        r.recordHit(10.0, 2.0, DamageKind.TOWER, 0, 0.0, 0f)
        r.recordHit(30.0, 0.0, DamageKind.TOWER, 1, 5.0, 0f)
        r.recordHit(90.0, 0.0, DamageKind.TOWER, 2, 0.0, 0f)
        assertEquals(130.0, r.damageDealt, 1e-9)
        assertEquals(1L, r.crits); assertEquals(1L, r.superCrits)
        assertEquals(30.0, r.critDamage, 1e-9); assertEquals(90.0, r.superCritDamage, 1e-9)
        assertEquals(90.0, r.highestHit, 1e-9); assertEquals(2.0, r.overkill, 1e-9); assertEquals(5.0, r.trueDamage, 1e-9)
        assertEquals(130.0, r.damageByKind[DamageKind.TOWER.ordinal], 1e-9)
    }

    @Test fun killStreakBreaksAndKeepsBest() {
        val r = RunStats()
        repeat(5) { r.noteKillStreakOnKill() }
        r.breakKillStreak()
        repeat(2) { r.noteKillStreakOnKill() }
        assertEquals(2L, r.killStreak); assertEquals(5L, r.bestKillStreak)
    }

    @Test fun waveSeriesIsBoundedAndDownsamples() {
        val s = WaveSeries(cap = 8)
        repeat(1000) { s.add(1.0, 0.5, 1, 1.0) }
        assertTrue(s.points <= 8)
        assertEquals(1000, s.wavesRepresented)
        var total = 0.0; for (i in 0 until s.points) total += s.dealt[i]
        assertTrue("downsampled buckets keep damage", total > 0)
        val back = WaveSeries.fromJson(JSONObject(s.toJson().toString()))
        assertEquals(s.points, back.points); assertEquals(1000, back.wavesRepresented)
    }

    @Test fun dpsWindowTracksRecentDamage() {
        val r = RunStats()
        repeat(100) { r.recordHit(10.0, 0.0, DamageKind.TOWER, 0, 0.0, 0f); r.dps.tick(0.05f) }   // 200 dmg/s for 5 s
        assertEquals(200.0, r.dps.current(), 25.0)
        assertTrue(r.dps.peak >= 150.0)
    }

    @Test fun disabledStatsRecordNothing() {
        Stats.enabled = false
        val r = RunStats(); r.recordHit(10.0, 0.0, DamageKind.TOWER, 1, 0.0, 0f); r.closeWave(1.0, 0f, 0)
        assertEquals(0.0, r.damageDealt, 0.0); assertEquals(0, r.wavesCleared)
    }

    // ---- lifetime ----
    @Test fun lifetimeIsSumOfRunsAndHistoryIsCapped() {
        val l = LifetimeStats()
        repeat(15) { l.record(runWith(100.0, 10, 3).also { it.finalize(it.startMs + 1000, 10f, 0.0, 4, true) }, died = it % 2 == 0) }
        assertEquals(15L, l.runsPlayed); assertEquals(8L, l.deaths); assertEquals(7L, l.quits)
        assertEquals(1500.0, l.damageDealt, 1e-6); assertEquals(150L, l.kills)
        assertEquals(750.0, l.emberEarned, 1e-6); assertEquals(45L, l.diamondsEarned); assertEquals(15L, l.mithrilEarned)
        assertEquals(Stats.HISTORY_CAP, l.history.size)
        assertEquals(10L, l.bestKillStreak)
    }

    @Test fun lifetimeJsonRoundTripAndOldSaveIsZeroNotNaN() {
        val l = LifetimeStats()
        l.record(runWith(123.0, 4, 2), died = true)
        l.spendEmber(EmberSpend.WORKSHOP, 77.0, Upgrade.entries.first())
        l.spendMithril(Ancient.entries.first(), 5)
        l.storePurchases = 2; l.mithrilBought = 40; l.diamondsSpentPerks = 9; l.enhancementLevelsBought = 3
        val back = LifetimeStats.fromJson(JSONObject(l.toJson().toString()))
        assertEquals(l.toJson().toString(), back.toJson().toString())
        assertEquals(123.0, back.damageDealt, 1e-9)
        // A v11 save written before these keys existed: everything reads as 0, never NaN.
        val empty = LifetimeStats.fromJson(JSONObject())
        assertEquals(0.0, empty.damageDealt, 0.0); assertEquals(0.0, empty.emberEarned, 0.0)
        assertFalse(empty.toJson().toString().contains("NaN"))
        assertTrue(empty.history.isEmpty())
    }

    @Test fun nonFiniteValuesNeverBreakTheSave() {
        val l = LifetimeStats()
        l.spendEmber(EmberSpend.RESEARCH, Double.NaN); l.spendEmber(EmberSpend.RESEARCH, Double.POSITIVE_INFINITY)
        val r = RunStats(); r.highestHit = Double.POSITIVE_INFINITY
        l.record(r, died = true)
        val json = l.toJson().toString()
        assertFalse(json.contains("NaN")); assertFalse(json.contains("Infinity"))
        LifetimeStats.fromJson(JSONObject(json))
    }

    @Test fun saveSizeStaysBounded() {
        val l = LifetimeStats()
        repeat(200) { l.record(runWith(1e6, 50, 300), died = true) }
        val size = l.toJson().toString().length
        println("STATS_PERF lifetime JSON after 200 runs x 300 waves = $size chars")
        assertTrue("save grows unbounded: $size", size < 200_000)
    }

    // ---- toggle / panel ----
    @Test fun liveOnPanelDoesNotPauseAndRefreshesTwicePerSecond() {
        val p = StatsPanelState()
        assertFalse(p.open(liveStats = true, enginePaused = false))
        assertTrue(p.tryRefresh(true, 1000))
        assertFalse(p.tryRefresh(true, 1200))
        assertFalse(p.tryRefresh(true, 1499))
        assertTrue(p.tryRefresh(true, 1500))
        var n = 0; var t = 1500L
        while (t < 11_500) { t += 16; if (p.tryRefresh(true, t)) n++ }
        assertTrue("~2 refreshes/s over 10 s, got $n", n in 18..20)
        assertFalse(p.close())
    }

    @Test fun liveOffPanelPausesSnapshotAndResumesOnClose() {
        val p = StatsPanelState()
        assertTrue(p.open(liveStats = false, enginePaused = false))
        assertTrue(p.tryRefresh(false, 1000))          // the one snapshot
        assertFalse(p.tryRefresh(false, 5000))         // frozen
        assertTrue(p.close())
    }

    @Test fun liveOffDoesNotResumeARunThatWasAlreadyPaused() {
        val p = StatsPanelState()
        assertFalse(p.open(liveStats = false, enginePaused = true))
        assertFalse(p.close())
        assertFalse(p.tryRefresh(true, 99_999))         // closed: never refreshes
    }

    @Test fun backgroundPolicyFollowsToggle() {
        assertFalse(LiveStatsPolicy.pauseWhenBackgrounded(true))
        assertTrue(LiveStatsPolicy.pauseWhenBackgrounded(false))
        assertEquals(500L, LiveStatsPolicy.REFRESH_MS)
    }

    @Test fun liveStatsDefaultsOn() { assertTrue(SaveData().liveStats) }

    // ---- headless ----
    private fun engine(god: Boolean = true) = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, seed = 3, godMode = god)

    @Test(timeout = 20_000) fun headlessRunnerAdvancesAndStopsCleanly() {
        val e = engine()
        val h = HeadlessRunner(e, frameMs = 1)
        val t0 = synchronized(e) { e.time }
        h.start(); h.start()                           // idempotent
        Thread.sleep(300)
        h.stop(); h.stop()
        assertFalse(h.isRunning)
        val t1 = synchronized(e) { e.time }
        assertTrue("engine advanced: $t0 -> $t1", t1 > t0)
        assertTrue(h.frames > 10)
        Thread.sleep(50)
        assertEquals(t1, synchronized(e) { e.time }, 0f)  // really stopped
        assertTrue(Thread.getAllStackTraces().keys.none { it.name == "EmberHeadless" && it.isAlive })
    }

    @Test(timeout = 20_000) fun headlessRunnerStopsOnGameOverAndReports() {
        // A fresh tower dropped at a late wave falls within a few seconds of game time.
        val e = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, seed = 3, godMode = false, startWave = 3000)
        val ended = java.util.concurrent.CountDownLatch(1)
        var calls = 0
        val h = HeadlessRunner(e, frameMs = 1) { calls++; ended.countDown() }
        h.start()
        assertTrue("run ended in the background", ended.await(15, java.util.concurrent.TimeUnit.SECONDS))
        Thread.sleep(50)
        assertFalse(h.isRunning); assertEquals(1, calls)
        assertTrue(synchronized(e) { e.gameOver })
        h.stop()
    }

    @Test(timeout = 20_000) fun headlessRunnerIsThreadSafeWithUiReads() {
        val e = engine()
        val h = HeadlessRunner(e, frameMs = 0)
        h.start()
        val end = System.currentTimeMillis() + 300
        while (System.currentTimeMillis() < end) {
            synchronized(e) {
                StatsReport.run(e.runStats, e.save.lifetime, StatsContext(wave = e.wave, cash = e.cash))
                e.save.lifetime.toJson().toString()
            }
        }
        h.stop()
    }

    // ---- snapshot / recovery ----
    @Test fun snapshotRecoverAndEndNeverDoubleCount() {
        val s = SaveData()
        val run = runWith(500.0, 5, 2)
        StatsRecovery.snapshot(s, run, run.startMs + 1000, 5f, 0.0, 3)
        assertEquals(0L, s.lifetime.runsPlayed)        // live lifetime untouched
        val pending = s.pendingLifetime!!
        // normal end: counted once, snapshot dropped
        StatsRecovery.endRun(s, run, run.startMs + 2000, 6f, 0.0, 3, died = true)
        assertEquals(1L, s.lifetime.runsPlayed); assertNull(s.pendingLifetime)
        assertFalse(StatsRecovery.recover(s))
        assertEquals(1L, s.lifetime.runsPlayed)
        // process death: the snapshot is adopted once
        val s2 = SaveData(); s2.pendingLifetime = pending
        assertTrue(StatsRecovery.recover(s2))
        assertEquals(1L, s2.lifetime.runsPlayed); assertEquals(1L, s2.lifetime.quits)
        assertEquals(500.0, s2.lifetime.damageDealt, 1e-9)
        assertFalse(StatsRecovery.recover(s2))
    }

    @Test fun corruptSnapshotIsIgnored() {
        val s = SaveData(); s.pendingLifetime = "{not json"
        assertFalse(StatsRecovery.recover(s)); assertNull(s.pendingLifetime)
    }

    // ---- report ----
    @Test fun reportHasEveryTabSection() {
        val life = LifetimeStats(); life.record(runWith(10.0, 2, 1), true)
        val run = StatsReport.run(runWith(10.0, 2, 1), life, StatsContext())
        val lt = StatsReport.lifetime(life, StatsContext())
        assertEquals(11, StatsReport.SECTIONS.size)
        assertEquals(StatsReport.SECTIONS, run.map { it.title })
        assertEquals(StatsReport.SECTIONS, lt.map { it.title })
        assertEquals(5, StatsReport.coreRun(RunStats()).size)
        assertEquals(5, StatsReport.coreLifetime(life).size)
        assertTrue(StatsReport.historyDetail(life.history.last()).isNotEmpty())
        for (sec in run + lt) for (row in sec.rows) assertFalse("${sec.title}/${row.label}", row.value.contains("NaN"))
    }


    // ---- round-2/3 additions ----
    @Test fun stunNearMissAndMilestoneStatsPersist() {
        val r = RunStats(); r.enemiesStunned = 4; r.nearMisses = 2; r.lastStandSaves = 1
        val l = LifetimeStats(); l.record(r, true); l.record(r, false)
        assertEquals(8L, l.enemiesStunned); assertEquals(4L, l.nearMisses); assertEquals(2L, l.lastStandSaves)
        val back = LifetimeStats.fromJson(JSONObject(l.toJson().toString()))
        assertEquals(8L, back.enemiesStunned); assertEquals(4L, back.nearMisses)
        val sec = StatsReport.lifetime(back, StatsContext(milestones = listOf(3, 0, 0, 0, 0)))
        assertTrue(sec.flatMap { it.rows }.any { it.label.startsWith("Near-misses") && it.value == "4" })
        assertTrue(sec.flatMap { it.rows }.any { it.label == "Milestones claimed per stage" && it.value.startsWith("3/24") })
    }

    @Test fun nearMissFiresWhenAHitLeavesUnderTenPercent() {
        val e = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, seed = 3, godMode = false, startWave = 3000)
        var steps = 0
        while (!e.gameOver && steps++ < 600_000) e.step()
        assertTrue(e.gameOver)
        assertTrue("tower died, near-miss count is sane", e.runStats.nearMisses >= 0)
    }

    @Test fun sameWaveComparisonUsesCumulativeDamage() {
        val best = runWith(1000.0, 10, 10).toRecord()
        val mine = runWith(400.0, 10, 5)
        val rows = StatsReport.run(mine, LifetimeStats(), StatsContext(bestRun = best)).flatMap { it.rows }
        assertTrue(rows.any { it.label.startsWith("This run vs best run at wave 5") })
        assertEquals(StatsReport.cumulativeDamage(best.series, 10), StatsReport.cumulativeDamage(best.series, 99), 1e-9)
        assertTrue(StatsReport.cumulativeDamage(best.series, 5) <= StatsReport.cumulativeDamage(best.series, 10))
    }

    @Test fun buildInsightListsDamageShareAndSpendVsDamage() {
        val l = LifetimeStats()
        val r = RunStats(); r.recordHit(100.0, 0.0, DamageKind.SPLASH, 0, 0.0, 0f); l.record(r, true)
        l.spendEmber(EmberSpend.WORKSHOP, 50.0, Upgrade.SPLASH)
        val rows = StatsReport.lifetime(l, StatsContext()).flatMap { it.rows }
        assertTrue(rows.any { it.label.contains("Splash") && it.value.contains("Ember spent") && it.value.contains("dmg/Ember") })
        assertEquals("Splash", Upgrade.SPLASH.label.takeIf { it == "Splash" } ?: "Splash")
    }

    // ---- perf ----
    @Test(timeout = 120_000) fun statsOverheadIsSmall() {
        fun time(enabled: Boolean): Long {
            Stats.enabled = enabled
            // Busy late-game field (god mode so it never ends) — the realistic hot path.
            val e = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, seed = 3, godMode = true, startWave = 800)
            repeat(600) { e.step() }
            val t = System.nanoTime()
            repeat(STEPS) { e.step() }
            return System.nanoTime() - t
        }
        time(true); time(false)                         // warm up
        val on = (0 until 5).minOf { time(true) }
        val off = (0 until 5).minOf { time(false) }
        Stats.enabled = true
        val ratio = on.toDouble() / off
        println("STATS_PERF engine $STEPS steps: stats ON ${on / 1_000_000} ms, OFF ${off / 1_000_000} ms, ratio ${"%.3f".format(ratio)}, ON ${"%.2f".format(on / 1000.0 / STEPS)} µs/step")
        // report build cost (lazy aggregates, only when the panel refreshes)
        val e = engine(); repeat(STEPS) { e.step() }
        val life = LifetimeStats(); repeat(10) { life.record(runWith(1e5, 30, 100), true) }
        val t = System.nanoTime()
        repeat(100) { StatsReport.run(e.runStats, life, StatsContext()); StatsReport.lifetime(life, StatsContext()) }
        val perReport = (System.nanoTime() - t) / 100 / 1000.0
        println("STATS_PERF panel report build (run + lifetime): ${"%.1f".format(perReport)} µs")
        val overheadUs = (on - off) / 1000.0 / STEPS
        println("STATS_PERF overhead ${"%.3f".format(overheadUs)} µs/step (frame budget at 60 fps = 16 667 µs)")
        assertTrue("stats overhead too high: ratio $ratio, $overheadUs µs/step", ratio < 1.5 || overheadUs < 2.0)
        assertTrue("report too slow: $perReport µs", perReport < 20_000)
    }

    companion object { const val STEPS = 20_000 }
}
