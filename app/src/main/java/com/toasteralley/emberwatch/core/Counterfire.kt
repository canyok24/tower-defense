package com.toasteralley.emberwatch.core

/**
 * Counterfire (internal key THORNS) rules, user spec of Dec 18, 2026.
 *
 * Workshop curve: 0% at L0, +1.98% per Workshop level, exactly 99% at the final Workshop level (L50).
 * Research Bay levels keep adding +1.98% per level. Dec 20, 2026: Emberforge no longer multiplies
 * Counterfire, because it is a percentage of enemy max health.
 *
 * Non-boss enemies that hit the tower take Counterfire% of their own max health per hit
 * (99% at the final Workshop level, so a regular mob survives the first hit with 1% and dies on the second).
 *
 * Bosses take Counterfire on a 2.0 s tick while they touch the tower, as a share of boss max health:
 *  - 0% Counterfire -> 0%
 *  - up to 99%      -> Counterfire / 99 x 30%   (30% at 99%)
 *  - 99% to 100%    -> 30% to 31%               (31% at 100%)
 *  - 100% to 200%   -> 31% + (Counterfire - 100) / 100 x 9%   (40% at 200%)
 *  - 200% and above -> hard cap 40%
 */
object Counterfire {
    /** Counterfire at the final Workshop level (fraction). */
    const val WORKSHOP_MAX = 0.99
    /** Seconds between boss Counterfire ticks while a boss touches the tower. */
    const val BOSS_TICK_SECONDS = 2.0f
    const val BOSS_AT_WORKSHOP_MAX = 0.30
    const val BOSS_AT_100 = 0.31
    const val BOSS_CAP = 0.40
    const val BOSS_CAP_FROM = 2.0

    /** Workshop / Research Bay curve: [thorns] as a fraction at total level [l]. */
    fun curve(l: Int, maxLevel: Int): Double = if (l <= 0) 0.0 else WORKSHOP_MAX * l / maxLevel

    /** Boss Counterfire damage per 2 s tick, as a fraction of boss max health, for Counterfire [thorns] (fraction). */
    fun bossTickFraction(thorns: Double): Double {
        if (!(thorns > 0.0)) return 0.0
        if (thorns >= BOSS_CAP_FROM) return BOSS_CAP
        return when {
            thorns <= WORKSHOP_MAX -> thorns / WORKSHOP_MAX * BOSS_AT_WORKSHOP_MAX
            thorns <= 1.0 -> BOSS_AT_WORKSHOP_MAX + (thorns - WORKSHOP_MAX) / (1.0 - WORKSHOP_MAX) * (BOSS_AT_100 - BOSS_AT_WORKSHOP_MAX)
            else -> BOSS_AT_100 + (thorns - 1.0) / (BOSS_CAP_FROM - 1.0) * (BOSS_CAP - BOSS_AT_100)
        }.coerceAtMost(BOSS_CAP)
    }
}
