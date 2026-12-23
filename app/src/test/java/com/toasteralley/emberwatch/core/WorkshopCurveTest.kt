package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkshopCurveTest {

    /** D(L) = 10 + 1.5 (L - 1) + W ((L - 1) / 9999)^4 for L >= 1, D(0) = 8.5. */
    private fun closedDamage(l: Int): Double {
        if (l <= 0) return 8.5
        val x = (l - 1).toDouble()
        return 10.0 + 1.5 * x + (1e10 - 10.0 - 1.5 * 9999) * Math.pow(x / 9999.0, 4.0)
    }

    private fun closedHull(l: Int) = if (l == 0) 200.0 else if (l == 10_000) 120e9 else
        120e9 * Math.pow((1 + 0.08101150350823116 * l) / (1 + 0.08101150350823116 * 10_000), 3.017498264881374)

    @Test fun damageAnchorsAreExactAtLevelOneAndTenThousand() {
        assertEquals(10.0, Upgrade.DAMAGE.value(1), 0.0)
        assertEquals(8.5, Upgrade.DAMAGE.value(0), 0.0)
        assertEquals(1e10, Upgrade.DAMAGE.value(10_000), 1e10 * 1e-12)
        assertEquals(10_000_000_000.0, Math.round(Upgrade.DAMAGE.value(10_000)).toDouble(), 0.0)
    }

    @Test fun earlyDamageLevelsGainBetweenOneAndTwoPerLevel() {
        for (l in 1..20) {
            val gain = Upgrade.DAMAGE.value(l + 1) - Upgrade.DAMAGE.value(l)
            assertTrue("L$l -> L${l + 1} gain $gain", gain >= 1.0 && gain <= 2.0)
        }
        // Lv 0 -> Lv 1 is the same early step.
        assertEquals(1.5, Upgrade.DAMAGE.value(1) - Upgrade.DAMAGE.value(0), 1e-12)
    }

    @Test fun damageUsesTheLinearPlusQuarticCurveAtEveryLevel() {
        for (l in 0..10_000) assertEquals("L$l", closedDamage(l), Upgrade.DAMAGE.value(l), closedDamage(l) * 1e-12)
        assertEquals(closedDamage(100), Upgrade.DAMAGE.value(100), 1e-9)
        assertEquals(254.6, Upgrade.DAMAGE.value(100), 0.1)
        assertEquals(997_911.5, Upgrade.DAMAGE.value(1_000), 1.0)
        assertEquals(624_756_583.3, Upgrade.DAMAGE.value(5_000), 1.0)
        // Hull is untouched: still the 1.3.24 curve, 200 at L0.
        assertEquals(200.0, Upgrade.HULL_INTEGRITY.value(0), 0.0)
    }

    @Test fun damageIsStrictlyIncreasingToTenThousandAndBeyond() {
        var prev = -1.0
        for (l in 0..10_000) {
            val d = Upgrade.DAMAGE.value(l)
            assertTrue("damage L$l $d", d.isFinite() && d > prev); prev = d
        }
    }

    @Test fun damageKeepsGrowingPastTenThousandWithNoCap() {
        val d = Upgrade.DAMAGE
        val at10k = d.value(10_000)
        assertTrue(d.value(15_000) > 1e10)
        assertTrue(d.value(20_000) > d.value(15_000))
        assertTrue(d.value(20_000) > at10k)
        var prev = at10k
        var prevRel = Double.MAX_VALUE
        for (l in 10_001..200_000) {
            val v = WorkshopLabs.researchValue(Upgrade.DAMAGE, l)
            assertTrue("L$l $v", v.isFinite() && v > prev)
            val rel = v / prev - 1.0
            assertTrue("relative growth diminishes at L$l", rel < prevRel)
            prevRel = rel; prev = v
        }
        // Same polynomial continues smoothly: no jump in the per-level gain across L10,000.
        val before = d.value(10_000) - d.value(9_999)
        val after = d.value(10_001) - d.value(10_000)
        assertEquals(before, after, before * 1e-3)
        assertTrue(d.value(Int.MAX_VALUE).isFinite())
        assertEquals(WorkshopLabs.DAMAGE_NO_CAP, WorkshopLabs.effectiveMax(Upgrade.DAMAGE, SaveData()))
    }

    @Test fun damageCostsStayFiniteAndIncreasePastTenThousand() {
        val d = Upgrade.DAMAGE
        // Unchanged up to L10,000.
        // Dec 21, 2026: Strike's permanent Ember price follows its own curve from L74.
        assertEquals(23_611_878.0, d.emberCost(1000), 23_611_878.0 * 0.0002)
        var pe = d.emberCost(10_000); var pc = d.cashCost(10_000)
        for (l in 10_001..60_000) {
            val e = d.emberCost(l); val c = d.cashCost(l)
            assertTrue("ember L$l $e", e.isFinite() && e >= pe); pe = e
            assertTrue("cash L$l $c", c.isFinite() && c >= pc); pc = c
        }
        for (l in listOf(100_000, 1_000_000, 100_000_000, Int.MAX_VALUE)) {
            assertTrue("ember L$l", d.emberCost(l).isFinite() && d.emberCost(l) >= d.emberCost(10_000))
            assertTrue("cash L$l", d.cashCost(l).isFinite() && d.cashCost(l) >= d.cashCost(10_000))
        }
    }

    @Test fun damageLevelsPastTenThousandSurviveASaveReload() {
        val s = SaveData().apply { workshop[Upgrade.DAMAGE.saveKey] = 25_000; workshop[Upgrade.RANGE.saveKey] = 5_000 }
        SaveMigrations.clampWorkshop(s)
        assertEquals(25_000, s.level(Upgrade.DAMAGE))
        assertEquals(SaveMigrations.highestResearchMax(Upgrade.RANGE), s.level(Upgrade.RANGE))  // absurd 5000 -> full Research max 280
    }

    @Test fun hullUsesThePowerCurveAtEveryLevel() {
        val u = Upgrade.HULL_INTEGRITY
        assertEquals(200.0, u.value(0), 0.0)
        for (l in 0..10_000) assertEquals("L$l", closedHull(l), u.value(l), closedHull(l) * 1e-12)
        assertEquals(1.567e5, u.value(100), 100.0)
        assertEquals(1.1916e8, u.value(1_000), 1e5)
    }

    @Test fun workshopDamageIsTenBillionAndHealthIs120BillionAtTenThousand() {
        val d = Upgrade.DAMAGE.value(10_000); val h = Upgrade.HULL_INTEGRITY.value(10_000)
        assertEquals(1e10, d, 1e10 * 1e-12)
        assertEquals("hull at L10,000", 120_000_000_000.0, h, 0.0)
    }

    @Test fun bothCurvesAreMonotonicAndFiniteThroughTheCap() {
        var pd = 0.0; var ph = 0.0
        for (l in 0..20_000) {
            val d = WorkshopLabs.researchValue(Upgrade.DAMAGE, l); val h = WorkshopLabs.researchValue(Upgrade.HULL_INTEGRITY, l)
            assertTrue("damage L$l $d", d.isFinite() && d > pd); pd = d
            assertTrue("hull L$l $h", h.isFinite() && h > ph); ph = h
        }
        assertTrue(NumberFormat.compact(Upgrade.DAMAGE.value(10_000)).let { it.isNotEmpty() && "inf" !in it })
    }

    @Test fun damageResearchKeepsGrowingOnTheSameCurve() {
        val cap = Upgrade.DAMAGE.value(10_000)
        assertTrue(WorkshopLabs.researchValue(Upgrade.DAMAGE, 11_000) > cap)
        assertEquals(closedDamage(11_000), WorkshopLabs.researchValue(Upgrade.DAMAGE, 11_000), closedDamage(11_000) * 1e-12)
    }

    @Test fun researchBayLineDoublesTheWorkshopMax() {
        // Damage and Hull Integrity no longer use the x2 Research Bay step: their own curves continue smoothly instead.
        for (u in listOf(Upgrade.PLATING)) {
            val cap = u.value(10_000)
            assertEquals(u.name, 10_000 + WorkshopLabs.extraLevels(u, WorkshopLabs.lineLevels(u)), 11_000)
            // Dec 22, 2026: Emberplate's base block is the reference Defense Absolute curve with a slow power ramp past
            // L5,000; the old x2 Research Bay step at L11,000 is gone and the same curve continues.
            assertEquals(u.name, u.value(11_000), WorkshopLabs.researchValue(u, 11_000), 0.0)
            assertEquals(u.name, cap * Math.pow(1.1, EmberplateCurves.VALUE_TAIL_POWER), u.value(11_000), u.value(11_000) * 1e-9)
            assertTrue(WorkshopLabs.researchValue(u, 10_500) > cap && WorkshopLabs.researchValue(u, 10_500) < u.value(11_000))
        }
        val h = Upgrade.HULL_INTEGRITY
        assertTrue(h.value(10_500) > h.value(10_000) && h.value(11_000) > h.value(10_500))
        assertTrue("hull L11,000 continues below x2", h.value(11_000) < 2 * h.value(10_000))
        assertEquals(h.value(11_000), WorkshopLabs.researchValue(h, 11_000), 0.0)
    }

    @Test fun platingIsSmoothAndReachesTenBillionAtTheCap() {
        val u = Upgrade.PLATING
        assertEquals(0.0, u.value(0), 0.0)
        // Dec 22, 2026: reference Defense Absolute value curve (0.006% higher), slow power ramp past L5,000.
        assertEquals(80_214_388.0521576 * 1.00006, u.value(5_000), 80_214_388.0 * 1e-4)
        assertEquals(u.value(5_000) * Math.pow(2.0, EmberplateCurves.VALUE_TAIL_POWER), u.value(10_000), u.value(10_000) * 1e-9)
        var prev = -1.0
        for (l in 0..11_000) { val v = WorkshopLabs.researchValue(u, l); assertTrue("L$l", v > prev && v.isFinite()); prev = v }
        // Fully researched (Emberplate Research, Emberplate Mastery, Emberforge) on the Dec 22, 2026 base curve.
        val s = SaveData().apply {
            workshop[u.saveKey] = 11_000; research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u)
            masteries[Mastery.PLATING_MASTERY.saveKey] = Mastery.PLATING_MASTERY.maxLevel
            enhancement = Enhancement.ENHANCEMENT_CAP; research[ResearchProject.EMBERFORGE_EXT.saveKey] = ResearchProject.EMBERFORGE_EXT.maxLevel
        }
        val abs = TowerStats.resolve(s).defenseAbs
        assertTrue("plating $abs", abs > 3.4e11 && abs < 4.0e11)
    }

    @Test fun inRunLevelsUseTheSameValueFunction() {
        // In-run Cash Damage / Hull Integrity buy into the same total level and Upgrade.value.
        val mixed = TowerStats.resolve(
            SaveData().apply { workshop[Upgrade.DAMAGE.saveKey] = 80; workshop[Upgrade.HULL_INTEGRITY.saveKey] = 80 },
            runLevels = IntArray(Upgrade.entries.size).also {
                it[Upgrade.DAMAGE.ordinal] = 20
                it[Upgrade.HULL_INTEGRITY.ordinal] = 20
            },
        )
        val allWorkshop = TowerStats.resolve(
            SaveData().apply { workshop[Upgrade.DAMAGE.saveKey] = 100; workshop[Upgrade.HULL_INTEGRITY.saveKey] = 100 },
        )
        assertEquals(allWorkshop.damage, mixed.damage, 1e-9)
        assertEquals(allWorkshop.maxHealth, mixed.maxHealth, 1e-9)
    }

    @Test fun stackedMaxStatsStayFiniteWithoutAClamp() {
        val s = SaveData().apply {
            workshop[Upgrade.DAMAGE.saveKey] = 10_000
            workshop[Upgrade.HULL_INTEGRITY.saveKey] = 10_000
            research[ResearchProject.DAMAGE_EXT.saveKey] = ResearchProject.DAMAGE_EXT.maxLevel
            research[ResearchProject.LAB_DAMAGE.saveKey] = ResearchProject.LAB_DAMAGE.maxLevel
            research[ResearchProject.LAB_HEALTH.saveKey] = ResearchProject.LAB_HEALTH.maxLevel
            research[ResearchProject.OD_DAMAGE.saveKey] = 1000
            research[ResearchProject.OD_HULL.saveKey] = 1000
            enhancement = Enhancement.ENHANCEMENT_CAP
            perks[DiamondPerk.MULT_DAMAGE.name] = DiamondPerk.MULT_DAMAGE.maxLevel
            perks[DiamondPerk.MULT_HEALTH.name] = DiamondPerk.MULT_HEALTH.maxLevel
            masteries[Mastery.DAMAGE_MASTERY.saveKey] = Mastery.DAMAGE_MASTERY.maxLevel
            masteries[Mastery.HULL_INTEGRITY_MASTERY.saveKey] = Mastery.HULL_INTEGRITY_MASTERY.maxLevel
        }
        val t = TowerStats.resolve(s)
        assertTrue("damage ${t.damage}", t.damage.isFinite() && t.damage > 0 && t.damage < 1e300)
        assertTrue("health ${t.maxHealth}", t.maxHealth.isFinite() && t.maxHealth > 0 && t.maxHealth < 1e300)
        assertTrue("regen ${t.regenPerSec}", t.regenPerSec.isFinite() && t.regenPerSec >= 0)
        assertTrue("effective regen ${t.effectiveRegen()}", t.effectiveRegen().isFinite() && t.effectiveRegen() >= 0)
        val shown = NumberFormat.compact(t.maxHealth)
        assertTrue("stacked format $shown", shown.isNotEmpty() && "inf" !in shown.lowercase())
    }
}
