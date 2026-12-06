package com.toasteralley.emberwatch.core

/** What one auto-repeat buy did. Anything but [CONTINUE] ends the hold. */
enum class HoldStep {
    /** Bought; keep going. */
    CONTINUE,
    /** Bought the last level (or nothing left to buy): stop quietly. */
    MAXED,
    /** Could not afford the next step: stop and show "Not enough …" once. */
    BROKE,
    /** Blocked for another reason (locked, slots full, …): stop quietly. */
    STOP,
}

/**
 * Press-and-hold auto-repeat for upgrade buttons, as a pure state machine over an injected clock (the Android
 * glue is `HoldTouch`; tests drive it with a fake clock). Pressing starts it; after [initialDelayMs] (250 ms) it goes
 * straight to one [step] every [intervalMs] (20 ms = 50 buys/s by default; the in-run bar uses 1000/60 ≈ 16.67 ms = 60 buys/s) with no ramp-up, until [step] reports anything but
 * [HoldStep.CONTINUE] (maxed / unaffordable) or the hold is released / cancelled (finger lifted or moved off).
 * If the clock jumps (a slow frame), up to [maxCatchUp] overdue steps run at once, then the schedule re-bases so it
 * never spirals.
 */
class HoldRepeater(
    val initialDelayMs: Long = INITIAL_DELAY_MS,
    val intervalMs: Double = INTERVAL_MS.toDouble(),
    private val maxCatchUp: Int = 5,
    private val step: () -> HoldStep,
) {
    companion object {
        const val INITIAL_DELAY_MS = 250L
        /** Workshop / Research / Emberforge / Ultimates hold rate: 50 buys/s. */
        const val INTERVAL_MS = 20L
        /** In-run Cash-bar hold rate: 60 buys/s. */
        const val RUN_INTERVAL_MS = 1000.0 / 60.0
        /** One light haptic tick per this many repeat buys. */
        const val HAPTIC_EVERY = 10
    }

    var active = false; private set
    /** True once at least one repeat step ran in this hold (the release must then NOT also count as a tap). */
    var repeating = false; private set
    /** Steps run in the current / last hold. */
    var count = 0; private set
    /** Why the hold ended on its own; null while held or after a plain release. */
    var stopReason: HoldStep? = null; private set
    private var nextDue = 0.0
    val nextDueMs get() = kotlin.math.round(nextDue).toLong()

    fun press(now: Long) {
        active = true; repeating = false; count = 0; stopReason = null
        nextDue = now + initialDelayMs.toDouble()
    }

    /** Runs every step that is due at [now]; returns how many ran. */
    fun advance(now: Long): Int {
        if (!active) return 0
        var n = 0
        while (active && now + 1e-9 >= nextDue && n < maxCatchUp) {
            val r = step()
            n++; count++; repeating = true
            if (r != HoldStep.CONTINUE) { stopReason = r; active = false; break }
            nextDue += intervalMs
        }
        if (active && now + 1e-9 >= nextDue) nextDue = now + intervalMs   // fell behind: re-base
        return n
    }

    /** Finger lifted. Returns true when the hold had repeated (so the tap must be swallowed). */
    fun release(): Boolean { active = false; return repeating }

    /** Finger moved off the button or the gesture was taken over (scroll). Same effect as [release]. */
    fun cancel(): Boolean = release()

    fun shouldHaptic() = repeating && count > 0 && count % HAPTIC_EVERY == 1
}
