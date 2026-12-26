package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Locked 12-mob roster (Dec 26, 2026): roster tiers unlock by wave, the same on every stage.
 * Common from wave 1, Advanced from wave 25, Elite from wave 60, Legendary from wave 100.
 * The Boss is never in the regular pool; retired shapes and the Hollow Eye never spawn from it.
 */
class EnemyPoolTest {
    private val common = setOf(RosterTier.COMMON)
    private val withAdvanced = common + RosterTier.ADVANCED
    private val withElite = withAdvanced + RosterTier.ELITE
    private val all = RosterTier.entries.toSet()
    private val retired = listOf(
        MobShape.ROUNDED_RECT, MobShape.PARALLELOGRAM, MobShape.PENTAGON, MobShape.HEXAGON, MobShape.CROSS,
        MobShape.CLOVER, MobShape.HEART, MobShape.YIN_YANG, MobShape.HOLLOW_EYE,
    )

    @Test fun poolBoundaries() {
        assertEquals(25, EnemyPool.ADVANCED_UNLOCK_WAVE)
        assertEquals(60, EnemyPool.ELITE_UNLOCK_WAVE)
        assertEquals(100, EnemyPool.LEGENDARY_UNLOCK_WAVE)
        assertEquals(common, EnemyPool.allowedRosterTiers(1))
        assertEquals(common, EnemyPool.allowedRosterTiers(24))
        assertEquals(withAdvanced, EnemyPool.allowedRosterTiers(25))
        assertEquals(withAdvanced, EnemyPool.allowedRosterTiers(59))
        assertEquals(withElite, EnemyPool.allowedRosterTiers(60))
        assertEquals(withElite, EnemyPool.allowedRosterTiers(99))
        assertEquals(all, EnemyPool.allowedRosterTiers(100))
        assertEquals(all, EnemyPool.allowedRosterTiers(100_000))
    }

    @Test fun onlyRosterMobsSpawnAndBossNeverInPool() {
        for (w in listOf(1, 24, 25, 60, 100, 1000, 100_000)) {
            val shapes = EnemyPool.allowedShapes(w)
            assertFalse(MobShape.SPIRAL in shapes)
            for (r in retired) assertFalse(r.label + " retired at wave " + w, r in shapes)
            assertTrue(shapes.all { it in RosterMob.ROSTER_SHAPES })
        }
        assertEquals(setOf(MobShape.ELLIPSE, MobShape.HEPTAGON, MobShape.OCTAGON), EnemyPool.allowedShapes(1))
        assertEquals(11, EnemyPool.allowedShapes(100).size)
    }

    private fun spawned(wave: Int): Set<RosterMob> {
        val rng = Random(11)
        return (1..20000).map { RosterMob.of(WaveRules.pickShape(wave, rng))!! }.toSet()
    }

    @Test fun spawnsRespectWaveGates() {
        assertEquals(RosterMob.pool(RosterTier.COMMON).toSet(), spawned(1))
        assertEquals(RosterMob.pool(RosterTier.COMMON).toSet(), spawned(24))
        assertEquals((RosterMob.pool(RosterTier.COMMON) + RosterMob.pool(RosterTier.ADVANCED)).toSet(), spawned(25))
        assertEquals((RosterMob.pool(RosterTier.COMMON) + RosterMob.pool(RosterTier.ADVANCED)).toSet(), spawned(59))
        val elite = (RosterMob.pool(RosterTier.COMMON) + RosterMob.pool(RosterTier.ADVANCED) + RosterMob.pool(RosterTier.ELITE)).toSet()
        assertEquals(elite, spawned(60))
        assertEquals(elite, spawned(99))
        val every = RosterMob.entries.filter { it != RosterMob.BOSS }.toSet()
        assertEquals(every, spawned(100))
        assertEquals(every, spawned(1000))
    }

    @Test fun belowWave25OnlyCommonSpawnInTheEngine() {
        for (stage in 1..5) {
            val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, stage = stage, startWave = 10, enhancementLevel = 0, seed = 1, godMode = true)
            repeat(60 * 60) { e.step() }
            assertTrue(e.wave < 25)
            val regular = e.mobs.filter { !it.isBoss }
            assertTrue(regular.isNotEmpty())
            assertTrue(regular.all { it.roster?.rosterTier == RosterTier.COMMON })
        }
    }

    @Test fun engineUsesTheWavePoolWhateverTheForgeLevel() {
        for (enh in listOf(0, 1000, 6000)) {
            val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 70, enhancementLevel = enh, seed = 1, godMode = true)
            val seen = HashSet<RosterTier>()
            repeat(60 * 60) { e.step(); e.mobs.filter { !it.isBoss && !it.isChild }.forEach { m -> m.roster?.let { seen += it.rosterTier } } }
            assertTrue("enh " + enh + " saw " + seen, RosterTier.ELITE in seen)
            assertTrue("enh " + enh + " saw " + seen, RosterTier.LEGENDARY !in seen)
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
        assertEquals(Movement.STRAIGHT, late.movement)
        assertTrue(WaveRules.hpScale(1000) > WaveRules.hpScale(500) * 1.15)
        assertTrue(WaveRules.hpScale(20_000) > WaveRules.hpScale(1000) * 2.5)
        val maxWave = StageDefinitions.ALL.maxOf { it.fullRewardWave }
        assertTrue((WaveRules.hpScale(maxWave) * StageDefinitions.get(StageDefinitions.STAGE_COUNT).hpMult * 60).isFinite())
        assertTrue((WaveRules.damageScale(maxWave) * StageDefinitions.get(StageDefinitions.STAGE_COUNT).damageMult * 25).isFinite())
    }
}
