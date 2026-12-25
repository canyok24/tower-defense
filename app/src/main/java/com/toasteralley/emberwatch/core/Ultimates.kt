package com.toasteralley.emberwatch.core

import kotlin.math.pow
import kotlin.math.roundToLong

/** Display names kept in one place so a rename is a one-line change. */
object UltimateNames {
    const val LIGHTHOUSE = "Watchfire"
    const val TAB = "Ultimates"
}

/**
 * One upgradable Ultimate Weapon stat: value goes from [from] (level 0) to [to] (level [maxLevel]),
 * linearly or geometrically (damage multipliers). Stone cost of level L -> L+1 = costBase x costGrowth^L.
 */
data class UwStat(
    val label: String,
    val maxLevel: Int,
    val from: Double,
    val to: Double,
    val geometric: Boolean = false,
    val unit: String = "",
    val costBase: Double = 10.0,
    val costGrowth: Double = 1.16,
    /** Optional explicit per-level table (index = level, size maxLevel + 1); overrides the linear / geometric curve. */
    val table: DoubleArray? = null,
) {
    fun value(level: Int): Double {
        table?.let { return it[level.coerceIn(0, maxLevel)] }
        val t = level.coerceIn(0, maxLevel).toDouble() / maxLevel
        return if (geometric) from * (to / from).pow(t) else from + (to - from) * t
    }
    fun cost(level: Int): Long = (costBase * costGrowth.pow(level)).roundToLong()
    fun format(level: Int): String {
        val v = value(level)
        return when (unit) {
            "x" -> if (v < 100.0) "x%.2f".format(v).replace(Regex("\\.?0+$"), "") else "x" + NumberFormat.compact(v)
            "s" -> "%.1fs".format(v)
            "%" -> "%.0f%%".format(v * 100)
            "deg" -> "%.0f°".format(v)
            "r" -> "%.2f".format(v)
            else -> "%.0f".format(v)
        }
    }
}

/**
 * Magma Pool Damage multiplier, L0..L30 (custom three-phase curve, strictly rising):
 * L0-L4 strong early hook (9.70, 18.40, 31.20, 49.50, 74.80), L5-L22 steady climb to exactly 780.00 at L22,
 * L23-L30 exponential endgame rocket to exactly 8,364.77 at L30.
 */
internal val MAGMA_DAMAGE = doubleArrayOf(
    9.7, 18.4, 31.2, 49.5, 74.8, 85.21, 97.06, 110.56, 125.94, 143.46, 163.42, 186.15, 212.05, 241.55, 275.15, 313.42,
    357.02, 406.69, 463.27, 527.71, 601.12, 684.74, 780.0, 1049.28, 1411.51, 1898.8, 2554.31, 3436.13, 4622.36, 6218.12, 8364.77,
)

/**
 * The playable Ultimate Weapons (Mithril). Indices of [stats] are the upgradable stats: three for most weapons,
 * four for Magma Pool (Ember Multiplier) and Ashfall (Coverage). Old saves without a 4th-stat entry read it as level 0.
 * Two earlier UWs are retired: their enum/save keys remain for migration and refunds.
 * Damage multipliers are x tower damage (Enhancement already multiplies tower damage, so it multiplies UW damage too).
 */
enum class Ultimate(val label: String, val description: String, val stats: List<UwStat>, val plusLabel: String, val plusDescription: String) {
    GOLDEN_TOWER("Ember Boost", "Temporary Ember and cash multiplier",
        listOf(UwStat("Ember Multiplier", 30, 2.0, 15.0, unit = "x", costBase = 10.0),
            UwStat("Duration", 35, 10.0, 45.0, unit = "s", costBase = 8.0),
            UwStat("Cooldown", 20, 300.0, 100.0, unit = "s", costBase = 12.0, costGrowth = 1.2)),
        "Ember Boost+", "Every kill during the effect also pays +100% of its base Ember"),
    BLACK_HOLE("Ember Vortex", "Pulls enemies into a point and crushes them (x5 tower damage per second)",
        listOf(UwStat("Size", 23, 0.12, 0.35, unit = "r", costBase = 10.0),
            UwStat("Duration", 14, 6.0, 20.0, unit = "s", costBase = 10.0, costGrowth = 1.2),
            UwStat("Cooldown", 30, 200.0, 50.0, unit = "s", costBase = 12.0)),
        "Ember Vortex+", "Crushing damage x5 and bosses are pulled in too"),
    DEATH_WAVE("Inferno Ring", "A wave sweeps up the lane; each kill stores 25% of the victim's max HP into the wave",
        listOf(UwStat("Damage", 40, 3.0, 12_000.0, geometric = true, unit = "x", costBase = 10.0, costGrowth = 1.14),
            UwStat("Quantity", 4, 1.0, 5.0, costBase = 60.0, costGrowth = 2.0),
            UwStat("Cooldown", 18, 300.0, 120.0, unit = "s", costBase = 12.0, costGrowth = 1.22)),
        "Inferno Ring+", "Stored damage per kill x3"),
    LIGHTHOUSE(UltimateNames.LIGHTHOUSE, "A warm light from the tower that slowly sweeps a cone across the field. Enemies in the light take multiplied damage from every source.",
        listOf(UwStat("Damage", 30, 1.5, 5.0, geometric = true, unit = "x", costBase = 10.0, costGrowth = 1.17),
            UwStat("Angle", 33, 30.0, 120.0, unit = "deg", costBase = 8.0, costGrowth = 1.16),
            UwStat("Lights", 3, 1.0, 4.0, costBase = 100.0, costGrowth = 2.5)),
        "${UltimateNames.LIGHTHOUSE}+", "Each light's cone is 30° wider"),
    CHRONO_FIELD("Ashfall", "An ash-wind blanket drifts down over the field from the tower line, slowing every enemy inside the covered band (Coverage: 20% of the field at L0, 60% at L20, up to 85% with Ashfall Coverage Research)",
        listOf(UwStat("Duration", 15, 5.0, 20.0, unit = "s", costBase = 8.0, costGrowth = 1.2),
            UwStat("Slow", 25, 0.20, 0.70, unit = "%", costBase = 10.0),
            UwStat("Cooldown", 24, 180.0, 60.0, unit = "s", costBase = 10.0),
            UwStat("Coverage", 20, 0.20, 0.60, unit = "%", costBase = 10.0, costGrowth = 1.18)),
        "Ashfall+", "Enemies inside the covered band take +50% damage"),
    CHAIN_LIGHTNING("Firechain", "Tower hits have a chance to arc lightning through nearby enemies",
        listOf(UwStat("Damage", 40, 4.0, 6_000.0, geometric = true, unit = "x", costBase = 10.0, costGrowth = 1.14),
            UwStat("Quantity", 6, 2.0, 8.0, costBase = 40.0, costGrowth = 1.6),
            UwStat("Chance", 25, 0.05, 0.30, unit = "%", costBase = 12.0)),
        "Firechain+", "+10% chance and chain damage x2"),
    SMART_MISSILES("", "",
        listOf(UwStat("Damage", 40, 8.0, 8_000.0, geometric = true, unit = "x", costBase = 10.0, costGrowth = 1.14),
            UwStat("Quantity", 10, 2.0, 12.0, costBase = 20.0, costGrowth = 1.35),
            UwStat("Cooldown", 22, 30.0, 8.0, unit = "s", costBase = 10.0)),
        "", ""),
    INNER_LAND_MINES("", "",
        listOf(UwStat("Damage", 40, 8.0, 8_000.0, geometric = true, unit = "x", costBase = 10.0, costGrowth = 1.14),
            UwStat("Quantity", 6, 3.0, 9.0, costBase = 30.0, costGrowth = 1.5),
            UwStat("Cooldown", 30, 40.0, 10.0, unit = "s", costBase = 10.0)),
        "", ""),
    POISON_SWAMP("Magma Pool", "A molten lava blanket spreads up the field from the tower line (35% of the field at Damage L0, up to 85% at L30). Tower hits on enemies inside the lava deal multiplied damage (Damage x9.70 at L0 to x8,364.77 at L30). While the lava is on the field, mob kills pay +25% Tribute and Ember x the Ember Multiplier (x1.0 to x4.0)",
        listOf(UwStat("Damage", 30, 9.70, 8_364.77, unit = "x", costBase = 10.0, costGrowth = 1.17, table = MAGMA_DAMAGE),
            UwStat("Duration", 15, 5.0, 20.0, unit = "s", costBase = 10.0, costGrowth = 1.2),
            UwStat("Cooldown", 20, 120.0, 40.0, unit = "s", costBase = 10.0, costGrowth = 1.2),
            UwStat("Ember Multiplier", 30, 1.0, 4.0, unit = "x", costBase = 10.0)),
        "Magma Pool+", "Enemies inside the lava take +50% burn damage from tower hits"),
    REQUISITION("Requisition", "While active, siphons bonus cash from every mob death (cash x Cash Siphon)",
        listOf(UwStat("Cash Siphon", 30, 1.5, 12.0, unit = "x", costBase = 10.0),
            UwStat("Duration", 30, 30.0, 60.0, unit = "s", costBase = 8.0, costGrowth = 1.2),
            UwStat("Cooldown", 24, 300.0, 60.0, unit = "s", costBase = 12.0)),
        "Requisition+", "Every 10th mob death while active pays a burst of bonus cash equal to its siphoned cash"),
    HIVE("Hive", "While active, drones on the field shoot random non-boss mobs and turn them into friendly units that hunt and attack enemy mobs",
        listOf(UwStat("Drones", 18, 2.0, 20.0, costBase = 30.0, costGrowth = 1.35),
            UwStat("Duration", 30, 30.0, 60.0, unit = "s", costBase = 8.0, costGrowth = 1.2),
            UwStat("Cooldown", 24, 300.0, 60.0, unit = "s", costBase = 12.0)),
        "Hive+", "Each friendly unit explodes on its final hit for area splash damage");

    fun stat(i: Int) = stats[i]

    /** Retired 1.3.20: hidden from play and shops; enum/save keys remain so old saves load and refund. */
    val isRetired: Boolean get() = this == SMART_MISSILES || this == INNER_LAND_MINES

    companion object {
        /** Playable Ultimate Weapons, in enum order. Retired keys are omitted. */
        val active: List<Ultimate> = entries.filter { !it.isRetired }
        /** Unlock cost by SLOT ORDER (the nth UW you unlock costs UNLOCK_COSTS[n-1]); sums to 39,874 for all nine (1.3.68 ladder). */
        val UNLOCK_COSTS = longArrayOf(500, 1000, 1950, 3100, 4400, 5650, 6850, 7750, 8674)
        /** Ultimate Weapon Plus cost by how many Plus abilities you already own (any order). */
        val PLUS_COSTS = longArrayOf(500, 750, 1000, 1500, 2000, 2500, 3000, 3500, 4000)
        const val TICK_SECONDS = 0.5f
        const val MAX_LIGHTS = 4
        /** Watchfire+ widens each cone by this many degrees (capped at 360). */
        const val PLUS_ANGLE_BONUS = 30.0
        /** 1-based light count at Lights stat level [level] (L0 = 1, L3 = 4). */
        fun lightCount(level: Int): Int = LIGHTHOUSE.stat(2).value(level).toInt().coerceIn(1, MAX_LIGHTS)
    }
}

/** Mithril-side Ultimate Weapon logic over a [SaveData]. */
object Ultimates {
    fun isUnlocked(save: SaveData, u: Ultimate) = !u.isRetired && u.name in save.uwUnlockOrder
    fun unlockedCount(save: SaveData) = Ultimate.active.count { it.name in save.uwUnlockOrder }
    /** Mithril for the next unlock (by slot order), or null when every playable UW is unlocked. */
    fun nextUnlockCost(save: SaveData): Long? = Ultimate.UNLOCK_COSTS.getOrNull(unlockedCount(save))

    fun unlock(save: SaveData, u: Ultimate): Boolean {
        if (u.isRetired || isUnlocked(save, u)) return false
        val c = nextUnlockCost(save) ?: return false
        if (save.mithril < c) return false
        save.mithril -= c
        save.uwUnlockOrder += u.name
        save.lifetime.uwUnlocks++; save.lifetime.spendMithril(u, c)
        return true
    }

    /** Current Watchfire light count (0 if locked, otherwise 1..4). */
    fun lights(save: SaveData): Int =
        if (!isUnlocked(save, Ultimate.LIGHTHOUSE)) 0 else Ultimate.lightCount(level(save, Ultimate.LIGHTHOUSE, 2))

    /** Saved level of stat [stat] (0 when the save has no entry, e.g. a 4th stat added later), clamped to its cap. */
    fun level(save: SaveData, u: Ultimate, stat: Int) = (save.uwStats["${u.name}.$stat"] ?: 0).coerceIn(0, u.stat(stat).maxLevel)
    fun value(save: SaveData, u: Ultimate, stat: Int) = u.stat(stat).value(level(save, u, stat))

    fun canUpgrade(save: SaveData, u: Ultimate, stat: Int): Boolean {
        if (!isUnlocked(save, u)) return false
        val l = level(save, u, stat)
        return l < u.stat(stat).maxLevel && save.mithril >= u.stat(stat).cost(l)
    }

    fun upgrade(save: SaveData, u: Ultimate, stat: Int): Boolean {
        if (!canUpgrade(save, u, stat)) return false
        val l = level(save, u, stat)
        val price = u.stat(stat).cost(l)
        save.mithril -= price
        save.uwStats["${u.name}.$stat"] = l + 1
        save.lifetime.uwStatUpgrades++; LiveProgress.upgradesBought(save, 1); save.lifetime.spendMithril(u, price)
        save.lifetime.recordUwLevel(u.name, stat, l + 1)
        return true
    }

    /** Plus abilities unlock after every playable UW is unlocked. */
    fun plusAvailable(save: SaveData) = unlockedCount(save) >= Ultimate.active.size
    fun hasPlus(save: SaveData, u: Ultimate) = !u.isRetired && u.name in save.uwPlus
    fun plusCount(save: SaveData) = save.uwPlus.count { n -> Ultimate.entries.any { it.name == n && !it.isRetired } }
    fun nextPlusCost(save: SaveData): Long? = Ultimate.PLUS_COSTS.getOrNull(plusCount(save))

    fun buyPlus(save: SaveData, u: Ultimate): Boolean {
        if (u.isRetired || !plusAvailable(save) || hasPlus(save, u)) return false
        val c = nextPlusCost(save) ?: return false
        if (save.mithril < c) return false
        save.mithril -= c
        save.uwPlus += u.name
        save.lifetime.uwPlusBought++; save.lifetime.spendMithril(u, c)
        return true
    }

    /**
     * Watchfire stacking. An enemy inside [cones] lights takes [mult]^[cones]
     * (x1 when unlit). Result is finite (clamped).
     */
    fun watchfireMultiplier(mult: Double, cones: Int): Double {
        if (cones <= 0) return 1.0
        var r = 1.0
        repeat(cones.coerceAtLeast(0)) { r *= mult }
        return if (r.isNaN() || r.isInfinite()) MAX_MULT else r.coerceIn(1.0, MAX_MULT)
    }
    const val MAX_MULT = 1e300

    // ------------------------------------------------ Requisition / Hive timing (Mithril levels + Research Bay)
    /** Research Bay Requisition / Hive Duration Research: +5 s per level, +60 s at level 12. */
    const val RESEARCH_DURATION_PER_LEVEL = 5.0
    /** Research Bay Requisition / Hive Cooldown Research: -2 s per level, -20 s at level 10. */
    const val RESEARCH_COOLDOWN_PER_LEVEL = 2.0
    /** Hard ceilings after Research Bay bonuses: uptime up to 120 s, cooldown never below 40 s. */
    const val MAX_EFFECTIVE_DURATION = 120.0
    const val MIN_EFFECTIVE_COOLDOWN = 40.0
    /** Requisition+: every this many mob deaths while active pays a bonus burst. */
    const val REQUISITION_BURST_EVERY = 10
    const val HIVE_MIN_DRONES = 2
    const val HIVE_MAX_DRONES = 20

    fun isLongHaul(u: Ultimate) = u == Ultimate.REQUISITION || u == Ultimate.HIVE

    // ------------------------------------------------ Magma Pool / Ashfall Research Bay lines
    /** Magma Pool Cooldown Research: 15 levels, -2 s each (-30 s at 15), so a maxed 40 s Mithril Cooldown becomes 10 s. */
    const val MAGMA_COOLDOWN_RESEARCH_PER_LEVEL = 2.0
    const val MAGMA_MIN_COOLDOWN = 10.0
    /** While Magma Pool is on the field, mob kills pay +25% Tribute (cash). */
    const val MAGMA_TRIBUTE_BONUS = 1.25
    /** Magma Pool lava coverage: 35% of the field at Damage L0, rising evenly to 85% at Damage L30. */
    const val MAGMA_COVERAGE_MIN = 0.35
    const val MAGMA_COVERAGE_MAX = 0.85
    /** Ashfall Coverage Research: 10 levels, +2.5% of the field each (+25% at 10), so a maxed 60% Coverage becomes 85%. */
    const val ASHFALL_COVERAGE_RESEARCH_PER_LEVEL = 0.025
    const val ASHFALL_MAX_COVERAGE = 0.85

    /** Seconds between Magma Pool activations: the Mithril Cooldown minus Magma Pool Cooldown Research, never below 10 s. */
    fun magmaCooldown(save: SaveData): Double {
        val p = ResearchProject.MAGMA_COOLDOWN
        val cut = MAGMA_COOLDOWN_RESEARCH_PER_LEVEL * save.level(p).coerceIn(0, p.maxLevel)
        return (value(save, Ultimate.POISON_SWAMP, 2) - cut).coerceAtLeast(MAGMA_MIN_COOLDOWN)
    }

    /** Ember multiplier on mob kills while Magma Pool is on the field: x1.0 at L0, +0.1x per level, x4.0 at L30. */
    fun magmaEmberMultiplier(save: SaveData): Double = value(save, Ultimate.POISON_SWAMP, 3)

    /** Fraction of the field covered by Magma Pool's lava at Damage stat level [damageLevel]. */
    fun magmaCoverage(damageLevel: Int): Double {
        val max = Ultimate.POISON_SWAMP.stat(0).maxLevel
        return MAGMA_COVERAGE_MIN + (MAGMA_COVERAGE_MAX - MAGMA_COVERAGE_MIN) * damageLevel.coerceIn(0, max) / max
    }

    /** Fraction of the field covered by Ashfall: the Coverage stat (20% at L0 .. 60% at L20) plus Ashfall Coverage Research, capped at 85%. */
    fun ashfallCoverage(save: SaveData): Double {
        val p = ResearchProject.ASHFALL_COVERAGE
        val bonus = ASHFALL_COVERAGE_RESEARCH_PER_LEVEL * save.level(p).coerceIn(0, p.maxLevel)
        return (value(save, Ultimate.CHRONO_FIELD, 3) + bonus).coerceIn(0.0, ASHFALL_MAX_COVERAGE)
    }

    private fun durationResearch(u: Ultimate) = if (u == Ultimate.REQUISITION) ResearchProject.REQUISITION_DURATION else ResearchProject.HIVE_DURATION
    private fun cooldownResearch(u: Ultimate) = if (u == Ultimate.REQUISITION) ResearchProject.REQUISITION_COOLDOWN else ResearchProject.HIVE_COOLDOWN

    /** Seconds a Requisition / Hive activation lasts: the Duration stat plus Research Bay Duration Research, capped at 120 s. */
    fun effectiveDuration(save: SaveData, u: Ultimate): Double {
        if (!isLongHaul(u)) return value(save, u, if (u == Ultimate.CHRONO_FIELD || u == Ultimate.POISON_SWAMP) 0 else 1)
        val p = durationResearch(u)
        val bonus = RESEARCH_DURATION_PER_LEVEL * save.level(p).coerceIn(0, p.maxLevel)
        return (value(save, u, 1) + bonus).coerceIn(0.0, MAX_EFFECTIVE_DURATION)
    }

    /** Seconds between Requisition / Hive activations: the Cooldown stat minus Research Bay Cooldown Research, never below 40 s. */
    fun effectiveCooldown(save: SaveData, u: Ultimate): Double {
        if (!isLongHaul(u)) return value(save, u, 2)
        val p = cooldownResearch(u)
        val cut = RESEARCH_COOLDOWN_PER_LEVEL * save.level(p).coerceIn(0, p.maxLevel)
        return (value(save, u, 2) - cut).coerceAtLeast(MIN_EFFECTIVE_COOLDOWN)
    }

    /** Hive drones on the field at Drones stat level [level]: 2 at L0, +1 per level, 20 at L18. */
    fun hiveDrones(level: Int): Int = Math.round(Ultimate.HIVE.stat(0).value(level)).toInt().coerceIn(HIVE_MIN_DRONES, HIVE_MAX_DRONES)
}

/** Per-run Ultimate Weapon setup, read from the save once at run start. */
data class UltimateLoadout(
    val unlocked: Set<Ultimate>,
    val values: Map<Ultimate, DoubleArray>,
    val plus: Set<Ultimate>,
    /** Magma Pool cooldown in seconds after Magma Pool Cooldown Research (defaults to the Mithril Cooldown). */
    val magmaCooldown: Double = values[Ultimate.POISON_SWAMP]?.getOrNull(2) ?: Ultimate.POISON_SWAMP.stat(2).value(0),
    /** Ashfall covered fraction of the field including Ashfall Coverage Research (defaults to the Coverage stat). */
    val ashfallCoverage: Double = values[Ultimate.CHRONO_FIELD]?.getOrNull(3) ?: Ultimate.CHRONO_FIELD.stat(3).value(0),
    /** Magma Pool Damage stat level, which sets the lava coverage (35% at L0 .. 85% at L30). */
    val magmaDamageLevel: Int = 0,
) {
    fun has(u: Ultimate) = u in unlocked
    fun v(u: Ultimate, i: Int) = values[u]?.get(i) ?: u.stat(i).value(0)
    fun plus(u: Ultimate) = u in plus

    companion object {
        val NONE = UltimateLoadout(emptySet(), emptyMap(), emptySet())
        fun from(save: SaveData) = UltimateLoadout(
            Ultimate.active.filter { Ultimates.isUnlocked(save, it) }.toSet(),
            Ultimate.active.associateWith { u -> DoubleArray(u.stats.size) { Ultimates.value(save, u, it) } },
            Ultimate.active.filter { Ultimates.hasPlus(save, it) }.toSet(),
            magmaCooldown = Ultimates.magmaCooldown(save),
            ashfallCoverage = Ultimates.ashfallCoverage(save),
            magmaDamageLevel = Ultimates.level(save, Ultimate.POISON_SWAMP, 0),
        )
        /** Every playable UW unlocked at the given stat levels (tests / god-mode sims). */
        fun all(level: Int, plus: Boolean = false) = UltimateLoadout(
            Ultimate.active.toSet(),
            Ultimate.active.associateWith { u -> DoubleArray(u.stats.size) { u.stat(it).value(level) } },
            if (plus) Ultimate.active.toSet() else emptySet(),
        )
    }
}

/** Consumable Mithril packs (Play Billing, consumed via consumeAsync after granting). Product ids stay stones_*. */
data class StonePack(val id: String, val title: String, val mithril: Long, val listPrice: String)

object StonePacks {
    val SMALL = StonePack("stones_small", "Handful of Mithril", 50, "$0.99")
    val MEDIUM = StonePack("stones_medium", "Pouch of Mithril", 300, "$4.99")
    val LARGE = StonePack("stones_large", "Chest of Mithril", 1500, "$19.99")
    val ALL = listOf(SMALL, MEDIUM, LARGE)
    val IDS = ALL.map { it.id }
    fun byId(id: String) = ALL.firstOrNull { it.id == id }

    /**
     * Grants the Mithril for one purchase token exactly once (idempotent: replays, restarts and the
     * pending -> purchased transition can deliver the same token more than once). Returns Mithril granted.
     */
    fun grant(save: SaveData, purchaseToken: String, productIds: List<String>): Long {
        if (purchaseToken.isEmpty() || purchaseToken in save.processedStoneTokens) return 0
        val amount = productIds.sumOf { byId(it)?.mithril ?: 0L }
        if (amount <= 0) return 0
        save.processedStoneTokens += purchaseToken
        while (save.processedStoneTokens.size > MAX_TOKENS) save.processedStoneTokens.removeAt(0)
        save.mithril += amount
        save.lifetime.storePurchases++; save.lifetime.mithrilBought += amount
        return amount
    }
    const val MAX_TOKENS = 500
}
