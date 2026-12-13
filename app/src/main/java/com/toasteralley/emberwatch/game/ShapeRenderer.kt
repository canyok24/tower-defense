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
 * Draws mobs as hollow light-gray outlines. The closed contours come from [MobOutlines] and are turned
 * into unit-size Paths once per shape; each draw transforms them into a reused scratch path (so the
 * stroke width stays in pixels) and strokes it with one reused Paint. Nothing is ever filled.
 */
class ShapeRenderer(strokePx: Float) {
    private val unit: Array<Array<Path>> = Array(MobShape.entries.size) { i ->
        MobOutlines.contours(MobShape.entries[i]).map { buildPath(it) }.toTypedArray()
    }
    private val scratch = Path()
    private val matrix = Matrix()

    private val line = strokePaint(strokePx)
    private val boss = strokePaint(strokePx * 1.45f)

    private fun strokePaint(w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = w; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
        color = Palette.MOB_GRAY
    }

    /** A normal mob: [MobLook.shape] stroked in [Palette.MOB_GRAY] (a hit flash draws it in the brighter text colour). */
    fun draw(c: Canvas, look: MobLook, cx: Float, cy: Float, radiusPx: Float, age: Float, flash: Boolean) {
        line.color = if (flash) Palette.TEXT else Palette.MOB_GRAY
        outline(c, look.shape, cx, cy, radiusPx, look.rotationSpeed * age, line)
    }

    /** The boss: its eight-point-star outline, thicker, in the same gray. No spin, flash or fill. */
    fun drawBoss(c: Canvas, cx: Float, cy: Float, radiusPx: Float) {
        outline(c, MobShape.SPIRAL, cx, cy, radiusPx, 0f, boss)
    }

    private fun outline(c: Canvas, shape: MobShape, cx: Float, cy: Float, r: Float, rotRad: Float, paint: Paint) {
        matrix.reset()
        matrix.setScale(r, r)
        if (rotRad != 0f) matrix.postRotate(Math.toDegrees(rotRad.toDouble()).toFloat())
        matrix.postTranslate(cx, cy)
        for (p in unit[shape.ordinal]) { p.transform(matrix, scratch); c.drawPath(scratch, paint) }
    }

    companion object {
        fun buildPath(pts: FloatArray) = Path().apply {
            moveTo(pts[0], pts[1]); var i = 2
            while (i < pts.size) { lineTo(pts[i], pts[i + 1]); i += 2 }
            close()
        }
    }
}
