package com.toasteralley.emberwatch.ui

import android.app.Activity
import android.content.Context
import android.text.TextUtils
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
import com.toasteralley.emberwatch.core.HoldStep
import com.toasteralley.emberwatch.core.Enhancement
import com.toasteralley.emberwatch.core.Gates
import com.toasteralley.emberwatch.core.StageUnlocks
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.RiftLeap
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.ResearchTab
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.Ancients
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.Workshop
import com.toasteralley.emberwatch.core.WorkshopLabs
import com.toasteralley.emberwatch.core.WorkshopTab

private fun c(v: Double) = NumberFormat.compact(v)

/** Diamond amounts: 1,234 with separators up to 999,999, compact beyond that. */
internal fun diamondsText(g: Long): String = if (g < 1_000_000) "%,d".format(g) else NumberFormat.compact(g.toDouble())

/** Where progression rows are written: a full-screen list, or a pop-up panel. The host persists and rebuilds after [row] clicks. */
interface RowSink {
    fun note(text: String)
    fun section(text: String)
    /** [onClick] performs the buy; the host persists and rebuilds afterwards. */
    /** [enabled] = tappable; [dim] = tappable but faded (cannot afford yet). */
    fun row(title: String, desc: String, action: String?, enabled: Boolean, dim: Boolean = false, hold: Hold? = null, onClick: () -> Unit)
    fun row(spec: RowSpec, hold: Hold? = null, onClick: () -> Unit) = row(spec.title, spec.desc, spec.action, spec.enabled, spec.dim, hold, onClick)
    fun progress(fraction: Double) {}
    /** Group heading used by the Research Bay list. Default is a plain section. */
    fun groupHeader(title: String, tag: String, expanded: Boolean, onClick: () -> Unit) = section(title)
    /** Host a pre-built view (used for the Research Bay tile grid). */
    fun custom(view: View) {}
}

/** "Finish Now" button for a running research tile: [onClick] opens the [FinishNowDialog] (the price is shown there, not in the tile). */
class FinishNow(val onClick: () -> Unit)

/** Cost label for Research bulk buy: "+37 • 1.2e9" (levels it funds, then the total Ember). */
internal fun bulkLabel(levels: Int, cost: Double) = "+$levels • ${c(cost)}"

/**
 * Workshop / Ancients / Enhancement buy button text: the row's CURRENT level counting up toward its max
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
                typeface = Fonts.ui(bold = on)
                setTextColor(Palette.TEXT)
                // lit chip, or the stronger "active" fill with a thicker border for the selected tier
                background = roundedBg(if (on) Palette.ACTIVE_FILL else Palette.LIT_FILL, Palette.EMBER, dp(8).toFloat(), if (on) dp(3) else dp(2))
                minHeight = dp(48); minimumHeight = dp(48)
                isClickable = true; isFocusable = true
                setOnClickListener { onSelect(t) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(3) })
        }
    }

/**
 * Permanent Workshop upgrades for one tab: the two-column tile grid ([WorkshopGridUi]); since 1.3.59 a tap on a tile
 * buys at the panel's buy amount directly, with no details pop-up. Shared by [WorkshopActivity] and
 * the Home-screen / in-run pop-up panel. [afterBuy] persists and rebuilds the host; [onHoldStep] refreshes its header.
 */
object WorkshopRows {
    fun panelOf(t: WorkshopTab) = when (t) { WorkshopTab.ASSAULT -> BulkPanel.ASSAULT; WorkshopTab.SHIELD -> BulkPanel.SHIELD; WorkshopTab.LEDGER -> BulkPanel.LEDGER }

    fun build(t: WorkshopTab, out: RowSink, activity: Activity, onHoldStep: () -> Unit, afterBuy: () -> Unit) {
        out.custom(WorkshopGridUi.grid(activity, t, onHoldStep, afterBuy))
    }
}

/**
 * ANCIENTS: nine Mithril Ancients, three stats each (four for Magma Pool and Ashfall; bulk-buyable), then
 * Ancient Plus. A locked Ancient shows its name only inside its unlock tile (no heading above it, no "(locked)").
 * An unlocked Ancient keeps its heading above its stat tiles. Locked or unlocked, every Ancient shows its detailed
 * description: what it does, its overlaps, and how it reaches the other game systems (Dec 26, 2026).
 */
object AncientsRows {
    fun build(out: RowSink) {
        val app = EmberwatchApp.instance
        val save = app.save
        val tier = save.bulkTier(BulkPanel.ANCIENTS)
        val next = Ancients.nextUnlockCost(save)
        for (u in Ancient.active) {
            if (!Ancients.isUnlocked(save, u)) {
                val cost = next ?: 0
                val can = next != null && save.mithril >= cost
                // Locked unlock tile: the button shows the Mithril unlock price (by slot order) instead of "Lv 0 / 1".
                out.row(u.label, u.description, if (next != null) "${"%,d".format(cost)} Mithril" else levelLabel(0, 1), true, dim = !can) {
                    if (!can) notEnough("Mithril") else Ancients.unlock(save, u)
                }
                continue
            }
            out.section(u.label.uppercase())
            out.note(u.description)
            for (i in u.stats.indices) {
                val st = u.stat(i)
                val lightsRow = u == Ancient.LIGHTHOUSE && i == 2
                fun spec(): RowSpec {
                    val l = Ancients.level(save, u, i)
                    if (lightsRow) {
                        val n = Ancient.lightCount(l)
                        return RowSpec("Lights  $n/${Ancient.MAX_LIGHTS}", "", levelLabel(n, Ancient.MAX_LIGHTS), l < st.maxLevel,
                            dim = !BulkBuy.ancientQuote(save, u, i, tier).any)
                    }
                    return RowSpec("${st.label}  Lv $l/${st.maxLevel}", st.format(l), levelLabel(l, st.maxLevel), l < st.maxLevel,
                        dim = !BulkBuy.ancientQuote(save, u, i, tier).any)
                }
                val hold = shopHold("Mithril", ::spec, { Ancients.level(save, u, i) >= st.maxLevel },
                    { BulkBuy.ancientQuote(save, u, i, tier).any }) { BulkBuy.buyAncient(save, u, i, tier) }
                out.row(spec(), hold) {
                    if (!BulkBuy.ancientQuote(save, u, i, tier).any) notEnough("Mithril") else BulkBuy.buyAncient(save, u, i, tier)
                }
            }
        }
        out.section("ANCIENT PLUS")
        if (!Ancients.plusAvailable(save)) { out.note("Unlock all nine Ancients to unlock Plus abilities."); return }
        val pc = Ancients.nextPlusCost(save)
        for (u in Ancient.active) {
            val has = Ancients.hasPlus(save, u)
            val can = !has && pc != null && save.mithril >= pc
            // Not-yet-owned Plus: the button shows the Mithril Plus price instead of "Lv 0 / 1"; owned Plus stays MAX.
            val plusAction = if (has) levelLabel(1, 1) else if (pc != null) "${"%,d".format(pc)} Mithril" else levelLabel(0, 1)
            out.row(u.plusLabel, u.plusDescription + if (has) " (On)" else " (Off)", plusAction, !has, dim = !can) {
                if (!can) notEnough("Mithril") else Ancients.buyPlus(save, u)
            }
        }
    }
}

/** ENHANCEMENTS: the global multiplier. Shared by [EnhancementActivity] and the bottom-bar pop-up. */
object EnhancementRows {
    /** Dec 20, 2026: shown on The Forge screen and its pop-up. */
    const val OUTPUT_ONLY_NOTE =
        "The Forge multiplies output only: damage, health, regen, plating, Firestrike, cash and Ember income. " +
            "Percentage and chance stats are not multiplied."

    fun build(out: RowSink) {
        val app = EmberwatchApp.instance
        val save = app.save
        out.note(OUTPUT_ONLY_NOTE)
        val tier = save.bulkTier(BulkPanel.ENHANCEMENTS)
        val q = BulkBuy.enhancementQuote(save, tier)
        fun spec(): RowSpec {
            val l = save.enhancement
            // Tag stays "Level n / cap" so existing tests can find the row; the shown name is The Forge (no duplicated level).
            return RowSpec("Level $l / ${Enhancement.ENHANCEMENT_CAP}", "×${"%.2f".format(Enhancement.multiplier(save))}",
                levelLabel(l, Enhancement.ENHANCEMENT_CAP), l < Enhancement.ENHANCEMENT_CAP, dim = !BulkBuy.enhancementQuote(save, tier).any)
        }
        val hold = shopHold("Ember", ::spec, { save.enhancement >= Enhancement.ENHANCEMENT_CAP },
            { BulkBuy.enhancementQuote(save, tier).any }) { BulkBuy.buyEnhancement(save, tier) }
        out.row(spec(), hold) {
            if (!q.any) notEnough("Ember") else BulkBuy.buyEnhancement(save, tier)
        }
    }
}

/** Research Bay: slots plus a vertically scrollable grid of icon tiles, grouped by Core / Assault / Shield / Ledger. Shared by [ResearchActivity] and the pop-up. */
object ResearchRows {

    /** Search / Clear control kept at the top of the Bay (no tab strip). */
    fun searchBar(ctx: Context, query: String, onSearch: (String) -> Unit): View =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            tag = "researchSearchBar"
            if (query.isNotEmpty()) {
                addView(ctx.label("“$query”", 13f, Palette.LINE).apply {
                    tag = "researchSearchLabel"
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            addView(ctx.emberButton(if (query.isEmpty()) "Search" else "Clear") {
                if (query.isNotEmpty()) { onSearch(""); return@emberButton }
                val input = EditText(ctx).apply { hint = "e.g. damage"; tag = "researchSearchInput" }
                AlertDialog.Builder(ctx).setTitle("Search research").setView(input)
                    .setPositiveButton("Search") { _, _ -> onSearch(input.text.toString().trim()) }
                    .setNegativeButton("Cancel", null).show().styleTileDialog()
            }.apply {
                textSize = 13f
                tag = "researchSearch"
                minWidth = 0; minimumWidth = 0
                setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
            })
        }

    fun groupHeaderView(ctx: Context, title: String, tag: String): TextView =
        ctx.label(title.uppercase(), 13f, Palette.EMBER, bold = true).apply {
            this.tag = tag
            contentDescription = title
            letterSpacing = 0.08f
            setPadding(0, ctx.dp(14), 0, ctx.dp(6))
            gravity = Gravity.CENTER_VERTICAL
        }

    private fun monogram(name: String): String {
        val parts = name.split(' ', '-', '/').filter { it.isNotEmpty() }
        return parts.take(2).map { it.first().uppercaseChar() }.joinToString("")
    }

    /**
     * One tappable Research Bay tile: monogram icon, short name, a one-line explanation, a compact status line, and a
     * Lv N / max (or MAX) button tagged `rowButton`. The tile itself is tagged with [p].label.
     * Hold-to-repeat still adds one level at a time (50/s after 250 ms).
     */
    fun tileView(
        ctx: Context, p: ResearchProject, spec: RowSpec, status: String,
        hold: Hold?, onHoldStep: () -> Unit, afterBuy: () -> Unit, finish: FinishNow? = null, onClick: () -> Unit,
    ): View {
        val nameView = ctx.label(p.shortName, 11f, Palette.TEXT, bold = true).apply {
            gravity = Gravity.CENTER; maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        val descView = ctx.label(status, 9f, Palette.TEXT_DIM).apply {
            gravity = Gravity.CENTER; maxLines = if (p == ResearchProject.WAVE_TEMPO) 5 else 3
            visibility = if (status.isEmpty()) View.GONE else View.VISIBLE
        }
        // Dec 26, 2026: every Research Bay tile explains itself in one brief line (what one level does).
        val lineView = ctx.label(p.tileLine, 9f, Palette.LINE).apply {
            tag = "researchLine"
            gravity = Gravity.CENTER; maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(7, 9, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
        }
        val click = { onClick(); afterBuy() }
        val button = ctx.emberButton(spec.action ?: "", spec.enabled, spec.dim, onClick = click).apply {
            tag = "rowButton"
            textSize = 11f
            minWidth = 0; minimumWidth = 0
            minHeight = ctx.dp(32); minimumHeight = ctx.dp(32)
            setPadding(ctx.dp(4), ctx.dp(2), ctx.dp(4), ctx.dp(2))
        }
        val icon = ctx.label(monogram(p.shortName), 12f, Palette.EMBER, bold = true).apply {
            gravity = Gravity.CENTER
            background = circleBg(Palette.EMBER, ctx.dp(2))
        }
        val tile = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            tag = p.label
            contentDescription = p.label
            background = roundedBg(Palette.ROW_FILL, Palette.ROW_BORDER, ctx.dp(10).toFloat())
            setPadding(ctx.dp(4), ctx.dp(8), ctx.dp(4), ctx.dp(6))
            isClickable = spec.enabled
            isFocusable = spec.enabled
            addView(icon, LinearLayout.LayoutParams(ctx.dp(36), ctx.dp(36)).apply { bottomMargin = ctx.dp(4) })
            addView(nameView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(lineView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(16)))
            addView(descView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(4) })
            if (finish != null) {
                // "Finish Now" lives INSIDE the tile while this line is researching: a clean single-line button, always tappable
                // (it opens the pop-up that shows the Diamond cost; nothing is spent by the tap itself).
                val fb = ctx.emberButton("Finish Now", true) { finish.onClick(); afterBuy() }.apply {
                    tag = "finishNow"; contentDescription = "Finish Now ${p.label}"
                    textSize = 11f; maxLines = 1; gravity = Gravity.CENTER
                    minWidth = 0; minimumWidth = 0
                    minHeight = ctx.dp(32); minimumHeight = ctx.dp(32)
                    setPadding(ctx.dp(2), ctx.dp(2), ctx.dp(2), ctx.dp(2))
                    isAllCaps = false
                }
                addView(fb, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dp(4) })
            }
            if (spec.enabled) setOnClickListener { click() }
        }
        if (hold != null) {
            val apply = { s: RowSpec ->
                val st = status // refreshed by afterBuy rebuild; in-place keep level label in sync
                descView.text = s.desc; descView.visibility = if (s.desc.isEmpty()) View.GONE else View.VISIBLE
                tile.isClickable = s.enabled; tile.isFocusable = s.enabled
                button.text = s.action ?: button.text
                button.styleEmber(s.enabled, s.dim)
                tile.setOnClickListener(if (s.enabled) View.OnClickListener { click() } else null)
                tile.isClickable = s.enabled
            }
            val touch = HoldTouch(tile, hold, apply, onHoldStep, afterBuy, { msg -> android.widget.Toast.makeText(ctx.applicationContext, msg, android.widget.Toast.LENGTH_SHORT).show() })
            tile.setOnTouchListener(touch)
            button.setOnTouchListener(touch)
        }
        return tile
    }

    private fun gridOf(ctx: Context, tiles: List<View>): LinearLayout {
        val cols = 3
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        var i = 0
        while (i < tiles.size) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until cols) {
                val cell = if (i + c < tiles.size) tiles[i + c] else View(ctx)
                row.addView(cell, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = ctx.dp(3); marginEnd = ctx.dp(3); bottomMargin = ctx.dp(8)
                })
            }
            grid.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            i += cols
        }
        return grid
    }

    /**
     * Research Bay list: compact slots, then every non-retired line as icon tiles in named
     * groups (Core, Assault, Shield, Ledger, The Forge). All groups are open at once.
     * Search filters the groups and hides empties. Tapping a tile researches one level;
     * hold-to-repeat still adds one level at a time (50/s after 250 ms).
     */
    /** Which bay's research picker is open (null = the clean bay overview). Owned by the host screen / panel. */
    class BayNav {
        var pickerBay: Int? = null
        var onChange: () -> Unit = {}
        fun openPicker(bay: Int) { pickerBay = bay; onChange() }
        fun closePicker() { pickerBay = null; onChange() }
    }

    fun build(out: RowSink, query: String, ctx: Context, onHoldStep: () -> Unit = {}, afterBuy: () -> Unit = {}, nav: BayNav? = null) {
        val app = EmberwatchApp.instance
        val save = app.save
        val bay = ResearchBay(save)
        val bypass = app.bypassGates
        // The whole Bay stays closed until its milestone; saves that already use it stay open.
        if (!StageUnlocks.researchBayOpen(save, bypass || app.researchTabDebugUnlocked)) {
            nav?.pickerBay = null
            val gate = StageUnlocks.RESEARCH_BAY_GATE
            out.section("LOCKED")
            out.row("Research Bay", StageUnlocks.researchBayLockText() + " (your best: Wave " + Stages.best(save, gate.stage) + ")", null, false) {}
            return
        }
        val tier = BulkTier.X1
        val picker = nav?.pickerBay?.takeIf { it in 0 until bay.slotsUnlocked }
        if (nav != null && picker == null) {
            bayOverview(out, ctx, bay, nav, afterBuy)
            return
        }
        if (nav != null && picker != null) {
            out.row("‹ Bays", "Choosing research for Bay ${picker + 1}", "Back", true) { nav.closePicker() }
        } else {
        out.section("BAYS (${bay.slotsUnlocked}/${ResearchBay.MAX_SLOTS} unlocked)")
        for (i in 0 until bay.slotsUnlocked) {
            val a = bay.inSlot(i)
            if (a == null) { out.row("Bay ${i + 1}: empty", "Pick a line below to start it here.", null, true) {}; continue }
            out.row("Bay ${i + 1}: ${a.project.label}  Lv ${a.targetLevel}",
                "${(bay.progress(a) * 100).toInt()}% · ${NumberFormat.duration(bay.remainingMs(a))} left",
                "Finish Now", true) { FinishNowDialog.show(ctx, a.project) { afterBuy() } }
            out.progress(bay.progress(a))
            out.row("   Auto-research (bay ${i + 1})", "Queue the next level of the same line when one finishes, if affordable",
                if (bay.isAuto(i)) "AUTO ON" else "AUTO OFF", true) { bay.setAuto(i, !bay.isAuto(i)) }
        }
        }

        fun spec(p: ResearchProject): RowSpec {
            val lvl = save.level(p)
            val title = p.label
            val button = levelLabel(lvl, p.maxLevel)
            if (!bay.gateOpen(p, bypass))
                return RowSpec(title,
                    if (!StageUnlocks.isOpen(p, save, bypass)) StageUnlocks.longLabel(p)
                    else "Unlocks at best wave ${p.gateWave} (your best: ${save.bestWave})",
                    button, enabled = false, dim = true)
            val running = save.activeResearch.firstOrNull { it.project == p }
            val maxed = lvl >= p.maxLevel
            val can = bay.canAdd(p, tier, bypass)
            val enh = Enhancement.multiplier(save)
            val shown = when (p) {
                ResearchProject.GAME_SPEED -> com.toasteralley.emberwatch.core.GameSpeeds.rowDescription(save)
                ResearchProject.BOSS_FREQUENCY -> com.toasteralley.emberwatch.core.BossFrequency.rowDescription(save)
                ResearchProject.AUTO_RESTART -> AutoRestart.rowDescription(save)
                ResearchProject.GHOST_GARRISON -> BackgroundPlay.rowDescription(save)
                ResearchProject.CHRONO_LEAP, ResearchProject.RIFT_ODDS -> RiftLeap.rowDescription(p, lvl)
                ResearchProject.WAVE_TEMPO -> com.toasteralley.emberwatch.core.WaveTempo.rowDescription(save)
                ResearchProject.BELLOWS_DRAW -> com.toasteralley.emberwatch.core.BellowsDraw.rowDescription(save)
                else -> p.formatEnhanced(lvl, enh)
            }
            val q = bay.quote(p, tier)
            val next = when {
                maxed -> "Complete"
                q.levels == 1 || can == ResearchBay.StartResult.Blocked("Need Ember") ->
                    "Next: ${NumberFormat.duration(if (q.levels == 1) q.durationMs else bay.duration(p, running?.targetLevel ?: lvl))}"
                else -> ""
            }
            val runningLine = if (running != null) "Running: Lv ${running.targetLevel} · ${NumberFormat.duration(bay.remainingMs(running))} left" else ""
            val desc = listOf(shown, runningLine, next).filter { it.isNotBlank() }.joinToString("\n")
            val broke = !maxed && can == ResearchBay.StartResult.Blocked("Need Ember")
            return RowSpec(title, desc, button, enabled = !maxed && (can == ResearchBay.StartResult.Ok || broke), dim = broke)
        }

        fun hold(p: ResearchProject) = Hold("Ember", {
            when (val r = bay.addLevels(p, tier, bypass)) {
                ResearchBay.StartResult.Ok -> if (save.activeResearch.firstOrNull { it.project == p }?.let { it.targetLevel >= p.maxLevel } == true) HoldStep.MAXED else HoldStep.CONTINUE
                is ResearchBay.StartResult.Blocked -> when (r.reason) {
                    "Need Ember" -> HoldStep.BROKE
                    "Maxed", "Retired" -> HoldStep.MAXED
                    else -> HoldStep.STOP
                }
            }
        }, { spec(p) })

        fun compactStatus(p: ResearchProject, s: RowSpec): String {
            if (!bay.gateOpen(p, bypass)) return s.desc
            val running = save.activeResearch.firstOrNull { it.project == p }
            val lvl = save.level(p)
            val progress = when {
                lvl >= p.maxLevel -> "Complete"
                running != null -> "Running: Lv ${running.targetLevel} · ${NumberFormat.duration(bay.remainingMs(running))} left"
                else -> s.desc.lineSequence().firstOrNull { it.startsWith("Next:") } ?: ""
            }
            if (p == ResearchProject.WAVE_TEMPO) return com.toasteralley.emberwatch.core.WaveTempo.tileStatus(save, progress)
            return progress
        }

        // Hidden-until-unlocked: stage-locked research projects are not listed at all (owned / running ones stay).
        val lines = ResearchProject.entries.filter { !it.isRetired && StageUnlocks.visibleResearch(it, save, bypass) }
        fun ordered(l: List<ResearchProject>) = l.sortedWith(compareBy({ !bay.gateOpen(it, bypass) }, { !it.isOverdrive }, { it.gateWave }, { it.label }))
        val q = query.trim()
        val shown = if (q.isEmpty()) lines else lines.filter {
            it.label.contains(q, ignoreCase = true) || it.shortName.contains(q, ignoreCase = true)
        }
        if (q.isNotEmpty() && shown.isEmpty()) {
            out.section("NO MATCHES FOR “$q”")
        } else {
            for (g in ResearchTab.entries) {
                val group = ordered(shown.filter { it.tab == g })
                if (group.isEmpty()) continue
                out.groupHeader(g.label, "researchGroup:${g.name}", true) {}
                val tiles = mutableListOf<View>()
                val toggles = mutableListOf<ResearchProject>()
                for (p in group) {
                    val s = spec(p)
                    val h = if (!bay.gateOpen(p, bypass)) null else hold(p)
                    val running = save.activeResearch.firstOrNull { it.project == p }
                    val finish = if (running == null) null else FinishNow { FinishNowDialog.show(ctx, p) { afterBuy() } }
                    tiles += tileView(ctx, p, s, compactStatus(p, s), h, onHoldStep, afterBuy, finish) {
                        // 1.3.63: starting a research applies on tap too; no start confirm pop-up.
                        if (picker != null && nav != null) {
                            val running = save.activeResearch.firstOrNull { it.project == p }
                            val r = when {
                                running != null && running.slot == picker -> bay.addLevels(p, tier, bypass)
                                running != null -> ResearchBay.StartResult.Blocked("Already running in Bay ${running.slot + 1}")
                                bay.inSlot(picker) != null -> ResearchBay.StartResult.Blocked("Bay ${picker + 1} is busy")
                                else -> bay.startBulk(p, tier, bypass, picker)
                            }
                            when (r) {
                                ResearchBay.StartResult.Ok -> nav.closePicker()
                                is ResearchBay.StartResult.Blocked -> if (r.reason == "Need Ember") notEnough("Ember")
                                    else android.widget.Toast.makeText(ctx, r.reason, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            val r = bay.addLevels(p, tier, bypass)
                            if (r == ResearchBay.StartResult.Blocked("Need Ember")) notEnough("Ember")
                        }
                    }
                    if (p == ResearchProject.AUTO_RESTART && AutoRestart.isUnlocked(save)) toggles += p
                    if (p == ResearchProject.GHOST_GARRISON && BackgroundPlay.isUnlocked(save)) toggles += p
                }
                out.custom(gridOf(ctx, tiles))
                for (p in toggles) {
                    if (p == ResearchProject.AUTO_RESTART) {
                        out.row("Auto restart: ${if (save.autoRestart) "ON" else "OFF"}",
                            "When the tower falls, restart this stage after ${AutoRestart.delayText(AutoRestart.delayMs(save)!!)}. Cancel or Restart now from the results screen.",
                            if (save.autoRestart) "Turn off" else "Turn on", true) { save.autoRestart = !save.autoRestart }
                    }
                    if (p == ResearchProject.GHOST_GARRISON) {
                        out.row("Ghost Garrison: ${if (save.backgroundPlay) "ON" else "OFF"}",
                            "When you leave the app mid-run it keeps playing for up to ${BackgroundPlay.limitText(BackgroundPlay.limitMs(save)!!)}. Off: leaving the app pauses the run.",
                            if (save.backgroundPlay) "Turn off" else "Turn on", true) { save.backgroundPlay = !save.backgroundPlay }
                    }
                }
            }
        }

        if (nav == null && bay.slotsUnlocked < ResearchBay.MAX_SLOTS) {
            val price = bay.nextSlotPrice() ?: 0
            out.section("MORE BAYS")
            out.row("Bay ${bay.slotsUnlocked + 1} (locked)", "Unlock once with Diamonds", "${"%,d".format(price)} Diamonds", save.diamonds >= price) { bay.unlockNextSlot() }
        }
    }

    /** Clean overview: every unlocked bay (1..unlocked) plus only the single next locked bay, if any. */
    private fun bayOverview(out: RowSink, ctx: Context, bay: ResearchBay, nav: BayNav, afterBuy: () -> Unit) {
        val save = EmberwatchApp.instance.save
        out.section("RESEARCH BAYS (${bay.slotsUnlocked}/${ResearchBay.MAX_SLOTS} unlocked)")
        for (i in 0 until bay.slotsUnlocked) {
            val a = bay.inSlot(i)
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; tag = "bay:$i"
                background = roundedBg(Palette.BG, Palette.EMBER, ctx.dp(12).toFloat(), ctx.dp(2))
                setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(14), ctx.dp(10))
                isClickable = true; isFocusable = true
                setOnClickListener { nav.openPicker(i) }
            }
            val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(ctx.label("Bay ${i + 1}", 16f, Palette.EMBER, bold = true), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (a != null) head.addView(ctx.label("Finish Now", 12f, Palette.TEXT, bold = true).apply {
                tag = "bayFinish:$i"; gravity = Gravity.CENTER
                background = roundedBg(Palette.LIT_FILL, Palette.EMBER, ctx.dp(8).toFloat(), ctx.dp(1))
                setPadding(ctx.dp(10), ctx.dp(6), ctx.dp(10), ctx.dp(6))
                isClickable = true
                setOnClickListener { FinishNowDialog.show(ctx, a.project) { afterBuy() } }
            })
            card.addView(head)
            if (a == null) {
                card.addView(ctx.label("Empty — tap to start research", 14f, Palette.TEXT_DIM).apply { tag = "bayState:$i"; setPadding(0, ctx.dp(4), 0, 0) })
            } else {
                card.addView(ctx.label("${a.project.label}  Lv ${a.targetLevel}", 15f, Palette.TEXT, bold = true).apply { tag = "bayState:$i"; setPadding(0, ctx.dp(4), 0, 0) })
                card.addView(ctx.label("${(bay.progress(a) * 100).toInt()}% · ${NumberFormat.duration(bay.remainingMs(a))} left · tap to swap", 12f, Palette.TEXT_DIM))
                card.addView(ctx.label(if (bay.isAuto(i)) "Auto-research: ON" else "Auto-research: OFF", 12f, Palette.TEXT_DIM).apply {
                    tag = "bayAuto:$i"; setPadding(0, ctx.dp(4), 0, 0); isClickable = true
                    setOnClickListener { bay.setAuto(i, !bay.isAuto(i)); afterBuy() }
                })
            }
            card.contentDescription = "Bay ${i + 1}"
            out.custom(card)
            (card.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = ctx.dp(8)
        }
        if (bay.slotsUnlocked < ResearchBay.MAX_SLOTS) {
            val i = bay.slotsUnlocked
            val price = bay.nextSlotPrice() ?: 0L
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; tag = "bay:$i"
                background = roundedBg(Palette.DARK_FILL, Palette.DARK_BORDER, ctx.dp(12).toFloat(), ctx.dp(1))
                setPadding(ctx.dp(14), ctx.dp(10), ctx.dp(14), ctx.dp(10))
            }
            card.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(ctx.label("Bay ${i + 1} (locked)", 16f, Palette.TEXT_DIM, bold = true))
                addView(ctx.label("Unlock once with Diamonds", 12f, Palette.TEXT_DIM))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            card.addView(ctx.label("${"%,d".format(price)} Diamonds", 13f, Palette.TEXT, bold = true).apply {
                tag = "bayUnlock:$i"; gravity = Gravity.CENTER
                background = roundedBg(Palette.LIT_FILL, Palette.EMBER, ctx.dp(8).toFloat(), ctx.dp(1))
                setPadding(ctx.dp(12), ctx.dp(8), ctx.dp(12), ctx.dp(8))
                alpha = if (save.diamonds >= price) 1f else 0.6f
                isClickable = true
                setOnClickListener {
                    if (!bay.unlockNextSlot()) android.widget.Toast.makeText(ctx, "Not enough Diamonds", android.widget.Toast.LENGTH_SHORT).show()
                    afterBuy()
                }
            })
            out.custom(card)
            (card.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = ctx.dp(8)
        }
    }
}
