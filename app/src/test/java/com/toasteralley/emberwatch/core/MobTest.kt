package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MobTest {
    @Test fun exactlyTwentyAllowedShapes() {
        assertEquals(20, MobShape.entries.size)
        // The 20 mob slots use 20 distinct shapes from the approved sheet, none of them circle, square, diamond or triangle.
        assertEquals(20, MobShape.entries.map { it.sheetNo }.toSet().size)
        for (s in MobShape.entries) {
            assertFalse(s.name, s.sheetNo in MobShape.FORBIDDEN_SHEET_NUMBERS)
            for (f in listOf("CIRCLE", "SQUARE", "TRIANGLE", "DIAMOND")) assertFalse(s.name, s.name.contains(f))
            for (f in listOf("circle", "triangle", "diamond")) assertFalse(s.label, s.label.lowercase().contains(f))
        }
        assertEquals(setOf(1, 4, 8, 9, 10, 11), MobShape.FORBIDDEN_SHEET_NUMBERS)
        assertEquals(0xFFC8CDD4.toInt(), Palette.MOB_GRAY)
    }

    @Test fun rankedSheetNumbersGoFromSimpleToIntricate() {
        // common (3), mid (5), dangerous (5), boss-level (5), elite (1), boss (1)
        assertEquals(
            listOf(2, 37, 19,  12, 14, 20, 39, 36,  15, 26, 25, 23, 32,  17, 41, 28, 42, 44,  40,  31),
            MobShape.RANKED.map { it.sheetNo },
        )
        assertEquals(listOf(3, 5, 5, 5, 1), MobTier.entries.map { MobShape.ofTier(it).size })
        assertEquals(MobShape.SPIRAL, MobShape.RANKED.last())
        assertEquals("Eight-point star", MobShape.SPIRAL.label)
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
        repeat(200) { assertEquals(MobTier.COMMON, WaveRules.pickShape(1, rng).tier) }
        val late = (1..3000).map { WaveRules.pickShape(150, rng).tier }.toSet()
        assertTrue(late.containsAll(MobTier.entries))
    }

    @Test fun spiralBossEveryTenWaves() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, 1.0, startWave = 10, seed = 3, godMode = true)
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
        assertTrue(boss.radius > maxNormal)
        assertTrue(boss.speed < MobShape.SPAWNABLE.minOf { MobProfiles.of(it).speed })
        assertTrue(boss.hp > MobShape.SPAWNABLE.maxOf { MobProfiles.of(it).hp })
    }

    @Test fun bossRewardFeedsBountyEconomy() {
        val e = GameEngine(SaveData(), UltimateLoadout.NONE, emberMultiplier = 2.0, startWave = 30, seed = 9)
        val boss = e.spawnBoss()
        val before = e.runEmber
        e.hit(boss, Double.MAX_VALUE)
        val wave = 30
        assertEquals(WaveRules.bossReward(wave) * 2.0 + (1 + wave / 20) * 2.0, e.runEmber - before, 1e-9)
        assertEquals(e.runEmber, e.takeUnbankedEmber(), 1e-9)  // banked into SaveData.bounty by GameActivity
    }
}
