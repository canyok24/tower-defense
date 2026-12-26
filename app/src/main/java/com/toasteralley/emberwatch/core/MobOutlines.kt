package com.toasteralley.emberwatch.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private typealias Pts = List<Pair<Double, Double>>

/**
 * Closed outline geometry for the 20 mob shapes. Pure Kotlin (no Android types) so it is unit-testable.
 * Every outline is a straight-edged, symmetrical polygon (no sampled curves) stored as contours of
 * x0, y0, x1, y1, ... in unit space (y down, like the canvas). Every shape is scaled so its farthest vertex
 * is exactly 1.0 from the origin, so every mob fills its hitbox radius the same way, and every directional shape
 * points down (+y): [com.toasteralley.emberwatch.game.ShapeRenderer] rotates +y toward the tower. Shapes
 * with two or more contours (nested polygons, the elite's double-outline octagon) are drawn as separate outlines.
 */
object MobOutlines {
    private val cache = HashMap<MobShape, List<FloatArray>>()

    /** Normalised closed contours for [shape]. */
    fun contours(shape: MobShape): List<FloatArray> = synchronized(cache) { cache.getOrPut(shape) { normalise(build(shape)) } }

    private fun build(s: MobShape): List<Pts> = when (s) {
        // Common: minimal faceted bars.
        MobShape.ELLIPSE -> listOf(circle())   // Trooper: a round outline (Dec 26, 2026 roster)
        MobShape.ROUNDED_RECT -> listOf(poly(-1.0, -.5, 1.0, -.5, .56, .5, -.56, .5))
        MobShape.PARALLELOGRAM -> listOf(poly(-.55, -.55, 1.0, -.55, .55, .55, -1.0, .55))
        // Mid: regular polygons, point (or flat edge) toward the tower, plus an elongated hexagon.
        MobShape.PENTAGON -> listOf(regular(5, 90.0))
        MobShape.HEXAGON -> listOf(regular(6, 0.0))
        MobShape.TRAPEZOID -> listOf(regular(7, 90.0))
        MobShape.RING -> listOf(regular(8, 22.5))
        MobShape.CRESCENT -> listOf(poly(0.0, 1.0, -.62, .5, -.62, -.5, 0.0, -1.0, .62, -.5, .62, .5))
        // Dangerous: sharp tactical geometry.
        MobShape.HEPTAGON -> listOf(star(4, .36))
        MobShape.OCTAGON -> listOf(star(6, .55))
        MobShape.CHEVRON -> boxCentred(listOf(chevron()))
        MobShape.ARROWHEAD -> boxCentred(listOf(poly(0.0, 1.0, .72, -.9, 0.0, -.42, -.72, -.9)))
        MobShape.CROSS -> listOf(chamferedCross())
        // Boss-level: layered concentric geometry.
        MobShape.NONAGON -> listOf(regular(9, 90.0))
        MobShape.DECAGON -> listOf(regular(10, 0.0))
        MobShape.STAR -> nested(regular(8, 22.5), .5)
        MobShape.CLOVER -> nested(regular(5, 90.0), .48)
        MobShape.HEART -> nested(regular(6, 0.0), .5)
        // Elite: double-outline octagon (a second octagon rim tucked inside). Boss: a plain hollow regular octagon outline (1.3.45), nothing inside.
        MobShape.YIN_YANG -> nested(regular(8, 22.5), 0.78)
        MobShape.SPIRAL -> nested(regular(8, 22.5), 0.78)   // Boss: double octagon, inner rim at 78% (Dec 26, 2026 roster)
        // Hollow Eye: a sharp pointed lens (vesica of straight edges), point toward the tower. The slit inside is drawn
        // separately by ShapeRenderer because it opens as the eye charges.
        MobShape.HOLLOW_EYE -> listOf(poly(0.0, 1.0, .42, .55, .62, 0.0, .42, -.55, 0.0, -1.0, -.42, -.55, -.62, 0.0, -.42, .55))
    }

    private fun poly(vararg v: Double): Pts = (0 until v.size / 2).map { v[it * 2] to v[it * 2 + 1] }

    private fun regular(n: Int, startDeg: Double): Pts = (0 until n).map {
        val a = Math.toRadians(startDeg + 360.0 * it / n); cos(a) to sin(a)
    }

    private fun star(n: Int, inner: Double): Pts = (0 until 2 * n).map {
        val r = if (it % 2 == 0) 1.0 else inner
        val a = Math.toRadians(-90.0 + 180.0 * it / n); r * cos(a) to r * sin(a)
    }

    private fun nested(outer: Pts, k: Double): List<Pts> = listOf(outer, outer.map { it.first * k to it.second * k })

    /** Trooper: a round outline sampled with 20 straight edges (reads as a circle at mob size). */
    private fun circle(): Pts = regular(20, 90.0)

    private fun chamferedBar(): Pts {
        val hw = 1.0; val hh = .5; val c = .27
        return poly(-hw + c, -hh, hw - c, -hh, hw, -hh + c, hw, hh - c, hw - c, hh, -hw + c, hh, -hw, hh - c, -hw, -hh + c)
    }

    /** A bold V-shaped band pointing down. */
    private fun chevron(): Pts = poly(-1.0, -.35, 0.0, .35, 1.0, -.35, 1.0, -.85, 0.0, -.15, -1.0, -.85)

    private fun chamferedCross(): Pts {
        val c = .32; val ch = .15
        return poly(
            -c, -1 + ch, -c + ch, -1.0, c - ch, -1.0, c, -1 + ch, c, -c,
            1 - ch, -c, 1.0, -c + ch, 1.0, c - ch, 1 - ch, c, c, c,
            c, 1 - ch, c - ch, 1.0, -c + ch, 1.0, -c, 1 - ch, -c, c,
            -1 + ch, c, -1.0, c - ch, -1.0, -c + ch, -1 + ch, -c, -c, -c,
        )
    }

    /** Centres a shape vertically on its bounding box (regular polygons and stars keep their own centre). */
    private fun boxCentred(shapes: List<Pts>): List<Pts> {
        var y0 = Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for (s in shapes) for ((_, y) in s) { y0 = min(y0, y); y1 = max(y1, y) }
        val cy = (y0 + y1) / 2
        return shapes.map { s -> s.map { it.first to it.second - cy } }
    }

    private fun normalise(shapes: List<Pts>): List<FloatArray> {
        var reach = 0.0
        for (s in shapes) for ((x, y) in s) reach = max(reach, hypot(x, y))
        val k = 1.0 / reach
        return shapes.map { s ->
            FloatArray(s.size * 2).also { out -> s.forEachIndexed { i, (x, y) -> out[i * 2] = (x * k).toFloat(); out[i * 2 + 1] = (y * k).toFloat() } }
        }
    }

    /** Signed-area magnitude of a contour (for tests: a real outline has area). */
    fun area(c: FloatArray): Float {
        var a = 0f
        val n = c.size / 2
        for (i in 0 until n) { val j = (i + 1) % n; a += c[i * 2] * c[j * 2 + 1] - c[j * 2] * c[i * 2 + 1] }
        return abs(a) / 2
    }

}
