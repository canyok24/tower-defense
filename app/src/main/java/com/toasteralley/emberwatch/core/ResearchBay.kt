package com.toasteralley.emberwatch.core

import kotlin.math.floor

/**
 * Research Bay logic over a [SaveData]. Pure Kotlin; persistence is the caller's job.
 *
 * - 5 slots. Slot 1 is free; slots 2–5 are bought once with Diamonds ([SLOT_PRICES]).
 * - One project per slot, and one level of a line at a time.
 * - Timers are wall-clock timestamps, so they keep running while the app is closed.
 *   A clock moved backwards never makes a timer longer than its own duration, and
 *   additions saturate instead of overflowing.
 * - Finish Now (Diamond rush) completes a running timer's entire remaining time for Diamonds ([rushPrice] / [DiamondRush]).
 * - Auto-research: when a slot's level finishes, the next level of the same line is
 *   queued in that slot if it is affordable (also chains through offline time).
 * - Meta labs: Mind of the Flame shortens new timers, Research Discount cuts Ember costs.
 *   Neither affects its own levels.
 */
class ResearchBay(private val save: SaveData, private val clock: Clock = SystemClock) {
    companion object {
        const val MAX_SLOTS = 7
        /** Bays 1-4 are free on every save. */
        const val FREE_SLOTS = 4
        /** Diamonds to unlock slot index i (0-based). Slot 1 is free. */
        /** Diamonds to unlock bay index i (0-based). Bays 1-4 are free; Bay 5 = 7,500, Bay 6 = 22,500, Bay 7 = 75,000 Diamonds. */
        val SLOT_PRICES = longArrayOf(0, 0, 0, 0, 7_500, 22_500, 75_000)
        /** Safety bound on auto-research chaining in one tick. */
        const val MAX_CHAIN = 10_000

        /** Diamonds to Finish Now [remainingMs]: ceil(10 × hours^0.83), at least 1; 0 if nothing is left (see [DiamondRush]). */
        fun rushPrice(remainingMs: Long): Long = DiamondRush.cost(remainingMs)

        fun speedMultiplier(save: SaveData) =
            ResearchProject.RESEARCH_SPEED.effect(save.level(ResearchProject.RESEARCH_SPEED)) *
                ForgeHeirlooms.multiplier(save, HeirloomStat.RESEARCH_SPEED) *
                Trophies.multiplier(save.trophyCollection, TrophyStat.RESEARCH_SPEED)
        fun discountMultiplier(save: SaveData) =
            ResearchProject.RESEARCH_DISCOUNT.effect(save.level(ResearchProject.RESEARCH_DISCOUNT))

        internal fun satAdd(a: Long, b: Long): Long = if (b > 0 && a > Long.MAX_VALUE - b) Long.MAX_VALUE else a + b
    }

    val slotsUnlocked: Int get() = save.researchSlotsUnlocked.coerceIn(FREE_SLOTS, MAX_SLOTS)
    /** Kept for callers that only need the count. */
    val slots: Int get() = slotsUnlocked

    fun nextSlotPrice(): Long? = if (slotsUnlocked >= MAX_SLOTS) null else SLOT_PRICES[slotsUnlocked]

    fun unlockNextSlot(): Boolean {
        val price = nextSlotPrice() ?: return false
        if (save.diamonds < price) return false
        save.diamonds -= price
        LiveProgress.diamondsSpent(save, price)
        save.lifetime.diamondsSpentSlots += price
        save.researchSlotsUnlocked = slotsUnlocked + 1
        return true
    }

    fun inSlot(slot: Int): ActiveResearch? = save.activeResearch.firstOrNull { it.slot == slot }
    fun freeSlot(): Int? = (0 until slotsUnlocked).firstOrNull { inSlot(it) == null }

    /** The Ancient a Requisition / Hive Research Bay line belongs to (null for other lines). */
    fun ancientLineOwner(p: ResearchProject): Ancient? = when (p) {
        ResearchProject.REQUISITION_DURATION, ResearchProject.REQUISITION_COOLDOWN -> Ancient.REQUISITION
        ResearchProject.HIVE_DURATION, ResearchProject.HIVE_COOLDOWN -> Ancient.HIVE
        ResearchProject.MAGMA_COOLDOWN -> Ancient.MAGMA_POOL
        ResearchProject.ASHFALL_COVERAGE -> Ancient.ASHFALL
        else -> null
    }

    fun isActive(p: ResearchProject) = save.activeResearch.any { it.project == p }
    fun gateOpen(p: ResearchProject, bypass: Boolean): Boolean {
        if (bypass) return true
        if (!StageUnlocks.isOpen(p, save)) return false
        if (save.bestWave < p.gateWave) return false
        if (p == ResearchProject.WATCHFIRE_CONVERGENCE && Ancients.lights(save) < Ancient.MAX_LIGHTS) return false
        ancientLineOwner(p)?.let { if (!Ancients.isUnlocked(save, it)) return false }
        return true
    }

    fun gateBlockedReason(p: ResearchProject): String? {
        if (!StageUnlocks.isOpen(p, save)) return StageUnlocks.longLabel(p)
        if (save.bestWave < p.gateWave) return "Reach wave ${p.gateWave}"
        if (p == ResearchProject.WATCHFIRE_CONVERGENCE && Ancients.lights(save) < Ancient.MAX_LIGHTS)
            return "Buy all 4 Watchfires"
        ancientLineOwner(p)?.let { if (!Ancients.isUnlocked(save, it)) return "Unlock " + it.label }
        return null
    }

    /** Ember for [p] level [level] -> +1, after Research Discount (which never discounts itself). */
    fun cost(p: ResearchProject, level: Int): Double {
        val base = p.emberCost(level)
        return if (p == ResearchProject.RESEARCH_DISCOUNT) base else floor(base * discountMultiplier(save))
    }

    /** Duration for [p] level [level] -> +1, after Mind of the Flame (which never speeds itself up). */
    fun duration(p: ResearchProject, level: Int): Long {
        val base = p.durationMs(level)
        // Rune of Essence (Runes): equipped rune speeds up Research Bay timers.
        val essence = Runes.bonuses(save).researchSpeed
        return if (p == ResearchProject.RESEARCH_SPEED) (base / essence).toLong().coerceAtLeast(1)
        else (base / speedMultiplier(save) / essence).toLong().coerceAtLeast(1)
    }

    sealed interface StartResult {
        data object Ok : StartResult
        data class Blocked(val reason: String) : StartResult
    }

    fun check(p: ResearchProject, bypass: Boolean = false, slot: Int? = null): StartResult {
        val lvl = save.level(p)
        return when {
            p.isRetired -> StartResult.Blocked("Retired")
            lvl >= p.maxLevel -> StartResult.Blocked("Maxed")
            isActive(p) -> StartResult.Blocked("In progress")
            !gateOpen(p, bypass) -> StartResult.Blocked(gateBlockedReason(p) ?: "Locked")
            slot != null && (slot !in 0 until slotsUnlocked) -> StartResult.Blocked("Slot locked")
            slot != null && inSlot(slot) != null -> StartResult.Blocked("Slot busy")
            slot == null && freeSlot() == null -> StartResult.Blocked("All slots busy")
            save.ember < cost(p, lvl) -> StartResult.Blocked("Need Ember")
            else -> StartResult.Ok
        }
    }

    fun start(p: ResearchProject, bypass: Boolean = false, slot: Int? = null): StartResult =
        startAt(p, bypass, slot, clock.now())

    /**
     * Bulk research: how many consecutive levels of [p] [tier] would fund right now. Every level's own
     * Ember cost (after Research Discount) is summed against current Ember, stopping at the first level
     * that does not fit or at the line's cap; [Quote.durationMs] is the sum of each level's own time
     * (after Mind of the Flame). A line still runs as ONE timer in ONE slot: the batch is a single
     * [ActiveResearch] whose target level is current + n.
     */
    data class Quote(val levels: Int, val cost: Double, val durationMs: Long) { val any get() = levels > 0 }

    fun quote(p: ResearchProject, tier: BulkTier): Quote {
        // A line already running is extended from the end of its batch, not from its current level.
        val lvl = save.activeResearch.firstOrNull { it.project == p }?.targetLevel ?: save.level(p)
        val q = BulkBuy.quote(lvl, p.maxLevel, save.ember, tier) { cost(p, it) }
        var d = 0L
        for (i in 0 until q.levels) d = satAdd(d, duration(p, lvl + i))
        return Quote(q.levels, q.cost, d)
    }

    /** Same checks as [start] for the first level; then funds up to [tier] levels as one timer. */
    fun startBulk(p: ResearchProject, tier: BulkTier, bypass: Boolean = false, slot: Int? = null): StartResult {
        val r = check(p, bypass, slot)
        if (r != StartResult.Ok) return r
        val q = quote(p, tier)
        if (q.levels < 1) return StartResult.Blocked("Need Ember")
        val s = slot ?: freeSlot()!!
        val lvl = save.level(p)
        val at = clock.now()
        save.ember -= q.cost
        save.lifetime.spendEmber(EmberSpend.RESEARCH, q.cost)
        save.activeResearch += ActiveResearch(p, lvl + q.levels, at, satAdd(at, q.durationMs), s)
        return StartResult.Ok
    }

    /**
     * Bulk research that also works on a line that is already running: levels are appended to the in-progress batch
     * (Ember paid up front for the new levels, the single timer's end pushed back by their summed time). With no batch
     * running this is [startBulk]. Holding a research button repeats this until the line is maxed, Ember runs out, or
     * every slot is busy.
     */
    fun addLevels(p: ResearchProject, tier: BulkTier, bypass: Boolean = false): StartResult {
        val a = save.activeResearch.firstOrNull { it.project == p } ?: return startBulk(p, tier, bypass)
        if (p.isRetired) return StartResult.Blocked("Retired")
        if (a.targetLevel >= p.maxLevel) return StartResult.Blocked("Maxed")
        val q = quote(p, tier)
        if (q.levels < 1) return StartResult.Blocked("Need Ember")
        save.ember -= q.cost
        save.lifetime.spendEmber(EmberSpend.RESEARCH, q.cost)
        val i = save.activeResearch.indexOf(a)
        save.activeResearch[i] = a.copy(targetLevel = a.targetLevel + q.levels, endMs = satAdd(a.endMs, q.durationMs))
        return StartResult.Ok
    }

    /** True when [addLevels] can buy something right now (used by the row to enable its button). */
    fun canAdd(p: ResearchProject, tier: BulkTier, bypass: Boolean = false): StartResult {
        val a = save.activeResearch.firstOrNull { it.project == p } ?: return check(p, bypass)
        return when {
            p.isRetired -> StartResult.Blocked("Retired")
            a.targetLevel >= p.maxLevel -> StartResult.Blocked("Maxed")
            !quote(p, tier).any -> StartResult.Blocked("Need Ember")
            else -> StartResult.Ok
        }
    }

    private fun startAt(p: ResearchProject, bypass: Boolean, slot: Int?, at: Long, auto: Boolean = false): StartResult {
        val r = check(p, bypass, slot)
        if (r != StartResult.Ok) return r
        val s = slot ?: freeSlot()!!
        val lvl = save.level(p)
        val c = cost(p, lvl)
        save.ember -= c
        save.lifetime.spendEmber(EmberSpend.RESEARCH, c)
        if (auto) save.lifetime.autoQueued++
        save.activeResearch += ActiveResearch(p, lvl + 1, at, satAdd(at, duration(p, lvl)), s)
        return r
    }

    private fun durationOf(a: ActiveResearch) = (a.endMs - a.startMs).coerceAtLeast(0)

    /** Remaining time, always within [0, duration] even if the clock moved. */
    fun remainingMs(a: ActiveResearch): Long {
        val now = clock.now()
        val d = durationOf(a)
        if (now <= a.startMs) return d
        return (a.endMs - now).coerceIn(0, d)
    }

    /** Progress in [0, 1]. */
    fun progress(a: ActiveResearch): Double {
        val d = durationOf(a)
        if (d <= 0) return 1.0
        return (1.0 - remainingMs(a).toDouble() / d).coerceIn(0.0, 1.0)
    }

    fun rushPrice(slot: Int): Long = inSlot(slot)?.let { rushPrice(remainingMs(it)) } ?: 0

    /** Pays Diamonds for the slot's entire remaining time and finishes it now. */
    fun rush(slot: Int): Boolean {
        val a = inSlot(slot) ?: return false
        val price = rushPrice(remainingMs(a))
        if (save.diamonds < price) return false
        save.diamonds -= price
        LiveProgress.diamondsSpent(save, price)
        save.lifetime.diamondsSpentRush += price
        save.lifetime.rushTimeSavedMs += remainingMs(a)
        val now = clock.now()
        finish(a)
        autoQueue(a, now)
        return true
    }

    /** Slot holding [p]'s running timer, or null. */
    fun slotOf(p: ResearchProject): Int? = save.activeResearch.firstOrNull { it.project == p }?.slot

    /** Diamonds to Finish Now [p]'s running timer; null when it is not running. */
    fun finishNowPrice(p: ResearchProject): Long? = slotOf(p)?.let { rushPrice(it) }

    /** Finish Now on a research line's tile: pays the Diamonds, completes the running timer (level +1 per batched level) and frees the slot. */
    fun finishNow(p: ResearchProject): Boolean = slotOf(p)?.let { rush(it) } ?: false

    fun isAuto(slot: Int) = slot in save.researchAutoSlots
    fun setAuto(slot: Int, on: Boolean) { if (on) save.researchAutoSlots += slot else save.researchAutoSlots -= slot }

    /**
     * Completes every finished timer (including offline time), chaining auto-research.
     * A timer whose start is in the future (clock moved backwards) is re-based to now so it
     * never waits longer than its own duration. Returns the projects completed.
     */
    fun tick(): List<ResearchProject> {
        val now = clock.now()
        val done = ArrayList<ResearchProject>()
        for (a in save.activeResearch.toList()) {
            if (now < a.startMs) {
                save.activeResearch.remove(a)
                save.activeResearch += a.copy(startMs = now, endMs = satAdd(now, durationOf(a)))
            }
        }
        var guard = 0
        while (guard++ < MAX_CHAIN) {
            val a = save.activeResearch.filter { it.endMs <= now }.minByOrNull { it.endMs } ?: break
            finish(a)
            done += a.project
            autoQueue(a, a.endMs)
        }
        return done
    }

    /** Queues the next level of [finished]'s line in the same slot if auto is on and it is affordable. */
    private fun autoQueue(finished: ActiveResearch, at: Long) {
        if (!isAuto(finished.slot)) return
        if (finished.slot >= slotsUnlocked) return
        startAt(finished.project, bypass = true, slot = finished.slot, at = minOf(at, clock.now()), auto = true)
    }

    /** Management override: finish all running research immediately (no auto chaining). */
    fun completeAllNow(): List<ResearchProject> {
        val all = save.activeResearch.toList()
        all.forEach { finish(it) }
        return all.map { it.project }
    }

    /** Management override: unlock every slot for free. */
    fun unlockAllSlots() { save.researchSlotsUnlocked = MAX_SLOTS }
    /** Debug: back to the free first slot, cancelling anything in the paid slots. */
    fun lockExtraSlots() {
        save.activeResearch.removeAll { it.slot >= FREE_SLOTS }
        save.researchAutoSlots.removeAll { it >= FREE_SLOTS }
        save.researchSlotsUnlocked = FREE_SLOTS
    }


    private fun finish(a: ActiveResearch) {
        save.activeResearch.remove(a)
        val gained = (a.targetLevel - save.level(a.project)).coerceAtLeast(1)
        save.lifetime.researchLevels += gained
        LiveProgress.researchCompleted(save, gained)
        save.lifetime.researchTimeMs += durationOf(a)
        save.research[a.project.saveKey] = maxOf(save.level(a.project), a.targetLevel).coerceAtMost(a.project.maxLevel)
    }

    /** Total levels across every non-retired line (for README / tests). */
    fun totalLevels() = ResearchProject.entries.filter { !it.isRetired }.sumOf { it.maxLevel }
}
