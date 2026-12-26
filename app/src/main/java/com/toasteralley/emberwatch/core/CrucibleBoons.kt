package com.toasteralley.emberwatch.core

import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Crucible Boons: Emberwatch's in-run perk picks.
 *
 * Every [BASE_INTERVAL] waves (shortened by Wave Requirement Boon stacks, never below [MIN_INTERVAL]) a new
 * Crucible Boon choice becomes ready. The player picks one of [CrucibleBoonRun.choiceCount] offered boons
 * (2 by default, up to 4 with Crucible Boon Choices Research). Three categories:
 *  - Standard Boons: stack up to [STANDARD_STACK_CAP] times.
 *  - Trade-Off Boons: single pick, a strong gain paired with a real cost.
 *  - Ultimate Boons: single pick, offered only for ultimates the player owns.
 *
 * Everything here is per-run state held by [GameEngine] ([CrucibleBoonRun]); it resets with every new run and
 * lives as long as the run's engine does (pause, background play and Ghost Garrison all keep the same engine).
 * Permanent preferences (ban list, Auto-Pick toggle) live on [SaveData].
 *
 * Kept modular on purpose so Cinder Runes and Heirlooms can merge beside it: the only hooks are
 * [GameEngine] (run state, cadence, stat application, enemy-side effects), [TowerStats] via [applyToStats],
 * [SaveData] (two additive keys), and six Research Bay lines.
 */
enum class BoonCategory(val label: String) {
    STANDARD("Standard Boon"),
    TRADE_OFF("Trade-Off Boon"),
    ULTIMATE("Ultimate Boon"),
}

/** Every Crucible Boon. Enum names are used in the saved ban list and run snapshots; never rename. */
enum class CrucibleBoon(
    val category: BoonCategory,
    val label: String,
    /** Ultimate this Ultimate Boon boosts (null for Standard and Trade-Off Boons). */
    val ultimate: Ultimate? = null,
) {
    // ---------------------------------------------------------------- Standard Boons (stack up to 5x)
    WAVE_REQUIREMENT(BoonCategory.STANDARD, "Wave Requirement"),
    STRIKE(BoonCategory.STANDARD, "Strike"),
    HULL_INTEGRITY(BoonCategory.STANDARD, "Hull Integrity"),
    CORE_REPAIR(BoonCategory.STANDARD, "Core Repair"),
    DEFENSE(BoonCategory.STANDARD, "Defense %"),
    EMBERPLATE(BoonCategory.STANDARD, "Emberplate"),
    EMBER_GAIN(BoonCategory.STANDARD, "Ember Gain"),
    TRIBUTE(BoonCategory.STANDARD, "Tribute"),
    FREE_UPGRADE_CHANCE(BoonCategory.STANDARD, "Free Upgrade Chance"),
    STRIKE_RATE(BoonCategory.STANDARD, "Strike Rate"),
    INTEREST(BoonCategory.STANDARD, "Interest"),
    RICOCHET_TARGETS(BoonCategory.STANDARD, "Ricochet Targets"),

    // ---------------------------------------------------------------- Trade-Off Boons (single pick)
    TRADE_EMBER_SURGE(BoonCategory.TRADE_OFF, "Ember Surge"),
    TRADE_DULLED_BLADES(BoonCategory.TRADE_OFF, "Dulled Blades"),
    TRADE_FURNACE_MENDING(BoonCategory.TRADE_OFF, "Furnace Mending"),
    TRADE_SIEGE_FOCUS(BoonCategory.TRADE_OFF, "Siege Focus"),
    TRADE_RICH_SPOILS(BoonCategory.TRADE_OFF, "Rich Spoils"),
    TRADE_CLOSE_MARKSMEN(BoonCategory.TRADE_OFF, "Close Marksmen"),

    // ---------------------------------------------------------------- Ultimate Boons (single pick, owned ultimates)
    // Enum name ULT_EMBER_BOOST is kept: it is the saved ban / run-snapshot key, so existing saves keep this boon.
    ULT_EMBER_BOOST(BoonCategory.ULTIMATE, "Ember Tower Boon", Ultimate.GOLDEN_TOWER),
    ULT_EMBER_VORTEX(BoonCategory.ULTIMATE, "Ember Vortex Boon", Ultimate.BLACK_HOLE),
    ULT_INFERNO_RING(BoonCategory.ULTIMATE, "Inferno Ring Boon", Ultimate.DEATH_WAVE),
    ULT_ASHFALL(BoonCategory.ULTIMATE, "Ashfall Boon", Ultimate.CHRONO_FIELD),
    ULT_FIRECHAIN(BoonCategory.ULTIMATE, "Firechain Boon", Ultimate.CHAIN_LIGHTNING),
    ULT_MAGMA_POOL(BoonCategory.ULTIMATE, "Magma Pool Boon", Ultimate.POISON_SWAMP),
    ULT_REQUISITION(BoonCategory.ULTIMATE, "Requisition Boon", Ultimate.REQUISITION),
    ULT_HIVE(BoonCategory.ULTIMATE, "Hive Boon", Ultimate.HIVE),
    ULT_WATCHFIRE(BoonCategory.ULTIMATE, "Watchfire Boon", Ultimate.LIGHTHOUSE),
}

/** Research Bay lines for Crucible Boons. */
object CrucibleBoonResearch {
    val CHOICES: ResearchProject get() = ResearchProject.CRUCIBLE_BOON_CHOICES
    val STANDARD_BONUS: ResearchProject get() = ResearchProject.CRUCIBLE_STANDARD_BONUS
    val TRADE_OFF_MASTERY: ResearchProject get() = ResearchProject.CRUCIBLE_TRADE_OFF_MASTERY
    val FIRST_CHOICE: ResearchProject get() = ResearchProject.CRUCIBLE_FIRST_BOON
    val BAN: ResearchProject get() = ResearchProject.CRUCIBLE_BAN_BOONS
    val AUTO_PICK: ResearchProject get() = ResearchProject.CRUCIBLE_AUTO_PICK

    val ALL: List<ResearchProject> get() = listOf(CHOICES, STANDARD_BONUS, TRADE_OFF_MASTERY, FIRST_CHOICE, BAN, AUTO_PICK)

    const val CHOICES_MAX = 2
    const val STANDARD_BONUS_MAX = 25
    const val TRADE_OFF_MASTERY_MAX = 10
    const val BAN_MAX = 5

    fun isBoonLine(p: ResearchProject) = p in ALL

    /** Base Ember cost of researching level [level] -> [level] + 1. */
    fun emberCost(p: ResearchProject, level: Int): Double {
        val base = when (p) {
            CHOICES -> 2_000_000.0
            STANDARD_BONUS -> 250_000.0
            TRADE_OFF_MASTERY -> 500_000.0
            FIRST_CHOICE -> 1_500_000.0
            BAN -> 750_000.0
            else -> 1_000_000.0
        }
        return kotlin.math.floor(base * 1.6.pow(level.coerceAtLeast(0)))
    }

    /** Base duration of researching level [level] -> [level] + 1. */
    fun durationMs(p: ResearchProject, level: Int): Long {
        val hour = 3_600_000.0
        val base = when (p) {
            CHOICES -> 24.0
            STANDARD_BONUS -> 2.0
            TRADE_OFF_MASTERY -> 6.0
            FIRST_CHOICE -> 18.0
            BAN -> 8.0
            else -> 12.0
        }
        return (base * hour * 1.35.pow(level.coerceAtLeast(0))).toLong().coerceAtMost(7L * 24 * 3_600_000)
    }

    private fun Double.pow(e: Int) = Math.pow(this, e.toDouble())
    private fun Double.pow(e: Double) = Math.pow(this, e)
}

/**
 * Resolved effect of the active boons of one run, read by [GameEngine] for enemy-side and ultimate effects.
 * Tower-side effects are folded into [TowerStats] by [CrucibleBoons.applyToStats].
 */
data class CrucibleBoonEffects(
    /** All enemy strike damage (contact, shots, beams). */
    val enemyStrikeMult: Double = 1.0,
    /** Extra multiplier on ranged enemy strike damage. */
    val rangedStrikeMult: Double = 1.0,
    /** Multiplier on the ranged enemy standoff distance. */
    val rangedDistanceMult: Double = 1.0,
    /** Multiplier on enemy movement speed. */
    val enemySpeedMult: Double = 1.0,
    /** Multiplier on boss Hull (max health) at spawn. */
    val bossHpMult: Double = 1.0,
    val emberTowerDurationMult: Double = 1.0,
    val emberTowerBonusMult: Double = 1.0,
    val vortexRadiusMult: Double = 1.0,
    val vortexDamageMult: Double = 1.0,
    val infernoDamageMult: Double = 1.0,
    val ashfallSlowMult: Double = 1.0,
    val ashfallDamageMult: Double = 1.0,
    val firechainDamageMult: Double = 1.0,
    val firechainExtraTargets: Int = 0,
    val magmaCoverageBonus: Double = 0.0,
    val magmaDamageMult: Double = 1.0,
    val requisitionDurationMult: Double = 1.0,
    val requisitionSiphonMult: Double = 1.0,
    val hiveExtraDrones: Int = 0,
    val hiveDurationMult: Double = 1.0,
    val watchfireMultBonus: Double = 1.0,
    val watchfireAngleMult: Double = 1.0,
)

object CrucibleBoons {
    /** Waves between Crucible Boon choices with no Wave Requirement stacks. */
    const val BASE_INTERVAL = 200
    /** Shortest interval Wave Requirement stacks can reach. */
    const val MIN_INTERVAL = 50
    const val WAVE_REQUIREMENT_PER_STACK = 0.20
    const val STANDARD_STACK_CAP = 5
    const val DEFAULT_CHOICES = 2
    const val MAX_CHOICES = 4

    /** Standard Boon Bonus Research: +1% to every Standard Boon effect per level. */
    const val STANDARD_BONUS_PER_LEVEL = 0.01
    /** Trade-Off Boon Mastery: +3% to the gain and -3% off the cost per level. */
    const val TRADE_OFF_MASTERY_PER_LEVEL = 0.03

    // Standard Boon per-stack effects (before Standard Boon Bonus).
    const val STRIKE_PER_STACK = 0.15
    const val HULL_PER_STACK = 0.20
    const val CORE_REPAIR_PER_STACK = 0.40
    const val DEFENSE_PER_STACK = 0.04
    const val EMBERPLATE_PER_STACK = 0.15
    const val EMBER_GAIN_PER_STACK = 0.15
    const val TRIBUTE_PER_STACK = 0.15
    const val FREE_UPGRADE_PER_STACK = 0.05
    const val STRIKE_RATE_PER_STACK = 0.08
    const val INTEREST_PER_STACK = 0.15
    const val RICOCHET_PER_STACK = 1

    // Ultimate Boon effects.
    const val EMBER_TOWER_DURATION = 1.50
    const val EMBER_TOWER_BONUS = 1.25
    const val VORTEX_RADIUS = 1.30
    const val VORTEX_DAMAGE = 1.50
    const val INFERNO_DAMAGE = 1.50
    const val ASHFALL_SLOW = 1.25
    const val ASHFALL_DAMAGE = 1.30
    const val FIRECHAIN_DAMAGE = 1.40
    const val FIRECHAIN_EXTRA_TARGETS = 2
    const val MAGMA_COVERAGE_BONUS = 0.15
    const val MAGMA_DAMAGE = 1.50
    const val REQUISITION_DURATION = 1.50
    const val REQUISITION_SIPHON = 1.30
    const val HIVE_EXTRA_DRONES = 2
    const val HIVE_DURATION = 1.40
    const val WATCHFIRE_MULT = 1.25
    const val WATCHFIRE_ANGLE = 1.20

    /** Waves between boon choices with [waveRequirementStacks] stacks: 200, 160, 120, 80, then the floor of 50. */
    fun interval(waveRequirementStacks: Int): Int {
        val stacks = waveRequirementStacks.coerceIn(0, STANDARD_STACK_CAP)
        return (BASE_INTERVAL * (1.0 - WAVE_REQUIREMENT_PER_STACK * stacks)).roundToInt().coerceAtLeast(MIN_INTERVAL)
    }

    fun standardBonus(save: SaveData): Double =
        1.0 + STANDARD_BONUS_PER_LEVEL * save.level(CrucibleBoonResearch.STANDARD_BONUS).coerceIn(0, CrucibleBoonResearch.STANDARD_BONUS_MAX)

    fun tradeOffMastery(save: SaveData): Int =
        save.level(CrucibleBoonResearch.TRADE_OFF_MASTERY).coerceIn(0, CrucibleBoonResearch.TRADE_OFF_MASTERY_MAX)

    /** Trade-off gain multiplier (e.g. x1.80) improved by mastery: the bonus part grows 3% per level. */
    fun masteredGain(mult: Double, mastery: Int): Double = 1.0 + (mult - 1.0) * (1.0 + TRADE_OFF_MASTERY_PER_LEVEL * mastery)

    /** Trade-off cost fraction (e.g. 0.70) eased by mastery: 3% smaller per level. */
    fun masteredCost(fraction: Double, mastery: Int): Double = fraction * (1.0 - TRADE_OFF_MASTERY_PER_LEVEL * mastery)

    fun choiceCount(save: SaveData): Int =
        (DEFAULT_CHOICES + save.level(CrucibleBoonResearch.CHOICES).coerceIn(0, CrucibleBoonResearch.CHOICES_MAX)).coerceAtMost(MAX_CHOICES)

    fun banSlots(save: SaveData): Int = save.level(CrucibleBoonResearch.BAN).coerceIn(0, CrucibleBoonResearch.BAN_MAX)

    fun autoPickUnlocked(save: SaveData): Boolean = save.level(CrucibleBoonResearch.AUTO_PICK) > 0

    fun autoPickActive(save: SaveData): Boolean = autoPickUnlocked(save) && save.crucibleAutoPick

    fun firstChoiceUnlocked(save: SaveData): Boolean = save.level(CrucibleBoonResearch.FIRST_CHOICE) > 0

    /** Banned boons that still count (at most [banSlots]). */
    fun banned(save: SaveData): Set<CrucibleBoon> {
        val slots = banSlots(save)
        if (slots <= 0) return emptySet()
        return save.crucibleBans.mapNotNull { n -> CrucibleBoon.entries.firstOrNull { it.name == n } }.distinct().take(slots).toSet()
    }

    /** Bans or unbans [b]. Returns false when banning past the available ban slots. */
    fun setBanned(save: SaveData, b: CrucibleBoon, ban: Boolean): Boolean {
        if (!ban) { save.crucibleBans.remove(b.name); return true }
        if (b.name in save.crucibleBans) return true
        if (banned(save).size >= banSlots(save)) return false
        save.crucibleBans += b.name
        return true
    }

    private fun pct(x: Double): String = (x * 100).let { if (kotlin.math.abs(it - it.roundToInt()) < 0.05) it.roundToInt().toString() else "%.1f".format(it) } + "%"
    private fun mult(x: Double): String = "×" + ("%.2f".format(x)).trimEnd('0').trimEnd('.')

    /**
     * One-line effect description of [b] as it would apply with [stacksAfter] Standard stacks, for the choice cards.
     */
    fun describe(b: CrucibleBoon, save: SaveData, stacksAfter: Int = 1): String {
        val s = standardBonus(save)
        val m = tradeOffMastery(save)
        fun p(per: Double) = pct(per * s)
        return when (b) {
            CrucibleBoon.WAVE_REQUIREMENT -> "Crucible Boons arrive " + p(WAVE_REQUIREMENT_PER_STACK) + " sooner per stack (floor " + MIN_INTERVAL + " waves)"
            CrucibleBoon.STRIKE -> "Tower Strike +" + p(STRIKE_PER_STACK) + " per stack"
            CrucibleBoon.HULL_INTEGRITY -> "Hull Integrity +" + p(HULL_PER_STACK) + " per stack"
            CrucibleBoon.CORE_REPAIR -> "Core Repair +" + p(CORE_REPAIR_PER_STACK) + " per stack"
            CrucibleBoon.DEFENSE -> "Defense % +" + p(DEFENSE_PER_STACK) + " per stack"
            CrucibleBoon.EMBERPLATE -> "Emberplate +" + p(EMBERPLATE_PER_STACK) + " per stack"
            CrucibleBoon.EMBER_GAIN -> "Ember Gain +" + p(EMBER_GAIN_PER_STACK) + " per stack"
            CrucibleBoon.TRIBUTE -> "Tribute +" + p(TRIBUTE_PER_STACK) + " per stack"
            CrucibleBoon.FREE_UPGRADE_CHANCE -> "Free Upgrade Chance +" + p(FREE_UPGRADE_PER_STACK) + " per stack"
            CrucibleBoon.STRIKE_RATE -> "Strike Rate +" + p(STRIKE_RATE_PER_STACK) + " per stack (sustained cap 198/s)"
            CrucibleBoon.INTEREST -> "Interest +" + p(INTEREST_PER_STACK) + " per stack"
            CrucibleBoon.RICOCHET_TARGETS -> "Ricochet Targets +" + RICOCHET_PER_STACK + " per stack"

            CrucibleBoon.TRADE_EMBER_SURGE -> "Ember Gain " + mult(masteredGain(1.80, m)) + "  /  Hull Integrity -" + pct(masteredCost(0.70, m))
            CrucibleBoon.TRADE_DULLED_BLADES -> "Enemy Strike -" + pct(masteredGain(1.50, m) - 1.0) + "  /  Tower Strike -" + pct(masteredCost(0.50, m))
            CrucibleBoon.TRADE_FURNACE_MENDING -> "Core Repair " + mult(masteredGain(8.0, m)) + "  /  Hull Integrity -" + pct(masteredCost(0.60, m))
            CrucibleBoon.TRADE_SIEGE_FOCUS -> "Tower Strike " + mult(masteredGain(1.65, m)) + "  /  Boss HP " + mult(1.0 + masteredCost(7.0, m))
            CrucibleBoon.TRADE_RICH_SPOILS -> "Tribute " + mult(masteredGain(1.50, m)) + "  /  Enemy Speed +" + pct(masteredCost(0.40, m))
            CrucibleBoon.TRADE_CLOSE_MARKSMEN -> "Ranged Enemy Strike " + mult(1.0 + masteredCost(1.5, m)) + "  /  Ranged Distance -" + pct(masteredGain(1.40, m) - 1.0)

            CrucibleBoon.ULT_EMBER_BOOST -> "Ember Tower lasts " + pct(EMBER_TOWER_DURATION - 1) + " longer and its bonus is " + pct(EMBER_TOWER_BONUS - 1) + " stronger"
            CrucibleBoon.ULT_EMBER_VORTEX -> "Ember Vortex radius +" + pct(VORTEX_RADIUS - 1) + " and damage +" + pct(VORTEX_DAMAGE - 1)
            CrucibleBoon.ULT_INFERNO_RING -> "Inferno Ring damage +" + pct(INFERNO_DAMAGE - 1)
            CrucibleBoon.ULT_ASHFALL -> "Ashfall slow +" + pct(ASHFALL_SLOW - 1) + " and damage on enemies in the ash +" + pct(ASHFALL_DAMAGE - 1)
            CrucibleBoon.ULT_FIRECHAIN -> "Firechain damage +" + pct(FIRECHAIN_DAMAGE - 1) + " and +" + FIRECHAIN_EXTRA_TARGETS + " targets"
            CrucibleBoon.ULT_MAGMA_POOL -> "Magma Pool coverage +" + pct(MAGMA_COVERAGE_BONUS) + " of the field and damage +" + pct(MAGMA_DAMAGE - 1)
            CrucibleBoon.ULT_REQUISITION -> "Requisition lasts " + pct(REQUISITION_DURATION - 1) + " longer and siphons +" + pct(REQUISITION_SIPHON - 1) + " more cash"
            CrucibleBoon.ULT_HIVE -> "Hive +" + HIVE_EXTRA_DRONES + " drones and lasts " + pct(HIVE_DURATION - 1) + " longer"
            CrucibleBoon.ULT_WATCHFIRE -> "Watchfire damage multiplier +" + pct(WATCHFIRE_MULT - 1) + " and cone width +" + pct(WATCHFIRE_ANGLE - 1)
        }
    }

    /** Short stack / category tag for a card, e.g. "Standard Boon · 2/5". */
    fun tag(b: CrucibleBoon, stacksNow: Int): String = when (b.category) {
        BoonCategory.STANDARD -> b.category.label + " · " + stacksNow + "/" + STANDARD_STACK_CAP
        else -> b.category.label
    }

    /** Resolved effects of [run]'s active boons. */
    fun effects(run: CrucibleBoonRun, save: SaveData): CrucibleBoonEffects {
        val m = tradeOffMastery(save)
        var e = CrucibleBoonEffects()
        if (run.has(CrucibleBoon.TRADE_DULLED_BLADES)) e = e.copy(enemyStrikeMult = e.enemyStrikeMult * (2.0 - masteredGain(1.50, m)))
        if (run.has(CrucibleBoon.TRADE_SIEGE_FOCUS)) e = e.copy(bossHpMult = e.bossHpMult * (1.0 + masteredCost(7.0, m)))
        if (run.has(CrucibleBoon.TRADE_RICH_SPOILS)) e = e.copy(enemySpeedMult = e.enemySpeedMult * (1.0 + masteredCost(0.40, m)))
        if (run.has(CrucibleBoon.TRADE_CLOSE_MARKSMEN)) e = e.copy(
            rangedStrikeMult = e.rangedStrikeMult * (1.0 + masteredCost(1.5, m)),
            rangedDistanceMult = e.rangedDistanceMult * (2.0 - masteredGain(1.40, m)),
        )
        if (run.has(CrucibleBoon.ULT_EMBER_BOOST)) e = e.copy(emberTowerDurationMult = EMBER_TOWER_DURATION, emberTowerBonusMult = EMBER_TOWER_BONUS)
        if (run.has(CrucibleBoon.ULT_EMBER_VORTEX)) e = e.copy(vortexRadiusMult = VORTEX_RADIUS, vortexDamageMult = VORTEX_DAMAGE)
        if (run.has(CrucibleBoon.ULT_INFERNO_RING)) e = e.copy(infernoDamageMult = INFERNO_DAMAGE)
        if (run.has(CrucibleBoon.ULT_ASHFALL)) e = e.copy(ashfallSlowMult = ASHFALL_SLOW, ashfallDamageMult = ASHFALL_DAMAGE)
        if (run.has(CrucibleBoon.ULT_FIRECHAIN)) e = e.copy(firechainDamageMult = FIRECHAIN_DAMAGE, firechainExtraTargets = FIRECHAIN_EXTRA_TARGETS)
        if (run.has(CrucibleBoon.ULT_MAGMA_POOL)) e = e.copy(magmaCoverageBonus = MAGMA_COVERAGE_BONUS, magmaDamageMult = MAGMA_DAMAGE)
        if (run.has(CrucibleBoon.ULT_REQUISITION)) e = e.copy(requisitionDurationMult = REQUISITION_DURATION, requisitionSiphonMult = REQUISITION_SIPHON)
        if (run.has(CrucibleBoon.ULT_HIVE)) e = e.copy(hiveExtraDrones = HIVE_EXTRA_DRONES, hiveDurationMult = HIVE_DURATION)
        if (run.has(CrucibleBoon.ULT_WATCHFIRE)) e = e.copy(watchfireMultBonus = WATCHFIRE_MULT, watchfireAngleMult = WATCHFIRE_ANGLE)
        return e
    }

    /** Folds the tower-side boon effects of [run] into already resolved [base] stats. */
    fun applyToStats(base: TowerStats, run: CrucibleBoonRun, save: SaveData): TowerStats {
        if (run.picked.isEmpty()) return base
        val s = standardBonus(save)
        val m = tradeOffMastery(save)
        fun st(b: CrucibleBoon) = run.stacks(b)
        var damage = base.damage * (1.0 + STRIKE_PER_STACK * s * st(CrucibleBoon.STRIKE))
        var hull = base.maxHealth * (1.0 + HULL_PER_STACK * s * st(CrucibleBoon.HULL_INTEGRITY))
        var repair = base.regenPerSec * (1.0 + CORE_REPAIR_PER_STACK * s * st(CrucibleBoon.CORE_REPAIR))
        var ember = base.emberGain
        var tribute = base.tribute
        if (run.has(CrucibleBoon.TRADE_EMBER_SURGE)) {
            ember *= masteredGain(1.80, m)
            hull *= 1.0 - masteredCost(0.70, m)
        }
        if (run.has(CrucibleBoon.TRADE_DULLED_BLADES)) damage *= masteredCost(0.50, m)
        if (run.has(CrucibleBoon.TRADE_FURNACE_MENDING)) {
            repair *= masteredGain(8.0, m)
            hull *= 1.0 - masteredCost(0.60, m)
        }
        if (run.has(CrucibleBoon.TRADE_SIEGE_FOCUS)) damage *= masteredGain(1.65, m)
        if (run.has(CrucibleBoon.TRADE_RICH_SPOILS)) tribute *= masteredGain(1.50, m)
        ember *= 1.0 + EMBER_GAIN_PER_STACK * s * st(CrucibleBoon.EMBER_GAIN)
        tribute *= 1.0 + TRIBUTE_PER_STACK * s * st(CrucibleBoon.TRIBUTE)
        val interestMult = 1.0 + INTEREST_PER_STACK * s * st(CrucibleBoon.INTEREST)
        val freeAdd = FREE_UPGRADE_PER_STACK * s * st(CrucibleBoon.FREE_UPGRADE_CHANCE)
        val rate = StrikeRate.clampSustained(base.fireRate * (1.0 + STRIKE_RATE_PER_STACK * s * st(CrucibleBoon.STRIKE_RATE)))
        return base.copy(
            damage = damage,
            maxHealth = hull,
            regenPerSec = repair,
            defense = (base.defense + DEFENSE_PER_STACK * s * st(CrucibleBoon.DEFENSE)).coerceAtMost(EnhancementCaps.BARRIER),
            defenseAbs = base.defenseAbs * (1.0 + EMBERPLATE_PER_STACK * s * st(CrucibleBoon.EMBERPLATE)),
            emberGain = ember,
            tribute = tribute,
            interest = base.interest * interestMult,
            interestCapWaveCash = base.interestCapWaveCash * interestMult,
            freeChance = if (freeAdd > 0.0) base.freeChance.mapValues { (_, v) -> (v + freeAdd).coerceAtMost(EnhancementCaps.FREE_CHANCE) } else base.freeChance,
            fireRate = rate,
            bounces = base.bounces + RICOCHET_PER_STACK * st(CrucibleBoon.RICOCHET_TARGETS),
        )
    }
}

/**
 * Per-run Crucible Boon state. Owned by [GameEngine]; a new engine (new run) starts empty.
 */
class CrucibleBoonRun(private val save: SaveData, startWave: Int = 1) {
    private val stackMap = LinkedHashMap<CrucibleBoon, Int>()
    /** Boons picked this run, in pick order (Standard Boons repeat once per stack). */
    val picked: List<CrucibleBoon> get() = pickedList
    private val pickedList = ArrayList<CrucibleBoon>()

    /** Choices earned but not yet picked. */
    var pending: Int = 0; private set
    /** Wave at which the next choice is earned. */
    var nextChoiceWave: Int = CrucibleBoons.BASE_INTERVAL; private set
    /** The boons currently offered for the waiting choice (kept stable until picked). */
    var offer: List<CrucibleBoon> = emptyList(); private set
    /** Total choices picked this run. */
    var picksMade: Int = 0; private set
    private var firstChoiceGranted = false
    /** Wave threshold that earned the latest cadence choice (0 before the first). */
    private var lastEarnedWave = 0


    init {
        if (CrucibleBoons.firstChoiceUnlocked(save)) { pending++; firstChoiceGranted = true }
        // Debug starts past wave 1 earn the choices those waves would have earned.
        noteWave(startWave)
    }

    fun stacks(b: CrucibleBoon) = stackMap[b] ?: 0
    fun has(b: CrucibleBoon) = stacks(b) > 0
    val waveRequirementStacks: Int get() = stacks(CrucibleBoon.WAVE_REQUIREMENT)
    val interval: Int get() = CrucibleBoons.interval(waveRequirementStacks)
    val choiceCount: Int get() = CrucibleBoons.choiceCount(save)
    val ready: Boolean get() = pending > 0 && offer.isNotEmpty()

    /** Called whenever the run's wave changes (wave advance, Rift Leap, debug jump). */
    fun noteWave(wave: Int) {
        var guard = 0
        while (wave >= nextChoiceWave && guard++ < 1_000_000) {
            pending++
            lastEarnedWave = nextChoiceWave
            nextChoiceWave += interval
        }
    }

    /** True when [b] can still be offered. */
    fun eligible(b: CrucibleBoon, owns: (Ultimate) -> Boolean): Boolean {
        if (b in CrucibleBoons.banned(save)) return false
        return when (b.category) {
            BoonCategory.STANDARD -> stacks(b) < CrucibleBoons.STANDARD_STACK_CAP
            BoonCategory.TRADE_OFF -> !has(b)
            BoonCategory.ULTIMATE -> !has(b) && b.ultimate != null && owns(b.ultimate)
        }
    }

    fun pool(owns: (Ultimate) -> Boolean): List<CrucibleBoon> = CrucibleBoon.entries.filter { eligible(it, owns) }

    /**
     * Makes sure a waiting choice has an offer. With Auto-Pick on, picks for the player until nothing waits.
     * Returns the boons auto-picked.
     */
    fun refreshOffer(owns: (Ultimate) -> Boolean, rng: Random): List<CrucibleBoon> {
        val auto = ArrayList<CrucibleBoon>()
        if (offer.isNotEmpty() && offer.any { !eligible(it, owns) }) offer = emptyList()
        while (pending > 0) {
            if (offer.isEmpty()) {
                val pool = pool(owns).toMutableList()
                if (pool.isEmpty()) { pending = 0; break }
                pool.shuffle(rng)
                offer = pool.take(choiceCount)
            }
            if (!CrucibleBoons.autoPickActive(save)) break
            val pick = autoPickChoice(offer)
            if (!choose(pick, owns)) break
            auto += pick
        }
        if (pending == 0) offer = emptyList()
        return auto
    }

    /** Auto-Pick preference: Ultimate Boons, then Standard Boons, then Trade-Off Boons; ties keep offer order. */
    fun autoPickChoice(choices: List<CrucibleBoon>): CrucibleBoon =
        choices.minByOrNull { when (it.category) { BoonCategory.ULTIMATE -> 0; BoonCategory.STANDARD -> 1; BoonCategory.TRADE_OFF -> 2 } }
            ?: choices.first()

    /** Picks [b] from the current offer. Returns false if it is not offered. */
    fun choose(b: CrucibleBoon, owns: (Ultimate) -> Boolean): Boolean {
        if (pending <= 0 || b !in offer || !eligible(b, owns)) return false
        stackMap[b] = stacks(b) + 1
        pickedList += b
        picksMade++
        pending--
        offer = emptyList()
        if (b == CrucibleBoon.WAVE_REQUIREMENT) reschedule()
        return true
    }

    /** After a Wave Requirement stack, the next choice comes [interval] waves after the previous one. */
    private fun reschedule() {
        val candidate = lastEarnedWave + interval
        if (candidate < nextChoiceWave) nextChoiceWave = candidate
    }

    /** Active boons with stack counts, in first-pick order. */
    fun activeSummary(): List<Pair<CrucibleBoon, Int>> = stackMap.entries.map { it.key to it.value }

    /** Compact snapshot of this run's boon state (for any future run persistence). */
    fun encode(): String = listOf(
        "v1", pending.toString(), nextChoiceWave.toString(), picksMade.toString(), if (firstChoiceGranted) "1" else "0",
        offer.joinToString(",") { it.name },
        pickedList.joinToString(",") { it.name },
        lastEarnedWave.toString(),
    ).joinToString("|")

    fun restore(encoded: String) {
        val parts = encoded.split("|")
        if (parts.size < 8 || parts[0] != "v1") return
        fun boons(s: String) = s.split(",").mapNotNull { n -> CrucibleBoon.entries.firstOrNull { it.name == n } }
        pending = parts[1].toIntOrNull() ?: 0
        nextChoiceWave = parts[2].toIntOrNull() ?: CrucibleBoons.BASE_INTERVAL
        picksMade = parts[3].toIntOrNull() ?: 0
        firstChoiceGranted = parts[4] == "1"
        offer = boons(parts[5])
        pickedList.clear(); stackMap.clear()
        for (b in boons(parts[6])) { pickedList += b; stackMap[b] = stacks(b) + 1 }
        lastEarnedWave = parts[7].toIntOrNull() ?: 0
    }
}
