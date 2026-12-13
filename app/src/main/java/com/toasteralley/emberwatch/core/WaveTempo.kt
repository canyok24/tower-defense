package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow

/**
 * Wave Tempo research (1.3.38): a 150-level Core line that shortens every wave.
 *
 * At 1x speed a wave spawns its mobs over a spawn window, then waits up to an overtime window for the field to clear
 * (the wave ends early once it is clear). Level 0 keeps the classic 16 s + 10 s (16-26 s per wave).
 *
 * - Levels 1-149: a smooth straight line down to 10 s spawn + 5 s overtime (10-15 s per wave at level 149).
 * - Level 150 (capstone): a further full 2 s off the spawn window and 1 s off the overtime, landing on 8 s + 4 s (8-12 s).
 *
 * Time (before Mind of the Flame): level 1 takes 5 min and level 100 takes 2 days, growing smoothly; the last 50 levels
 * ramp much faster, from 2 days at level 100 to 120 days for level 150 itself. Ember: 500,000 at level 0 growing
 * smoothly to 5e9 for the last level.
 */
object WaveTempo {
    const val MAX_LEVEL = 150
    /** The capstone level that takes the extra 2 s off each wave. */
    const val CAPSTONE = 150
    const val GATE_WAVE = 10
    /** Last level on the straight line; the capstone sits one step past it. */
    private const val LINE_END = 149

    const val BASE_SPAWN = 16f
    const val BASE_OVERTIME = 10f
    const val LINE_END_SPAWN = 10f
    const val LINE_END_OVERTIME = 5f
    const val CAPSTONE_SPAWN = 8f
    const val CAPSTONE_OVERTIME = 4f

    private const val DAY_S = 86_400.0
    private const val FIRST_S = 300.0                 // level 1: 5 minutes
    private const val LEVEL_100_S = 2 * DAY_S         // level 100: 2 days
    private const val LEVEL_150_S = 120 * DAY_S       // level 150: 120 days
    private const val FIRST_EMBER = 500_000.0
    private const val EMBER_RATIO = 10_000.0          // last level costs 5e9

    val PROJECT: ResearchProject get() = ResearchProject.WAVE_TEMPO

    fun level(save: SaveData): Int = save.level(PROJECT).coerceIn(0, MAX_LEVEL)

    /** Seconds over which a wave spawns its mobs at 1x, at research [level]. */
    fun spawnSeconds(level: Int): Float {
        val l = level.coerceIn(0, MAX_LEVEL)
        if (l >= CAPSTONE) return CAPSTONE_SPAWN
        return 16f - 6f * (l / LINE_END.toFloat())
    }

    /** Longest wait after the last spawn before the wave ends anyway, at 1x. */
    fun overtimeSeconds(level: Int): Float {
        val l = level.coerceIn(0, MAX_LEVEL)
        if (l >= CAPSTONE) return CAPSTONE_OVERTIME
        return 10f - 5f * (l / LINE_END.toFloat())
    }

    /** Longest a wave lasts at 1x (spawn window plus overtime). */
    fun maxWaveSeconds(level: Int): Float = spawnSeconds(level) + overtimeSeconds(level)

    /** "16.0–26.0s": the shortest-to-longest a wave lasts at 1x (it ends early when the field is clear). */
    fun waveText(level: Int): String = "%.1f–%.1fs".format(spawnSeconds(level), maxWaveSeconds(level))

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
     * Research Bay tile text: the wave length now and after the next level, the level 150 capstone, then [progress]
     * (the running timer, the next level's time or "Complete").
     */
    fun tileStatus(save: SaveData, progress: String): String {
        val l = level(save)
        val timing = if (l >= MAX_LEVEL) waveText(l) else "${waveText(l)} → ${waveText(l + 1)}"
        val cap = if (l >= MAX_LEVEL) "Capstone reached: −2 s" else "L150 capstone: −2 s"
        return listOf(timing, cap, progress).filter { it.isNotBlank() }.joinToString("\n")
    }

    /** Research Bay row text: the current wave length, the next step and the capstone. */
    fun rowDescription(save: SaveData): String {
        val l = level(save)
        val now = waveText(l)
        return when {
            l >= MAX_LEVEL -> "Wave Tempo — waves last $now at 1x (complete). The level 150 capstone took a full 2 s off each wave."
            l == CAPSTONE - 1 -> "Wave Tempo — waves last $now at 1x. Level 150 capstone: a full −2 s jump to ${waveText(CAPSTONE)}."
            else -> "Wave Tempo — waves last $now at 1x; next level ${waveText(l + 1)}. Level 150 capstone: a full −2 s jump to ${waveText(CAPSTONE)}."
        }
    }
}
