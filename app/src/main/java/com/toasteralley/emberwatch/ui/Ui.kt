package com.toasteralley.emberwatch.ui

import android.app.Activity
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.toasteralley.emberwatch.core.Palette

fun Context.dp(v: Number) = (v.toFloat() * resources.displayMetrics.density).toInt()

/** Edge-to-edge with the content padded by system bars + display cutout. */
fun Activity.edgeToEdge(root: View) {
    WindowCompat.setDecorFitsSystemWindows(window, false)
    val l = root.paddingLeft; val t = root.paddingTop; val r = root.paddingRight; val b = root.paddingBottom
    ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
        val i = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        v.setPadding(l + i.left, t + i.top, r + i.right, b + i.bottom)
        insets
    }
}

/**
 * 1.3.58: every menu surface that used a rounded rectangle is now the shared cut-corner tile (top-left and bottom-right
 * corners cut) in the approved hub colours. The old fill / stroke arguments only pick the tile tone:
 * gold stroke or fill = maxed (gold), a solid bright ember fill = bright action, a muted / brown stroke or the dark
 * fill = dim, a heavier stroke = selected, anything else = the standard dark tile. Decorative shapes drawn with no
 * stroke (colour chips, currency dots) keep their old look. Name kept so call sites and layout stay unchanged.
 */
fun roundedBg(color: Int, strokeColor: Int, radius: Float, strokePx: Int = 2): android.graphics.drawable.Drawable {
    if (strokePx == 0) return GradientDrawable().apply { setColor(color); cornerRadius = radius; setStroke(0, strokeColor) }
    val tone = tileToneFor(color, strokeColor, strokePx, radius)
    // Call sites pass the old corner radius in px (8..18 dp); the cut follows it, bounded to 4..14 dp.
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    val cutDp = ((radius * 0.75f) / density).coerceIn(4f, 14f)
    return TileKit.drawable(density, tone, cutDp = cutDp)
}

private fun isGold(c: Int) = c == Palette.GOLD || c == 0xFFB89B4E.toInt()
private fun isBrightEmber(c: Int) = c == Palette.EMBER || c == Palette.EMBER_FILL || c == 0xFFD45F08.toInt()
/** Round outlined shape (the stage sigil ring), which is not a tile. */
fun circleBg(strokeColor: Int, strokePx: Int) = GradientDrawable().apply {
    shape = GradientDrawable.OVAL; setColor(0x00000000); setStroke(strokePx, strokeColor)
}

/** Strokes that marked a control as unusable (cannot afford / locked / off). Card outlines such as ROW_BORDER,
 *  LINE_SOFT, BORDER and LINE were only decoration, so those cards get the standard ember rim. */
private fun isDimStroke(c: Int) = c == Palette.DARK_BORDER || c == 0xFF4A3A2A.toInt() || c == 0xFF85745B.toInt()

internal fun tileToneFor(color: Int, strokeColor: Int, strokePx: Int, radius: Float): TileTone = when {
    isGold(strokeColor) || isGold(color) -> TileTone.GOLD
    isBrightEmber(color) && (color ushr 24) == 0xFF -> TileTone.BATTLE
    color == Palette.DARK_FILL || color == 0xFFDCCBAB.toInt() -> TileTone.DIM
    strokeColor != 0 && isDimStroke(strokeColor) -> TileTone.DIM
    strokePx > radius * 0.25f -> TileTone.ACTIVE
    color == Palette.LIT_FILL -> TileTone.LIT
    else -> TileTone.TILE
}

/**
 * Gives a system-style [android.app.Dialog] (AlertDialog confirmations, search, debug menus) the shared cut-corner tile
 * as its window background, top-left and bottom-right corners cut. Returns the dialog so it can be chained after show().
 */
fun <T : android.app.Dialog> T.styleTileDialog(): T {
    val d = context.resources.displayMetrics.density
    window?.setBackgroundDrawable(TileKit.drawable(d, TileTone.TILE, cutDp = 14f))
    setCanceledOnTouchOutside(true)   // small dialog: a tap outside the card closes it
    return this
}

fun Context.label(text: CharSequence, sizeSp: Float = 15f, color: Int = Palette.TEXT, bold: Boolean = false) = TextView(this).apply {
    this.text = text; textSize = sizeSp; setTextColor(color)
    typeface = Fonts.ui(bold)
}

/** [dim] keeps an enabled (tappable) button in the dark look, e.g. a shop row you cannot afford yet; it stays tappable and readable.
 *  [danger] paints the button solid ember (destructive actions such as debug Reset All). */
fun Context.emberButton(text: CharSequence, enabled: Boolean = true, dim: Boolean = false, danger: Boolean = false, onClick: () -> Unit) = Button(this).apply {
    this.text = text; isAllCaps = false; textSize = 15f
    typeface = Fonts.ui(bold = true)
    setPadding(dp(14), dp(8), dp(14), dp(8))
    minHeight = dp(44); minimumHeight = dp(44)
    minWidth = dp(72); minimumWidth = dp(72)
    styleEmber(enabled, dim, danger)
    setOnClickListener { if (isEnabled) onClick() }
}

/** (Re)applies the enabled / dim / danger look of an [emberButton]; used for in-place row updates. */
fun Button.styleEmber(enabled: Boolean, dim: Boolean = false, danger: Boolean = false) {
    isEnabled = enabled
    isClickable = enabled
    val dark = !enabled || dim
    val r = context.dp(10).toFloat()
    when {
        danger && enabled -> {
            setTextColor(Palette.TEXT)
            background = roundedBg(Palette.EMBER_FILL, Palette.EMBER, r, context.dp(2))
        }
        dark -> {   // cannot afford / maxed: near-black translucent, faint border, muted text
            setTextColor(Palette.DARK_TEXT)
            background = roundedBg(Palette.DARK_FILL, Palette.DARK_BORDER, r, context.dp(1.5f))
        }
        else -> {   // lit: translucent ember fill, crisp ember border, cream label
            setTextColor(Palette.TEXT)
            background = roundedBg(Palette.LIT_FILL, Palette.EMBER, r, context.dp(2))
        }
    }
    stateListAnimator = null
    alpha = 1f
}

/** A card row: title + description on the left, an optional action button on the right.
 *  The WHOLE card is tappable (not just the small action button) so a long title cannot
 *  push the button off-screen and swallow the only click target. [tag] and
 *  contentDescription are the title, so tests and a11y can find the row. */
fun Context.row(title: String, desc: String, action: String?, enabled: Boolean, dim: Boolean = false, danger: Boolean = false,
                hold: Hold? = null, onHoldStep: () -> Unit = {}, onHoldEnd: () -> Unit = {}, onClick: () -> Unit): View {
    /** A shop button that already shows "Lv 12 / 50" (or MAX) makes the title's own level suffix redundant. */
    fun shownTitle(title: String, action: String?) =
        if (action != null && (action.startsWith("Lv ") || action == "MAX")) {
            when {
                title.startsWith("Level ") && title.contains(" / ") -> "Emberforge"
                else -> title.replace(Regex("""\s+Lv \d+(/\d+)?$"""), "")
            }
        } else title
    val titleView = label(shownTitle(title, action), 16f, Palette.TEXT, bold = true).apply { setHorizontallyScrolling(false) }
    val descView = label(desc, 13f, Palette.TEXT_DIM).apply { setHorizontallyScrolling(false); visibility = if (desc.isEmpty()) View.GONE else View.VISIBLE }
    var button: Button? = null
    val card = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = roundedBg(Palette.ROW_FILL, Palette.ROW_BORDER, dp(12).toFloat())
        setPadding(dp(14), dp(12), dp(12), dp(12))
        minimumHeight = dp(48)
        tag = title
        contentDescription = title
        isClickable = enabled
        isFocusable = enabled
        isEnabled = true
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) }
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(titleView); addView(descView)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) {
            button = emberButton(action, enabled, dim, danger, onClick).apply { tag = "rowButton" }
            addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(10) })
        }
        if (enabled) setOnClickListener { onClick() }
    }
    if (hold != null) {
        /** In-place update after an auto-repeat buy: only this row's views change. */
        val apply = { s: RowSpec ->
            titleView.text = shownTitle(s.title, s.action)
            descView.text = s.desc; descView.visibility = if (s.desc.isEmpty()) View.GONE else View.VISIBLE
            card.tag = s.title; card.contentDescription = s.title
            card.isClickable = s.enabled; card.isFocusable = s.enabled
            button?.let { b -> b.text = s.action ?: b.text; b.styleEmber(s.enabled, s.dim, danger) }
            card.setOnClickListener(if (s.enabled) View.OnClickListener { onClick() } else null)
            card.isClickable = s.enabled
        }
        val touch = HoldTouch(card, hold, apply, onHoldStep, onHoldEnd, { msg -> android.widget.Toast.makeText(applicationContext, msg, android.widget.Toast.LENGTH_SHORT).show() })
        card.setOnTouchListener(touch)
        button?.setOnTouchListener(touch)
    }
    return card
}
