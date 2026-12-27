package com.toasteralley.emberwatch.game

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import com.toasteralley.emberwatch.core.MobLook
import com.toasteralley.emberwatch.core.MobOutlines
import com.toasteralley.emberwatch.core.MobPalette
import com.toasteralley.emberwatch.core.MobShape

/**
 * Draws mobs as hollow, razor-sharp, glowing neon outlines in each shape's own vivid colour ([MobPalette]). The
 * closed polygons come from [MobOutlines] and are turned into unit-size Paths once per shape; each draw transforms them
 * once into reused scratch paths (so stroke widths stay in pixels) and strokes them four times, back to front:
 *
 *  1. a wide, soft outer glow (round joins, about 22% alpha of the mob colour),
 *  2. a tighter mid glow (about 47% alpha),
 *  3. the crisp, fully saturated mitred core line,
 *  4. a thin bright near-white specular hairline down the middle of that line, so the outline itself looks shiny.
 *
 * Plain multi-pass strokes (no BlurMaskFilter, no hardware-layer tricks) render identically on a device and in
 * Robolectric. Nothing is ever filled, so the inside of every mob stays black.
 *
 * Every mob is rotated to face the tower, so directional shapes point at it and the whole wave reads as one disciplined
 * formation. A unit shape points down (+y).
 */
class ShapeRenderer(strokePx: Float) {
    private val baseStroke = strokePx
    private val unit: Array<Array<Path>> = Array(MobShape.entries.size) { i ->
        MobOutlines.contours(MobShape.entries[i]).map { buildPath(it) }.toTypedArray()
    }
    private val work: Array<Array<Path>> = Array(MobShape.entries.size) { i -> Array(unit[i].size) { Path() } }
    private val matrix = Matrix()

    private val outerGlow = glowPaint(strokePx * OUTER_WIDTH, OUTER_ALPHA)
    private val midGlow = glowPaint(strokePx * MID_WIDTH, MID_ALPHA)
    private val core = corePaint(strokePx * CORE_WIDTH)
    private val spec = corePaint(strokePx * SPEC_WIDTH)
    private val halo = glowPaint(strokePx * HALO_WIDTH, HALO_ALPHA)
    private val tube = corePaint(strokePx * TUBE_WIDTH)

    private val bossOuter = glowPaint(strokePx * BOSS_STROKE * OUTER_WIDTH, OUTER_ALPHA)
    private val bossMid = glowPaint(strokePx * BOSS_STROKE * MID_WIDTH, MID_ALPHA)
    private val bossCore = corePaint(strokePx * BOSS_STROKE * CORE_WIDTH)
    private val bossSpec = corePaint(strokePx * BOSS_STROKE * SPEC_WIDTH)
    private val bossHalo = glowPaint(strokePx * BOSS_STROKE * HALO_WIDTH, HALO_ALPHA)
    private val bossTube = corePaint(strokePx * BOSS_STROKE * TUBE_WIDTH)

    private fun glowPaint(w: Float, alpha: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = w; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        this.alpha = alpha
    }

    private fun corePaint(w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = w
        strokeJoin = Paint.Join.MITER; strokeMiter = MITER_LIMIT; strokeCap = Paint.Cap.BUTT
    }

    /**
     * A normal mob: [MobLook.shape] in its [MobPalette] colour facing the tower at [headingRad] (the angle, in canvas
     * radians, from the mob to the tower; see [headingTo]). A hit flashes the core line white-hot.
     */
    fun draw(c: Canvas, look: MobLook, cx: Float, cy: Float, radiusPx: Float, headingRad: Float, flash: Boolean) {
        draw(c, look, cx, cy, radiusPx, headingRad, flash, 0f, false)
    }

    /**
     * A normal mob, with optional [heat] 0..1 (Detonator: glows hotter toward white as it nears the tower) and
     * [cracked] (Centurion below 50% HP: its outer octagon ring is gone, only the inner core remains).
     */
    fun draw(c: Canvas, look: MobLook, cx: Float, cy: Float, radiusPx: Float, headingRad: Float, flash: Boolean, heat: Float, cracked: Boolean) {
        val base = MobPalette.of(look.shape)
        val color = if (heat > 0f) MobPalette.mix(base, WHITE, 0.55f * heat.coerceIn(0f, 1f)) else base
        paint(color, flash, outerGlow, midGlow, core, spec)
        if (heat > 0f) {
            outerGlow.alpha = (OUTER_ALPHA + 90 * heat).toInt().coerceAtMost(255)
            midGlow.alpha = (MID_ALPHA + 80 * heat).toInt().coerceAtMost(255)
        }
        // Thin shapes (Scout star, Archer chevron, Cleric dart) have interiors narrower than the 2.0 dp line at phone
        // size, so their stroke is scaled down just enough to keep a clear black interior. Wider mobs stay at 2.0 dp.
        val k = thinScale(look.shape)
        if (k != 1f) setWidths(k, outerGlow, midGlow, core, spec, halo, tube)
        outline(c, look.shape, cx, cy, radiusPx, headingRad, outerGlow, midGlow, core, spec, skipOuter = cracked)
        if (k != 1f) setWidths(1f, outerGlow, midGlow, core, spec, halo, tube)
    }

    private fun setWidths(k: Float, o: Paint, m: Paint, line: Paint, hair: Paint, h: Paint, t: Paint) {
        o.strokeWidth = baseStroke * k * OUTER_WIDTH
        m.strokeWidth = baseStroke * k * MID_WIDTH
        line.strokeWidth = baseStroke * k * CORE_WIDTH
        hair.strokeWidth = baseStroke * k * SPEC_WIDTH
        h.strokeWidth = baseStroke * k * HALO_WIDTH
        t.strokeWidth = baseStroke * k * TUBE_WIDTH
    }

    /** The boss: its hollow regular octagon outline (1.3.45) in its own colour, heavier, facing the tower. No fill or flash. */
    fun drawBoss(c: Canvas, cx: Float, cy: Float, radiusPx: Float, headingRad: Float) {
        paint(MobPalette.of(MobShape.SPIRAL), false, bossOuter, bossMid, bossCore, bossSpec)
        outline(c, MobShape.SPIRAL, cx, cy, radiusPx, headingRad, bossOuter, bossMid, bossCore, bossSpec, skipOuter = false)
    }

    private fun paint(color: Int, flash: Boolean, o: Paint, m: Paint, k: Paint, s: Paint) {
        o.color = color; o.alpha = OUTER_ALPHA
        m.color = color; m.alpha = if (flash) 170 else MID_ALPHA
        k.color = if (flash) WHITE else color
        s.color = if (flash) WHITE else MobPalette.mix(color, WHITE, 0.88f)
    }

    private fun outline(c: Canvas, shape: MobShape, cx: Float, cy: Float, r: Float, headingRad: Float,
                        outer: Paint, mid: Paint, line: Paint, hair: Paint, skipOuter: Boolean) {
        matrix.reset()
        matrix.setScale(r, r)
        // +y (the shape's front) -> the direction of the tower.
        val deg = Math.toDegrees(headingRad.toDouble()).toFloat() - 90f
        if (deg != 0f) matrix.postRotate(deg)
        matrix.postTranslate(cx, cy)
        val src = unit[shape.ordinal]; val dst = work[shape.ordinal]
        for (i in src.indices) src[i].transform(matrix, dst[i])
        // Cracked Centurion: drop the outer ring (contour 0 is the outer one).
        val haloP = if (line === bossCore) bossHalo else halo
        val tubeP = if (line === bossCore) bossTube else tube
        haloP.color = outer.color; haloP.alpha = if (outer.alpha > OUTER_ALPHA) (HALO_ALPHA + 40).coerceAtMost(255) else HALO_ALPHA
        tubeP.color = MobPalette.mix(line.color, WHITE, 0.35f)
        tubeP.alpha = TUBE_ALPHA
        val from = if (skipOuter && dst.size > 1) 1 else 0
        // Glow strokes first, then the thin crisp lines on top. Nothing is filled: the inside stays transparent.
        for (i in from until dst.size) {
            c.drawPath(dst[i], haloP)
            c.drawPath(dst[i], outer)
            c.drawPath(dst[i], mid)
            c.drawPath(dst[i], tubeP)
        }
        for (i in from until dst.size) c.drawPath(dst[i], line)
        for (i in from until dst.size) c.drawPath(dst[i], hair)
    }

    companion object {
        /** Core stroke is set by the caller (2.0 dp in game); the boss line is this much heavier (2.5 dp, the tower ring). */
        const val BOSS_STROKE = 0.50f   // Boss double octagon: about 1.3 dp crisp line (was 2.5 dp), so both rings stay thin and the gap between them stays black
        /**
         * Tight neon glow (Dec 26, 2026 outline fix): the crisp core line is exactly the base stroke (2.0 dp, close to the
         * tower's 2.5 dp ring). The glow passes are only a little wider than the core, so a thin luminous rim hugs the
         * outline and never floods the hollow black inside, even on the small Common mobs. Widths are multiples of the
         * base stroke; alphas are 0-255.
         */
        const val HALO_WIDTH = 1.9f
        const val HALO_ALPHA = 40
        const val OUTER_WIDTH = 1.55f
        const val OUTER_ALPHA = 85
        const val MID_WIDTH = 1.25f
        const val MID_ALPHA = 140
        /** Bright rim just outside the core colour; narrower than the core now, kept for the vivid neon edge. */
        const val TUBE_WIDTH = 1.0f
        const val TUBE_ALPHA = 170
        /** Thin bright specular hairline down the middle of the crisp line, as a fraction of the base stroke. */
        const val SPEC_WIDTH = 0.36f   // about 0.36 dp after the uniform 0.5 scale, so the bright hairline still shows on the 1.0 dp line
        /** The saturated crisp core line: exactly the base stroke. */
        const val CORE_WIDTH = 1.0f
        /** Stroke scale for shapes whose hollow interior is narrower than the standard line at phone radii. */
        /** Uniform: every mob uses the same crisp line, about 1.0 dp (half the 2.0 dp base), like the chamfered bar on the 21-enemy sheet. */
        fun thinScale(shape: MobShape): Float = 0.5f
        const val MITER_LIMIT = 6f
        private const val WHITE = 0xFFFFFFFF.toInt()

        fun buildPath(pts: FloatArray) = Path().apply {
            moveTo(pts[0], pts[1]); var i = 2
            while (i < pts.size) { lineTo(pts[i], pts[i + 1]); i += 2 }
            close()
        }

        /** Canvas angle (radians) of the direction from (x, y) to (tx, ty). */
        fun headingTo(x: Float, y: Float, tx: Float, ty: Float): Float = kotlin.math.atan2(ty - y, tx - x)
    }
}
