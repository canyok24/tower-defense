package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** 1.3.40: every mob shape has its own vivid, saturated, luminous neon colour. */
class MobPaletteTest {
    private fun r(c: Int) = (c shr 16) and 0xFF
    private fun g(c: Int) = (c shr 8) and 0xFF
    private fun b(c: Int) = c and 0xFF
    private fun sat(c: Int): Double { val mx = maxOf(r(c), g(c), b(c)); val mn = minOf(r(c), g(c), b(c)); return (mx - mn).toDouble() / mx }
    private fun hue(c: Int): Double {
        val rf = r(c) / 255.0; val gf = g(c) / 255.0; val bf = b(c) / 255.0
        val mx = maxOf(rf, gf, bf); val d = mx - minOf(rf, gf, bf)
        val h = when (mx) { rf -> ((gf - bf) / d) % 6; gf -> (bf - rf) / d + 2; else -> (rf - gf) / d + 4 }
        return (h * 60 + 360) % 360
    }

    @Test fun allTwentyOneShapesHaveAColour() {
        assertEquals(21, MobPalette.COLORS.size)
        assertEquals(21, MobShape.entries.map { MobPalette.of(it) }.toSet().size)   // all distinct
    }

    @Test fun everyColourIsVividSaturatedAndLuminous() {
        for (s in MobShape.entries) {
            val c = MobPalette.of(s)
            assertEquals(0xFF, (c ushr 24) and 0xFF)
            assertTrue(s.label + " saturation " + sat(c), sat(c) >= 0.85)
            assertTrue(s.label + " brightness", maxOf(r(c), g(c), b(c)) == 255)
        }
    }

    @Test fun huesAreWellSeparatedAndRankedByTier() {
        val hues = MobShape.RANKED.map { hue(MobPalette.of(it)) }
        for (i in hues.indices) for (j in i + 1 until hues.size) {
            val d = abs(hues[i] - hues[j]).let { minOf(it, 360 - it) }
            assertTrue("${MobShape.RANKED[i].label} vs ${MobShape.RANKED[j].label}: $d deg", d >= 10)
        }
        // Dec 26, 2026 roster colours: Trooper yellow, Cleric green, Sniper crimson, each roster mob its own hue.
        fun hueOf(s: MobShape) = hue(MobPalette.of(s))
        assertTrue("Trooper yellow", hueOf(MobShape.ELLIPSE) in 45.0..65.0)
        assertTrue("Cleric green", hueOf(MobShape.ARROWHEAD) in 90.0..150.0)
        assertTrue("Sniper crimson", hueOf(MobShape.CRESCENT) > 340 || hueOf(MobShape.CRESCENT) < 5)
        assertTrue(hueOf(MobShape.SPIRAL) < 10 || hueOf(MobShape.SPIRAL) > 350)   // boss: red
    }

    @Test fun specularTintIsNearWhiteAndBrighterThanTheColour() {
        for (s in MobShape.entries) {
            val c = MobPalette.of(s); val sp = MobPalette.specular(c)
            assertTrue(minOf(r(sp), g(sp), b(sp)) >= 190)
            assertTrue(r(sp) >= r(c) && g(sp) >= g(c) && b(sp) >= b(c))
        }
    }
}
