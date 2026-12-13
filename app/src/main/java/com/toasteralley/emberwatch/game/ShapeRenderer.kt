package com.toasteralley.emberwatch.game

import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import com.toasteralley.emberwatch.core.MobLook
import com.toasteralley.emberwatch.core.MobOutlines
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.Palette

/**
 * Draws mobs as hollow, razor-sharp, light-gray outlines. The closed polygons come from [MobOutlines] and are
 * turned into unit-size Paths once per shape; each draw transforms them into a reused scratch path (so the
 * stroke width stays in pixels) and strokes them twice: a faint wide halo behind, then the crisp mitred core
 * line. Nothing is ever filled, so the inside of every mob stays black.
 *
 * Every mob is rotated to face the tower, so directional shapes (dart, chevron, pentagon, ...) point at it and
 * the whole wave reads as one disciplined formation. A unit shape points down (+y).
 */
class ShapeRenderer(strokePx: Float) {
    private val unit: Array<Array<Path>> = Array(MobShape.entries.size) { i ->
        MobOutlines.contours(MobShape.entries[i]).map { buildPath(it) }.toTypedArray()
    }
    private val scratch = Path()
    private val matrix = Matrix()

    private val line = corePaint(strokePx)
    private val boss = corePaint(strokePx * BOSS_STROKE)
    // Soft halo: a wider, low-alpha stroke of the same gray (round joins so the glow has no spikes).
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = strokePx * HALO_WIDTH; strokeJoin = Paint.Join.ROUND
        color = Palette.MOB_GRAY; alpha = HALO_ALPHA
    }
    private val bossHalo = Paint(halo).apply { strokeWidth = strokePx * BOSS_STROKE * HALO_WIDTH }

    private fun corePaint(w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = w
        strokeJoin = Paint.Join.MITER; strokeMiter = MITER_LIMIT; strokeCap = Paint.Cap.BUTT
        color = Palette.MOB_GRAY
    }

    /**
     * A normal mob: [MobLook.shape] in [Palette.MOB_GRAY] facing the tower at [headingRad] (the angle, in canvas
     * radians, from the mob to the tower; see [headingTo]). A hit flashes the outline in the brighter text colour.
     */
    fun draw(c: Canvas, look: MobLook, cx: Float, cy: Float, radiusPx: Float, headingRad: Float, flash: Boolean) {
        val color = if (flash) Palette.TEXT else Palette.MOB_GRAY
        line.color = color; halo.color = color; halo.alpha = HALO_ALPHA
        outline(c, look.shape, cx, cy, radiusPx, headingRad, halo, line)
    }

    /** The boss: its star-and-octagon outline, heavier, facing the tower. No fill or flash. */
    fun drawBoss(c: Canvas, cx: Float, cy: Float, radiusPx: Float, headingRad: Float) {
        outline(c, MobShape.SPIRAL, cx, cy, radiusPx, headingRad, bossHalo, boss)
    }

    private fun outline(c: Canvas, shape: MobShape, cx: Float, cy: Float, r: Float, headingRad: Float, haloPaint: Paint, core: Paint) {
        matrix.reset()
        matrix.setScale(r, r)
        // +y (the shape's front) -> the direction of the tower.
        val deg = Math.toDegrees(headingRad.toDouble()).toFloat() - 90f
        if (deg != 0f) matrix.postRotate(deg)
        matrix.postTranslate(cx, cy)
        val paths = unit[shape.ordinal]
        for (p in paths) { p.transform(matrix, scratch); c.drawPath(scratch, haloPaint) }
        for (p in paths) { p.transform(matrix, scratch); c.drawPath(scratch, core) }
    }

    companion object {
        /** Core stroke is set by the caller (1.9 dp in game); the boss line is this much heavier. */
        const val BOSS_STROKE = 1.42f
        /** Halo stroke width as a multiple of the core stroke, and its opacity (0-255). */
        const val HALO_WIDTH = 2.3f
        const val HALO_ALPHA = 30
        const val MITER_LIMIT = 6f

        fun buildPath(pts: FloatArray) = Path().apply {
            moveTo(pts[0], pts[1]); var i = 2
            while (i < pts.size) { lineTo(pts[i], pts[i + 1]); i += 2 }
            close()
        }

        /** Canvas angle (radians) of the direction from (x, y) to (tx, ty). */
        fun headingTo(x: Float, y: Float, tx: Float, ty: Float): Float = kotlin.math.atan2(ty - y, tx - x)
    }
}
