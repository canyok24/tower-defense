package com.toasteralley.emberwatch.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.toasteralley.emberwatch.R
import kotlin.math.min

/**
 * 1.3.58 shared cut-corner tile kit (from the main menu B work), matching the approved ember / cream main-menu mockup:
 * cut-corner "square" tiles (top-left and bottom-right corners cut) with a gradient ember rim,
 * dark warm fills, Oswald display type, and the mockup's line glyphs.
 */
object HubTileStyle {
    const val EMBER = 0xFFFF7A1A.toInt()
    const val CREAM = 0xFFF6E7CC.toInt()
    // Sampled from the approved hub picture (bottom-nav tile): rim runs from bright ember at the top edge
    // (#E9883E) through #B56426 mid-way down the side to dark ember at the bottom edge (#69320D).
    const val RIM_LIGHT = 0xFFE9883E.toInt()
    const val RIM_MID = 0xFFB0631F.toInt()
    const val RIM_DARK = 0xFF69320D.toInt()
    // Tile fill: #160D08 at the top easing to #0E0805 at the bottom (nav tile); larger cards read #1B100A -> #100906.
    const val FILL_TOP = 0xFF1B100A.toInt()
    const val FILL_BOTTOM = 0xFF100906.toInt()
    const val TILE_TOP = 0xFF160D08.toInt()
    const val TILE_BOTTOM = 0xFF0E0805.toInt()
    /** Near-black warm backdrop of the approved picture. */
    const val BG = 0xFF070403.toInt()
    // Dim rim for tiles that cannot be used (cannot afford / locked): the same warm hues, muted.
    const val DIM_RIM_LIGHT = 0xFF6E5238.toInt()
    const val DIM_RIM_MID = 0xFF54402E.toInt()
    const val DIM_RIM_DARK = 0xFF3A2C20.toInt()
    // Gold rim, maxed tiles only.
    const val GOLD_RIM_LIGHT = 0xFFF1DDA0.toInt()
    const val GOLD_RIM_MID = 0xFFE3C77A.toInt()
    const val GOLD_RIM_DARK = 0xFF9C824A.toInt()
    const val GOLD_FILL_TOP = 0xFF221B0C.toInt()
    const val GOLD_FILL_BOTTOM = 0xFF140F06.toInt()
    // Bright ember BATTLE fill: #FF9D4E at the top down to #FF7A1A at the bottom.
    const val BATTLE_TOP = 0xFFFF9D4E.toInt()
    const val BATTLE_BOTTOM = 0xFFFF7A1A.toInt()
    const val BATTLE_RIM_LIGHT = 0xFFFFC58C.toInt()
    const val BATTLE_RIM_MID = 0xFFFF9D4E.toInt()
    const val BATTLE_RIM_DARK = 0xFFD45F08.toInt()
    const val INK = 0xFF1A0B02.toInt()

    private var oswald: Typeface? = null
    private var oswaldBold: Typeface? = null

    /** Oswald (the mockup's display face) at SemiBold, or Bold for headlines. */
    fun display(context: Context, bold: Boolean = true): Typeface {
        val base = oswald ?: (ResourcesCompat.getFont(context, R.font.oswald) ?: Typeface.SANS_SERIF).also { oswald = it }
        if (!bold) return base
        return oswaldBold ?: (if (Build.VERSION.SDK_INT >= 28) Typeface.create(base, 700, false) else Typeface.create(base, Typeface.BOLD)).also { oswaldBold = it }
    }

    fun cutPath(w: Float, h: Float, cut: Float, inset: Float = 0f): Path {
        val c = min(cut, min(w, h) / 2f)
        return Path().apply {
            moveTo(inset + c, inset)
            lineTo(w - inset, inset)
            lineTo(w - inset, h - inset - c)
            lineTo(w - inset - c, h - inset)
            lineTo(inset, h - inset)
            lineTo(inset, inset + c)
            close()
        }
    }

    /** Symmetric chamfer: all four corners cut by [cut], for the main-menu bottom-bar tiles. */
    fun cutPathAll(w: Float, h: Float, cut: Float, inset: Float = 0f): Path {
        val c = min(cut, min(w, h) / 2f)
        return Path().apply {
            moveTo(inset + c, inset)
            lineTo(w - inset - c, inset)
            lineTo(w - inset, inset + c)
            lineTo(w - inset, h - inset - c)
            lineTo(w - inset - c, h - inset)
            lineTo(inset + c, h - inset)
            lineTo(inset, h - inset - c)
            lineTo(inset, inset + c)
            close()
        }
    }
}

/** Cut-corner tile background: gradient rim, dark fill with a faint ember glow at the bottom-right. */
class CutCornerTileDrawable(
    private val cutPx: Float,
    private val strokePx: Float,
    private val rim: IntArray = intArrayOf(HubTileStyle.RIM_LIGHT, HubTileStyle.RIM_MID, HubTileStyle.RIM_DARK),
    private val fillTop: Int = HubTileStyle.FILL_TOP,
    private val fillBottom: Int = HubTileStyle.FILL_BOTTOM,
    private val glow: Boolean = true,
    private val gloss: Boolean = false,
    /** True: cut all four corners (main-menu bottom bar). False: the usual top-left + bottom-right diagonal cut. */
    val allCorners: Boolean = false,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun shape(w: Float, h: Float, inset: Float = 0f): Path =
        if (allCorners) HubTileStyle.cutPathAll(w, h, cutPx, inset) else HubTileStyle.cutPath(w, h, cutPx, inset)

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.save(); canvas.translate(b.left.toFloat(), b.top.toFloat())
        paint.shader = LinearGradient(0f, 0f, 0f, h, rim, floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(shape(w, h), paint)
        val s = strokePx
        val inner = shape(w, h, s)
        paint.shader = LinearGradient(0f, 0f, 0f, h, fillTop, fillBottom, Shader.TileMode.CLAMP)
        canvas.drawPath(inner, paint)
        if (glow) {
            canvas.save(); canvas.clipPath(inner)
            paint.shader = RadialGradient(w, h * 1.1f, maxOf(w, h) * 0.8f, 0x29FF7A1A, 0x00FF7A1A, Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
            if (gloss) {
                paint.shader = LinearGradient(0f, 0f, 0f, h * 0.46f, 0x59FFF0DC, 0x00FFF0DC, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h * 0.46f, paint)
            }
            canvas.restore()
        }
        paint.shader = null
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Rounded pill with an ember rim and warm dark gradient (currency pills). */
class EmberPillDrawable(private val strokePx: Float) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: Canvas) {
        val b = bounds
        val r = RectF(b.left + strokePx / 2, b.top + strokePx / 2, b.right - strokePx / 2, b.bottom - strokePx / 2)
        val rad = r.height() / 2
        p.style = Paint.Style.FILL
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, 0xFF1D110A.toInt(), 0xFF0E0805.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(r, rad, rad, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = strokePx; p.color = 0xB3FF7A1A.toInt()
        canvas.drawRoundRect(r, rad, rad, p)
        p.style = Paint.Style.FILL
    }
    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { p.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Mockup line glyphs for the hub, drawn from the mockup's SVG paths (44-unit view box unless noted). */
enum class HubTileGlyph { SWORD, SHIELD, CINDERBANK, ULTIMATES, EMBERFORGE, RESEARCH, FLAME, GEM, GEAR }

class HubTileGlyphView(context: Context, private val glyph: HubTileGlyph) : android.view.View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    /** Override colour, e.g. dark ink on the filled Battle tile. */
    var tint: Int? = null

    private val orange = 0xFFFF9A45.toInt()
    private val cream = HubTileStyle.CREAM

    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val k = s / 44f
        c.save()
        c.translate((width - s) / 2f, (height - s) / 2f)
        c.scale(k, k)
        val t = tint
        fun st(color: Int, w: Float) { stroke.color = t ?: color; stroke.strokeWidth = w }
        fun fl(color: Int) { fill.color = t ?: color }
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = c.drawLine(x1, y1, x2, y2, stroke)
        path.reset()
        when (glyph) {
            HubTileGlyph.SWORD -> {
                st(orange, 3.5f)
                path.moveTo(8f, 36f); path.lineTo(30f, 8f); path.lineTo(36f, 14f); path.lineTo(14f, 40f); path.close()
                c.drawPath(path, stroke)
                line(6f, 30f, 14f, 38f)
                st(cream, 3.5f); line(26f, 22f, 33f, 6f)
            }
            HubTileGlyph.SHIELD -> {
                st(orange, 3.5f)
                path.moveTo(22f, 4f); path.lineTo(38f, 10f); path.lineTo(38f, 22f)
                path.cubicTo(38f, 31f, 31f, 38f, 22f, 41f)
                path.cubicTo(13f, 38f, 6f, 31f, 6f, 22f)
                path.lineTo(6f, 10f); path.close()
                c.drawPath(path, stroke)
                st(cream, 3f); line(22f, 12f, 22f, 33f)
            }
            HubTileGlyph.CINDERBANK -> {
                st(orange, 3f)
                path.moveTo(22f, 3f)
                path.cubicTo(23f, 7.5f, 27.2f, 9.3f, 28.3f, 13.3f)
                path.cubicTo(29.6f, 17.7f, 27f, 23.8f, 22f, 26.7f)
                path.cubicTo(17f, 23.8f, 14.4f, 17.7f, 15.7f, 13.3f)
                path.cubicTo(16.2f, 11.6f, 17.3f, 10.2f, 18.4f, 9f)
                path.cubicTo(18.6f, 10.9f, 19.3f, 12.2f, 20.6f, 13f)
                path.cubicTo(20f, 10f, 21f, 6.7f, 22f, 3f)
                path.close()
                c.drawPath(path, stroke)
                st(cream, 3.2f); line(6f, 33f, 38f, 33f); line(9f, 40f, 35f, 40f)
                st(0xFFFFB066.toInt(), 3f); line(12f, 33f, 12f, 29f); line(22f, 33f, 22f, 29f); line(32f, 33f, 32f, 29f)
            }
            HubTileGlyph.ULTIMATES -> {
                st(orange, 3f)
                val pts = floatArrayOf(22f, 3f, 25f, 17f, 39f, 10f, 31f, 22f, 41f, 27f, 27f, 28f, 30f, 41f, 22f, 32f, 14f, 41f, 17f, 28f, 3f, 27f, 13f, 22f, 5f, 10f, 19f, 17f)
                path.moveTo(pts[0], pts[1])
                for (i in 2 until pts.size step 2) path.lineTo(pts[i], pts[i + 1])
                path.close(); c.drawPath(path, stroke)
                fl(cream); c.drawCircle(22f, 23f, 3.5f, fill)
            }
            HubTileGlyph.EMBERFORGE -> {
                st(orange, 3.2f)
                path.moveTo(5f, 12f); path.lineTo(34f, 12f); path.lineTo(30f, 20f); path.lineTo(40f, 20f); path.lineTo(34f, 26f); path.lineTo(14f, 26f)
                path.cubicTo(9f, 26f, 5f, 21f, 5f, 12f); path.close()
                c.drawPath(path, stroke)
                st(cream, 3.2f)
                path.reset()
                path.moveTo(18f, 26f); path.lineTo(16f, 34f); path.lineTo(28f, 34f); path.lineTo(26f, 26f)
                c.drawPath(path, stroke)
                line(10f, 40f, 34f, 40f)
            }
            HubTileGlyph.RESEARCH -> {
                st(cream, 3.2f)
                line(17f, 5f, 27f, 5f)
                path.moveTo(19f, 5f); path.lineTo(19f, 18f); path.lineTo(8f, 36f)
                path.cubicTo(7f, 38f, 8f, 40f, 10f, 40f)
                path.lineTo(34f, 40f)
                path.cubicTo(36f, 40f, 37f, 38f, 36f, 36f)
                path.lineTo(25f, 18f); path.lineTo(25f, 5f)
                c.drawPath(path, stroke)
                st(orange, 3.2f); line(14f, 29f, 30f, 29f)
                fl(orange); c.drawCircle(20f, 34f, 2f, fill); c.drawCircle(25f, 32f, 1.6f, fill)
            }
            HubTileGlyph.FLAME -> {
                // 32-unit view box.
                c.scale(44f / 32f, 44f / 32f)
                path.moveTo(16f, 1.5f)
                path.cubicTo(17.2f, 6.9f, 22.2f, 9.1f, 23.6f, 13.9f)
                path.cubicTo(25.2f, 19.2f, 22f, 26.5f, 16f, 30f)
                path.cubicTo(10f, 26.5f, 6.8f, 19.2f, 8.4f, 13.9f)
                path.cubicTo(9f, 11.8f, 10.3f, 10.2f, 11.6f, 8.7f)
                path.cubicTo(11.8f, 11f, 12.7f, 12.6f, 14.2f, 13.5f)
                path.cubicTo(13.3f, 9.6f, 14.6f, 5.6f, 16f, 1.5f)
                path.close()
                fill.shader = LinearGradient(0f, 32f, 0f, 0f, intArrayOf(0xFFE4500A.toInt(), 0xFFFF7A1A.toInt(), 0xFFFFD08A.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                c.drawPath(path, fill)
                fill.shader = null
                path.reset()
                path.moveTo(16f, 15f)
                path.cubicTo(18.6f, 17.4f, 19.6f, 19.4f, 19.4f, 21.8f)
                path.cubicTo(19.2f, 24.4f, 17.8f, 26.2f, 16f, 27.4f)
                path.cubicTo(14.2f, 26.2f, 12.8f, 24.4f, 12.6f, 21.8f)
                path.cubicTo(12.4f, 19.4f, 13.4f, 17.4f, 16f, 15f)
                path.close()
                fill.color = 0xD9FFF1D2.toInt(); c.drawPath(path, fill)
            }
            HubTileGlyph.GEM -> {
                st(cream, 3.2f)
                path.moveTo(12f, 6f); path.lineTo(32f, 6f); path.lineTo(41f, 17f); path.lineTo(22f, 40f); path.lineTo(3f, 17f); path.close()
                c.drawPath(path, stroke)
                st(0xFFFFB066.toInt(), 2.4f)
                line(3f, 17f, 41f, 17f)
                line(12f, 6f, 17f, 17f); line(17f, 17f, 22f, 40f)
                line(32f, 6f, 27f, 17f); line(27f, 17f, 22f, 40f)
            }
            HubTileGlyph.GEAR -> {
                st(cream, 3.2f)
                c.drawCircle(22f, 22f, 12f, stroke)
                c.drawCircle(22f, 22f, 4.5f, stroke)
                stroke.strokeWidth = 4.6f
                for (i in 0 until 8) {
                    val a = (Math.PI * i / 4).toFloat()
                    line(22f + kotlin.math.cos(a) * 12f, 22f + kotlin.math.sin(a) * 12f, 22f + kotlin.math.cos(a) * 18f, 22f + kotlin.math.sin(a) * 18f)
                }
            }
        }
        c.restore()
    }
}

/** Stage sigil: ember ring, dashed cream inner ring, Oswald numeral. */
class StageSigilView(context: Context) : android.view.View(context) {
    var numeral: String = "01"
        set(v) { field = v; invalidate() }
    var lit: Boolean = true
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val cx = width / 2f; val cy = height / 2f
        p.style = Paint.Style.STROKE
        p.strokeWidth = s * 7f / 190f
        p.color = if (lit) HubTileStyle.EMBER else 0xFF5D584E.toInt()
        c.drawCircle(cx, cy, s * 86f / 190f, p)
        p.strokeWidth = s * 3f / 190f
        p.color = 0x47F6E7CC
        p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(s * 5f / 190f, s * 11f / 190f), 0f)
        c.drawCircle(cx, cy, s * 70f / 190f, p)
        p.pathEffect = null
        p.style = Paint.Style.FILL
        p.typeface = HubTileStyle.display(context, bold = true)
        p.textSize = s * 96f / 190f
        p.textAlign = Paint.Align.CENTER
        p.color = if (lit) HubTileStyle.EMBER else 0xFF998F7E.toInt()
        p.setShadowLayer(s * 0.08f, 0f, 0f, 0x80FF7A1A.toInt())
        val fm = p.fontMetrics
        c.drawText(numeral, cx, cy - (fm.ascent + fm.descent) / 2f, p)
        p.clearShadowLayer()
    }
}

fun TextView.asDisplay(bold: Boolean = true) = apply { typeface = HubTileStyle.display(context, bold) }

/** Main-menu backdrop from the mockup: warm near-black with soft ember glows at the top and lower middle, plus a faint dot grid. */
class HubBackdropDrawable(private val density: Float) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        p.shader = null; p.color = 0xFF070403.toInt()
        canvas.drawRect(b, p)
        fun glow(cx: Float, cy: Float, rx: Float, ry: Float, alpha: Int) {
            canvas.save()
            canvas.translate(cx, cy); canvas.scale(1f, ry / rx)
            p.shader = RadialGradient(0f, 0f, rx, (alpha shl 24) or 0x00FF7A1A, 0x00FF7A1A, Shader.TileMode.CLAMP)
            canvas.drawCircle(0f, 0f, rx, p)
            canvas.restore()
        }
        glow(w / 2f, -h * 0.04f, w * 0.85f, h * 0.3f, 0x33)
        glow(w / 2f, h * 0.62f, w * 0.7f, h * 0.29f, 0x1F)
        glow(w / 2f, h * 1.04f, w * 0.65f, h * 0.25f, 0x1A)
        p.shader = null
        p.color = 0x12F6E7CC
        val step = 18f * density
        var y = step / 2
        while (y < h) {
            var x = step / 2
            while (x < w) { canvas.drawCircle(b.left + x, b.top + y, 0.7f * density, p); x += step }
            y += step
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}

// =====================================================================  1.3.58 shared tones
/** Looks of the shared cut-corner tile, used by every menu and by the in-run UI. */
enum class TileTone {
    /** Standard dark tile: ember rim, warm near-black fill. */
    TILE,
    /** Pressable / affordable button: standard tile with the brighter top rim. */
    LIT,
    /** Selected tab or chip: standard tile with a heavier ember rim. */
    ACTIVE,
    /** Cannot afford / locked / disabled: muted warm rim. */
    DIM,
    /** Bright ember action (BATTLE, BUY). */
    BATTLE,
    /** Maxed tile: gold rim and dark gold-tinted fill (the only gold use). */
    GOLD,
}

object TileKit {
    // ---- Burnished Gold: Main Menu screen and its bottom bar ONLY (battles keep Ember Orange). ----
    const val GOLD_MENU_RIM_LIGHT = 0xFFE8B858.toInt()
    const val GOLD_MENU_RIM_MID = 0xFFD4A243.toInt()
    const val GOLD_MENU_BRONZE = 0xFF8F6522.toInt()
    const val GOLD_MENU_FILL = 0xFF110E0A.toInt()

    /** Main-menu cut-corner tile in Burnished Gold (#E8B858 / #D4A243 rim, antique bronze #8F6522 lower rim, #110E0A fill). */
    fun menuDrawable(density: Float, tone: TileTone = TileTone.TILE, cutDp: Float = 8f, allCorners: Boolean = false): CutCornerTileDrawable {
        val rim = when (tone) {
            TileTone.DIM -> intArrayOf(0xFF6E5A36.toInt(), 0xFF55452A.toInt(), 0xFF3B301D.toInt())
            TileTone.ACTIVE -> intArrayOf(0xFFF6D68A.toInt(), GOLD_MENU_RIM_LIGHT, GOLD_MENU_RIM_MID)
            else -> intArrayOf(GOLD_MENU_RIM_LIGHT, GOLD_MENU_RIM_MID, GOLD_MENU_BRONZE)
        }
        return CutCornerTileDrawable(
            cutDp * density, strokeDp(tone) * density, rim = rim,
            fillTop = GOLD_MENU_FILL, fillBottom = 0xFF0A0806.toInt(), glow = false, allCorners = allCorners,
        )
    }

    fun rimFor(tone: TileTone): IntArray = when (tone) {
        TileTone.TILE, TileTone.LIT -> intArrayOf(HubTileStyle.RIM_LIGHT, HubTileStyle.RIM_MID, HubTileStyle.RIM_DARK)
        TileTone.ACTIVE -> intArrayOf(0xFFFFB070.toInt(), HubTileStyle.EMBER, 0xFFB4540C.toInt())
        TileTone.DIM -> intArrayOf(HubTileStyle.DIM_RIM_LIGHT, HubTileStyle.DIM_RIM_MID, HubTileStyle.DIM_RIM_DARK)
        TileTone.BATTLE -> intArrayOf(HubTileStyle.BATTLE_RIM_LIGHT, HubTileStyle.BATTLE_RIM_MID, HubTileStyle.BATTLE_RIM_DARK)
        TileTone.GOLD -> intArrayOf(HubTileStyle.GOLD_RIM_LIGHT, HubTileStyle.GOLD_RIM_MID, HubTileStyle.GOLD_RIM_DARK)
    }

    fun strokeDp(tone: TileTone): Float = when (tone) {
        TileTone.ACTIVE -> 2.5f
        TileTone.DIM -> 1.25f
        else -> 1.5f
    }

    fun drawable(density: Float, tone: TileTone, cutDp: Float = 8f, glow: Boolean = true): CutCornerTileDrawable {
        val (top, bottom) = when (tone) {
            TileTone.BATTLE -> HubTileStyle.BATTLE_TOP to HubTileStyle.BATTLE_BOTTOM
            TileTone.GOLD -> HubTileStyle.GOLD_FILL_TOP to HubTileStyle.GOLD_FILL_BOTTOM
            TileTone.TILE, TileTone.LIT -> HubTileStyle.FILL_TOP to HubTileStyle.FILL_BOTTOM
            else -> HubTileStyle.TILE_TOP to HubTileStyle.TILE_BOTTOM
        }
        return CutCornerTileDrawable(
            cutDp * density, strokeDp(tone) * density, rim = rimFor(tone),
            fillTop = top, fillBottom = bottom, glow = glow && tone != TileTone.BATTLE, gloss = tone == TileTone.BATTLE,
        )
    }

    /** Corner cut in px for a view of size [w] x [h]: about a fifth of the short side, between 4 and 14 dp. */
    fun cutFor(w: Float, h: Float, density: Float): Float =
        (min(w, h) * 0.2f).coerceIn(4f * density, 14f * density)

    private val path = Path()

    /** Draws a cut-corner tile (top-left and bottom-right corners cut) on a canvas, for the in-run GameView UI. */
    fun drawTile(c: Canvas, r: RectF, tone: TileTone, density: Float, paint: Paint, strokeDp: Float = strokeDp(tone), alpha: Int = 255) {
        if (r.width() <= 0f || r.height() <= 0f) return
        val cut = cutFor(r.width(), r.height(), density)
        val rim = rimFor(tone)
        val (top, bottom) = when (tone) {
            TileTone.BATTLE -> HubTileStyle.BATTLE_TOP to HubTileStyle.BATTLE_BOTTOM
            TileTone.GOLD -> HubTileStyle.GOLD_FILL_TOP to HubTileStyle.GOLD_FILL_BOTTOM
            TileTone.TILE, TileTone.LIT -> HubTileStyle.FILL_TOP to HubTileStyle.FILL_BOTTOM
            else -> HubTileStyle.TILE_TOP to HubTileStyle.TILE_BOTTOM
        }
        val oldStyle = paint.style; val oldWidth = paint.strokeWidth; val oldAlpha = paint.alpha
        paint.style = Paint.Style.FILL
        paint.alpha = alpha
        fun shape(inset: Float) {
            path.reset()
            path.addPath(HubTileStyle.cutPath(r.width(), r.height(), cut, inset))
            path.offset(r.left, r.top)
        }
        shape(0f)
        paint.shader = LinearGradient(r.left, r.top, r.left, r.bottom, rim, floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawPath(path, paint)
        val s = strokeDp * density
        shape(s)
        paint.shader = LinearGradient(r.left, r.top, r.left, r.bottom, top, bottom, Shader.TileMode.CLAMP)
        c.drawPath(path, paint)
        paint.shader = null
        paint.style = oldStyle; paint.strokeWidth = oldWidth; paint.alpha = oldAlpha
    }
}
