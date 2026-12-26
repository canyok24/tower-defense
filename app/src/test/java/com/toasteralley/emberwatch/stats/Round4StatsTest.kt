package com.toasteralley.emberwatch.stats

import com.toasteralley.emberwatch.core.BackgroundTally
import com.toasteralley.emberwatch.core.BossFrequency
import com.toasteralley.emberwatch.core.BossRecord
import com.toasteralley.emberwatch.core.EmberSource
import com.toasteralley.emberwatch.core.EmberSplit
import com.toasteralley.emberwatch.core.ExtraStats
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.LifetimeStats
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.Round4Report
import com.toasteralley.emberwatch.core.RunStats
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.SessionTracker
import com.toasteralley.emberwatch.core.Stats
import com.toasteralley.emberwatch.core.StatsContext
import com.toasteralley.emberwatch.core.StatsReport
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.core.addRunEndEmber
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Round4StatsTest {
    private fun eng(save: SaveData = SaveData(), god: Boolean = false, start: Int = 1, uw: UltimateLoadout = UltimateLoadout.NONE) =
        GameEngine(save, uw, 1.0, seed = 5, godMode = god, startWave = start)

    @Test fun emberSourcesAddUpToTotalEmberEarned() {
        val e = eng()
        var i = 0
        while (!e.gameOver && i++ < 60 * 3600) e.step()
        val r = e.runStats
        assertTrue("earned some Ember", r.emberEarned > 0)
        assertTrue("kills paid Ember", r.r4.emberBySource[EmberSource.KILLS.ordinal] > 0)
        assertTrue("waves paid Ember", r.r4.emberBySource[EmberSource.WAVES.ordinal] > 0)
        assertEquals(r.emberEarned, r.r4.emberSourcesTotal(), 1e-6 * r.emberEarned)
        // run-end milestone + stage-clear Ember keeps the identity
        val (ms, clear) = EmberSplit.of(500, newlyCleared = true, finalMilestoneEmber = 200)
        r.addRunEndEmber(ms, clear)
        assertEquals(300.0, r.r4.emberBySource[EmberSource.MILESTONES.ordinal], 0.0)
        assertEquals(200.0, r.r4.emberBySource[EmberSource.STAGE_CLEARS.ordinal], 0.0)
        assertEquals(r.emberEarned, r.r4.emberSourcesTotal(), 1e-6 * r.emberEarned)
        // and in the lifetime, across runs
        val l = LifetimeStats(); l.record(r, true); l.record(r, true)
        assertEquals(l.emberEarned, l.r4.emberSourcesTotal(), 1e-6 * l.emberEarned)
    }

    @Test fun bossesSpawnedEarnRunAndBossSourceEmber() {
        val e = eng(god = true, start = 10)
        repeat(60 * 120) { e.step() }
        val x = e.runStats.r4
        assertTrue(x.bossesSpawned >= 1)
        assertTrue(x.emberBySource[EmberSource.BOSSES.ordinal] >= 0)
        assertEquals(0L, x.extraBosses)                         // no Boss Frequency research: wave 10/20 only
        assertTrue(x.bosses.size <= ExtraStats.BOSS_LIST_CAP)
    }

    @Test fun bossFrequencyBossesAreCountedAsExtraWithLoot() {
        val s = SaveData(); s.research[ResearchProject.BOSS_FREQUENCY.saveKey] = 5
        assertEquals(5, BossFrequency.interval(s))
        val e = eng(s, god = true, start = 5)
        repeat(60 * 200) { e.step() }
        val x = e.runStats.r4
        assertTrue("wave-5/15 bosses are extra: ${x.extraBosses}", x.extraBosses >= 1)
        assertTrue(x.bossesSpawned > x.extraBosses)
        if (x.bosses.any { it.extra && it.killSec >= 0 }) assertTrue(x.extraBossEmber > 0 && x.extraBossGems > 0)
    }

    @Test fun bossCountersAndStageKillTimes() {
        val x = ExtraStats()
        val a = BossRecord(10, 2, false, 0f); val b = BossRecord(15, 2, true, 100f)
        x.bossSpawned(a); x.bossSpawned(b)
        x.bossHurtYou(a, 30.0); x.bossHurtYou(b, 10.0); x.bossHurtYou(b, Double.NaN)
        x.bossKilled(a, 12f); x.bossKilled(b, 104f); x.extraLoot(50.0, 2, 300.0)
        assertEquals(20.0, x.avgBossDamage(), 1e-9)
        assertEquals(8.0, x.avgBossKillSec(), 1e-9)
        assertEquals(4.0, x.stageBossFastest[1], 1e-9); assertEquals(2L, x.stageBossKills[1])
        assertEquals(1L, x.extraBosses); assertEquals(2L, x.extraBossGems)
        repeat(100) { x.bossSpawned(BossRecord(it, 1, false, 0f)) }
        assertEquals(ExtraStats.BOSS_LIST_CAP, x.bosses.size)
        assertEquals(102L, x.bossesSpawned)
    }

    @Test fun interestCapRateNeverNaN() {
        val x = ExtraStats()
        assertEquals(0.0, x.interestCapPct(), 0.0)
        x.noteInterest(true); x.noteInterest(false); x.noteInterest(true); x.noteInterest(true)
        assertEquals(0.75, x.interestCapPct(), 1e-9)
    }

    @Test fun ultimateUptimeIsBoundedByRunTime() {
        val e = eng(god = true, start = 50, uw = UltimateLoadout.all(5))
        repeat(60 * 90) { e.step() }
        val up = e.runStats.r4.uwActiveSec
        val gs = e.runStats.gameSec
        for (u in Ultimate.entries) assertTrue("${u.label} ${up[u.ordinal]} <= $gs", up[u.ordinal] <= gs + 1e-3)
        assertEquals(gs, up[Ultimate.LIGHTHOUSE.ordinal], 0.05)
        assertTrue("some timed Ultimate fired", Ultimate.entries.count { up[it.ordinal] > 0 } >= 3)
    }

    @Test fun defenseCountersTickInARealRun() {
        val save = SaveData().apply { workshop[Upgrade.CHARGES.saveKey] = 20; bestWave = 200 }
        // Seed 1: with the Dec 26, 2026 roster the shared RNG lays seed 5's charges off the lanes mobs walk, so no charge is touched.
        val e = GameEngine(save, UltimateLoadout.all(3), 1.0, seed = 1, godMode = true, startWave = 60)   // start 60: with the steeper mob HP curve, wave-200 mobs survive at the tower and fill the 100-mob cap
        repeat(20) { _ ->
            repeat(60 * 3) { e.step() }
        }
        val x = e.runStats.r4
        assertTrue("workshop mines (Charges) triggered", x.minesTriggered > 0)
        assertTrue(x.wallAbsorbed >= 0 && x.wallBreaks >= 0 && x.knockbacks >= 0 && x.orbHits >= 0)
    }

    @Test fun saveIsAdditiveRoundTripsAndOldSavesReadZero() {
        val r = RunStats()
        r.r4.wallBreaks = 3; r.r4.wallRebuilds = 2; r.r4.wallAbsorbed = 99.5; r.r4.minesTriggered = 7
        r.r4.orbHits = 11; r.r4.knockbacks = 4; r.r4.uwActiveSec[0] = 12.0; r.r4.bgWaves = 5; r.r4.bgEmber = 40.0
        r.r4.earn(EmberSource.KILLS, 10.0); r.emberEarned = 10.0
        val l = LifetimeStats(); l.record(r, true); l.record(r, false)
        l.r4.sessions = 4; l.r4.endSession(60_000); l.r4.endSession(30_000)
        val back = LifetimeStats.fromJson(JSONObject(l.toJson().toString()))
        assertEquals(l.r4.toJson().toString(), back.r4.toJson().toString())
        assertEquals(6L, back.r4.wallBreaks); assertEquals(10L, back.r4.bgWaves); assertEquals(60_000L, back.r4.longestSessionMs)
        val old = LifetimeStats.fromJson(JSONObject().put("damageDealt", 5.0))   // pre-round-4 save
        assertEquals(0L, old.r4.wallBreaks); assertEquals(0.0, old.r4.emberSourcesTotal(), 0.0)
        assertFalse(old.toJson().toString().contains("NaN"))
        x(old)
    }
    private fun x(l: LifetimeStats) { for (s in StatsReport.lifetime(l, StatsContext())) for (row in s.rows) assertFalse(row.value.contains("NaN")) }

    @Test fun backgroundTallyAndSessions() {
        val into = ExtraStats(); val t = BackgroundTally()
        t.end(10, 10.0, 0, into); assertEquals(0L, into.bgWaves)       // not active: no-op
        t.begin(10, 100.0, 1_000); t.end(17, 160.0, 61_000, into)
        assertEquals(7L, into.bgWaves); assertEquals(60.0, into.bgEmber, 1e-9); assertEquals(60_000L, into.bgMs)
        val life = ExtraStats(); val s = SessionTracker { life }
        s.onStart(0); s.onStart(10); assertFalse(s.onStop(20)); assertTrue(s.onStop(5_000))   // activity hand-off = one session
        s.onStart(10_000); assertTrue(s.onStop(30_000))
        assertEquals(2L, life.sessions); assertEquals(20_000L, life.longestSessionMs); assertEquals(25_000L, life.sessionMs)
        assertFalse(s.onStop(40_000))
    }

    @Test fun groupsLiveInsideTheMappedSections() {
        val life = LifetimeStats(); val r = RunStats(); life.record(r, true)
        val expect = mapOf(
            StatsReport.ECONOMY to listOf(Round4Report.EFFICIENCY, Round4Report.EMBER_SOURCES),
            StatsReport.ENEMIES to listOf(Round4Report.BOSSES),
            StatsReport.SURVIVAL to listOf(Round4Report.DEFENSE),
            StatsReport.STORE to listOf(Round4Report.ULTIMATES),
            StatsReport.HABITS to listOf(Round4Report.SESSIONS),
        )
        for (secs in listOf(StatsReport.run(r, life, StatsContext()), StatsReport.lifetime(life, StatsContext()))) {
            assertEquals(StatsReport.SECTIONS, secs.map { it.title })               // no new top-level sections
            for ((title, groups) in expect) {
                val headers = secs.first { it.title == title }.rows.filter { it.header }.map { it.label }
                assertTrue("$title has $groups, got $headers", headers.containsAll(groups))
            }
        }
        val rows = StatsReport.lifetime(life, StatsContext()).flatMap { it.rows }.map { it.label }
        for (label in listOf("Damage per Cash spent", "Shots per kill", "Interest hit its cap", "From kills", "From wave rewards", "From bosses",
            "From milestones", "From stage clears", "Bosses spawned", "Extra bosses (Boss Frequency)", "Extra boss loot",
            "Wall breaks / rebuilds", "Damage the wall absorbed", "Mines triggered", "Orb hits", "Knockbacks",
            "Gems spent per day saved by rushing", "Session count", "Longest session",
            "Waves cleared in background (Live stats)", "Ember earned in background (Live stats)"))
            assertTrue("missing $label", label in rows)
    }

    @Test fun disabledStatsLeaveRound4Untouched() {
        Stats.enabled = false
        try {
            val x = ExtraStats(); x.noteInterest(true); x.earn(EmberSource.KILLS, 5.0); x.bossSpawned(BossRecord(1, 1, true, 0f))
            assertEquals(0L, x.interestWaves); assertEquals(0.0, x.emberSourcesTotal(), 0.0); assertEquals(0L, x.bossesSpawned)
        } finally { Stats.enabled = true }
    }
}
