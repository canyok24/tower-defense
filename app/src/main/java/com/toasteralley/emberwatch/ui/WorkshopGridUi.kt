package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkBuy
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.HoldStep
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.StageUnlocks
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.Workshop
import com.toasteralley.emberwatch.core.WorkshopGrid
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.core.WorkshopUnlocks

/** Colours of the 1.3.43 Workshop tile grid: black base, Ember Orange accents, Warm Cream text / pop-up panel, gold when maxed. */
object WorkshopColors {
    const val TILE = 0xFF0D0A07.toInt()            // warm near-black tile
    const val TILE_MAXED = 0xFF221B0C.toInt()      // dark gold-tinted tile
    const val TILE_BORDER_DIM = 0xFF4A3A2A.toInt() // cannot afford the shown amount
    const val GOLD = Palette.GOLD
    const val CREAM = Palette.TEXT                 // #F6E7CC
    const val INK = 0xFF1A1009.toInt()             // dark text on the cream pop-up
    const val INK_SOFT = 0xFF5E4C38.toInt()
    const val EMBER_DEEP = 0xFFB44A00.toInt()      // ember text that stays readable on cream
    const val BACKDROP = 0xCC000000.toInt()        // dims everything behind the pop-up
    const val BUY_OFF = 0xFFDCCBAB.toInt()
    const val BUY_OFF_TEXT = 0xFF85745B.toInt()
}

/** Our own small ember glyph (a teardrop flame with a bright core), drawn in code. No icon set. */
class EmberGlyph(private val color: Int, private val core: Int = Palette.TEXT) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        val l = b.left.toFloat(); val t = b.top.toFloat()
        fun flame(scale: Float, c: Int) {
            val cx = l + w / 2; val bottom = t + h * (0.5f + 0.5f * scale); val top = t + h * (0.5f - 0.5f * scale)
            val r = w * 0.42f * scale
            path.reset()
            path.moveTo(cx, top)
            path.cubicTo(cx + r * 0.35f, top + (bottom - top) * 0.3f, cx + r * 1.15f, bottom - r * 1.4f, cx + r, bottom - r)
            path.cubicTo(cx + r * 0.9f, bottom, cx - r * 0.9f, bottom, cx - r, bottom - r)
            path.cubicTo(cx - r * 1.15f, bottom - r * 1.4f, cx - r * 0.35f, top + (bottom - top) * 0.3f, cx, top)
            path.close()
            paint.color = c
            canvas.drawPath(path, paint)
        }
        flame(1f, color)
        flame(0.45f, core)
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * The Workshop tile grid (ASSAULT / SHIELD / LEDGER): two columns, each tile shows the upgrade name and "Lv N" on the
 * left, the current output stat stacked over the Ember cost of the selected buy amount on the right. Maxed tiles are
 * gold with "MAXED" and no cost. A tap buys the selected buy amount at once, with no pop-up (1.3.59); press and hold
 * repeats. Tags: "wsGrid", "ws:DAMAGE" etc.
 */

/**
 * Responsive column count for the Assault / Shield / Vault (Ledger) upgrade grids, shared by the permanent
 * Workshop grid and the in-run upgrade panel. [PHONE_COLUMNS] is the count on a standard ~360 dp phone; change it to 3
 * to switch phones to three columns. Wider windows (emulator / desktop resizing) add columns:
 * 2 on < 540 dp, 3 on 540 dp+, 4 on 720 dp+.
 */
object WorkshopGridColumns {
    const val PHONE_COLUMNS = 2
    const val MEDIUM_MIN_DP = 540f
    const val WIDE_MIN_DP = 720f

    fun columnsFor(widthDp: Float): Int = when {
        widthDp >= WIDE_MIN_DP -> PHONE_COLUMNS + 2
        widthDp >= MEDIUM_MIN_DP -> PHONE_COLUMNS + 1
        else -> PHONE_COLUMNS
    }.coerceAtLeast(1)
}

object WorkshopGridUi {
    /** 1.3.55 tight spacing: gap between tiles and between rows, in dp (was 7 dp). */
    const val GRID_GAP_DP = 4
    /** Tile minimum height in dp (was 70 dp); well above the 48 dp touch target. */
    const val TILE_MIN_H_DP = 60

    fun tileTag(u: Upgrade) = "ws:${u.name}"

    fun grid(activity: Activity, tab: WorkshopTab, onHoldStep: () -> Unit, afterBuy: () -> Unit): View {
        val save = EmberwatchApp.instance.save
        val panel = WorkshopRows.panelOf(tab)
        val tier = save.bulkTier(panel)
        // Dec 26, 2026: every tile is shown; upgrades not yet unlocked with Ember show their unlock price.
        val ups = StageUnlocks.visibleWorkshop(tab, save, EmberwatchApp.instance.bypassGates)
        return ResponsiveTileGrid(activity, ups.map { u -> tile(activity, u, tier).also { bindWorkshopTileBuy(it, u, panel, onHoldStep, afterBuy) } })
            .apply { tag = "wsGrid"; setPadding(0, activity.dp(2), 0, 0) }
    }

    private fun Context.autoText(sizeSp: Int, minSp: Int, color: Int, bold: Boolean, lines: Int, gravity: Int): TextView =
        FitWordsTextView(this, sizeSp.toFloat(), minSp.toFloat(), lines).apply {
            setTextColor(color); typeface = Fonts.ui(bold); maxLines = lines; ellipsize = TextUtils.TruncateAt.END
            this.gravity = gravity; includeFontPadding = false
        }

    fun tile(ctx: Context, u: Upgrade, tier: BulkTier): View {
        val save = EmberwatchApp.instance.save
        val t = WorkshopGrid.tile(u, save, tier, EmberwatchApp.instance.bypassGates)
        // Dec 26, 2026: locked tiles stay visible but dimmed and show their Ember unlock price; a tap buys the unlock.
        val stageLocked = !Workshop.stageOpen(u, save, EmberwatchApp.instance.bypassGates)
        val nameColor = if (t.maxed) WorkshopColors.GOLD else WorkshopColors.CREAM
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            tag = tileTag(u); contentDescription = if (stageLocked) "${u.label}, ${StageUnlocks.longLabel(u)}" else "${u.label}, ${t.levelText}"
            isClickable = true; isFocusable = true
            alpha = if (stageLocked) 0.55f else 1f
            val border = when { stageLocked -> WorkshopColors.TILE_BORDER_DIM; t.maxed -> WorkshopColors.GOLD; t.affordable -> Palette.EMBER; else -> WorkshopColors.TILE_BORDER_DIM }
            background = roundedBg(if (t.maxed) WorkshopColors.TILE_MAXED else WorkshopColors.TILE, border, ctx.dp(10).toFloat(), ctx.dp(if (t.maxed) 2 else 1.5f))
            setPadding(ctx.dp(8), ctx.dp(5), ctx.dp(7), ctx.dp(5))
            minimumHeight = ctx.dp(TILE_MIN_H_DP)
            // left: name over level
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(ctx.autoText(13, 9, nameColor, true, 3, Gravity.START or Gravity.CENTER_VERTICAL).apply {
                    text = u.label; tag = "wsName"
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(40)))
                addView(ctx.label(if (stageLocked) "Locked" else t.levelText, 11f, if (t.maxed) WorkshopColors.GOLD else Palette.TEXT_DIM, bold = true).apply {
                    tag = "wsLevel"; maxLines = 1; includeFontPadding = false
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(3) })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f))
            // right: value over cost
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL
                addView(ctx.autoText(14, 8, if (t.maxed) WorkshopColors.GOLD else WorkshopColors.CREAM, true, 2, Gravity.END or Gravity.CENTER_VERTICAL).apply {
                    text = if (stageLocked) "LOCKED" else t.value; tag = "wsValue"
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(32)))
                addView(if (stageLocked) {
                    ctx.label(StageUnlocks.shortLabel(u), 12f, Palette.TEXT_DIM, bold = true).apply { tag = "wsStageLock"; gravity = Gravity.END; includeFontPadding = false }
                } else if (t.maxed) {
                    ctx.label(WorkshopGrid.MAXED_LABEL, 12f, WorkshopColors.GOLD, bold = true).apply { tag = "wsMaxed"; gravity = Gravity.END; includeFontPadding = false }
                } else costRow(ctx, t.costText ?: "", if (t.affordable) Palette.EMBER else Palette.TEXT_DIM, 12f, 10, "wsCost"),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(3) })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dp(4) })
        }
    }

    /** Re-reads the save and restyles one tile in place (level, value, cost, colours) while it is being held. */
    fun refreshTile(tile: View, u: Upgrade, tier: BulkTier) {
        val ctx = tile.context
        val save = EmberwatchApp.instance.save
        val t = WorkshopGrid.tile(u, save, tier, EmberwatchApp.instance.bypassGates)
        val g = tile as ViewGroup
        val stageLocked = !Workshop.stageOpen(u, save, EmberwatchApp.instance.bypassGates)
        if (stageLocked) return   // 1.3.66: a stage-locked tile keeps its dimmed "Stage X" look
        tile.contentDescription = "${u.label}, ${t.levelText}"
        val border = when { t.maxed -> WorkshopColors.GOLD; t.affordable -> Palette.EMBER; else -> WorkshopColors.TILE_BORDER_DIM }
        tile.background = roundedBg(if (t.maxed) WorkshopColors.TILE_MAXED else WorkshopColors.TILE, border, ctx.dp(10).toFloat(), ctx.dp(if (t.maxed) 2 else 1.5f))
        g.findViewWithTag<TextView>("wsName")?.setTextColor(if (t.maxed) WorkshopColors.GOLD else WorkshopColors.CREAM)
        g.findViewWithTag<TextView>("wsLevel")?.apply { text = t.levelText; setTextColor(if (t.maxed) WorkshopColors.GOLD else Palette.TEXT_DIM) }
        g.findViewWithTag<TextView>("wsValue")?.apply { text = t.value; setTextColor(if (t.maxed) WorkshopColors.GOLD else WorkshopColors.CREAM) }
        val cost = g.findViewWithTag<TextView>("wsCost")
        val maxed = g.findViewWithTag<TextView>("wsMaxed")
        if (t.maxed) {
            if (cost != null && maxed == null) {
                // swap the whole cost row (glyph + amount) for the gold MAXED label
                val costRowView = cost.parent as ViewGroup
                val column = costRowView.parent as ViewGroup
                val idx = column.indexOfChild(costRowView)
                val lp = costRowView.layoutParams
                column.removeViewAt(idx)
                column.addView(ctx.label(WorkshopGrid.MAXED_LABEL, 12f, WorkshopColors.GOLD, bold = true).apply { tag = "wsMaxed"; gravity = Gravity.END; includeFontPadding = false }, idx, lp)
            }
        } else if (cost != null) {
            val color = if (t.affordable) Palette.EMBER else Palette.TEXT_DIM
            cost.text = t.costText ?: ""
            cost.setTextColor(color)
            (cost.parent as? ViewGroup)?.findViewWithTag<ImageView>("emberGlyph")
                ?.setImageDrawable(EmberGlyph(color, if (color == Palette.EMBER) Palette.TEXT else Palette.BG))
        }
    }

    /** Ember glyph + amount, right-aligned. The amount TextView carries [textTag]. */
    fun costRow(ctx: Context, text: String, color: Int, sizeSp: Float, glyphDp: Int, textTag: String, alignEnd: Boolean = true): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = (if (alignEnd) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
            addView(ImageView(ctx).apply {
                setImageDrawable(EmberGlyph(color, if (color == Palette.EMBER) Palette.TEXT else Palette.BG))
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO; tag = "emberGlyph"
            }, LinearLayout.LayoutParams(ctx.dp(glyphDp), ctx.dp(glyphDp * 1.3f)).apply { marginEnd = ctx.dp(4) })
            addView(ctx.label(text, sizeSp, color, bold = true).apply { tag = textTag; maxLines = 1; includeFontPadding = false })
        }

    /**
     * Buy-amount button (top right): one chip that cycles x1 -> x10 -> x25 -> x50 -> x100 -> MAX -> x1 and remembers the
     * choice per panel in the save (same keys as the old segmented selector). Tag "bulkCycle".
     */
    fun cycleButton(ctx: Context, selected: BulkTier, onSelect: (BulkTier) -> Unit): TextView = TextView(ctx).apply {
        text = "Buy ${WorkshopGrid.tierLabel(selected)}"; tag = "bulkCycle"
        contentDescription = "Buy amount ${WorkshopGrid.tierLabel(selected)}. Tap to change"
        setTextColor(Palette.TEXT); typeface = Fonts.ui(bold = true); textSize = 14f
        gravity = Gravity.CENTER; maxLines = 1
        background = roundedBg(Palette.LIT_FILL, Palette.EMBER, ctx.dp(10).toFloat(), ctx.dp(2))
        setPadding(ctx.dp(12), 0, ctx.dp(12), 0)
        minHeight = ctx.dp(44); minimumHeight = ctx.dp(44); minWidth = ctx.dp(84); minimumWidth = ctx.dp(84)
        isClickable = true; isFocusable = true
        setOnClickListener { onSelect(WorkshopGrid.nextTier(selected)) }
    }
}

/**
 * 1.3.59 direct buy for one Workshop tile: a tap buys the panel's selected buy amount at once, with no pop-up.
 * Maxed tiles do nothing; a tap without enough Ember shows the "Not enough Ember" toast and changes nothing.
 * Press and hold on the tile repeats the buy (same hold behaviour the old details pop-up's BUY button had),
 * updating only this tile in place; the host rebuilds once when the hold ends.
 */
@SuppressLint("ClickableViewAccessibility")
fun bindWorkshopTileBuy(tile: View, u: Upgrade, panel: BulkPanel, onHoldStep: () -> Unit, afterBuy: () -> Unit) {
    val ctx = tile.context
    val save = EmberwatchApp.instance.save
    // Dec 26, 2026: a locked tile buys its Ember unlock on tap (once), then the grid rebuilds with the open tile.
    if (!Workshop.stageOpen(u, save, EmberwatchApp.instance.bypassGates)) {
        tile.setOnClickListener {
            if (WorkshopUnlocks.unlock(u, save)) afterBuy()
            else android.widget.Toast.makeText(ctx.applicationContext, "Not enough Ember to " + StageUnlocks.longLabel(u).replaceFirstChar { it.lowercase() }, android.widget.Toast.LENGTH_SHORT).show()
        }
        tile.isClickable = true
        tile.setOnTouchListener(null)
        return
    }
    fun toast(msg: String) = android.widget.Toast.makeText(ctx.applicationContext, msg, android.widget.Toast.LENGTH_SHORT).show()
    tile.setOnClickListener {
        if (WorkshopGrid.isMaxed(u, save)) return@setOnClickListener
        if (BulkBuy.buyWorkshopGrid(u, save, save.bulkTier(panel), EmberwatchApp.instance.bypassGates) == 0) { toast("Not enough Ember"); return@setOnClickListener }
        afterBuy()
    }
    val hold = Hold("Ember", {
        if (WorkshopGrid.isMaxed(u, save)) HoldStep.MAXED
        else if (BulkBuy.buyWorkshopGrid(u, save, save.bulkTier(panel), EmberwatchApp.instance.bypassGates) == 0) HoldStep.BROKE
        else if (WorkshopGrid.isMaxed(u, save)) HoldStep.MAXED else HoldStep.CONTINUE
    }, { RowSpec(u.label, "", null, true) })
    tile.setOnTouchListener(HoldTouch(tile, hold, { WorkshopGridUi.refreshTile(tile, u, save.bulkTier(panel)) }, onHoldStep, afterBuy, ::toast))
}

/**
 * TextView that picks the largest text size between [maxSp] and [minSp] at which the text fits its box in at most
 * [fitLines] lines WITHOUT splitting a word across lines (plain autosize would print "Fortificatio / n").
 */
@SuppressLint("ViewConstructor")
class FitWordsTextView(ctx: Context, private val maxSp: Float, private val minSp: Float, private val fitLines: Int) : androidx.appcompat.widget.AppCompatTextView(ctx) {
    private var fittedFor: String? = null
    private var fittedW = -1

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val h = View.MeasureSpec.getSize(heightMeasureSpec) - paddingTop - paddingBottom
        val txt = text.toString()
        if (w > 0 && (txt != fittedFor || w != fittedW)) {
            fittedFor = txt; fittedW = w
            val dm = resources.displayMetrics
            val tp = android.text.TextPaint(paint)
            var sp = maxSp
            var chosen = minSp
            while (sp >= minSp) {
                tp.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm)
                val wordsFit = txt.split(' ').all { tp.measureText(it) <= w }
                if (wordsFit) {
                    val l = android.text.StaticLayout.Builder.obtain(txt, 0, txt.length, tp, w).setIncludePad(false).build()
                    if (l.lineCount <= fitLines && (h <= 0 || View.MeasureSpec.getMode(heightMeasureSpec) == View.MeasureSpec.UNSPECIFIED || l.height <= h)) { chosen = sp; break }
                }
                sp -= 0.5f
            }
            super.setTextSize(TypedValue.COMPLEX_UNIT_SP, chosen)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}

/**
 * Vertical stack of rows of equal-width tiles. The column count follows the grid's own measured width through
 * [WorkshopGridColumns], so resizing an emulator / desktop window reflows the grid (2 columns on a ~360 dp phone,
 * 3 on 540 dp+, 4 on 720 dp+). Tiles are moved between rows only when the column count changes.
 */
class ResponsiveTileGrid(context: android.content.Context, private val tiles: List<View>) : LinearLayout(context) {
    var columns: Int = 0
        private set

    init { orientation = VERTICAL; build(WorkshopGridColumns.PHONE_COLUMNS); reflow(0) }

    private fun build(cols: Int) {
        columns = cols
        removeAllViews()
        tiles.forEach { (it.parent as? ViewGroup)?.removeView(it) }
        val gap = context.dp(WorkshopGridUi.GRID_GAP_DP)
        var i = 0
        while (i < tiles.size) {
            val row = LinearLayout(context).apply { orientation = HORIZONTAL; tag = "wsGridRow" }
            for (j in 0 until cols) {
                val lp = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (j > 0) marginStart = gap }
                if (i < tiles.size) row.addView(tiles[i], lp) else row.addView(View(context), lp)
                i++
            }
            addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = gap })
        }
    }

    private fun reflow(widthPx: Int) {
        // Before the first layout pass the grid has no width yet: estimate from the window width.
        val wPx = if (widthPx > 0) widthPx else (resources.configuration.screenWidthDp * resources.displayMetrics.density).toInt()
        if (wPx <= 0) return
        val cols = WorkshopGridColumns.columnsFor(wPx / resources.displayMetrics.density)
        if (cols != columns) build(cols)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val before = columns
        reflow(r - l - paddingLeft - paddingRight)
        if (columns != before) post { requestLayout() }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wPx = View.MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        if (wPx > 0) {
            val cols = WorkshopGridColumns.columnsFor(wPx / resources.displayMetrics.density)
            if (cols != columns) build(cols)
        } else if (columns == 0) build(WorkshopGridColumns.PHONE_COLUMNS)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
}
