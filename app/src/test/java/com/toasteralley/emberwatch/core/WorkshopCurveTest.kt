package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkshopCurveTest {

    private fun relD(l: Int) = Upgrade.DAMAGE.value(l) / Upgrade.DAMAGE.value(l - 1)
    private fun relH(l: Int) = Upgrade.HULL_INTEGRITY.value(l) / Upgrade.HULL_INTEGRITY.value(l - 1)

    @Test fun damageUsesThe13019FormulaAtEveryLevel() {
        for (l in 0..10_000) assertEquals("L$l", Upgrade.legacyDamage(l), Upgrade.DAMAGE.value(l), 0.0)
        assertEquals(Upgrade.legacyDamage(11_000), Upgrade.DAMAGE.value(11_000), 0.0)
        assertEquals(Upgrade.legacyDamage(11_000), WorkshopLabs.extendedValue(Upgrade.DAMAGE, 11_000), 0.0)
    }

    @Test fun hullIsTwentyTimesDamageThroughLevel9990() {
        val u = Upgrade.HULL_INTEGRITY
        assertEquals(200.0, u.value(0), 0.0)
        for (l in 0..9_990) {
            val expected = 20.0 * Upgrade.legacyDamage(l)
            assertEquals("L$l", expected, u.value(l), expected * 1e-12)
        }
        assertEquals(20.0 * Upgrade.DAMAGE.value(100), u.value(100), 0.0)
        assertEquals(17_141.7277809973, u.value(100), 0.01)
        assertEquals(7.607049126e9, u.value(1_000), 1e7)
        assertEquals(1.999170452e31, u.value(5_000), 1e23)
        assertEquals(2.831582778e57, u.value(9_990), 1e49)
    }

    @Test fun damageAtCapIsThe13019Maximum() {
        val cap = Upgrade.DAMAGE.value(10_000)
        assertEquals(Upgrade.legacyDamage(10_000), cap, 0.0)
        assertTrue("cap=$cap", cap > 1.59e56 && cap < 1.61e56)
    }

    @Test fun bothCurvesAreMonotonicAndFiniteThroughTheCap() {
        var pd = 0.0; var ph = 0.0
        for (l in 0..10_000) {
            val d = Upgrade.DAMAGE.value(l); val h = Upgrade.HULL_INTEGRITY.value(l)
            assertTrue("damage L$l $d", d.isFinite() && d > pd); pd = d
            assertTrue("hull L$l $h", h.isFinite() && h > ph); ph = h
        }
        assertTrue(Upgrade.DAMAGE.value(10_000) > 1.59e56 && Upgrade.DAMAGE.value(10_000) < 1.61e56)
        val hullCap = Upgrade.HULL_INTEGRITY.value(10_000)
        val expected = 20.0 * Upgrade.legacyDamage(9_990) * Upgrade.hullLastTenProduct(10)
        assertEquals(expected, hullCap, expected * 1e-12)
        assertTrue("hullCap=$hullCap", hullCap > 1.89e59 && hullCap < 1.91e59)
        assertTrue(NumberFormat.compact(Upgrade.DAMAGE.value(10_000)).let { it.isNotEmpty() && "inf" !in it })
        val shown = NumberFormat.compact(hullCap)
        assertTrue("format $shown", shown.isNotEmpty() && "inf" !in shown.lowercase())
    }

    @Test fun damageFollowsThe13019FormulaGrowth() {
        for (l in listOf(1, 100, 101, 1000, 5000, 8000, 9990, 10_000, 11_000)) {
            assertEquals("L$l", Upgrade.legacyDamage(l) / Upgrade.legacyDamage(l - 1), relD(l), 1e-12)
        }
    }

    @Test fun hullTracksDamageUntilTheLastTenJumps() {
        for (l in listOf(1, 100, 101, 1000, 5000, 8000, 9990)) {
            assertEquals("L$l", relD(l), relH(l), 1e-12)
        }
        assertEquals(1.10, relH(9991), 1e-12)
        assertEquals(2.00, relH(10_000), 1e-12)
        for (l in 9991..10_000) assertEquals("L$l", 1.0 + 0.10 * (l - 9990), relH(l), 1e-12)
        val cap = Upgrade.HULL_INTEGRITY.value(10_000)
        val fromFlat = 20.0 * Upgrade.legacyDamage(9_990) * Upgrade.hullLastTenProduct(10)
        assertEquals(fromFlat, cap, fromFlat * 1e-12)
        assertEquals(1.898413643e59, cap, 1e51)
    }

    @Test fun extensionLevelsContinueTheLiveFormulas() {
        // Damage keeps the 1.3.19 closed form past the cap.
        assertEquals(Upgrade.legacyDamage(10_001), Upgrade.DAMAGE.value(10_001), 0.0)
        assertEquals(Upgrade.legacyDamage(11_000), WorkshopLabs.extendedValue(Upgrade.DAMAGE, 11_000), 0.0)
        // Hull Integrity keeps the L10,000 last-ten spike and then follows Damage's growth.
        val hCap = Upgrade.HULL_INTEGRITY.value(10_000)
        val hNext = hCap * Upgrade.legacyDamage(10_001) / Upgrade.legacyDamage(10_000)
        assertEquals(hNext, Upgrade.HULL_INTEGRITY.value(10_001), hNext * 1e-12)
        val hExt = WorkshopLabs.extendedValue(Upgrade.HULL_INTEGRITY, 11_000)
        val expected = hCap * Upgrade.legacyDamage(11_000) / Upgrade.legacyDamage(10_000)
        assertEquals(expected, hExt, expected * 1e-12)
        assertTrue(hExt.isFinite() && hExt > hCap)
        assertEquals(relD(10_001), relH(10_001), 1e-12)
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
        assertTrue("regen ${t.regenPerSec}", t.regenPerSec.isFinite() && t.regenPerSec >= 0)
        assertTrue("effective regen ${t.effectiveRegen()}", t.effectiveRegen().isFinite() && t.effectiveRegen() >= 0)
        val shown = NumberFormat.compact(t.maxHealth)
        assertTrue("stacked format $shown", shown.isNotEmpty() && "inf" !in shown.lowercase())
    }
}
