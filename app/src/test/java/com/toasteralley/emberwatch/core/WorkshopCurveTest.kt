package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkshopCurveTest {

    private fun closedDamage(l: Int) = 10.0 * (1 + 0.25 * l) * kotlin.math.exp(kotlin.math.ln(1.012) * l / (1 + l / 529.0))
    private fun closedHull(l: Int) = 200.0 * (1 + 0.25 * l) * kotlin.math.exp(kotlin.math.ln(1.012) * l / (1 + l / 680.0))

    @Test fun damageUsesTheBentCurveAtEveryLevel() {
        for (l in 0..10_000) assertEquals("L$l", closedDamage(l), Upgrade.DAMAGE.value(l), closedDamage(l) * 1e-12)
        assertEquals(10.0, Upgrade.DAMAGE.value(0), 0.0)
        assertEquals(12.65, Upgrade.DAMAGE.value(1), 0.01)          // same as the old 1.012^L curve
        assertEquals(709.0, Upgrade.DAMAGE.value(100), 1.0)
        assertEquals(1.556e5, Upgrade.DAMAGE.value(1_000), 1e3)
    }

    @Test fun hullUsesTheBentCurveAtEveryLevel() {
        val u = Upgrade.HULL_INTEGRITY
        assertEquals(200.0, u.value(0), 0.0)
        for (l in 0..10_000) assertEquals("L$l", closedHull(l), u.value(l), closedHull(l) * 1e-12)
        assertEquals(1.471e4, u.value(100), 10.0)
        assertEquals(6.274e6, u.value(1_000), 1e4)
    }

    @Test fun workshopMaxIsAboutTenMillionDamageAndOneBillionHealth() {
        val d = Upgrade.DAMAGE.value(10_000); val h = Upgrade.HULL_INTEGRITY.value(10_000)
        assertTrue("damage cap $d", d > 0.95e7 && d < 1.05e7)
        assertTrue("hull cap $h", h > 0.95e9 && h < 1.05e9)
    }

    @Test fun bothCurvesAreMonotonicAndFiniteThroughTheCap() {
        var pd = 0.0; var ph = 0.0
        for (l in 0..11_000) {
            val d = WorkshopLabs.extendedValue(Upgrade.DAMAGE, l); val h = WorkshopLabs.extendedValue(Upgrade.HULL_INTEGRITY, l)
            assertTrue("damage L$l $d", d.isFinite() && d > pd); pd = d
            assertTrue("hull L$l $h", h.isFinite() && h > ph); ph = h
        }
        assertTrue(NumberFormat.compact(Upgrade.DAMAGE.value(10_000)).let { it.isNotEmpty() && "inf" !in it })
    }

    @Test fun extensionResearchDoublesTheWorkshopMax() {
        for (u in listOf(Upgrade.DAMAGE, Upgrade.HULL_INTEGRITY, Upgrade.PLATING)) {
            val cap = u.value(10_000)
            assertEquals(u.name, 10_000 + WorkshopLabs.extraLevels(u, WorkshopLabs.lineLevels(u)), 11_000)
            assertEquals(u.name, 2.0 * cap, WorkshopLabs.extendedValue(u, 11_000), cap * 1e-9)
            assertTrue(WorkshopLabs.extendedValue(u, 10_500) > cap && WorkshopLabs.extendedValue(u, 10_500) < 2 * cap)
        }
    }

    @Test fun platingIsSmoothAndReachesTenBillionAtTheCap() {
        val u = Upgrade.PLATING
        assertEquals(0.0, u.value(0), 0.0)
        assertEquals(1e10, u.value(10_000), 1e10 * 1e-9)
        var prev = -1.0
        for (l in 0..11_000) { val v = WorkshopLabs.extendedValue(u, l); assertTrue("L$l", v > prev && v.isFinite()); prev = v }
        // Fully researched (extension x2, Plating Mastery x2, Emberforge x150) is about 6 trillion.
        val s = SaveData().apply {
            workshop[u.name] = 11_000; research[WorkshopLabs.project(u).name] = WorkshopLabs.lineLevels(u)
            masteries[Mastery.PLATING_MASTERY.name] = Mastery.PLATING_MASTERY.maxLevel
            enhancement = Enhancement.ENHANCEMENT_CAP; research[ResearchProject.EMBERFORGE_EXT.name] = ResearchProject.EMBERFORGE_EXT.maxLevel
        }
        val abs = TowerStats.resolve(s).defenseAbs
        assertTrue("plating $abs", abs > 5.5e12 && abs < 6.5e12)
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
