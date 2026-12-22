package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mobs per wave climb from 6 on wave 1 to 100 on wave 500, and live mobs never pass 100. */
class MobCountCurveTest {
    @Test fun waveOneIsLight() = assertEquals(6, WaveRules.mobCount(1))

    @Test fun keyWavesFollowTheCurve() {
        assertEquals(11, WaveRules.mobCount(10))
        assertEquals(16, WaveRules.mobCount(25))
        assertEquals(22, WaveRules.mobCount(50))
        assertEquals(34, WaveRules.mobCount(100))
        assertEquals(53, WaveRules.mobCount(200))
        assertEquals(78, WaveRules.mobCount(350))
    }

    @Test fun waveFiveHundredAndBeyondIsTheCeiling() {
        assertEquals(100, WaveRules.mobCount(500))
        assertEquals(100, WaveRules.mobCount(501))
        assertEquals(100, WaveRules.mobCount(1000))
        assertEquals(100, WaveRules.mobCount(1_000_000))
        assertEquals(WaveRules.MOB_COUNT_MAX, WaveRules.mobCount(500))
    }

    @Test fun neverDecreasesAndStaysInRange() {
        var prev = 0
        for (w in 1..1200) {
            val n = WaveRules.mobCount(w)
            assertTrue("wave $w: $n < $prev", n >= prev)
            assertTrue(n in 6..WaveRules.MOB_COUNT_MAX)
            prev = n
        }
        assertTrue(WaveRules.mobCount(2) > WaveRules.mobCount(1))
    }

    @Test fun waveZeroOrNegativeIsClampedToWaveOne() {
        assertEquals(6, WaveRules.mobCount(0))
        assertEquals(6, WaveRules.mobCount(-5))
    }

    @Test fun liveMobsNeverExceedTheCeiling() {
        // Weak tower, so mobs pile up and the cap is actually reached.
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 600, seed = 5, godMode = true)
        var peak = 0
        repeat(60 * 120) { e.step(); peak = maxOf(peak, e.mobs.size); assertTrue("live mobs ${e.mobs.size}", e.mobs.size <= e.liveMobCap) }
        assertTrue("the cap should be reached on a pile-up (peak $peak)", peak >= 90)
        assertEquals(500, GameEngine.MAX_MOBS)
        assertEquals(301, e.liveMobCap)
    }

    @Test fun waveOneSpawnsOnlySix() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        assertEquals(6, WaveRules.mobCount(e.wave))
    }
}
