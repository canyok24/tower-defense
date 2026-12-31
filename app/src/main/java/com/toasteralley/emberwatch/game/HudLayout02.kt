package com.toasteralley.emberwatch.game

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.Ancients
import com.toasteralley.emberwatch.core.BellowsDraw
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.GameSpeeds
import com.toasteralley.emberwatch.core.MobProfiles
import com.toasteralley.emberwatch.core.MobShape
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.RunShop
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WaveRules
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.ui.Fonts
import kotlin.math.ceil
import kotlin.math.max

/**
 * Locked in-run HUD redesign: HUD Dock Layout 02, Placement 13, crisp translucent slide-up tabs.
 *
 * Strictly warm Ember/Brass/Obsidian palette on #000000 (zero blue or purple pixels):
 * - Slim tall right-edge Ember Glass Dock (Resume / Emberwatch / End Run) with frosted pull-tab.
 * - Speed badge in bottom-right of battlefield above the pedestal.
 * - Tower Pedestal Bar (2 cols x 3 rows: CASH / EMBER / DIAMONDS | WAVE / MOB ATK / MOB HP) with top handle pill.
 * - Placement 13 Health & Buy Multiplier Rail (STAGE N -> HEALTH -> bar -> cur/max -> BUY -> multiplier chips).
 * - 4-across translucent upgrade cards (Assault / Shield / Vault) and 4-across Ancients tab (9 Ancients).
 * - 4 permanent riveted bottom tabs (ASSAULT / SHIELD / VAULT / ANCIENTS), never covered by combat UI.
 */
internal object HudLayout02 {

    // Palette — strictly R >= G >= B (0 blue/purple pixels)
    const val EMBER = 0xFFFF7A1A.toInt()
    const val CREAM = 0xFFF6E7CC.toInt()
    const val HAIR = 0xFFD8A24A.toInt()
    const val HAIR_D = 0xFFC8943E.toInt()
    const val AMBER = 0xFFFFD28A.toInt()
    const val DIM = 0xFFB9A486.toInt()
    const val IRON_F = 0xFF16120E.toInt()
    const val IRON_F2 = 0xFF1F1913.toInt()
    const val IRON_EDGE = 0xFF6E4A22.toInt()
    const val INNER_EDGE = 0xFF3A2A18.toInt()
    const val PED_BG = 0xFF1A140E.toInt()
    const val CONSOLE_BG = 0xFF0B0907.toInt()
    const val ACTIVE_CHIP = 0xFF33200A.toInt()
    const val ACTIVE_TAB = 0xFF241808.toInt()
    const val BAR_TRACK = 0xFF2A1A10.toInt()
    const val DIVIDER = 0xFF3A2E22.toInt()
    const val RIVET_FILL = 0xFF2A1E10.toInt()
    const val RIVET_PED = 0xFF6E5228.toInt()
    const val ATK_COL = 0xFFFF9A4A.toInt()
    const val HP_COL = 0xFFFFB070.toInt()
    const val WHITE = 0xFFFFFFFF.toInt()
    const val FLAG_FILL = 0xFFE5392E.toInt()
    const val FLAG_STROKE = 0xFFFF3B30.toInt()
    const val END_FILL_RGB = 0x002A120C
    const val PILL_FILL_RGB = 0x00241B12
    const val FROST_RGB = 0x00120D09
    const val BACK_RGB = 0x000E0A07

    const val GLASS_A = 166       // ~65% obsidian glass dock
    const val BACK_A = 118        // ~46% translucent drawer backdrop
    const val PLATE_A = 20        // translucent card fill when expanded
    const val PED_A = 70          // translucent pedestal fill when expanded
    const val CONSOLE_A = 40      // translucent console fill when expanded

    fun withAlpha(color: Int, alpha: Int): Int =
        ((alpha.coerceIn(0, 255)) shl 24) or (color and 0x00FFFFFF)

    fun chamPath(x: Float, y: Float, w: Float, h: Float, cut: Float, out: Path = Path()): Path {
        val c = cut.coerceAtMost(minOf(w, h) * 0.45f).coerceAtLeast(0f)
        out.reset()
        out.moveTo(x + c, y)
        out.lineTo(x + w - c, y)
        out.lineTo(x + w, y + c)
        out.lineTo(x + w, y + h - c)
        out.lineTo(x + w - c, y + h)
        out.lineTo(x + c, y + h)
        out.lineTo(x, y + h - c)
        out.lineTo(x, y + c)
        out.close()
        return out
    }

    fun drawCham(
        c: Canvas, x: Float, y: Float, w: Float, h: Float, cut: Float,
        fillPaint: Paint, strokePaint: Paint,
        fillColor: Int?, outlineColor: Int?, strokeWidth: Float = 2f,
        path: Path = Path()
    ) {
        chamPath(x, y, w, h, cut, path)
        if (fillColor != null) {
            fillPaint.color = fillColor
            c.drawPath(path, fillPaint)
        }
        if (outlineColor != null && strokeWidth > 0f) {
            strokePaint.color = outlineColor
            strokePaint.strokeWidth = strokeWidth
            c.drawPath(path, strokePaint)
        }
    }

    fun drawRivet(c: Canvas, cx: Float, cy: Float, r: Float, fillPaint: Paint, strokePaint: Paint, s: Float) {
        fillPaint.color = RIVET_FILL
        c.drawCircle(cx, cy, r, fillPaint)
        strokePaint.color = HAIR_D
        strokePaint.strokeWidth = 1.5f * s
        c.drawCircle(cx, cy, r, strokePaint)
        fillPaint.color = AMBER
        c.drawCircle(cx - r * 0.15f, cy - r * 0.2f, r * 0.28f, fillPaint)
    }

    fun drawCleanPlate(
        c: Canvas, x: Float, y: Float, w: Float, h: Float, cut: Float,
        fillPaint: Paint, strokePaint: Paint, s: Float,
        fillColor: Int = IRON_F, outlineColor: Int = HAIR_D,
        width: Float = 3f, expanded: Boolean = false
    ) {
        val f = if (expanded && ((fillColor ushr 24) == 255)) withAlpha(fillColor, PLATE_A) else fillColor
        drawCham(c, x, y, w, h, cut, fillPaint, strokePaint, f, outlineColor, width * s)
        val inset = 7f * s
        drawCham(c, x + inset, y + inset, w - 2f * inset, h - 2f * inset, max(4f * s, cut - inset * 0.6f),
            fillPaint, strokePaint, null, INNER_EDGE, 1.5f * s)
    }

    fun drawRivetedPlate(
        c: Canvas, x: Float, y: Float, w: Float, h: Float, cut: Float,
        fillPaint: Paint, strokePaint: Paint, s: Float,
        fillColor: Int = IRON_F, outlineColor: Int = HAIR_D,
        width: Float = 3f, active: Boolean = false, rv: Float = 5f, expanded: Boolean = false
    ) {
        val outCol = if (active) EMBER else outlineColor
        val f = if (expanded && ((fillColor ushr 24) == 255)) withAlpha(fillColor, PLATE_A) else fillColor
        drawCham(c, x, y, w, h, cut, fillPaint, strokePaint, f, outCol, (width + if (active) 1f else 0f) * s)
        val inset = 7f * s
        drawCham(c, x + inset, y + inset, w - 2f * inset, h - 2f * inset, max(4f * s, cut - inset * 0.6f),
            fillPaint, strokePaint, null, INNER_EDGE, 1.5f * s)
        val d = cut + 8f * s
        val rr = rv * s
        drawRivet(c, x + d, y + d * 0.8f, rr, fillPaint, strokePaint, s)
        drawRivet(c, x + w - d, y + d * 0.8f, rr, fillPaint, strokePaint, s)
        drawRivet(c, x + d, y + h - d * 0.8f, rr, fillPaint, strokePaint, s)
        drawRivet(c, x + w - d, y + h - d * 0.8f, rr, fillPaint, strokePaint, s)
    }

    fun fitText(paint: Paint, label: String, maxSize: Float, maxWidth: Float, minSize: Float = 10f): Float {
        var sz = maxSize
        paint.textSize = sz
        while (sz > minSize && paint.measureText(label) > maxWidth) {
            sz -= 1f
            paint.textSize = sz
        }
        return sz
    }

    fun baselineCenter(paint: Paint, cy: Float): Float =
        cy - (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2f

    // ---- Custom vector icons (0 blue/purple pixels) ----

    fun drawCoinIcon(c: Canvas, cx: Float, cy: Float, r: Float, col: Int, fillPaint: Paint, strokePaint: Paint) {
        strokePaint.color = col
        strokePaint.strokeWidth = max(2f, r * 0.22f)
        c.drawCircle(cx, cy, r, strokePaint)
        fillPaint.color = col
        c.drawCircle(cx, cy, r * 0.35f, fillPaint)
    }

    fun drawEmberDropIcon(c: Canvas, cx: Float, cy: Float, r: Float, col: Int, fillPaint: Paint) {
        val p = Path().apply {
            moveTo(cx, cy - r * 1.15f)
            lineTo(cx + r * 0.8f, cy + r * 0.1f)
            lineTo(cx + r * 0.45f, cy + r * 0.95f)
            lineTo(cx - r * 0.45f, cy + r * 0.95f)
            lineTo(cx - r * 0.8f, cy + r * 0.1f)
            close()
        }
        fillPaint.color = col
        c.drawPath(p, fillPaint)
        val inner = Path().apply {
            moveTo(cx, cy - r * 0.3f)
            lineTo(cx + r * 0.35f, cy + r * 0.35f)
            lineTo(cx, cy + r * 0.7f)
            lineTo(cx - r * 0.35f, cy + r * 0.35f)
            close()
        }
        fillPaint.color = AMBER
        c.drawPath(inner, fillPaint)
    }

    fun drawDiamondIcon(c: Canvas, cx: Float, cy: Float, r: Float, col: Int, strokePaint: Paint) {
        val p = Path().apply {
            moveTo(cx - r, cy - r * 0.35f)
            lineTo(cx - r * 0.5f, cy - r * 0.9f)
            lineTo(cx + r * 0.5f, cy - r * 0.9f)
            lineTo(cx + r, cy - r * 0.35f)
            lineTo(cx, cy + r)
            close()
        }
        strokePaint.color = col
        strokePaint.strokeWidth = max(2f, r * 0.22f)
        c.drawPath(p, strokePaint)
        strokePaint.strokeWidth = max(1.5f, r * 0.14f)
        c.drawLine(cx - r, cy - r * 0.35f, cx + r, cy - r * 0.35f, strokePaint)
    }

    fun drawWaveIcon(c: Canvas, cx: Float, cy: Float, r: Float, strokePaint: Paint) {
        val p = Path().apply {
            moveTo(cx - r * 0.9f, cy - r * 0.8f)
            lineTo(cx + r * 0.9f, cy - r * 0.8f)
            lineTo(cx, cy + r * 0.9f)
            close()
        }
        strokePaint.color = EMBER
        strokePaint.strokeWidth = max(2f, r * 0.26f)
        c.drawPath(p, strokePaint)
    }

    fun drawMobAtkIcon(c: Canvas, cx: Float, cy: Float, r: Float, strokePaint: Paint) {
        strokePaint.color = ATK_COL
        strokePaint.strokeWidth = max(2f, r * 0.28f)
        c.drawLine(cx - r * 0.8f, cy + r * 0.8f, cx + r * 0.8f, cy - r * 0.8f, strokePaint)
        c.drawLine(cx + r * 0.8f, cy + r * 0.8f, cx - r * 0.8f, cy - r * 0.8f, strokePaint)
    }

    fun drawMobHpIcon(c: Canvas, cx: Float, cy: Float, r: Float, strokePaint: Paint) {
        val p = Path().apply {
            moveTo(cx - r * 0.85f, cy - r * 0.7f)
            lineTo(cx + r * 0.85f, cy - r * 0.7f)
            lineTo(cx + r * 0.85f, cy + r * 0.1f)
            lineTo(cx, cy + r * 0.95f)
            lineTo(cx - r * 0.85f, cy + r * 0.1f)
            close()
        }
        strokePaint.color = HP_COL
        strokePaint.strokeWidth = max(2f, r * 0.26f)
        c.drawPath(p, strokePaint)
    }

    fun drawPlayIcon(c: Canvas, cx: Float, cy: Float, sz: Float, col: Int, fillPaint: Paint) {
        val p = Path().apply {
            moveTo(cx - sz * 0.36f, cy - sz * 0.52f)
            lineTo(cx + sz * 0.50f, cy)
            lineTo(cx - sz * 0.36f, cy + sz * 0.52f)
            close()
        }
        fillPaint.color = col
        c.drawPath(p, fillPaint)
    }

    fun drawHomeIcon(c: Canvas, cx: Float, cy: Float, sz: Float, col: Int, strokePaint: Paint, s: Float) {
        strokePaint.color = col
        strokePaint.strokeWidth = 3.5f * s
        val roof = Path().apply {
            moveTo(cx - sz * 0.6f, cy - sz * 0.02f)
            lineTo(cx, cy - sz * 0.58f)
            lineTo(cx + sz * 0.6f, cy - sz * 0.02f)
            close()
        }
        c.drawPath(roof, strokePaint)
        c.drawRect(cx - sz * 0.4f, cy - sz * 0.05f, cx + sz * 0.4f, cy + sz * 0.52f, strokePaint)
        strokePaint.strokeWidth = 2.8f * s
        c.drawRect(cx - sz * 0.12f, cy + sz * 0.18f, cx + sz * 0.12f, cy + sz * 0.52f, strokePaint)
    }

    fun drawFlagIcon(c: Canvas, cx: Float, cy: Float, sz: Float, fillPaint: Paint, strokePaint: Paint, s: Float) {
        strokePaint.color = FLAG_STROKE
        strokePaint.strokeWidth = 4.2f * s
        c.drawLine(cx - sz * 0.42f, cy - sz * 0.58f, cx - sz * 0.42f, cy + sz * 0.58f, strokePaint)
        val p = Path().apply {
            moveTo(cx - sz * 0.42f, cy - sz * 0.56f)
            lineTo(cx + sz * 0.52f, cy - sz * 0.56f)
            lineTo(cx + sz * 0.30f, cy - sz * 0.16f)
            lineTo(cx + sz * 0.52f, cy + sz * 0.24f)
            lineTo(cx - sz * 0.42f, cy + sz * 0.24f)
            close()
        }
        fillPaint.color = FLAG_FILL
        c.drawPath(p, fillPaint)
        strokePaint.color = FLAG_STROKE
        strokePaint.strokeWidth = 2f * s
        c.drawPath(p, strokePaint)
    }

    // ---- Speed Badge ----

    fun drawSpeedBadge(c: Canvas, r: RectF, e: GameEngine, fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float) {
        if (r.isEmpty) return
        drawCham(c, r.left, r.top, r.width(), r.height(), 22f * s, fillPaint, strokePaint,
            withAlpha(PED_BG, 240), HAIR, 3f * s)
        val speedLabel = GameSpeeds.label(e.speed).replace("x", "×") + if (e.rapidActive) "!" else ""
        textPaint.textAlign = Paint.Align.CENTER
        Fonts.applyRun(textPaint, bold = true)
        fitText(textPaint, speedLabel, 44f * s, r.width() - 24f * s, 18f * s)
        textPaint.color = EMBER
        c.drawText(speedLabel, r.centerX(), baselineCenter(textPaint, r.top + r.height() * 0.40f), textPaint)
        textPaint.textSize = 21f * s
        textPaint.color = HAIR
        c.drawText("SPEED", r.centerX(), baselineCenter(textPaint, r.top + r.height() * 0.77f), textPaint)
        textPaint.textAlign = Paint.Align.LEFT
    }

    // ---- Right-Edge Ember Glass Dock ----

    fun drawRightDock(
        c: Canvas, w: Float,
        dockOpen: Boolean,
        dockRect: RectF,
        toggleRect: RectF,
        resumeBtn: RectF,
        hubBtn: RectF,
        endBtn: RectF,
        fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float
    ) {
        val hy = toggleRect.centerY()
        if (dockOpen) {
            drawCham(c, dockRect.left, dockRect.top, dockRect.width() + 4f * s, dockRect.height(), 24f * s,
                fillPaint, strokePaint, withAlpha(FROST_RGB, GLASS_A), HAIR, 2.5f * s)
            drawCham(c, dockRect.left + 8f * s, dockRect.top + 8f * s, dockRect.width() - 12f * s, dockRect.height() - 16f * s,
                18f * s, fillPaint, strokePaint, null, withAlpha(RIVET_PED, 170), 1.5f * s)

            // Left-edge frosted pull-tab with collapse chevron >
            val tabW = 30f * s
            val dx = dockRect.left
            val tabPath = Path().apply {
                moveTo(dx, hy - 64f * s)
                lineTo(dx - tabW, hy - 46f * s)
                lineTo(dx - tabW, hy + 46f * s)
                lineTo(dx, hy + 64f * s)
                close()
            }
            fillPaint.color = withAlpha(FROST_RGB, GLASS_A + 10)
            c.drawPath(tabPath, fillPaint)
            strokePaint.color = HAIR
            strokePaint.strokeWidth = 2.5f * s
            c.drawLine(dx, hy - 64f * s, dx - tabW, hy - 46f * s, strokePaint)
            c.drawLine(dx - tabW, hy - 46f * s, dx - tabW, hy + 46f * s, strokePaint)
            c.drawLine(dx - tabW, hy + 46f * s, dx, hy + 64f * s, strokePaint)

            val tx = dx - tabW / 2f
            strokePaint.color = CREAM
            strokePaint.strokeWidth = 5.5f * s
            strokePaint.strokeCap = Paint.Cap.ROUND
            c.drawLine(tx - 7f * s, hy - 18f * s, tx + 7f * s, hy, strokePaint)
            c.drawLine(tx + 7f * s, hy, tx - 7f * s, hy + 18f * s, strokePaint)
            strokePaint.strokeCap = Paint.Cap.BUTT

            drawDockPill(c, resumeBtn, "play", "Resume", false, fillPaint, strokePaint, textPaint, s)
            drawDockPill(c, hubBtn, "home", "Emberwatch", false, fillPaint, strokePaint, textPaint, s)
            drawDockPill(c, endBtn, "flag", "End Run", true, fillPaint, strokePaint, textPaint, s)
        } else {
            val ctw = 34f * s
            val cx0 = w - ctw
            val tabPath = Path().apply {
                moveTo(w, hy - 70f * s)
                lineTo(cx0 + 10f * s, hy - 70f * s)
                lineTo(cx0, hy - 58f * s)
                lineTo(cx0, hy + 58f * s)
                lineTo(cx0 + 10f * s, hy + 70f * s)
                lineTo(w, hy + 70f * s)
                close()
            }
            fillPaint.color = withAlpha(FROST_RGB, GLASS_A + 10)
            c.drawPath(tabPath, fillPaint)
            strokePaint.color = HAIR
            strokePaint.strokeWidth = 2.5f * s
            c.drawPath(tabPath, strokePaint)
            val tx = cx0 + ctw / 2f
            strokePaint.color = CREAM
            strokePaint.strokeWidth = 5.5f * s
            strokePaint.strokeCap = Paint.Cap.ROUND
            c.drawLine(tx + 7f * s, hy - 18f * s, tx - 7f * s, hy, strokePaint)
            c.drawLine(tx - 7f * s, hy, tx + 7f * s, hy + 18f * s, strokePaint)
            strokePaint.strokeCap = Paint.Cap.BUTT
        }
    }

    private fun drawDockPill(
        c: Canvas, r: RectF, iconName: String, label: String, isEnd: Boolean,
        fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float
    ) {
        val fCol = if (isEnd) withAlpha(END_FILL_RGB, 150) else withAlpha(PILL_FILL_RGB, 140)
        val oCol = if (isEnd) withAlpha(FLAG_FILL, 220) else withAlpha(HAIR_D, 210)
        drawCham(c, r.left, r.top, r.width(), r.height(), 16f * s, fillPaint, strokePaint, fCol, oCol, 2.5f * s)
        val icx = r.centerX()
        val icy = r.top + r.height() * 0.37f
        val isz = 48f * s
        when (iconName) {
            "play" -> drawPlayIcon(c, icx, icy, isz, WHITE, fillPaint)
            "home" -> drawHomeIcon(c, icx, icy, isz, WHITE, strokePaint, s)
            "flag" -> drawFlagIcon(c, icx, icy, isz, fillPaint, strokePaint, s)
        }
        textPaint.textAlign = Paint.Align.CENTER
        Fonts.applyRun(textPaint, bold = true)
        fitText(textPaint, label, 26f * s, r.width() - 16f * s, 14f * s)
        textPaint.color = if (isEnd) EMBER else WHITE
        c.drawText(label, r.centerX(), baselineCenter(textPaint, r.top + r.height() * 0.78f), textPaint)
        textPaint.textAlign = Paint.Align.LEFT
    }

    // ---- Tower Pedestal Bar ----

    fun drawPedestal(
        c: Canvas, ped: RectF, w: Float, e: GameEngine, expanded: Boolean,
        fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float
    ) {
        fillPaint.color = if (expanded) withAlpha(PED_BG, PED_A) else PED_BG
        c.drawRect(ped, fillPaint)
        strokePaint.color = HAIR; strokePaint.strokeWidth = 3f * s
        c.drawLine(0f, ped.top, w, ped.top, strokePaint)
        strokePaint.color = RIVET_PED; strokePaint.strokeWidth = 1f * s
        c.drawLine(0f, ped.top + 8f * s, w, ped.top + 8f * s, strokePaint)
        strokePaint.strokeWidth = 2f * s
        c.drawLine(0f, ped.bottom, w, ped.bottom, strokePaint)

        // Centered chamfered drawer handle lip
        drawCham(c, w / 2f - 58f * s, ped.top - 10f * s, 116f * s, 18f * s, 6f * s,
            fillPaint, strokePaint, ACTIVE_TAB, HAIR, 2f * s)
        strokePaint.color = EMBER; strokePaint.strokeWidth = 3f * s
        c.drawLine(w / 2f - 26f * s, ped.top - 1f * s, w / 2f + 26f * s, ped.top - 1f * s, strokePaint)

        // Small decorative rivets along top edge
        var rx = 40f * s
        while (rx < w - 20f * s) {
            fillPaint.color = RIVET_PED
            c.drawCircle(rx, ped.top + 22f * s, 4.5f * s, fillPaint)
            strokePaint.color = HAIR; strokePaint.strokeWidth = 1f * s
            c.drawCircle(rx, ped.top + 22f * s, 4.5f * s, strokePaint)
            rx += 125f * s
        }

        // Center vertical divider
        strokePaint.color = DIVIDER; strokePaint.strokeWidth = 2f * s
        c.drawLine(w / 2f, ped.top + 30f * s, w / 2f, ped.bottom - 22f * s, strokePaint)

        val rowYs = floatArrayOf(ped.top + 48f * s, ped.top + 92f * s, ped.top + 136f * s)
        val lr = w / 2f - 35f * s
        val wx = w / 2f + 35f * s
        val edge = w - 34f * s
        val iconR = 13.5f * s

        // Left column: CASH, EMBER, DIAMONDS (strictly Diamonds, never Gems)
        val cashVal = "$" + NumberFormat.compact(e.cash)
        val emberVal = NumberFormat.compact(e.runEmber)
        val diamondVal = formatDiamonds(e.save.diamonds)

        drawStatRow(c, 34f * s, rowYs[0], lr, iconR, "CASH", cashVal, CREAM, fillPaint, strokePaint, textPaint, s) { cx, cy, r ->
            drawCoinIcon(c, cx, cy, r, AMBER, fillPaint, strokePaint)
        }
        drawStatRow(c, 34f * s, rowYs[1], lr, iconR, "EMBER", emberVal, EMBER, fillPaint, strokePaint, textPaint, s) { cx, cy, r ->
            drawEmberDropIcon(c, cx, cy, r, EMBER, fillPaint)
        }
        drawStatRow(c, 34f * s, rowYs[2], lr, iconR, "DIAMONDS", diamondVal, AMBER, fillPaint, strokePaint, textPaint, s) { cx, cy, r ->
            drawDiamondIcon(c, cx, cy, r, HAIR, strokePaint)
        }

        // Right column: WAVE, MOB ATK, MOB HP
        val trooper = MobProfiles.of(MobShape.ELLIPSE)
        val mobAtk = WaveRules.finiteProduct(WaveRules.damageScale(e.wave), trooper.damage, e.stageDef.damageMult, GameEngine.ENEMY_DAMAGE_SCALE)
        val mobHp = WaveRules.finiteProduct(WaveRules.hpScale(e.wave), trooper.hp, e.stageDef.hpMult)

        drawStatRow(c, wx, rowYs[0], edge, iconR, "WAVE", e.wave.toString(), CREAM, fillPaint, strokePaint, textPaint, s) { cx, cy, r ->
            drawWaveIcon(c, cx, cy, r, strokePaint)
        }
        drawStatRow(c, wx, rowYs[1], edge, iconR, "MOB ATK", NumberFormat.compact(mobAtk), ATK_COL, fillPaint, strokePaint, textPaint, s) { cx, cy, r ->
            drawMobAtkIcon(c, cx, cy, r, strokePaint)
        }
        drawStatRow(c, wx, rowYs[2], edge, iconR, "MOB HP", NumberFormat.compact(mobHp), HP_COL, fillPaint, strokePaint, textPaint, s) { cx, cy, r ->
            drawMobHpIcon(c, cx, cy, r, strokePaint)
        }
    }

    private fun formatDiamonds(d: Long): String =
        if (d < 10_000L) "%,d".format(d) else NumberFormat.compact(d.toDouble())

    private inline fun drawStatRow(
        c: Canvas, x: Float, cy: Float, right: Float, iconR: Float,
        label: String, value: String, valColor: Int,
        fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float,
        drawIcon: (Float, Float, Float) -> Unit
    ) {
        drawIcon(x + iconR, cy, iconR)
        Fonts.applyRun(textPaint, bold = true)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 21.5f * s
        textPaint.color = HAIR_D
        c.drawText(label, x + iconR * 2f + 12f * s, baselineCenter(textPaint, cy), textPaint)

        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.textSize = 29f * s
        textPaint.color = valColor
        c.drawText(value, right, baselineCenter(textPaint, cy), textPaint)
        textPaint.textAlign = Paint.Align.LEFT
    }

    // ---- Health & Buy Multiplier Rail (Placement 13: STAGE leading into HEALTH) ----

    fun drawHealthRail(
        c: Canvas, rail: RectF, bulkBtns: Array<RectF>, e: GameEngine, activePanel: BulkPanel,
        expanded: Boolean, fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float
    ) {
        drawRivetedPlate(c, rail.left, rail.top, rail.width(), rail.height(), 14f * s,
            fillPaint, strokePaint, s, fillColor = IRON_F2, rv = 4f, expanded = expanded)
        val cy = rail.centerY()
        val chipsLeft = if (bulkBtns.isNotEmpty()) bulkBtns[0].left else rail.right - 26f * s

        Fonts.applyRun(textPaint, bold = true)
        textPaint.textAlign = Paint.Align.LEFT
        val stageText = "STAGE ${e.stage}"
        textPaint.textSize = 24f * s
        textPaint.color = EMBER
        val sx = rail.left + 32f * s
        c.drawText(stageText, sx, baselineCenter(textPaint, cy), textPaint)
        val sw = textPaint.measureText(stageText)

        val healthX = sx + sw + 20f * s
        textPaint.textSize = 24f * s
        textPaint.color = HAIR
        c.drawText("HEALTH", healthX, baselineCenter(textPaint, cy), textPaint)
        val hw = textPaint.measureText("HEALTH")

        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.textSize = 22f * s
        textPaint.color = HAIR_D
        val buyRight = chipsLeft - 12f * s
        c.drawText("BUY", buyRight, baselineCenter(textPaint, cy), textPaint)
        val buyW = textPaint.measureText("BUY")

        val hpStr = "${NumberFormat.compact(max(0.0, e.health))} / ${NumberFormat.compact(e.maxHealth)}"
        textPaint.textSize = 23f * s
        textPaint.color = CREAM
        val numRight = buyRight - buyW - 14f * s
        c.drawText(hpStr, numRight, baselineCenter(textPaint, cy), textPaint)
        val hpStrW = textPaint.measureText(hpStr)

        val bx0 = healthX + hw + 14f * s
        val bx1 = (numRight - hpStrW - 14f * s).coerceAtLeast(bx0 + 36f * s)
        val bh = 32f * s
        val barFillBg = if (expanded) withAlpha(BAR_TRACK, 140) else BAR_TRACK
        drawCham(c, bx0, cy - bh / 2f, bx1 - bx0, bh, 7f * s, fillPaint, strokePaint, barFillBg, IRON_EDGE, 2f * s)
        val frac = (e.health / e.maxHealth).toFloat().coerceIn(0f, 1f)
        val fw = (bx1 - bx0 - 8f * s) * frac
        if (fw > 2f * s) {
            drawCham(c, bx0 + 4f * s, cy - bh / 2f + 4f * s, fw, bh - 8f * s, 4f * s,
                fillPaint, strokePaint, if (e.godMode) AMBER else EMBER, null, 0f)
        }

        val selected = BellowsDraw.runTier(e.save, activePanel)
        val unlockedLevel = BellowsDraw.level(e.save)
        BulkTier.entries.forEachIndexed { i, tier ->
            val r = bulkBtns[i]
            if (r.isEmpty) return@forEachIndexed
            val unlocked = BellowsDraw.isUnlocked(unlockedLevel, tier)
            val act = unlocked && tier == selected
            val chipFill = when {
                act -> ACTIVE_CHIP
                expanded -> withAlpha(IRON_F, 140)
                else -> IRON_F
            }
            val chipOutline = when {
                act -> EMBER
                unlocked -> HAIR_D
                else -> withAlpha(IRON_EDGE, 140)
            }
            drawCham(c, r.left, r.top, r.width(), r.height(), 10f * s, fillPaint, strokePaint, chipFill, chipOutline, 2.2f * s)
            val chipLabel = if (tier == BulkTier.MAX) "MAX" else tier.label.replace("x", "×").uppercase()
            textPaint.textAlign = Paint.Align.CENTER
            fitText(textPaint, chipLabel, 23f * s, r.width() - 8f * s, 12f * s)
            textPaint.color = when {
                act -> CREAM
                unlocked -> DIM
                else -> withAlpha(DIM, 110)
            }
            c.drawText(chipLabel, r.centerX(), baselineCenter(textPaint, r.centerY()), textPaint)
        }
        textPaint.textAlign = Paint.Align.LEFT
    }

    // ---- 4-Across Upgrade Card (Assault / Shield / Vault) ----

    fun drawUpgradeCard(
        c: Canvas, r: RectF, e: GameEngine, u: Upgrade,
        fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float
    ) {
        val cell = RunShop.cell(e, u)
        val outline = if (cell.affordable) HAIR_D else withAlpha(IRON_EDGE, 190)
        drawCleanPlate(c, r.left, r.top, r.width(), r.height(), 16f * s,
            fillPaint, strokePaint, s, fillColor = IRON_F, outlineColor = outline, width = 2.8f, expanded = true)

        val cx = r.centerX()
        val maxTextW = r.width() - 28f * s
        Fonts.applyRun(textPaint, bold = true)
        textPaint.textAlign = Paint.Align.CENTER

        val name = cell.title.uppercase()
        fitText(textPaint, name, 22f * s, maxTextW, 11f * s)
        textPaint.color = if (cell.dim) withAlpha(CREAM, 175) else CREAM
        c.drawText(name, cx, baselineCenter(textPaint, r.top + r.height() * 0.16f), textPaint)

        val valueStr = cell.value.replace("x", "×")
        fitText(textPaint, valueStr, 36f * s, maxTextW, 16f * s)
        textPaint.color = if (cell.dim) withAlpha(EMBER, 175) else EMBER
        c.drawText(valueStr, cx, baselineCenter(textPaint, r.top + r.height() * 0.40f), textPaint)

        val lvStr = cell.button.uppercase()
        fitText(textPaint, lvStr, 19f * s, maxTextW, 11f * s)
        textPaint.color = DIM
        c.drawText(lvStr, cx, baselineCenter(textPaint, r.top + r.height() * 0.57f), textPaint)

        val bx = r.left + 14f * s
        val bh = 50f * s
        val by = r.bottom - bh - 14f * s
        val bw = r.width() - 28f * s
        val pillOutline = when {
            cell.maxed -> HAIR_D
            cell.affordable -> EMBER
            else -> withAlpha(IRON_EDGE, 180)
        }
        val pillFill = when {
            cell.maxed -> withAlpha(IRON_F, 150)
            cell.affordable -> withAlpha(ACTIVE_CHIP, 155)
            else -> withAlpha(IRON_F, 130)
        }
        drawCham(c, bx, by, bw, bh, 11f * s, fillPaint, strokePaint, pillFill, pillOutline, 2.2f * s)

        if (cell.maxed) {
            fitText(textPaint, "MAX", 24f * s, bw - 14f * s, 13f * s)
            textPaint.color = AMBER
            c.drawText("MAX", bx + bw / 2f, baselineCenter(textPaint, by + bh / 2f), textPaint)
        } else {
            val costStr = NumberFormat.compact(e.runUpgradeCost(u))
            val coinR = 11f * s
            drawCoinIcon(c, bx + 22f * s, by + bh / 2f, coinR, if (cell.affordable) AMBER else withAlpha(AMBER, 130), fillPaint, strokePaint)
            fitText(textPaint, costStr, 24f * s, bw - 48f * s, 13f * s)
            textPaint.color = if (cell.affordable) CREAM else withAlpha(DIM, 160)
            c.drawText(costStr, bx + 42f * s + (bw - 46f * s) / 2f, baselineCenter(textPaint, by + bh / 2f), textPaint)
        }
        textPaint.textAlign = Paint.Align.LEFT
    }

    // ---- 4-Across Ancient Card (Ancients Tab) ----

    fun drawAncientCard(
        c: Canvas, r: RectF, e: GameEngine, u: Ancient,
        fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float
    ) {
        val owned = e.has(u)
        val outline = if (owned) HAIR_D else withAlpha(IRON_EDGE, 160)
        drawCleanPlate(c, r.left, r.top, r.width(), r.height(), 16f * s,
            fillPaint, strokePaint, s, fillColor = IRON_F, outlineColor = outline, width = 2.8f, expanded = true)

        val cx = r.centerX()
        val maxTextW = r.width() - 26f * s
        Fonts.applyRun(textPaint, bold = true)
        textPaint.textAlign = Paint.Align.CENTER

        val name = u.label.uppercase()
        fitText(textPaint, name, 22f * s, maxTextW, 11f * s)
        textPaint.color = if (owned) CREAM else withAlpha(DIM, 160)
        c.drawText(name, cx, baselineCenter(textPaint, r.top + r.height() * 0.16f), textPaint)

        val headline = ancientHeadline(e, u, owned)
        fitText(textPaint, headline, 34f * s, maxTextW, 15f * s)
        textPaint.color = if (owned) EMBER else withAlpha(DIM, 130)
        c.drawText(headline, cx, baselineCenter(textPaint, r.top + r.height() * 0.40f), textPaint)

        val lv = if (owned) "LV ${Ancients.level(e.save, u, 0)}" else "LOCKED"
        fitText(textPaint, lv, 19f * s, maxTextW, 11f * s)
        textPaint.color = DIM
        c.drawText(lv, cx, baselineCenter(textPaint, r.top + r.height() * 0.57f), textPaint)

        val (statusText, isLive) = ancientStatus(e, u, owned)
        val bx = r.left + 14f * s
        val bh = 50f * s
        val by = r.bottom - bh - 14f * s
        val bw = r.width() - 28f * s
        val pillOutline = when {
            !owned -> withAlpha(IRON_EDGE, 140)
            isLive -> EMBER
            else -> HAIR_D
        }
        val pillFill = when {
            !owned -> withAlpha(IRON_F, 120)
            isLive -> withAlpha(ACTIVE_CHIP, 165)
            else -> withAlpha(ACTIVE_CHIP, 125)
        }
        drawCham(c, bx, by, bw, bh, 11f * s, fillPaint, strokePaint, pillFill, pillOutline, 2.2f * s)
        fitText(textPaint, statusText, 22f * s, bw - 14f * s, 12f * s)
        textPaint.color = when {
            !owned -> withAlpha(DIM, 140)
            isLive -> CREAM
            else -> AMBER
        }
        c.drawText(statusText, bx + bw / 2f, baselineCenter(textPaint, by + bh / 2f), textPaint)
        textPaint.textAlign = Paint.Align.LEFT
    }

    private fun ancientHeadline(e: GameEngine, u: Ancient, owned: Boolean): String {
        if (!owned) return "—"
        val v0 = e.ancients.v(u, 0)
        return when (u) {
            Ancient.EMBER_TOWER -> "×${"%.1f".format(v0)}"
            Ancient.EMBER_VORTEX -> "×5.0"
            Ancient.INFERNO_RING -> "×${NumberFormat.compact(v0)}"
            Ancient.LIGHTHOUSE -> "×${"%.1f".format(v0)}"
            Ancient.ASHFALL -> "${v0.toInt()}% SLOW"
            Ancient.FIRECHAIN -> "×${NumberFormat.compact(v0)}"
            Ancient.MAGMA_POOL -> "×${NumberFormat.compact(v0)}"
            Ancient.REQUISITION -> "×${"%.1f".format(v0)}"
            Ancient.HIVE -> "${e.hiveDroneCount} DRONES"
            else -> "×${NumberFormat.compact(v0)}"
        }
    }

    private fun ancientStatus(e: GameEngine, u: Ancient, owned: Boolean): Pair<String, Boolean> {
        if (!owned) return "LOCKED" to false
        return when (u) {
            Ancient.LIGHTHOUSE -> "ALWAYS ON" to true
            Ancient.FIRECHAIN -> "ON HIT" to true
            Ancient.EMBER_TOWER -> {
                val left = e.goldenTimer
                if (left > 0f) "ACTIVE ${ceil(left).toInt()}s" to true else cdLabel(e, u)
            }
            Ancient.EMBER_VORTEX -> {
                val left = e.blackHoleTimer
                if (left > 0f) "ACTIVE ${ceil(left).toInt()}s" to true else cdLabel(e, u)
            }
            Ancient.INFERNO_RING -> {
                if (e.deathWaves.isNotEmpty()) "ACTIVE" to true else cdLabel(e, u)
            }
            Ancient.ASHFALL -> {
                val left = e.chronoTimer
                if (left > 0f) "ACTIVE ${ceil(left).toInt()}s" to true else cdLabel(e, u)
            }
            Ancient.MAGMA_POOL -> {
                val left = e.swampTimer
                if (left > 0f) "ACTIVE ${ceil(left).toInt()}s" to true else cdLabel(e, u)
            }
            Ancient.REQUISITION -> {
                val left = e.requisitionTimer
                if (left > 0f) "ACTIVE ${ceil(left).toInt()}s" to true else cdLabel(e, u)
            }
            Ancient.HIVE -> {
                val left = e.hiveTimer
                if (left > 0f) "ACTIVE ${ceil(left).toInt()}s" to true else cdLabel(e, u)
            }
            else -> cdLabel(e, u)
        }
    }

    private fun cdLabel(e: GameEngine, u: Ancient): Pair<String, Boolean> {
        val cd = e.uwCooldown[u] ?: 0f
        return if (cd <= 0.5f) "READY" to false else "CD ${ceil(cd).toInt()}s" to false
    }

    // ---- 4 Permanent Riveted Bottom Tabs ----

    fun drawBottomTabs(
        c: Canvas, tabBtns: List<RectF>, collapsed: Boolean, activeTab: WorkshopTab, ancientsOpen: Boolean,
        w: Float, h: Float, fillPaint: Paint, strokePaint: Paint, textPaint: Paint, s: Float
    ) {
        if (tabBtns.isEmpty()) return
        val tabTop = tabBtns[0].top
        val tabBot = tabBtns[0].bottom
        fillPaint.color = CONSOLE_BG
        c.drawRect(0f, tabTop - 6f * s, w, h, fillPaint)

        val labels = arrayOf("ASSAULT", "SHIELD", "VAULT", "ANCIENTS")
        Fonts.applyRun(textPaint, bold = true)
        textPaint.textAlign = Paint.Align.CENTER
        tabBtns.forEachIndexed { i, r ->
            val act = !collapsed && when (i) {
                0 -> !ancientsOpen && activeTab == WorkshopTab.ASSAULT
                1 -> !ancientsOpen && activeTab == WorkshopTab.SHIELD
                2 -> !ancientsOpen && activeTab == WorkshopTab.LEDGER
                3 -> ancientsOpen
                else -> false
            }
            drawRivetedPlate(c, r.left, r.top, r.width(), r.height(), 16f * s,
                fillPaint, strokePaint, s, fillColor = if (act) ACTIVE_TAB else IRON_F,
                active = act, rv = 5f, expanded = false)
            val label = labels.getOrElse(i) { "" }
            fitText(textPaint, label, 33f * s, r.width() - 40f * s, 14f * s)
            textPaint.color = if (act) CREAM else DIM
            c.drawText(label, r.centerX(), baselineCenter(textPaint, (tabTop + tabBot) / 2f - 2f * s), textPaint)
            if (act) {
                fillPaint.color = EMBER
                c.drawRect(r.centerX() - 48f * s, tabBot - 14f * s, r.centerX() + 48f * s, tabBot - 8f * s, fillPaint)
            }
        }
        textPaint.textAlign = Paint.Align.LEFT
    }
}
