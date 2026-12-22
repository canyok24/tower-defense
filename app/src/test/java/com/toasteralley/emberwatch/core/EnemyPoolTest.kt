package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Mob tiers unlock by wave (same on every stage): dangerous from wave 500, boss-level from 750, the endgame elite
 * from 900, so all 11 special mobs have appeared by wave 1,000. Emberforge level no longer gates mobs.
 */
class EnemyPoolTest {
    private val commonMid = setOf(MobTier.COMMON, MobTier.MID)
    private val withDangerous = commonMid + MobTier.DANGEROUS
    private val withBossLevel = withDangerous + MobTier.BOSS_LEVEL
    private val all = MobTier.entries.toSet()

    @Test fun poolBoundaries() {
        assertEquals(500, EnemyPool.DANGEROUS_UNLOCK_WAVE)
        assertEquals(750, EnemyPool.BOSS_LEVEL_UNLOCK_WAVE)
        assertEquals(900, EnemyPool.ENDGAME_UNLOCK_WAVE)
        assertEquals(commonMid, EnemyPool.allowedTiers(1))
        assertEquals(commonMid, EnemyPool.allowedTiers(499))
        assertEquals(withDangerous, EnemyPool.allowedTiers(500))
        assertEquals(withDangerous, EnemyPool.allowedTiers(749))
        assertEquals(withBossLevel, EnemyPool.allowedTiers(750))
        assertEquals(withBossLevel, EnemyPool.allowedTiers(899))
        assertEquals(all, EnemyPool.allowedTiers(900))
        assertEquals(all, EnemyPool.allowedTiers(1_000))
        assertEquals(all, EnemyPool.allowedTiers(100_000))
    }

    @Test fun spiralNeverInPool() {
        for (w in listOf(1, 499, 500, 750, 900, 1000, 100_000)) assertFalse(MobShape.SPIRAL in EnemyPool.allowedShapes(w))
        assertTrue(MobShape.YIN_YANG in EnemyPool.allowedShapes(900))
        assertFalse(MobShape.YIN_YANG in EnemyPool.allowedShapes(899))
        // All 11 special shapes are allowed from wave 900 on.
        val special = MobShape.SPAWNABLE.filter { it.tier in setOf(MobTier.DANGEROUS, MobTier.BOSS_LEVEL, MobTier.ENDGAME) }
        assertEquals(11, special.size)
        assertTrue(EnemyPool.allowedShapes(900).containsAll(special))
    }

    private fun spawnedTiers(wave: Int): Set<MobTier> {
        val rng = Random(11)
        return (1..20000).map { WaveRules.pickShape(wave, rng).tier }.toSet()
    }

    @Test fun spawnsRespectWaveGatesAndWaveMix() {
        assertEquals(setOf(MobTier.COMMON), spawnedTiers(1))     // wave still gates the mix
        assertEquals(commonMid, spawnedTiers(150))
        assertEquals(commonMid, spawnedTiers(499))
        assertEquals(withDangerous, spawnedTiers(500))
        assertEquals(withDangerous, spawnedTiers(749))
        assertEquals(withBossLevel, spawnedTiers(750))
        assertEquals(withBossLevel, spawnedTiers(899))
        assertEquals(all, spawnedTiers(900))
        assertEquals(all, spawnedTiers(1000))
    }

    /** Below wave 500 the mix is exactly the old Emberforge-capped mix (common + mid only). */
    @Test fun belowWave500OnlyCommonAndMidSpawnInTheEngine() {
        for (stage in 1..5) for (start in listOf(200, 450)) {
            val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, stage = stage, startWave = start, enhancementLevel = 0, seed = 1, godMode = true)
            repeat(60 * 60) { e.step() }
            assertTrue(e.wave < 500)
            assertTrue(e.mobs.isNotEmpty())
            assertTrue(e.mobs.filter { !it.isBoss }.all { it.look.shape.tier in commonMid })
        }
    }

    @Test fun engineUsesTheWavePoolWhateverTheEmberforgeLevel() {
        for (enh in listOf(0, 1000, 6000)) {
            val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 600, enhancementLevel = enh, seed = 1, godMode = true)
            val seen = HashSet<MobTier>()
            repeat(60 * 60) { e.step(); e.mobs.filter { !it.isBoss }.forEach { seen += it.look.shape.tier } }
            assertTrue("enh " + enh + " saw " + seen, MobTier.DANGEROUS in seen)
            assertTrue("enh " + enh + " saw " + seen, seen.all { it in withDangerous })
        }
    }

    @Test fun lateMidTierMobsGainBehaviours() {
        val base = MobProfiles.of(MobShape.ELLIPSE)
        assertEquals(base, WaveRules.veteran(base, 10))
        val late = WaveRules.veteran(base, 600)
        assertTrue(late.shield >= 1.0)
        assertTrue(late.regen > 0)
        assertEquals(DamageType.PIERCING, late.damageType)
        assertTrue(late.splits)
        assertEquals(Movement.STRAIGHT, late.movement)   // no lateral weaving at any wave
        // HP keeps scaling (w^1.6087 x 1.0015147^w) and stays finite for every stage's final milestone and beyond
        assertTrue(WaveRules.hpScale(1000) > WaveRules.hpScale(500) * 1.15)
        assertTrue(WaveRules.hpScale(20_000) > WaveRules.hpScale(1000) * 2.5)
        val maxWave = StageDefinitions.ALL.maxOf { it.fullRewardWave }
        assertTrue((WaveRules.hpScale(maxWave) * StageDefinitions.get(StageDefinitions.STAGE_COUNT).hpMult * 60).isFinite())
        assertTrue((WaveRules.damageScale(maxWave) * StageDefinitions.get(StageDefinitions.STAGE_COUNT).damageMult * 25).isFinite())
    }
}
