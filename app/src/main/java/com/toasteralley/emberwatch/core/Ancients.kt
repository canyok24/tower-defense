package com.toasteralley.emberwatch.core

import kotlin.math.pow
import kotlin.math.roundToLong

/** Display names kept in one place so a rename is a one-line change. */
object AncientNames {
    const val LIGHTHOUSE = "Watchfire"
    const val TAB = "Ancients"
}

/**
 * One upgradable Ancient stat: value goes from [from] (level 0) to [to] (level [maxLevel]),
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
 * The playable Ancients (Mithril). Indices of [stats] are the upgradable stats: three for most weapons,
 * four for Magma Pool (Ember Multiplier) and Ashfall (Coverage). Old saves without a 4th-stat entry read it as level 0.
 * Two earlier Ancients are retired: their enum/save keys remain for migration and refunds.
 * Damage multipliers are x tower damage (Enhancement already multiplies tower damage, so it multiplies Ancient damage too).
 */
enum class Ancient(val label: String, val description: String, val stats: List<UwStat>, val plusLabel: String, val plusDescription: String) {
    EMBER_TOWER("Ember Tower", "For its Duration, every Ember and cash payout is multiplied by the Ember Multiplier: mob kills, Boss kills and wave rewards.\nOverlaps: Magma Pool and Requisition add their own kill bonuses on top, so running them together pays far more, and Ember Vortex or Inferno Ring kills made during the Duration count too.\nReaches: it multiplies after Ember Gain, Tribute and the stage reward bonus. The Ember goes to the Workshop, the Research Bay and The Forge; the cash buys upgrades during the run.",
        listOf(UwStat("Ember Multiplier", 30, 2.0, 15.0, unit = "x", costBase = 10.0),
            UwStat("Duration", 35, 10.0, 45.0, unit = "s", costBase = 8.0),
            UwStat("Cooldown", 20, 300.0, 100.0, unit = "s", costBase = 12.0, costGrowth = 1.2)),
        "Ember Tower+", "Every kill during the effect also pays +100% of its base Ember"),
    EMBER_VORTEX("Ember Vortex", "Opens on the mob closest to the tower, drags nearby enemies into one point and crushes them for x5 tower damage per second. Bosses are not pulled without Ember Vortex+, and a Centurion on its Unstoppable March takes the damage but is not moved.\nOverlaps: a packed group is ideal for Splash, Ricochet and Firechain, and Watchfire light or Slagmelt raises the crushing damage.\nReaches: damage grows with Strike and The Forge, plus the Rune of Incineration and Ancient Damage Heirlooms. Its kills pay normal Ember and Tribute.",
        listOf(UwStat("Size", 23, 0.12, 0.35, unit = "r", costBase = 10.0),
            UwStat("Duration", 14, 6.0, 20.0, unit = "s", costBase = 10.0, costGrowth = 1.2),
            UwStat("Cooldown", 30, 200.0, 50.0, unit = "s", costBase = 12.0)),
        "Ember Vortex+", "Crushing damage x5 and bosses are pulled in too"),
    INFERNO_RING("Inferno Ring", "Sends fire waves up the field from the tower. Each wave hits every enemy it passes, and every kill stores 25% of that mob's max HP into the wave, so it hits harder as it climbs. Quantity sets how many waves follow each other.\nOverlaps: weakening mobs first with Ember Vortex, Burn or Watchfire light gives more kills and a stronger wave.\nReaches: base damage grows with Strike and The Forge, plus the Rune of Incineration and Ancient Damage Heirlooms. Kills made during Ember Tower or Requisition pay their bonuses.",
        listOf(UwStat("Damage", 40, 3.0, 12_000.0, geometric = true, unit = "x", costBase = 10.0, costGrowth = 1.14),
            UwStat("Quantity", 4, 1.0, 5.0, costBase = 60.0, costGrowth = 2.0),
            UwStat("Cooldown", 18, 300.0, 120.0, unit = "s", costBase = 12.0, costGrowth = 1.22)),
        "Inferno Ring+", "Stored damage per kill x3"),
    LIGHTHOUSE(AncientNames.LIGHTHOUSE, "Always on. A warm light from the tower slowly sweeps a cone across the field, and enemies in the light take multiplied damage from every source.\nOverlaps: cones multiply each other, so two lights on one mob apply twice. The bonus covers tower shots, Burn, Satellites, Charges and all damaging Ancients.\nReaches: Watchfire Convergence in the Research Bay makes all four lights cover the whole field. The Watchfire Blessing adds multiplier and cone width, and faster kills bring in Ember and Tribute sooner.",
        listOf(UwStat("Damage", 30, 1.5, 3.0, geometric = true, unit = "x", costBase = 10.0, costGrowth = 1.17),
            UwStat("Angle", 33, 30.0, 120.0, unit = "deg", costBase = 8.0, costGrowth = 1.16),
            UwStat("Lights", 3, 1.0, 4.0, costBase = 100.0, costGrowth = 2.5)),
        "${AncientNames.LIGHTHOUSE}+", "Each light's cone is 30° wider"),
    ASHFALL("Ashfall", "An ash-wind blanket drifts over the field from the tower line and slows every enemy inside the covered band. Coverage is 20% of the field at L0, 60% at L20, and up to 85% with Ashfall Coverage Research.\nOverlaps: slowed mobs stay longer in Magma Pool lava, Watchfire light and your Strike Distance, and Repulse has more time to push them back. A Centurion on its Unstoppable March ignores the slow.\nReaches: fewer mobs reach the wall, which protects Health and Emberplate. The Ashfall Blessing adds slow and makes mobs in the ash take more damage.",
        listOf(UwStat("Duration", 15, 5.0, 20.0, unit = "s", costBase = 8.0, costGrowth = 1.2),
            UwStat("Slow", 25, 0.20, 0.70, unit = "%", costBase = 10.0),
            UwStat("Cooldown", 24, 180.0, 60.0, unit = "s", costBase = 10.0),
            UwStat("Coverage", 20, 0.20, 0.60, unit = "%", costBase = 10.0, costGrowth = 1.18)),
        "Ashfall+", "Enemies inside the covered band take +50% damage"),
    FIRECHAIN("Firechain", "Always on. Each tower hit has a chance to arc fire through nearby enemies, up to its Quantity, for a multiple of tower damage.\nOverlaps: every Chain Barrage target and every extra Firestorm shot rolls its own chance. Ricochet jumps do not start new arcs. Ember Vortex packs mobs so arcs always find a target.\nReaches: more Strike Rate means more arcs, and damage grows with Strike and The Forge, plus the Rune of Incineration and Ancient Damage Heirlooms. The Firechain Blessing adds damage and targets.",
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
    MAGMA_POOL("Magma Pool", "A molten lava blanket spreads up the field from the tower line: 35% of the field at Damage L0, up to 85% at L30. Tower hits on enemies inside the lava deal multiplied damage (x9.70 at L0 to x8,364.77 at L30). While the lava is out, mob kills pay +25% Tribute and Ember x the Ember Multiplier (x1.0 to x4.0).\nOverlaps: it boosts Strike, Chain Barrage, Firestorm and Ricochet hits. Ashfall holds mobs in the lava longer, and Ember Tower multiplies its kill payouts.\nReaches: the boosted hits also grow with The Forge, and the extra Ember goes to the Workshop and Research Bay. Magma Pool Cooldown Research cuts its Cooldown.",
        listOf(UwStat("Damage", 30, 9.70, 8_364.77, unit = "x", costBase = 10.0, costGrowth = 1.17, table = MAGMA_DAMAGE),
            UwStat("Duration", 15, 5.0, 20.0, unit = "s", costBase = 10.0, costGrowth = 1.2),
            UwStat("Cooldown", 20, 120.0, 40.0, unit = "s", costBase = 10.0, costGrowth = 1.2),
            UwStat("Ember Multiplier", 30, 1.0, 4.0, unit = "x", costBase = 10.0)),
        "Magma Pool+", "Enemies inside the lava take +50% burn damage from tower hits"),
    REQUISITION("Requisition", "While active, every mob death pays its cash multiplied by the Cash Siphon.\nOverlaps: it works on kills from any source and builds on Ember Tower's cash multiplier and Magma Pool's Tribute bonus. Fast group kills from Ember Vortex, Inferno Ring or Firechain get the most out of its Duration.\nReaches: it starts from Tribute, so Vault upgrades and the Tribute Blessing raise it. The cash buys upgrades during the run and feeds Interest Per Wave. Requisition Research in the Research Bay adds Duration and cuts Cooldown.",
        listOf(UwStat("Cash Siphon", 30, 1.5, 12.0, unit = "x", costBase = 10.0),
            UwStat("Duration", 30, 30.0, 60.0, unit = "s", costBase = 8.0, costGrowth = 1.2),
            UwStat("Cooldown", 24, 300.0, 60.0, unit = "s", costBase = 12.0)),
        "Requisition+", "Every 10th mob death while active pays a burst of bonus cash equal to its siphoned cash"),
    HIVE("Hive", "While active, drones on the field shoot random non-boss mobs and turn them into friendly units. Each unit hunts enemy mobs and lands 4 hits for x3 tower damage before it burns out.\nOverlaps: a converted mob leaves the enemy side alive, so it pays no kill reward itself, but mobs your units kill pay in full, with Ember Tower, Magma Pool and Requisition bonuses. Watchfire light raises the units' damage.\nReaches: unit damage grows with Strike and The Forge. Hive Research in the Research Bay adds Duration and cuts Cooldown, and the Hive Blessing adds drones.",
        listOf(UwStat("Drones", 18, 2.0, 20.0, costBase = 30.0, costGrowth = 1.35),
            UwStat("Duration", 30, 30.0, 60.0, unit = "s", costBase = 8.0, costGrowth = 1.2),
            UwStat("Cooldown", 24, 300.0, 60.0, unit = "s", costBase = 12.0)),
        "Hive+", "Each friendly unit explodes on its final hit for area splash damage");

    fun stat(i: Int) = stats[i]

    /** Retired 1.3.20: hidden from play and shops; enum/save keys remain so old saves load and refund. */
    val isRetired: Boolean get() = this == SMART_MISSILES || this == INNER_LAND_MINES

    companion object {
        /** Playable Ancients, in enum order. Retired keys are omitted. */
        val active: List<Ancient> = entries.filter { !it.isRetired }
        /** Unlock cost by SLOT ORDER (the nth Ancient you unlock costs UNLOCK_COSTS[n-1]); sums to 39,874 for all nine (1.3.68 ladder). */
        val UNLOCK_COSTS = longArrayOf(500, 1000, 1950, 3100, 4400, 5650, 6850, 7750, 8674)
        /** Ancient Plus cost by how many Plus abilities you already own (any order). */
        val PLUS_COSTS = longArrayOf(500, 750, 1000, 1500, 2000, 2500, 3000, 3500, 4000)
        const val TICK_SECONDS = 0.5f
        const val MAX_LIGHTS = 4
        /** Watchfire+ widens each cone by this many degrees (capped at 360). */
        const val PLUS_ANGLE_BONUS = 30.0
        /** 1-based light count at Lights stat level [level] (L0 = 1, L3 = 4). */
        fun lightCount(level: Int): Int = LIGHTHOUSE.stat(2).value(level).toInt().coerceIn(1, MAX_LIGHTS)
    }
}

/** Mithril-side Ancient logic over a [SaveData]. */
object Ancients {
    fun isUnlocked(save: SaveData, u: Ancient) = !u.isRetired && u.name in save.uwUnlockOrder
    fun unlockedCount(save: SaveData) = Ancient.active.count { it.name in save.uwUnlockOrder }
    /** Mithril for the next unlock (by slot order), or null when every playable Ancient is unlocked. */
    fun nextUnlockCost(save: SaveData): Long? = Ancient.UNLOCK_COSTS.getOrNull(unlockedCount(save))

    fun unlock(save: SaveData, u: Ancient): Boolean {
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
        if (!isUnlocked(save, Ancient.LIGHTHOUSE)) 0 else Ancient.lightCount(level(save, Ancient.LIGHTHOUSE, 2))

    /** Saved level of stat [stat] (0 when the save has no entry, e.g. a 4th stat added later), clamped to its cap. */
    fun level(save: SaveData, u: Ancient, stat: Int) = (save.uwStats["${u.name}.$stat"] ?: 0).coerceIn(0, u.stat(stat).maxLevel)
    fun value(save: SaveData, u: Ancient, stat: Int) = u.stat(stat).value(level(save, u, stat))

    fun canUpgrade(save: SaveData, u: Ancient, stat: Int): Boolean {
        if (!isUnlocked(save, u)) return false
        val l = level(save, u, stat)
        return l < u.stat(stat).maxLevel && save.mithril >= u.stat(stat).cost(l)
    }

    fun upgrade(save: SaveData, u: Ancient, stat: Int): Boolean {
        if (!canUpgrade(save, u, stat)) return false
        val l = level(save, u, stat)
        val price = u.stat(stat).cost(l)
        save.mithril -= price
        save.uwStats["${u.name}.$stat"] = l + 1
        save.lifetime.uwStatUpgrades++; LiveProgress.upgradesBought(save, 1); save.lifetime.spendMithril(u, price)
        save.lifetime.recordUwLevel(u.name, stat, l + 1)
        return true
    }

    /** Plus abilities unlock after every playable Ancient is unlocked. */
    fun plusAvailable(save: SaveData) = unlockedCount(save) >= Ancient.active.size
    fun hasPlus(save: SaveData, u: Ancient) = !u.isRetired && u.name in save.uwPlus
    fun plusCount(save: SaveData) = save.uwPlus.count { n -> Ancient.entries.any { it.name == n && !it.isRetired } }
    fun nextPlusCost(save: SaveData): Long? = Ancient.PLUS_COSTS.getOrNull(plusCount(save))

    fun buyPlus(save: SaveData, u: Ancient): Boolean {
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

    fun isLongHaul(u: Ancient) = u == Ancient.REQUISITION || u == Ancient.HIVE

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
        return (value(save, Ancient.MAGMA_POOL, 2) - cut).coerceAtLeast(MAGMA_MIN_COOLDOWN)
    }

    /** Ember multiplier on mob kills while Magma Pool is on the field: x1.0 at L0, +0.1x per level, x4.0 at L30. */
    fun magmaEmberMultiplier(save: SaveData): Double = value(save, Ancient.MAGMA_POOL, 3)

    /** Fraction of the field covered by Magma Pool's lava at Damage stat level [damageLevel]. */
    fun magmaCoverage(damageLevel: Int): Double {
        val max = Ancient.MAGMA_POOL.stat(0).maxLevel
        return MAGMA_COVERAGE_MIN + (MAGMA_COVERAGE_MAX - MAGMA_COVERAGE_MIN) * damageLevel.coerceIn(0, max) / max
    }

    /** Fraction of the field covered by Ashfall: the Coverage stat (20% at L0 .. 60% at L20) plus Ashfall Coverage Research, capped at 85%. */
    fun ashfallCoverage(save: SaveData): Double {
        val p = ResearchProject.ASHFALL_COVERAGE
        val bonus = ASHFALL_COVERAGE_RESEARCH_PER_LEVEL * save.level(p).coerceIn(0, p.maxLevel)
        return (value(save, Ancient.ASHFALL, 3) + bonus).coerceIn(0.0, ASHFALL_MAX_COVERAGE)
    }

    private fun durationResearch(u: Ancient) = if (u == Ancient.REQUISITION) ResearchProject.REQUISITION_DURATION else ResearchProject.HIVE_DURATION
    private fun cooldownResearch(u: Ancient) = if (u == Ancient.REQUISITION) ResearchProject.REQUISITION_COOLDOWN else ResearchProject.HIVE_COOLDOWN

    /** Seconds a Requisition / Hive activation lasts: the Duration stat plus Research Bay Duration Research, capped at 120 s. */
    fun effectiveDuration(save: SaveData, u: Ancient): Double {
        if (!isLongHaul(u)) return value(save, u, if (u == Ancient.ASHFALL || u == Ancient.MAGMA_POOL) 0 else 1)
        val p = durationResearch(u)
        val bonus = RESEARCH_DURATION_PER_LEVEL * save.level(p).coerceIn(0, p.maxLevel)
        return (value(save, u, 1) + bonus).coerceIn(0.0, MAX_EFFECTIVE_DURATION)
    }

    /** Seconds between Requisition / Hive activations: the Cooldown stat minus Research Bay Cooldown Research, never below 40 s. */
    fun effectiveCooldown(save: SaveData, u: Ancient): Double {
        if (!isLongHaul(u)) return value(save, u, 2)
        val p = cooldownResearch(u)
        val cut = RESEARCH_COOLDOWN_PER_LEVEL * save.level(p).coerceIn(0, p.maxLevel)
        return (value(save, u, 2) - cut).coerceAtLeast(MIN_EFFECTIVE_COOLDOWN)
    }

    /** Hive drones on the field at Drones stat level [level]: 2 at L0, +1 per level, 20 at L18. */
    fun hiveDrones(level: Int): Int = Math.round(Ancient.HIVE.stat(0).value(level)).toInt().coerceIn(HIVE_MIN_DRONES, HIVE_MAX_DRONES)
}

/** Per-run Ancient setup, read from the save once at run start. */
data class AncientLoadout(
    val unlocked: Set<Ancient>,
    val values: Map<Ancient, DoubleArray>,
    val plus: Set<Ancient>,
    /** Magma Pool cooldown in seconds after Magma Pool Cooldown Research (defaults to the Mithril Cooldown). */
    val magmaCooldown: Double = values[Ancient.MAGMA_POOL]?.getOrNull(2) ?: Ancient.MAGMA_POOL.stat(2).value(0),
    /** Ashfall covered fraction of the field including Ashfall Coverage Research (defaults to the Coverage stat). */
    val ashfallCoverage: Double = values[Ancient.ASHFALL]?.getOrNull(3) ?: Ancient.ASHFALL.stat(3).value(0),
    /** Magma Pool Damage stat level, which sets the lava coverage (35% at L0 .. 85% at L30). */
    val magmaDamageLevel: Int = 0,
) {
    fun has(u: Ancient) = u in unlocked
    fun v(u: Ancient, i: Int) = values[u]?.get(i) ?: u.stat(i).value(0)
    fun plus(u: Ancient) = u in plus

    companion object {
        val NONE = AncientLoadout(emptySet(), emptyMap(), emptySet())
        fun from(save: SaveData) = AncientLoadout(
            Ancient.active.filter { Ancients.isUnlocked(save, it) }.toSet(),
            Ancient.active.associateWith { u -> DoubleArray(u.stats.size) { Ancients.value(save, u, it) } },
            Ancient.active.filter { Ancients.hasPlus(save, it) }.toSet(),
            magmaCooldown = Ancients.magmaCooldown(save),
            ashfallCoverage = Ancients.ashfallCoverage(save),
            magmaDamageLevel = Ancients.level(save, Ancient.MAGMA_POOL, 0),
        )
        /** Every playable Ancient unlocked at the given stat levels (tests / god-mode sims). */
        fun all(level: Int, plus: Boolean = false) = AncientLoadout(
            Ancient.active.toSet(),
            Ancient.active.associateWith { u -> DoubleArray(u.stats.size) { u.stat(it).value(level) } },
            if (plus) Ancient.active.toSet() else emptySet(),
        )
    }
}

/** Consumable Mithril Crate (Play Billing, consumed via consumeAsync after granting). Each crate grants Mithril plus bonus Diamonds. */
data class StonePack(val id: String, val title: String, val mithril: Long, val listPrice: String, val bonusDiamonds: Long = 0)

/** Result of granting one Mithril Crate purchase token. Both are 0 when nothing was granted. */
data class CrateGrant(val mithril: Long, val diamonds: Long) {
    val granted: Boolean get() = mithril > 0 || diamonds > 0
}

/**
 * The five Mithril Crates sold in the Store (locked pricing):
 * Crate 1 $9.99 = 75 Mithril + 250 Diamonds, Crate 2 $19.99 = 160 + 550, Crate 3 $29.99 = 250 + 850,
 * Crate 4 $59.99 = 625 + 1,250, Crate 5 $99.99 = 1,100 + 1,750.
 */
object StonePacks {
    val CRATE_1 = StonePack("mithril_crate_1", "Crate 1", 75, "$9.99", 250)
    val CRATE_2 = StonePack("mithril_crate_2", "Crate 2", 160, "$19.99", 550)
    val CRATE_3 = StonePack("mithril_crate_3", "Crate 3", 250, "$29.99", 850)
    val CRATE_4 = StonePack("mithril_crate_4", "Crate 4", 625, "$59.99", 1_250)
    val CRATE_5 = StonePack("mithril_crate_5", "Crate 5", 1_100, "$99.99", 1_750)
    /** Crates shown in the Store, in order. */
    val ALL = listOf(CRATE_1, CRATE_2, CRATE_3, CRATE_4, CRATE_5)

    /**
     * Retired Mithril packs (no longer sold or shown). Kept grantable so a purchase made before the crate
     * change that was never consumed still delivers its Mithril and gets consumed instead of sticking.
     */
    val LEGACY = listOf(
        StonePack("stones_small", "Handful of Mithril", 50, "$0.99"),
        StonePack("stones_medium", "Pouch of Mithril", 300, "$4.99"),
        StonePack("stones_large", "Chest of Mithril", 1500, "$19.99"),
    )
    /** Every consumable Mithril product id Billing recognizes (crates + retired packs). */
    val IDS = (ALL + LEGACY).map { it.id }
    fun byId(id: String) = (ALL + LEGACY).firstOrNull { it.id == id }

    /**
     * Grants the Mithril and bonus Diamonds for one purchase token exactly once (idempotent: replays, restarts and the
     * pending -> purchased transition can deliver the same token more than once). Both currencies are credited under
     * the same token check, so neither can be granted twice or without the other. Returns Mithril granted.
     */
    fun grant(save: SaveData, purchaseToken: String, productIds: List<String>): Long =
        grantCrate(save, purchaseToken, productIds).mithril

    /** Same as [grant], returning both the Mithril and the bonus Diamonds granted. */
    fun grantCrate(save: SaveData, purchaseToken: String, productIds: List<String>): CrateGrant {
        if (purchaseToken.isEmpty() || purchaseToken in save.processedStoneTokens) return CrateGrant(0, 0)
        val packs = productIds.mapNotNull { byId(it) }
        val amount = packs.sumOf { it.mithril }
        val diamonds = packs.sumOf { it.bonusDiamonds }
        if (amount <= 0 && diamonds <= 0) return CrateGrant(0, 0)
        save.processedStoneTokens += purchaseToken
        while (save.processedStoneTokens.size > MAX_TOKENS) save.processedStoneTokens.removeAt(0)
        save.mithril += amount
        save.diamonds += diamonds
        save.lifetime.storePurchases++; save.lifetime.mithrilBought += amount; save.lifetime.diamondsBought += diamonds
        return CrateGrant(amount, diamonds)
    }
    const val MAX_TOKENS = 500
}

/**
 * Save compatibility for the Ancients. Saves written before the internal rename stored the seven
 * earlier enum names; [canonicalName] maps each earlier name onto the current one so unlocked
 * Ancients, stat levels, Plus abilities, paused-run cooldowns and the level history all survive.
 */
object AncientSaveKeys {
    /** Earlier saved enum names -> current enum names. */
    val LEGACY_NAMES: Map<String, String> = mapOf(
        "GOLDEN_TOWER" to "EMBER_TOWER",
        "BLACK_HOLE" to "EMBER_VORTEX",
        "DEATH_WAVE" to "INFERNO_RING",
        "SPOTLIGHT" to "LIGHTHOUSE",
        "CHRONO_FIELD" to "ASHFALL",
        "CHAIN_LIGHTNING" to "FIRECHAIN",
        "POISON_SWAMP" to "MAGMA_POOL",
    )

    /** Earlier bottom-bar panel key stored in "bulkTiers". */
    const val LEGACY_BULK_PANEL = "ULTIMATES"

    fun canonicalName(raw: String): String = LEGACY_NAMES[raw] ?: raw

    /** Stat keys are "<ANCIENT>.<statIndex>". */
    fun canonicalStatKey(raw: String): String {
        val dot = raw.indexOf('.')
        if (dot < 0) return canonicalName(raw)
        return canonicalName(raw.substring(0, dot)) + raw.substring(dot)
    }

    fun fromSavedName(raw: String): Ancient? {
        val name = canonicalName(raw)
        return Ancient.entries.firstOrNull { it.name == name }
    }

    /** Rewrites earlier names in [save] to the current ones. Idempotent. */
    fun normalize(save: SaveData) {
        val order = save.uwUnlockOrder.map { canonicalName(it) }.distinct()
        save.uwUnlockOrder.clear()
        save.uwUnlockOrder.addAll(order)

        val stats = LinkedHashMap<String, Int>()
        for ((k, v) in save.uwStats) {
            val nk = canonicalStatKey(k)
            stats[nk] = maxOf(stats[nk] ?: Int.MIN_VALUE, v)
        }
        save.uwStats.clear()
        save.uwStats.putAll(stats)

        val plus = save.uwPlus.map { canonicalName(it) }.distinct()
        save.uwPlus.clear()
        save.uwPlus.addAll(plus)

        save.bulkTiers.remove(LEGACY_BULK_PANEL)?.let { tier ->
            if (BulkPanel.ANCIENTS.name !in save.bulkTiers) save.bulkTiers[BulkPanel.ANCIENTS.name] = tier
        }

        for (e in save.lifetime.uwLevelHistory) e.uw = canonicalName(e.uw)
    }
}
