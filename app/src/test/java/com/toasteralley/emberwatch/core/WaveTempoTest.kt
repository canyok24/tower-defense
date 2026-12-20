package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.log10

/** Wave Tempo: 150-level research that shortens continuous waves from 10.00 s down to 4.00 s at 1x. */
class WaveTempoTest {
    private val day = 86_400_000L

    @Test fun levelZeroIsTenSecondsContinuous() {
        assertEquals(10f, WaveTempo.waveSeconds(0), 0f)
        assertEquals(10f, WaveTempo.spawnSeconds(0), 0f)
        assertEquals(0f, WaveTempo.overtimeSeconds(0), 0f)
        assertEquals(10f, WaveTempo.maxWaveSeconds(0), 0f)
        assertEquals(GameEngine.WAVE_SPAWN_SECONDS, WaveTempo.waveSeconds(0), 0f)
        assertEquals(GameEngine.WAVE_OVERTIME, WaveTempo.overtimeSeconds(0), 0f)
        assertEquals("10.00s", WaveTempo.waveText(0))
    }

    @Test fun levelsDecreaseMonotonicallyToFourSeconds() {
        assertEquals(9f, WaveTempo.waveSeconds(25), 1e-5f)
        assertEquals(8f, WaveTempo.waveSeconds(50), 1e-5f)
        assertEquals(7f, WaveTempo.waveSeconds(75), 1e-5f)
        assertEquals(6f, WaveTempo.waveSeconds(100), 1e-5f)
        assertEquals(5f, WaveTempo.waveSeconds(125), 1e-5f)
        assertEquals(4f, WaveTempo.waveSeconds(150), 0f)
        assertEquals("4.00s", WaveTempo.waveText(150))
        for (l in 1..WaveTempo.MAX_LEVEL) {
            assertTrue("wave must shorten at L$l", WaveTempo.waveSeconds(l) < WaveTempo.waveSeconds(l - 1))
            assertEquals(0f, WaveTempo.overtimeSeconds(l), 0f)
        }
        // clamped outside 0..150
        assertEquals(4f, WaveTempo.waveSeconds(999), 0f)
        assertEquals(10f, WaveTempo.waveSeconds(-3), 0f)
    }

    @Test fun durationCurveHitsItsMilestones() {
        val p = ResearchProject.WAVE_TEMPO
        // researching target level N uses durationMs(N - 1)
        assertEquals(300_000L, p.durationMs(0))                                      // L1 = 5 minutes
        assertEquals((2 * day).toDouble(), p.durationMs(99).toDouble(), 1_000.0)     // L100 = 2 days
        assertEquals((120 * day).toDouble(), p.durationMs(149).toDouble(), 1_000.0)  // L150 = 120 days
        assertEquals(120 * 86_400_000L, p.durationMs(149))
        for (l in 1 until 150) assertTrue("duration must grow at L$l", p.durationMs(l) > p.durationMs(l - 1))
    }

    @Test fun lastFiftyLevelsGrowExponentiallyFasterThanTheFirstHundred() {
        val p = ResearchProject.WAVE_TEMPO
        val perLevelFirst = log10(p.durationMs(99).toDouble() / p.durationMs(0).toDouble()) / 99
        val perLevelLast = log10(p.durationMs(149).toDouble() / p.durationMs(99).toDouble()) / 50
        assertTrue("last 50 levels must climb faster: $perLevelLast vs $perLevelFirst", perLevelLast > perLevelFirst * 0.6)
        assertEquals(576.0, p.durationMs(99).toDouble() / p.durationMs(0), 0.01 * 576.0)
        assertEquals(60.0, p.durationMs(149).toDouble() / p.durationMs(99), 0.01 * 60.0)
        val first100 = (0 until 100).sumOf { p.durationMs(it) }
        val last50 = (100 until 150).sumOf { p.durationMs(it) }
        assertTrue(last50 > 5 * first100)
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

    @Test fun lineMetadataDescribesContinuousFlowWithoutOvertime() {
        val p = ResearchProject.WAVE_TEMPO
        assertEquals("Wave Tempo", p.label)
        assertEquals(150, p.maxLevel)
        assertEquals(ResearchTab.CORE, p.tab)
        assertFalse(p.isRetired)
        assertTrue(p.description.contains("10.00 s"))
        assertTrue(p.description.contains("4.00 s"))
        assertFalse(p.description.contains("overtime", ignoreCase = true))
        val s = SaveData()
        val row0 = WaveTempo.rowDescription(s)
        assertTrue(row0.contains("10.00s"))
        assertTrue(row0.contains("4.00s"))
        assertFalse(row0.contains("overtime", ignoreCase = true))
        val tile0 = WaveTempo.tileStatus(s, "Next: 5m 0s")
        assertTrue(tile0.contains("10.00s → 9.96s"))
        assertTrue(tile0.contains("no wait"))
        s.research[p.saveKey] = 150
        val rowMax = WaveTempo.rowDescription(s)
        assertTrue(rowMax.contains("4.00s"))
        assertTrue(rowMax.contains("complete"))
    }

    @Test fun durationsFormatInDays() {
        assertEquals("120d", NumberFormat.duration(120 * day))
        assertEquals("2d", NumberFormat.duration(2 * day))
        assertEquals("1d 5h", NumberFormat.duration(day + 5 * 3_600_000L))
        assertEquals("23h 59m", NumberFormat.duration(day - 60_000L))
        assertEquals("5m 0s", NumberFormat.duration(300_000L))
    }

    // ---------------------------------------------------------------- engine
    private fun engineAt(level: Int, startWave: Int = 1): GameEngine {
        val s = SaveData(); if (level > 0) s.research[ResearchProject.WAVE_TEMPO.saveKey] = level
        return GameEngine(s, UltimateLoadout.NONE, 1.0, startWave = startWave, seed = 7, godMode = true)
    }

    @Test fun engineReadsTheTempoLevel() {
        assertEquals(10f, engineAt(0).waveDurationSeconds, 0f)
        assertEquals(0f, engineAt(0).waveOvertime, 0f)
        assertEquals(7f, engineAt(75).waveDurationSeconds, 1e-5f)
        assertEquals(0f, engineAt(75).waveOvertime, 0f)
        assertEquals(4f, engineAt(150).waveDurationSeconds, 0f)
        assertEquals(0f, engineAt(150).waveOvertime, 0f)
    }

    @Test fun wavesAdvanceStrictlyOnTimerWithMobsAliveAndNoWait() {
        // L0: 10 s per wave even with an unkillable mob alive on the field
        val e0 = engineAt(0)
        val tank0 = e0.spawnMob(MobShape.entries.first(), 0.5f, 0.05f); tank0.hp = 1e300
        repeat(599) { tank0.hp = 1e300; e0.step() }
        assertEquals(1, e0.wave)
        tank0.hp = 1e300; e0.step()   // t = 10.0 s
        assertEquals(2, e0.wave)
        assertTrue(tank0.alive)
        repeat(600) { tank0.hp = 1e300; e0.step() }   // t = 20.0 s
        assertEquals(3, e0.wave)

        // L150: 4 s per wave even with an unkillable mob alive on the field
        val e150 = engineAt(150)
        val tank150 = e150.spawnMob(MobShape.entries.first(), 0.5f, 0.05f); tank150.hp = 1e300
        repeat(239) { tank150.hp = 1e300; e150.step() }
        assertEquals(1, e150.wave)
        tank150.hp = 1e300; e150.step()   // t = 4.0 s
        assertEquals(2, e150.wave)
        repeat(240) { tank150.hp = 1e300; e150.step() }   // t = 8.0 s
        assertEquals(3, e150.wave)
    }

    @Test fun clearingTheFieldDoesNotEndWaveEarly() {
        val e = engineAt(0)
        // Clear all mobs every step; wave 1 must still last the full 10 s
        repeat(599) { e.step(); e.mobs.clear() }
        assertEquals(1, e.wave)
        e.step()
        assertEquals(2, e.wave)
    }

    @Test fun spawnPauseHappensOnlyAtTenSecondMarksNotAtShortWaveBoundaries() {
        // Use wave 500 (100 mobs/wave) at L150 (4 s/wave -> spawn every 0.04 s) so any pause is unmistakable.
        val e = engineAt(150, startWave = 500)
        var spawnsDuring4sBoundary = 0
        var spawnsDuring8sBoundary = 0
        var spawnsDuring10sPause = 0
        var spawnsAfter10sPause = 0
        var pausedAt4s = false
        var pausedAt8s = false
        var pausedStepsAround10s = 0
        var pausedAt20s = false

        for (stepIdx in 1..1260) {   // 21.0 seconds at 60 Hz
            // Keep mobs below MAX_MOBS so capacity never blocks spawning
            if (e.mobs.size > 40) e.mobs.subList(0, 20).clear()
            val before = e.mobs.size
            e.step()
            val spawned = (e.mobs.size - before).coerceAtLeast(0)
            when (stepIdx) {
                in 240..269 -> {   // 4.00 s .. 4.48 s (wave 500 -> 501 boundary, NOT a 10 s mark)
                    if (e.isSpawnPaused) pausedAt4s = true
                    spawnsDuring4sBoundary += spawned
                }
                in 480..509 -> {   // 8.00 s .. 8.48 s (wave 501 -> 502 boundary, NOT a 10 s mark)
                    if (e.isSpawnPaused) pausedAt8s = true
                    spawnsDuring8sBoundary += spawned
                }
                in 600..629 -> {   // 10.00 s .. 10.48 s (10-second mark: 0.5 s spawn pause)
                    if (e.isSpawnPaused || stepIdx == 629) pausedStepsAround10s++
                    spawnsDuring10sPause += spawned
                }
                in 630..659 -> {   // 10.50 s .. 10.98 s (resumed after 0.5 s pause)
                    assertFalse("pause must end by 10.5 s (step $stepIdx)", e.isSpawnPaused)
                    spawnsAfter10sPause += spawned
                }
                1200 -> {          // 20.00 s (second 10-second mark)
                    pausedAt20s = e.isSpawnPaused
                }
            }
        }

        assertFalse("4 s wave boundary must not pause spawning", pausedAt4s)
        assertFalse("8 s wave boundary must not pause spawning", pausedAt8s)
        assertTrue("mobs must keep spawning right across the 4 s boundary", spawnsDuring4sBoundary > 5)
        assertTrue("mobs must keep spawning right across the 8 s boundary", spawnsDuring8sBoundary > 5)
        assertEquals("zero mobs may spawn during the 0.5 s pause at t = 10 s", 0, spawnsDuring10sPause)
        assertEquals(30, pausedStepsAround10s)
        assertTrue("spawning must resume immediately after t = 10.5 s", spawnsAfter10sPause > 5)
        assertTrue("20 s mark must trigger the 0.5 s pause again", pausedAt20s)
        assertEquals("21 s at 4 s/wave = 5 completed waves", 505, e.wave)
    }

    @Test fun livingMobsKeepMovingAtFullSpeedDuringTenSecondSpawnPause() {
        val e = engineAt(150)
        // Advance to t = 9.5 s, clear other mobs, place one durable non-dashing mob near top of field
        repeat(570) { e.step() }
        e.mobs.clear()
        val shape = MobShape.entries.first { val p = MobProfiles.of(it); p.movement != Movement.DASH_PAUSE && !p.ranged }
        val m = e.spawnMob(shape, 0.5f, 0.05f)
        m.hp = 1e300

        fun measureDistanceOver(steps: Int): Float {
            var total = 0f
            repeat(steps) {
                m.hp = 1e300
                val x0 = m.x; val y0 = m.y
                e.step()
                assertEquals("no movement slowdown allowed", 1f, e.slowFactor(m), 0f)
                total += hypot(m.x - x0, m.y - y0)
            }
            return total
        }

        // 9.5 s .. 10.0 s (unpaused)
        val distBeforePause = measureDistanceOver(29)
        // Step 600 triggers the 10-second spawn pause; 10.0 s .. 10.5 s (paused spawning)
        val distDuringPause = measureDistanceOver(29)
        assertTrue(distBeforePause > 0.01f)
        assertEquals("living mobs must move at identical speed during the 0.5 s spawn pause", distBeforePause, distDuringPause, 1e-4f)
    }

    @Test fun gameSpeedScalesContinuousWavesAndPause() {
        val s = SaveData().apply {
            research[ResearchProject.GAME_SPEED.saveKey] = GameSpeeds.MAX_LEVEL   // 15x unlocked
            speedIndex = GameSpeeds.SPEEDS.lastIndex                              // 15x active
        }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 7, godMode = true)
        assertEquals(15f, e.speed, 0f)
        // At 15x, 10 s of game time takes 10 / 15 = 0.667 s of real time; advance in small frames
        repeat(70) { e.advance(0.01f) }   // 0.70 s real time = 10.5 s game time
        assertEquals(2, e.wave)
        assertTrue(e.time >= 10.4f)
    }
}
