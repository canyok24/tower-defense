package com.toasteralley.emberwatch.core

import kotlin.math.ln
import kotlin.math.max

// =====================================================================  Hub sidebar
/**
 * Open/close state of the hub's left sliding sidebar, as a fraction [progress] (0 = closed, 1 = open).
 * Pure logic so drags, flings and snaps can be unit-tested without Android.
 */
class HubSidebarState {
    /** 0 = fully closed, 1 = fully open. Follows the finger while dragging. */
    var progress: Float = 0f
        private set
    var dragging: Boolean = false
        private set
    /** Settled target after the last release / open / close. */
    var targetOpen: Boolean = false
        private set

    val isOpen: Boolean get() = progress >= 1f
    val isClosed: Boolean get() = progress <= 0f
    /** Anything visible of the panel (used to decide whether outside taps should close it). */
    val isShowing: Boolean get() = progress > 0f

    fun open() { dragging = false; progress = 1f; targetOpen = true }
    fun close() { dragging = false; progress = 0f; targetOpen = false }
    fun toggle() = if (targetOpen) close() else open()

    fun beginDrag() { dragging = true }

    /** Finger moved by [dxPx] (positive = right) over a panel of [panelWidthPx]. */
    fun dragBy(dxPx: Float, panelWidthPx: Float) {
        if (panelWidthPx <= 0f) return
        dragging = true
        progress = (progress + dxPx / panelWidthPx).coerceIn(0f, 1f)
    }

    /** Sets the fraction directly (previews / tests). */
    fun setProgress(p: Float) { progress = p.coerceIn(0f, 1f) }

    /**
     * Finger lifted with horizontal velocity [velocityPxPerSec] (positive = right).
     * A fast fling wins; otherwise the panel snaps to the nearer side. Returns the settled target.
     */
    fun release(velocityPxPerSec: Float = 0f): Boolean {
        dragging = false
        targetOpen = when {
            velocityPxPerSec >= FLING_PX_PER_SEC -> true
            velocityPxPerSec <= -FLING_PX_PER_SEC -> false
            else -> progress >= 0.5f
        }
        return targetOpen
    }

    /** Settle the animation at the target. */
    fun settle() { progress = if (targetOpen) 1f else 0f }

    /**
     * Top-down reveal of icon [index] of [count]: icon 0 starts appearing first, each later icon follows,
     * and every icon is fully shown by the time the panel is open.
     */
    fun iconReveal(index: Int, count: Int): Float {
        if (count <= 1) return progress
        val span = 1f - ICON_STAGGER * (count - 1)
        val start = ICON_STAGGER * index
        return ((progress - start) / span).coerceIn(0f, 1f)
    }

    companion object {
        const val FLING_PX_PER_SEC = 600f
        const val ICON_STAGGER = 0.12f
        const val ANIM_MS = 240L
    }
}

/** Tier (stage) selector navigation: steps without wrapping and reports which arrows are enabled. */
object HubTierNav {
    fun next(current: Int, count: Int = StageDefinitions.STAGE_COUNT) = (current + 1).coerceAtMost(count)
    fun previous(current: Int, count: Int = StageDefinitions.STAGE_COUNT) = (current - 1).coerceAtLeast(1)
    fun canGoNext(current: Int, count: Int = StageDefinitions.STAGE_COUNT) = current < count
    fun canGoPrevious(current: Int) = current > 1
}

// =====================================================================  Hub Ember bonus breakdown
/** One real source of the permanent Ember income multiplier. [factor] multiplies; sources combine as a product. */
data class BonusSource(val key: String, val label: String, val factor: Double)

/**
 * Breaks the total Ember bonus shown on the hub into the game's real sources. The product of all
 * [sources] equals the menu's display Ember multiplier: Ember Gain x packs x Ember Ledger x Ember Siphon
 * x Emberforge x selected-stage reward x claimed stage milestones.
 */
object HubBonusBreakdown {
    fun sources(save: SaveData, owned: Set<String>): List<BonusSource> = listOf(
        BonusSource("gain", "Ember Gain", TowerStats.resolve(save).emberGain),
        BonusSource("packs", "Packs", EmberMultipliers.packs(owned)),
        BonusSource("ledger", "Ember Ledger", ResearchProject.BOUNTY_BONUS.effect(save.level(ResearchProject.BOUNTY_BONUS))),
        BonusSource("siphon", "Ember Siphon", ResearchProject.CORE_YIELD.effect(save.level(ResearchProject.CORE_YIELD))),
        BonusSource("forge", "Emberforge", Enhancement.multiplier(save)),
        BonusSource("stage", "Stage " + save.selectedStage.coerceIn(1, StageDefinitions.STAGE_COUNT), StageDefinitions.get(save.selectedStage).bountyMult),
        BonusSource("milestones", "Milestones", Stages.bountyBonus(save)),
    )

    fun total(sources: List<BonusSource>): Double = sources.fold(1.0) { acc, s -> acc * s.factor }

    /**
     * Share of the segmented bar for each source, summing to 1. Uses ln(factor) so a x4 source takes twice
     * the room of a x2 source on the multiplicative scale. Sources at x1 take no room; if every source is
     * x1 (or below) all segments are equal.
     */
    fun shares(sources: List<BonusSource>): List<Double> {
        if (sources.isEmpty()) return emptyList()
        val w = sources.map { max(0.0, ln(max(it.factor, 1e-12))) }
        val sum = w.sum()
        return if (sum <= 1e-12) List(sources.size) { 1.0 / sources.size } else w.map { it / sum }
    }

    fun format(v: Double): String = when {
        v >= 1000 -> NumberFormat.compact(v)
        v >= 100 -> "×%.0f".format(java.util.Locale.US, v)
        v >= 10 -> "×%.1f".format(java.util.Locale.US, v)
        else -> "×%.2f".format(java.util.Locale.US, v)
    }
}
