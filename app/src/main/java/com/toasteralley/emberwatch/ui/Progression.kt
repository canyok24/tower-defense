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

/** The six bottom-bar tabs, left to right. The Forge keeps the ENHANCEMENTS enum key. */
enum class NavTab(val label: String, val panel: BulkPanel, @DrawableRes val icon: Int, val description: String) {
    ASSAULT("ASSAULT", BulkPanel.ASSAULT, R.drawable.ic_nav_assault, "Assault upgrades"),
    SHIELD("SHIELD", BulkPanel.SHIELD, R.drawable.ic_nav_shield, "Shield upgrades"),
    LEDGER("VAULT", BulkPanel.LEDGER, R.drawable.ic_nav_ledger, "Vault upgrades"),
    ANCIENTS("ANCIENTS", BulkPanel.ANCIENTS, R.drawable.ic_nav_ancients, "Ancients"),
    ENHANCEMENTS("THE FORGE", BulkPanel.ENHANCEMENTS, R.drawable.ic_nav_enhancements, "The Forge"),
    RESEARCH("RESEARCH", BulkPanel.RESEARCH, R.drawable.ic_nav_research, "Research Bay");
}

/**
 * Bottom bar with the six progression tabs: ASSAULT, SHIELD, LEDGER, ANCIENTS, FORGE (enum key ENHANCEMENTS), RESEARCH.
 * Each cell is an icon over a one-line label (auto-shrinks and ellipsizes on a 360dp phone with six tabs), at least
 * 48 dp tall. Tags: "navBar" for the bar, "nav:ASSAULT" etc. per tab.
 */
@SuppressLint("ViewConstructor")
class ProgressionBar(
    private val activity: Activity,
    /** Main-menu hub only: adds a seventh STORE tile that opens the Store / Promotions page. Null (in-run pause) keeps six tabs. */
    private val onStore: (() -> Unit)? = null,
    /** Hub only: bottom-bar Workshop tile opens the Workshop directly (last viewed tab). */
    private val onWorkshop: () -> Unit = {},
    private val onTab: (NavTab) -> Unit,
) : LinearLayout(activity) {
    private fun lp() = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
        leftMargin = activity.dp(2); rightMargin = activity.dp(2)
    }

    /** Hub bottom-bar icon box (dp): the standard 26 dp used by ANCIENTS, FORGE and STORE; WORKSHOP is sized down to it. */
    private val hubIconDp = 26

    init {
        tag = "navBar"
        setBackgroundColor(if (onStore != null) 0xFF000000.toInt() else HubTileStyle.BG)
        setPadding(activity.dp(4), activity.dp(6), activity.dp(4), activity.dp(6))
        val bypass = EmberwatchApp.instance.bypassGates
        val ancientsShown = com.toasteralley.emberwatch.core.LaunchConfig.ancientsAvailable(bypass)
        if (onStore == null) {
            // In-run pause overlay: the original six tabs.
            orientation = HORIZONTAL
            for (t in NavTab.entries) {
                if (t == NavTab.ANCIENTS && !ancientsShown) continue
                addView(cell(t), lp())
            }
        } else {
            // Main-menu hub: four tiles, WORKSHOP (opens the Workshop directly), ANCIENTS, FORGE, STORE.
            // Research Bay moved to the top-right pull-out menu. No pop-up tray: the 3-tab switcher lives inside the Workshop.
            orientation = VERTICAL
            val row = LinearLayout(activity).apply { orientation = HORIZONTAL; tag = "navRow" }
            row.addView(workshopCell(), lp())
            if (ancientsShown) row.addView(cell(NavTab.ANCIENTS), lp())
            row.addView(cell(NavTab.ENHANCEMENTS), lp())
            row.addView(storeCell(onStore), lp())
            // Hidden 0-size aliases so callers/tests that open a Workshop tab by tag on the hub still work (no visible tray).
            for (g in listOf(NavTab.ASSAULT, NavTab.SHIELD, NavTab.LEDGER)) addView(View(activity).apply {
                tag = "nav:${g.name}"; visibility = View.VISIBLE; alpha = 0f
                setOnClickListener { onTab(g) }
            }, LayoutParams(0, 0))
            if (!ancientsShown) addView(View(activity).apply {
                // Lean v1.0 launch: Ancients are locked out; the hidden alias stays inert so nothing opens them.
                tag = "nav:ANCIENTS"; visibility = View.GONE
            }, LayoutParams(0, 0))
            addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    /** Hub bottom bar and Workshop tray: Burnished Gold. In-run pause bar: Ember Orange. */
    private fun barTile() = if (onStore != null) TileKit.menuDrawable(activity.resources.displayMetrics.density, TileTone.TILE, cutDp = 7f, allCorners = true)
        else TileKit.drawable(activity.resources.displayMetrics.density, TileTone.TILE, cutDp = 7f)

    private fun workshopCell() = LinearLayout(activity).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER
        tag = "nav:WORKSHOP"; contentDescription = "Workshop"
        minimumHeight = activity.dp(48)
        isClickable = true; isFocusable = true
        background = barTile()
        setPadding(activity.dp(0), activity.dp(6), activity.dp(0), activity.dp(5))
        addView(ImageView(activity).apply { tag = "navIcon:WORKSHOP"; setImageResource(R.drawable.ic_workshop_burnished_gold); scaleType = ImageView.ScaleType.FIT_CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LayoutParams(activity.dp(hubIconDp), activity.dp(hubIconDp)))
        addView(navLabel("WORKSHOP", "navLabel:WORKSHOP"), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setOnClickListener { onWorkshop() }
    }

    private fun navLabel(text: String, tag: String) = TextView(activity).apply {
        this.text = text; this.tag = tag
        setTextColor(0xCCF6E7CC.toInt()); typeface = Fonts.ui(bold = true)
        gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        textSize = 9f
        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 6, 9, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
    }

    /** STORE tile: same corner-cut outlined tile as the six progression tabs, with an outlined storefront glyph. */
    private fun storeCell(onStore: () -> Unit) = LinearLayout(activity).apply {
        orientation = VERTICAL; gravity = Gravity.CENTER
        tag = "nav:STORE"; contentDescription = "Store and Promotions"
        minimumHeight = activity.dp(48)
        isClickable = true; isFocusable = true
        background = barTile()
        setPadding(activity.dp(0), activity.dp(6), activity.dp(0), activity.dp(5))
        addView(HubGlyphView(activity, HubGlyph.STORE, Palette.EMBER).apply { tag = "navIcon:STORE"; fillView = true }, LayoutParams(activity.dp(hubIconDp), activity.dp(hubIconDp)))
        addView(navLabel("STORE", "navLabel:STORE"), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setOnClickListener { onStore() }
    }

    /**
     * Pads tab content for system bars / cutouts while the bar's background
     * still spans the full width (and down into the gesture inset).
     */
    fun applyEdgeInsets(left: Int, right: Int, bottom: Int) {
        setPadding(activity.dp(4) + left, activity.dp(6), activity.dp(4) + right, activity.dp(6) + bottom)
    }

    private fun cell(t: NavTab, onClick: () -> Unit = { onTab(t) }) = LinearLayout(activity).apply {
        orientation = VERTICAL; gravity = if (onStore != null) Gravity.CENTER else Gravity.CENTER_HORIZONTAL
        tag = "nav:${t.name}"; contentDescription = t.description
        minimumHeight = activity.dp(48)
        isClickable = true; isFocusable = true
        background = barTile()
        setPadding(activity.dp(0), activity.dp(6), activity.dp(0), activity.dp(5))
        val iconDp = if (onStore != null) hubIconDp else 26
        addView(ImageView(activity).apply {
            tag = "navIcon:" + t.name
            setImageResource(t.icon)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(activity.dp(iconDp), activity.dp(iconDp)))
        addView(TextView(activity).apply {
            text = t.label; tag = "navLabel:${t.name}"
            setTextColor(0xCCF6E7CC.toInt()); typeface = Fonts.ui(bold = true)
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            textSize = 9f
            androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 6, 9, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setOnClickListener { onClick() }
    }
}

/**
 * One pop-up for every progression panel (ASSAULT, SHIELD, LEDGER, ANCIENTS, ENHANCEMENTS, RESEARCH).
 * Header with title and balance, the bulk-buy selector, a scrolling list of the same rows the full screens
 * use ([WorkshopRows], [AncientsRows], [EnhancementRows], [ResearchRows]). The selected tier is remembered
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
    /** Lean v1.0 launch: the open Vault panel shows its locked message instead of the Vault tiles. */
    private var vaultLockShown = false
    /** Last Workshop tab viewed (Assault / Shield / Vault); the bottom-bar Workshop tile reopens it. */
    var lastWorkshop: BulkPanel = BulkPanel.ASSAULT
        private set
    private var researchQuery = ""
    private val bayNav = ResearchRows.BayNav()
    private val title = activity.label("", 20f, Palette.EMBER, bold = true)
    private val balance = activity.label("", 13f, Palette.TEXT_DIM)
    private val selectorHost = LinearLayout(activity)
    /** Top-right buy-amount button of the Workshop tile grid (ASSAULT / SHIELD / LEDGER). */
    private val cycleHost = FrameLayout(activity)
    private lateinit var card: LinearLayout
    /** Switch row between Assault / Shield / Vault while inside the Workshop (main menu only). */
    private val workshopSwitch = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; tag = "workshopSwitch"; visibility = View.GONE }
    private val showWorkshopSwitch = activity is MainMenuActivity
    /** Hub pop-ups sit above the bottom bar; the in-run pause pop-ups keep their original full-screen frame. */
    private val hubOverlay = activity is MainMenuActivity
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
            // Workshop only: Assault / Shield / Vault switcher at the bottom of the panel, just above the bottom bar.
            addView(workshopSwitch, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(8) })
        }
        addView(card, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
            val m = activity.dp(12); setMargins(m, activity.dp(28), m, activity.dp(28))
        })
        if (hubOverlay) {
            // Hub: the pop-up host stops at the top of the bottom bar (Workshop, Ancients, The Forge, Store),
            // so the bar stays fully visible and tappable under every hub pop-up.
            clipChildren = true
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitAboveBottomBar() }
        }
    }

    /** Hub only: height (px) of the bottom bar the pop-up must sit above; supplied by the hub. */
    var bottomBarClearance: () -> Int = { 0 }

    private fun fitAboveBottomBar() {
        if (!hubOverlay) return
        val lp = layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val want = bottomBarClearance().coerceAtLeast(0)
        if (lp.bottomMargin != want) {
            lp.bottomMargin = want
            layoutParams = lp
        }
    }

    companion object {
        /** In-run Workshop: original inner top offset of the header + tile grid. */
        const val WORKSHOP_TOP_TRIM_DP = 160
        /** Hub Workshop: card top margin, about 1 inch below the top of the phone (was 188 dp = 28 + 160). */
        const val HUB_WORKSHOP_TOP_MARGIN_DP = 132
        /** Hub pop-ups: small gap between the card's bottom edge and the top of the bottom bar. */
        const val HUB_CARD_BOTTOM_GAP_DP = 8
        /** Active Workshop switcher tab text: bright radiant gold. */
        const val WORKSHOP_SWITCH_ACTIVE = 0xFFFFD859.toInt()
    }

    fun open(requested: BulkPanel) {
        val app0 = EmberwatchApp.instance
        val p = requested
        // Lean v1.0 launch: Ancients cannot be opened while locked out.
        if (p == BulkPanel.ANCIENTS && !com.toasteralley.emberwatch.core.LaunchConfig.ancientsAvailable(app0.bypassGates)) return
        // Lean v1.0 launch: the Vault stays locked until Ember Tokens dropped by mobs are saved.
        val vaultLocked = p == BulkPanel.LEDGER && !com.toasteralley.emberwatch.core.LaunchConfig.vaultOpen(app0.save, app0.bypassGates)
        current = p
        vaultLockShown = vaultLocked
        if (workshopTab(p) != null) lastWorkshop = p
        if (p == BulkPanel.RESEARCH) { EmberwatchApp.instance.tickResearch(); researchQuery = ""; bayNav.pickerBay = null }
        scroll.scrollTo(0, 0)
        rebuild(); visibility = View.VISIBLE
        handler.removeCallbacks(ticker)
        if (p == BulkPanel.RESEARCH) handler.postDelayed(ticker, 1000)
    }

    fun close() {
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
            BulkPanel.ANCIENTS -> "Mithril ${save.mithril}"
            BulkPanel.RESEARCH -> "Ember ${NumberFormat.compact(save.ember)} · Diamonds ${save.diamonds}"
            BulkPanel.ENHANCEMENTS -> "Ember ${NumberFormat.compact(save.ember)} · The Forge Lv ${save.enhancement}"
            else -> "Ember ${NumberFormat.compact(save.ember)}"
        }
    }

    private fun workshopTab(p: BulkPanel): WorkshopTab? = when (p) {
        BulkPanel.ASSAULT -> WorkshopTab.ASSAULT; BulkPanel.SHIELD -> WorkshopTab.SHIELD; BulkPanel.LEDGER -> WorkshopTab.LEDGER
        else -> null
    }

    private fun bindWorkshopSwitch(p: BulkPanel) {
        workshopSwitch.removeAllViews()
        val entries = listOf(NavTab.ASSAULT, NavTab.SHIELD, NavTab.LEDGER)
        if (!showWorkshopSwitch || entries.none { it.panel == p }) { workshopSwitch.visibility = View.GONE; return }
        workshopSwitch.visibility = View.VISIBLE
        for ((i, t) in entries.withIndex()) {
            val selected = t.panel == p
            val vaultLocked = t == NavTab.LEDGER && !com.toasteralley.emberwatch.core.LaunchConfig.vaultOpen(EmberwatchApp.instance.save, EmberwatchApp.instance.bypassGates)
            workshopSwitch.addView(activity.label(if (vaultLocked) t.label + " (LOCKED)" else t.label, 11f, if (selected) WORKSHOP_SWITCH_ACTIVE else 0xCCF6E7CC.toInt(), bold = true).apply {
                tag = "wsSwitch:${t.name}"; contentDescription = "Switch to ${t.label}"
                gravity = Gravity.CENTER; maxLines = 1
                minHeight = activity.dp(40); minimumHeight = activity.dp(40)
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 7, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                background = TileKit.menuDrawable(activity.resources.displayMetrics.density, if (selected) TileTone.ACTIVE else TileTone.TILE, cutDp = 7f)
                isClickable = true; isFocusable = true
                setOnClickListener { if (!selected) open(t.panel) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                if (i > 0) marginStart = activity.dp(4)
            })
        }
    }

    fun rebuild() {
        val p = current ?: return
        val app = EmberwatchApp.instance
        val save = app.save
        title.text = when (p) {
            BulkPanel.ASSAULT -> "Assault"; BulkPanel.SHIELD -> "Shield"; BulkPanel.LEDGER -> "Vault"
            BulkPanel.ANCIENTS -> "Ancients"; BulkPanel.ENHANCEMENTS -> "The Forge"; BulkPanel.RESEARCH -> "Research Bay"
        }
        updateBalance()
        selectorHost.removeAllViews(); cycleHost.removeAllViews()
        bindWorkshopSwitch(p)
        val workshop = workshopTab(p)
        // Hub Workshop tabs (Assault / Shield / Vault): the card top sits 132 dp from the top and ends just above
        // the bottom bar. Normal tight inner top padding, so the header + tile grid sit right under the card top.
        val hubWorkshop = hubOverlay && workshop != null
        // In-run Workshop keeps its original inner top offset; the hub no longer needs it (the card top moved instead).
        val topDrop = when {
            workshop == null -> 0
            hubOverlay -> 0
            else -> activity.dp(WORKSHOP_TOP_TRIM_DP)
        }
        card.setPadding(activity.dp(14), activity.dp(10) + topDrop, activity.dp(14), activity.dp(12))
        (card.layoutParams as LayoutParams).apply {
            val m = activity.dp(12)
            val top = if (hubWorkshop) activity.dp(HUB_WORKSHOP_TOP_MARGIN_DP) else activity.dp(28)
            val bottom = if (hubOverlay) activity.dp(HUB_CARD_BOTTOM_GAP_DP) else activity.dp(28)
            setMargins(m, top, m, bottom)
            card.layoutParams = this
        }
        if (hubOverlay) fitAboveBottomBar()
        // Workshop tabs: black base card with an ember outline; the other panels keep the ember-brown card.
        card.background = if (workshop != null) roundedBg(Palette.BG, Palette.EMBER, activity.dp(14).toFloat(), activity.dp(2))
            else roundedBg(Palette.WS_CARD, Palette.ROW_BORDER, activity.dp(14).toFloat())
        setBackgroundColor(if (workshop != null) Palette.SCRIM else Palette.WS_SCRIM)
        if (p == BulkPanel.LEDGER && vaultLockShown) {
            // locked Vault: no buy-amount button
        } else if (workshop != null) {
            cycleHost.addView(WorkshopGridUi.cycleButton(activity, save.bulkTier(p)) { setTier(it) })
        } else if (p == BulkPanel.RESEARCH) {
            if (bayNav.pickerBay != null) selectorHost.addView(ResearchRows.searchBar(activity, researchQuery) { researchQuery = it; rebuild() },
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
        if (p == BulkPanel.LEDGER && vaultLockShown) {
            // Lean v1.0 launch: locked Vault shows why it is locked instead of its tiles.
            sink.note(com.toasteralley.emberwatch.core.LaunchConfig.VAULT_LOCKED_TEXT)
        } else when (p) {
            BulkPanel.ASSAULT, BulkPanel.SHIELD, BulkPanel.LEDGER ->
                WorkshopRows.build(workshop!!, sink, activity, onHoldStep = { updateBalance() }, afterBuy = { persist(); onPurchase(); rebuild() })
            BulkPanel.ANCIENTS -> AncientsRows.build(sink)
            BulkPanel.ENHANCEMENTS -> EnhancementRows.build(sink)
            BulkPanel.RESEARCH -> { bayNav.onChange = { persist(); rebuild() }
                ResearchRows.build(sink, researchQuery, activity, onHoldStep = { updateBalance() }, afterBuy = { persist(); onPurchase(); rebuild() }, nav = bayNav) }
        }
        scroll.post { scroll.scrollTo(0, y) }
    }
}
