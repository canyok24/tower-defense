package com.toasteralley.emberwatch.ui

import android.app.Activity
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.toasteralley.emberwatch.core.BlessingCategory
import com.toasteralley.emberwatch.core.Blessing
import com.toasteralley.emberwatch.core.BlessingResearch
import com.toasteralley.emberwatch.core.Blessings
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.SaveData

/**
 * In-battle Blessings UI: a "Blessing Ready" indicator with a compact "Blessings" button, parked on the
 * right edge directly under the in-run pause (II) button and below the top HUD,
 * the blessing choice modal, and the Active Blessings panel (ban list and Auto-Pick toggle).
 *
 * Palette: pure black #000000, Ember Orange #FF7A1A, Warm Cream #F6E7CC, Burnished Gold #E3C77A and
 * bright forged gold #F6D68A for Ancient Blessings. No blue or purple.
 *
 * Attach once from the run activity with [BlessingsUi.attach]; it follows engine swaps (restart, Ghost Garrison).
 */
class BlessingsUi(
    private val activity: Activity,
    private val root: FrameLayout,
    private val engineProvider: () -> GameEngine,
    private val persist: () -> Unit,
) {
    companion object {
        const val BLACK = 0xFF000000.toInt()
        const val EMBER = 0xFFFF7A1A.toInt()
        const val CREAM = 0xFFF6E7CC.toInt()
        const val GOLD = 0xFFE3C77A.toInt()
        const val FORGED_GOLD = 0xFFF6D68A.toInt()
        const val CREAM_DIM = 0xFFB9AD96.toInt()
        const val READY_TEXT = "Blessing Ready"

        /** Top HUD height in GameView (hudH = 64 dp), measured from the status bar / cutout inset. */
        const val HUD_HEIGHT_DP = 64
        /** Gap between the HUD bottom and the Blessings button. */
        const val GAP_BELOW_HUD_DP = 7
        /** Right inset of the pause (II) button in GameView (gearBtn right = w - 10 dp). */
        const val PAUSE_RIGHT_INSET_DP = 10
        /** Diagonal corner cut, matching the cut-corner in-run tiles. */
        const val CORNER_CUT_DP = 7

        /** Top margin of the Blessings control: status bar / cutout inset + 64 dp HUD + 7 dp gap, so it always clears the HUD. */
        fun blessingsTopMarginPx(statusBarInsetTopPx: Int, density: Float): Int =
            statusBarInsetTopPx.coerceAtLeast(0) + ((HUD_HEIGHT_DP + GAP_BELOW_HUD_DP) * density + 0.5f).toInt()

        /** Right margin that lines the Blessings control up with the pause button's right edge. */
        fun blessingsRightMarginPx(density: Float): Int = (PAUSE_RIGHT_INSET_DP * density + 0.5f).toInt()

        fun attach(activity: Activity, root: FrameLayout, engineProvider: () -> GameEngine, persist: () -> Unit): BlessingsUi =
            BlessingsUi(activity, root, engineProvider, persist).also { it.start() }

        fun accent(c: BlessingCategory): Int = when (c) {
            BlessingCategory.STANDARD -> CREAM
            BlessingCategory.TRADE_OFF -> EMBER
            BlessingCategory.ANCIENT -> FORGED_GOLD
        }
    }

    private val density = activity.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private val handler = Handler(Looper.getMainLooper())

    private val pillRow = LinearLayout(activity)
    private val readyPill = TextView(activity)
    private val blessingsButton = TextView(activity)
    private var modal: FrameLayout? = null
    private var modalKind: String? = null
    private var shownOffer: List<Blessing> = emptyList()
    private var pausedByModal = false
    private var modalEngine: GameEngine? = null

    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 300) }
    }

    private fun start() {
        pillRow.orientation = LinearLayout.VERTICAL
        pillRow.gravity = Gravity.END
        pillRow.tag = "blessingsRow"
        blessingsButton.apply {
            text = "Blessings"
            tag = "blessingsButton"
            setTextColor(CREAM)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = chamfered(BLACK, EMBER)
            setOnClickListener { openActive() }
        }
        readyPill.apply {
            text = READY_TEXT
            tag = "blessingReady"
            setTextColor(BLACK)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = chamfered(EMBER, EMBER)
            visibility = View.GONE
            setOnClickListener { openChoice() }
        }
        // Blessings sits directly under the pause button; the ready indicator stacks under Blessings so nothing runs off-screen.
        pillRow.addView(blessingsButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.END })
        pillRow.addView(readyPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.END; topMargin = dp(4)
        })
        root.addView(pillRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            topMargin = blessingsTopMarginPx(0, density)
            rightMargin = blessingsRightMarginPx(density)
        })
        // Follow the real status bar / display cutout inset, the same inset GameView uses for the HUD top.
        ViewCompat.setOnApplyWindowInsetsListener(pillRow) { _, insets ->
            placeBelowHud(topInsetOf(insets))
            insets
        }
        pillRow.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                ViewCompat.getRootWindowInsets(v)?.let { placeBelowHud(topInsetOf(it)) }
                ViewCompat.requestApplyInsets(v)
            }
            override fun onViewDetachedFromWindow(v: View) {}
        })
        ViewCompat.getRootWindowInsets(root)?.let { placeBelowHud(topInsetOf(it)) }
        handler.post(ticker)
    }

    private fun topInsetOf(insets: WindowInsetsCompat): Int =
        insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()).top

    private fun placeBelowHud(insetTopPx: Int) {
        val lp = pillRow.layoutParams as? FrameLayout.LayoutParams ?: return
        val top = blessingsTopMarginPx(insetTopPx, density)
        val right = blessingsRightMarginPx(density)
        val gravity = Gravity.TOP or Gravity.END
        if (lp.topMargin == top && lp.rightMargin == right && lp.gravity == gravity) return
        lp.topMargin = top
        lp.rightMargin = right
        lp.gravity = gravity
        pillRow.layoutParams = lp
    }

    /** Crisp cut-corner rectangle: top-left and bottom-right corners cut diagonally, flat fill and flat outline. */
    private fun chamfered(fill: Int, stroke: Int) =
        ChamferedBlessingDrawable(fill, stroke, dp(1).coerceAtLeast(1).toFloat(), CORNER_CUT_DP * density)

    private fun pill(fill: Int, stroke: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(14).toFloat()
        setColor(fill)
        setStroke(dp(1).coerceAtLeast(1), stroke)
    }

    private fun card(stroke: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(10).toFloat()
        setColor(BLACK)
        setStroke(dp(2).coerceAtLeast(2), stroke)
    }

    private fun refresh() {
        val e = engineProvider()
        val over = synchronized(e) { e.gameOver }
        val ready = synchronized(e) { !e.gameOver && e.blessingChoiceReady }
        readyPill.visibility = if (ready) View.VISIBLE else View.GONE
        // Lean v1.0 launch: the Blessings button under Pause is hidden while Blessings are locked out.
        val blessingsShown = com.toasteralley.emberwatch.core.LaunchConfig.blessingsAvailable(com.toasteralley.emberwatch.EmberwatchApp.instance.bypassGates)
        blessingsButton.visibility = if (over || !blessingsShown) View.GONE else View.VISIBLE
        pillRow.visibility = if (over || !blessingsShown) View.GONE else View.VISIBLE
        if (modalEngine != null && modalEngine !== e) closeModal()
        if (modalKind == "choice") {
            val offer = synchronized(e) { e.blessingOffer() }
            if (!ready) closeModal() else if (offer != shownOffer) openChoice()
        }
        if (over && modal != null) closeModal()
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(activity).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun openModal(kind: String, content: View) {
        closeModal(restorePause = false)
        val e = engineProvider()
        if (modalEngine == null) {
            modalEngine = e
            synchronized(e) { if (!e.paused) { e.paused = true; pausedByModal = true } }
        }
        val scrim = FrameLayout(activity).apply {
            tag = "blessingModal"
            setBackgroundColor(0xCC000000.toInt())
            isClickable = true
            // Tap on the dimmed backdrop outside the card closes the modal (a pending choice stays pending).
            setOnClickListener { closeModal() }
        }
        val scroll = ScrollView(activity).apply { isFillViewport = false }
        scroll.addView(content)
        scrim.addView(scroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
            leftMargin = dp(16); rightMargin = dp(16); topMargin = dp(40); bottomMargin = dp(40)
        })
        root.addView(scrim, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        modal = scrim
        modalKind = kind
    }

    private fun closeModal(restorePause: Boolean = true) {
        modal?.let { root.removeView(it) }
        modal = null
        modalKind = null
        if (restorePause) {
            val e = modalEngine
            if (pausedByModal && e != null) synchronized(e) { if (!e.gameOver) e.paused = false }
            pausedByModal = false
            modalEngine = null
        }
    }

    private fun panel(): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        isClickable = true   // taps inside the card never reach the backdrop, so they never close the modal
        background = card(EMBER)
        setPadding(dp(16), dp(14), dp(16), dp(14))
    }

    private fun button(text: String, accent: Int, onClick: () -> Unit) = TextView(activity).apply {
        this.text = text
        tag = text
        setTextColor(accent)
        textSize = 13f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = pill(BLACK, accent)
        setOnClickListener { onClick() }
    }

    /** Blessing choice modal: one card per offered blessing. */
    fun openChoice() {
        val e = engineProvider()
        val save = e.save
        val offer = synchronized(e) { e.blessingOffer() }
        if (offer.isEmpty()) return
        shownOffer = offer
        val p = panel()
        p.addView(label("BLESSING", 20f, EMBER, bold = true).apply { gravity = Gravity.CENTER })
        val waiting = synchronized(e) { e.blessings.pending }
        val next = synchronized(e) { e.blessings.nextChoiceWave }
        p.addView(label(
            (if (waiting > 1) "$waiting choices waiting · " else "") + "Pick one · next choice at wave $next",
            12f, CREAM_DIM,
        ).apply { gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(8)) })
        for (b in offer) {
            val stacks = synchronized(e) { e.blessings.stacks(b) }
            val accent = accent(b.category)
            val c = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = card(accent)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                tag = "blessingCard:" + b.name
                isClickable = true
                setOnClickListener {
                    synchronized(e) { e.chooseBlessing(b) }
                    val still = synchronized(e) { e.blessingChoiceReady }
                    if (still) openChoice() else closeModal()
                }
            }
            c.addView(label(Blessings.tag(b, stacks).uppercase(), 11f, if (b.category == BlessingCategory.TRADE_OFF) GOLD else accent, bold = true))
            c.addView(label(b.label, 17f, accent, bold = true))
            val desc = Blessings.describe(b, save, stacks + 1)
            // One brief line per Blessing card; a Trade-Off shows its gain in cream and its cost in Ember Orange.
            val line: CharSequence = if (b.category == BlessingCategory.TRADE_OFF && desc.contains("  /  ")) {
                android.text.SpannableString(desc).apply {
                    setSpan(android.text.style.ForegroundColorSpan(EMBER), desc.indexOf("  /  ") + 5, desc.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            } else desc
            c.addView(label("", 13f, CREAM).apply {
                text = line; tag = "blessingLine"; maxLines = 1
                setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20)))
            p.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        }
        p.addView(button("Later", CREAM) { closeModal() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL
        })
        openModal("choice", p)
    }

    /** Active Blessings panel: picked blessings, ban list (with Ban Blessings Research) and Auto-Pick toggle. */
    fun openActive() {
        val e = engineProvider()
        val save: SaveData = e.save
        val p = panel()
        p.addView(label("ACTIVE BLESSINGS", 18f, EMBER, bold = true).apply { gravity = Gravity.CENTER })
        val summary = synchronized(e) { e.blessings.activeSummary() }
        val next = synchronized(e) { e.blessings.nextChoiceWave }
        val interval = synchronized(e) { e.blessings.interval }
        p.addView(label("Next choice at wave $next · every $interval waves", 12f, CREAM_DIM).apply { gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(6)) })
        if (summary.isEmpty()) {
            p.addView(label("No Blessings picked yet this run.", 13f, CREAM))
        } else {
            for ((b, n) in summary) {
                val accent = accent(b.category)
                val line = if (b.category == BlessingCategory.STANDARD) b.label + " ×" + n else b.label
                p.addView(label(line, 14f, accent, bold = true).apply { setPadding(0, dp(4), 0, 0) })
                p.addView(label(Blessings.describe(b, save, n), 12f, CREAM))
            }
        }
        if (synchronized(e) { e.blessingChoiceReady }) {
            p.addView(button(READY_TEXT, EMBER) { openChoice() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10); gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        if (Blessings.autoPickUnlocked(save)) {
            p.addView(button("Auto-Pick Blessings: " + if (save.blessingAutoPick) "ON" else "OFF", GOLD) {
                save.blessingAutoPick = !save.blessingAutoPick
                persist()
                openActive()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        val slots = Blessings.banSlots(save)
        if (slots > 0) {
            val banned = Blessings.banned(save)
            p.addView(label("BAN BLESSINGS · " + banned.size + "/" + slots, 13f, GOLD, bold = true).apply { setPadding(0, dp(12), 0, dp(2)) })
            for (b in Blessing.entries) {
                val isBanned = b in banned
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(3), 0, dp(3))
                }
                row.addView(label(b.label + " · " + b.category.label, 12f, if (isBanned) CREAM_DIM else accent(b.category)),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(button(if (isBanned) "Unban" else "Ban", if (isBanned) CREAM else EMBER) {
                    Blessings.setBanned(save, b, !isBanned)
                    persist()
                    openActive()
                })
                p.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        } else if (save.level(BlessingResearch.BAN) <= 0) {
            p.addView(label("Research Ban Blessings in the Research Bay to ban blessings.", 11f, CREAM_DIM).apply { setPadding(0, dp(10), 0, 0) })
        }
        p.addView(button("Close", CREAM) { closeModal() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL
        })
        openModal("active", p)
    }
}

/**
 * In-run Blessings button background: a rectangle with the top-left and bottom-right corners cut off diagonally,
 * the same angular shape as the in-run pause button. Flat [fill] and flat [stroke], no gradient or glow.
 */
class ChamferedBlessingDrawable(
    val fill: Int,
    val stroke: Int,
    private val strokePx: Float,
    private val cutPx: Float,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.save(); canvas.translate(b.left.toFloat(), b.top.toFloat())
        val half = strokePx / 2f
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawPath(HubTileStyle.cutPath(w, h, cutPx, half), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = strokePx
        paint.strokeJoin = Paint.Join.MITER
        paint.color = stroke
        canvas.drawPath(HubTileStyle.cutPath(w, h, cutPx, half), paint)
        canvas.restore()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
