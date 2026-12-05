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
    fun row(title: String, desc: String, action: String?, enabled: Boolean, dim: Boolean = false, onClick: () -> Unit)
    fun progress(fraction: Double) {}
}

/** Cost label for Research bulk buy: "+37 • 1.2e9" (levels it funds, then the total Ember). */
internal fun bulkLabel(levels: Int, cost: Double) = "+$levels • ${c(cost)}"

/**
 * Workshop / Ultimates / Enhancement buy button text: the row's CURRENT level counting up toward its max
 * ("Lv 12 / 50", or "MAX" when full). Never blank, never a currency amount; the cost is deducted on tap.
 */
internal fun levelLabel(level: Int, max: Int): String = if (level >= max) "MAX" else "Lv $level / $max"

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
            val lvl = save.level(u)
            val cap = WorkshopLabs.effectiveMax(u, save)
            val maxed = lvl >= cap
            val q = BulkBuy.workshopQuote(u, save, app.bypassGates, tier)
            val enh = s.enhancement
            out.row("${u.label}  Lv $lvl/$cap", "${u.description}\n${u.formatEnhanced(lvl, enh)} → ${if (maxed) "max" else u.formatEnhanced(lvl + maxOf(q.levels, 1), enh)}",
                levelLabel(lvl, cap), !maxed, dim = !q.any) {
                if (!q.any) notEnough("Ember") else BulkBuy.buyWorkshop(u, save, app.bypassGates, tier)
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
                val st = u.stat(i); val l = Ultimates.level(save, u, i); val maxed = l >= st.maxLevel
                val q = BulkBuy.ultimateQuote(save, u, i, tier)
                out.row("${st.label}  Lv $l/${st.maxLevel}", "${st.format(l)} → ${if (maxed) "max" else st.format(l + maxOf(q.levels, 1))}",
                    levelLabel(l, st.maxLevel), !maxed, dim = !q.any) {
                    if (!q.any) notEnough("Mithril") else BulkBuy.buyUltimate(save, u, i, tier)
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
        out.note("Enhancement Lv $lvl · ×${"%.2f".format(Enhancement.multiplier(lvl))}\n" +
            "A global multiplier over Workshop, LEDGER and defense stats, crit bonuses, ultimate damage and all Ember income. " +
            "Chances and percents still respect their caps. Milestone bonus (+5%, compounding) every ${Enhancement.MILESTONE_EVERY} levels. Current cap: ${Enhancement.ENHANCEMENT_CAP}.")
        val maxed = lvl >= Enhancement.ENHANCEMENT_CAP
        val q = BulkBuy.enhancementQuote(save, tier)
        val after = lvl + maxOf(q.levels, 1)
        val pool = EnemyPool.allowedTiers(lvl)
        out.note("Enemy pool: " + pool.joinToString { it.name.lowercase().replace('_', '-') } +
            when {
                lvl < EnemyPool.DANGEROUS_UNLOCK_LEVEL -> " · dangerous shapes join at level ${EnemyPool.DANGEROUS_UNLOCK_LEVEL}"
                lvl < EnemyPool.ALL_UNLOCK_LEVEL -> " · boss-level & endgame shapes join at level ${EnemyPool.ALL_UNLOCK_LEVEL}"
                else -> ""
            })
        out.row("Level $lvl / ${Enhancement.ENHANCEMENT_CAP}",
            "×${"%.2f".format(Enhancement.multiplier(lvl))} → ${if (maxed) "cap reached" else "×${"%.2f".format(Enhancement.multiplier(after))}"}" +
                (if (!maxed && ((lvl + 1)..after).any { it % Enhancement.MILESTONE_EVERY == 0 }) "  ★ milestone" else ""),
            levelLabel(lvl, Enhancement.ENHANCEMENT_CAP), !maxed, dim = !q.any) {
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
                addView(ctx.emberButton(t.label, t != tab || query.isNotEmpty()) { onTab(t) }.apply { textSize = 12f; tag = "researchTab:${t.label}"; minWidth = 0; minimumWidth = 0; setPadding(ctx.dp(4), ctx.dp(8), ctx.dp(4), ctx.dp(8)) }, lp())
            addView(ctx.emberButton(if (query.isEmpty()) "SEARCH" else "CLEAR") {
                if (query.isNotEmpty()) { onSearch(""); return@emberButton }
                val input = EditText(ctx).apply { hint = "e.g. damage" }
                AlertDialog.Builder(ctx).setTitle("Search research").setView(input)
                    .setPositiveButton("Search") { _, _ -> onSearch(input.text.toString().trim()) }
                    .setNegativeButton("Cancel", null).show()
            }.apply { textSize = 12f; tag = "researchSearch"; minWidth = 0; minimumWidth = 0; setPadding(ctx.dp(4), ctx.dp(8), ctx.dp(4), ctx.dp(8)) }, lp())
        }.apply { setPadding(0, ctx.dp(12), 0, 0) }

    fun build(out: RowSink, tab: ResearchTab, query: String, tabs: () -> Unit) {
        val app = EmberwatchApp.instance
        val save = app.save
        val bay = ResearchBay(save)
        val bypass = app.bypassGates
        val tier = save.bulkTier(BulkPanel.RESEARCH)
        val speed = ResearchBay.speedMultiplier(save); val disc = ResearchBay.discountMultiplier(save)
        out.note("Research speed x${"%.2f".format(speed)} · Ember cost x${"%.3f".format(disc)} · timers keep running while the app is closed.\n" +
            "Bulk (${tier.label}): funds up to ${if (tier == BulkTier.MAX) "as many levels as you can afford" else if (tier.count == 1) "1 level" else "${tier.count} levels"} of one line at once, as one timer in one slot " +
            "(total cost up front, total time = the sum of each level's time).")
        out.section("SLOTS")
        for (i in 0 until ResearchBay.MAX_SLOTS) {
            if (i >= bay.slotsUnlocked) {
                if (i == bay.slotsUnlocked) {
                    val price = bay.nextSlotPrice() ?: 0
                    out.row("Slot ${i + 1} (locked)", "Unlock once with Gems", "$price Gems", save.gems >= price) { bay.unlockNextSlot() }
                } else out.row("Slot ${i + 1} (locked)", "Unlock slot ${i} first · ${ResearchBay.SLOT_PRICES[i]} Gems", null, true) {}
                continue
            }
            val a = bay.inSlot(i)
            if (a == null) out.row("Slot ${i + 1}: empty", "Pick a line below to start it here.", null, true) {}
            else {
                val rush = bay.rushPrice(i)
                out.row("Slot ${i + 1}: ${a.project.label} → Lv ${a.targetLevel}",
                    "${(bay.progress(a) * 100).toInt()}% · ${NumberFormat.duration(bay.remainingMs(a))} left",
                    "Rush $rush Gems", save.gems >= rush) { bay.rush(i) }
                out.progress(bay.progress(a))
            }
            out.row("   Auto-research (slot ${i + 1})", "Queue the next level of the same line when one finishes, if affordable",
                if (bay.isAuto(i)) "AUTO ON" else "AUTO OFF", true) { bay.setAuto(i, !bay.isAuto(i)) }
        }
        tabs()

        fun row(p: ResearchProject) {
            val lvl = save.level(p)
            if (!bay.gateOpen(p, bypass)) { out.row(p.label, "Locked: reach wave ${p.gateWave}", null, true) {}; return }
            val maxed = lvl >= p.maxLevel
            val check = bay.check(p, bypass)
            val cap = WorkshopLabs.upgradeOf(p)?.let { u -> " Workshop cap now ${WorkshopLabs.effectiveMax(u, save)}." } ?: ""
            val enh = Enhancement.multiplier(save.enhancement)
            val shown = p.formatEnhanced(lvl, enh)
            val q = bay.quote(p, tier)
            val next = if (q.levels > 1) "\nNext ×${q.levels}: ${c(q.cost)} Ember · ${NumberFormat.duration(q.durationMs)} total"
                       else "\nNext: ${c(bay.cost(p, lvl))} Ember · ${NumberFormat.duration(bay.duration(p, lvl))}"
            val desc = (when (p) {
                ResearchProject.GAME_SPEED -> com.toasteralley.emberwatch.core.GameSpeeds.rowDescription(save)
                ResearchProject.BOSS_FREQUENCY -> com.toasteralley.emberwatch.core.BossFrequency.rowDescription(save)
                ResearchProject.AUTO_RESTART -> AutoRestart.rowDescription(save)
                ResearchProject.GHOST_GARRISON -> BackgroundPlay.rowDescription(save)
                ResearchProject.CHRONO_LEAP, ResearchProject.RIFT_ODDS -> RiftLeap.rowDescription(p, lvl)
                else -> p.description + cap
            }) + (if (shown.isNotEmpty()) "\n$shown" else "") + if (maxed) "\nComplete" else next
            out.row("${p.label}  Lv $lvl/${p.maxLevel}", desc,
                when { maxed -> "DONE"; check is ResearchBay.StartResult.Blocked -> check.reason; q.any -> bulkLabel(q.levels, q.cost); else -> "Need Ember" },
                check == ResearchBay.StartResult.Ok) { bay.startBulk(p, tier, bypass) }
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
        if (query.isNotEmpty()) {
            out.section("RESULTS FOR \"$query\"")
            lines.filter { it.label.contains(query, ignoreCase = true) }.forEach { row(it) }
        } else {
            out.section(tab.label)
            lines.filter { it.tab == tab }.forEach { row(it) }
        }
    }
}
