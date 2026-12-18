package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import androidx.appcompat.widget.AppCompatButton
import android.widget.LinearLayout

/** Vertical column that is always square: its height follows its measured width. */
@SuppressLint("ViewConstructor")
class SquareColumn(context: Context) : LinearLayout(context) {
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val w = measuredWidth
        if (measuredHeight != w) super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY))
    }
}

/**
 * Big filled ember Battle tile: cut corners, light-to-deep orange fill with a glossy top, dark ink
 * "BATTLE" in Oswald next to the sword glyph. Still a Button, so the hub keeps exactly one visible Button.
 */
@SuppressLint("ViewConstructor")
class BattleTileButton(context: Context) : AppCompatButton(context) {
    var lit: Boolean = true
        set(v) {
            field = v
            background = if (v) CutCornerTileDrawable(
                context.dp(13).toFloat(), context.dp(2).toFloat(),
                rim = intArrayOf(0xFFFFD2A0.toInt(), 0xFFFF7A1A.toInt(), 0xFFA8460A.toInt()),
                fillTop = 0xFFFFA654.toInt(), fillBottom = 0xFFDC5D08.toInt(), glow = true, gloss = true,
            ) else CutCornerTileDrawable(
                context.dp(13).toFloat(), context.dp(2).toFloat(),
                rim = intArrayOf(0xFF5D584E.toInt(), 0xFF42413D.toInt(), 0xFF2C2C2C.toInt()),
                fillTop = 0xFF1A1410.toInt(), fillBottom = 0xFF0E0A08.toInt(),
            )
            invalidate()
        }
    private val sword = HubTileGlyphView(context, HubTileGlyph.SWORD)

    init {
        isAllCaps = true
        typeface = HubTileStyle.display(context, bold = true)
        letterSpacing = 0.14f
        textSize = 34f
        gravity = Gravity.CENTER
        stateListAnimator = null
        elevation = context.dp(6).toFloat()
        includeFontPadding = false
        minHeight = 0; minimumHeight = 0
        setPadding(context.dp(40), 0, 0, 0)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val label = text?.toString().orEmpty()
        if (label.isEmpty()) return
        val tp: Paint = paint
        val textW = tp.measureText(label.uppercase()) + letterSpacing * textSize * label.length
        val icon = height * 0.42f
        val gap = context.dp(10).toFloat()
        // Text is drawn centred in the padded area; put the sword just left of it.
        val textLeft = paddingLeft + (width - paddingLeft - paddingRight - textW) / 2f
        val cx = textLeft - gap - icon / 2f
        val cy = height / 2f
        sword.tint = if (lit) HubTileStyle.INK else 0xFF6F685C.toInt()
        canvas.save()
        canvas.translate(cx - icon / 2f, cy - icon / 2f)
        sword.measure(View.MeasureSpec.makeMeasureSpec(icon.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(icon.toInt(), View.MeasureSpec.EXACTLY))
        sword.layout(0, 0, icon.toInt(), icon.toInt())
        sword.draw(canvas)
        canvas.restore()
    }
}
