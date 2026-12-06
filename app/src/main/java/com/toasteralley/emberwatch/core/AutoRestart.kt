package com.toasteralley.emberwatch.core

import kotlin.math.pow

/**
 * AUTO RESTART research line (idle-game feature). Level 0 = locked. From level 1 on, when the tower
 * falls the run restarts on the SAME stage after a delay that shrinks with every level:
 *
 * | Level | Delay  | Level | Delay |
 * |-------|--------|-------|-------|
 * | 1     | 60 min | 6     | 4 min |
 * | 2     | 35 min | 7     | 2 min |
 * | 3     | 20 min | 8     | 75 s  |
 * | 4     | 12 min | 9     | 45 s  |
 * | 5     | 6 min  | 10    | 25 s  |
 *
 * Research cost and time escalate smoothly (see [emberCost], [durationMs]); level 10 takes exactly 10 days.
 * The player can switch it off in Settings or on its research row ([SaveData.autoRestart], default on).
 */
object AutoRestart {
    const val MAX_LEVEL = 10
    const val GATE_WAVE = 15
    val PROJECT: ResearchProject get() = ResearchProject.AUTO_RESTART

    private const val SEC = 1_000L
    private const val MIN = 60 * SEC
    private const val DAY = 24L * 60 * 60 * 1000

    /** Delay before the run restarts, by researched level 1..10 (index 0 = level 1). */
    val DELAYS_MS: LongArray = longArrayOf(60 * MIN, 35 * MIN, 20 * MIN, 12 * MIN, 6 * MIN, 4 * MIN, 2 * MIN, 75 * SEC, 45 * SEC, 25 * SEC)

    /** Research time of the first level; the curve rises geometrically to [LAST_LEVEL_MS]. */
    const val FIRST_LEVEL_MS = 2L * 60 * 60 * 1000
    const val LAST_LEVEL_MS = 10L * DAY
    const val FIRST_LEVEL_EMBER = 1_000_000.0
    const val EMBER_RATIO = 2.0

    fun level(save: SaveData) = save.level(PROJECT).coerceIn(0, MAX_LEVEL)
    fun isUnlocked(save: SaveData) = level(save) >= 1
    /** Unlocked AND not switched off by the player. */
    fun isActive(save: SaveData) = isUnlocked(save) && save.autoRestart

    /** Restart delay for [level]; null at level 0 (feature locked). */
    fun delayMs(level: Int): Long? = if (level <= 0) null else DELAYS_MS[level.coerceAtMost(MAX_LEVEL) - 1]
    fun delayMs(save: SaveData): Long? = delayMs(level(save))

    /** Ember to research level [level] -> [level] + 1 (before Research Discount): 1M doubling to 512M. */
    fun emberCost(level: Int): Double = FIRST_LEVEL_EMBER * EMBER_RATIO.pow(level.coerceIn(0, MAX_LEVEL - 1))

    /**
     * Research time of [level] -> [level] + 1 (before Mind of the Flame): geometric from 2 h to exactly 10 days
     * (ratio 120 over nine steps, rounded to the minute), so 2 h, 3 h 24 m, 5 h 48 m, 9 h 52 m, 16 h 48 m, 1 d 4 h 35 m, 2 d 0 h 39 m, 3 d 10 h 50 m, 5 d 20 h 59 m, ending at 10 d.
     */
    fun durationMs(level: Int): Long {
        val k = level.coerceIn(0, MAX_LEVEL - 1)
        if (k == MAX_LEVEL - 1) return LAST_LEVEL_MS
        val ms = FIRST_LEVEL_MS * (LAST_LEVEL_MS.toDouble() / FIRST_LEVEL_MS).pow(k.toDouble() / (MAX_LEVEL - 1))
        return (Math.round(ms / MIN) * MIN)
    }

    /** "Auto restart in 0:25": m:ss, minutes unbounded, seconds rounded up so it never shows 0:00 early. */
    fun clock(ms: Long): String {
        val s = ((ms.coerceAtLeast(0) + 999) / 1000)
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    fun delayText(ms: Long): String = when {
        ms % MIN == 0L -> "${ms / MIN} min"
        else -> "${ms / SEC} s"
    }

    fun rowDescription(save: SaveData): String {
        val lvl = level(save)
        val now = delayMs(lvl)?.let { "restarts ${delayText(it)} after the tower falls" } ?: "locked"
        if (lvl >= MAX_LEVEL) return "Auto Restart: $now (complete). Re-runs the same stage on its own."
        return "Auto Restart: $now; next: ${delayText(delayMs(lvl + 1)!!)}."
    }

    /** One pending restart. [clock] is injectable so tests control time. Cancelling is final for this run end. */
    class Countdown(val delayMs: Long, private val clock: Clock = SystemClock) {
        private val dueAt = clock.now() + delayMs
        var cancelled = false; private set
        var fired = false; private set
        fun remainingMs(): Long = (dueAt - clock.now()).coerceIn(0, delayMs)
        val isDue get() = !cancelled && remainingMs() <= 0
        fun cancel() { cancelled = true }
        /** True exactly once, when the timer is due and not cancelled. "Restart now" uses [fireNow]. */
        fun poll(): Boolean { if (fired || !isDue) return false; fired = true; return true }
        fun fireNow(): Boolean { if (fired || cancelled) return false; fired = true; return true }
        fun text() = "Auto restart in ${AutoRestart.clock(remainingMs())}"
    }

    /** A Countdown for this save, or null if locked or switched off. */
    fun begin(save: SaveData, clock: Clock = SystemClock): Countdown? =
        if (isActive(save)) delayMs(save)?.let { Countdown(it, clock) } else null
}
