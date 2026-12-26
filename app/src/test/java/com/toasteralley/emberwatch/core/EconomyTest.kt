package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EconomyTest {
    @Test fun bossRewardScalesWithWave() {
        assertEquals(50.0, WaveRules.bossReward(10), 1e-9)
        assertEquals(250.0, WaveRules.bossReward(50), 1e-9)
        assertEquals(WaveRules.BOSS_BASE_REWARD * 100, WaveRules.bossReward(1000), 1e-9)
        assertTrue(WaveRules.isBossWave(10)); assertTrue(WaveRules.isBossWave(20)); assertFalse(WaveRules.isBossWave(15))
    }

    @Test fun allPacksStackTo360x() {
        assertEquals(1.0, EmberMultipliers.packs(emptySet()), 1e-9)
        assertEquals(1.5, EmberMultipliers.packs(setOf("no_ads")), 1e-9)
        assertEquals(360.0, EmberMultipliers.packs(Products.IDS.toSet()), 1e-9)
        assertEquals(1.5 * 10, EmberMultipliers.packs(setOf("no_ads", "pack_tier5")), 1e-9)
    }

    @Test fun totalMultiplierStacksEverything() {
        val s = SaveData()
        val now = 1_000_000L
        val stage1 = StageDefinitions.rewardMultiplier(1)
        assertEquals(1.6, stage1, 0.0)
        assertEquals(360.0 * stage1, EmberMultipliers.total(s, Products.IDS.toSet(), now), 1e-9)
        s.research[ResearchProject.BOUNTY_BONUS.saveKey] = 5
        s.enhancement = 10
        // packs × Ember Ledger research × enhancement × stage 1 reward multiplier (milestones 1).
        assertEquals(360.0 * 1.2 * 2.0 * stage1, EmberMultipliers.total(s, Products.IDS.toSet(), now), 1e-6)
    }

    @Test fun emberPackIsStillNoAdsProductId() {
        assertEquals("no_ads", Products.NO_ADS.id)
        assertEquals("Ember Pack", Products.NO_ADS.title)
        assertEquals(1.5, Products.NO_ADS.emberMultiplier, 0.0)
    }

    @Test fun costCurvesAreExponentialAndIncreasing() {
        for (u in Upgrade.entries) {
            for (l in 0 until u.maxLevel) {
                assertTrue("${u.name} bounty L$l", u.emberCost(l + 1) >= u.emberCost(l) && u.emberCost(l).isFinite())
                assertTrue("${u.name} cash L$l", u.cashCost(l + 1) >= u.cashCost(l) && u.cashCost(l).isFinite())
            }
            assertTrue(u.name, u.emberCost(u.maxLevel).isFinite() && u.cashCost(u.maxLevel).isFinite())
            // Dec 19, 2026: Ember Gain and Tribute use the gentler 4-tier curve (x1.05 per level early).
            // Dec 19, 2026: the early-game Ember discount makes Tribute's first ~43 levels rise by about 1 Ember each,
            // so its L30 -> L40 ratio is about 1.28 instead of above 1.5.
            if (u == Upgrade.TRIBUTE) assertTrue(u.name, u.emberCost(40) / u.emberCost(30) > 1.25)
            else if (u == Upgrade.BOUNTY_GAIN) assertTrue(u.name, u.emberCost(40) / u.emberCost(30) > 1.5)
            // Dec 26, 2026: Emberplate pays the scaled reference Defense Absolute curve from L0 (no early discount),
            // which rises more gently early on; it must still rise clearly from L30 to L40.
            else if (u == Upgrade.PLATING) assertTrue(u.name + " " + u.emberCost(40) / u.emberCost(30), u.emberCost(40) / u.emberCost(30) > 1.5)
            else assertTrue(u.name, u.emberCost(40) / u.emberCost(30) > 3.0)
        }
        for (p in DiamondPerk.entries) for (l in 0 until p.maxLevel) assertTrue(p.cost(l + 1) > p.cost(l))
    }

    @Test fun compactFormat() {
        assertEquals("999", NumberFormat.compact(999.0))
        assertEquals("1.20M", NumberFormat.compact(1_200_000.0))
        assertEquals("3.00M", NumberFormat.compact(3_000_000.0))
        assertEquals("1.00B", NumberFormat.compact(1e9))
        assertEquals("1.00T", NumberFormat.compact(1e12))
        assertEquals("1.00aa", NumberFormat.compact(1e15))
        assertEquals("2.50ab", NumberFormat.compact(2.5e18))
        assertEquals("1.00ba", NumberFormat.compact(1e93))     // 1000^31 -> group 26 after T
        assertEquals("1.00K", NumberFormat.compact(999_999.0 / 1000 * 1.0000001)) // 999.999 rounds up, not "1000"
        assertEquals("1.00M", NumberFormat.compact(999_999.9))
        assertTrue(NumberFormat.compact(1.7e308).isNotEmpty())
        assertEquals("inf", NumberFormat.compact(Double.POSITIVE_INFINITY))
    }
}
