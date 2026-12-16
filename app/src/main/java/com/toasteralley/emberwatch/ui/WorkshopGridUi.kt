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
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopGrid
import com.toasteralley.emberwatch.core.WorkshopTab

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
 * gold with "MAXED" and no cost. A tap opens [WorkshopPopup]; buying happens there. Tags: "wsGrid", "ws:DAMAGE" etc.
 */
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
        val ups = Upgrade.ofTab(tab)
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; tag = "wsGrid"
            setPadding(0, activity.dp(2), 0, 0)
            for (i in ups.indices step 2) {
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    for (j in 0 until 2) {
                        val u = ups.getOrNull(i + j)
                        val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (j == 0) marginEnd = activity.dp(GRID_GAP_DP) }
                        if (u == null) addView(View(activity), lp)
                        else addView(tile(activity, u, tier) { WorkshopPopup.show(activity, u, panel, onHoldStep, afterBuy) }, lp)
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(GRID_GAP_DP) })
            }
        }
    }

    private fun Context.autoText(sizeSp: Int, minSp: Int, color: Int, bold: Boolean, lines: Int, gravity: Int): TextView =
        FitWordsTextView(this, sizeSp.toFloat(), minSp.toFloat(), lines).apply {
            setTextColor(color); typeface = Fonts.ui(bold); maxLines = lines; ellipsize = TextUtils.TruncateAt.END
            this.gravity = gravity; includeFontPadding = false
        }

    fun tile(ctx: Context, u: Upgrade, tier: BulkTier, onTap: () -> Unit): View {
        val save = EmberwatchApp.instance.save
        val t = WorkshopGrid.tile(u, save, tier)
        val nameColor = if (t.maxed) WorkshopColors.GOLD else WorkshopColors.CREAM
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            tag = tileTag(u); contentDescription = "${u.label}, ${t.levelText}"
            isClickable = true; isFocusable = true
            val border = when { t.maxed -> WorkshopColors.GOLD; t.affordable -> Palette.EMBER; else -> WorkshopColors.TILE_BORDER_DIM }
            background = roundedBg(if (t.maxed) WorkshopColors.TILE_MAXED else WorkshopColors.TILE, border, ctx.dp(10).toFloat(), ctx.dp(if (t.maxed) 2 else 1.5f))
            setPadding(ctx.dp(8), ctx.dp(5), ctx.dp(7), ctx.dp(5))
            minimumHeight = ctx.dp(TILE_MIN_H_DP)
            // left: name over level
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(ctx.autoText(13, 9, nameColor, true, 3, Gravity.START or Gravity.CENTER_VERTICAL).apply {
                    text = u.label; tag = "wsName"
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(40)))
                addView(ctx.label(t.levelText, 11f, if (t.maxed) WorkshopColors.GOLD else Palette.TEXT_DIM, bold = true).apply {
                    tag = "wsLevel"; maxLines = 1; includeFontPadding = false
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(3) })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.1f))
            // right: value over cost
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.END or Gravity.CENTER_VERTICAL
                addView(ctx.autoText(14, 8, if (t.maxed) WorkshopColors.GOLD else WorkshopColors.CREAM, true, 2, Gravity.END or Gravity.CENTER_VERTICAL).apply {
                    text = t.value; tag = "wsValue"
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(32)))
                addView(if (t.maxed) {
                    ctx.label(WorkshopGrid.MAXED_LABEL, 12f, WorkshopColors.GOLD, bold = true).apply { tag = "wsMaxed"; gravity = Gravity.END; includeFontPadding = false }
                } else costRow(ctx, t.costText ?: "", if (t.affordable) Palette.EMBER else Palette.TEXT_DIM, 12f, 10, "wsCost"),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(3) })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dp(4) })
            setOnClickListener { onTap() }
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
 * Tap-for-details pop-up of one Workshop upgrade, over a dimmed backdrop: name, "Lv N", current value -> value after
 * the selected buy amount, a one-line description, the cost and a BUY button (tap buys the shown amount, press and
 * hold repeats). Tapping the backdrop or the close mark dismisses it. It sits on the activity's content root, so the
 * host panel can rebuild underneath after a buy. Tags: "wsPopup", "wsPopupCard", "wsBuy", "wsPopupClose".
 */
@SuppressLint("ViewConstructor")
class WorkshopPopup private constructor(
    private val activity: Activity,
    private val u: Upgrade,
    private val panel: BulkPanel,
    private val onHoldStep: () -> Unit,
    private val afterBuy: () -> Unit,
) : FrameLayout(activity) {
    companion object {
        const val TAG = "wsPopup"
        private fun root(a: Activity): ViewGroup? = a.findViewById(android.R.id.content)

        fun show(activity: Activity, u: Upgrade, panel: BulkPanel, onHoldStep: () -> Unit, afterBuy: () -> Unit): WorkshopPopup {
            dismiss(activity)
            val p = WorkshopPopup(activity, u, panel, onHoldStep, afterBuy)
            root(activity)?.addView(p, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            return p
        }

        /** Removes an open pop-up; true when one was open. */
        fun dismiss(activity: Activity): Boolean {
            val r = root(activity) ?: return false
            val v = r.findViewWithTag<View>(TAG) ?: return false
            (v.parent as? ViewGroup)?.removeView(v)
            return true
        }

        fun isOpen(activity: Activity): Boolean = root(activity)?.findViewWithTag<View>(TAG) != null
    }

    private val save get() = EmberwatchApp.instance.save
    private val levelChip = activity.label("", 13f, WorkshopColors.INK, bold = true).apply {
        tag = "wsPopupLevel"; setPadding(activity.dp(10), activity.dp(3), activity.dp(10), activity.dp(3))
    }
    private val valueNow = activity.label("", 20f, WorkshopColors.INK, bold = true).apply { tag = "wsPopupValue" }
    private val arrow = activity.label("  →  ", 18f, WorkshopColors.EMBER_DEEP, bold = true)
    private val valueNext = activity.label("", 20f, WorkshopColors.EMBER_DEEP, bold = true).apply { tag = "wsPopupNext" }
    private val valueCaption = activity.label("", 11f, WorkshopColors.INK_SOFT, bold = true)
    private val costHost = FrameLayout(activity)
    private val balance = activity.label("", 12f, WorkshopColors.INK_SOFT).apply { tag = "wsPopupBalance" }
    private val buy = activity.label("", 17f, WorkshopColors.INK, bold = true).apply {
        tag = "wsBuy"; gravity = Gravity.CENTER; minHeight = activity.dp(52); minimumHeight = activity.dp(52)
        isClickable = true; isFocusable = true
    }

    init {
        tag = TAG
        setBackgroundColor(WorkshopColors.BACKDROP)
        isClickable = true; isFocusable = true
        setOnClickListener { dismiss(activity) }
        val d = activity::dp
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; tag = "wsPopupCard"; isClickable = true
            background = roundedBg(WorkshopColors.CREAM, Palette.EMBER, d(18).toFloat(), d(3))
            setPadding(d(20), d(14), d(16), d(18))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(activity.label(u.label, 22f, WorkshopColors.INK, bold = true).apply { tag = "wsPopupName" },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(activity.label("✕", 20f, WorkshopColors.INK_SOFT).apply {
                    tag = "wsPopupClose"; contentDescription = "Close"; gravity = Gravity.CENTER
                    minWidth = d(48); minHeight = d(48)
                    setOnClickListener { dismiss(activity) }
                })
            })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(levelChip)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(valueCaption, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = d(14) })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(valueNow); addView(arrow); addView(valueNext)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = d(2) })
            addView(activity.label(u.displayDescription, 13.5f, WorkshopColors.INK_SOFT).apply { tag = "wsPopupDesc" },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = d(10) })
            addView(View(activity).apply { setBackgroundColor(0x33000000) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, d(1)).apply { topMargin = d(14) })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(activity.label("COST", 11f, WorkshopColors.INK_SOFT, bold = true))
                    addView(costHost)
                    addView(balance)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(buy, LinearLayout.LayoutParams(d(136), ViewGroup.LayoutParams.WRAP_CONTENT))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = d(12) })
        }
        addView(card, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            setMargins(d(22), d(24), d(22), d(24))
        })
        buy.setOnClickListener { tapBuy() }
        val hold = Hold("Ember", {
            if (WorkshopGrid.isMaxed(u, save)) HoldStep.MAXED
            else if (BulkBuy.buyWorkshopGrid(u, save, save.bulkTier(panel)) == 0) HoldStep.BROKE
            else if (WorkshopGrid.isMaxed(u, save)) HoldStep.MAXED else HoldStep.CONTINUE
        }, { RowSpec(u.label, "", null, true) })
        buy.setOnTouchListener(HoldTouch(buy, hold, { render() }, onHoldStep, { afterBuy(); render() },
            { msg -> android.widget.Toast.makeText(activity.applicationContext, msg, android.widget.Toast.LENGTH_SHORT).show() }))
        render()
    }

    private fun tapBuy() {
        if (WorkshopGrid.isMaxed(u, save)) return
        if (BulkBuy.buyWorkshopGrid(u, save, save.bulkTier(panel)) == 0) {
            android.widget.Toast.makeText(activity.applicationContext, "Not enough Ember", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        afterBuy(); render()
    }

    /** Re-reads the save and redraws every field (after a buy or each hold step). */
    fun render() {
        val tier = save.bulkTier(panel)
        val t = WorkshopGrid.tile(u, save, tier)
        val d = activity::dp
        levelChip.text = t.levelText
        levelChip.background = roundedBg(if (t.maxed) WorkshopColors.GOLD else Palette.EMBER, if (t.maxed) WorkshopColors.GOLD else Palette.EMBER, d(8).toFloat(), d(1))
        valueNow.text = t.value
        val next = t.nextValue
        arrow.visibility = if (next == null) View.GONE else View.VISIBLE
        valueNext.visibility = if (next == null) View.GONE else View.VISIBLE
        valueNext.text = next ?: ""
        valueCaption.text = if (t.maxed) "OUTPUT (MAXED)" else "OUTPUT  NOW → +${t.quote.levels} LV"
        costHost.removeAllViews()
        costHost.addView(if (t.maxed) activity.label("—", 18f, WorkshopColors.INK_SOFT, bold = true).apply { tag = "wsPopupCost" }
            else WorkshopGridUi.costRow(activity, t.costText ?: "", if (t.affordable) WorkshopColors.EMBER_DEEP else WorkshopColors.INK_SOFT, 18f, 13, "wsPopupCost", alignEnd = false))
        balance.text = "You have ${NumberFormat.compact(save.ember)}"
        when {
            t.maxed -> {
                buy.text = WorkshopGrid.MAXED_LABEL; buy.isEnabled = false
                buy.setTextColor(WorkshopColors.INK); buy.background = roundedBg(WorkshopColors.GOLD, 0xFFB89B4E.toInt(), d(12).toFloat(), d(2))
            }
            t.affordable -> {
                buy.text = "BUY ${WorkshopGrid.tierLabel(tier)}"; buy.isEnabled = true
                buy.setTextColor(WorkshopColors.INK); buy.background = roundedBg(Palette.EMBER, 0xFFD45F08.toInt(), d(12).toFloat(), d(2))
            }
            else -> {
                buy.text = "BUY ${WorkshopGrid.tierLabel(tier)}"; buy.isEnabled = true   // still tappable: says "Not enough Ember"
                buy.setTextColor(WorkshopColors.BUY_OFF_TEXT); buy.background = roundedBg(WorkshopColors.BUY_OFF, WorkshopColors.BUY_OFF_TEXT, d(12).toFloat(), d(1))
            }
        }
        buy.contentDescription = buy.text
    }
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
