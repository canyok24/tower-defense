package com.toasteralley.emberwatch.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.widget.TextView

/**
 * Shared typefaces for Emberwatch. Menu UI sits one weight step above the platform
 * default (Regular → Medium). Titles and other bold labels stay Bold, so they do not
 * slim down. In-run canvas / HUD text is one step heavier still (body SemiBold,
 * titles Bold) with a hairline stroke so small numbers stay readable without going chunky.
 */
object Fonts {
    enum class Role { UI, RUN }

    fun typeface(bold: Boolean = false, role: Role = Role.UI): Typeface {
        val weight = when {
            role == Role.RUN && bold -> 700
            role == Role.RUN -> 600
            bold -> 700
            else -> 500
        }
        return if (Build.VERSION.SDK_INT >= 28) {
            Typeface.create(Typeface.SANS_SERIF, weight, false)
        } else {
            when {
                weight >= 700 -> Typeface.create("sans-serif-medium", Typeface.BOLD)
                weight >= 600 -> Typeface.create("sans-serif-medium", Typeface.BOLD)
                else -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }
        }
    }

    fun ui(bold: Boolean = false) = typeface(bold, Role.UI)
    fun run(bold: Boolean = false) = typeface(bold, Role.RUN)

    /** Apply the menu weight to a TextView or Button. */
    fun applyUi(view: TextView, bold: Boolean = false) {
        view.typeface = ui(bold)
    }

    /**
     * Apply the in-run weight to a Canvas paint. [bold] is for titles and key readouts;
     * body HUD uses SemiBold plus a very slight stroke (about 3% of the text size).
     */
    fun applyRun(paint: Paint, bold: Boolean = false) {
        paint.typeface = run(bold)
        paint.isFakeBoldText = false
        paint.style = Paint.Style.FILL_AND_STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeMiter = 2f
        val size = paint.textSize
        paint.strokeWidth = if (size > 0f) (size * if (bold) 0.025f else 0.035f).coerceIn(0.35f, 1.4f) else 0.5f
    }
}
