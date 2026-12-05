package com.toasteralley.emberwatch.ui

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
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

fun roundedBg(color: Int, strokeColor: Int, radius: Float, strokePx: Int = 2) = GradientDrawable().apply {
    setColor(color); cornerRadius = radius; setStroke(strokePx, strokeColor)
}

fun Context.label(text: CharSequence, sizeSp: Float = 15f, color: Int = Palette.TEXT, bold: Boolean = false) = TextView(this).apply {
    this.text = text; textSize = sizeSp; setTextColor(color)
    if (bold) typeface = Typeface.DEFAULT_BOLD
}

/** [dim] keeps an enabled (tappable) button visibly faded, e.g. a shop row you cannot afford yet; its text stays readable.
 *  [danger] paints the button coral (destructive actions such as debug Reset All). */
fun Context.emberButton(text: CharSequence, enabled: Boolean = true, dim: Boolean = false, danger: Boolean = false, onClick: () -> Unit) = Button(this).apply {
    this.text = text; isAllCaps = false; textSize = 15f
    isEnabled = enabled
    isClickable = enabled
    setTextColor(if (enabled) Palette.TEXT else Palette.TEXT_DIM)
    val bg = when {
        danger && enabled -> Palette.CORAL_DIM
        enabled -> 0xFF22384A.toInt()
        else -> Palette.BG_PANEL
    }
    val stroke = when {
        danger && enabled -> Palette.CORAL
        enabled -> Palette.STEEL_LIGHT
        else -> Palette.STEEL
    }
    background = roundedBg(bg, stroke, dp(10).toFloat())
    if (dim && enabled) alpha = 0.6f
    setPadding(dp(14), dp(8), dp(14), dp(8))
    minHeight = dp(44); minimumHeight = dp(44)
    minWidth = dp(72); minimumWidth = dp(72)
    setOnClickListener { if (isEnabled) onClick() }
}

/** A card row: title + description on the left, an optional action button on the right.
 *  The WHOLE card is tappable (not just the small action button) so a long title cannot
 *  push the button off-screen and swallow the only click target. [tag] and
 *  contentDescription are the title, so tests and a11y can find the row. */
fun Context.row(title: String, desc: String, action: String?, enabled: Boolean, dim: Boolean = false, danger: Boolean = false, onClick: () -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = roundedBg(Palette.BG_PANEL, 0xFF223040.toInt(), dp(12).toFloat())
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
            // A shop button that already shows "Lv 12 / 50" (or MAX) makes the title's own level suffix redundant.
            val shown = if (action != null && (action.startsWith("Lv ") || action == "MAX")) title.replace(Regex("""\s+Lv \d+/\d+$"""), "") else title
            addView(label(shown, 16f, Palette.TEXT, bold = true).apply { setHorizontallyScrolling(false) })
            if (desc.isNotEmpty()) addView(label(desc, 13f, Palette.TEXT_DIM).apply { setHorizontallyScrolling(false) })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (action != null) addView(emberButton(action, enabled, dim, danger, onClick).apply { tag = "rowButton" }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(10) })
        if (enabled) setOnClickListener { onClick() }
    }
