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
        outline(c, look.shape, cx, cy, radiusPx, headingRad, outerGlow, midGlow, core, spec, skipOuter = cracked)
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
        for (i in from until dst.size) c.drawPath(dst[i], haloP)
        for (i in from until dst.size) c.drawPath(dst[i], outer)
        for (i in from until dst.size) c.drawPath(dst[i], mid)
        for (i in from until dst.size) c.drawPath(dst[i], tubeP)
        for (i in from until dst.size) c.drawPath(dst[i], line)
        for (i in from until dst.size) c.drawPath(dst[i], hair)
    }

    companion object {
        /** Core stroke is set by the caller (1.6 dp in game since 1.3.44); the boss line is this much heavier. */
        const val BOSS_STROKE = 1.42f
        /** Glow stroke widths as multiples of the core stroke, and their opacities (0-255): about 22% and 47%. */
        /** Neon-tube glow (Dec 26, 2026): a wide faint halo, the wide outer glow, the mid glow, the saturated tube, the core, and a thicker white-hot centre. */
        const val HALO_WIDTH = 7.2f
        const val HALO_ALPHA = 34
        const val OUTER_WIDTH = 5.4f
        const val OUTER_ALPHA = 80
        const val MID_WIDTH = 3.1f
        const val MID_ALPHA = 118
        /** Bright inner tube, slightly lighter than the core colour, a little wider than the core line, so it shows as a bright rim on both sides of the crisp core colour. */
        const val TUBE_WIDTH = 1.45f
        const val TUBE_ALPHA = 150
        /** The white-hot centre is this fraction of the core line's width (was a 0.34 hairline). */
        const val SPEC_WIDTH = 0.56f
        /** The saturated core line is wider than the base stroke so a crisp band of the exact mob colour stays visible on both sides of the white-hot centre. */
        const val CORE_WIDTH = 1.7f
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
