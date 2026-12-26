package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow

/**
 * The "Research" tab (Mastery research). Separate from the Research Bay (which keeps Instant Ember
 * and its other projects unchanged). It unlocks only once EVERY Assault, Shield and Ledger workshop
 * upgrade is at its max PERMANENT level, so it is an endgame sink:
 *  - costs Ember up front, escalating per level, finite at every level
 *  - real wall-clock durations (hours -> days), persisted, keep running while the app is closed
 *  - its own 2 slots (independent of Research Bay slots)
 * "Mastery" naming keeps it distinct from Research Bay's "Health Research".
 */
enum class ResearchCategory(val label: String) {
    ASSAULT("Assault Research"), SHIELD("Shield Research"), LEDGER("Vault Research")
}

enum class Mastery(
    val category: ResearchCategory,
    val label: String,
    val description: String,
    val maxLevel: Int,
    /** Effect per level (see [effect] for units). */
    val perLevel: Double,
    val bountyBase: Double, val bountyGrowth: Double,
    val baseHours: Double, val hoursGrowth: Double,
) {
    // ---------------------------------------------------------------- Assault Research
    DAMAGE_MASTERY(ResearchCategory.ASSAULT, "Strike Mastery",
        "+2% to how much each Strike level adds (per mastery level)", 50, 0.02, 1e15, 1.45, 4.0, 1.10),
    ATTACK_SPEED_MASTERY(ResearchCategory.ASSAULT, "Strike Rate Mastery",
        "+" + StrikeRate.pctText((StrikeRate.MASTERY_MAX - 1) / 30) + " Strike Rate per level (x" + StrikeRate.multText(StrikeRate.MASTERY_MAX) + " at level 30; sustained Strike Rate tops out at 198/s)", 30, 0.01, 8e14, 1.45, 4.0, 1.12),
    CRIT_CHANCE_MASTERY(ResearchCategory.ASSAULT, "Crit Chance Mastery",
        "+0.5% crit chance per level", 20, 0.005, 8e14, 1.50, 6.0, 1.12),
    CRIT_FACTOR_MASTERY(ResearchCategory.ASSAULT, "Crit Factor Mastery",
        "+2% critical bonus per level", 50, 0.02, 8e14, 1.45, 4.0, 1.10),
    SUPER_CRIT_MASTERY(ResearchCategory.ASSAULT, "Super Crit Mastery",
        "+2% super crit bonus per level (deeper super crits)", 50, 0.02, 2e15, 1.45, 6.0, 1.10),

    // ---------------------------------------------------------------- Shield Research
    HEALTH_MASTERY(ResearchCategory.SHIELD, "Health Mastery",
        "+2% to how much each Health level adds (per mastery level)", 50, 0.02, 1e15, 1.45, 4.0, 1.10),
    HEAL_MASTERY(ResearchCategory.SHIELD, "Heal Mastery",
        "+2% Heal per level (2.8% max health/s ceiling still applies)", 50, 0.02, 8e14, 1.45, 4.0, 1.10),
    BARRIER_MASTERY(ResearchCategory.SHIELD, "Barrier Mastery",
        "+0.2% Barrier per level, past the 75% workshop cap (hard cap 90%)", 25, 0.002, 1e15, 1.50, 6.0, 1.12),
    PLATING_MASTERY(ResearchCategory.SHIELD, "Emberplate Mastery",
        "+2% Emberplate per level", 50, 0.02, 8e14, 1.45, 4.0, 1.10),

    // ---------------------------------------------------------------- Ledger Research
    BOUNTY_GAIN_MASTERY(ResearchCategory.LEDGER, "Ember Gain Mastery",
        "+3% ALL Ember income per level (multiplies Ember Gain)", 50, 0.03, 1.5e15, 1.45, 6.0, 1.10),
    TRIBUTE_MASTERY(ResearchCategory.LEDGER, "Tribute Mastery",
        "+3% ALL cash income per level (multiplies Tribute)", 50, 0.03, 1e15, 1.45, 4.0, 1.10),
    INTEREST_MASTERY(ResearchCategory.LEDGER, "Interest Per Wave Mastery",
        "+0.1% interest per level past the 10% cap, and +5% interest ceiling per level", 20, 0.001, 1e15, 1.50, 6.0, 1.12),
    D_WAVE_MASTERY(ResearchCategory.LEDGER, "D-Wave Mastery",
        "Degraded enemies can drop +1 more wave per level", 10, 1.0, 3e15, 1.70, 12.0, 1.15);

    /**
     * Key this mastery is stored under in saves. Normally the enum name; D-Wave Mastery keeps its legacy key
     * "ENEMY_DEGRADE_MASTERY" so existing saves keep their levels after the 1.3.46 identifier rename.
     */
    val saveKey: String get() = if (this == D_WAVE_MASTERY) "ENEMY_DEGRADE_MASTERY" else name

    /** Ember to research level [level] -> [level]+1. Finite for every level <= maxLevel. */
    fun emberCost(level: Int): Double = floor(bountyBase * bountyGrowth.pow(level))

    /** Wall-clock duration of level [level] -> [level]+1: hours, growing to days, capped at 14 days. */
    fun durationMs(level: Int): Long =
        (baseHours * hoursGrowth.pow(level) * HOUR_MS).toLong().coerceAtMost(MAX_DURATION_MS)

    /** Total effect at [level]: fraction for %-style masteries, waves for D_WAVE_MASTERY. */
    fun effect(level: Int): Double =
        if (this == ATTACK_SPEED_MASTERY) StrikeRate.masteryBonus(level) else perLevel * level.coerceIn(0, maxLevel)

    fun format(level: Int): String = when (this) {
        D_WAVE_MASTERY -> "+${effect(level).toInt()} waves"
        CRIT_CHANCE_MASTERY, BARRIER_MASTERY, INTEREST_MASTERY -> "+%.1f%%".format(effect(level) * 100)
        else -> "+%.0f%%".format(effect(level) * 100)
    }

    companion object {
        /** Masteries renamed with Health / Heal: earlier saves stored HULL_INTEGRITY_MASTERY / CORE_REPAIR_MASTERY. */
        private val LEGACY_HEALTH_HEAL_KEYS = mapOf(
            "HULL_INTEGRITY_MASTERY" to HEALTH_MASTERY,
            "CORE_REPAIR_MASTERY" to HEAL_MASTERY,
        )

        /** Resolves a stored mastery key, including the keys used before the Health / Heal rename. */
        fun fromSaveKey(raw: String): Mastery? =
            entries.firstOrNull { it.saveKey == raw } ?: LEGACY_HEALTH_HEAL_KEYS[raw]

        const val HOUR_MS = 3_600_000L
        const val MAX_DURATION_MS = 14 * 24 * HOUR_MS
        fun of(c: ResearchCategory) = entries.filter { it.category == c }
    }
}

/** One running Mastery research. Times are wall-clock epoch millis (survive app close). */
data class ActiveMastery(val mastery: Mastery, val targetLevel: Int, val startMs: Long, val endMs: Long)

/** Research tab logic over a [SaveData]. Pure Kotlin; persistence is the caller's job. */
class MasteryLab(private val save: SaveData, private val clock: Clock = SystemClock) {
    companion object {
        const val SLOTS = 2

        fun maxedWorkshopCount(save: SaveData) = Upgrade.entries.count { save.level(it) >= it.maxLevel }
        val TOTAL_WORKSHOP = Upgrade.entries.size

        /** Unlocked when every Assault, Shield and Ledger upgrade is at its max permanent level. */
        fun isUnlocked(save: SaveData, debugUnlocked: Boolean = false) =
            debugUnlocked || maxedWorkshopCount(save) == TOTAL_WORKSHOP

        fun lockedText(save: SaveData) = "Max all Workshop upgrades: ${maxedWorkshopCount(save)}/$TOTAL_WORKSHOP"
    }

    sealed interface StartResult {
        data object Ok : StartResult
        data class Blocked(val reason: String) : StartResult
    }

    fun isActive(m: Mastery) = save.activeMastery.any { it.mastery == m }

    fun check(m: Mastery, debugUnlocked: Boolean = false): StartResult {
        val lvl = save.level(m)
        return when {
            !isUnlocked(save, debugUnlocked) -> StartResult.Blocked(lockedText(save))
            lvl >= m.maxLevel -> StartResult.Blocked("Maxed")
            isActive(m) -> StartResult.Blocked("In progress")
            save.activeMastery.size >= SLOTS -> StartResult.Blocked("All slots busy")
            save.ember < m.emberCost(lvl) -> StartResult.Blocked("Need Ember")
            else -> StartResult.Ok
        }
    }

    fun start(m: Mastery, debugUnlocked: Boolean = false): StartResult {
        val r = check(m, debugUnlocked)
        if (r != StartResult.Ok) return r
        val lvl = save.level(m)
        save.ember -= m.emberCost(lvl)
        save.lifetime.spendEmber(EmberSpend.MASTERY, m.emberCost(lvl))
        val now = clock.now()
        save.activeMastery += ActiveMastery(m, lvl + 1, now, now + (m.durationMs(lvl) / Runes.bonuses(save).researchSpeed).toLong().coerceAtLeast(1))
        return r
    }

    fun remainingMs(a: ActiveMastery) = (a.endMs - clock.now()).coerceAtLeast(0)

    /** Completes every finished timer (wall clock). Returns the masteries completed. */
    fun tick(): List<Mastery> {
        val now = clock.now()
        val done = save.activeMastery.filter { it.endMs <= now }
        done.forEach { finish(it) }
        return done.map { it.mastery }
    }

    /** Management override: finish all running Mastery research now. */
    fun completeAllNow(): List<Mastery> {
        val all = save.activeMastery.toList()
        all.forEach { finish(it) }
        return all.map { it.mastery }
    }

    private fun finish(a: ActiveMastery) {
        save.activeMastery.remove(a)
        save.lifetime.masteryLevels++
        save.masteries[a.mastery.saveKey] = maxOf(save.level(a.mastery), a.targetLevel).coerceAtMost(a.mastery.maxLevel)
    }
}
