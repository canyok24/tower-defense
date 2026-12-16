package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

/** Wave Tempo: 150-level research that shortens waves; level 150 is a full 2 s capstone. */
class WaveTempoTest {
    private val day = 86_400_000L

    @Test fun levelZeroIsTheClassicWave() {
        assertEquals(16f, WaveTempo.spawnSeconds(0), 0f)
        assertEquals(10f, WaveTempo.overtimeSeconds(0), 0f)
        assertEquals(GameEngine.WAVE_SPAWN_SECONDS, WaveTempo.spawnSeconds(0), 0f)
        assertEquals(GameEngine.WAVE_OVERTIME, WaveTempo.overtimeSeconds(0), 0f)
        assertEquals("16.0–26.0s", WaveTempo.waveText(0))
    }

    @Test fun levelsOneToOneFortyNineAreALine() {
        assertEquals(10f, WaveTempo.spawnSeconds(149), 1e-5f)
        assertEquals(5f, WaveTempo.overtimeSeconds(149), 1e-5f)
        assertEquals("10.0–15.0s", WaveTempo.waveText(149))
        for (l in 1..149) {
            assertEquals(16f - 6f * (l / 149f), WaveTempo.spawnSeconds(l), 1e-5f)
            assertEquals(10f - 5f * (l / 149f), WaveTempo.overtimeSeconds(l), 1e-5f)
            assertTrue(WaveTempo.spawnSeconds(l) < WaveTempo.spawnSeconds(l - 1))
            assertTrue(WaveTempo.overtimeSeconds(l) < WaveTempo.overtimeSeconds(l - 1))
        }
    }

    @Test fun levelOneFiftyIsAFullTwoSecondCapstone() {
        assertEquals(8f, WaveTempo.spawnSeconds(150), 0f)
        assertEquals(4f, WaveTempo.overtimeSeconds(150), 0f)
        assertEquals("8.0–12.0s", WaveTempo.waveText(150))
        assertEquals(2f, WaveTempo.spawnSeconds(149) - WaveTempo.spawnSeconds(150), 1e-5f)
        assertEquals(1f, WaveTempo.overtimeSeconds(149) - WaveTempo.overtimeSeconds(150), 1e-5f)
        // every ordinary level step is only about 0.04 s, so the capstone is ~50x a normal step
        assertTrue(WaveTempo.spawnSeconds(148) - WaveTempo.spawnSeconds(149) < 0.05f)
        // past the cap nothing changes
        assertEquals(8f, WaveTempo.spawnSeconds(999), 0f)
        assertEquals(16f, WaveTempo.spawnSeconds(-3), 0f)
    }

    @Test fun durationCurveHitsItsMilestones() {
        val p = ResearchProject.WAVE_TEMPO
        // researching target level N uses durationMs(N - 1)
        assertEquals(300_000L, p.durationMs(0))                      // L1 = 5 minutes
        assertEquals((2 * day).toDouble(), p.durationMs(99).toDouble(), 1_000.0)              // L100 = 2 days
        assertEquals((120 * day).toDouble(), p.durationMs(149).toDouble(), 1_000.0)           // L150 = 120 days
        assertEquals(120 * 86_400_000L, p.durationMs(149))
        for (l in 1 until 150) assertTrue("duration must grow at L$l", p.durationMs(l) > p.durationMs(l - 1))
        println("L50=${p.durationMs(49) / 3_600_000.0}h L125=${p.durationMs(124) / day.toDouble()}d L140=${p.durationMs(139) / day.toDouble()}d")
    }

    @Test fun lastFiftyLevelsGrowExponentiallyFasterThanTheFirstHundred() {
        val p = ResearchProject.WAVE_TEMPO
        val perLevelFirst = log10(p.durationMs(99).toDouble() / p.durationMs(0).toDouble()) / 99
        val perLevelLast = log10(p.durationMs(149).toDouble() / p.durationMs(99).toDouble()) / 50
        assertTrue("last 50 levels must climb faster: $perLevelLast vs $perLevelFirst", perLevelLast > perLevelFirst * 0.6)
        // growth factor per level: first 100 levels x1.0 something small, last 50 about x1.0 more, but the final stretch 60x in 50 levels
        assertEquals(576.0, p.durationMs(99).toDouble() / p.durationMs(0), 0.01 * 576.0)
        assertEquals(60.0, p.durationMs(149).toDouble() / p.durationMs(99), 0.01 * 60.0)
        // total time of the last 50 levels dwarfs the first 100
        val first100 = (0 until 100).sumOf { p.durationMs(it) }
        val last50 = (100 until 150).sumOf { p.durationMs(it) }
        assertTrue(last50 > 5 * first100)
        // and the very last level alone takes far longer than any of the first 100
        assertTrue(p.durationMs(149) > 50 * p.durationMs(98))
    }

    @Test fun researchSpeedLabAppliesLikeAnyOtherLine() {
        val s = SaveData().apply { research[ResearchProject.RESEARCH_SPEED.saveKey] = 50 }   // x2.0
        val bay = ResearchBay(s)
        assertEquals((60 * day).toDouble(), bay.duration(ResearchProject.WAVE_TEMPO, 149).toDouble(), 1_000.0)
        assertEquals(150_000L, bay.duration(ResearchProject.WAVE_TEMPO, 0))
    }

    @Test fun emberCostGrowsSmoothly() {
        val p = ResearchProject.WAVE_TEMPO
        assertEquals(500_000.0, p.emberCost(0), 0.0)
        assertEquals(5e9, p.emberCost(149), 5e9 * 1e-6)
        for (l in 1 until 150) assertTrue(p.emberCost(l) > p.emberCost(l - 1))
    }

    @Test fun lineMetadata() {
        val p = ResearchProject.WAVE_TEMPO
        assertEquals("Wave Tempo", p.label)
        assertEquals(150, p.maxLevel)
        assertEquals(ResearchTab.CORE, p.tab)
        assertFalse(p.isRetired)
        assertTrue(p.description.contains("2 s"))
        val s = SaveData()
        assertTrue(WaveTempo.rowDescription(s).contains("16.0–26.0s"))
        assertTrue(WaveTempo.rowDescription(s).contains("8.0–12.0s"))
        s.research[p.saveKey] = 149
        assertTrue(WaveTempo.rowDescription(s).contains("10.0–15.0s"))
        assertTrue(WaveTempo.rowDescription(s).contains("−2 s"))
        s.research[p.saveKey] = 150
        assertTrue(WaveTempo.rowDescription(s).contains("complete"))
    }

    @Test fun durationsFormatInDays() {
        assertEquals("120d", NumberFormat.duration(120 * day))
        assertEquals("2d", NumberFormat.duration(2 * day))
        assertEquals("1d 5h", NumberFormat.duration(day + 5 * 3_600_000L))
        assertEquals("23h 59m", NumberFormat.duration(day - 60_000L))
        assertEquals("5m 0s", NumberFormat.duration(300_000L))
    }

    // ---------------------------------------------------------------- engine
    private fun engineAt(level: Int): GameEngine {
        val s = SaveData(); if (level > 0) s.research[ResearchProject.WAVE_TEMPO.saveKey] = level
        return GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 7, godMode = true)
    }

    /** Seconds from the start of wave 1 until the engine moves on to wave 2. */
    private fun waveOneSeconds(level: Int): Float {
        val e = engineAt(level)
        // keep one tough mob alive so only the overtime clock can end the wave
        val m = e.spawnMob(MobShape.entries.first(), 0.5f, 0.05f); m.hp = 1e300
        var guard = 0
        while (e.wave == 1 && guard++ < 60 * 60) { m.hp = 1e300; e.step() }
        return e.time
    }

    @Test fun engineReadsTheTempoLevel() {
        assertEquals(16f, engineAt(0).waveSpawnSeconds, 0f)
        assertEquals(10f, engineAt(0).waveOvertime, 0f)
        assertEquals(10f, engineAt(149).waveSpawnSeconds, 1e-5f)
        assertEquals(5f, engineAt(149).waveOvertime, 1e-5f)
        assertEquals(8f, engineAt(150).waveSpawnSeconds, 0f)
        assertEquals(4f, engineAt(150).waveOvertime, 0f)
    }

    @Test fun engineWavesAreShorterWithWaveTempo() {
        val base = waveOneSeconds(0)
        val fast = waveOneSeconds(150)
        println("wave 1 lasted $base s at L0 and $fast s at L150")
        // 0.5 s opening delay, then spawns every spawn/6 s (the last at 5/6 of the window), then the overtime clock
        val n = WaveRules.mobCount(1)
        assertEquals(0.5f + 16f * (n - 1) / n + 10f, base, 0.1f)   // 16 s spawn window + 10 s overtime
        assertEquals(0.5f + 8f * (n - 1) / n + 4f, fast, 0.1f)     // 8 s spawn window + 4 s overtime
        assertTrue(fast < base - 10f)
    }
}
