package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.30: Workshop True Damage is spread across all 50 levels so that
 * L50 × a fully researched Emberforge multiplier is exactly 100%.
 */
class TrueDamageCurveTest {
    private val u = Upgrade.TRUE_DAMAGE
    private val maxEnh = Enhancement.maxMultiplier()
    private fun live(l: Int, enh: Double = maxEnh) =
        (u.value(l) * enh).coerceAtMost(EnhancementCaps.TRUE_DAMAGE)

    @Test fun maxEmberforgeIsDerivedFromTheCapAndResearchLines() {
        assertTrue(maxEnh.isFinite() && maxEnh > 1.0)
        assertEquals(
            Enhancement.multiplier(Enhancement.ENHANCEMENT_CAP) * EmberforgeLabs.maxMultiplierBonus(),
            maxEnh,
            0.0,
        )
        // Current numbers: Emberforge L1000 = ×100, research line at 100 = ×1.50.
        assertEquals(150.0, maxEnh, 1e-9)
    }

    @Test fun workshopLevelFiftyTimesMaxEmberforgeIsExactlyOneHundredPercent() {
        assertEquals(1.0, live(u.maxLevel), 1e-12)
        assertTrue("L49 must sit under the clamp", live(u.maxLevel - 1) < 1.0)
        var prev = -1.0
        for (l in 0..u.maxLevel) {
            val v = live(l)
            assertTrue("L$l should rise (was $prev, now $v)", v > prev)
            prev = v
        }
    }

    @Test fun baseIsLevelOverFiftyTimesMaxEmberforge() {
        for (l in 0..u.maxLevel) {
            assertEquals(
                "L$l",
                l / (u.maxLevel * maxEnh),
                u.value(l),
                1e-15,
            )
        }
    }

    @Test fun shopDisplayKeepsSmallPercentsReadable() {
        assertEquals("0.0%", u.format(0))
        assertEquals("0.013%", u.format(1))
        assertEquals("0.13%", u.format(10))
        assertEquals("0.33%", u.format(25))
        assertEquals("0.67%", u.format(50))
        val mid = Enhancement.multiplier(100)
        assertEquals("6.4%", u.formatEnhanced(50, mid, showBase = false))
        assertEquals("100.0%", u.formatEnhanced(50, maxEnh, showBase = false))
        assertEquals("98.0%", u.formatEnhanced(49, maxEnh, showBase = false))
        assertEquals("2.0%", u.formatEnhanced(1, maxEnh, showBase = false))
    }
}
