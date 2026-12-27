package com.toasteralley.emberwatch.ui

import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.EmberMultipliers
import com.toasteralley.emberwatch.core.DiamondPerk
import com.toasteralley.emberwatch.core.Enhancement
import com.toasteralley.emberwatch.core.Gates
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Products
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.TowerStats
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.AncientNames
import com.toasteralley.emberwatch.core.Ancients
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.Workshop
import com.toasteralley.emberwatch.core.WorkshopTab
import kotlinx.coroutines.launch

private fun c(v: Double) = NumberFormat.compact(v)

/**
 * 1. Workshop: four tabs, ASSAULT / SHIELD / LEDGER (Ember buys permanent levels here; the in-run
 * panel sells temporary levels of the same upgrades for Cash) and ANCIENTS (Mithril).
 */
open class WorkshopActivity : ListScreenActivity() {
    override val screenTitle = "Workshop"
    override val backdrop: Int get() = Palette.WS_BG
    private var tab: WorkshopTab? = WorkshopTab.ASSAULT     // null = ANCIENTS tab
    protected open val startOnAncients = false
    private fun vaultLocked() = !com.toasteralley.emberwatch.core.LaunchConfig.vaultOpen(save, app.bypassGates)

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        if (startOnAncients) tab = null
        super.onCreate(savedInstanceState)
        // Lean v1.0 launch: the Ancients screen cannot be opened while locked out.
        if (startOnAncients && !com.toasteralley.emberwatch.core.LaunchConfig.ancientsAvailable(app.bypassGates)) finish()
    }

    /** Tab names stay on one line on narrow phones (they used to wrap as "ASSAUL / T"). */
    private fun android.widget.Button.oneLine() {
        maxLines = 1; setPadding(dp(4), paddingTop, dp(4), paddingBottom)
        setAutoSizeTextTypeUniformWithConfiguration(7, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
    }

    override fun buildRows() {
        list.addView(android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            val lp = { android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) } }
            for (t in WorkshopTab.entries) addView(emberButton(
                if (t == WorkshopTab.LEDGER && vaultLocked()) t.label + " (LOCKED)" else t.label, t != tab) { tab = t; build() }.apply { oneLine() }, lp())
            if (com.toasteralley.emberwatch.core.LaunchConfig.ancientsAvailable(app.bypassGates))
                addView(emberButton(AncientNames.TAB.uppercase(), tab != null) { tab = null; build() }.apply { oneLine() }, lp())
        })
        if (tab == null && !com.toasteralley.emberwatch.core.LaunchConfig.ancientsAvailable(app.bypassGates)) tab = WorkshopTab.ASSAULT
        val t = tab
        if (t == null) {
            addBulkSelector(BulkPanel.ANCIENTS)
            AncientsRows.build(sink)
        } else if (t == WorkshopTab.LEDGER && vaultLocked()) {
            // Lean v1.0 launch: the Vault stays locked until Ember Tokens dropped by mobs are saved.
            note(com.toasteralley.emberwatch.core.LaunchConfig.VAULT_LOCKED_TEXT)
        } else {
            val panel = WorkshopRows.panelOf(t)
            list.addView(android.widget.LinearLayout(this).apply {
                gravity = android.view.Gravity.END
                addView(WorkshopGridUi.cycleButton(this@WorkshopActivity, save.bulkTier(panel)) { save.setBulkTier(panel, it); app.persist(); build() })
            }, android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
            WorkshopRows.build(t, sink, this, onHoldStep = {}, afterBuy = { app.persist(); build() })
        }
    }
}

/** 2. Pause-menu "Ancients": the Workshop's ANCIENTS tab (replaces the old Diamond Ancients screen). */
class AncientsActivity : WorkshopActivity() {
    override val startOnAncients = true
}

/** 3. Diamond Perks. */
class PerksActivity : ListScreenActivity() {
    override val screenTitle = "Diamond Perks"
    override fun buildRows() {
        if (!Gates.open(Gates.PERKS_WAVE, save, app.bypassGates)) { note("Locked: reach wave ${Gates.PERKS_WAVE}."); return }
        note("Diamonds come from Boss kills and first-time milestones (every 10 best-wave).")
        for (p in DiamondPerk.entries) {
            fun spec(): RowSpec {
                val lvl = save.level(p); val cost = p.cost(lvl); val maxed = lvl >= p.maxLevel
                return RowSpec("${p.label}  Lv $lvl/${p.maxLevel}", p.description, if (maxed) "MAX" else "$cost Diamonds", !maxed && save.diamonds >= cost)
            }
            fun buy() {
                val lvl = save.level(p); val cost = p.cost(lvl)
                if (lvl < p.maxLevel && save.diamonds >= cost) { save.diamonds -= cost; save.perks[p.name] = lvl + 1; save.lifetime.diamondsSpentPerks += cost; com.toasteralley.emberwatch.core.LiveProgress.diamondsSpent(save, cost.toLong()) }
            }
            val hold = Hold("Diamonds", {
                val lvl = save.level(p)
                if (lvl >= p.maxLevel) com.toasteralley.emberwatch.core.HoldStep.MAXED
                else if (save.diamonds < p.cost(lvl)) com.toasteralley.emberwatch.core.HoldStep.BROKE
                else { buy(); if (save.level(p) >= p.maxLevel) com.toasteralley.emberwatch.core.HoldStep.MAXED else com.toasteralley.emberwatch.core.HoldStep.CONTINUE }
            }, ::spec)
            val s = spec()
            addRow(s.title, s.desc, s.action, s.enabled, hold = hold) { buy() }
        }
    }
}

/** 4. Enhancement window: global multiplier over everything (also the ENHANCEMENTS tab pop-up). */
class EnhancementActivity : ListScreenActivity() {
    override val screenTitle = "The Forge"
    override fun buildRows() {
        addBulkSelector(BulkPanel.ENHANCEMENTS)
        EnhancementRows.build(sink)
    }
}

/**
 * 5. Research Bay: 5 slots (slot 1 free, 2–5 bought with Diamonds), real wall-clock timers,
 * Diamond rush, per-slot auto-research, and a grouped tile grid (Core / Assault / Shield / Ledger) plus search.
 */
class ResearchActivity : ListScreenActivity() {
    override val screenTitle = "Research Bay"
    override val refreshMs = 1000L
    private var query = ""
    private val bayNav = ResearchRows.BayNav().also { it.onChange = { app.persist(); build() } }
    override fun onTick() { app.tickResearch() }

    override fun buildRows() {
        if (bayNav.pickerBay != null) list.addView(ResearchRows.searchBar(this, query) { query = it; build() },
            android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) })
        ResearchRows.build(sink, query, this, afterBuy = { app.persist(); build() }, nav = bayNav)
    }
}

/**
 * Research tab (Mastery research): separate from the Research Bay. Unlocks once every Workshop
 * upgrade is at max permanent level; costs Ember; real-time timers; 2 own slots.
 */
class MasteryActivity : ListScreenActivity() {
    override val screenTitle = "Research"
    override val refreshMs = 1000L
    private var cat = com.toasteralley.emberwatch.core.ResearchCategory.ASSAULT
    override fun onTick() { app.tickResearch() }
    override fun buildRows() {
        val lab = app.masteryLab()
        val dbg = app.researchTabDebugUnlocked
        if (!com.toasteralley.emberwatch.core.MasteryLab.isUnlocked(save, dbg)) {
            note("Locked. ${com.toasteralley.emberwatch.core.MasteryLab.lockedText(save)}\n" +
                "Mastery research deepens your maxed upgrades. Research Bay projects are separate.")
            return
        }
        list.addView(android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            for (t in com.toasteralley.emberwatch.core.ResearchCategory.entries) addView(emberButton(t.label.removeSuffix(" Research").uppercase(), t != cat) { cat = t; build() },
                android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        })
        note("${cat.label} · ${com.toasteralley.emberwatch.core.MasteryLab.SLOTS} slots · paid in Ember up front · timers keep running while the app is closed.")
        if (save.activeMastery.isNotEmpty()) section("IN PROGRESS")
        for (a in save.activeMastery) addRow("${a.mastery.label} → Lv ${a.targetLevel}", "Done in ${NumberFormat.duration(lab.remainingMs(a))}", null)
        section(cat.label.uppercase())
        for (m in com.toasteralley.emberwatch.core.Mastery.of(cat)) {
            val lvl = save.level(m); val maxed = lvl >= m.maxLevel
            val check = lab.check(m, dbg)
            val broke = check is com.toasteralley.emberwatch.core.MasteryLab.StartResult.Blocked && check.reason == "Need Ember"
            val desc = m.description + "\nNow ${m.format(lvl)}" + if (maxed) "\nComplete"
                else "\nNext: ${NumberFormat.duration(m.durationMs(lvl))}"
            addRow("${m.label}  Lv $lvl/${m.maxLevel}", desc, levelLabel(lvl, m.maxLevel),
                enabled = !maxed && (check == com.toasteralley.emberwatch.core.MasteryLab.StartResult.Ok || broke),
                dim = broke) {
                if (broke) {
                    android.widget.Toast.makeText(this, "Not enough Ember", android.widget.Toast.LENGTH_SHORT).show()
                } else lab.start(m, dbg)
            }
        }
    }
}

/** Store: IAP packs (Play Billing). */
class StoreActivity : ListScreenActivity() {
    override val screenTitle = "Store"
    override val refreshMs = 1000L
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { app.billing.owned.collect { build() } }
        lifecycleScope.launch { app.billing.products.collect { build() } }
        lifecycleScope.launch { app.billing.messages.collect { toast(it); build() } }
    }
    override fun buildRows() {
        val owned = app.owned
        val now = System.currentTimeMillis()
        PromotionsUi.add(this, list)
        section("DIAMONDS")
        note("Diamonds are the pay-to-win currency: spend them on Finish Now in the Research Bay to complete any running timer instantly, and on research slots and Diamond Perks. Consumable: buy as often as you like. You have ${"%,d".format(save.diamonds)} Diamonds.")
        for (p in com.toasteralley.emberwatch.core.DiamondPacks.ALL) {
            val price = app.billing.priceOf(p.id)
            val diamonds = "%,d".format(p.diamonds)
            addRow("${if (p.featured) "★ " else ""}$diamonds Diamonds",
                "${p.title} · $${p.usd} pack" + (if (p.featured) " · DEFAULT PACK" else "") +
                    (if (price == null) "\nUnavailable until published on Google Play" else ""),
                price ?: p.listPrice, true, danger = p.featured) { app.billing.launchPurchase(this, p.id) }
        }
        section("EMBER PACKS")
        note("All packs are permanent and stack multiplicatively with each other and with research and The Forge. " +
            "Current pack multiplier: x${"%.1f".format(EmberMultipliers.packs(owned))} · total Ember multiplier x${c(app.displayEmberMultiplier(now))}")
        for (p in Products.ALL) {
            val has = p.id in owned
            val price = app.billing.priceOf(p.id)
            addRow(p.title, "x${p.emberMultiplier} Ember forever" +
                (if (price == null && !has) "\nUnavailable until published on Google Play" else ""),
                if (has) "Owned" else price ?: p.listPrice, !has) { app.billing.launchPurchase(this, p.id) }
        }
        section("MITHRIL CRATES")
        note("Mithril unlocks and upgrades Ancients. Every crate also includes bonus Diamonds. Consumable: buy as often as you like. You have ${"%,d".format(save.mithril)} Mithril.")
        for (p in com.toasteralley.emberwatch.core.StonePacks.ALL) {
            val price = app.billing.priceOf(p.id)
            addRow(p.title, "${"%,d".format(p.mithril)} Mithril + ${"%,d".format(p.bonusDiamonds)} Bonus Diamonds · ${p.listPrice} crate" +
                (if (price == null) "\nUnavailable until published on Google Play" else ""),
                price ?: p.listPrice, true) { app.billing.launchPurchase(this, p.id) }
        }
        section("PURCHASES")
        addRow("Restore purchases", "Re-sync owned packs from Google Play", "Restore") { app.billing.restorePurchasesAsync(userInitiated = true) }
    }
}

/** Settings as a full screen (pause menu, debug menu). Rows are shared with the main-menu pop-up ([SettingsPanel]). */
class SettingsActivity : ListScreenActivity() {
    override val screenTitle = "Settings"
    override fun buildRows() {
        SettingsRows.build(this, object : SettingsRows.Sink {
            override fun row(title: String, desc: String, action: String, onClick: () -> Unit) { addRow(title, desc, action) { onClick() } }
            override fun note(text: String) { this@SettingsActivity.note(text) }
            override fun rebuild() { build() }
        })
    }
}

/**
 * Store > Promotions: placeholder high-tier run multiplier offers for the Store / Promotions page reached from the
 * main-menu STORE tile. Corner-cut outlined cards in Ember Orange / Warm Cream. Placeholder price buttons only show a
 * "Coming soon" notice; no Play Billing products are wired for these yet. Tags: "promotionsSection", "promo:<key>",
 * "promoPrice:<key>".
 */
object PromotionsUi {
    data class Promo(val key: String, val badge: String, val title: String, val desc: String, val price: String)

    val OFFERS = listOf(
        Promo("run_ember_cash_2", "x2", "Run Ember & Cash Boost", "Double the Ember and Cash earned during every run.", "$4.99"),
        Promo("run_ember_cash_5", "x5", "Run Ember & Cash Surge", "Five times the Ember and Cash earned during every run.", "$19.99"),
        Promo("run_ember_cash_10", "x10", "Run Ember & Cash Inferno", "Ten times the Ember and Cash earned during every run.", "$49.99"),
    )

    fun add(activity: android.app.Activity, list: LinearLayout) {
        val d = activity::dp
        list.addView(activity.label("PROMOTIONS", 15f, Palette.EMBER, bold = true).apply {
            tag = "promotionsSection"; letterSpacing = 0.18f; setPadding(0, d(12), 0, d(2))
        })
        list.addView(activity.label("High-tier run multipliers. Promotions are coming soon.", 12f, Palette.TEXT_DIM))
        for (o in OFFERS) {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
                tag = "promo:${o.key}"
                background = TileKit.drawable(activity.resources.displayMetrics.density, TileTone.TILE, cutDp = 10f)
                setPadding(d(12), d(10), d(12), d(10))
                addView(activity.label(o.badge, 20f, Palette.EMBER, bold = true).apply {
                    tag = "promoBadge:${o.key}"; gravity = android.view.Gravity.CENTER
                    background = TileKit.drawable(activity.resources.displayMetrics.density, TileTone.ACTIVE, cutDp = 8f)
                }, LinearLayout.LayoutParams(d(58), d(50)))
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(activity.label(o.title, 15f, Palette.TEXT, bold = true))
                    addView(activity.label(o.desc, 12f, Palette.TEXT_DIM))
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = d(10); marginEnd = d(8) })
                addView(activity.label(o.price, 14f, HubTileStyle.INK, bold = true).apply {
                    tag = "promoPrice:${o.key}"; contentDescription = "${o.title}, ${o.price}, coming soon"
                    gravity = android.view.Gravity.CENTER
                    minWidth = d(64); minHeight = d(44)
                    setPadding(d(10), d(6), d(10), d(6))
                    background = TileKit.drawable(activity.resources.displayMetrics.density, TileTone.BATTLE, cutDp = 8f)
                    isClickable = true; isFocusable = true
                    setOnClickListener { android.widget.Toast.makeText(activity, "${o.title}: coming soon", android.widget.Toast.LENGTH_SHORT).show() }
                })
            }
            list.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = d(8) })
        }
    }
}
