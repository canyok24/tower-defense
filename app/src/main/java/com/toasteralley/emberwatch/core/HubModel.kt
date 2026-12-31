package com.toasteralley.emberwatch.core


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
