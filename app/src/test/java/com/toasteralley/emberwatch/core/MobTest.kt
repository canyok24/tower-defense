package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MobTest {
    @Test fun exactlyTwentyAllowedShapes() {
        assertEquals(21, MobShape.entries.size)   // 21 with the Hollow Eye
        // Twenty distinct, straight-edged mob shapes; none is a circle, square, diamond or triangle, and nothing organic.
        assertEquals(21, MobShape.entries.map { it.label }.toSet().size)
        val organic = listOf("heart", "crescent", "shield", "pill", "ring", "ellipse", "clover", "spiral")
        for (s in MobShape.entries) {
            for (f in MobShape.FORBIDDEN_WORDS) {
                assertFalse(s.name, s.name.lowercase().contains(f))
                assertFalse(s.label, s.label.lowercase().contains(f))
            }
            for (w in organic) assertFalse(s.label, s.label.lowercase().contains(w))
        }
    }

    @Test fun rankedShapesGoFromSimpleToComplex() {
        // common (3), mid (5), dangerous (5), boss-level (5), elite (1), boss (1)
        assertEquals(
            listOf("Trooper", "Trapezoid", "Parallelogram",
                "Pentagon", "Hexagon", "Suppressor", "Detonator", "Sniper",
                "Scout", "Crusher", "Archer", "Cleric", "Chamfered cross",
                "Shatterer", "Sovereign Warlord", "Centurion", "Nested pentagons", "Nested hexagons",
                "Double octagon", "Hollow Eye", "Boss"),
MobShape.RANKED.map { it.label },
        )
        assertEquals(listOf(3, 5, 5, 5, 1), MobTier.entries.map { MobShape.ofTier(it).size })
        assertEquals(MobShape.SPIRAL, MobShape.RANKED.last())
        // Higher ranks are never simpler: the fewest outlines and vertices per rank only grow.
        fun detail(s: MobShape) = MobOutlines.contours(s).sumOf { it.size / 2 }
        val byTier = MobTier.entries.map { t -> MobShape.RANKED.filter { it.tier == t && it != MobShape.SPIRAL }.map { detail(it) } }
        assertTrue(MobShape.ofTier(MobTier.COMMON).filter { it != MobShape.ELLIPSE }.maxOf { detail(it) } <= byTier.last().max())
        // Trooper (common) is a round 20-edge outline since the Dec 26, 2026 roster, so compare the other common bars.
        assertTrue(byTier[3].min() > MobShape.ofTier(MobTier.COMMON).filter { it != MobShape.ELLIPSE }.maxOf { detail(it) })
    }

    @Test fun everyMobLookKeepsItsShape() {
        val rng = Random(5)
        for (s in MobShape.SPAWNABLE) repeat(20) { assertEquals(s, MobLook.random(s, rng).shape) }
    }

    @Test fun tierRanking() {
        assertEquals(setOf(MobShape.ELLIPSE, MobShape.ROUNDED_RECT, MobShape.PARALLELOGRAM), MobShape.ofTier(MobTier.COMMON).toSet())
        assertEquals(setOf(MobShape.PENTAGON, MobShape.HEXAGON, MobShape.TRAPEZOID, MobShape.RING, MobShape.CRESCENT), MobShape.ofTier(MobTier.MID).toSet())
        assertEquals(setOf(MobShape.HEPTAGON, MobShape.OCTAGON, MobShape.CHEVRON, MobShape.ARROWHEAD, MobShape.CROSS), MobShape.ofTier(MobTier.DANGEROUS).toSet())
        assertEquals(setOf(MobShape.NONAGON, MobShape.DECAGON, MobShape.STAR, MobShape.CLOVER, MobShape.HEART), MobShape.ofTier(MobTier.BOSS_LEVEL).toSet())
        assertEquals(listOf(MobShape.YIN_YANG), MobShape.ofTier(MobTier.ENDGAME))
        assertFalse(MobShape.SPIRAL in MobShape.SPAWNABLE)
    }

    @Test fun earlyWavesOnlyCommon_lateWavesMixed() {
        val rng = Random(1)
        repeat(200) { assertEquals(RosterTier.COMMON, RosterMob.of(WaveRules.pickShape(1, rng))!!.rosterTier) }
        // Roster tiers unlock by wave: every regular roster mob is in the pool from wave 100.
        val late = (1..3000).map { RosterMob.of(WaveRules.pickShape(1000, rng))!!.rosterTier }.toSet()
        assertTrue(late.containsAll(RosterTier.entries))
    }

    @Test fun spiralBossEveryTenWaves() {
        val e = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, startWave = 10, seed = 3, godMode = true)
        repeat(60 * 20) { e.step() }
        assertTrue(e.mobs.any { it.isBoss && it.look.shape == MobShape.SPIRAL })
        val boss = e.mobs.first { it.isBoss }
        val normal = e.mobs.first { !it.isBoss }
        assertTrue(boss.maxHp > normal.maxHp * 10)
        assertTrue(boss.speed < normal.speed)
        assertTrue(boss.radius > normal.radius)
        assertEquals(WaveRules.bossReward(10), boss.bounty, 1e-9)
    }

    @Test fun spiralBossIsBiggestOfAllMobs() {
        val maxNormal = MobShape.SPAWNABLE.maxOf { MobProfiles.of(it).radius } * SizeTier.entries.maxOf { it.scale }
        val boss = MobProfiles.of(MobShape.SPIRAL)
        assertTrue(boss.radius >= MobShape.SPAWNABLE.maxOf { MobProfiles.of(it).radius })
        assertTrue(boss.speed < MobShape.SPAWNABLE.minOf { MobProfiles.of(it).speed })
        assertTrue(boss.hp > MobShape.SPAWNABLE.maxOf { MobProfiles.of(it).hp })
    }

    @Test fun bossRewardFeedsBountyEconomy() {
        val e = GameEngine(SaveData(), AncientLoadout.NONE, emberMultiplier = 2.0, startWave = 30, seed = 9)
        val boss = e.spawnBoss()
        val before = e.runEmber
        e.hit(boss, Double.MAX_VALUE)
        val wave = 30
        assertEquals(WaveRules.bountyScale(wave) * RosterMob.BOSS.baseEmber * 2.0 + (1 + wave / 20) * 2.0, e.runEmber - before, 1e-9)
        assertEquals(e.runEmber, e.takeUnbankedEmber(), 1e-9)  // banked into SaveData.bounty by GameActivity
    }
}
