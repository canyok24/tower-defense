package com.toasteralley.emberwatch.ui

import android.content.Context
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import com.toasteralley.emberwatch.core.CinderRune
import com.toasteralley.emberwatch.core.CinderRunes
import com.toasteralley.emberwatch.core.RuneRarity
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Forged Cinder Rune card colours: obsidian body, rarity border and banner. Every colour has blue <= max(red, green). */
object RuneCardPalette {
    const val OBSIDIAN = 0xFF000000.toInt()
    const val BODY_TOP = 0xFF1C140B.toInt()
    const val BODY_BOTTOM = 0xFF070503.toInt()
    const val BACK_TOP = 0xFF2A1D0C.toInt()
    const val BACK_BOTTOM = 0xFF0B0703.toInt()
    const val COMMON_BORDER = 0xFFB9AD96.toInt()
    const val COMMON_BANNER = 0xFFF6E7CC.toInt()
    const val RARE_BORDER = 0xFFE3C77A.toInt()
    const val RARE_BANNER = 0xFFF1DDA0.toInt()
    const val EPIC_BORDER = 0xFFFF7A1A.toInt()
    const val EPIC_BANNER = 0xFFFF9E42.toInt()
    const val GOLD_DARK = 0xFF9C824A.toInt()
    const val CREAM = 0xFFF6E7CC.toInt()
    const val INK = 0xFF140D05.toInt()
    const val DIM = 0xFF6E6454.toInt()
    const val TRACK = 0xFF2A2116.toInt()
    const val BADGE_NEW = 0xFFF1DDA0.toInt()
    const val BADGE_RANK = 0xFFFF7A1A.toInt()
    /** Stage-locked cards: ash veil over the forged card, Warm Ash badge with Burnished Gold "STAGE X" text. */
    const val LOCK_VEIL = 0xB3000000.toInt()
    const val LOCK_BADGE = 0xFF2A2116.toInt()
    const val LOCK_EDGE = 0xFF9C824A.toInt()
    const val LOCK_TEXT = 0xFFE3C77A.toInt()

    fun border(r: RuneRarity) = when (r) {
        RuneRarity.COMMON -> COMMON_BORDER
        RuneRarity.RARE -> RARE_BORDER
        RuneRarity.EPIC -> EPIC_BORDER
    }

    fun banner(r: RuneRarity) = when (r) {
        RuneRarity.COMMON -> COMMON_BANNER
        RuneRarity.RARE -> RARE_BANNER
        RuneRarity.EPIC -> EPIC_BANNER
    }

    val all: List<Int> = listOf(
        OBSIDIAN, BODY_TOP, BODY_BOTTOM, BACK_TOP, BACK_BOTTOM, COMMON_BORDER, COMMON_BANNER, RARE_BORDER, RARE_BANNER,
        EPIC_BORDER, EPIC_BANNER, GOLD_DARK, CREAM, INK, DIM, TRACK, BADGE_NEW, BADGE_RANK,
        LOCK_VEIL, LOCK_BADGE, LOCK_EDGE, LOCK_TEXT,
    )
}

/**
 * A forged Cinder Rune card / tile, drawn on Canvas: cut-corner frame with a rarity border, a rarity banner with
 * the rarity name and a crest pip, a bold centered sigil (unique per rune), the rune name, a rank star row,
 * a copy progress bar (copies / next rank) and an optional "NEW" / "RANK UP!" badge. [faceDown] draws the card back.
 */
class RuneCardView(context: Context) : View(context) {
    var rune: CinderRune? = null; private set
    var rank: Int = 0; private set
    var copies: Int = 0; private set
    var badge: String? = null; private set
    var faceDown: Boolean = false; private set
    var owned: Boolean = true; private set
    var equipped: Boolean = false; private set
    var selected: Boolean = false; private set
    var tempered: Boolean = false; private set
    /** Info back (long-press flip): rune name, brief live effect lines, and "Unlocks Stage X" when locked. */
    var infoBack: Boolean = false; private set
    var backLines: List<String> = emptyList(); private set
    private var flipping = false

    /** Stage-locked rune: dimmed forged card with a "STAGE X" lock badge. */
    var locked: Boolean = false; private set
    var lockStage: Int = 0; private set
    /** Reveal cards are drawn larger and roomier than loadout tiles. */
    var large: Boolean = false

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val rect = RectF()
    private var sigilCySaved = 0f

    fun bind(
        rune: CinderRune?, rank: Int = 0, copies: Int = 0, badge: String? = null, faceDown: Boolean = false,
        owned: Boolean = true, equipped: Boolean = false, selected: Boolean = false, tempered: Boolean = false,
        locked: Boolean = false, lockStage: Int = 0,
    ) {
        this.rune = rune; this.rank = rank; this.copies = copies; this.badge = badge; this.faceDown = faceDown
        this.owned = owned; this.equipped = equipped; this.selected = selected; this.tempered = tempered
        this.locked = locked; this.lockStage = lockStage
        invalidate()
    }

    fun showFaceDown(down: Boolean) { faceDown = down; invalidate() }

    /** Shows the info back immediately (no animation), e.g. when the screen rebuilds a flipped card. */
    fun showInfoBack(back: Boolean, lines: List<String> = backLines) {
        infoBack = back; backLines = lines; invalidate()
    }

    /**
     * Smooth scaleX flip: the card narrows to its edge, swaps between the front and the info back, then opens
     * again. Ignored while a flip is already running.
     */
    fun flipToInfoBack(back: Boolean, lines: List<String>, animate: Boolean = true) {
        backLines = lines
        if (back == infoBack) { invalidate(); return }
        if (!animate || !isAttachedToWindow) { infoBack = back; scaleX = 1f; invalidate(); return }
        if (flipping) return
        flipping = true
        animate().scaleX(0f).setDuration(FLIP_HALF_MS).setListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                infoBack = back
                invalidate()
                animate().setListener(null).scaleX(1f).setDuration(FLIP_HALF_MS).withEndAction { flipping = false }.start()
            }
        }).start()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val ratio = if (large) 1.42f else 1.36f
        val h = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(heightMeasureSpec)
        else (w * ratio).toInt()
        setMeasuredDimension(w, h)
    }

    /** Info back: forged cut-corner obsidian card with the rarity border, the rune name on top and its brief effect. */
    private fun drawInfoBack(c: Canvas, r: CinderRune, cut: Float) {
        val w = width.toFloat(); val h = height.toFloat()
        val rarity = r.rarity
        fill.shader = LinearGradient(0f, 0f, 0f, h, RuneCardPalette.BACK_TOP, RuneCardPalette.BACK_BOTTOM, Shader.TileMode.CLAMP)
        cutFrame(rect, cut); c.drawPath(path, fill); fill.shader = null
        stroke.color = if (locked) RuneCardPalette.DIM else RuneCardPalette.border(rarity)
        stroke.strokeWidth = dp(if (selected || equipped) 2.6f else 1.8f)
        cutFrame(rect, cut); c.drawPath(path, stroke)
        stroke.color = RuneCardPalette.GOLD_DARK; stroke.strokeWidth = dp(0.8f)
        cutFrame(rect, cut * 0.8f, dp(3.5f)); c.drawPath(path, stroke)

        // Name at the top (banner strip in the rarity colour)
        val bannerH = h * 0.15f
        val bannerTop = rect.top + dp(4f)
        fill.color = if (locked) RuneCardPalette.TRACK else RuneCardPalette.banner(rarity)
        c.drawRect(rect.left + dp(4f), bannerTop, rect.right - dp(4f), bannerTop + bannerH, fill)
        text.color = if (locked) RuneCardPalette.DIM else RuneCardPalette.INK
        text.typeface = Fonts.typeface(bold = true)
        val nameLines = wrap(r.runeName, w - dp(12f))
        if (nameLines.size == 1) {
            text.textSize = bannerH * 0.52f
            while (text.measureText(nameLines[0]) > w - dp(12f) && text.textSize > bannerH * 0.3f) text.textSize -= 0.5f
            c.drawText(nameLines[0], w / 2f, bannerTop + bannerH * 0.68f, text)
        } else {
            text.textSize = bannerH * 0.40f
            c.drawText(nameLines[0], w / 2f, bannerTop + bannerH * 0.42f, text)
            c.drawText(nameLines[1], w / 2f, bannerTop + bannerH * 0.88f, text)
        }

        // Brief live effect, centred, shrunk to fit the card width
        val lines = backLines
        val areaTop = bannerTop + bannerH
        val areaBottom = if (locked) h * 0.80f else h * 0.92f
        var size = w * 0.125f
        text.typeface = Fonts.typeface(bold = true)
        text.textSize = size
        val maxW = w - dp(12f)
        val widest = lines.maxOfOrNull { text.measureText(it) } ?: 0f
        if (widest > maxW) size *= maxW / widest
        text.textSize = size
        val lineH = size * 1.25f
        val mid = (areaTop + areaBottom) / 2f
        val first = mid - (lines.size - 1) * lineH / 2f + size * 0.36f
        text.color = if (locked) RuneCardPalette.COMMON_BORDER else RuneCardPalette.CREAM
        lines.forEachIndexed { i, line -> c.drawText(line, w / 2f, first + i * lineH, text) }

        // Small rarity sigil watermark under the text keeps the back looking like a forged card
        if (!locked && lines.size == 1) {
            drawSigil(c, r, w / 2f, h * 0.74f, min(w * 0.13f, h * 0.08f), RuneCardPalette.GOLD_DARK, RuneCardPalette.GOLD_DARK)
        }

        if (locked) {
            text.color = RuneCardPalette.LOCK_TEXT
            text.textSize = w * 0.10f
            c.drawText("Unlocks Stage " + lockStage, w / 2f, h * 0.90f, text)
        }
        if (equipped) {
            text.color = RuneCardPalette.RARE_BANNER; text.textSize = w * 0.08f
            c.drawText("EQUIPPED", w / 2f, h * 0.975f, text)
        }
    }

    private fun cutFrame(r: RectF, cut: Float, inset: Float = 0f) {
        val l = r.left + inset; val t = r.top + inset; val rt = r.right - inset; val b = r.bottom - inset
        path.reset()
        path.moveTo(l + cut, t); path.lineTo(rt - cut, t); path.lineTo(rt, t + cut)
        path.lineTo(rt, b - cut); path.lineTo(rt - cut, b); path.lineTo(l + cut, b)
        path.lineTo(l, b - cut); path.lineTo(l, t + cut); path.close()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = rune
        rect.set(dp(1.5f), dp(1.5f), w - dp(1.5f), h - dp(1.5f))
        val cut = min(w, h) * 0.09f
        if (faceDown || r == null) { drawBack(c, cut, empty = r == null && !faceDown); return }
        if (infoBack) { drawInfoBack(c, r, cut); return }

        val rarity = r.rarity
        val lit = owned && !locked
        val border = if (lit) RuneCardPalette.border(rarity) else RuneCardPalette.DIM
        // Body
        fill.shader = LinearGradient(0f, 0f, 0f, h, RuneCardPalette.BODY_TOP, RuneCardPalette.BODY_BOTTOM, Shader.TileMode.CLAMP)
        cutFrame(rect, cut); c.drawPath(path, fill); fill.shader = null
        // Outer rarity border + thin inner line
        stroke.color = border; stroke.strokeWidth = dp(if (selected || equipped) 2.6f else 1.8f)
        cutFrame(rect, cut); c.drawPath(path, stroke)
        stroke.color = if (lit) RuneCardPalette.GOLD_DARK else RuneCardPalette.TRACK; stroke.strokeWidth = dp(0.8f)
        cutFrame(rect, cut * 0.8f, dp(3.5f)); c.drawPath(path, stroke)

        val bannerH = h * (if (large) 0.13f else 0.15f)
        val bannerTop = rect.top + dp(4f)
        // Rarity banner
        fill.color = if (lit) RuneCardPalette.banner(rarity) else RuneCardPalette.TRACK
        c.drawRect(rect.left + dp(4f), bannerTop, rect.right - dp(4f), bannerTop + bannerH, fill)
        // Crest pip at the banner centre-left edge: a small diamond
        val pipR = bannerH * 0.22f
        text.color = if (lit) RuneCardPalette.INK else RuneCardPalette.DIM
        text.typeface = Fonts.typeface(bold = true)
        text.textSize = bannerH * 0.58f
        c.drawText(rarity.label.uppercase(), w / 2f, bannerTop + bannerH * 0.70f, text)
        fill.color = if (lit) RuneCardPalette.INK else RuneCardPalette.DIM
        diamond(c, rect.left + dp(4f) + bannerH * 0.45f, bannerTop + bannerH / 2f, pipR)
        diamond(c, rect.right - dp(4f) - bannerH * 0.45f, bannerTop + bannerH / 2f, pipR)

        // Sigil
        val sigilCy = bannerTop + bannerH + (h * 0.40f - bannerH) * 0.62f + bannerH * 0.2f
        sigilCySaved = sigilCy
        val sigilR = min(w * 0.27f, h * 0.17f)
        drawSigil(c, r, w / 2f, sigilCy, sigilR, if (lit) RuneCardPalette.border(rarity) else RuneCardPalette.DIM,
            if (lit) RuneCardPalette.banner(rarity) else RuneCardPalette.DIM)

        // Name (up to two lines)
        text.color = if (lit) RuneCardPalette.CREAM else RuneCardPalette.DIM
        text.typeface = Fonts.typeface(bold = true)
        val nameSize = w * (if (large) 0.105f else 0.12f)
        text.textSize = nameSize
        val name = r.runeName
        val nameTop = h * 0.60f
        val lines = wrap(name, w - dp(10f))
        lines.forEachIndexed { i, line -> c.drawText(line, w / 2f, nameTop + i * nameSize * 1.12f, text) }

        // Rank stars (drawn shapes, sized to the card width)
        val starY = h * (if (lines.size > 1) 0.785f else 0.765f)
        val stars = CinderRunes.MAX_RANK
        val step = (w - dp(12f)) / stars
        val starR = min(step * 0.42f, w * 0.045f)
        for (i in 0 until stars) {
            fill.color = if (i < rank) RuneCardPalette.EPIC_BORDER else RuneCardPalette.TRACK
            star(c, dp(6f) + step * (i + 0.5f), starY, starR)
        }

        // Copy progress bar with its "copies/next" label centred above it
        val next = if (rank >= CinderRunes.MAX_RANK) CinderRunes.MAX_COPIES else CinderRunes.RANK_COPIES[rank.coerceAtLeast(0)]
        val floor = if (rank <= 0) 0 else CinderRunes.RANK_COPIES[rank - 1]
        val frac = if (rank >= CinderRunes.MAX_RANK) 1f else ((copies - floor).toFloat() / (next - floor).coerceAtLeast(1)).coerceIn(0f, 1f)
        val label = if (!owned) "—" else if (rank >= CinderRunes.MAX_RANK) "MAX" else copies.toString() + "/" + next
        text.color = if (lit) RuneCardPalette.banner(rarity) else RuneCardPalette.DIM
        text.typeface = Fonts.typeface(bold = true)
        text.textSize = w * 0.085f
        c.drawText(label + if (tempered) " ✦" else "", w / 2f, h * 0.885f, text)
        val barTop = h * 0.905f
        val barH = h * 0.032f
        val bl = rect.left + dp(8f); val br = rect.right - dp(8f)
        fill.color = RuneCardPalette.TRACK
        c.drawRoundRect(bl, barTop, br, barTop + barH, barH / 2f, barH / 2f, fill)
        if (frac > 0f && lit) {
            fill.color = RuneCardPalette.border(rarity)
            c.drawRoundRect(bl, barTop, bl + (br - bl) * frac, barTop + barH, barH / 2f, barH / 2f, fill)
        }

        // Equipped marker
        if (equipped) {
            text.color = RuneCardPalette.RARE_BANNER; text.textSize = w * 0.085f
            c.drawText("EQUIPPED", w / 2f, h * 0.975f, text)
        }

        // Stage lock: dim veil plus a crisp "STAGE X" badge with a small padlock
        if (locked) {
            fill.color = RuneCardPalette.LOCK_VEIL
            cutFrame(rect, cut, dp(1f)); c.drawPath(path, fill)
            val bw = w * 0.78f; val bh = h * 0.13f
            val bx = (w - bw) / 2f; val by = sigilCySaved - bh / 2f
            fill.color = RuneCardPalette.LOCK_BADGE
            c.drawRoundRect(bx, by, bx + bw, by + bh, bh * 0.25f, bh * 0.25f, fill)
            stroke.color = RuneCardPalette.LOCK_EDGE; stroke.strokeWidth = dp(1.2f)
            c.drawRoundRect(bx, by, bx + bw, by + bh, bh * 0.25f, bh * 0.25f, stroke)
            text.color = RuneCardPalette.LOCK_TEXT; text.typeface = Fonts.typeface(bold = true)
            text.textSize = bh * 0.56f
            val label = "STAGE " + lockStage
            val tw = text.measureText(label)
            val lockW = bh * 0.42f
            val total = tw + lockW * 1.5f
            val lx = w / 2f - total / 2f
            drawPadlock(c, lx, by + bh / 2f, lockW)
            text.textAlign = Paint.Align.LEFT
            c.drawText(label, lx + lockW * 1.5f, by + bh / 2f + text.textSize * 0.36f, text)
            text.textAlign = Paint.Align.CENTER
        }

        // Badge
        val b = badge
        if (b != null) {
            val bw = w * 0.62f; val bh = h * 0.11f
            val bx = w - bw * 0.92f; val by = bannerTop + bannerH * 0.55f
            fill.color = if (b == "NEW") RuneCardPalette.BADGE_NEW else RuneCardPalette.BADGE_RANK
            c.save(); c.rotate(-8f, bx + bw / 2f, by + bh / 2f)
            c.drawRect(bx, by, bx + bw, by + bh, fill)
            stroke.color = RuneCardPalette.INK; stroke.strokeWidth = dp(1f)
            c.drawRect(bx, by, bx + bw, by + bh, stroke)
            text.color = RuneCardPalette.INK; text.textSize = bh * 0.66f
            c.drawText(b, bx + bw / 2f, by + bh * 0.74f, text)
            c.restore()
        }
    }

    private fun wrap(name: String, maxW: Float): List<String> {
        if (text.measureText(name) <= maxW) return listOf(name)
        val words = name.split(" ")
        if (words.size < 3) return listOf(name)
        // "Rune of X" -> "Rune of" / "X"
        return listOf(words.dropLast(1).joinToString(" "), words.last())
    }

    /** Small padlock glyph: shackle arc over a rounded body, in Burnished Gold. */
    private fun drawPadlock(c: Canvas, left: Float, cy: Float, size: Float) {
        val bodyTop = cy - size * 0.05f
        stroke.color = RuneCardPalette.LOCK_TEXT; stroke.strokeWidth = dp(1.2f)
        rect.set(left + size * 0.2f, cy - size * 0.62f, left + size * 0.8f, cy + size * 0.2f)
        c.drawArc(rect, 180f, 180f, false, stroke)
        fill.color = RuneCardPalette.LOCK_TEXT
        c.drawRoundRect(left, bodyTop, left + size, cy + size * 0.55f, size * 0.15f, size * 0.15f, fill)
    }

    private fun star(c: Canvas, cx: Float, cy: Float, r: Float) {
        path.reset()
        for (i in 0 until 10) {
            val rr = if (i % 2 == 0) r else r * 0.45f
            val a = Math.toRadians(-90.0 + i * 36.0)
            val px = cx + rr * cos(a).toFloat(); val py = cy + rr * sin(a).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        c.drawPath(path, fill)
    }

    private fun diamond(c: Canvas, cx: Float, cy: Float, r: Float) {
        path.reset()
        path.moveTo(cx, cy - r); path.lineTo(cx + r, cy); path.lineTo(cx, cy + r); path.lineTo(cx - r, cy); path.close()
        c.drawPath(path, fill)
    }

    /** Card back: dark forged bronze plate with a gold geometric crest. */
    private fun drawBack(c: Canvas, cut: Float, empty: Boolean) {
        val w = width.toFloat(); val h = height.toFloat()
        fill.shader = LinearGradient(0f, 0f, 0f, h, RuneCardPalette.BACK_TOP, RuneCardPalette.BACK_BOTTOM, Shader.TileMode.CLAMP)
        cutFrame(rect, cut); c.drawPath(path, fill); fill.shader = null
        stroke.color = if (empty) RuneCardPalette.GOLD_DARK else RuneCardPalette.RARE_BORDER
        stroke.strokeWidth = dp(1.8f)
        cutFrame(rect, cut); c.drawPath(path, stroke)
        if (empty) {
            text.color = RuneCardPalette.GOLD_DARK; text.textSize = w * 0.13f; text.typeface = Fonts.typeface(bold = false)
            c.drawText("Empty", w / 2f, h / 2f + text.textSize * 0.35f, text)
            return
        }
        stroke.color = RuneCardPalette.GOLD_DARK; stroke.strokeWidth = dp(0.8f)
        cutFrame(rect, cut * 0.8f, dp(4f)); c.drawPath(path, stroke)
        // Lattice of small diamonds
        val step = w * 0.18f
        stroke.color = 0x559C824A
        var y = rect.top + step
        while (y < rect.bottom - step * 0.5f) {
            var x = rect.left + step
            while (x < rect.right - step * 0.4f) {
                path.reset()
                path.moveTo(x, y - step * 0.28f); path.lineTo(x + step * 0.28f, y); path.lineTo(x, y + step * 0.28f); path.lineTo(x - step * 0.28f, y); path.close()
                c.drawPath(path, stroke)
                x += step
            }
            y += step
        }
        val cx = w / 2f; val cy = h / 2f; val rr = min(w, h) * 0.24f
        stroke.color = RuneCardPalette.RARE_BANNER; stroke.strokeWidth = dp(1.6f)
        c.drawCircle(cx, cy, rr, stroke)
        stroke.color = RuneCardPalette.EPIC_BORDER; stroke.strokeWidth = dp(1.2f)
        path.reset()
        for (i in 0 until 6) {
            val a = Math.toRadians(-90.0 + i * 60.0)
            val px = cx + rr * 0.78f * cos(a).toFloat(); val py = cy + rr * 0.78f * sin(a).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close(); c.drawPath(path, stroke)
        fill.color = RuneCardPalette.EPIC_BORDER
        diamond(c, cx, cy, rr * 0.32f)
    }

    /** Unique sigil per rune: a frame shape from the rarity plus inner strokes from the rune index. */
    private fun drawSigil(c: Canvas, r: CinderRune, cx: Float, cy: Float, radius: Float, main: Int, light: Int) {
        val idx = r.ordinal
        stroke.color = main; stroke.strokeWidth = dp(if (large) 2f else 1.4f)
        c.drawCircle(cx, cy, radius, stroke)
        stroke.color = light; stroke.strokeWidth = dp(1f)
        c.drawCircle(cx, cy, radius * 0.82f, stroke)
        val sides = when (r.rarity) { RuneRarity.COMMON -> 4; RuneRarity.RARE -> 6; RuneRarity.EPIC -> 8 }
        val rot = (idx % 4) * 15.0
        stroke.color = main; stroke.strokeWidth = dp(if (large) 2.2f else 1.6f)
        path.reset()
        for (i in 0 until sides) {
            val a = Math.toRadians(-90.0 + rot + i * 360.0 / sides)
            val px = cx + radius * 0.66f * cos(a).toFloat(); val py = cy + radius * 0.66f * sin(a).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close(); c.drawPath(path, stroke)
        // Inner spokes: count varies per rune
        val spokes = 3 + idx % 5
        stroke.color = light; stroke.strokeWidth = dp(1.2f)
        for (i in 0 until spokes) {
            val a = Math.toRadians(-90.0 + i * 360.0 / spokes + (idx % 3) * 20.0)
            c.drawLine(cx + radius * 0.18f * cos(a).toFloat(), cy + radius * 0.18f * sin(a).toFloat(),
                cx + radius * 0.60f * cos(a).toFloat(), cy + radius * 0.60f * sin(a).toFloat(), stroke)
        }
        fill.color = if (idx % 2 == 0) RuneCardPalette.EPIC_BORDER else light
        diamond(c, cx, cy, radius * 0.17f)
    }

    companion object {
        /** Half of the flip: edge-on, then open. */
        const val FLIP_HALF_MS = 140L
    }
}
