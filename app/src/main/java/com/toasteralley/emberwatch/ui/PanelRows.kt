package com.toasteralley.emberwatch.ui

import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.AutoRestart
import com.toasteralley.emberwatch.core.BackgroundPlay
import com.toasteralley.emberwatch.core.BulkBuy
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.EmberMultipliers
import com.toasteralley.emberwatch.core.EnemyPool
import com.toasteralley.emberwatch.core.HoldStep
import com.toasteralley.emberwatch.core.Enhancement
import com.toasteralley.emberwatch.core.Gates
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.RiftLeap
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.ResearchTab
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.core.Ultimates
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.Workshop
import com.toasteralley.emberwatch.core.WorkshopLabs
import com.toasteralley.emberwatch.core.WorkshopTab

private fun c(v: Double) = NumberFormat.compact(v)

/** Where progression rows are written: a full-screen list, or a pop-up panel. The host persists and rebuilds after [row] clicks. */
interface RowSink {
    fun note(text: String)
    fun section(text: String)
    /** [onClick] performs the buy; the host persists and rebuilds afterwards. */
    /** [enabled] = tappable; [dim] = tappable but faded (cannot afford yet). */
    fun row(title: String, desc: String, action: String?, enabled: Boolean, dim: Boolean = false, hold: Hold? = null, onClick: () -> Unit)
    fun row(spec: RowSpec, hold: Hold? = null, onClick: () -> Unit) = row(spec.title, spec.desc, spec.action, spec.enabled, spec.dim, hold, onClick)
    fun progress(fraction: Double) {}
}

/** Cost label for Research bulk buy: "+37 • 1.2e9" (levels it funds, then the total Ember). */
internal fun bulkLabel(levels: Int, cost: Double) = "+$levels • ${c(cost)}"

/**
 * Workshop / Ultimates / Enhancement buy button text: the row's CURRENT level counting up toward its max
 * ("Lv 12 / 50", or "MAX" when full). Never blank, never a currency amount; the cost is deducted on tap.
 */
internal fun levelLabel(level: Int, max: Int): String = if (level >= max) "MAX" else "Lv $level / $max"

/** Press-and-hold auto-repeat for a levelled shop row: one buy per step; ends when maxed or out of [currency]. */
private fun shopHold(currency: String, spec: () -> RowSpec, maxed: () -> Boolean, affordable: () -> Boolean, buy: () -> Unit) =
    Hold(currency, {
        if (maxed()) HoldStep.MAXED
        else if (!affordable()) HoldStep.BROKE
        else { buy(); if (maxed()) HoldStep.MAXED else HoldStep.CONTINUE }
    }, spec)

/** Toast shown when a shop button is tapped without enough currency (the button is dimmed, not dead). */
private fun notEnough(currency: String) {
    val app = EmberwatchApp.instance
    android.widget.Toast.makeText(app, "Not enough $currency", android.widget.Toast.LENGTH_SHORT).show()
}

/**
 * Segmented bulk-buy toggle (x1, x10, x25, x50, x100, Max). One tap on a row buys up to that many levels.
 * Tags: "bulkSelector" for the strip and "bulk:x10" etc. per segment; 48 dp tall touch targets.
 */
fun Context.bulkSelector(selected: BulkTier, onSelect: (BulkTier) -> Unit): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; tag = "bulkSelector"
        for (t in BulkTier.entries) {
            val on = t == selected
            addView(TextView(context).apply {
                text = t.label; tag = "bulk:${t.label}"; contentDescription = "Buy ${t.label}"
                textSize = 13f; gravity = Gravity.CENTER; isSelected = on
                setTypeface(typeface, if (on) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
                setTextColor(if (on) Palette.TEXT else Palette.TEXT_DIM)
                background = roundedBg(if (on) Palette.CORAL_DIM else Palette.BG_PANEL, if (on) Palette.CORAL else Palette.STEEL, dp(8).toFloat())
                minHeight = dp(48); minimumHeight = dp(48)
                isClickable = true; isFocusable = true
                setOnClickListener { onSelect(t) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) })
        }
    }

/** Permanent Workshop rows for one tab. Shared by [WorkshopActivity] and the Home-screen / in-run pop-up panel. */
object WorkshopRows {
    fun panelOf(t: WorkshopTab) = when (t) { WorkshopTab.ASSAULT -> BulkPanel.ASSAULT; WorkshopTab.SHIELD -> BulkPanel.SHIELD; WorkshopTab.LEDGER -> BulkPanel.LEDGER }

    fun build(t: WorkshopTab, out: RowSink) {
        val app = EmberwatchApp.instance
        val save = app.save
        val tier = save.bulkTier(panelOf(t))
        val s = com.toasteralley.emberwatch.core.TowerStats.resolve(save)
        out.note(when (t) {
            WorkshopTab.ASSAULT -> "DMG ${c(s.damage)} · ${"%.2f".format(s.fireRate)}/s · Crit ${"%.1f".format(s.critChance * 100)}% x${"%.2f".format(s.critFactor)} · Range ${"%.2f".format(s.range)}"
            WorkshopTab.SHIELD -> "Hull ${c(s.maxHealth)} · Repair ${c(s.effectiveRegen())}/s · Barrier ${"%.1f".format(s.defense * 100)}% · Plating -${c(s.defenseAbs)} · Fortification ${c(s.wallMaxHp)}"
            WorkshopTab.LEDGER -> "Ember x${"%.2f".format(s.emberGain)} · Cash x${"%.2f".format(s.tribute)} · Interest ${"%.1f".format(s.interest * 100)}%"
        } + "\nPermanent levels (Ember). In runs, the same upgrades can be raised temporarily with Cash.")
        for (u in Upgrade.ofTab(t)) {
            fun spec(): RowSpec {
                val lvl = save.level(u)
                val cap = WorkshopLabs.effectiveMax(u, save)
                val q = BulkBuy.workshopQuote(u, save, app.bypassGates, tier)
                return RowSpec("${u.label}  Lv $lvl/$cap", "${u.description}\n${u.label} ${u.formatEnhanced(lvl, Enhancement.multiplier(save.enhancement))}",
                    levelLabel(lvl, cap), lvl < cap, dim = !q.any)
            }
            val hold = shopHold("Ember", ::spec, { save.level(u) >= WorkshopLabs.effectiveMax(u, save) },
                { BulkBuy.workshopQuote(u, save, app.bypassGates, tier).any }) { BulkBuy.buyWorkshop(u, save, app.bypassGates, tier) }
            out.row(spec(), hold) {
                if (!BulkBuy.workshopQuote(u, save, app.bypassGates, tier).any) notEnough("Ember") else BulkBuy.buyWorkshop(u, save, app.bypassGates, tier)
            }
        }
    }
}

/** ULTIMATES: nine Mithril Ultimate Weapons, three stats each (bulk-buyable), then Ultimate Weapon Plus. */
object UltimatesRows {
    fun build(out: RowSink) {
        val app = EmberwatchApp.instance
        val save = app.save
        val tier = save.bulkTier(BulkPanel.ULTIMATES)
        val next = Ultimates.nextUnlockCost(save)
        out.note("Mithril ${save.mithril} · unlocked ${Ultimates.unlockedCount(save)}/9" +
            (if (next != null) " · next unlock available" else " · Ultimate Weapon Plus available") +
            "\nUnlocked weapons fire automatically during runs. Earn Mithril from events or buy them in the Store.")
        for (u in Ultimate.entries) {
            out.section(u.label.uppercase())
            if (!Ultimates.isUnlocked(save, u)) {
                val cost = next ?: 0
                val can = next != null && save.mithril >= cost
                out.row("${u.label} (locked)", u.description, levelLabel(0, 1), true, dim = !can) {
                    if (!can) notEnough("Mithril") else Ultimates.unlock(save, u)
                }
                continue
            }
            for (i in 0 until 3) {
                val st = u.stat(i)
                fun spec(): RowSpec {
                    val l = Ultimates.level(save, u, i)
                    return RowSpec("${st.label}  Lv $l/${st.maxLevel}", "${st.label} ${st.format(l)}", levelLabel(l, st.maxLevel), l < st.maxLevel,
                        dim = !BulkBuy.ultimateQuote(save, u, i, tier).any)
                }
                val hold = shopHold("Mithril", ::spec, { Ultimates.level(save, u, i) >= st.maxLevel },
                    { BulkBuy.ultimateQuote(save, u, i, tier).any }) { BulkBuy.buyUltimate(save, u, i, tier) }
                out.row(spec(), hold) {
                    if (!BulkBuy.ultimateQuote(save, u, i, tier).any) notEnough("Mithril") else BulkBuy.buyUltimate(save, u, i, tier)
                }
            }
        }
        out.section("ULTIMATE WEAPON PLUS")
        if (!Ultimates.plusAvailable(save)) { out.note("Unlock all nine Ultimate Weapons to unlock Plus abilities."); return }
        val pc = Ultimates.nextPlusCost(save)
        for (u in Ultimate.entries) {
            val has = Ultimates.hasPlus(save, u)
            val can = !has && pc != null && save.mithril >= pc
            out.row(u.plusLabel, u.plusDescription, levelLabel(if (has) 1 else 0, 1), !has, dim = !can) {
                if (!can) notEnough("Mithril") else Ultimates.buyPlus(save, u)
            }
        }
    }
}

/** ENHANCEMENTS: the global multiplier. Shared by [EnhancementActivity] and the bottom-bar pop-up. */
object EnhancementRows {
    fun build(out: RowSink) {
        val app = EmberwatchApp.instance
        val save = app.save
        val tier = save.bulkTier(BulkPanel.ENHANCEMENTS)
        val lvl = save.enhancement
        out.note("Emberforge Lv $lvl · ×${"%.2f".format(Enhancement.multiplier(lvl))}\n" +
            "A global multiplier over Workshop, LEDGER and defense stats, crit bonuses, ultimate damage and all Ember income. " +
            "Chances and percents still respect their caps. Milestone bonus (+5%, compounding) every ${Enhancement.MILESTONE_EVERY} levels. Current cap: ${Enhancement.ENHANCEMENT_CAP}.")
        val maxed = lvl >= Enhancement.ENHANCEMENT_CAP
        val q = BulkBuy.enhancementQuote(save, tier)
        val pool = EnemyPool.allowedTiers(lvl)
        out.note("Enemy pool: " + pool.joinToString { it.name.lowercase().replace('_', '-') } +
            when {
                lvl < EnemyPool.DANGEROUS_UNLOCK_LEVEL -> " · dangerous shapes join at level ${EnemyPool.DANGEROUS_UNLOCK_LEVEL}"
                lvl < EnemyPool.ALL_UNLOCK_LEVEL -> " · boss-level & endgame shapes join at level ${EnemyPool.ALL_UNLOCK_LEVEL}"
                else -> ""
            })
        fun spec(): RowSpec {
            val l = save.enhancement
            return RowSpec("Level $l / ${Enhancement.ENHANCEMENT_CAP}", "Multiplier ×${"%.2f".format(Enhancement.multiplier(l))}",
                levelLabel(l, Enhancement.ENHANCEMENT_CAP), l < Enhancement.ENHANCEMENT_CAP, dim = !BulkBuy.enhancementQuote(save, tier).any)
        }
        val hold = shopHold("Ember", ::spec, { save.enhancement >= Enhancement.ENHANCEMENT_CAP },
            { BulkBuy.enhancementQuote(save, tier).any }) { BulkBuy.buyEnhancement(save, tier) }
        out.row(spec(), hold) {
            if (!q.any) notEnough("Ember") else BulkBuy.buyEnhancement(save, tier)
        }
        out.section("NEXT MILESTONES")
        var m = (lvl / Enhancement.MILESTONE_EVERY + 1) * Enhancement.MILESTONE_EVERY
        repeat(2) { out.note("Level $m: ×${"%.2f".format(Enhancement.multiplier(m))}"); m += Enhancement.MILESTONE_EVERY }
    }
}

/** Research Bay rows: slots, tab strip, and lines with bulk-buy. Shared by [ResearchActivity] and the pop-up. */
object ResearchRows {
    /** MAIN / ASSAULT / SHIELD / LEDGER tabs plus SEARCH; [onTab] and [onSearch] rebuild the host. */
    fun tabStrip(ctx: Context, tab: ResearchTab, query: String, onTab: (ResearchTab) -> Unit, onSearch: (String) -> Unit): View =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; tag = "researchTabs"
            val lp = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = ctx.dp(4) } }
            for (t in ResearchTab.entries)
                addView(ctx.emberButton(t.label.lowercase().replaceFirstChar { it.uppercase() }, t != tab || query.isNotEmpty()) { onTab(t) }.apply { textSize = 12f;  tag = "researchTab:${t.label}"; minWidth = 0; minimumWidth = 0; setPadding(ctx.dp(4), ctx.dp(8), ctx.dp(4), ctx.dp(8)) }, lp())
            addView(ctx.emberButton(if (query.isEmpty()) "Search" else "Clear") {
                if (query.isNotEmpty()) { onSearch(""); return@emberButton }
                val input = EditText(ctx).apply { hint = "e.g. damage" }
                AlertDialog.Builder(ctx).setTitle("Search research").setView(input)
                    .setPositiveButton("Search") { _, _ -> onSearch(input.text.toString().trim()) }
                    .setNegativeButton("Cancel", null).show()
            }.apply { textSize = 12f; tag = "researchSearch"; minWidth = 0; minimumWidth = 0; setPadding(ctx.dp(4), ctx.dp(8), ctx.dp(4), ctx.dp(8)) }, lp())
        }.apply { setPadding(0, ctx.dp(12), 0, 0) }

    /**
     * Research Bay list. Every non-retired line is ALWAYS listed (on its own tab, or under search): open lines first
     * (Overdrive lines at the top of ASSAULT / SHIELD / LEDGER), then lines still below their wave gate, shown locked
     * with their unlock condition and current level. The tab strip comes first and the slots are compact (one row per
     * unlocked slot; the next slot to buy is at the bottom), so the lines are on screen the moment the Bay opens.
     */
    fun build(out: RowSink, tab: ResearchTab, query: String, tabs: () -> Unit) {
        val app = EmberwatchApp.instance
        val save = app.save
        val bay = ResearchBay(save)
        val bypass = app.bypassGates
        val tier = save.bulkTier(BulkPanel.RESEARCH)
        val speed = ResearchBay.speedMultiplier(save); val disc = ResearchBay.discountMultiplier(save)
        tabs()
        out.note("Research speed x${"%.2f".format(speed)} · Ember cost x${"%.3f".format(disc)} · timers keep running while the app is closed. " +
            "Bulk (${tier.label}) buys ${if (tier == BulkTier.MAX) "as many levels as you can afford" else if (tier.count == 1) "1 level" else "${tier.count} levels"} per tap and joins a line that is already running (Ember up front, one summed timer). Hold a button to keep adding levels.")

        out.section("SLOTS (${bay.slotsUnlocked}/${ResearchBay.MAX_SLOTS} unlocked)")
        for (i in 0 until bay.slotsUnlocked) {
            val a = bay.inSlot(i)
            if (a == null) { out.row("Slot ${i + 1}: empty", "Pick a line below to start it here.", null, true) {}; continue }
            val rush = bay.rushPrice(i)
            out.row("Slot ${i + 1}: ${a.project.label} → Lv ${a.targetLevel}",
                "${(bay.progress(a) * 100).toInt()}% · ${NumberFormat.duration(bay.remainingMs(a))} left",
                "Rush $rush Gems", save.gems >= rush) { bay.rush(i) }
            out.progress(bay.progress(a))
            out.row("   Auto-research (slot ${i + 1})", "Queue the next level of the same line when one finishes, if affordable",
                if (bay.isAuto(i)) "AUTO ON" else "AUTO OFF", true) { bay.setAuto(i, !bay.isAuto(i)) }
        }

        fun spec(p: ResearchProject): RowSpec {
            val lvl = save.level(p)
            val title = "${p.label}  Lv $lvl/${p.maxLevel}"
            if (!bay.gateOpen(p, bypass))
                return RowSpec(title, "Unlocks at best wave ${p.gateWave} (your best: ${save.bestWave})\n${p.description}", null, false)
            val running = save.activeResearch.firstOrNull { it.project == p }
            val maxed = lvl >= p.maxLevel
            val can = bay.canAdd(p, tier, bypass)
            val cap = WorkshopLabs.upgradeOf(p)?.let { u -> " Workshop cap now ${WorkshopLabs.effectiveMax(u, save)}." } ?: ""
            val enh = Enhancement.multiplier(save.enhancement)
            val shown = p.formatEnhanced(lvl, enh)
            val q = bay.quote(p, tier)
            val next = if (q.levels > 1) "\nNext ×${q.levels}: ${c(q.cost)} Ember · ${NumberFormat.duration(q.durationMs)} total"
                       else "\nNext: ${c(q.cost)} Ember · ${NumberFormat.duration(q.durationMs)}"
            val desc = (when (p) {
                ResearchProject.GAME_SPEED -> com.toasteralley.emberwatch.core.GameSpeeds.rowDescription(save)
                ResearchProject.BOSS_FREQUENCY -> com.toasteralley.emberwatch.core.BossFrequency.rowDescription(save)
                ResearchProject.AUTO_RESTART -> AutoRestart.rowDescription(save)
                ResearchProject.GHOST_GARRISON -> BackgroundPlay.rowDescription(save)
                ResearchProject.CHRONO_LEAP, ResearchProject.RIFT_ODDS -> RiftLeap.rowDescription(p, lvl)
                else -> p.description + cap
            }) + (if (shown.isNotEmpty()) "\n$shown" else "") +
                (if (running != null) "\nRunning → Lv ${running.targetLevel}" else "") +
                if (maxed) "\nComplete" else if (q.any) next else ""
            // Out of Ember: the button still shows what the next level costs, dimmed but tappable ("Not enough Ember" toast).
            val broke = !maxed && can == ResearchBay.StartResult.Blocked("Need Ember")
            val action = when {
                maxed -> "DONE"
                broke -> bulkLabel(1, bay.cost(p, running?.targetLevel ?: lvl))
                can is ResearchBay.StartResult.Blocked -> can.reason
                q.any -> bulkLabel(q.levels, q.cost)
                else -> "Need Ember"
            }
            return RowSpec(title, desc, action, can == ResearchBay.StartResult.Ok || broke, dim = broke)
        }

        fun hold(p: ResearchProject) = Hold("Ember", {
            when (val r = bay.addLevels(p, tier, bypass)) {
                ResearchBay.StartResult.Ok -> if (save.activeResearch.firstOrNull { it.project == p }?.let { it.targetLevel >= p.maxLevel } == true) HoldStep.MAXED else HoldStep.CONTINUE
                is ResearchBay.StartResult.Blocked -> when (r.reason) {
                    "Need Ember" -> HoldStep.BROKE
                    "Maxed", "Retired" -> HoldStep.MAXED
                    else -> HoldStep.STOP          // all slots busy, locked, ...
                }
            }
        }, { spec(p) })

        fun row(p: ResearchProject) {
            val s = spec(p)
            if (!bay.gateOpen(p, bypass)) { out.row(s, null) {}; return }
            out.row(s, hold(p)) {
                val r = bay.addLevels(p, tier, bypass)
                if (r == ResearchBay.StartResult.Blocked("Need Ember")) notEnough("Ember")
            }
            val lvl = save.level(p)
            if (p == ResearchProject.AUTO_RESTART && AutoRestart.isUnlocked(save)) {
                out.row("Auto restart: ${if (save.autoRestart) "ON" else "OFF"}",
                    "When the tower falls, restart this stage after ${AutoRestart.delayText(AutoRestart.delayMs(save)!!)}. Cancel or Restart now from the results screen.",
                    if (save.autoRestart) "Turn off" else "Turn on", true) { save.autoRestart = !save.autoRestart }
            }
            if (p == ResearchProject.GHOST_GARRISON && BackgroundPlay.isUnlocked(save)) {
                out.row("Ghost Garrison: ${if (save.backgroundPlay) "ON" else "OFF"}",
                    "When you leave the app mid-run it keeps playing for up to ${BackgroundPlay.limitText(BackgroundPlay.limitMs(save)!!)}. Off: leaving the app pauses the run.",
                    if (save.backgroundPlay) "Turn off" else "Turn on", true) { save.backgroundPlay = !save.backgroundPlay }
            }
        }
        val lines = ResearchProject.entries.filter { !it.isRetired }
        fun ordered(l: List<ResearchProject>) = l.sortedWith(compareBy({ !bay.gateOpen(it, bypass) }, { !it.isOverdrive }, { it.gateWave }))
        if (query.isNotEmpty()) {
            out.section("RESULTS FOR \"$query\"")
            ordered(lines.filter { it.label.contains(query, ignoreCase = true) }).forEach { row(it) }
        } else {
            out.section(tab.label)
            ordered(lines.filter { it.tab == tab }).forEach { row(it) }
        }

        // The next slot to buy sits at the bottom, out of the way of the lines.
        if (bay.slotsUnlocked < ResearchBay.MAX_SLOTS) {
            val price = bay.nextSlotPrice() ?: 0
            out.section("MORE SLOTS")
            out.row("Slot ${bay.slotsUnlocked + 1} (locked)", "Unlock once with Gems", "$price Gems", save.gems >= price) { bay.unlockNextSlot() }
        }
    }
}
