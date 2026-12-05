package com.toasteralley.emberwatch.ui

import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.core.EmberMultipliers
import com.toasteralley.emberwatch.core.DiamondPerk
import com.toasteralley.emberwatch.core.EnemyPool
import com.toasteralley.emberwatch.core.Enhancement
import com.toasteralley.emberwatch.core.Gates
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Products
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.TowerStats
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.core.UltimateNames
import com.toasteralley.emberwatch.core.Ultimates
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.Workshop
import com.toasteralley.emberwatch.core.WorkshopTab
import kotlinx.coroutines.launch

private fun c(v: Double) = NumberFormat.compact(v)

/**
 * 1. Workshop: four tabs, ASSAULT / SHIELD / LEDGER (Ember buys permanent levels here; the in-run
 * panel sells temporary levels of the same upgrades for Cash) and ULTIMATES (Mithril).
 */
/**
 * Permanent Workshop rows for one tab (stat summary, levels, enhanced "base xN.NN = total" values,
 * Ember costs, caps, gates). Shared by [WorkshopActivity] and the main-menu [WorkshopPanel].
 */
object WorkshopRows {
    interface Sink {
        fun note(text: String)
        /** [onClick] performs the buy; the host persists and rebuilds afterwards. */
        fun row(title: String, desc: String, action: String?, enabled: Boolean, onClick: () -> Unit)
    }

    fun build(t: WorkshopTab, out: Sink) {
        val app = com.toasteralley.emberwatch.EmberwatchApp.instance
        val save = app.save
        val s = TowerStats.resolve(save)
        out.note(when (t) {
            WorkshopTab.ASSAULT -> "DMG ${c(s.damage)} · ${"%.2f".format(s.fireRate)}/s · Crit ${"%.1f".format(s.critChance * 100)}% x${"%.2f".format(s.critFactor)} · Range ${"%.2f".format(s.range)}"
            WorkshopTab.SHIELD -> "Hull ${c(s.maxHealth)} · Repair ${c(s.effectiveRegen())}/s · Barrier ${"%.1f".format(s.defense * 100)}% · Plating -${c(s.defenseAbs)} · Fortification ${c(s.wallMaxHp)}"
            WorkshopTab.LEDGER -> "Ember x${"%.2f".format(s.emberGain)} · Cash x${"%.2f".format(s.tribute)} · Interest ${"%.1f".format(s.interest * 100)}%"
        } + "\nPermanent levels (Ember). In runs, the same upgrades can be raised temporarily with Cash.")
        for (u in Upgrade.ofTab(t)) {
            val lvl = save.level(u)
            if (!Workshop.gateOpen(u, save, app.bypassGates)) { out.row(u.label, "Locked: reach wave ${u.gateWave}", null, true) {}; continue }
            val maxed = lvl >= u.maxLevel
            val cost = u.emberCost(lvl)
            val enh = s.enhancement
            out.row("${u.label}  Lv $lvl/${u.maxLevel}", "${u.description}\n${u.formatEnhanced(lvl, enh)} → ${if (maxed) "max" else u.formatEnhanced(lvl + 1, enh)}",
                if (maxed) "MAX" else "${c(cost)} Ember", Workshop.canBuy(u, save, app.bypassGates)) {
                Workshop.buy(u, save, app.bypassGates)
            }
        }
    }
}

open class WorkshopActivity : ListScreenActivity() {
    override val screenTitle = "Workshop"
    private var tab: WorkshopTab? = WorkshopTab.ASSAULT     // null = ULTIMATES tab
    protected open val startOnUltimates = false

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        if (startOnUltimates) tab = null
        super.onCreate(savedInstanceState)
    }

    override fun buildRows() {
        list.addView(android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            val lp = { android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) } }
            for (t in WorkshopTab.entries) addView(emberButton(t.label, t != tab) { tab = t; build() }.apply { textSize = 12f }, lp())
            addView(emberButton(UltimateNames.TAB.uppercase(), tab != null) { tab = null; build() }.apply { textSize = 12f }, lp())
        })
        val t = tab ?: return ultimateRows()
        WorkshopRows.build(t, object : WorkshopRows.Sink {
            override fun note(text: String) { this@WorkshopActivity.note(text) }
            override fun row(title: String, desc: String, action: String?, enabled: Boolean, onClick: () -> Unit) { addRow(title, desc, action, enabled, onClick) }
        })
    }

    /** ULTIMATES tab: nine Mithril Ultimate Weapons, three stats each, then Ultimate Weapon Plus. */
    private fun ultimateRows() {
        if (!Gates.open(Gates.ULTIMATES_WAVE, save, app.bypassGates)) { note("Locked: reach wave ${Gates.ULTIMATES_WAVE}."); return }
        val next = Ultimates.nextUnlockCost(save)
        note("Mithril ${save.mithril} · unlocked ${Ultimates.unlockedCount(save)}/9" +
            (next?.let { " · next unlock costs $it Mithril (price set by unlock order)" } ?: " · Ultimate Weapon Plus available") +
            "\nUnlocked weapons fire automatically during runs. Earn Mithril from events or buy them in the Store.")
        for (u in Ultimate.entries) {
            section(u.label.uppercase())
            if (!Ultimates.isUnlocked(save, u)) {
                val c = next ?: 0
                addRow("${u.label} (locked)", u.description, "Unlock $c", next != null && save.mithril >= c) { Ultimates.unlock(save, u) }
                continue
            }
            for (i in 0 until 3) {
                val st = u.stat(i); val l = Ultimates.level(save, u, i); val maxed = l >= st.maxLevel
                addRow("${st.label}  Lv $l/${st.maxLevel}", "${st.format(l)} → ${if (maxed) "max" else st.format(l + 1)}",
                    if (maxed) "MAX" else "${st.cost(l)} Mithril", Ultimates.canUpgrade(save, u, i)) { Ultimates.upgrade(save, u, i) }
            }
        }
        section("ULTIMATE WEAPON PLUS")
        if (!Ultimates.plusAvailable(save)) { note("Unlock all nine Ultimate Weapons to unlock Plus abilities."); return }
        val pc = Ultimates.nextPlusCost(save)
        for (u in Ultimate.entries) {
            val has = Ultimates.hasPlus(save, u)
            addRow(u.plusLabel, u.plusDescription, if (has) "OWNED" else "${pc ?: 0} Mithril",
                !has && pc != null && save.mithril >= pc) { Ultimates.buyPlus(save, u) }
        }
    }
}

/** 2. Pause-menu "Ultimates": the Workshop's ULTIMATES tab (replaces the old Diamond Ultimate Weapons screen). */
class UltimatesActivity : WorkshopActivity() {
    override val startOnUltimates = true
}

/** 3. Gem Perks. */
class PerksActivity : ListScreenActivity() {
    override val screenTitle = "Gem Perks"
    override fun buildRows() {
        if (!Gates.open(Gates.PERKS_WAVE, save, app.bypassGates)) { note("Locked: reach wave ${Gates.PERKS_WAVE}."); return }
        note("Gems come from Spiral Boss kills and first-time milestones (every 10 best-wave).")
        for (p in DiamondPerk.entries) {
            val lvl = save.level(p); val cost = p.cost(lvl); val maxed = lvl >= p.maxLevel
            addRow("${p.label}  Lv $lvl/${p.maxLevel}", p.description, if (maxed) "MAX" else "$cost Gems", !maxed && save.gems >= cost) {
                if (save.gems >= cost) { save.gems -= cost; save.perks[p.name] = lvl + 1; save.lifetime.gemsSpentPerks += cost }
            }
        }
    }
}

/** 4. Enhancement window: global multiplier over everything. */
class EnhancementActivity : ListScreenActivity() {
    override val screenTitle = "Enhancement"
    override fun buildRows() {
        if (!Gates.open(Gates.ENHANCEMENT_WAVE, save, app.bypassGates)) { note("Locked: reach wave ${Gates.ENHANCEMENT_WAVE}."); return }
        val lvl = save.enhancement
        note("A global multiplier over Workshop, LEDGER and defense stats, crit bonuses, ultimate damage and all Ember income. " +
            "Chances and percents still respect their caps. Milestone bonus (+5%, compounding) every ${Enhancement.MILESTONE_EVERY} levels. Current cap: ${Enhancement.ENHANCEMENT_CAP}.")
        val maxed = lvl >= Enhancement.ENHANCEMENT_CAP
        val cost = Enhancement.cost(lvl)
        val pool = EnemyPool.allowedTiers(lvl)
        note("Enemy pool: " + pool.joinToString { it.name.lowercase().replace('_', '-') } +
            when {
                lvl < EnemyPool.DANGEROUS_UNLOCK_LEVEL -> " · dangerous shapes join at level ${EnemyPool.DANGEROUS_UNLOCK_LEVEL}"
                lvl < EnemyPool.ALL_UNLOCK_LEVEL -> " · boss-level & endgame shapes join at level ${EnemyPool.ALL_UNLOCK_LEVEL}"
                else -> ""
            })
        addRow("Level $lvl / ${Enhancement.ENHANCEMENT_CAP}",
            "x${"%.2f".format(Enhancement.multiplier(lvl))} → ${if (maxed) "cap reached" else "x${"%.2f".format(Enhancement.multiplier(lvl + 1))}"}" +
                (if (!maxed && (lvl + 1) % Enhancement.MILESTONE_EVERY == 0) "  ★ milestone" else ""),
            if (maxed) "CAP" else "${c(cost)} Ember", !maxed && save.ember >= cost) {
            if (save.ember >= cost) {
                save.ember -= cost; save.enhancement = lvl + 1
                save.lifetime.spendEmber(com.toasteralley.emberwatch.core.EmberSpend.ENHANCEMENT, cost.toDouble())
                save.lifetime.enhancementLevelsBought++
            }
        }
        section("NEXT MILESTONES")
        var m = (lvl / Enhancement.MILESTONE_EVERY + 1) * Enhancement.MILESTONE_EVERY
        repeat(2) { note("Level $m: x${"%.2f".format(Enhancement.multiplier(m))}"); m += Enhancement.MILESTONE_EVERY }
    }
}

/**
 * 5. Research Bay: 5 slots (slot 1 free, 2–5 bought with Gems), real wall-clock timers,
 * Gem rush, per-slot auto-research, and tabs MAIN / ASSAULT / SHIELD / LEDGER plus search.
 */
class ResearchActivity : ListScreenActivity() {
    override val screenTitle = "Research Bay"
    override val refreshMs = 1000L
    private var tab = com.toasteralley.emberwatch.core.ResearchTab.MAIN
    private var query = ""
    override fun onTick() { app.tickResearch() }

    private fun progressBar(fraction: Double) = list.addView(
        android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; progress = (fraction * 1000).toInt().coerceIn(0, 1000)
        },
        android.widget.LinearLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, dp(8)))

    override fun buildRows() {
        val bay = ResearchBay(save)
        val bypass = app.bypassGates
        val speed = ResearchBay.speedMultiplier(save); val disc = ResearchBay.discountMultiplier(save)
        note("Research speed x${"%.2f".format(speed)} · Ember cost x${"%.3f".format(disc)} · timers keep running while the app is closed.")

        section("SLOTS")
        for (i in 0 until ResearchBay.MAX_SLOTS) {
            if (i >= bay.slotsUnlocked) {
                if (i == bay.slotsUnlocked) {
                    val price = bay.nextSlotPrice() ?: 0
                    addRow("Slot ${i + 1} (locked)", "Unlock once with Gems", "$price Gems", save.gems >= price) { bay.unlockNextSlot() }
                } else addRow("Slot ${i + 1} (locked)", "Unlock slot ${i} first · ${ResearchBay.SLOT_PRICES[i]} Gems", null)
                continue
            }
            val a = bay.inSlot(i)
            if (a == null) addRow("Slot ${i + 1}: empty", "Pick a line below to start it here.", null)
            else {
                val rush = bay.rushPrice(i)
                addRow("Slot ${i + 1}: ${a.project.label} → Lv ${a.targetLevel}",
                    "${(bay.progress(a) * 100).toInt()}% · ${NumberFormat.duration(bay.remainingMs(a))} left",
                    "Rush $rush Gems", save.gems >= rush) { bay.rush(i) }
                progressBar(bay.progress(a))
            }
            addRow("   Auto-research (slot ${i + 1})", "Queue the next level of the same line when one finishes, if affordable",
                if (bay.isAuto(i)) "AUTO ON" else "AUTO OFF") { bay.setAuto(i, !bay.isAuto(i)) }
        }

        list.addView(android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            val lp = { android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(4) } }
            for (t in com.toasteralley.emberwatch.core.ResearchTab.entries)
                addView(emberButton(t.label, t != tab || query.isNotEmpty()) { tab = t; query = ""; build() }.apply { textSize = 12f }, lp())
            addView(emberButton(if (query.isEmpty()) "SEARCH" else "CLEAR") {
                if (query.isNotEmpty()) { query = ""; build(); return@emberButton }
                val input = android.widget.EditText(this@ResearchActivity).apply { hint = "e.g. damage" }
                AlertDialog.Builder(this@ResearchActivity).setTitle("Search research").setView(input)
                    .setPositiveButton("Search") { _, _ -> query = input.text.toString().trim(); build() }
                    .setNegativeButton("Cancel", null).show()
            }.apply { textSize = 12f }, lp())
        }.apply { setPadding(0, dp(12), 0, 0) })

        fun row(p: ResearchProject) {
            val lvl = save.level(p)
            if (!bay.gateOpen(p, bypass)) { addRow(p.label, "Locked: reach wave ${p.gateWave}", null); return }
            val maxed = lvl >= p.maxLevel
            val check = bay.check(p, bypass)
            val cap = com.toasteralley.emberwatch.core.WorkshopLabs.upgradeOf(p)?.let { u ->
                " Workshop cap now ${com.toasteralley.emberwatch.core.WorkshopLabs.effectiveMax(u, save)}."
            } ?: ""
            val enh = Enhancement.multiplier(save.enhancement)
            val shown = p.formatEnhanced(lvl, enh)
            val desc = (when (p) {
                ResearchProject.GAME_SPEED -> com.toasteralley.emberwatch.core.GameSpeeds.rowDescription(save)
                ResearchProject.BOSS_FREQUENCY -> com.toasteralley.emberwatch.core.BossFrequency.rowDescription(save)
                else -> p.description + cap
            }) + (if (shown.isNotEmpty()) "\n$shown" else "") + if (maxed) "\nComplete" else
                "\nNext: ${c(bay.cost(p, lvl))} Ember · ${NumberFormat.duration(bay.duration(p, lvl))}"
            addRow("${p.label}  Lv $lvl/${p.maxLevel}", desc,
                when { maxed -> "DONE"; check is ResearchBay.StartResult.Blocked -> check.reason; else -> "Research" },
                check == ResearchBay.StartResult.Ok) { bay.start(p, bypass) }
        }
        val lines = ResearchProject.entries.filter { !it.isRetired }
        if (query.isNotEmpty()) {
            section("RESULTS FOR \"$query\"")
            lines.filter { it.label.contains(query, ignoreCase = true) }.forEach { row(it) }
        } else {
            section(tab.label)
            lines.filter { it.tab == tab }.forEach { row(it) }
        }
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
            val desc = m.description + "\nNow ${m.format(lvl)}" + if (maxed) " · Complete" else
                " → ${m.format(lvl + 1)} · ${c(m.emberCost(lvl))} Ember · ${NumberFormat.duration(m.durationMs(lvl))}"
            addRow("${m.label}  Lv $lvl/${m.maxLevel}", desc,
                when { maxed -> "DONE"; check is com.toasteralley.emberwatch.core.MasteryLab.StartResult.Blocked -> check.reason; else -> "Research" },
                check == com.toasteralley.emberwatch.core.MasteryLab.StartResult.Ok) { lab.start(m, dbg) }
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
        note("All packs are permanent and stack multiplicatively with each other and with research and enhancement. " +
            "Current pack multiplier: x${"%.1f".format(EmberMultipliers.packs(owned))} · total Ember multiplier x${c(app.displayEmberMultiplier(now))}")
        for (p in Products.ALL) {
            val has = p.id in owned
            val price = app.billing.priceOf(p.id)
            addRow(p.title, "x${p.emberMultiplier} Ember forever" +
                (if (price == null && !has) "\nUnavailable until published on Google Play" else ""),
                if (has) "Owned" else price ?: p.listPrice, !has) { app.billing.launchPurchase(this, p.id) }
        }
        section("STONES")
        note("Mithril unlocks and upgrades Ultimate Weapons. Consumable: buy as often as you like. You have ${save.mithril}.")
        for (p in com.toasteralley.emberwatch.core.StonePacks.ALL) {
            val price = app.billing.priceOf(p.id)
            addRow(p.title, "${p.mithril} Mithril" + (if (price == null) "\nUnavailable until published on Google Play" else ""),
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
