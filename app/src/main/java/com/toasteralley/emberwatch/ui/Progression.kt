package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.R
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.WorkshopTab

/** The six bottom-bar tabs, left to right. Emberforge keeps the ENHANCEMENTS enum key. */
enum class NavTab(val label: String, val panel: BulkPanel, @DrawableRes val icon: Int, val description: String) {
    ASSAULT("ASSAULT", BulkPanel.ASSAULT, R.drawable.ic_nav_assault, "Assault upgrades"),
    SHIELD("SHIELD", BulkPanel.SHIELD, R.drawable.ic_nav_shield, "Shield upgrades"),
    LEDGER("CINDERBANK", BulkPanel.LEDGER, R.drawable.ic_nav_ledger, "Cinderbank upgrades"),
    ULTIMATES("ULTIMATES", BulkPanel.ULTIMATES, R.drawable.ic_nav_ultimates, "Ultimate weapons"),
    ENHANCEMENTS("EMBERFORGE", BulkPanel.ENHANCEMENTS, R.drawable.ic_nav_enhancements, "Emberforge"),
    RESEARCH("RESEARCH", BulkPanel.RESEARCH, R.drawable.ic_nav_research, "Research Bay");
}

/**
 * Bottom bar with the six progression tabs: ASSAULT, SHIELD, LEDGER, ULTIMATES, EMBERFORGE (enum key ENHANCEMENTS), RESEARCH.
 * Each cell is an icon over a one-line label (auto-shrinks and ellipsizes on a 360dp phone with six tabs), at least
 * 48 dp tall. Tags: "navBar" for the bar, "nav:ASSAULT" etc. per tab.
 */
@SuppressLint("ViewConstructor")
class ProgressionBar(private val activity: Activity, private val onTab: (NavTab) -> Unit) : LinearLayout(activity) {
    init {
        orientation = HORIZONTAL; tag = "navBar"
        setBackgroundColor(Palette.NAV_BAR)
        setPadding(activity.dp(0), activity.dp(2), activity.dp(0), activity.dp(2))
        for (t in NavTab.entries) addView(cell(t), LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    /**
     * Pads tab content for system bars / cutouts while the bar's background
     * still spans the full width (and down into the gesture inset).
     */
    fun applyEdgeInsets(left: Int, right: Int, bottom: Int) {
        setPadding(activity.dp(0) + left, activity.dp(2), activity.dp(0) + right, activity.dp(2) + bottom)
    }

    private fun cell(t: NavTab) = LinearLayout(activity).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        tag = "nav:${t.name}"; contentDescription = t.description
        minimumHeight = activity.dp(48)
        isClickable = true; isFocusable = true
        setPadding(activity.dp(0), activity.dp(2), activity.dp(0), activity.dp(1))
        addView(ImageView(activity).apply {
            setImageResource(t.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(activity.dp(26), activity.dp(26)))
        addView(TextView(activity).apply {
            text = t.label; tag = "navLabel:${t.name}"
            setTextColor(Palette.TEXT_DIM); typeface = Fonts.ui(bold = true)
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            textSize = 9f
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 6, 9, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setOnClickListener { onTab(t) }
    }
}

/**
 * One pop-up for every progression panel (ASSAULT, SHIELD, LEDGER, ULTIMATES, ENHANCEMENTS, RESEARCH).
 * Header with title and balance, the bulk-buy selector, a scrolling list of the same rows the full screens
 * use ([WorkshopRows], [UltimatesRows], [EnhancementRows], [ResearchRows]). The selected tier is remembered
 * per panel in the save. Used on the Home screen and inside a run (from the pause overlay).
 * Closes with X, back (host calls [close]) or a tap outside the card. The Research panel refreshes each second.
 */
@SuppressLint("ViewConstructor")
class ProgressionPanel(
    private val activity: Activity,
    /** Runs after every purchase (the run re-reads the save); persistence is [persist]. */
    private val onPurchase: () -> Unit = {},
    private val persist: () -> Unit = { EmberwatchApp.instance.persist() },
    private val onClosed: () -> Unit = {},
) : FrameLayout(activity) {
    var current: BulkPanel? = null
        private set
    private var researchQuery = ""
    private val title = activity.label("", 20f, Palette.EMBER, bold = true)
    private val balance = activity.label("", 13f, Palette.TEXT_DIM)
    private val selectorHost = LinearLayout(activity)
    /** Top-right buy-amount button of the Workshop tile grid (ASSAULT / SHIELD / LEDGER). */
    private val cycleHost = FrameLayout(activity)
    private lateinit var card: LinearLayout
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, activity.dp(8)) }
    private val scroll = ScrollView(activity).apply { addView(list); tag = "progressionScroll" }
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (!isOpen || current != BulkPanel.RESEARCH) return
            if (EmberwatchApp.instance.tickResearch()) onPurchase(); rebuild(); handler.postDelayed(this, 1000)
        }
    }
    val isOpen get() = visibility == View.VISIBLE

    init {
        tag = "progressionPanel"
        visibility = View.GONE
        setBackgroundColor(Palette.WS_SCRIM)
        isClickable = true
        setOnClickListener { close() }
        card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; tag = "progressionCard"; isClickable = true
            background = roundedBg(Palette.WS_CARD, Palette.ROW_BORDER, activity.dp(14).toFloat())
            setPadding(activity.dp(14), activity.dp(10), activity.dp(14), activity.dp(12))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(title); addView(balance)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(cycleHost)
                addView(activity.label("✕", 20f, Palette.TEXT).apply {
                    tag = "progressionClose"; contentDescription = "Close"
                    gravity = Gravity.CENTER; minWidth = activity.dp(48); minHeight = activity.dp(48)
                    setOnClickListener { close() }
                })
            })
            addView(selectorHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(4) })
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        addView(card, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
            val m = activity.dp(12); setMargins(m, activity.dp(28), m, activity.dp(28))
        })
    }

    fun open(p: BulkPanel) {
        WorkshopPopup.dismiss(activity)
        current = p
        if (p == BulkPanel.RESEARCH) { EmberwatchApp.instance.tickResearch(); researchQuery = "" }
        scroll.scrollTo(0, 0)
        rebuild(); visibility = View.VISIBLE
        handler.removeCallbacks(ticker)
        if (p == BulkPanel.RESEARCH) handler.postDelayed(ticker, 1000)
    }

    fun close() {
        WorkshopPopup.dismiss(activity)
        if (!isOpen) return
        handler.removeCallbacks(ticker)
        visibility = View.GONE; current = null; onClosed()
    }

    fun setTier(t: com.toasteralley.emberwatch.core.BulkTier) {
        val p = current ?: return
        EmberwatchApp.instance.save.setBulkTier(p, t); persist(); rebuild()
    }

    /** Header balance line only (cheap): refreshed after every auto-repeat buy while a button is held. */
    private fun updateBalance() {
        val p = current ?: return
        val save = EmberwatchApp.instance.save
        balance.text = when (p) {
            BulkPanel.ULTIMATES -> "Mithril ${save.mithril}"
            BulkPanel.RESEARCH -> "Ember ${NumberFormat.compact(save.ember)} · Gems ${save.gems}"
            BulkPanel.ENHANCEMENTS -> "Ember ${NumberFormat.compact(save.ember)} · Emberforge Lv ${save.enhancement}"
            else -> "Ember ${NumberFormat.compact(save.ember)}"
        }
    }

    private fun workshopTab(p: BulkPanel): WorkshopTab? = when (p) {
        BulkPanel.ASSAULT -> WorkshopTab.ASSAULT; BulkPanel.SHIELD -> WorkshopTab.SHIELD; BulkPanel.LEDGER -> WorkshopTab.LEDGER
        else -> null
    }

    fun rebuild() {
        val p = current ?: return
        val app = EmberwatchApp.instance
        val save = app.save
        title.text = when (p) {
            BulkPanel.ASSAULT -> "Assault"; BulkPanel.SHIELD -> "Shield"; BulkPanel.LEDGER -> "Cinderbank"
            BulkPanel.ULTIMATES -> "Ultimates"; BulkPanel.ENHANCEMENTS -> "Emberforge"; BulkPanel.RESEARCH -> "Research Bay"
        }
        updateBalance()
        selectorHost.removeAllViews(); cycleHost.removeAllViews()
        val workshop = workshopTab(p)
        // Workshop tabs: black base card with an ember outline; the other panels keep the ember-brown card.
        card.background = if (workshop != null) roundedBg(Palette.BG, Palette.EMBER, activity.dp(14).toFloat(), activity.dp(2))
            else roundedBg(Palette.WS_CARD, Palette.ROW_BORDER, activity.dp(14).toFloat())
        setBackgroundColor(if (workshop != null) Palette.SCRIM else Palette.WS_SCRIM)
        if (workshop != null) {
            cycleHost.addView(WorkshopGridUi.cycleButton(activity, save.bulkTier(p)) { setTier(it) })
        } else if (p == BulkPanel.RESEARCH) {
            selectorHost.addView(ResearchRows.searchBar(activity, researchQuery) { researchQuery = it; rebuild() },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            selectorHost.addView(activity.bulkSelector(save.bulkTier(p)) { setTier(it) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val y = scroll.scrollY
        list.removeAllViews()
        val sink = object : RowSink {
            override fun note(text: String) { list.addView(activity.label(text, 13f, Palette.TEXT_DIM).apply { setPadding(0, activity.dp(8), 0, 0) }) }
            override fun section(text: String) { list.addView(activity.label(text, 13f, Palette.TEXT_DIM, bold = true).apply { setPadding(0, activity.dp(16), 0, 0) }) }
            override fun row(title: String, desc: String, action: String?, enabled: Boolean, dim: Boolean, hold: Hold?, onClick: () -> Unit) {
                list.addView(activity.row(title, desc, action, enabled, dim, hold = hold,
                    onHoldStep = { updateBalance() },
                    onHoldEnd = { persist(); onPurchase(); rebuild() }) { onClick(); persist(); onPurchase(); rebuild() })
            }
            override fun progress(fraction: Double) {
                list.addView(ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 1000; progress = (fraction * 1000).toInt().coerceIn(0, 1000)
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, activity.dp(8)))
            }
            override fun groupHeader(title: String, tag: String, expanded: Boolean, onClick: () -> Unit) {
                list.addView(ResearchRows.groupHeaderView(activity, title, tag))
            }
            override fun custom(view: View) { list.addView(view) }
        }
        when (p) {
            BulkPanel.ASSAULT, BulkPanel.SHIELD, BulkPanel.LEDGER ->
                WorkshopRows.build(workshop!!, sink, activity, onHoldStep = { updateBalance() }, afterBuy = { persist(); onPurchase(); rebuild() })
            BulkPanel.ULTIMATES -> UltimatesRows.build(sink)
            BulkPanel.ENHANCEMENTS -> EnhancementRows.build(sink)
            BulkPanel.RESEARCH -> ResearchRows.build(sink, researchQuery, activity, onHoldStep = { updateBalance() }, afterBuy = { persist(); onPurchase(); rebuild() })
        }
        scroll.post { scroll.scrollTo(0, y) }
    }
}
