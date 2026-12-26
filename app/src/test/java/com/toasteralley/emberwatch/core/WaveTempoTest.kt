package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Wave Tempo: 25-level research that shortens the 26.00 s wave spawn window at L0 to 13.00 s at L25, -0.52 s per level; a silent 7.00 s breather follows every spawn window. */
class WaveTempoTest {
    private val day = 86_400_000L

    @Test fun levelZeroIsTwentySixSecondSpawnPlusSevenSecondBreather() {
        assertEquals(26f, WaveTempo.waveSeconds(0), 0f)
        assertEquals(26f, WaveTempo.spawnSeconds(0), 0f)
        assertEquals(7f, WaveTempo.overtimeSeconds(0), 0f)
        assertEquals(33f, WaveTempo.maxWaveSeconds(0), 0f)
        assertEquals(GameEngine.WAVE_SPAWN_SECONDS, WaveTempo.waveSeconds(0), 0f)
        assertEquals(GameEngine.WAVE_OVERTIME, WaveTempo.overtimeSeconds(0), 0f)
        assertEquals("26.00s", WaveTempo.waveText(0))
    }

    @Test fun twentyFiveLevelsDropFiftyTwoHundredthsEachToThirteenSeconds() {
        assertEquals(25, WaveTempo.MAX_LEVEL)
        assertEquals(25, ResearchProject.WAVE_TEMPO.maxLevel)
        val expected = (0..25).map { (2600 - 52 * it) / 100f }
        for (l in 0..25) {
            assertEquals("L$l", expected[l], WaveTempo.waveSeconds(l), 1e-6f)
            assertEquals("L$l text", "%.2fs".format(expected[l]), WaveTempo.waveText(l))
            if (l > 0) assertEquals("step at L$l", 0.52f, WaveTempo.waveSeconds(l - 1) - WaveTempo.waveSeconds(l), 1e-5f)
            assertEquals("breather at L$l", 7f, WaveTempo.overtimeSeconds(l), 0f)
        }
        assertEquals(13f, WaveTempo.waveSeconds(25), 0f)
        // clamped outside 0..25: old saves at L26..150 play as L25
        assertEquals(13f, WaveTempo.waveSeconds(150), 0f)
        assertEquals(26f, WaveTempo.waveSeconds(-3), 0f)
    }

    @Test fun allTwentyFiveLevelsTakeExactlySevenDaysAndRiseSmoothly() {
        val p = ResearchProject.WAVE_TEMPO
        val total = (0 until 25).sumOf { p.durationMs(it) }
        assertEquals(7 * day, total)
        for (l in 1 until 25) {
            assertTrue("duration must grow at L$l", p.durationMs(l) > p.durationMs(l - 1))
            val ratio = p.durationMs(l).toDouble() / p.durationMs(l - 1)
            assertEquals("smooth geometric rise at L$l", 1.15, ratio, 0.001)
        }
        assertTrue("level 1 under an hour", p.durationMs(0) < 3_600_000L)
        assertTrue("level 25 about a day", p.durationMs(24) in (20 * 3_600_000L)..(24 * 3_600_000L))
    }

    @Test fun researchSpeedLabAppliesLikeAnyOtherLine() {
        val s = SaveData().apply { research[ResearchProject.RESEARCH_SPEED.saveKey] = 50 }   // x2.0
        val bay = ResearchBay(s)
        val base = ResearchProject.WAVE_TEMPO.durationMs(24)
        assertEquals(base.toDouble() / 2, bay.duration(ResearchProject.WAVE_TEMPO, 24).toDouble(), 2.0)
    }

    @Test fun emberCostGrowsSmoothlyFromTheOldCurve() {
        val p = ResearchProject.WAVE_TEMPO
        assertEquals(500_000.0, p.emberCost(0), 0.0)
        assertEquals(2_204_272.0, p.emberCost(24), 0.0)
        assertEquals(28_931_722.0, (0 until 25).sumOf { p.emberCost(it) }, 0.0)
        for (l in 1 until 25) assertTrue(p.emberCost(l) > p.emberCost(l - 1))
    }

    @Test fun lineMetadataDescribesTheSpawnWindow() {
        val p = ResearchProject.WAVE_TEMPO
        assertEquals("Wave Tempo", p.label)
        assertEquals(25, p.maxLevel)
        assertEquals(ResearchTab.CORE, p.tab)
        assertFalse(p.isRetired)
        assertTrue(p.description.contains("26.00 s"))
        assertTrue(p.description.contains("13.00 s"))
        assertFalse(p.description.contains("overtime", ignoreCase = true))
        val s = SaveData()
        val row0 = WaveTempo.rowDescription(s)
        assertTrue(row0.contains("26.00s"))
        assertTrue(row0.contains("13.00s"))
        val tile0 = WaveTempo.tileStatus(s, "Next: 47m 0s")
        assertTrue(tile0, tile0.contains("26.00s → 25.48s"))
        assertFalse(tile0.contains("no wait"))
        s.research[p.saveKey] = 25
        val rowMax = WaveTempo.rowDescription(s)
        assertTrue(rowMax.contains("13.00s"))
        assertTrue(rowMax.contains("complete"))
    }

    @Test fun oldSavesKeepTheirLevelCappedAtTwentyFive() {
        for (old in listOf(0, 1, 24, 25, 26, 80, 150)) {
            val s = SaveData().apply { research[ResearchProject.WAVE_TEMPO.saveKey] = old }
            SaveMigrations.normalize(s)
            assertEquals("old level $old", minOf(old, 25), s.level(ResearchProject.WAVE_TEMPO))
        }
    }

    @Test fun researchInProgressPastTwentyFiveFinishesAtTwentyFive() {
        val now = 1_000_000L
        // Running L140 -> L141 on an old save, and a batch that ends at L150.
        for ((owned, target) in listOf(140 to 141, 20 to 150, 25 to 30)) {
            val s = SaveData().apply {
                ember = 1e12
                research[ResearchProject.WAVE_TEMPO.saveKey] = owned
                activeResearch += ActiveResearch(ResearchProject.WAVE_TEMPO, target, now, now + 3_600_000L, 0)
            }
            SaveMigrations.normalize(s)
            assertEquals(minOf(owned, 25), s.level(ResearchProject.WAVE_TEMPO))
            assertEquals(1, s.activeResearch.size)
            assertEquals(25, s.activeResearch[0].targetLevel)
            val clock = object : Clock { override fun now() = now + 7_200_000L }
            val bay = ResearchBay(s, clock)
            bay.tick()
            assertTrue(s.activeResearch.isEmpty())
            assertEquals(25, s.level(ResearchProject.WAVE_TEMPO))
        }
    }

    // ---------------------------------------------------------------- engine
    private fun engineAt(level: Int, startWave: Int = 1, stage: Int = 1): GameEngine {
        val s = SaveData(); if (level > 0) s.research[ResearchProject.WAVE_TEMPO.saveKey] = level
        return GameEngine(s, UltimateLoadout.NONE, 1.0, stage = stage, startWave = startWave, seed = 7, godMode = true)
    }

    @Test fun engineReadsTheTempoLevel() {
        assertEquals(26f, engineAt(0).waveSpawnSeconds, 0f)
        assertEquals(33f, engineAt(0).waveDurationSeconds, 0f)
        assertEquals(20.8f, engineAt(10).waveSpawnSeconds, 1e-5f)
        assertEquals(27.8f, engineAt(10).waveDurationSeconds, 1e-5f)
        assertEquals(13f, engineAt(25).waveSpawnSeconds, 0f)
        assertEquals(20f, engineAt(25).waveDurationSeconds, 0f)
        assertEquals(20f, engineAt(150).waveDurationSeconds, 0f)
        assertEquals(7f, engineAt(25).waveOvertime, 0f)
    }

    private fun steps(seconds: Float): Int = Math.round(seconds * 60f)

    @Test fun wavesAdvanceAfterSpawnWindowPlusSilentBreatherWithMobsAlive() {
        for ((tempo, spawn) in listOf(0 to 26f, 25 to 13f)) {
            val e = engineAt(tempo)
            val tank = e.spawnMob(MobShape.entries.first(), 0.5f, 0.05f); tank.hp = 1e300
            repeat(steps(spawn) - 1) { tank.hp = 1e300; e.step() }
            assertEquals("tempo $tempo still spawning", 1, e.wave)
            assertFalse(e.inWaveCooldown)
            if (!e.inWaveCooldown) { tank.hp = 1e300; e.step() }   // spawn window over (float rounding may need one more step)
            tank.hp = 1e300; e.step()   // breather begins, wave counter unchanged
            assertEquals(1, e.wave)
            assertTrue("tempo $tempo breather", e.inWaveCooldown)
            repeat(steps(7f) - 2) { tank.hp = 1e300; e.step() }
            assertEquals("tempo $tempo still in breather", 1, e.wave)
            repeat(2) { tank.hp = 1e300; e.step() }   // breather over
            assertEquals("tempo $tempo next wave", 2, e.wave)
            assertFalse(e.inWaveCooldown)
            assertTrue(tank.alive)
        }
    }

    @Test fun noNewWaveMobsSpawnDuringTheBreather() {
        val e = engineAt(0, startWave = 300)
        repeat(steps(26f)) { e.step(); e.mobs.clear() }
        if (!e.inWaveCooldown) { e.step(); e.mobs.clear() }
        assertTrue(e.inWaveCooldown)
        e.step(); e.mobs.clear()
        var spawned = 0
        repeat(steps(7f) - 2) {
            val before = e.mobs.size
            e.step()
            spawned += (e.mobs.size - before).coerceAtLeast(0)
            assertTrue(e.inWaveCooldown)
            e.mobs.clear()
        }
        assertEquals(0, spawned)
        assertFalse(e.isSpawnPaused)
    }

    @Test fun clearingTheFieldDoesNotEndWaveEarly() {
        val e = engineAt(0)
        repeat(steps(33f) - 1) { e.step(); e.mobs.clear() }
        assertEquals(1, e.wave)
        e.step()
        if (e.wave == 1) e.step()   // float rounding may need one more step
        assertEquals(2, e.wave)
    }

    @Test fun periodicTenSecondSpawnPauseIsGone() {
        val e = engineAt(25, startWave = 500)
        for (stepIdx in 1..steps(60f)) {
            if (e.mobs.size > 40) e.mobs.subList(0, 20).clear()
            e.step()
            assertFalse("periodic pause at step $stepIdx", e.isSpawnPaused)
        }
    }

    @Test fun livingMobsKeepMovingDuringTheBreather() {
        val e = engineAt(0)
        repeat(steps(26f) + 30) { e.step() }
        assertTrue(e.inWaveCooldown)
        e.mobs.clear()
        val shape = MobShape.entries.first { val p = MobProfiles.of(it); p.movement != Movement.DASH_PAUSE && !p.ranged }
        val m = e.spawnMob(shape, 0.5f, 0.05f)
        m.hp = 1e300
        var total = 0f
        repeat(60) {
            m.hp = 1e300
            m.inheritedSpawnWave = e.wave + 1
            val x0 = m.x; val y0 = m.y
            e.step()
            total += hypot(m.x - x0, m.y - y0)
        }
        assertTrue(e.inWaveCooldown)
        assertTrue("moved $total", total > 0.01f)
    }

    @Test fun pausedSnapshotRestoresABreatherInProgress() {
        val e = engineAt(0)
        repeat(steps(28f)) { e.step() }
        assertTrue(e.inWaveCooldown)
        val snap = PausedRunSnapshot.capture(e)
        val r = engineAt(0)
        r.restorePausedSnapshot(snap)
        assertEquals(e.waveTimerSeconds, r.waveTimerSeconds, 0f)
        assertTrue(r.inWaveCooldown)
    }
}
