package com.toasteralley.emberwatch.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

private typealias Pts = List<Pair<Double, Double>>

/**
 * Closed outline geometry for the 20 mob shapes, keyed by their number on the approved 50-shape
 * reference sheet. Pure Kotlin (no Android types) so it is unit-testable. Every contour is a closed
 * polyline stored as x0, y0, x1, y1, ... in unit space (y down, like the canvas): the shape is centred
 * on its bounding box, its longest side is 2 (so a hitbox radius of 1 touches it), and nothing sticks out
 * further than [MAX_REACH] from the centre. Curves are sampled finely enough that round joins read
 * as smooth at mob size. Shapes with two contours (rings, nested polygons) are drawn as two outlines.
 */
object MobOutlines {
    const val MAX_REACH = 1.2f

    private val cache = HashMap<Int, List<FloatArray>>()

    /** Normalised closed contours for sheet shape [sheetNo]. */
    fun contours(sheetNo: Int): List<FloatArray> = synchronized(cache) { cache.getOrPut(sheetNo) { normalise(build(sheetNo)) } }

    fun contours(shape: MobShape): List<FloatArray> = contours(shape.sheetNo)

    private fun build(no: Int): List<Pts> = when (no) {
        2 -> listOf(ellipse(1.0, 0.68))
        37 -> listOf(rrect(1.0, 0.55, 0.55))
        19 -> listOf(poly(-.6, -.7, 1.0, -.7, .6, .7, -1.0, .7))
        12 -> listOf(regular(5, -90.0))
        14 -> listOf(regular(6, -90.0))
        20 -> listOf(poly(-.55, -.7, .55, -.7, 1.0, .7, -1.0, .7))
        39 -> listOf(ellipse(1.0, 1.0), ellipse(.55, .55))
        15 -> listOf(regular(7, -90.0))
        // Shield, point down.
        26 -> listOf(poly(-.8, -.85, .8, -.85, .8, .1, 0.0, .95, -.8, .1))
        // Chevron and dart point down: mobs charge the tower from above.
        25 -> listOf(flipY(poly(-.9, .55, 0.0, -.35, .9, .55, .9, .05, 0.0, -.85, -.9, .05)))
        23 -> listOf(flipY(poly(0.0, -1.0, .75, .85, 0.0, .35, -.75, .85)))
        32 -> listOf(plus())
        17 -> listOf(regular(9, -90.0))
        41 -> listOf(regular(6, 0.0), regular(6, 0.0).map { it.first * .42 to it.second * .42 })
        28 -> listOf(star(5, .42))
        42 -> listOf(regular(5, -90.0), regular(5, -90.0).map { it.first * .45 to it.second * .45 })
        44 -> listOf(heart())
        40 -> listOf(ellipse(1.0, 1.0), poly(-.42, -.42, .42, -.42, .42, .42, -.42, .42))
        31 -> listOf(star(8, .62))
        36 -> listOf(crescent())
        else -> throw IllegalArgumentException("no mob outline for sheet shape $no")
    }

    private fun poly(vararg v: Double): Pts = (0 until v.size / 2).map { v[it * 2] to v[it * 2 + 1] }
    private fun flipY(p: Pts): Pts = p.map { it.first to -it.second }

    private fun regular(n: Int, startDeg: Double): Pts = (0 until n).map {
        val a = Math.toRadians(startDeg + 360.0 * it / n); cos(a) to sin(a)
    }

    private fun ellipse(rx: Double, ry: Double, n: Int = 120): Pts = (0 until n).map {
        val a = 2 * PI * it / n; rx * cos(a) to ry * sin(a)
    }

    private fun star(n: Int, inner: Double): Pts = (0 until 2 * n).map {
        val r = if (it % 2 == 0) 1.0 else inner
        val a = Math.toRadians(-90.0 + 180.0 * it / n); r * cos(a) to r * sin(a)
    }

    private fun arc(cx: Double, cy: Double, r: Double, a0: Double, a1: Double, n: Int): Pts = (0..n).map {
        val a = Math.toRadians(a0 + (a1 - a0) * it / n); (cx + r * cos(a)) to (cy + r * sin(a))
    }

    private fun rrect(hw: Double, hh: Double, r: Double, n: Int = 24): Pts {
        val out = ArrayList<Pair<Double, Double>>()
        for ((cx, cy, a0) in listOf(Triple(hw - r, hh - r, 0.0), Triple(-(hw - r), hh - r, 90.0), Triple(-(hw - r), -(hh - r), 180.0), Triple(hw - r, -(hh - r), 270.0)))
            out += arc(cx, cy, r, a0, a0 + 90, n)
        return out
    }

    private fun plus(): Pts {
        val c = .34
        return poly(-c, -1.0, c, -1.0, c, -c, 1.0, -c, 1.0, c, c, c, c, 1.0, -c, 1.0, -c, c, -1.0, c, -1.0, -c, -c, -c)
    }

    private fun heart(): Pts = (0 until 160).map {
        val t = 2 * PI * it / 160
        val x = 16 * sin(t).let { s -> s * s * s }
        val y = -(13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t))
        x / 17 to y / 17 + .05
    }

    /** A crescent: a unit disc with an offset disc bitten out of it. */
    private fun crescent(): Pts {
        val r1 = 1.0; val r2 = .82; val d = .42
        val xi = (d * d + r1 * r1 - r2 * r2) / (2 * d)
        val yi = sqrt(r1 * r1 - xi * xi)
        val outBot = Math.toDegrees(atan2(yi, xi)); val outTop = Math.toDegrees(atan2(-yi, xi))
        val inBot = Math.toDegrees(atan2(yi, xi - d)); val inTop = Math.toDegrees(atan2(-yi, xi - d))
        return arc(0.0, 0.0, r1, outBot, outTop + 360, 120) + arc(d, 0.0, r2, inTop + 360, inBot, 90)
    }

    private fun normalise(shapes: List<Pts>): List<FloatArray> {
        var x0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE; var y0 = Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for (s in shapes) for ((x, y) in s) { x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y) }
        val cx = (x0 + x1) / 2; val cy = (y0 + y1) / 2
        var k = 2.0 / max(x1 - x0, y1 - y0)
        var reach = 0.0
        for (s in shapes) for ((x, y) in s) reach = max(reach, hypot((x - cx) * k, (y - cy) * k))
        if (reach > MAX_REACH) k *= MAX_REACH / reach
        return shapes.map { s ->
            FloatArray(s.size * 2).also { out ->
                s.forEachIndexed { i, (x, y) -> out[i * 2] = ((x - cx) * k).toFloat(); out[i * 2 + 1] = ((y - cy) * k).toFloat() }
            }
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
