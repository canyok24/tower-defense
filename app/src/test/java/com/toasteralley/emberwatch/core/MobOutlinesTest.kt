package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt

/** Geometry of the 20 hollow mob outlines (pure Kotlin, no Android). */
class MobOutlinesTest {
    private fun xs(c: FloatArray) = c.filterIndexed { i, _ -> i % 2 == 0 }
    private fun ys(c: FloatArray) = c.filterIndexed { i, _ -> i % 2 == 1 }
    private fun n(c: FloatArray) = c.size / 2
    private fun reach(c: FloatArray) = (0 until n(c)).maxOf { hypot(c[it * 2], c[it * 2 + 1]) }
    private fun pts(c: FloatArray) = (0 until n(c)).map { c[it * 2] to c[it * 2 + 1] }
    private fun has(c: FloatArray, x: Float, y: Float) = pts(c).any { abs(it.first - x) < 1e-3f && abs(it.second - y) < 1e-3f }

    @Test fun everyShapeIsAConsistentlySizedPolygon() {
        for (s in MobShape.entries) {
            val contours = MobOutlines.contours(s)
            assertTrue(s.label + " has no contour", contours.isNotEmpty())
            for (c in contours) {
                assertTrue(s.label + ": a real polygon", n(c) in 4..20)    // straight edges only: no sampled curves
                assertTrue(s.label + ": real outline area", MobOutlines.area(c) > 0.05f)
                assertTrue(s.label + ": finite", c.all { it.isFinite() })
                assertTrue(s.label + " reaches " + reach(c), reach(c) <= 1.0001f)
            }
            // Consistent sizing: the farthest vertex of every shape is exactly on the unit (hitbox) circle.
            assertEquals(s.label, 1f, contours.maxOf { reach(it) }, 1e-3f)
        }
    }

    @Test fun everyOutlineIsSymmetrical() {
        for (s in MobShape.entries) for (c in MobOutlines.contours(s)) {
            val mirror = pts(c).all { (x, y) -> has(c, -x, y) }
            val half = pts(c).all { (x, y) -> has(c, -x, -y) }
            assertTrue(s.label + " is neither mirror- nor point-symmetric", mirror || half)
        }
    }

    @Test fun nestedShapesKeepAClearGapBetweenOutlines() {
        val multi = mapOf("Nested octagons" to 2, "Nested pentagons" to 2, "Nested hexagons" to 2,
            "Double octagon" to 2)
        for (s in MobShape.entries) assertEquals(s.label, multi[s.label] ?: 1, MobOutlines.contours(s).size)
        for (label in listOf("Nested octagons", "Nested pentagons", "Nested hexagons")) {
            val s = MobShape.entries.first { it.label == label }
            val sorted = MobOutlines.contours(s).sortedByDescending { MobOutlines.area(it) }
            // The inner outline sits well inside the outer one, leaving room for the line and its halo.
            assertTrue(label, reach(sorted[1]) < reach(sorted[0]) * 0.65f)
        }
    }

    @Test fun everyShapeLooksDifferent() {
        // Outline count, vertex count, area and aspect ratio form a cheap signature: no two mobs share one.
        val sigs = MobShape.entries.map { s ->
            val cs = MobOutlines.contours(s)
            val w = cs.maxOf { xs(it).max() } - cs.minOf { xs(it).min() }
            val h = cs.maxOf { ys(it).max() } - cs.minOf { ys(it).min() }
            // plus the closest an edge comes to the centre (tells a self-crossing star polygon from a convex polygon)
            listOf(cs.size, cs.sumOf { n(it) }, (cs.sumOf { MobOutlines.area(it).toDouble() } * 20).toInt(), (w / h * 20).toInt(),
                (cs.minOf { edgeReach(it) } * 20).toInt())
        }
        // 1.3.45: the boss is a plain regular octagon, the same outline as the mid-rank "Octagon"; the two are told
        // apart by the boss's size (about 0.66x the tower), crimson colour and heavier line.
        val dup = MobShape.entries.groupBy { sigs[it.ordinal] }.values.filter { it.size > 1 }.map { it.toSet() }
        assertTrue("unexpected look-alikes: " + dup, dup.all { it == setOf(MobShape.RING, MobShape.SPIRAL) })
        assertEquals(sigs.size - 1, sigs.toSet().size)
    }

    /** Smallest distance from the origin to any edge of contour c. */
    private fun edgeReach(c: FloatArray): Float = (0 until n(c)).minOf { i ->
        val j = (i + 1) % n(c)
        val ax = c[i * 2]; val ay = c[i * 2 + 1]; val dx = c[j * 2] - ax; val dy = c[j * 2 + 1] - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0f) 0f else (-(ax * dx + ay * dy) / len2).coerceIn(0f, 1f)
        hypot(ax + t * dx, ay + t * dy)
    }

    @Test fun bossIsASingleHollowRegularOctagonOutline() {
        assertEquals("Boss octagon", MobShape.SPIRAL.label)
        val cs = MobOutlines.contours(MobShape.SPIRAL)
        // One contour only: a plain octagon, nothing drawn inside.
        assertEquals(1, cs.size)
        val c = cs.single()
        assertEquals("8 corners", 8, n(c))
        val p = pts(c)
        // All 8 corners sit on one circle, evenly spaced every 45 degrees.
        for ((x, y) in p) assertEquals(1f, hypot(x, y), 1e-3f)
        val angles = p.map { (x, y) -> (Math.toDegrees(kotlin.math.atan2(y.toDouble(), x.toDouble())) + 360.0) % 360.0 }.sorted()
        for (i in angles.indices) assertEquals(45.0, (angles[(i + 1) % 8] - angles[i] + 360.0) % 360.0, 0.01)
        // Regular: every side has the same length.
        val sides = (0 until 8).map { side(c, it) }
        assertEquals(sides.max(), sides.min(), 1e-3f)
        // Convex and not self-crossing: each consecutive step joins neighbouring corners (45 degrees apart),
        // so no edge passes near the centre.
        for (i in 0 until 8) {
            val (x0, y0) = p[i]; val (x1, y1) = p[(i + 1) % 8]
            val d = abs(Math.toDegrees(kotlin.math.atan2(y1.toDouble(), x1.toDouble()) - kotlin.math.atan2(y0.toDouble(), x0.toDouble())))
            assertEquals(45.0, minOf(d, 360.0 - d), 0.01)
        }
        assertTrue("edges stay far from the centre", edgeReach(c) > 0.9f)
        // A flat edge faces down (+y, toward the tower) and one faces up.
        assertTrue(has(c, kotlin.math.cos(Math.toRadians(67.5)).toFloat(), kotlin.math.sin(Math.toRadians(67.5)).toFloat()))
        assertEquals(kotlin.math.cos(Math.toRadians(22.5)).toFloat(), ys(c).max(), 1e-3f)
    }

    @Test fun rareEliteIsADoubleOutlineOctagon() {
        assertEquals("Double octagon", MobShape.YIN_YANG.label)
        val cs = MobOutlines.contours(MobShape.YIN_YANG)
        // Two contours, both regular octagons (8 corners each): no star inside any more.
        assertEquals(2, cs.size)
        val sorted = cs.sortedByDescending { MobOutlines.area(it) }
        for (c in sorted) {
            assertEquals("8 corners", 8, n(c))
            for ((x, y) in pts(c)) assertEquals(reach(c), hypot(x, y), 1e-3f)
            val sides = (0 until 8).map { side(c, it) }
            assertEquals(sides.max(), sides.min(), 1e-3f)
            assertTrue("convex octagon, not a star", edgeReach(c) > 0.9f * reach(c))
        }
        assertEquals(1f, reach(sorted[0]), 1e-3f)
        // The inner rim is tucked just inside the outer one (0.78x), a clear double rim...
        assertEquals(0.78f, reach(sorted[1]) / reach(sorted[0]), 1e-3f)
        // ...aligned with the outer octagon, and clearly distinct from the looser 0.5x Nested octagons.
        for ((x, y) in pts(sorted[0])) assertTrue(has(sorted[1], x * 0.78f, y * 0.78f))
        val nestedOct = MobOutlines.contours(MobShape.STAR).sortedByDescending { MobOutlines.area(it) }
        assertEquals(0.5f, reach(nestedOct[1]) / reach(nestedOct[0]), 1e-3f)
        // The boss stays a single plain octagon outline.
        assertEquals(1, MobOutlines.contours(MobShape.SPIRAL).size)
    }

    @Test fun doubleOctagonKeepsAVisibleGapBetweenItsTwoRims() {
        val sorted = MobOutlines.contours(MobShape.YIN_YANG).sortedByDescending { MobOutlines.area(it) }
        assertEquals(2, sorted.size)
        // Closer than the nested boss-level shapes, but still a visible gap between the two rims.
        val gap = reach(sorted[0]) - reach(sorted[1])
        assertTrue("gap " + gap, gap > 0.15f && gap < 0.35f)
    }

    private fun side(c: FloatArray, i: Int): Float { val j = (i + 1) % n(c); return hypot(c[j * 2] - c[i * 2], c[j * 2 + 1] - c[i * 2 + 1]) }

    @Test fun noMobIsACircleSquareDiamondOrTriangle() {
        for (s in MobShape.entries) for (c in MobOutlines.contours(s)) {
            assertTrue(s.label + ": triangles are banned", n(c) >= 4)
            if (n(c) == 4) {
                // four equal sides = square or diamond (rhombus)
                val sides = (0 until 4).map { side(c, it) }
                assertTrue(s.label + ": rhombus / square banned", sides.max() - sides.min() > 0.05f * sides.max())
            }
        }
        // A polygon with many sides is only allowed if it is clearly not round (stars and the cross), so nothing reads as a circle.
        for (s in MobShape.entries) for (c in MobOutlines.contours(s)) if (n(c) > 10) {
            val radii = (0 until n(c)).map { hypot(c[it * 2], c[it * 2 + 1]) }
            assertTrue(s.label, radii.min() < 0.8f * radii.max())
        }
    }

    @Test fun directionalShapesPointDownTowardTheTower() {
        // The unit shape's front is +y; the renderer turns +y toward the tower. Each of these has one sharpest, lowest vertex on x = 0.
        for (label in listOf("Dart", "Chevron", "Pentagon", "Heptagon", "Nonagon", "Elongated hexagon", "Four-point star", "Six-point star", "Nested pentagons")) {
            val s = MobShape.entries.first { it.label == label }
            val outer = MobOutlines.contours(s).maxByOrNull { MobOutlines.area(it) } ?: error(label)
            val tipY = ys(outer).max()
            val tips = (0 until n(outer)).filter { abs(outer[it * 2 + 1] - tipY) < 1e-4f }
            assertEquals(label, 1, tips.size)
            assertEquals(label, 0f, outer[tips.single() * 2], 1e-3f)
        }
    }
}
