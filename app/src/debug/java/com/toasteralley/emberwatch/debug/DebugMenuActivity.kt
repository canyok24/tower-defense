package com.toasteralley.emberwatch.debug

import com.toasteralley.emberwatch.ui.styleTileDialog

import android.content.Intent
import com.toasteralley.emberwatch.core.DiamondPerk
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.GameSpeeds
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.Products
import com.toasteralley.emberwatch.core.EnemyPool
import com.toasteralley.emberwatch.core.Enhancement
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.core.UltimateNames
import com.toasteralley.emberwatch.core.Ultimates
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.core.ProgressionReset
import com.toasteralley.emberwatch.core.RunRegistry
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.service.BackgroundPlayService
import com.toasteralley.emberwatch.ui.ListScreenActivity
import com.toasteralley.emberwatch.ui.row
import com.toasteralley.emberwatch.ui.EnhancementActivity
import com.toasteralley.emberwatch.ui.MasteryActivity
import com.toasteralley.emberwatch.ui.PerksActivity
import com.toasteralley.emberwatch.ui.ResearchActivity
import com.toasteralley.emberwatch.ui.SettingsActivity
import com.toasteralley.emberwatch.ui.StoreActivity
import com.toasteralley.emberwatch.ui.UltimatesActivity
import com.toasteralley.emberwatch.ui.WorkshopActivity

/** DEBUG SOURCE SET ONLY - management override menu. */
class DebugMenuActivity : ListScreenActivity() {
    override val screenTitle = "Management Override"

    override fun buildRows() {
        section("DANGER")
        list.addView(
            row(
                "Reset All",
                "Full wipe back to a brand-new account: every upgrade, research, currency, stage, milestone, perk, Mastery, stat, setting, debug flag and stored pack.",
                "Reset All",
                enabled = true,
                danger = true,
            ) { showResetAllDialog() },
        )

        note("Debug builds only. Release builds do not contain this screen.")

        section("STRIKE RATE CURVE")
        val frCurve = com.toasteralley.emberwatch.core.FireRateCurves.selected
        addRow("Strike Rate curve: ${frCurve.label}", "Switches the Workshop Strike Rate curve (Steady or Blaze) until the app restarts. Not saved.", "Switch") {
            com.toasteralley.emberwatch.core.FireRateCurves.selected =
                if (frCurve == com.toasteralley.emberwatch.core.FireRateCurve.STEADY) com.toasteralley.emberwatch.core.FireRateCurve.BLAZE
                else com.toasteralley.emberwatch.core.FireRateCurve.STEADY
        }

        section("OPEN SCREENS")
        note("Also reachable from the in-run pause menu. These open the same screens from here.")
        addRow("Open Workshop", "Permanent Ember upgrades", "Open") { startActivity(Intent(this, WorkshopActivity::class.java)) }
        addRow("Open Research Bay", "Timed research projects", "Open") { startActivity(Intent(this, ResearchActivity::class.java)) }
        addRow("Open Research", "Mastery tab (endgame)", "Open") { startActivity(Intent(this, MasteryActivity::class.java)) }
        addRow("Open Ultimates", "Ultimate Weapons and Mithril", "Open") { startActivity(Intent(this, UltimatesActivity::class.java)) }
        addRow("Open Gem Perks", "Gem purchases", "Open") { startActivity(Intent(this, PerksActivity::class.java)) }
        addRow("Open Emberforge", "Global multiplier", "Open") { startActivity(Intent(this, EnhancementActivity::class.java)) }
        addRow("Open Store", "Ember packs and Mithril", "Open") { startActivity(Intent(this, StoreActivity::class.java)) }
        addRow("Open Stats", "Full-screen stats: lifetime and history", "Open") { startActivity(Intent(this, com.toasteralley.emberwatch.ui.StatsActivity::class.java)) }
        addRow("Open Settings", "Restore purchases / reset", "Open") { startActivity(Intent(this, SettingsActivity::class.java)) }

        section("GATES & UNLOCKS")
        addRow("Bypass progression gates", "Opens every menu, research gate and stage", if (save.debugBypassGates) "ON" else "OFF") {
            save.debugBypassGates = !save.debugBypassGates
        }
        addRow("Emberforge level", "${save.enhancement} (cap ${Enhancement.ENHANCEMENT_CAP}; may exceed cap to test enemy pools: " +
            "${EnemyPool.DANGEROUS_UNLOCK_LEVEL}+ dangerous, ${EnemyPool.ALL_UNLOCK_LEVEL}+ all)", "Set") {
            DebugTools.askNumber(this, "Emberforge level (0-100000)") { save.enhancement = it.toInt().coerceIn(0, 100_000); app.persist(); build() }
        }
        addRow("Stage ${save.selectedStage} best cleared wave", "${Stages.best(save, save.selectedStage)} (pays milestones up to it)", "Set") {
            DebugTools.askNumber(this, "Waves cleared on stage ${save.selectedStage}") {
                val n = it.toInt().coerceAtLeast(0)
                Stages.recordWave(save, save.selectedStage, n)
                val m = com.toasteralley.emberwatch.core.StageMithril.grantReached(save, save.selectedStage)
                if (m > 0) toast("Mithril +$m")
            }
        }
        unlockRow("Unlock all stages", "Grants permanent access to all ${StageDefinitions.STAGE_COUNT} stages (no rewards). Lock drops the debug grant; stages you have actually cleared stay open.",
            "all stages", unlocked = save.legacyUnlockedStage >= StageDefinitions.STAGE_COUNT,
            unlock = { save.legacyUnlockedStage = StageDefinitions.STAGE_COUNT },
            lock = {
                save.legacyUnlockedStage = 1
                save.selectedStage = Stages.highestUnlocked(save).coerceAtLeast(1)
            })
        section("RESEARCH TAB (MASTERY)")
        unlockRow("Unlock Research tab", "Opens the Research tab without maxing the Workshop (${com.toasteralley.emberwatch.core.MasteryLab.lockedText(save)})",
            "Research tab", unlocked = save.debugResearchTabUnlocked,
            unlock = { save.debugResearchTabUnlocked = true },
            lock = { save.debugResearchTabUnlocked = false })
        addRow("Complete Mastery research now", "${save.activeMastery.size} running", "Finish") { com.toasteralley.emberwatch.core.MasteryLab(save).completeAllNow() }
        addRow("Set any Mastery level", "Pick a Mastery and set its level", "Pick") {
            val ms = com.toasteralley.emberwatch.core.Mastery.entries
            androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Mastery")
                .setItems(ms.map { "${it.category.label} · ${it.label} (Lv ${save.level(it)}/${it.maxLevel})" }.toTypedArray()) { _, i ->
                    val m = ms[i]
                    DebugTools.askNumber(this, "${m.label} level (0-${m.maxLevel})") {
                        save.masteries[m.saveKey] = it.toInt().coerceIn(0, m.maxLevel); app.persist(); build()
                    }
                }.show().styleTileDialog()
        }
        addRow("Max all Mastery", "Every Research tab item to max level", "Max") {
            save.activeMastery.clear(); com.toasteralley.emberwatch.core.Mastery.entries.forEach { save.masteries[it.saveKey] = it.maxLevel }
        }
        addRow("Reset Mastery", "All Research tab levels to 0", "Reset") { save.activeMastery.clear(); save.masteries.clear() }
        section("RESEARCH BAY")
        addRow("Max all research", "Every Research Bay project to max level, including Game Speed (15 levels, up to 15x)", "Max") {
            save.activeResearch.clear()
            ResearchProject.entries.forEach { save.research[it.saveKey] = it.maxLevel }
            GameSpeeds.unlockAll(save)
            toast("All research maxed, including all game speeds")
        }
        unlockRow("Unlock Instant Ember only", "Level 1 of the flagship research. Lock cancels a running timer and returns the line to L0.",
            "Instant Ember", unlocked = save.level(ResearchProject.LIGHT_SPEED_SHOTS) >= 1,
            unlock = {
                save.activeResearch.removeAll { it.project == ResearchProject.LIGHT_SPEED_SHOTS }
                save.research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
            },
            lock = {
                save.activeResearch.removeAll { it.project == ResearchProject.LIGHT_SPEED_SHOTS }
                save.research.remove(ResearchProject.LIGHT_SPEED_SHOTS.saveKey)
            })
        val speedsDone = GameSpeeds.unlockedCount(save)
        unlockRow("Unlock all game speeds",
            if (GameSpeeds.allUnlocked(save)) "Game Speed level 15 (up to 15x). 1x is always free. Lock returns to 1x only."
            else "Game Speed level $speedsDone/15 (up to ${GameSpeeds.label(GameSpeeds.speedAtLevel(speedsDone))}).",
            "all game speeds", unlocked = GameSpeeds.allUnlocked(save),
            unlock = { GameSpeeds.unlockAll(save); toast("All game speeds unlocked") },
            lock = { GameSpeeds.lockAll(save) })
        section(UltimateNames.TAB.uppercase() + " (STONES)")
        addRow("Mithril", "${save.mithril}", "Set") { setMithril() }
        addRow("Mithril", "${save.mithril}", "Set") { setMithril() }
        for (u in Ultimate.active) {
            val on = Ultimates.isUnlocked(save, u)
            unlockRow(u.label, "Toggle without spending Mithril" + if (on) " (slot #${save.uwUnlockOrder.indexOf(u.name) + 1})" else "",
                u.label, unlocked = on,
                unlock = { if (u.name !in save.uwUnlockOrder) save.uwUnlockOrder += u.name },
                lock = { save.uwUnlockOrder.remove(u.name); save.uwPlus.remove(u.name) })
        }
        unlockRow("Unlock all Ultimates", "All nine, free. Lock also clears Plus (stats are kept).",
            "all Ultimates", unlocked = Ultimate.active.all { Ultimates.isUnlocked(save, it) },
            unlock = { Ultimate.active.forEach { if (it.name !in save.uwUnlockOrder) save.uwUnlockOrder += it.name } },
            lock = { save.uwUnlockOrder.clear(); save.uwPlus.clear() })
        addRow("Set an Ultimate stat level", "Pick a UW stat and set its level", "Pick") {
            val opts = Ultimate.active.flatMap { u -> (0 until 3).map { u to it } }
            androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Ultimate stat")
                .setItems(opts.map { (u, i) -> "${u.label} · ${u.stat(i).label} (Lv ${Ultimates.level(save, u, i)}/${u.stat(i).maxLevel})" }.toTypedArray()) { _, k ->
                    val (u, i) = opts[k]
                    DebugTools.askNumber(this, "${u.label} ${u.stat(i).label} (0-${u.stat(i).maxLevel})") {
                        save.uwStats["${u.name}.$i"] = it.toInt().coerceIn(0, u.stat(i).maxLevel); app.persist(); build()
                    }
                }.show().styleTileDialog()
        }
        addRow("Max all Ultimate stats", "Every stat of every UW to its cap", "Max") {
            Ultimate.active.forEach { u -> for (i in 0 until 3) save.uwStats["${u.name}.$i"] = u.stat(i).maxLevel }
        }
        unlockRow("Unlock all Ultimate Weapon Plus", "All nine Plus abilities, free (also unlocks all nine UWs). Lock clears Plus only; the weapons stay unlocked.",
            "all Plus", unlocked = Ultimate.active.all { Ultimates.hasPlus(save, it) },
            unlock = { Ultimate.active.forEach { if (it.name !in save.uwUnlockOrder) save.uwUnlockOrder += it.name; save.uwPlus += it.name } },
            lock = { save.uwPlus.clear() })
        addRow("Reset Ultimates", "Locks all UWs, clears stats and Plus (Mithril unchanged)", "Reset") {
            save.uwUnlockOrder.clear(); save.uwStats.clear(); save.uwPlus.clear()
        }
        note("Trigger any Ultimate now: in a run, open the in-run override (hold pause 2 s, tap WAVE 5x) → Trigger an Ultimate now.")
        addRow("Set any workshop level", "Pick an ASSAULT / SHIELD / VAULT upgrade and set its permanent level", "Pick") {
            val ups = Upgrade.entries
            androidx.appcompat.app.AlertDialog.Builder(this).setTitle("Workshop upgrade")
                .setItems(ups.map { "${it.tab.label} · ${it.label} (Lv ${save.level(it)}/${it.maxLevel})" }.toTypedArray()) { _, i ->
                    val u = ups[i]
                    DebugTools.askNumber(this, "${u.label} level (0-${u.maxLevel})") {
                        save.workshop[u.saveKey] = it.toInt().coerceIn(0, u.maxLevel); app.persist(); build()
                    }
                }.show().styleTileDialog()
        }
        for (t in WorkshopTab.entries) addRow("Max ${t.label} tab", "All ${Upgrade.ofTab(t).size} upgrades to max level", "Max") {
            Upgrade.ofTab(t).forEach { save.workshop[it.saveKey] = com.toasteralley.emberwatch.core.WorkshopLabs.effectiveMax(it, save) }
        }
        addRow("Max all workshop tabs", "Every upgrade in all three tabs, including Research Bay levels", "Max") { Upgrade.entries.forEach { save.workshop[it.saveKey] = com.toasteralley.emberwatch.core.WorkshopLabs.effectiveMax(it, save) } }
        addRow("Reset workshop", "All permanent workshop levels to 0", "Reset") { save.workshop.clear() }
        addRow("Max all gem perks", "", "Max") { DiamondPerk.entries.forEach { save.perks[it.name] = it.maxLevel } }
        addRow("Finish all research slots", "${save.activeResearch.size} running", "Finish") { ResearchBay(save).completeAllNow() }
        unlockRow("Unlock all research slots", "${ResearchBay(save).slotsUnlocked}/5 unlocked. Lock returns to the free first slot and cancels research in the paid slots.",
            "all research slots", unlocked = ResearchBay(save).slotsUnlocked >= ResearchBay.MAX_SLOTS,
            unlock = { ResearchBay(save).unlockAllSlots() },
            lock = { ResearchBay(save).lockExtraSlots() })
        addRow("Get 10,000 Gems", "+10,000 Gems (rush / slots testing). Balance: ${"%,d".format(save.gems)}", "Get") { DebugGrants.getGems(save); toast("Gems +10,000") }
        addRow("Get 10,000 Mithril", "+10,000 Mithril (Ultimates testing). Balance: ${"%,d".format(save.mithril)}", "Get") { DebugGrants.getMithril(save); toast("Mithril +10,000") }
        addRow("Get 10,000 Ember", "+10,000 Ember (Workshop testing). Balance: ${NumberFormat.compact(save.ember)}", "Get") { DebugGrants.getEmber(save); toast("Ember +10,000") }
        addRow("Grant Ember", "Add a typed amount of Ember (supports 1e15). Balance: ${NumberFormat.compact(save.ember)}", "Add") {
            askAmount("Grant Ember") { amt -> if (DebugGrants.grantEmber(save, amt)) { app.persist(); build(); toast("Ember +${NumberFormat.compact(amt!!)}") } else toast("Enter a positive amount") }
        }
        addRow("Grant Cash", "Add a typed amount of Cash to the active run (supports 1e15)", "Add") {
            val engine = RunRegistry.activeEngine
            if (engine == null) toast("No active run: start a Battle or leave one running in the background first")
            else askAmount("Grant Cash") { amt -> if (DebugGrants.grantCash(engine, amt)) toast("Cash +${NumberFormat.compact(amt!!)}") else toast("Enter a positive amount") }
        }
        // Offline test purchase flow: same idempotent credit path as a real Play purchase (unique token per tap).
        for (p in com.toasteralley.emberwatch.core.GemPacks.ALL)
            addRow("Test purchase: ${p.title}", "Simulates the $${p.usd} pack: +${"%,d".format(p.gems)} Gems (no Play needed)", "$${p.usd}") {
                com.toasteralley.emberwatch.core.GemPacks.grant(save, "debug-" + java.util.UUID.randomUUID(), listOf(p.id))
            }

        section("BALANCES")
        addRow("+1M All", "+1,000,000 Ember, +1,000,000 Mithril and +1,000,000 Gems. Ember: ${NumberFormat.compact(save.ember)}, Mithril: ${"%,d".format(save.mithril)}, Gems: ${"%,d".format(save.gems)}", "+1M") { DebugGrants.grantAllMillion(save); toast("+1M Ember, Mithril and Gems") }
        addRow("Get 10,000 Ember", "Balance: ${NumberFormat.compact(save.ember)}", "Get") { DebugGrants.getEmber(save); toast("Ember +10,000") }
        addRow("Ember", "%.0f".format(save.ember), "Set") {
            DebugTools.askNumber(this, "Ember") {
                save.ember = it.coerceAtLeast(0.0)
                toast("Ember set to ${"%.0f".format(save.ember)}")
            }
        }
        addRow("Get 10,000 Gems", "Balance: ${"%,d".format(save.gems)}", "Get") { DebugGrants.getGems(save); toast("Gems +10,000") }
        addRow("Gems", "${save.gems}", "Set") {
            DebugTools.askNumber(this, "Gems") {
                save.gems = it.toLong().coerceAtLeast(0)
                toast("Gems set to ${save.gems}")
            }
        }
        addRow("Get 10,000 Mithril", "Balance: ${"%,d".format(save.mithril)}", "Get") { DebugGrants.getMithril(save); toast("Mithril +10,000") }
        addRow("Mithril", "${save.mithril}", "Set") { setMithril() }
        addRow("Best wave", "${save.bestWave}", "Set") { DebugTools.askNumber(this, "Best wave") { save.bestWave = it.toInt().coerceAtLeast(0); app.persist(); build() } }

        section("RUNS")
        addRow("Start next run at wave", "${save.debugStartWave}", "Set") {
            DebugTools.askNumber(this, "Start wave") { save.debugStartWave = it.toInt().coerceAtLeast(1); app.persist(); build() }
        }
        addRow("God mode", "Tower takes no damage", if (save.debugGodMode) "ON" else "OFF") { save.debugGodMode = !save.debugGodMode }
        note("In a run: hold the pause button 2 s, then tap the WAVE label 5x within 3 s for skip waves / spawn boss.")

        section("STORE (local grants, not real purchases)")
        for (p in Products.ALL) {
            val has = p.id in app.owned
            addRow(p.title, if (app.billing.isPurchased(p.id)) "Purchased on Play" else "Debug grant", if (has) "Revoke" else "Grant") {
                app.billing.debugGrant(p.id, !has)
            }
        }
    }

    /**
     * A two-state Unlock / Lock row. The button shows a locked padlock + "Unlock <thing>" or an open padlock +
     * "Lock <thing>" (coral) from the current save, and updates immediately on press (rebuild + persist).
     */
    private fun unlockRow(title: String, desc: String, thing: String, unlocked: Boolean, unlock: () -> Unit, lock: () -> Unit) {
        addRow(title, desc, if (unlocked) "🔓 Lock $thing" else "🔒 Unlock $thing", enabled = true, danger = unlocked) {
            if (unlocked) lock() else unlock()
        }
    }

    /** Whole-row tappable (via addRow); any non-negative value, with a toast. */
    private fun setMithril() {
        DebugTools.askNumber(this, "Mithril") {
            save.mithril = it.toLong().coerceAtLeast(0)
            toast("Mithril set to ${save.mithril}")
        }
    }

    private fun showResetAllDialog() {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Reset everything?")
            .setMessage("This wipes everything back to a brand-new account: Ember, Gems, Mithril, every workshop row, Ultimates, Emberforge, Research Bay and Mastery, research slots, Gem Perks, stages, milestones, best waves, stats history, settings and debug flags, and stored pack entitlements (a Google Play restore can bring back packs actually bought). Any run playing in the background is stopped.")
            .setPositiveButton("Reset All") { _, _ -> confirmResetAll() }
            .setNegativeButton("Cancel", null)
            .show().styleTileDialog()
    }

    private fun confirmResetAll() {
        // Stop (do not settle) a background run: settling would bank Ember / stats into the save being wiped.
        if (RunRegistry.isParked) {
            RunRegistry.reclaim()
            BackgroundPlayService.stop(this)
        }
        ProgressionReset.resetAll(save)
        app.billing.debugClearAllEntitlements()
        ProgressionReset.refreshLiveRuns(app.emberMultiplier())
        app.persist()
        build()
        toast("Everything reset to a brand-new account")
    }

    /** Text input so scientific notation such as 1e15 can be typed; passes the parsed amount (null when invalid). */
    private fun askAmount(title: String, onAmount: (Double?) -> Unit) {
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            hint = "e.g. 5000 or 1e15"
        }
        androidx.appcompat.app.AlertDialog.Builder(this).setTitle(title).setView(input)
            .setPositiveButton("Add") { _, _ -> onAmount(DebugGrants.parseAmount(input.text.toString())) }
            .setNegativeButton("Cancel", null).show()
    }

}
