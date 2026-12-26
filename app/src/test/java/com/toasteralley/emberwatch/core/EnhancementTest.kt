package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EnhancementTest {
    @Test fun linearRampToTwoAtLevel10() {
        assertEquals(1.0, Enhancement.multiplier(0), 1e-9)
        for (l in 1..10) assertEquals(1.0 + 0.1 * l, Enhancement.multiplier(l), 1e-9)
        assertEquals(2.0, Enhancement.multiplier(10), 1e-9)
    }

    @Test fun reachesHundredAtLevel1000() {
        assertEquals(100.0, Enhancement.multiplier(1000), 1e-6)
    }

    @Test fun monotonicWithMilestoneJumps() {
        for (l in 0 until 1000) assertTrue("L$l", Enhancement.multiplier(l + 1) > Enhancement.multiplier(l))
        // Milestone levels jump by more than the surrounding steps.
        val step = Enhancement.multiplier(50) / Enhancement.multiplier(49)
        val normal = Enhancement.multiplier(49) / Enhancement.multiplier(48)
        assertTrue(step > normal + 0.04)
    }

    @Test fun capAndCost() {
        assertEquals(1000, Enhancement.ENHANCEMENT_CAP)
        // Dec 26, 2026 rebalance: entry level costs 5B Ember.
        assertEquals(5_000_000_000.0, Enhancement.cost(0), 0.0)
        assertEquals(5_000_000_000.0 * Math.pow(5.75, 9.0), Enhancement.cost(9), 1.0)
        for (l in 0 until 6000) {
            val c = Enhancement.cost(l)
            assertTrue("L$l finite", c.isFinite())
            assertTrue("L$l positive", c > 0.0)
            assertTrue("L$l increasing", Enhancement.cost(l + 1) > c)
        }
        // Late band grows 1.6% per level.
        assertEquals(Math.pow(1.016, 100.0), Enhancement.cost(600) / Enhancement.cost(500), 1e-9)
        assertTrue(Enhancement.cost(999) in 1e29..1e30)
        assertTrue(Enhancement.multiplier(Enhancement.ENHANCEMENT_CAP) in 99.99..100.01)
    }

    @Test fun multiplierCurveIsUnchangedByTheCostRebalance() {
        assertEquals(1.0, Enhancement.multiplier(0), 1e-9)
        assertEquals(2.0, Enhancement.multiplier(10), 1e-9)
        assertEquals(5.86, Enhancement.multiplier(50), 0.005)
        assertEquals(9.57, Enhancement.multiplier(100), 0.005)
        assertEquals(19.87, Enhancement.multiplier(250), 0.005)
        assertEquals(39.46, Enhancement.multiplier(500), 0.005)
        assertEquals(100.0, Enhancement.multiplier(1000), 1e-6)
        assertEquals(150.0, Enhancement.maxMultiplier(), 1e-6)
    }

    @Test fun steepCostCheckpoints() {
        // Entry L1 is in the billions.
        assertTrue(Enhancement.cost(0) in 1e9..1e12)
        // Cumulative Ember to reach L10 (2x) is in the quadrillions, about 35q to 50q.
        val to10 = Enhancement.cumulativeCost(10)
        assertTrue("cum L10 $to10", to10 in 35e15..50e15)
        // Cumulative Ember around L70 (about 7x) is in the sextillions and at least 441 sextillion.
        val to70 = Enhancement.cumulativeCost(70)
        assertTrue("cum L70 $to70", to70 in 441e21..1e24)
        val to100 = Enhancement.cumulativeCost(100)
        assertTrue("cum L100 $to100", to100 >= 441e21)
        // Level 1,000 (100x) is deep in the octillions to decillions and beyond, far below Double.MAX_VALUE.
        assertTrue(Enhancement.cost(999) >= 1e27)
        assertTrue(Enhancement.cost(999) < Double.MAX_VALUE / 1e100)
        assertTrue(Enhancement.cumulativeCost(1000).isFinite())
        assertTrue(Enhancement.cumulativeCost(1000) >= Enhancement.cost(999))
        // Checkpoints stay strictly ordered.
        val marks = listOf(0, 1, 10, 50, 100, 500, 999).map { Enhancement.cost(it) }
        for (i in 0 until marks.size - 1) assertTrue(marks[i + 1] > marks[i])
        // Every checkpoint formats cleanly in the game's compact formatter.
        for (l in listOf(0, 10, 50, 100, 500, 999)) {
            val text = NumberFormat.compact(Enhancement.cost(l))
            assertTrue(text, text.isNotBlank() && !text.contains("inf") && !text.contains("NaN") && !text.startsWith("e"))
        }
    }

    @Test fun forgeResearchMultipliesTheLiveFactor() {
        val s = SaveData().apply { enhancement = 10 }
        assertEquals(Enhancement.multiplier(10), Enhancement.multiplier(s), 1e-12)
        s.research[ResearchProject.FORGE_EXT.saveKey] = 100
        assertEquals(100, ResearchProject.FORGE_EXT.maxLevel)
        assertEquals(1.50, ResearchProject.FORGE_EXT.effect(100), 1e-12)
        assertEquals(Enhancement.multiplier(10) * 1.50, Enhancement.multiplier(s), 1e-12)
        assertEquals(ResearchTab.FORGE, ResearchProject.FORGE_EXT.tab)
    }
}
