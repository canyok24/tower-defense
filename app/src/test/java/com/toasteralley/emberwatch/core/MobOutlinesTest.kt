package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** Geometry of the 20 hollow mob outlines (pure Kotlin, no Android). */
class MobOutlinesTest {
    private fun xs(c: FloatArray) = c.filterIndexed { i, _ -> i % 2 == 0 }
    private fun ys(c: FloatArray) = c.filterIndexed { i, _ -> i % 2 == 1 }
    private fun reach(c: FloatArray) = (0 until c.size / 2).maxOf { hypot(c[it * 2], c[it * 2 + 1]) }

    @Test fun everyShapeHasClosedNormalisedOutlines() {
        for (s in MobShape.entries) {
            val contours = MobOutlines.contours(s)
            assertTrue(s.label + " has no contour", contours.isNotEmpty())
            var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (c in contours) {
                assertTrue(s.label + ": at least a triangle", c.size >= 6 && c.size % 2 == 0)
                assertTrue(s.label + ": real outline area", MobOutlines.area(c) > 0.02f)
                assertTrue(s.label + ": finite", c.all { it.isFinite() })
                assertTrue(s.label + " reaches " + reach(c), reach(c) <= MobOutlines.MAX_REACH + 1e-4f)
                minX = minOf(minX, xs(c).min()); maxX = maxOf(maxX, xs(c).max())
                minY = minOf(minY, ys(c).min()); maxY = maxOf(maxY, ys(c).max())
            }
            // Longest side is 2 (a radius-1 hitbox touches it), unless the reach cap shrank it a little (crosses, stars).
            val longest = max(maxX - minX, maxY - minY)
            assertTrue(s.label + " longest side " + longest, longest in 1.6f..2.0001f)
        }
    }

    @Test fun nestedShapesHaveTwoOutlinesAndTheRestOne() {
        val nested = setOf(39, 40, 41, 42)   // double ring, ring + square, nested hexagons, nested pentagons
        for (s in MobShape.entries) assertEquals(s.label, if (s.sheetNo in nested) 2 else 1, MobOutlines.contours(s).size)
        for (s in MobShape.entries.filter { it.sheetNo in nested }) {
            val sorted = MobOutlines.contours(s).sortedByDescending { MobOutlines.area(it) }
            // The inner outline sits well inside the outer one, leaving room for a bold stroke between them.
            assertTrue(s.label, reach(sorted[1]) < reach(sorted[0]) * 0.62f)
        }
    }

    @Test fun everyShapeLooksDifferent() {
        // Outline count, total area and aspect ratio form a cheap signature: no two mob shapes share one.
        val sigs = MobShape.entries.map { s ->
            val cs = MobOutlines.contours(s)
            val w = cs.maxOf { xs(it).max() } - cs.minOf { xs(it).min() }
            val h = cs.maxOf { ys(it).max() } - cs.minOf { ys(it).min() }
            Triple(cs.size, (cs.sumOf { MobOutlines.area(it).toDouble() } * 20).toInt(), (w / h * 20).toInt())
        }
        assertEquals(sigs.size, sigs.toSet().size)
    }

    @Test fun dartAndChevronPointDownTowardTheTower() {
        for (no in listOf(23, 25)) {
            val c = MobOutlines.contours(no).single()
            val tipY = ys(c).max()
            // The lowest point (largest y) is a single sharp tip centred on x = 0.
            val tip = (0 until c.size / 2).filter { abs(c[it * 2 + 1] - tipY) < 1e-4f }
            assertEquals(no.toString(), 1, tip.size)
            assertEquals(no.toString(), 0f, c[tip.single() * 2], 1e-3f)
        }
    }
}
