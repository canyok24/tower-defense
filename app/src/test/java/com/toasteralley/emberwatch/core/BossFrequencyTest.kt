package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BossFrequencyTest {
    @Test fun intervalPerLevel() {
        assertEquals(5, ResearchProject.BOSS_FREQUENCY.maxLevel)
        assertEquals(ResearchTab.CORE, ResearchProject.BOSS_FREQUENCY.tab)
        assertEquals(10, ResearchProject.BOSS_FREQUENCY.gateWave)
        for (l in 0..5) assertEquals(10 - l, BossFrequency.interval(l))
        assertEquals(5, BossFrequency.interval(99))
        assertEquals(10, BossFrequency.interval(-3))
        assertEquals(10, BossFrequency.interval(SaveData()))
    }

    @Test fun isBossWaveForShortenedIntervals() {
        for (interval in listOf(9, 8, 7, 6, 5)) {
            assertTrue(WaveRules.isBossWave(interval, interval))
            assertTrue(WaveRules.isBossWave(interval * 2, interval))
            assertTrue(WaveRules.isBossWave(interval * 3, interval))
            assertFalse(WaveRules.isBossWave(interval - 1, interval))
            assertFalse(WaveRules.isBossWave(0, interval))
            assertFalse(WaveRules.isBossWave(-interval, interval))
        }
        // 10 is no longer a boss wave once the interval is 9 (or 8, 7, 6).
        assertFalse(WaveRules.isBossWave(10, 9))
        assertTrue(WaveRules.isBossWave(10, 5))
    }

    @Test fun levelZeroUnchanged() {
        assertTrue(WaveRules.isBossWave(10))
        assertTrue(WaveRules.isBossWave(20))
        assertTrue(WaveRules.isBossWave(10, WaveRules.BOSS_EVERY))
        assertFalse(WaveRules.isBossWave(15))
        assertFalse(WaveRules.isBossWave(5))
        assertFalse(WaveRules.isBossWave(0))
        assertFalse(WaveRules.isBossWave(9))
        assertEquals(10, WaveRules.BOSS_EVERY)
        assertEquals(WaveRules.BOSS_EVERY, BossFrequency.interval(0))
        // Existing saves have no BOSS_FREQUENCY key, so the engine still treats wave 10 as a boss wave.
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 10, seed = 3, godMode = true)
        repeat(60 * 20) { e.step() }
        assertTrue(e.mobs.any { it.isBoss })
        val none = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 5, seed = 3, godMode = true)
        repeat(60 * 20) { none.step() }
        assertFalse(none.mobs.any { it.isBoss })
    }

    @Test fun researchedLevelSpawnsAtTheNewInterval() {
        val s = SaveData().apply { research[ResearchProject.BOSS_FREQUENCY.saveKey] = 5; bestWave = 100 }
        assertEquals(5, WaveRules.bossInterval(s))
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, startWave = 5, seed = 3, godMode = true)
        repeat(60 * 20) { e.step() }
        assertTrue(e.mobs.any { it.isBoss && it.look.shape == MobShape.SPIRAL })
        // Reward formula is unchanged (still based on wave / 10, not the interval).
        val boss = e.mobs.first { it.isBoss }
        assertEquals(WaveRules.bossReward(5), boss.bounty, 1e-9)
    }

    @Test fun emberCostsAndDurations() {
        val expected = listOf(500_000.0, 1_500_000.0, 4_000_000.0, 10_000_000.0, 25_000_000.0)
        val p = ResearchProject.BOSS_FREQUENCY
        for (l in 0 until 5) {
            assertEquals(expected[l], p.emberCost(l), 0.0)
            assertEquals((l + 1L) * GameSpeeds.DAY_MS, p.durationMs(l))
            if (l > 0) assertTrue(p.emberCost(l) > p.emberCost(l - 1))
        }
        val s = SaveData().apply { research[ResearchProject.RESEARCH_DISCOUNT.saveKey] = 99 }
        val bay = ResearchBay(s)
        assertEquals(kotlin.math.floor(expected[0] * 0.703), bay.cost(p, 0), 0.0)
        val sped = SaveData().apply { research[ResearchProject.RESEARCH_SPEED.saveKey] = 99 }
        val bayS = ResearchBay(sped)
        assertEquals((GameSpeeds.DAY_MS / 2.98).toLong(), bayS.duration(p, 0))
    }
}
