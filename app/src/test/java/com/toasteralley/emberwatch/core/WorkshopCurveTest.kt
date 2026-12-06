package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkshopCurveTest {

    private fun relD(l: Int) = Upgrade.DAMAGE.value(l) / Upgrade.DAMAGE.value(l - 1)
    private fun relH(l: Int) = Upgrade.HULL_INTEGRITY.value(l) / Upgrade.HULL_INTEGRITY.value(l - 1)

    @Test fun damageKeepsTheOldFormulaThroughLevel100() {
        for (l in 0..100) assertEquals("L$l", Upgrade.legacyDamage(l), Upgrade.DAMAGE.value(l), 0.0)
    }

    @Test fun hullCompoundsAt1_7PercentFrom12ThroughLevel100() {
        val u = Upgrade.HULL_INTEGRITY
        assertEquals(12.0, u.value(0), 0.0)
        for (l in 1..100) assertEquals("L$l", u.value(l - 1) * 1.017, u.value(l), u.value(l) * 1e-12)
        assertEquals(Upgrade.hullEarly(100), u.value(100), 0.0)
        assertEquals(64.8, u.value(100), 0.1) // 12 × 1.017^100 ≈ 64.8; intentionally far below the old ~16k
        assertTrue("early health is a nerf vs 1.3.19", u.value(100) < Upgrade.legacyHullIntegrity(100))
    }

    @Test fun damageIsNeverWeakerThanThe13019Formula() {
        for (l in 0..10_000) {
            assertTrue("damage L$l", Upgrade.DAMAGE.value(l) + 1e-12 >= Upgrade.legacyDamage(l))
        }
    }

    @Test fun bothCurvesAreMonotonicAndFiniteThroughTheCap() {
        var pd = 0.0; var ph = 0.0
        for (l in 0..10_000) {
            val d = Upgrade.DAMAGE.value(l); val h = Upgrade.HULL_INTEGRITY.value(l)
            assertTrue("damage L$l $d", d.isFinite() && d > pd); pd = d
            assertTrue("hull L$l $h", h.isFinite() && h > ph); ph = h
        }
        assertTrue(Upgrade.DAMAGE.value(10_000) > 5e93)
        assertTrue(Upgrade.HULL_INTEGRITY.value(10_000) > 2e114)
        assertTrue(NumberFormat.compact(Upgrade.DAMAGE.value(10_000)).let { it.isNotEmpty() && "inf" !in it })
        assertTrue(NumberFormat.compact(Upgrade.HULL_INTEGRITY.value(10_000)).let { it.isNotEmpty() && "inf" !in it })
    }

    @Test fun damageRatiosFollowEachTierOnceTheLegacyFloorNoLongerBinds() {
        // Through ~L1630 the 1.3.19 formula is still the floor, so those early 1.3%/1.4% steps
        // are hidden. After the new curve overtakes, each tier's r(l) is the observed ratio.
        fun check(from: Int, to: Int) {
            for (l in from..to) {
                val expected = 1.0 + Upgrade.damageGain(l)
                assertEquals("damage L$l", expected, relD(l), 1e-9)
            }
        }
        // A mid point of each post-crossover tier (and the whole last-10).
        check(2000, 2000)          // 1501..2100 → 1.5%
        check(2500, 2500)          // 2101..3000 → 1.6%
        check(4000, 4000)          // 3001..5000 → 1.7%
        check(6500, 6500)          // 5001..8000 → 2.1%
        check(8001, 8001)
        check(9000, 9000)
        check(9990, 9990)          // end of 3%→4% ramp
        // Last ten: 5%, 10%, …, 50%
        assertEquals(1.05, relD(9991), 1e-12)
        assertEquals(1.50, relD(10_000), 1e-12)
        for (l in 9991..10_000) assertEquals("L$l", 1.0 + 0.05 * (l - 9990), relD(l), 1e-12)
    }

    @Test fun hullRatiosFollowEachTierWithNoLegacyFloor() {
        fun check(l: Int) = assertEquals("hull L$l", 1.0 + Upgrade.hullGain(l), relH(l), 1e-9)
        check(101)                 // first mid-tier step, 1.8% × scale
        check(400)                 // 101..500 → 1.8%
        check(1000)                // 501..1500 → 1.9%
        check(1800)                // 1501..2100 → 2.0%
        check(2500)                // 2101..3000 → 2.1%
        check(4000)                // 3001..5000 → 2.2%
        check(6500)                // 5001..8000 → 2.6%
        check(8001)
        check(9990)
        assertEquals(1.10, relH(9991), 1e-12)
        assertEquals(2.00, relH(10_000), 1e-12)
        for (l in 9991..10_000) assertEquals("L$l", 1.0 + 0.10 * (l - 9990), relH(l), 1e-12)
    }

    @Test fun rampEndpointsMatchTheSpec() {
        assertEquals(1.0, Upgrade.DAMAGE_CURVE_SCALE, 0.0)
        assertEquals(1.0, Upgrade.HULL_CURVE_SCALE, 0.0)
        assertEquals((0.03 + 0.01 / 1990.0) * Upgrade.DAMAGE_CURVE_SCALE, Upgrade.damageGain(8001), 0.0)
        assertEquals(0.04 * Upgrade.DAMAGE_CURVE_SCALE, Upgrade.damageGain(9990), 1e-15)
        assertEquals((0.035 + 0.01 / 1990.0) * Upgrade.HULL_CURVE_SCALE, Upgrade.hullGain(8001), 0.0)
        assertEquals(0.045 * Upgrade.HULL_CURVE_SCALE, Upgrade.hullGain(9990), 1e-15)
        assertEquals(0.04 * Upgrade.DAMAGE_CURVE_SCALE, Upgrade.damageGain(10_001), 0.0)
        assertEquals(0.045 * Upgrade.HULL_CURVE_SCALE, Upgrade.hullGain(10_001), 0.0)
    }

    @Test fun extensionLevelsContinueAtTheEndOfRampRateNotTheLastTenJump() {
        val dCap = Upgrade.DAMAGE.value(10_000)
        val hCap = Upgrade.HULL_INTEGRITY.value(10_000)
        val dR = 1.0 + Upgrade.damageGain(10_001)
        val hR = 1.0 + Upgrade.hullGain(10_001)
        assertEquals(dCap * dR, Upgrade.DAMAGE.value(10_001), dCap * 1e-12)
        assertEquals(hCap * hR, Upgrade.HULL_INTEGRITY.value(10_001), hCap * 1e-12)
        val dExt = WorkshopLabs.extendedValue(Upgrade.DAMAGE, 11_000)
        val hExt = WorkshopLabs.extendedValue(Upgrade.HULL_INTEGRITY, 11_000)
        assertEquals(dCap * Math.pow(dR, 1000.0), dExt, dExt * 1e-9)
        assertEquals(hCap * Math.pow(hR, 1000.0), hExt, hExt * 1e-9)
        assertTrue(dExt.isFinite() && hExt.isFinite())
        assertTrue(dExt > dCap && hExt > hCap)
        // Not the last-10 finale rate (50% / 100%).
        assertTrue(dR < 1.10 && hR < 1.10)
    }

    @Test fun inRunLevelsUseTheSameValueFunction() {
        // In-run Cash Damage / Hull Integrity buy into the same total level and Upgrade.value.
        val mixed = TowerStats.resolve(
            SaveData().apply { workshop[Upgrade.DAMAGE.name] = 80; workshop[Upgrade.HULL_INTEGRITY.name] = 80 },
            runLevels = IntArray(Upgrade.entries.size).also {
                it[Upgrade.DAMAGE.ordinal] = 20
                it[Upgrade.HULL_INTEGRITY.ordinal] = 20
            },
        )
        val allWorkshop = TowerStats.resolve(
            SaveData().apply { workshop[Upgrade.DAMAGE.name] = 100; workshop[Upgrade.HULL_INTEGRITY.name] = 100 },
        )
        assertEquals(allWorkshop.damage, mixed.damage, 1e-9)
        assertEquals(allWorkshop.maxHealth, mixed.maxHealth, 1e-9)
    }

    @Test fun stackedMaxStatsStayFiniteWithoutAClamp() {
        val s = SaveData().apply {
            workshop[Upgrade.DAMAGE.name] = 10_000
            workshop[Upgrade.HULL_INTEGRITY.name] = 10_000
            research[ResearchProject.DAMAGE_EXT.name] = ResearchProject.DAMAGE_EXT.maxLevel
            research[ResearchProject.HULL_INTEGRITY_EXT.name] = ResearchProject.HULL_INTEGRITY_EXT.maxLevel
            research[ResearchProject.LAB_DAMAGE.name] = ResearchProject.LAB_DAMAGE.maxLevel
            research[ResearchProject.LAB_HEALTH.name] = ResearchProject.LAB_HEALTH.maxLevel
            research[ResearchProject.OD_DAMAGE.name] = 1000
            research[ResearchProject.OD_HULL.name] = 1000
            enhancement = Enhancement.ENHANCEMENT_CAP
            perks[DiamondPerk.MULT_DAMAGE.name] = DiamondPerk.MULT_DAMAGE.maxLevel
            perks[DiamondPerk.MULT_HEALTH.name] = DiamondPerk.MULT_HEALTH.maxLevel
            masteries[Mastery.DAMAGE_MASTERY.name] = Mastery.DAMAGE_MASTERY.maxLevel
            masteries[Mastery.HULL_INTEGRITY_MASTERY.name] = Mastery.HULL_INTEGRITY_MASTERY.maxLevel
        }
        val t = TowerStats.resolve(s)
        assertTrue("damage ${t.damage}", t.damage.isFinite() && t.damage > 0 && t.damage < 1e300)
        assertTrue("health ${t.maxHealth}", t.maxHealth.isFinite() && t.maxHealth > 0 && t.maxHealth < 1e300)
    }
}
