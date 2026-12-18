package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.31: True Damage is 1% per Workshop level (50% at L50). Emberforge applies a
 * ×1–×2 logarithmic factor so L50 × max Emberforge is exactly 100%.
 */
class TrueDamageCurveTest {
    private val u = Upgrade.TRUE_DAMAGE
    private val maxEnh = Enhancement.maxMultiplier()
    private fun live(l: Int, enh: Double) =
        (u.value(l) * Upgrade.trueDamageEmberforgeFactor(enh)).coerceAtMost(EnhancementCaps.TRUE_DAMAGE)

    @Test fun workshopIsOnePercentPerLevelWithNoEmberforge() {
        assertEquals(0.0, u.value(0), 0.0)
        assertEquals(0.01, u.value(1), 1e-15)
        assertEquals(0.10, u.value(10), 1e-15)
        assertEquals(0.25, u.value(25), 1e-15)
        assertEquals(0.50, u.value(50), 1e-15)
        assertEquals(0.50, live(u.maxLevel, 1.0), 1e-15)
        assertEquals(1.0, Upgrade.trueDamageEmberforgeFactor(1.0), 0.0)
    }

    @Test fun workshopLevelFiftyTimesMaxEmberforgeIsExactlyOneHundredPercent() {
        assertEquals(2.0, Upgrade.trueDamageEmberforgeFactor(maxEnh), 1e-12)
        assertEquals(1.0, live(u.maxLevel, maxEnh), 1e-12)
        assertTrue("L49 must sit under the clamp", live(u.maxLevel - 1, maxEnh) < 1.0)
        val mid = Enhancement.multiplier(100)
        for (enh in listOf(1.0, mid, maxEnh)) {
            var prev = -1.0
            for (l in 0..u.maxLevel) {
                val v = live(l, enh)
                assertTrue("L$l at enh=$enh should rise (was $prev, now $v)", v > prev)
                prev = v
            }
        }
    }

    @Test fun emberforgeFactorIsLogMappedFromTheMaxMultiplier() {
        assertTrue(maxEnh.isFinite() && maxEnh > 1.0)
        val mid = Enhancement.multiplier(100)
        val expectedMid = 1.0 + kotlin.math.ln(mid) / kotlin.math.ln(maxEnh)
        assertEquals(expectedMid, Upgrade.trueDamageEmberforgeFactor(mid), 1e-15)
        assertTrue("mid-game factor should be around ×1.45, was ${Upgrade.trueDamageEmberforgeFactor(mid)}",
            Upgrade.trueDamageEmberforgeFactor(mid) in 1.44..1.46)
        assertEquals(1.0, Upgrade.trueDamageEmberforgeFactor(0.5), 0.0) // below ×1 clamps
        assertEquals(2.0, Upgrade.trueDamageEmberforgeFactor(maxEnh * 10), 0.0) // above max clamps
    }

    @Test fun towerStatsUsesTheTrueDamageFactorNotTheRawEmberforge() {
        val base = SaveData().apply { workshop[u.saveKey] = 50 }
        assertEquals(0.50, TowerStats.resolve(base).trueDamage, 1e-12)

        val mid = SaveData().apply { workshop[u.saveKey] = 50; enhancement = 100 }
        val midFactor = Upgrade.trueDamageEmberforgeFactor(Enhancement.multiplier(mid))
        assertEquals(0.50 * midFactor, TowerStats.resolve(mid).trueDamage, 1e-12)
        assertTrue(TowerStats.resolve(mid).trueDamage < 1.0)

        val maxed = SaveData().apply {
            workshop[u.saveKey] = 50
            enhancement = Enhancement.ENHANCEMENT_CAP
            research[ResearchProject.EMBERFORGE_EXT.saveKey] = EmberforgeLabs.lineLevels(EmberforgeUpgrade.EMBERFORGE)
        }
        assertEquals(maxEnh, Enhancement.multiplier(maxed), 1e-12)
        assertEquals(1.0, TowerStats.resolve(maxed).trueDamage, 1e-12)
        // Other stats still use the full Emberforge multiplier (damage is not the ×2 map).
        assertEquals(maxEnh, TowerStats.resolve(maxed).enhancement, 1e-12)
    }

    @Test fun shopDisplayUsesOneDecimalPercent() {
        assertEquals("0.0%", u.format(0))
        assertEquals("1.0%", u.format(1))
        assertEquals("10.0%", u.format(10))
        assertEquals("25.0%", u.format(25))
        assertEquals("50.0%", u.format(50))
        val mid = Enhancement.multiplier(100)
        assertEquals("72.5%", u.formatEnhanced(50, mid, showBase = false))
        assertEquals("36.3%", u.formatEnhanced(25, mid, showBase = false))
        assertEquals("100.0%", u.formatEnhanced(50, maxEnh, showBase = false))
        assertEquals("98.0%", u.formatEnhanced(49, maxEnh, showBase = false))
        assertEquals("2.0%", u.formatEnhanced(1, maxEnh, showBase = false))
    }

    @Test fun trueDamageResearchIsRetiredAndDoesNotRaiseTheCap() {
        assertTrue(ResearchProject.TRUE_DAMAGE_EXT.isRetired)
        val s = SaveData().apply {
            ember = 1e12
            research[ResearchProject.TRUE_DAMAGE_EXT.saveKey] = WorkshopLabs.lineLevels(u)
            workshop[u.saveKey] = 80 // leftover levels from when the Research Bay line still raised the cap
        }
        assertEquals(0, WorkshopLabs.extraLevels(u, s))
        assertEquals(u.maxLevel, WorkshopLabs.effectiveMax(u, s))
        assertEquals(0.50, u.value(80), 0.0)
        assertEquals(0.50, u.value(110), 0.0)
        assertEquals(0.50, TowerStats.resolve(s).trueDamage, 1e-12)
        assertFalse(Workshop.canBuy(u, s, bypass = true))
        assertEquals(1e12, s.ember, 0.0) // no refund
        assertEquals(WorkshopLabs.lineLevels(u), s.level(ResearchProject.TRUE_DAMAGE_EXT)) // kept in the save
        assertTrue(ResearchBay(s).start(ResearchProject.TRUE_DAMAGE_EXT) is ResearchBay.StartResult.Blocked)

        val inflight = SaveData().apply {
            ember = 50_000.0
            research[ResearchProject.TRUE_DAMAGE_EXT.saveKey] = 4
            activeResearch += ActiveResearch(ResearchProject.TRUE_DAMAGE_EXT, 5, 10, 20)
        }
        SaveMigrations.clampResearch(inflight)
        assertEquals(4, inflight.level(ResearchProject.TRUE_DAMAGE_EXT))
        assertTrue(inflight.activeResearch.none { it.project == ResearchProject.TRUE_DAMAGE_EXT })
        assertEquals(50_000.0, inflight.ember, 0.0) // in-flight timer dropped, no refund
    }
}
