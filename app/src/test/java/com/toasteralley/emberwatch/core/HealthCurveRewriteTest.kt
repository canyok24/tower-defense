package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Health curve: Health is a smooth power curve, 15 at L0, ~19 at L1 (the old L1/L0 ratio),
 * exactly 120 billion at L10,000, and it keeps growing past L10,000 with no cap.
 */
class HealthCurveRewriteTest {
    private val h = Upgrade.HEALTH

    @Test fun startingHealthIsFifteenAndLevelOneStaysNearNineteen() {
        assertEquals(15.0, h.value(0), 0.0)
        assertEquals(15.0, Upgrade.HULL_BASE, 0.0)
        assertEquals(18.97466763193734, h.value(1), 1e-6)
        assertTrue("L1 ~19", h.value(1) in 18.9..20.0)
        // Same early ratio as the previous 200 -> ~253 curve.
        assertEquals(252.9955684258478 / 200.0, h.value(1) / h.value(0), 1e-9)
    }

    @Test fun earlyLevelsAddSmallAmounts() {
        for (l in 1..10) {
            val gain = h.value(l) - h.value(l - 1)
            assertTrue("L$l gain $gain", gain > 0.0 && gain < 200.0)
        }
        // Gains grow gradually, no jumps.
        var prevGain = 0.0
        for (l in 1..10_000) {
            val gain = h.value(l) - h.value(l - 1)
            assertTrue("L$l", gain >= prevGain * (1 - 1e-9))
            prevGain = gain
        }
    }

    @Test fun strictlyIncreasingToLevelTenThousandAndReachesExactly120Billion() {
        var prev = h.value(0)
        for (l in 1..10_000) {
            val v = h.value(l)
            assertTrue("L$l $v <= $prev", v > prev && v.isFinite())
            prev = v
        }
        assertEquals(120_000_000_000.0, h.value(10_000), 0.0)
        assertEquals("120B", NumberFormat.compact(h.value(10_000)))
    }

    @Test fun keepsGrowingPastTenThousandWithADiminishingRelativeRate() {
        var prev = h.value(10_000)
        var prevRel = h.value(10_000) / h.value(9_999) - 1
        for (l in 10_001..100_000) {
            val v = h.value(l)
            assertTrue("L$l $v", v > prev && v.isFinite())
            val rel = v / prev - 1
            assertTrue("relative gain at L$l $rel vs $prevRel", rel < prevRel)
            prev = v; prevRel = rel
        }
        // Smooth continuation: the step across L10,000 is the same size as its neighbours (no jump or x2 doubling).
        val before = h.value(10_000) - h.value(9_999)
        val after = h.value(10_001) - h.value(10_000)
        assertEquals(before, after, before * 1e-3)
        assertTrue(h.value(11_000) < 2 * h.value(10_000))
        assertTrue(h.value(20_000) > h.value(10_000))
        assertEquals(1.3366e12, h.value(20_000), 1e9)
    }

    @Test fun hullHasNoMaxLevelAndSavesKeepLevelsPastTheOldCap() {
        val s = SaveData()
        assertEquals(Int.MAX_VALUE, WorkshopLabs.effectiveMax(h, s))
        s.workshop[h.saveKey] = 12_000
        SaveMigrations.clampWorkshop(s)
        assertEquals(12_000, s.level(h))
        assertTrue(Workshop.canBuy(h, s.apply { ember = Double.MAX_VALUE }, true))
        val t = TowerStats.resolve(s)
        assertEquals(h.value(12_000), t.maxHealth, h.value(25_000) * 1e-12)
        // Other upgrades keep their caps (Damage is uncapped too, by the Damage curve rewrite).
        assertEquals(Upgrade.RANGE.maxLevel, WorkshopLabs.effectiveMax(Upgrade.RANGE, SaveData()))
    }

    @Test fun healthMultipliersAndRegenStillStackOnTheNewCurve() {
        val s = SaveData().apply {
            workshop[h.saveKey] = 10_000
            workshop[Upgrade.HEAL.saveKey] = 10_000
            research[ResearchProject.LAB_HEALTH.saveKey] = 5
        }
        val t = TowerStats.resolve(s)
        assertEquals(120_000_000_000.0 * ResearchProject.LAB_HEALTH.effect(5), t.maxHealth, 1e-6 * t.maxHealth)
        assertEquals(0.01 * 120_000_000_000.0 * ResearchProject.LAB_HEALTH.effect(5), t.regenPerSec, 1e-6 * t.regenPerSec)
        assertTrue(t.effectiveRegen() <= Upgrade.HEAL_MAX_FRACTION * t.maxHealth + 1e-6)
    }
}
