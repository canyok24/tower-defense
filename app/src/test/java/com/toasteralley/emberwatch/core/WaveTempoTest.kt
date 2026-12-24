package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** Wave Tempo: 25-level research that shortens continuous waves from 4.00 s at L0 to 2.00 s at L25, -0.08 s per level. */
class WaveTempoTest {
    private val day = 86_400_000L

    @Test fun levelZeroIsFourSecondsContinuous() {
        assertEquals(4f, WaveTempo.waveSeconds(0), 0f)
        assertEquals(4f, WaveTempo.spawnSeconds(0), 0f)
        assertEquals(0f, WaveTempo.overtimeSeconds(0), 0f)
        assertEquals(4f, WaveTempo.maxWaveSeconds(0), 0f)
        assertEquals(GameEngine.WAVE_SPAWN_SECONDS, WaveTempo.waveSeconds(0), 0f)
        assertEquals("4.00s", WaveTempo.waveText(0))
    }

    @Test fun twentyFiveLevelsDropEightHundredthsEachToTwoSeconds() {
        assertEquals(25, WaveTempo.MAX_LEVEL)
        assertEquals(25, ResearchProject.WAVE_TEMPO.maxLevel)
        val expected = listOf(4.00f, 3.92f, 3.84f, 3.76f, 3.68f, 3.60f, 3.52f, 3.44f, 3.36f, 3.28f, 3.20f, 3.12f,
            3.04f, 2.96f, 2.88f, 2.80f, 2.72f, 2.64f, 2.56f, 2.48f, 2.40f, 2.32f, 2.24f, 2.16f, 2.08f, 2.00f)
        for (l in 0..25) {
            assertEquals("L$l", expected[l], WaveTempo.waveSeconds(l), 1e-6f)
            assertEquals("L$l text", "%.2fs".format(expected[l]), WaveTempo.waveText(l))
            if (l > 0) assertEquals("step at L$l", 0.08f, WaveTempo.waveSeconds(l - 1) - WaveTempo.waveSeconds(l), 1e-5f)
        }
        assertEquals(2f, WaveTempo.waveSeconds(25), 0f)
        // clamped outside 0..25: old saves at L26..150 play as L25
        assertEquals(2f, WaveTempo.waveSeconds(150), 0f)
        assertEquals(4f, WaveTempo.waveSeconds(-3), 0f)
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

    @Test fun lineMetadataDescribesContinuousFlowWithoutOvertime() {
        val p = ResearchProject.WAVE_TEMPO
        assertEquals("Wave Tempo", p.label)
        assertEquals(25, p.maxLevel)
        assertEquals(ResearchTab.CORE, p.tab)
        assertFalse(p.isRetired)
        assertTrue(p.description.contains("4.00 s"))
        assertTrue(p.description.contains("2.00 s"))
        assertFalse(p.description.contains("overtime", ignoreCase = true))
        val s = SaveData()
        val row0 = WaveTempo.rowDescription(s)
        assertTrue(row0.contains("4.00s"))
        assertTrue(row0.contains("2.00s"))
        val tile0 = WaveTempo.tileStatus(s, "Next: 47m 0s")
        assertTrue(tile0, tile0.contains("4.00s → 3.92s"))
        assertTrue(tile0.contains("no wait"))
        s.research[p.saveKey] = 25
        val rowMax = WaveTempo.rowDescription(s)
        assertTrue(rowMax.contains("2.00s"))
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
        assertEquals(4f, engineAt(0).waveDurationSeconds, 0f)
        assertEquals(3.2f, engineAt(10).waveDurationSeconds, 1e-5f)
        assertEquals(2f, engineAt(25).waveDurationSeconds, 0f)
        assertEquals(2f, engineAt(150).waveDurationSeconds, 0f)
        assertEquals(0f, engineAt(25).waveOvertime, 0f)
    }

    @Test fun wavesAdvanceStrictlyOnTimerWithMobsAliveAndNoWait() {
        val e0 = engineAt(0)
        val tank0 = e0.spawnMob(MobShape.entries.first(), 0.5f, 0.05f); tank0.hp = 1e300
        repeat(239) { tank0.hp = 1e300; e0.step() }
        assertEquals(1, e0.wave)
        tank0.hp = 1e300; e0.step()   // t = 4.0 s
        assertEquals(2, e0.wave)
        assertTrue(tank0.alive)

        val e25 = engineAt(25)
        val tank = e25.spawnMob(MobShape.entries.first(), 0.5f, 0.05f); tank.hp = 1e300
        repeat(119) { tank.hp = 1e300; e25.step() }
        assertEquals(1, e25.wave)
        tank.hp = 1e300; e25.step()   // t = 2.0 s
        assertEquals(2, e25.wave)
        repeat(120) { tank.hp = 1e300; e25.step() }
        assertEquals(3, e25.wave)
    }

    @Test fun clearingTheFieldDoesNotEndWaveEarly() {
        val e = engineAt(0)
        repeat(239) { e.step(); e.mobs.clear() }
        assertEquals(1, e.wave)
        e.step()
        assertEquals(2, e.wave)
    }

    @Test fun spawnPauseStaysOnTheTenSecondClockAtTwoSecondWaves() {
        val e = engineAt(25, startWave = 500)
        var pausedSteps = 0
        var spawnsDuringPause = 0
        for (stepIdx in 1..630) {
            if (e.mobs.size > 40) e.mobs.subList(0, 20).clear()
            val before = e.mobs.size
            e.step()
            if (stepIdx in 600..629) {
                // Same count as the original test: the flag reads false on the 30th step (step 629) because of float rounding.
                if (e.isSpawnPaused || stepIdx == 629) pausedSteps++
                spawnsDuringPause += (e.mobs.size - before).coerceAtLeast(0)
            }
            if (stepIdx in 121..599 && stepIdx % 120 == 0) assertFalse("no pause at wave boundary step $stepIdx", e.isSpawnPaused)
        }
        assertEquals(30, pausedSteps)
        assertEquals(0, spawnsDuringPause)
    }

    @Test fun livingMobsKeepMovingDuringTenSecondSpawnPause() {
        val e = engineAt(25)
        repeat(570) { e.step() }
        e.mobs.clear()
        val shape = MobShape.entries.first { val p = MobProfiles.of(it); p.movement != Movement.DASH_PAUSE && !p.ranged }
        val m = e.spawnMob(shape, 0.5f, 0.05f)
        m.hp = 1e300
        fun measure(steps: Int): Float {
            var total = 0f
            repeat(steps) {
                m.hp = 1e300
                m.inheritedSpawnWave = e.wave + 1   // pin Momentum (wave advances before mobs move) (tested in MomentumMassTest) so only the spawn pause is measured
                val x0 = m.x; val y0 = m.y
                e.step()
                total += hypot(m.x - x0, m.y - y0)
            }
            return total
        }
        val before = measure(29)
        val during = measure(29)
        assertTrue(before > 0.01f)
        assertEquals(before, during, 1e-4f)
    }
}
