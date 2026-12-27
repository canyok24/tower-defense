package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow

/** The three Workshop tabs (also the three tabs of the in-run upgrade panel). */
enum class WorkshopTab(val label: String) { ASSAULT("ASSAULT"), SHIELD("SHIELD"), LEDGER("VAULT") }

/**
 * THE Workshop data table. Every upgrade has:
 *  - a BOUNTY cost curve for permanent levels (bought between runs): bountyBase x bountyGrowth^permanentLevel
 *  - a CASH cost curve for in-run levels (reset each run):      cashBase x cashGrowth^runLevel
 *  - one max level shared by both (permanent + in-run <= maxLevel)
 *  - a gate (best wave reached) before it can be bought either way
 *  - effect formulas below, evaluated at the TOTAL level (permanent + in-run)
 *
 * Max levels keep every cost finite. Damage (max 10,000) uses 25 x 1.14^L bounty exactly up to L5000
 * (~1e286), then x1.008 per level (~1e303 at L10000); its cash curve 15 x 1.16^L softens to x1.03
 * from L2500 (1.16^L alone would overflow a double near L4760).
 * Dec 19, 2026: every Workshop upgrade's Ember price is one tenth of its original curve through L150 (at least
 * 1 Ember, and raised by 1 per level where the tenth would otherwise repeat), blends back between L151 and L299,
 * and matches the original curve exactly from L300 on (see earlyEmberDiscount). In-run Cash prices are unchanged.
 * Dec 26, 2026: that early-game discount now applies only to Shield tab upgrades (health and defense). Assault and
 * Vault upgrades pay their original Ember price at every level.
 * Fire Rate costs soften after L300.
 * Ember Gain softens after L200 (the old base cap plus a full Research Bay line).
 */
enum class Upgrade(
    val tab: WorkshopTab,
    val label: String,
    val description: String,
    val maxLevel: Int,
    val bountyBase: Double, val bountyGrowth: Double,
    val cashBase: Double, val cashGrowth: Double,
    val gateWave: Int = 0,
    /** Above these levels the curve continues with a softer growth so costs stay finite to max level. */
    val bountySoftFrom: Int = Int.MAX_VALUE, val bountySoftGrowth: Double = bountyGrowth,
    val cashSoftFrom: Int = Int.MAX_VALUE, val cashSoftGrowth: Double = cashGrowth,
    /** Hidden from the Workshop shop (panels, screen, in-run bar). Levels still load and apply. */
    val retired: Boolean = false,
    /**
     * No level cap: the upgrade can be bought forever (permanent + in-run). [maxLevel] is then only the
     * "base max" the Research tab (Mastery) unlock checks and the Research Bay line length use.
     */
    val uncapped: Boolean = false,
) {
    // ------------------------------------------------------------------ ASSAULT
    DAMAGE(WorkshopTab.ASSAULT, "Strike", "Damage per shot", 10_000, 25.0, 1.14, 15.0, 1.16,
        bountySoftFrom = 5000, bountySoftGrowth = 1.008, cashSoftFrom = 2500, cashSoftGrowth = 1.03),
    ATTACK_SPEED(WorkshopTab.ASSAULT, "Strike Rate", "Shots per second (0.75/s at L0, 12/s at L125, 50/s at the max level L200)", 200, 30.0, 1.15, 20.0, 1.18,
        bountySoftFrom = 300, bountySoftGrowth = 1.05, cashSoftFrom = 300, cashSoftGrowth = 1.06),
    CRIT_CHANCE(WorkshopTab.ASSAULT, "Crit Chance", "Chance for a critical hit (cap 90%)", 90, 60.0, 1.18, 40.0, 1.20, gateWave = 5, retired = true),
    CRIT_FACTOR(WorkshopTab.ASSAULT, "Crit Factor", "Critical damage multiplier", 175, 50.0, 1.16, 30.0, 1.18, gateWave = 5, retired = true),
    RANGE(WorkshopTab.ASSAULT, "Strike Distance", "Targeting distance from the tower (25% of the way to the top edge at L0, reaches 85% of the way to the top edge at L200; Strike Distance Research raises it to 95%)", 200, 40.0, 1.17, 25.0, 1.20),
    MULTISHOT(WorkshopTab.ASSAULT, "Legacy Extra Targets", "Chance to fire at extra targets (cap 50%, up to +3 targets)", 110, 120.0, 1.20, 60.0, 1.22, gateWave = 8, retired = true),
    /** 1.3.59: back in the shop as Firestorm Chance (same save key, so old saves keep their levels). */
    RAPID_FIRE(WorkshopTab.ASSAULT, "Firestorm Chance", "Chance per shot to start a Firestorm burst: 0% at L0, rising evenly up to exactly 28% at level 85, where it caps; The Forge does not raise it, and the total trigger chance never goes above 28%", 85, 150.0, 1.20, 70.0, 1.22, gateWave = 10),
    BOUNCE_SHOT(WorkshopTab.ASSAULT, "Legacy Jump Shot", "Chance a hit jumps to nearby enemies (cap 50%, up to 3 jumps)", 60, 180.0, 1.20, 80.0, 1.22, gateWave = 12, retired = true),
    SUPER_CRIT(WorkshopTab.ASSAULT, "Super Crit", "Chance on a crit to multiply again (cap 40%); stacks with the Diamond Perk", 95, 400.0, 1.22, 150.0, 1.24, gateWave = 25, retired = true),
    REND_ARMOR(WorkshopTab.ASSAULT, "Legacy Armor Shred", "Each hit shreds armor: that enemy takes more damage (cap +20%/hit, +200% total)", 60, 250.0, 1.21, 100.0, 1.23, gateWave = 20, retired = true),

    FIRESTRIKE(WorkshopTab.ASSAULT, "Firestrike", "Bonus damage per distance the enemy is from the tower (capped)", 100, 80.0, 1.18, 40.0, 1.20, gateWave = 5),
    CHAIN_BARRAGE(WorkshopTab.ASSAULT, "Chain Barrage", "Guaranteed extra shots on every shot, with no chance roll: +1 extra shot per level (L0 none, L1 +1 extra, L2 +2 extra, ...)", 49, 150.0, 1.22, 70.0, 1.24, gateWave = 8),
    FIRESTORM(WorkshopTab.ASSAULT, "Firestorm Duration", "How long a Firestorm burst lasts: 2.00 s at L0 up to 5.55 s at L85. While active the burst fires x4 as fast. A burst cannot restart while it runs; Firestorm Chance sets how often a burst starts", 35, 150.0, 1.20, 70.0, 1.22, gateWave = 10),
    RICOCHET(WorkshopTab.ASSAULT, "Ricochet", "Chance a hit jumps to another enemy, and how many times it can jump", 8, 180.0, 1.20, 80.0, 1.22, gateWave = 12),
    ECHO_REACH(WorkshopTab.ASSAULT, "Echo Reach", "Chance a hit jumps to another enemy, and how far each jump can reach", 50, 180.0, 1.20, 80.0, 1.22, gateWave = 12),
    CRIT_SURGE(WorkshopTab.ASSAULT, "Flashpoint", "Super-crit damage multiplier", 80, 400.0, 1.22, 150.0, 1.24, gateWave = 25),
    SHRED_ARMOR(WorkshopTab.ASSAULT, "Slagmelt", "Armor shredded by each hit, and the maximum armor shred on one enemy", 60, 250.0, 1.21, 100.0, 1.23, gateWave = 20),
    SPLASH(WorkshopTab.ASSAULT, "Splash", "Chance a hit also damages nearby enemies for a portion of the shot", 60, 200.0, 1.21, 90.0, 1.23, gateWave = 15),
    TRUE_DAMAGE(WorkshopTab.ASSAULT, "True Damage", "Portion of damage that bypasses enemy shields", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 18),
    BURN(WorkshopTab.ASSAULT, "Burn", "Damage over time on hit, as a portion of tower damage per second", 60, 200.0, 1.21, 90.0, 1.23, gateWave = 16),

    // ------------------------------------------------------------------ SHIELD
    HEALTH(WorkshopTab.SHIELD, "Health", "Tower max health", 10_000, 20.0, 1.13, 15.0, 1.15,
        bountySoftFrom = 5000, bountySoftGrowth = 1.008, cashSoftFrom = 2500, cashSoftGrowth = 1.03),
    HEAL(WorkshopTab.SHIELD, "Heal", "Restores health per second: 1% of the Health value at the same level (ceiling 2.8% of max health/s)", 10_000, 30.0, 1.15, 20.0, 1.18,
        bountySoftFrom = 4500, bountySoftGrowth = 1.008, cashSoftFrom = 2500, cashSoftGrowth = 1.03),
    BARRIER(WorkshopTab.SHIELD, "Barrier", "Damage reduction (cap 75%)", 300, 40.0, 1.16, 30.0, 1.19),
    PLATING(WorkshopTab.SHIELD, "Emberplate", "Blocks up to this much total incoming damage per second across all enemies (after Barrier). No level cap", 10_000, 35.0, 1.15, 25.0, 1.18, gateWave = 3,
        bountySoftFrom = 4500, bountySoftGrowth = 1.008, cashSoftFrom = 2500, cashSoftGrowth = 1.03, uncapped = true),
    COUNTERFIRE(WorkshopTab.SHIELD, "Counterfire", "Enemies that hit the tower lose % of their max health (99% at max level, so regular enemies fall in two hits). Bosses lose up to 30% of max health every 2 s (31% at 100%, capped at 40% from 200%)", 50, 80.0, 1.18, 40.0, 1.20, gateWave = 6),
    DRAIN(WorkshopTab.SHIELD, "Drain", "% of damage dealt heals the tower (Workshop cap 5% at L50; Drain Research adds +0.5% per level up to +5%)", 50, 150.0, 1.20, 70.0, 1.22, gateWave = 10),
    REPULSE(WorkshopTab.SHIELD, "Repulse", "Chance a hit pushes the enemy back up (Workshop cap 50% at L50; Repulse Research adds +1% per level up to +10%; bosses resist 80%)", 50, 60.0, 1.18, 35.0, 1.20, gateWave = 4),
    SATELLITES(WorkshopTab.SHIELD, "Satellites", "Orbiting projectiles that damage enemies they touch (up to 4)", 60, 300.0, 1.22, 120.0, 1.24, gateWave = 15),
    PULSE(WorkshopTab.SHIELD, "Pulse Rate", "How often the pulse fires: every 12.0 s at L0 down to every 4.0 s at L80", 80, 150.0, 1.21, 60.0, 1.23, gateWave = 18),
    LAST_STAND(WorkshopTab.SHIELD, "Last Stand", "Chance to survive a lethal hit at 1% health (cap 30%)", 60, 500.0, 1.24, 200.0, 1.26, gateWave = 25),
    FORTIFICATION(WorkshopTab.SHIELD, "Fortification", "A fortification above the tower that blocks contact and absorbs damage first (up to 200% of max health)", 40, 150.0, 1.19, 60.0, 1.21, gateWave = 12),
    RECONSTRUCTION(WorkshopTab.SHIELD, "Phoenixwall", "Fortification regenerates, and rebuilds faster after it falls (min 8 s)", 55, 150.0, 1.19, 60.0, 1.21, gateWave = 12),
    CHARGES(WorkshopTab.SHIELD, "Charges", "Periodically lays charges in the lane that explode on contact", 80, 250.0, 1.21, 100.0, 1.23, gateWave = 20),

    IMPACT(WorkshopTab.SHIELD, "Impact", "How far Repulse pushes an enemy", 50, 60.0, 1.18, 35.0, 1.20, gateWave = 4, retired = true),
    SATELLITE_SPIN(WorkshopTab.SHIELD, "Wisp Whirl", "How fast Satellites orbit the tower", 40, 300.0, 1.22, 120.0, 1.24, gateWave = 15),
    PULSE_REACH(WorkshopTab.SHIELD, "Pulse Distance", "How far the pulse reaches, as a share of the way from the tower to the top edge: 25% at L0, 60% at L35, 100% at L75", 35, 150.0, 1.21, 60.0, 1.23, gateWave = 18),
    CHARGE_DROP(WorkshopTab.SHIELD, "Charge Drop", "Chance a slain enemy leaves a Charge", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 20),
    CHARGE_YIELD(WorkshopTab.SHIELD, "Charge Yield", "Charge explosion damage as a multiple of tower damage", 80, 250.0, 1.21, 100.0, 1.23, gateWave = 20),
    CHARGE_BLAST(WorkshopTab.SHIELD, "Charge Blast", "Charge explosion radius", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 20),

    // ------------------------------------------------------------------ LEDGER
    BOUNTY_GAIN(WorkshopTab.LEDGER, "Ember Gain", "Multiplies ALL Ember income: kills, wave rewards, bosses (×100 at L1000)", 1000, 100.0, 1.16, 50.0, 1.20,
        bountySoftFrom = 200, bountySoftGrowth = 1.05, cashSoftFrom = 200, cashSoftGrowth = 1.06),
    TRIBUTE(WorkshopTab.LEDGER, "Tribute", "Multiplies ALL cash income: kills and wave rewards (×100 at L1000)", 1000, 60.0, 1.15, 30.0, 1.18),
    INTEREST(WorkshopTab.LEDGER, "Interest Per Wave", "Cash interest on held cash after each wave (cap 10%, max 40x wave cash)", 50, 200.0, 1.20, 80.0, 1.22, gateWave = 5),
    FREE_ASSAULT(WorkshopTab.LEDGER, "Free Assault", "Chance to gain a free in-run ASSAULT upgrade level each time a wave advances, and chance an in-run ASSAULT purchase is free (1% per level: 1% at L1 up to 85% at L85; Research can add more below the cap; hard cap 85%; The Forge does not scale it; levels 51-85 cost far more)", 85, 250.0, 1.21, 100.0, 1.23, gateWave = 8),
    FREE_SHIELD(WorkshopTab.LEDGER, "Free Shield", "Chance to gain a free in-run SHIELD upgrade level each time a wave advances, and chance an in-run SHIELD purchase is free (1% per level: 1% at L1 up to 85% at L85; Research can add more below the cap; hard cap 85%; The Forge does not scale it; levels 51-85 cost far more)", 85, 250.0, 1.21, 100.0, 1.23, gateWave = 8),
    FREE_LEDGER(WorkshopTab.LEDGER, "Free Vault", "Chance to gain a free in-run VAULT upgrade level each time a wave advances, and chance an in-run VAULT purchase is free (1% per level: 1% at L1 up to 85% at L85; Research can add more below the cap; hard cap 85%; The Forge does not scale it; levels 51-85 cost far more)", 85, 250.0, 1.21, 100.0, 1.23, gateWave = 8),
    D_WAVE(WorkshopTab.LEDGER, "D-Wave", "Chance a spawning enemy uses the stats of an earlier wave (cap 50%, 1..6 waves lower)", 50, 1000.0, 1.30, 400.0, 1.32, gateWave = 15),
    RECOVERY_AMOUNT(WorkshopTab.LEDGER, "Rekindle", "Heals % of max health at the end of each wave (cap 50%)", 50, 80.0, 1.17, 40.0, 1.20, gateWave = 3),
    MAX_RECOVERY(WorkshopTab.LEDGER, "Rekindle Cap", "Cap on the per-wave heal, % of max health (10% -> 100%)", 90, 80.0, 1.17, 40.0, 1.20, gateWave = 3),

    WAVE_STIPEND(WorkshopTab.LEDGER, "Tribute Per Wave", "Flat cash paid at the end of each wave", 150, 60.0, 1.15, 30.0, 1.18),
    WAVE_BOUNTY(WorkshopTab.LEDGER, "Wave Ember", "Flat Ember paid at the end of each wave", 150, 100.0, 1.16, 50.0, 1.20),
    PARCEL_CHANCE(WorkshopTab.LEDGER, "Extra Heal Chance", "Chance of an extra recovery heal each wave", 60, 80.0, 1.17, 40.0, 1.20, gateWave = 3),
    INTEREST_CAP(WorkshopTab.LEDGER, "Interest Cap", "Interest is capped at this many times the wave's base cash", 90, 200.0, 1.20, 80.0, 1.22, gateWave = 5),
    BOSS_PARCEL(WorkshopTab.LEDGER, "Boss Heal Chance", "Chance a boss kill grants an extra recovery heal", 40, 80.0, 1.17, 40.0, 1.20, gateWave = 10),
    ENEMY_FORCE_SKIP(WorkshopTab.LEDGER, "Smokescreen", "Chance a spawning enemy keeps a lower wave's damage", 80, 1000.0, 1.30, 400.0, 1.32, gateWave = 15),
    ENEMY_BULK_SKIP(WorkshopTab.LEDGER, "Firebreak", "Chance a spawning enemy keeps a lower wave's health", 80, 1000.0, 1.30, 400.0, 1.32, gateWave = 15),

    // Dec 22, 2026: Pulse split. Appended so existing ordinals stay stable; shown in the Shield tab.
    PULSE_DAMAGE(WorkshopTab.SHIELD, "Pulse Damage", "Pulse damage as a multiple of tower damage: x1.0 at L0, +0.2 per level (x33 at L160 with Pulse Damage Research)", 80, 150.0, 1.21, 60.0, 1.23, gateWave = 18);

    /**
     * Key this upgrade is stored under in saves. Normally the enum name; D-Wave keeps its legacy key
     * "ENEMY_DEGRADE" so existing saves keep their levels after the 1.3.46 identifier rename.
     */
    val saveKey: String get() = if (this == D_WAVE) "ENEMY_DEGRADE" else name

    /**
     * Workshop Ember cost at the current permanent level (price of the next level).
     * Chain Barrage uses its own Ember price table (Dec 22, 2026): gentle L1-L20 (paid L1 200 ... L20 60,000),
     * smoothly steeper L21-L49, and a gentler tail L50-L99 opened by Chain Barrage Research. Finite at every level.
     * In-run Cash cost is unchanged ([cashCost]).
     */
    fun emberCost(permanentLevel: Int): Double {
        val l = permanentLevel.coerceAtLeast(0)
        // Dec 26, 2026: the early-game Ember discount applies only to Shield tab upgrades (health and defense).
        // Assault and Vault upgrades pay their original Ember price at every level.
        // Dec 26, 2026: Emberplate is off the early Shield discount and pays its full original price from level 1.
        val earlier = if (tab == WorkshopTab.SHIELD && this != PLATING) earlyEmberDiscount(l, originalEmberCost(l)) else originalEmberCost(l)
        // Dec 21, 2026: Strike follows its own price curve from L74 (see StrikeEmberPrice).
        if (this == DAMAGE) return StrikeEmberPrice.paid(l, earlier)
        // Dec 22, 2026: Emberplate follows the reference Defense Absolute coin curve scaled to 78,597,346 at L5,000,
        // keeping the earlier price wherever that is cheaper (see EmberplateCurves).
        if (this == PLATING) return EmberplateCurves.emberPrice(l, earlier)
        return earlier
    }

    /** The Workshop Ember curve before the Dec 19, 2026 early-game discount. */
    private fun originalEmberCost(permanentLevel: Int): Double {
        if (this == ATTACK_SPEED && permanentLevel > FIRE_RATE_LATE_COST_FROM) return fireRateLateCost(originalEmberCost(FIRE_RATE_LATE_COST_FROM), permanentLevel)
        if (this == DAMAGE && permanentLevel > DAMAGE_COST_ANCHOR) {
            return damageCostPastAnchor(curve(bountyBase, bountyGrowth, bountySoftFrom, bountySoftGrowth, DAMAGE_COST_ANCHOR), permanentLevel)
        }
        if (this == CHAIN_BARRAGE) return chainBarrageEmberCost(permanentLevel)
        if (this == PLATING) return uncappedCost(bountyBase, bountyGrowth, bountySoftFrom, bountySoftGrowth, permanentLevel)
        if (this == BOUNTY_GAIN || this == TRIBUTE) return tieredGainCost(bountyBase, permanentLevel)
        if (this == FREE_ASSAULT || this == FREE_SHIELD || this == FREE_LEDGER) return freeChanceCost(bountyBase, bountyGrowth, permanentLevel)
        return curve(bountyBase, bountyGrowth, bountySoftFrom, bountySoftGrowth, permanentLevel)
    }

    /**
     * Dec 20, 2026: Free Assault / Free Shield / Free Vault cost of the next level ([level] 0 buys L1).
     * Buying L1..L50 keeps the original gentle curve. From L51 on the price climbs steeply from the price of L50:
     * price(L50) x FREE_CHANCE_LATE_GROWTH^(level bought - 50), about x1.9 per level, so L50 -> L85 rises about
     * 9.8 orders of magnitude. Finite for every Int level. The early Ember discount divides this by 10 through
     * L150, which keeps the same steep ratio between levels.
     */
    private fun freeChanceCost(base: Double, growth: Double, level: Int): Double {
        val l = level.coerceAtLeast(0)
        if (l < FREE_CHANCE_GENTLE_UNTIL) return floor(base * growth.pow(l))
        val atGentleEnd = floor(base * growth.pow(FREE_CHANCE_GENTLE_UNTIL - 1))   // price of buying L50
        // Only far past any reachable level (around L1,130) would the ramp overflow a Double; it then stays at the
        // largest finite Double instead of becoming Infinity.
        val ramped = atGentleEnd * FREE_CHANCE_LATE_GROWTH.pow(l - (FREE_CHANCE_GENTLE_UNTIL - 1))
        return if (ramped.isFinite()) floor(ramped) else Double.MAX_VALUE
    }
    /**
     * Dec 22, 2026 Chain Barrage Ember price of the next level ([permanentLevel] 0 buys L1), before the early-game
     * discount (which divides by 10, so the paid price is a tenth of this). L1-L99 come from
     * [CHAIN_BARRAGE_EMBER_PRICES]. Past L99 the price keeps the L50-L99 tail: the step ratio eases from the
     * L49 ratio toward 1, ratio(n) = 1 + (ratio(L49) - 1) x e^(-(n - 49) / 8), and the price is rounded to a
     * whole paid Ember and kept at least 1 paid Ember above the previous level. Finite at every Int level.
     */
    private fun chainBarrageEmberCost(permanentLevel: Int): Double {
        val p = permanentLevel.coerceAtLeast(0)
        if (p < CHAIN_BARRAGE_EMBER_PRICES.size) return CHAIN_BARRAGE_EMBER_PRICES[p]
        val r49 = CHAIN_BARRAGE_EMBER_PRICES[48] / CHAIN_BARRAGE_EMBER_PRICES[47]
        var paid = CHAIN_BARRAGE_EMBER_PRICES.last() / 10.0
        val last = p.coerceAtMost(CHAIN_BARRAGE_TAIL_LIMIT)
        for (k in CHAIN_BARRAGE_EMBER_PRICES.size until last + 1) {
            val n = k + 1   // level bought
            val ratio = 1.0 + (r49 - 1.0) * kotlin.math.exp(-(n - 49) / CHAIN_BARRAGE_TAIL_DECAY)
            paid = maxOf(kotlin.math.round(paid * ratio), paid + 1.0)
        }
        // Past the limit the tail adds well under 1 paid Ember per level; keep rising by 1 paid Ember per level.
        if (p > CHAIN_BARRAGE_TAIL_LIMIT) paid = CHAIN_BARRAGE_TAIL_LIMIT_PAID + (p - CHAIN_BARRAGE_TAIL_LIMIT)
        return paid * 10.0
    }

    /**
     * In-run Cash price of the next in-run level ([runLevel] 0 buys L1). Dec 21, 2026 two-part curve:
     *  - Strike, Strike Rate, Health, Heal and Emberplate: the plain curve (base x growth^level, with the
     *    soft point), see [deepMainCashCost]. Dec 26, 2026: the Dec 21 2.9x stretch is removed.
     *  - Every other capped upgrade: the same plain curve for L1-L20, then x1.75 per level from the L20 price,
     *    see [cappedCashCost].
     *  - Dec 26, 2026: those prices are multiplied by [CASH_PRICE_FACTOR] (0.99).
     *  - Free Assault / Free Shield / Free Vault and Ember Gain / Tribute keep their own curves unchanged.
     * Permanent Workshop Ember prices ([emberCost]) are not affected.
     */
    fun cashCost(runLevel: Int): Double {
        // Dec 22, 2026: Emberplate follows the reference Defense Absolute cash curve 0.006% cheaper, keeping the
        // earlier price wherever that is cheaper (see EmberplateCurves).
        if (this == PLATING) return CASH_PRICE_FACTOR * EmberplateCurves.cashPrice(runLevel, deepMainCashCost(runLevel))
        if (this == BOUNTY_GAIN || this == TRIBUTE) return tieredGainCost(cashBase, runLevel)
        if (this == FREE_ASSAULT || this == FREE_SHIELD || this == FREE_LEDGER) return freeChanceCost(cashBase, cashGrowth, runLevel)
        if (this in DEEP_MAIN_CASH_STATS) return CASH_PRICE_FACTOR * deepMainCashCost(runLevel)
        return CASH_PRICE_FACTOR * cappedCashCost(runLevel)
    }

    /** The uniform 2.9x in-run Cash curve for this upgrade at [l] (not rounded). */
    private fun stretchedCashCurve(l: Int): Double {
        val base = cashBase / CASH_CURVE_STRETCH
        val g = cashGrowth.pow(1.0 / CASH_CURVE_STRETCH)
        if (cashSoftFrom == Int.MAX_VALUE) return base * g.pow(l)
        val from = kotlin.math.round(cashSoftFrom * CASH_CURVE_STRETCH).toInt()
        val soft = cashSoftGrowth.pow(1.0 / CASH_CURVE_STRETCH)
        return if (l <= from) base * g.pow(l) else base * g.pow(from) * soft.pow(l - from)
    }

    /**
     * Strike, Strike Rate, Health, Heal, Emberplate. Same shape as the old curve, stretched 2.9x in
     * level space, so about 2.9x as many in-run levels are affordable at any Cash total. Not rounded to whole Cash,
     * because the stretched early steps are smaller than 1 Cash and rounding would leave neighbouring levels at the
     * same price. Strike past L10,000 follows the slow power law on the stretched anchor; Strike Rate
     * past L11,000 grows by the 2.9th root of the old late growth; Emberplate uses the uncapped
     * curve with stretched parameters, so all three stay finite and rising at every Int level.
     */
    private fun deepMainCashCost(runLevel: Int): Double {
        val l = runLevel.coerceAtLeast(0)
        if (this == DAMAGE && l > CASH_DAMAGE_ANCHOR) {
            return stretchedCashCurve(CASH_DAMAGE_ANCHOR) * (l.toDouble() / CASH_DAMAGE_ANCHOR).pow(DAMAGE_COST_TAIL_POWER)
        }
        if (this == ATTACK_SPEED && l > CASH_FIRE_RATE_LATE_FROM) {
            return stretchedCashCurve(CASH_FIRE_RATE_LATE_FROM) * CASH_FIRE_RATE_LATE_GROWTH.pow(l - CASH_FIRE_RATE_LATE_FROM)
        }
        if (this == PLATING) {
            val from = if (cashSoftFrom == Int.MAX_VALUE) Int.MAX_VALUE else kotlin.math.round(cashSoftFrom * CASH_CURVE_STRETCH).toInt()
            return uncappedCostExact(cashBase / CASH_CURVE_STRETCH, cashGrowth.pow(1.0 / CASH_CURVE_STRETCH), from,
                cashSoftGrowth.pow(1.0 / CASH_CURVE_STRETCH), l)
        }
        return stretchedCashCurve(l)
    }


    /**
     * Every capped upgrade except the Free Upgrades and Ember Gain / Tribute. L1-L20 follow the uniform 2.9x curve.
     * From L21 on the price is the L20 price x 1.75 per level, a steep wall that keeps the later levels out of reach
     * in a normal run. Not rounded; finite for every level up to each upgrade's max.
     */
    private fun cappedCashCost(runLevel: Int): Double {
        val l = runLevel.coerceAtLeast(0)
        if (l < CAPPED_CASH_SOFT_LEVELS) return stretchedCashCurve(l)
        val atSoftEnd = stretchedCashCurve(CAPPED_CASH_SOFT_LEVELS - 1)   // price of buying L20
        val walled = atSoftEnd * CAPPED_CASH_WALL_GROWTH.pow(l - (CAPPED_CASH_SOFT_LEVELS - 1))
        return if (walled.isFinite()) walled else Double.MAX_VALUE
    }

    /**
     * Dec 19, 2026: early-game Workshop Ember discount for every upgrade.
     * Dec 26, 2026: used only for Shield tab upgrades. [original] is this upgrade's original
     * Ember price at [l]. Through L150 the price is one tenth of it (floor(original / 10), at least 1 Ember).
     * Where rounding the tenth would leave two levels at the same price although the original rises, the price is
     * raised to 1 more than the previous level, so the curve keeps rising every level (only the first few levels,
     * or up to about L43 for Tribute). A flat step in the original curve (Chain Barrage L5 and L6) stays flat.
     * From L151 to L299 the price is original x 0.10^(1 - (L - 150) / 150), so the factor climbs smoothly from
     * 0.10 at L150 to 1.00 at L300. From L300 on the price is exactly the original curve.
     */
    private fun earlyEmberDiscount(l: Int, original: Double): Double {
        if (l <= EARLY_EMBER_CHEAP_UNTIL) {
            var price = earlyEmberTenth(originalEmberCost(0))
            for (k in 1..l) {
                val tenth = earlyEmberTenth(originalEmberCost(k))
                price = if (originalEmberCost(k) > originalEmberCost(k - 1)) maxOf(tenth, price + 1.0) else tenth
            }
            return price
        }
        if (l < EARLY_EMBER_BACK_ON_CURVE) {
            val t = (l - EARLY_EMBER_CHEAP_UNTIL).toDouble() / (EARLY_EMBER_BACK_ON_CURVE - EARLY_EMBER_CHEAP_UNTIL)
            return floor(original * EARLY_EMBER_FACTOR.pow(1.0 - t))
        }
        return original
    }

    private fun earlyEmberTenth(original: Double): Double = maxOf(floor(original / 10.0), 1.0)

    /**
     * Damage has no max level. Its costs keep the existing curve up to L10,000 and then continue as a slow
     * power law, cost(L) = cost(10,000) x (L / 10,000)^0.5, so they stay finite and increasing for every
     * Int level (the old x1.008 / x1.03 tails would overflow a Double near L11,450 / L13,900).
     */
    private fun damageCostPastAnchor(atAnchor: Double, l: Int): Double =
        floor(atAnchor * (l.toDouble() / DAMAGE_COST_ANCHOR).pow(DAMAGE_COST_TAIL_POWER))

    /** Unbounded Fire Rate: past [FIRE_RATE_LATE_COST_FROM] the cost grows by only x[FIRE_RATE_LATE_COST_GROWTH] per level, so it stays finite at any Int level. */
    private fun fireRateLateCost(atKnee: Double, l: Int): Double = floor(atKnee * FIRE_RATE_LATE_COST_GROWTH.pow(l - FIRE_RATE_LATE_COST_FROM))
    private fun curve(base: Double, g: Double, from: Int, soft: Double, l: Int): Double =
        if (l <= from) floor(base * g.pow(l)) else floor(base * g.pow(from) * soft.pow(l - from))

    /** Primary effect at TOTAL level [l] (units in [format]). */
    fun value(l: Int): Double = when (this) {
        DAMAGE -> workshopDamage(l)
        ATTACK_SPEED -> fireRateAt(l)
        CRIT_CHANCE -> (0.01 * l).coerceAtMost(0.90)
        CRIT_FACTOR -> 1.5 + 0.08 * l
        RANGE -> GameEngine.rangeRadius(l, GameEngine.DEFAULT_WORLD_H)
        MULTISHOT -> (0.5 * l / 110.0).coerceAtMost(0.5)
        RAPID_FIRE -> firestormChance(l)   // Dec 20, 2026: +1% per level, 0% at L0, 85% at L85
        BOUNCE_SHOT -> (0.5 * l / 60.0).coerceAtMost(0.5)
        SUPER_CRIT -> (0.4 * l / 95.0).coerceAtMost(0.4)
        REND_ARMOR -> (0.2 * l / 60.0).coerceAtMost(0.2)
        FIRESTRIKE -> 0.80 * l / 100.0                                 // bonus multiplier at distance 1, 0 at L0
        CHAIN_BARRAGE -> l.coerceAtLeast(0).toDouble()                 // 1.3.64: guaranteed extra shots = level; L0 = 0, +1 per level
        FIRESTORM -> firestormDuration(l)                              // burst seconds; 2.00 at L0, 5.55 at L85
        RICOCHET -> (1 + l).coerceAtMost(RICOCHET_MAX_JUMPS).toDouble()  // bounces; L0 = 1, capped at 10 jump targets (Dec 26, 2026)
        ECHO_REACH -> 0.35 + 0.01 * l                                  // bounce range; L0 = current BOUNCE_RANGE
        CRIT_SURGE -> 1.0 + 0.0125 * l                                 // super-crit factor; L0 = 1, L80 = x2
        SHRED_ARMOR -> 2.0 * l / 60.0                                  // max shred; L0 = 0
        SPLASH -> (0.5 * l / 60.0)                                     // chance
        // 1% per Workshop level, capped at 50% (L50). Dec 20, 2026: The Forge no longer scales True Damage.
        TRUE_DAMAGE -> 0.01 * l.coerceIn(0, maxLevel)
        BURN -> (0.2 * l / 60.0)                                       // DPS as a portion of tower damage; L0 = 0
        IMPACT -> 0.02 + 0.0012 * l                                    // push distance; L0 = Repulse.secondary(0)
        SATELLITE_SPIN -> 2.5 + 0.1 * l                                // rad/s orbit; L0 = current 2.5
        PULSE_REACH -> (0.25 + 0.01 * l).coerceAtMost(1.0)             // share of towerY (tower to top edge)
        CHARGE_DROP -> (0.3 * l / 50.0)                                // drop chance; L0 = 0
        CHARGE_YIELD -> 2.0 + 0.3 * l                                  // damage x attack; L0 = Charges.secondary(0)
        CHARGE_BLAST -> 0.12 + 0.004 * l                               // blast radius; L0 = current MINE_SPLASH
        WAVE_STIPEND -> 2.0 * l                                        // flat cash / wave; L0 = 0
        WAVE_BOUNTY -> 1.0 * l                                         // flat Ember / wave; L0 = 0
        PARCEL_CHANCE -> (0.3 * l / 60.0)                              // extra parcel chance; L0 = 0 (base recovery still always applies)
        INTEREST_CAP -> 40.0 + 0.5 * l                                 // x wave cash; L0 = 40 (current cap)
        BOSS_PARCEL -> (0.5 * l / 40.0)                                // L0 = 0
        ENEMY_FORCE_SKIP -> (0.35 * l / 80.0)                          // L0 = 0
        ENEMY_BULK_SKIP -> (0.35 * l / 80.0)                           // L0 = 0
        HEALTH -> healthCurve(l)
        HEAL -> if (l <= 0) 0.0 else HEAL_FRACTION * healthCurve(l)   // HP/s before research/perk/enhancement
        BARRIER -> 0.75 * (1 - 0.985.pow(l))
        PLATING -> plating(l)
        // Dec 18 spec: 0% at L0, +1.98% per level, exactly 99% at the final Workshop level (L50).
        COUNTERFIRE -> Counterfire.curve(l, maxLevel)
        DRAIN -> (0.001 * l).coerceAtMost(0.05)
        REPULSE -> (0.01 * l).coerceAtMost(0.5)
        SATELLITES -> orbCount(l).toDouble()
        PULSE -> if (l == 0) 0.0 else (12.0 - 0.1 * l).coerceAtLeast(4.0)     // seconds between pulses
        PULSE_DAMAGE -> 1.0 + 0.2 * l                                          // pulse damage x attack
        LAST_STAND -> (0.005 * l).coerceAtMost(0.3)
        FORTIFICATION -> (0.05 * l).coerceAtMost(2.0)                                // x tower max health
        RECONSTRUCTION -> (30.0 - 0.4 * l).coerceAtLeast(8.0)                        // seconds to rebuild
        CHARGES -> if (l == 0) 0.0 else (10.0 - 0.1 * l).coerceAtLeast(2.0)    // seconds between mines
        BOUNTY_GAIN -> maxOf(1.0 + 0.03 * l, 100.0.pow(l / 1000.0))
        TRIBUTE -> maxOf(1.0 + 0.03 * l, 100.0.pow(l / 1000.0))   // same curve as Ember Gain
        INTEREST -> (0.002 * l).coerceAtMost(0.10)
        FREE_ASSAULT, FREE_SHIELD, FREE_LEDGER -> (0.01 * l).coerceAtMost(WorkshopLabs.FREE_CHANCE_WORKSHOP_CAP)
        D_WAVE -> (0.01 * l).coerceAtMost(0.5)
        RECOVERY_AMOUNT -> (0.01 * l).coerceAtMost(0.5)
        MAX_RECOVERY -> (0.10 + 0.01 * l).coerceAtMost(1.0)
    }

    /** Secondary effect where an upgrade has two numbers. */
    fun secondary(l: Int): Double = when (this) {
        SPLASH -> 0.25 * l / 60.0                                      // portion of shot damage
        BURN -> if (l <= 0) 0.0 else 2.0 + 0.05 * l                    // burn duration seconds
        // 1.3.58: own trigger chances, so these work on a fresh save without the retired chance lines.
        CHAIN_BARRAGE -> 0.0                                            // 1.3.64: no trigger chance; extra shots are guaranteed
        // 1.3.59: Firestorm no longer carries a trigger chance; Firestorm Chance (RAPID_FIRE) does.
        FIRESTORM -> 0.0
        RICOCHET -> assaultRamp(l, RICOCHET_TOP, 0.10, RICOCHET_MAX_CHANCE)   // chance a hit jumps: 10% at L1 up to 65% at L58
        ECHO_REACH -> assaultRamp(l, ECHO_REACH_TOP, 0.05, 0.40)        // chance a hit jumps
        SHRED_ARMOR -> assaultRamp(l, SHRED_ARMOR_TOP, 0.02, 0.20)      // armor shred per hit
        MULTISHOT -> (1 + 2 * l / 110).coerceAtMost(3).toDouble()          // extra targets (legacy; Chain Barrage is the split)
        RAPID_FIRE -> (2.0 + l / 60.0).coerceAtMost(3.0)              // fire-rate multiplier during burst
        BOUNCE_SHOT -> (1 + 2 * l / 60).coerceAtMost(3).toDouble()        // bounces
        SUPER_CRIT -> 1.5 + 0.05 * l                                  // super-crit factor
        REND_ARMOR -> (2.0 * l / 60.0).coerceAtMost(2.0)                    // max total shred
        REPULSE -> (0.02 + 0.0012 * l).coerceAtMost(0.08)           // push distance
        SATELLITES -> 0.5 + 0.05 * l                                        // orb damage x attack
        PULSE -> 1.0 + 0.2 * l                                    // pulse damage x attack
        RECONSTRUCTION -> (0.001 * l).coerceAtMost(0.05)                // wall regen /s
        CHARGES -> 2.0 + 0.3 * l                                   // mine damage x attack
        D_WAVE -> (1 + l / 10).toDouble()                      // max waves degraded
        else -> 0.0
    }

    /** Description shown in the tile pop-up: Fire Rate describes the selected curve (without naming it). */
    val displayDescription: String get() = if (this == ATTACK_SPEED) FireRateCurves.selected.upgradeDescription else description

    fun format(l: Int): String = format(l, WorkshopLabs.researchValue(this, l), WorkshopLabs.researchSecondary(this, l))

    /**
     * Workshop / LEDGER row text after Enhancement (The Forge). Unscaled lines
     * (count / geometry, and since Dec 20, 2026 every percentage and chance stat)
     * stay as [format]; scaled output lines are "base ×N.NN = total", or just the total when
     * [showBase] is false (the compact in-run upgrade bar).
     */
    fun formatEnhanced(l: Int, enh: Double, showBase: Boolean = true): String {
        val base = format(l)
        if (enh == 1.0 || !enhancementScales) return base
        val total = format(l, enhancedPrimary(l, enh), enhancedSecondary(l, enh))
        return if (showBase) "$base ×${"%.2f".format(enh)} = $total" else total
    }

    /**
     * True when Enhancement (The Forge) changes this upgrade's displayed value.
     * Dec 20, 2026: The Forge multiplies only raw output stats (Strike damage, Health, Emberplate,
     * Heal, Firestrike, Tribute Per Wave, Wave Ember, Ember Gain, Tribute, Interest Cap).
     * Percentage and chance stats are never scaled by The Forge. Counts, geometry, rates and timers stay unscaled.
     */
    val enhancementScales: Boolean get() = when (this) {
        DAMAGE, HEALTH, PLATING, HEAL, FIRESTRIKE,
        WAVE_STIPEND, WAVE_BOUNTY, BOUNTY_GAIN, TRIBUTE, INTEREST_CAP -> true
        else -> false
    }

    private fun enhancedPrimary(l: Int, enh: Double): Double {
        val v = WorkshopLabs.researchValue(this, l)
        return when (this) {
            DAMAGE, HEALTH, PLATING, HEAL, FIRESTRIKE,
            WAVE_STIPEND, WAVE_BOUNTY, INTEREST_CAP -> v * enh
            BOUNTY_GAIN, TRIBUTE -> 1.0 + (v - 1.0) * enh
            // Dec 20, 2026: The Forge multiplies output stats only; no percentage or chance stat is scaled.
            else -> v
        }
    }

    private fun enhancedSecondary(l: Int, enh: Double): Double = WorkshopLabs.researchSecondary(this, l)   // secondary numbers are percentages, counts or timers: never The Forge-scaled

    private fun format(l: Int, primary: Double, secondary: Double): String {
        fun pct(v: Double) = "%.1f%%".format(v * 100)
        return when (this) {
            DAMAGE, HEALTH -> NumberFormat.compact(primary)
            PLATING -> NumberFormat.compact(primary)   // plain positive block amount, like the other stat values
            ATTACK_SPEED -> if (primary < 10_000.0) "%.${fireRateDecimals(l)}f/s".format(primary) else NumberFormat.compact(primary) + "/s"
            CRIT_FACTOR, BOUNTY_GAIN, TRIBUTE -> "x%.2f".format(primary)
            RANGE -> "%.3f".format(primary)   // 3 decimals: +0.30%/level (and +0.125%/level past L200) needs it so no two levels read the same
            MULTISHOT -> pct(primary)
            RAPID_FIRE -> pct(primary)
            BOUNCE_SHOT -> pct(primary)
            SUPER_CRIT -> pct(primary)
            REND_ARMOR -> "${pct(primary)}/hit"
            FIRESTRIKE -> "x%.2f".format(1.0 + primary)   // 1.3.64: multiplier, x1.00 at L0, x1.80 at L100
            CHAIN_BARRAGE -> "+${primary.toInt()} extra"
            RICOCHET -> "${pct(secondary)} +${primary.toInt()} jumps"
            FIRESTORM -> "%.2fs x%.2f".format(primary, firestormSpeed(l))
            ECHO_REACH -> pct(secondary) + " " + "%.2f".format(primary)
            PULSE_REACH -> "%.0f%%".format(primary * 100)
            CHARGE_BLAST -> "%.3f".format(primary)
            BARRIER -> "%.2f%%".format(primary * 100)
            CRIT_SURGE, CHARGE_YIELD, SATELLITE_SPIN, INTEREST_CAP -> "x%.2f".format(primary)
            SHRED_ARMOR -> "${pct(secondary)}/hit, max ${pct(primary)}"
            SPLASH -> "${pct(primary)} for ${pct(secondary)}"
            TRUE_DAMAGE, CHARGE_DROP, PARCEL_CHANCE, BOSS_PARCEL, ENEMY_FORCE_SKIP, ENEMY_BULK_SKIP -> pct(primary)
            BURN -> "${pct(primary)}/s ${"%.1f".format(secondary)}s"
            IMPACT -> "%.3f".format(primary)
            WAVE_STIPEND, WAVE_BOUNTY -> NumberFormat.compact(primary)
            HEAL -> NumberFormat.compact(primary) + "/s"
            REPULSE -> pct(primary)
            SATELLITES -> "${primary.toInt()} satellites x%.2f".format(secondary)
            PULSE -> if (l == 0) "off" else "every %.1fs".format(primary)
            PULSE_DAMAGE -> "x%.1f".format(primary)
            FORTIFICATION -> if (l == 0) "none" else "${pct(primary)} HP"
            RECONSTRUCTION -> "%.2fs".format(primary) + ", +" + "%.2f%%".format(secondary * 100) + "/s"
            CHARGES -> if (l == 0) "off" else "every %.1fs x%.1f".format(primary, secondary)
            D_WAVE -> "${pct(primary)} (1-${secondary.toInt()} waves)"
            else -> pct(primary)
        }
    }

    companion object {
        /** Research Bay max levels (base max + full Research Bay line) used to spread the 1.3.58 curves. */
        const val CHAIN_BARRAGE_TOP = 99
        /**
         * Dec 22, 2026 Chain Barrage Ember prices for L1..L99 (index = permanent level), before the early-game
         * discount, so the paid price is each value / 10. L1-L20 rise gently (about x1.35 per level, L1 200 paid,
         * L20 60,000 paid). L21-L49 rise by a multiple that grows smoothly from about x1.345 at L21 to about
         * x1.53 at L49; L1-L49 together cost about 5.53 billion paid Ember. L50-L99 keep easing toward smaller
         * steps, and every level stays under 1 trillion paid Ember (L99 about 66.2 billion paid).
         */
        val CHAIN_BARRAGE_EMBER_PRICES = doubleArrayOf(
            2_000.0, 2_700.0, 3_650.0, 4_920.0, 6_650.0, 8_970.0,
            12_110.0, 16_360.0, 22_080.0, 29_810.0, 40_250.0, 54_340.0,
            73_370.0, 99_060.0, 133_740.0, 180_570.0, 243_800.0, 329_160.0,
            444_400.0, 600_000.0, 806_930.0, 1_089_270.0, 1_475_980.0, 2_007_720.0,
            2_741_800.0, 3_759_290.0, 5_175_440.0, 7_154_660.0, 9_932_560.0, 13_848_190.0,
            19_391_580.0, 27_274_100.0, 38_533_020.0, 54_687_560.0, 77_973_020.0, 111_693_340.0,
            160_754_740.0, 232_476_970.0, 337_832_430.0, 493_347_830.0, 724_036_330.0, 1_067_940_680.0,
            1_583_206_180.0, 2_359_146_640.0, 3_533_642_610.0, 5_320_632_140.0, 8_053_766_850.0, 12_256_090_240.0,
            18_751_818_070.0, 27_522_481_400.0, 38_882_782_330.0, 53_046_353_630.0, 70_098_700_750.0, 89_984_900_030.0,
            112_513_004_250.0, 137_371_275_290.0, 164_155_391_320.0, 192_400_921_320.0, 221_616_528_360.0, 251_314_248_100.0,
            281_034_415_960.0, 310_364_063_510.0, 338_948_652_740.0, 366_497_766_220.0, 392_785_808_090.0, 417_648_942_810.0,
            440_979_476_410.0, 462_718_741_210.0, 482_849_342_840.0, 501_387_412_060.0, 518_375_303_250.0, 533_875_011_960.0,
            547_962_449_970.0, 560_722_618_560.0, 572_245_653_500.0, 582_623_673_320.0, 591_948_339_860.0, 600_309_030_990.0,
            607_791_526_060.0, 614_477_110_730.0, 620_442_017_380.0, 625_757_128_320.0, 630_487_879_720.0, 634_694_315_410.0,
            638_431_248_400.0, 641_748_497_050.0, 644_691_169_620.0, 647_299_976_860.0, 649_611_557_520.0, 651_658_805_220.0,
            653_471_188_760.0, 655_075_059_900.0, 656_493_945_180.0, 657_748_819_220.0, 658_858_358_490.0, 659_839_175_180.0,
            660_706_031_410.0, 661_472_034_350.0, 662_148_813_310.0,
        )
        /** L50-L99 tail: how fast the step ratio eases back toward 1 (levels). */
        const val CHAIN_BARRAGE_TAIL_DECAY = 8.0
        /** Past this level the tail ratio is within 1e-4 of 1, so later levels just add 1 paid Ember each. */
        const val CHAIN_BARRAGE_TAIL_LIMIT = 400
        /** Paid Ember price of the level bought at permanent level [CHAIN_BARRAGE_TAIL_LIMIT] (L401). */
        const val CHAIN_BARRAGE_TAIL_LIMIT_PAID = 66_725_527_544.0
        const val FIRESTORM_TOP = 85
        /** 1.3.59 Firestorm Chance: +0.5% per Workshop level, exactly 30% at the base cap L60. */
        /** 1.3.63 Firestorm Chance: 0% at L0, 5% at L1, linear to exactly 50% at the base cap L85. */
        /** Dec 20, 2026 Firestorm Chance: +1% per Workshop level, 0% at L0, exactly 85% at the base cap L85. */
        /** Dec 23, 2026 redesign: 0% at L0, rising evenly to exactly 28% at the base cap L85. */
        const val FIRESTORM_CHANCE_BASE_MAX = 0.28
        const val FIRESTORM_CHANCE_PER_LEVEL = FIRESTORM_CHANCE_BASE_MAX / 85
        const val FIRESTORM_CHANCE_BASE_CAP = 85
        fun firestormChance(l: Int): Double =
            FIRESTORM_CHANCE_PER_LEVEL * l.coerceIn(0, FIRESTORM_CHANCE_BASE_CAP)
        /** Firestorm Chance Research: 200 levels, +0.1% each (+20% at L200); total trigger chance hard-capped at 85% (Dec 20, 2026). */
        const val FIRESTORM_CHANCE_RESEARCH_LEVELS = 200
        const val FIRESTORM_CHANCE_RESEARCH_PER_LEVEL = 0.001
        const val FIRESTORM_CHANCE_COMBINED_MAX = 0.28
        const val RICOCHET_TOP = 58
        /** Dec 26, 2026: Ricochet chance tops out at 65% (Workshop + Research Bay combined, L58). */
        const val RICOCHET_MAX_CHANCE = 0.65
        /** Dec 26, 2026: Ricochet jumps to at most 10 enemies, Blessing Ricochet Targets included. */
        const val RICOCHET_MAX_JUMPS = 10
        const val ECHO_REACH_TOP = 110
        const val SHRED_ARMOR_TOP = 120

        /** 0 at L0; [atOne] at L1; linear up to [atTop] at [top]; keeps rising past [top]. */
        fun assaultRamp(l: Int, top: Int, atOne: Double, atTop: Double): Double =
            if (l <= 0) 0.0 else atOne + (atTop - atOne) * (l - 1) / (top - 1).toDouble()

        /** Firestorm burst fire-rate multiplier: x4 at every level (Dec 23, 2026 redesign). */
        fun firestormSpeed(l: Int): Double = StrikeRate.FIRESTORM_MULT
        /** Firestorm max total level (Workshop L35 + Firestorm Research). */
        const val FIRESTORM_MAX_LEVEL = 85
        const val FIRESTORM_DURATION_MIN = 2.0
        const val FIRESTORM_DURATION_MAX = 5.55
        /** Firestorm burst seconds: 2.00 at L0, rising evenly to 5.55 at L85. */
        fun firestormDuration(l: Int): Double = FIRESTORM_DURATION_MIN +
            (FIRESTORM_DURATION_MAX - FIRESTORM_DURATION_MIN) * l.coerceIn(0, FIRESTORM_MAX_LEVEL) / FIRESTORM_MAX_LEVEL

        // ------------------------------------------------------------------ 1.3.63 dead-level fixes
        /** Flashpoint's own super-crit chance: +0.25% per level (40% at its research max L160). */
        fun flashpointChance(l: Int): Double = 0.0025 * l.coerceAtLeast(0)
        /** Impact's own Repulse chance: +0.2% per level (22% at its research max L110). */
        fun impactOwnChance(l: Int): Double = 0.002 * l.coerceAtLeast(0)
        /** Phoenixwall's own fortification, share of max health: 5% + 0.1% per level; 0 at L0. */
        fun phoenixwallOwnWall(l: Int): Double = if (l <= 0) 0.0 else 0.05 + 0.001 * l
        /** Yield Ceiling: +0.02% interest per level. */
        const val YIELD_CEILING_INTEREST_PER_LEVEL = 0.0002
        /** Rekindle Cap: +0.1% per-wave heal per level. */
        const val REKINDLE_CAP_HEAL_PER_LEVEL = 0.001
        /** Free Assault / Shield / Vault: buying L1..L50 keeps the original gentle curve; L51 on is the steep ramp. */
        const val FREE_CHANCE_GENTLE_UNTIL = 50
        /** Free Assault / Shield / Vault price growth per level from L51 on (about 9.8 orders of magnitude L50 -> L85). */
        const val FREE_CHANCE_LATE_GROWTH = 1.9
        /** Seconds between self-laid charges when Charge Yield / Charge Blast / Charge Drop act without Charges (slower than Charges L1 = 9.9 s). */
        const val CHARGE_SIDE_INTERVAL = 12.0
        /** Free Assault / Shield / Vault chance ceiling once Research Bay levels are counted (Workshop 50% + Research 35%). */
        const val FREE_CHANCE_WITH_RESEARCH_CAP = 0.85

        /** Independent chances combine: 1 - (1 - a)(1 - b). */
        fun combineChances(a: Double, b: Double): Double =
            1.0 - (1.0 - a.coerceIn(0.0, 1.0)) * (1.0 - b.coerceIn(0.0, 1.0))
        const val CURVE_CAP = 10_000
        /** ln(1.012): the early per-level growth both curves start from (same feel as the 1.3.19 curve). */
        val EARLY_GROWTH = kotlin.math.ln(1.012)
        /**
         * Health power-curve steepness (15 HP start, Dec 26, 2026): the exponent of 15 x (1 + HULL_A x L)^HULL_POWER.
         * [HULL_A] and [HULL_POWER] are solved so L0 is [HULL_BASE] (15) and L1 keeps the previous curve's
         * L1/L0 ratio (~1.265, so L1 ~19), and the curve is normalised so L10,000 is exactly [HULL_AT_CAP]
         * (120 billion). The same formula continues past L10,000 forever.
         */
        const val HULL_POWER = 3.481096813670307
        const val HULL_A = 0.06985502141751143
        const val HULL_BASE = 15.0
        /** Health at L10,000, exactly. */
        const val HULL_AT_CAP = 120_000_000_000.0
        /** Research Bay line: the full 1,000 extra levels (100 research levels) give x2 over the L10,000 value. */
        const val RESEARCH_DOUBLING_LEVELS = 1_000.0

        /**
         * Former True Damage factor from The Forge (×1 with The Forge at its base, up to ×2 when The Forge is fully researched).
         * Dec 20, 2026: The Forge no longer scales any percentage or chance stat, True Damage
         * included, so this always returns ×1. Kept so existing callers and tests keep compiling.
         */
        @Suppress("UNUSED_PARAMETER")
        fun trueDamageForgeFactor(enh: Double): Double = 1.0

        /**
         * Strike curve (no cap, no divisor). Dec 26, 2026: L0 = 3 exactly, L1 = 4 exactly, about +1 per level
         * early on (The Tower's Tier 1 range), L10,000 = 10,000,000,000 exactly, and the same polynomial keeps
         * growing past L10,000 forever (relative per-level growth keeps shrinking).
         *   x = L - 1
         *   D(L) = DAMAGE_AT_LEVEL_ONE + DAMAGE_EARLY_STEP * x + DAMAGE_LATE_WEIGHT * (x / 9999)^4      (L >= 1)
         *   D(0) = DAMAGE_AT_LEVEL_ONE - DAMAGE_EARLY_STEP = 3 (fresh tower, Lv 0)
         */
        const val DAMAGE_EARLY_STEP = 1.0
        /** Strike at L1, exactly. */
        const val DAMAGE_AT_LEVEL_ONE = 4.0
        /** Workshop Ember prices are one tenth of the original curve through this level, back on it from [EARLY_EMBER_BACK_ON_CURVE]. */
        const val EARLY_EMBER_CHEAP_UNTIL = 150
        const val EARLY_EMBER_BACK_ON_CURVE = 300
        const val EARLY_EMBER_FACTOR = 0.10
        /** Damage costs past this level follow the slow power-law tail (see [Upgrade.emberCost]). */
        const val DAMAGE_COST_ANCHOR = 10_000
        const val DAMAGE_COST_TAIL_POWER = 0.5
        const val DAMAGE_ANCHOR_LEVEL = 10_000
        const val DAMAGE_AT_ANCHOR = 1e10
        const val DAMAGE_LATE_POWER = 4.0
        val DAMAGE_LATE_WEIGHT = DAMAGE_AT_ANCHOR - DAMAGE_AT_LEVEL_ONE - DAMAGE_EARLY_STEP * (DAMAGE_ANCHOR_LEVEL - 1)

        /** x2 per [RESEARCH_DOUBLING_LEVELS] past [CURVE_CAP] (smooth, finite). */
        private fun researchDoubling(l: Int): Double = 2.0.pow((l - CURVE_CAP) / RESEARCH_DOUBLING_LEVELS)

        /** Workshop Damage at level [l]; see [DAMAGE_EARLY_STEP]. No upper limit on [l]. */
        fun workshopDamage(l: Int): Double {
            if (l <= 0) return DAMAGE_AT_LEVEL_ONE - DAMAGE_EARLY_STEP
            val x = (l - 1).toDouble()
            return DAMAGE_AT_LEVEL_ONE + DAMAGE_EARLY_STEP * x + DAMAGE_LATE_WEIGHT * (x / (DAMAGE_ANCHOR_LEVEL - 1)).pow(DAMAGE_LATE_POWER)
        }

        /**
         * Health (health curve rewrite): HULL_AT_CAP x ((1 + HULL_A x L) / (1 + HULL_A x 10,000))^HULL_POWER.
         * The 1.3.24 bend (the exponent limiter that held L10,000 near 1e9) is gone.
         * L0 15, L1 ~19 (same early ratio as the old 200 -> ~253 step), L10 ~95, L50 ~2.8K, L100 ~20.8K,
         * L1000 ~41.4M, L5000 ~10.8B, L10,000 = 120B exactly.
         * No cap: the same smooth power curve continues past L10,000 with a diminishing relative rate
         * (~HULL_POWER / L per level): L11,000 ~167B, L20,000 ~1.34T. Heal follows this curve.
         */
        fun healthCurve(l: Int): Double {
            val n = l.coerceAtLeast(0).toDouble()
            if (n == 0.0) return HULL_BASE
            if (n == CURVE_CAP.toDouble()) return HULL_AT_CAP
            return HULL_AT_CAP * ((1 + HULL_A * n) / (1 + HULL_A * CURVE_CAP)).pow(HULL_POWER)
        }
        /** Heal at level L restores this fraction of Health(L) per second. */
        const val HEAL_FRACTION = 0.01
        /** Effective Heal = min(flat HP/s, this x current max health) per second. */
        const val HEAL_MAX_FRACTION = 0.028

        /**
         * Plating (flat damage block) curve: 0 at L0, relative per-level gains (1/l + 1.5/(l+40)) shrink
         * through the middle, then a smooth kicker accelerates it past L5000 up to 1e10 at L10,000:
         *   0.6 x l x (1 + l/40)^1.5 x exp(K x max(0, (l - 5000)/1000)^2),  K chosen so L10,000 = 1e10
         * L1000 ~7.9e4 · L3000 ~1.2e6 · L5000 ~4.2e6 · L6000 ~8.5e6 · L8000 ~1.2e8 · L10000 1e10.
         * Research Bay levels: x2 at L11,000. Fully researched (x2 Mastery, The Forge x150) ~6e12.
         */
        fun plating(l: Int): Double {
            // Dec 22, 2026: base block follows the reference Defense Absolute value curve 0.006% higher through L5,000,
            // then a slow power ramp with the same slope, forever (see EmberplateCurves).
            return EmberplateCurves.blockValue(l)
        }

        /** Emberplate base block before Dec 22, 2026 (kept for reference and tests of the old curve). */
        fun platingBeforeDec22(l: Int): Double {
            if (l <= 0) return 0.0
            if (l > ABSOLUTE_DEFENSE_TAIL_FROM) {
                // Uncapped tail: cubic continuation of the L11,000 value (x2 the L10,000 value), finite forever.
                return plating(ABSOLUTE_DEFENSE_TAIL_FROM) *
                    (l.toDouble() / ABSOLUTE_DEFENSE_TAIL_FROM).pow(ABSOLUTE_DEFENSE_TAIL_POWER)
            }
            if (l > CURVE_CAP) return plating(CURVE_CAP) * researchDoubling(l)
            val poly = 0.6 * l * (1 + l / 40.0).pow(1.5)
            val over = ((l - 5000) / 1000.0).coerceAtLeast(0.0)
            return poly * kotlin.math.exp(PLATING_KICKER * over * over)
        }
        const val PLATING_MAX = 1e10
        /** Past this level (the old fully researched Research Bay max) Absolute Defense follows value(11,000) x (L / 11,000)^3. */
        const val ABSOLUTE_DEFENSE_TAIL_FROM = 11_000
        const val ABSOLUTE_DEFENSE_TAIL_POWER = 3.0
        /** Practical ceiling for uncapped levels (far beyond reach; keeps Int arithmetic safe). */
        const val UNCAPPED_LEVEL_CEILING = Int.MAX_VALUE - 1_000_000
        val PLATING_KICKER = kotlin.math.ln(PLATING_MAX / (0.6 * 10_000 * (1 + 10_000 / 40.0).pow(1.5))) / 25.0
        /**
         * Cost curve for an uncapped upgrade (Absolute Defense). Identical to [curve] while that is below
         * 10^300. Past the level K where the softened curve reaches 10^300, the cost keeps rising but stays
         * finite for every Int level:  log10(cost) = 300 + 7 x (1 - K / L), approaching 10^307.
         */
        private fun uncappedCost(base: Double, g: Double, from: Int, soft: Double, l: Int): Double {
            val n = l.coerceAtLeast(0)
            val lgBase = kotlin.math.log10(base)
            val lg = if (n <= from) lgBase + n * kotlin.math.log10(g)
                else lgBase + from * kotlin.math.log10(g) + (n - from) * kotlin.math.log10(soft)
            val exact = if (n <= from) floor(base * g.pow(n)) else floor(base * g.pow(from) * soft.pow(n - from))
            if (lg < COST_LOG_KNEE && exact.isFinite()) return exact
            val atFrom = lgBase + from * kotlin.math.log10(g)
            val knee = if (atFrom >= COST_LOG_KNEE) (COST_LOG_KNEE - lgBase) / kotlin.math.log10(g)
                else from + (COST_LOG_KNEE - atFrom) / kotlin.math.log10(soft)
            return floor(10.0.pow(COST_LOG_KNEE + COST_TAIL_DECADES * (1.0 - knee / n)))
        }
        /**
         * Unrounded [uncappedCost], used by the in-run Emberplate Cash curve so the stretched early steps
         * (smaller than 1 Cash) keep rising every level.
         */
        private fun uncappedCostExact(base: Double, g: Double, from: Int, soft: Double, l: Int): Double {
            val n = l.coerceAtLeast(0)
            val lgBase = kotlin.math.log10(base)
            val lg = if (n <= from) lgBase + n * kotlin.math.log10(g)
                else lgBase + from * kotlin.math.log10(g) + (n - from) * kotlin.math.log10(soft)
            if (lg < COST_LOG_KNEE) return if (n <= from) base * g.pow(n) else base * g.pow(from) * soft.pow(n - from)
            val atFrom = lgBase + from * kotlin.math.log10(g)
            val knee = if (atFrom >= COST_LOG_KNEE) (COST_LOG_KNEE - lgBase) / kotlin.math.log10(g)
                else from + (COST_LOG_KNEE - atFrom) / kotlin.math.log10(soft)
            return 10.0.pow(COST_LOG_KNEE + COST_TAIL_DECADES * (1.0 - knee / n))
        }

        /** Dec 21, 2026: in-run Cash curves were stretched by 2.9 (base / 2.9, growth ^ (1 / 2.9)). Dec 26, 2026: back to 1. */
        const val CASH_CURVE_STRETCH = 1.0
        /**
         * Dec 26, 2026: in-run Cash prices follow the pre-stretch curve (the 2.9x stretch is removed) x this factor,
         * about 1% easier than that curve, so early in-run upgrades stay tight and earned.
         */
        const val CASH_PRICE_FACTOR = 0.99
        /** Capped upgrades keep the soft 2.9x Cash curve through this in-run level. */
        const val CAPPED_CASH_SOFT_LEVELS = 20
        /** Per-level Cash growth for capped upgrades past L20. */
        const val CAPPED_CASH_WALL_GROWTH = 1.75
        /** Strike's in-run Cash power-law tail starts here: [DAMAGE_COST_ANCHOR] (stretch removed Dec 26, 2026). */
        const val CASH_DAMAGE_ANCHOR = 10_000
        /** Strike Rate's in-run Cash late growth starts here: [FIRE_RATE_LATE_COST_FROM] (stretch removed Dec 26, 2026). */
        const val CASH_FIRE_RATE_LATE_FROM = 11_000
        val CASH_FIRE_RATE_LATE_GROWTH = FIRE_RATE_LATE_COST_GROWTH.pow(1.0 / CASH_CURVE_STRETCH)
        /** The deep main stats that use the uniform 2.9x in-run Cash curve at every level. */
        val DEEP_MAIN_CASH_STATS: Set<Upgrade> by lazy { setOf(DAMAGE, ATTACK_SPEED, HEALTH, HEAL, PLATING) }

        const val COST_LOG_KNEE = 300.0
        const val COST_TAIL_DECADES = 7.0

        /**
         * Dec 19, 2026: Ember Gain and Tribute share a 4-tier Workshop cost curve (Ember and in-run Cash).
         * [l] is the current level, so the price buys level l + 1. Growth per level by the level being bought:
         *  L1-100 x1.05, L101-200 x1.07, L201-500 x1.085, L501-750 rising evenly x1.085 -> x1.095,
         *  L751+ x1.145 (past L1000 too, for Tribute Research levels). Each band continues from the last price,
         *  so there is no jump at 100, 200, 500 or 750.
         */
        const val GAIN_COST_TIER1_GROWTH = 1.05
        const val GAIN_COST_TIER2_GROWTH = 1.07
        const val GAIN_COST_TIER3_GROWTH = 1.085
        const val GAIN_COST_TIER3_END_GROWTH = 1.095
        const val GAIN_COST_LATE_GROWTH = 1.145

        /** Per-level cost growth applied when buying level [bought]. */
        fun gainCostGrowth(bought: Int): Double = when {
            bought <= 100 -> GAIN_COST_TIER1_GROWTH
            bought <= 200 -> GAIN_COST_TIER2_GROWTH
            bought <= 500 -> GAIN_COST_TIER3_GROWTH
            bought <= 750 -> GAIN_COST_TIER3_GROWTH + (GAIN_COST_TIER3_END_GROWTH - GAIN_COST_TIER3_GROWTH) * (bought - 500) / 250.0
            else -> GAIN_COST_LATE_GROWTH
        }

        private fun tieredGainCost(base: Double, l: Int): Double {
            var c = base
            for (k in 1..l.coerceAtLeast(0)) c *= gainCostGrowth(k + 1)
            return floor(c)
        }

        /** Workshop Strike Rate at its max level L200 on the selected curve: 50/s on both curves (Dec 23, 2026). */
        val MAX_WORKSHOP_FIRE_RATE: Double get() = fireRateAt(1000)
        /** Level where both Fire Rate curves reach exactly 12/s. */
        const val FIRE_RATE_KNEE = FireRateCurve.KNEE
        /** Fire Rate (shots/s) at total level [l] on [curve] (default: the selected curve). See [FireRateCurve]. */
        fun fireRateAt(l: Int, curve: FireRateCurve = FireRateCurves.selected): Double = curve.at(l)
        /** Decimals for showing Fire Rate at total level [l] on the selected curve. */
        fun fireRateDecimals(l: Int): Int = FireRateCurves.selected.decimals(l)
        /** Level past which Fire Rate costs switch to the near-flat late growth (keeps costs finite forever). */
        const val FIRE_RATE_LATE_COST_FROM = 11_000
        const val FIRE_RATE_LATE_COST_GROWTH = 1.00000001
        fun ofTab(t: WorkshopTab): List<Upgrade> {
            val list = entries.filter { it.tab == t && !it.retired }
            if (t == WorkshopTab.SHIELD) {
                // Dec 22, 2026: Pulse Damage sits right after Pulse Rate.
                val rest = list.filter { it != PULSE_DAMAGE }
                val i = rest.indexOf(PULSE)
                return if (i < 0) list else rest.take(i + 1) + PULSE_DAMAGE + rest.drop(i + 1)
            }
            if (t != WorkshopTab.ASSAULT) return list
            // 1.3.64: Strike, Fire Rate, Distance, Firestrike, Chain Barrage, Firestorm, Firestorm Chance,
            // then the remaining Assault upgrades in table order.
            val head = listOf(DAMAGE, ATTACK_SPEED, RANGE, FIRESTRIKE, CHAIN_BARRAGE, FIRESTORM, RAPID_FIRE)
            return head.filter { it in list } + list.filter { it !in head }
        }
        fun orbCount(l: Int) = ((l + 9) / 10).coerceAtMost(4)
        fun freeUpgradeFor(t: WorkshopTab) = when (t) {
            WorkshopTab.ASSAULT -> FREE_ASSAULT; WorkshopTab.SHIELD -> FREE_SHIELD; WorkshopTab.LEDGER -> FREE_LEDGER
        }
        /** Interest is capped per wave at this many times the wave's base cash value. */
        const val INTEREST_CAP_WAVE_CASH = 40.0
    }
}

/** Permanent workshop purchases (Ember). */
object Workshop {
    /**
     * In-run Cash gate. Dec 26, 2026: an in-run Workshop upgrade is open exactly when it is unlocked with Ember
     * ([WorkshopUnlocks]); the old best-wave gate ([Upgrade.gateWave]) no longer locks Workshop upgrades.
     * Owned upgrades (permanent level > 0) stay open on existing saves.
     */
    fun gateOpen(u: Upgrade, save: SaveData, bypass: Boolean) =
        StageUnlocks.isOpen(u, save, bypass)

    /** 1.3.64: permanent Ember buys in the Workshop are stage-gated (they were never wave-gated). */
    fun stageOpen(u: Upgrade, save: SaveData, bypass: Boolean = false) = StageUnlocks.isOpen(u, save, bypass)

    fun canBuy(u: Upgrade, save: SaveData, bypass: Boolean): Boolean {
        val l = save.level(u)
        return !u.retired && stageOpen(u, save, bypass) && l < WorkshopLabs.effectiveMax(u, save) && save.ember >= u.emberCost(l)
    }

    fun buy(u: Upgrade, save: SaveData, bypass: Boolean): Boolean {
        if (!canBuy(u, save, bypass)) return false
        val l = save.level(u)
        val cost = u.emberCost(l)
        save.ember -= cost
        save.workshop[u.saveKey] = l + 1
        save.lifetime.spendEmber(EmberSpend.WORKSHOP, cost, u)
        save.lifetime.workshopLevelsBought[u.tab.ordinal]++
        LiveProgress.upgradesBought(save, 1)
        return true
    }
}
