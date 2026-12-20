package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow

/**
 * Wave Tempo research: a 150-level Core line that shortens the continuous wave timer.
 *
 * Waves run continuously with no wait period between waves:
 * - Level 0: each wave lasts 10.00 s at 1x game speed.
 * - Levels 1..150: a smooth linear decrease (−0.04 s per level) down to 4.00 s per wave at level 150.
 * - Mobs spawn continuously across each wave; waves advance strictly on the timer even when mobs are alive.
 * - Every 10 seconds of run time (10 s, 20 s, 30 s, ...), top-edge mob spawning pauses for 0.5 s of game time
 *   while living mobs continue moving at full speed. That 0.5 s pause is tied to the 10-second run clock, not to
 *   wave-counter increments.
 *
 * Time (before Mind of the Flame): level 1 takes 5 min and level 100 takes 2 days, growing smoothly; the last 50 levels
 * ramp much faster, from 2 days at level 100 to 120 days for level 150 itself. Ember: 500,000 at level 0 growing
 * smoothly to 5e9 for the last level.
 */
object WaveTempo {
    const val MAX_LEVEL = 150
    const val GATE_WAVE = 10

    const val BASE_WAVE_SECONDS = 10f
    const val MIN_WAVE_SECONDS = 4f
    const val SPAWN_PAUSE_INTERVAL_SECONDS = 10f
    const val SPAWN_PAUSE_DURATION_SECONDS = 0.5f

    const val BASE_SPAWN = BASE_WAVE_SECONDS
    const val BASE_OVERTIME = 0f

    private const val DAY_S = 86_400.0
    private const val FIRST_S = 300.0                 // level 1: 5 minutes
    private const val LEVEL_100_S = 2 * DAY_S         // level 100: 2 days
    private const val LEVEL_150_S = 120 * DAY_S       // level 150: 120 days
    private const val FIRST_EMBER = 500_000.0
    private const val EMBER_RATIO = 10_000.0          // last level costs 5e9

    val PROJECT: ResearchProject get() = ResearchProject.WAVE_TEMPO

    fun level(save: SaveData): Int = save.level(PROJECT).coerceIn(0, MAX_LEVEL)

    /** Fixed continuous wave duration in seconds at 1x speed, at research [level] (10.00 s at L0 down to 4.00 s at L150). */
    fun waveSeconds(level: Int): Float {
        val l = level.coerceIn(0, MAX_LEVEL)
        return BASE_WAVE_SECONDS - (BASE_WAVE_SECONDS - MIN_WAVE_SECONDS) * (l / MAX_LEVEL.toFloat())
    }

    /** Seconds over which a wave spawns its mobs at 1x, equal to [waveSeconds] in continuous mode. */
    fun spawnSeconds(level: Int): Float = waveSeconds(level)

    /** Wait period after spawning before advancing to the next wave: always 0 s (continuous waves). */
    fun overtimeSeconds(@Suppress("UNUSED_PARAMETER") level: Int): Float = 0f

    /** Total wave length at 1x speed. */
    fun maxWaveSeconds(level: Int): Float = waveSeconds(level)

    /** Formatted continuous wave length at 1x, e.g. "10.00s" or "4.00s". */
    fun waveText(level: Int): String = "%.2fs".format(waveSeconds(level))

    /** Base Ember cost of researching level [level] -> [level] + 1 (0-based), before Research Discount. */
    fun emberCost(level: Int): Double =
        floor(FIRST_EMBER * EMBER_RATIO.pow(level.coerceIn(0, MAX_LEVEL - 1) / (MAX_LEVEL - 1).toDouble()))

    /** Base seconds to research target level [target] (1..150), before Mind of the Flame. */
    fun targetSeconds(target: Int): Double {
        val t = target.coerceIn(1, MAX_LEVEL)
        return if (t <= 100) FIRST_S * (LEVEL_100_S / FIRST_S).pow((t - 1) / 99.0)
        else LEVEL_100_S * (LEVEL_150_S / LEVEL_100_S).pow((t - 100) / 50.0)
    }

    /** Base duration of researching [level] -> [level] + 1 (0-based), before Mind of the Flame. */
    fun durationMs(level: Int): Long = (targetSeconds(level.coerceIn(0, MAX_LEVEL - 1) + 1) * 1000.0).toLong()

    /**
     * Research Bay tile text: the continuous wave length now and after the next level, then [progress]
     * (the running timer, the next level's time or "Complete").
     */
    fun tileStatus(save: SaveData, progress: String): String {
        val l = level(save)
        val timing = if (l >= MAX_LEVEL) "${waveText(l)} / wave" else "${waveText(l)} → ${waveText(l + 1)}"
        val flow = "Continuous · no wait"
        return listOf(timing, flow, progress).filter { it.isNotBlank() }.joinToString("\n")
    }

    /** Research Bay row text: the current continuous wave length and the target at max level. */
    fun rowDescription(save: SaveData): String {
        val l = level(save)
        val now = waveText(l)
        return if (l >= MAX_LEVEL) {
            "Wave Tempo — continuous waves advance every $now at 1x with no wait between waves (complete)."
        } else {
            "Wave Tempo — continuous waves advance every $now at 1x (next: ${waveText(l + 1)}); no wait between waves, down to ${waveText(MAX_LEVEL)} at L$MAX_LEVEL."
        }
    }
}
