package com.toasteralley.emberwatch.ui

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.toasteralley.emberwatch.core.BoonCategory
import com.toasteralley.emberwatch.core.CrucibleBoon
import com.toasteralley.emberwatch.core.CrucibleBoonResearch
import com.toasteralley.emberwatch.core.CrucibleBoons
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.SaveData

/**
 * In-battle Crucible Boons UI: a top-edge "Crucible Boon Ready" pill with a compact "Boons" button,
 * the boon choice modal, and the Active Boons panel (ban list and Auto-Pick toggle).
 *
 * Palette: pure black #000000, Ember Orange #FF7A1A, Warm Cream #F6E7CC, Burnished Gold #E3C77A and
 * bright forged gold #F6D68A for Ultimate Boons. No blue or purple.
 *
 * Attach once from the run activity with [CrucibleBoonsUi.attach]; it follows engine swaps (restart, Ghost Garrison).
 */
class CrucibleBoonsUi(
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
        const val READY_TEXT = "Crucible Boon Ready"

        fun attach(activity: Activity, root: FrameLayout, engineProvider: () -> GameEngine, persist: () -> Unit): CrucibleBoonsUi =
            CrucibleBoonsUi(activity, root, engineProvider, persist).also { it.start() }

        fun accent(c: BoonCategory): Int = when (c) {
            BoonCategory.STANDARD -> CREAM
            BoonCategory.TRADE_OFF -> EMBER
            BoonCategory.ULTIMATE -> FORGED_GOLD
        }
    }

    private val density = activity.resources.displayMetrics.density
    private fun dp(v: Int) = (v * density).toInt()
    private val handler = Handler(Looper.getMainLooper())

    private val pillRow = LinearLayout(activity)
    private val readyPill = TextView(activity)
    private val boonsButton = TextView(activity)
    private var modal: FrameLayout? = null
    private var modalKind: String? = null
    private var shownOffer: List<CrucibleBoon> = emptyList()
    private var pausedByModal = false
    private var modalEngine: GameEngine? = null

    private val ticker = object : Runnable {
        override fun run() { refresh(); handler.postDelayed(this, 300) }
    }

    private fun start() {
        pillRow.orientation = LinearLayout.HORIZONTAL
        pillRow.gravity = Gravity.CENTER_VERTICAL
        readyPill.apply {
            text = READY_TEXT
            tag = "crucibleBoonReady"
            setTextColor(BLACK)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(5), dp(12), dp(5))
            background = pill(EMBER, EMBER)
            visibility = View.GONE
            setOnClickListener { openChoice() }
        }
        boonsButton.apply {
            text = "Boons"
            tag = "crucibleBoonsButton"
            setTextColor(CREAM)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = pill(BLACK, EMBER)
            setOnClickListener { openActive() }
        }
        pillRow.addView(readyPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        pillRow.addView(boonsButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(6) })
        root.addView(pillRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(66)
        })
        handler.post(ticker)
    }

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
        val ready = synchronized(e) { !e.gameOver && e.boonChoiceReady }
        readyPill.visibility = if (ready) View.VISIBLE else View.GONE
        boonsButton.visibility = if (over) View.GONE else View.VISIBLE
        pillRow.visibility = if (over) View.GONE else View.VISIBLE
        if (modalEngine != null && modalEngine !== e) closeModal()
        if (modalKind == "choice") {
            val offer = synchronized(e) { e.boonOffer() }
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
            tag = "crucibleBoonModal"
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

    /** Crucible Boon choice modal: one card per offered boon. */
    fun openChoice() {
        val e = engineProvider()
        val save = e.save
        val offer = synchronized(e) { e.boonOffer() }
        if (offer.isEmpty()) return
        shownOffer = offer
        val p = panel()
        p.addView(label("CRUCIBLE BOON", 20f, EMBER, bold = true).apply { gravity = Gravity.CENTER })
        val waiting = synchronized(e) { e.boons.pending }
        val next = synchronized(e) { e.boons.nextChoiceWave }
        p.addView(label(
            (if (waiting > 1) "$waiting choices waiting · " else "") + "Pick one · next choice at wave $next",
            12f, CREAM_DIM,
        ).apply { gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(8)) })
        for (b in offer) {
            val stacks = synchronized(e) { e.boons.stacks(b) }
            val accent = accent(b.category)
            val c = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = card(accent)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                tag = "boonCard:" + b.name
                isClickable = true
                setOnClickListener {
                    synchronized(e) { e.chooseBoon(b) }
                    val still = synchronized(e) { e.boonChoiceReady }
                    if (still) openChoice() else closeModal()
                }
            }
            c.addView(label(CrucibleBoons.tag(b, stacks).uppercase(), 11f, if (b.category == BoonCategory.TRADE_OFF) GOLD else accent, bold = true))
            c.addView(label(b.label, 17f, accent, bold = true))
            val desc = CrucibleBoons.describe(b, save, stacks + 1)
            if (b.category == BoonCategory.TRADE_OFF && desc.contains("  /  ")) {
                val (gain, cost) = desc.split("  /  ", limit = 2)
                c.addView(label(gain, 13f, CREAM))
                c.addView(label(cost, 13f, EMBER, bold = true))
            } else {
                c.addView(label(desc, 13f, CREAM))
            }
            p.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        }
        p.addView(button("Later", CREAM) { closeModal() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL
        })
        openModal("choice", p)
    }

    /** Active Boons panel: picked boons, ban list (with Ban Boons Research) and Auto-Pick toggle. */
    fun openActive() {
        val e = engineProvider()
        val save: SaveData = e.save
        val p = panel()
        p.addView(label("ACTIVE CRUCIBLE BOONS", 18f, EMBER, bold = true).apply { gravity = Gravity.CENTER })
        val summary = synchronized(e) { e.boons.activeSummary() }
        val next = synchronized(e) { e.boons.nextChoiceWave }
        val interval = synchronized(e) { e.boons.interval }
        p.addView(label("Next choice at wave $next · every $interval waves", 12f, CREAM_DIM).apply { gravity = Gravity.CENTER; setPadding(0, dp(2), 0, dp(6)) })
        if (summary.isEmpty()) {
            p.addView(label("No Crucible Boons picked yet this run.", 13f, CREAM))
        } else {
            for ((b, n) in summary) {
                val accent = accent(b.category)
                val line = if (b.category == BoonCategory.STANDARD) b.label + " ×" + n else b.label
                p.addView(label(line, 14f, accent, bold = true).apply { setPadding(0, dp(4), 0, 0) })
                p.addView(label(CrucibleBoons.describe(b, save, n), 12f, CREAM))
            }
        }
        if (synchronized(e) { e.boonChoiceReady }) {
            p.addView(button(READY_TEXT, EMBER) { openChoice() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(10); gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        if (CrucibleBoons.autoPickUnlocked(save)) {
            p.addView(button("Auto-Pick Boons: " + if (save.crucibleAutoPick) "ON" else "OFF", GOLD) {
                save.crucibleAutoPick = !save.crucibleAutoPick
                persist()
                openActive()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL
            })
        }
        val slots = CrucibleBoons.banSlots(save)
        if (slots > 0) {
            val banned = CrucibleBoons.banned(save)
            p.addView(label("BAN BOONS · " + banned.size + "/" + slots, 13f, GOLD, bold = true).apply { setPadding(0, dp(12), 0, dp(2)) })
            for (b in CrucibleBoon.entries) {
                val isBanned = b in banned
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(3), 0, dp(3))
                }
                row.addView(label(b.label + " · " + b.category.label, 12f, if (isBanned) CREAM_DIM else accent(b.category)),
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(button(if (isBanned) "Unban" else "Ban", if (isBanned) CREAM else EMBER) {
                    CrucibleBoons.setBanned(save, b, !isBanned)
                    persist()
                    openActive()
                })
                p.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        } else if (save.level(CrucibleBoonResearch.BAN) <= 0) {
            p.addView(label("Research Ban Boons in the Research Bay to ban boons.", 11f, CREAM_DIM).apply { setPadding(0, dp(10), 0, 0) })
        }
        p.addView(button("Close", CREAM) { closeModal() }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL
        })
        openModal("active", p)
    }
}
