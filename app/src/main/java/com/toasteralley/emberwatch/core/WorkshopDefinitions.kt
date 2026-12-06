package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow

/** The three Workshop tabs (also the three tabs of the in-run upgrade panel). */
enum class WorkshopTab(val label: String) { ASSAULT("ASSAULT"), SHIELD("SHIELD"), LEDGER("LEDGER") }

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
 * from L2500 (1.16^L alone would overflow a double near L4760). Fire Rate softens after L300.
 * Ember Gain softens after L200 (the old base cap plus a full Extension).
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
) {
    // ------------------------------------------------------------------ ASSAULT
    DAMAGE(WorkshopTab.ASSAULT, "Damage", "Damage per shot", 10_000, 25.0, 1.14, 15.0, 1.16,
        bountySoftFrom = 5000, bountySoftGrowth = 1.008, cashSoftFrom = 2500, cashSoftGrowth = 1.03),
    ATTACK_SPEED(WorkshopTab.ASSAULT, "Fire Rate", "Shots per second (1/s at L0 up to 1000/s at L1000)", 1000, 30.0, 1.15, 20.0, 1.18,
        bountySoftFrom = 300, bountySoftGrowth = 1.05, cashSoftFrom = 300, cashSoftGrowth = 1.06),
    CRIT_CHANCE(WorkshopTab.ASSAULT, "Crit Chance", "Chance for a critical hit (cap 90%)", 90, 60.0, 1.18, 40.0, 1.20, gateWave = 5, retired = true),
    CRIT_FACTOR(WorkshopTab.ASSAULT, "Crit Factor", "Critical damage multiplier", 175, 50.0, 1.16, 30.0, 1.18, gateWave = 5, retired = true),
    RANGE(WorkshopTab.ASSAULT, "Range", "Targeting distance from the tower (a quarter of the field at L0, covers the field at L90)", 90, 40.0, 1.17, 25.0, 1.20),
    MULTISHOT(WorkshopTab.ASSAULT, "Multishot", "Chance to fire at extra targets (cap 50%, up to +3 targets)", 110, 120.0, 1.20, 60.0, 1.22, gateWave = 8, retired = true),
    RAPID_FIRE(WorkshopTab.ASSAULT, "Rapid Fire", "Chance per shot to start a 2 s burst of boosted fire rate (cap 25%, x3)", 60, 150.0, 1.20, 70.0, 1.22, gateWave = 10, retired = true),
    BOUNCE_SHOT(WorkshopTab.ASSAULT, "Bounce Shot", "Chance a hit bounces to nearby enemies (cap 50%, up to 3 bounces)", 60, 180.0, 1.20, 80.0, 1.22, gateWave = 12, retired = true),
    SUPER_CRIT(WorkshopTab.ASSAULT, "Super Crit", "Chance on a crit to multiply again (cap 40%); stacks with the Gem Perk", 95, 400.0, 1.22, 150.0, 1.24, gateWave = 25, retired = true),
    REND_ARMOR(WorkshopTab.ASSAULT, "Rend Armor", "Each hit shreds armor: that enemy takes more damage (cap +20%/hit, +200% total)", 60, 250.0, 1.21, 100.0, 1.23, gateWave = 20, retired = true),

    FIRESTRIKE(WorkshopTab.ASSAULT, "Firestrike", "Bonus damage per distance the enemy is from the tower (capped)", 100, 80.0, 1.18, 40.0, 1.20, gateWave = 5),
    CHAIN_BARRAGE(WorkshopTab.ASSAULT, "Chain Barrage", "Extra targets when Multishot fires", 49, 150.0, 1.22, 70.0, 1.24, gateWave = 8),
    FIRESTORM(WorkshopTab.ASSAULT, "Firestorm", "How long a Rapid Fire burst lasts", 35, 150.0, 1.20, 70.0, 1.22, gateWave = 10),
    RICOCHET(WorkshopTab.ASSAULT, "Ricochet", "How many times a Bounce Shot can jump", 8, 180.0, 1.20, 80.0, 1.22, gateWave = 12),
    ECHO_REACH(WorkshopTab.ASSAULT, "Echo Reach", "How far a Bounce Shot can jump", 50, 180.0, 1.20, 80.0, 1.22, gateWave = 12),
    CRIT_SURGE(WorkshopTab.ASSAULT, "Crit Surge", "Super-crit damage multiplier", 80, 400.0, 1.22, 150.0, 1.24, gateWave = 25),
    SHRED_ARMOR(WorkshopTab.ASSAULT, "Shred Armor", "Maximum Rend Armor shred on one enemy", 60, 250.0, 1.21, 100.0, 1.23, gateWave = 20),
    SPLASH(WorkshopTab.ASSAULT, "Splash", "Chance a hit also damages nearby enemies for a portion of the shot", 60, 200.0, 1.21, 90.0, 1.23, gateWave = 15),
    TRUE_DAMAGE(WorkshopTab.ASSAULT, "True Damage", "Portion of damage that bypasses enemy shields", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 18),
    BURN(WorkshopTab.ASSAULT, "Burn", "Damage over time on hit, as a portion of tower damage per second", 60, 200.0, 1.21, 90.0, 1.23, gateWave = 16),

    // ------------------------------------------------------------------ SHIELD
    HULL_INTEGRITY(WorkshopTab.SHIELD, "Hull Integrity", "Tower max health", 10_000, 20.0, 1.13, 15.0, 1.15,
        bountySoftFrom = 5000, bountySoftGrowth = 1.008, cashSoftFrom = 2500, cashSoftGrowth = 1.03),
    CORE_REPAIR(WorkshopTab.SHIELD, "Core Repair", "Restores hull per second: 1% of the Hull Integrity value at the same level (ceiling 2.8% of max health/s)", 10_000, 30.0, 1.15, 20.0, 1.18,
        bountySoftFrom = 4500, bountySoftGrowth = 1.008, cashSoftFrom = 2500, cashSoftGrowth = 1.03),
    BARRIER(WorkshopTab.SHIELD, "Barrier", "Damage reduction (cap 75%)", 300, 40.0, 1.16, 30.0, 1.19),
    PLATING(WorkshopTab.SHIELD, "Plating", "Flat damage removed from every hit (after Barrier, min 10% of the hit gets through)", 10_000, 35.0, 1.15, 25.0, 1.18, gateWave = 3,
        bountySoftFrom = 4500, bountySoftGrowth = 1.008, cashSoftFrom = 2500, cashSoftGrowth = 1.03),
    COUNTERFIRE(WorkshopTab.SHIELD, "Counterfire", "Reflects % of damage taken back at the attacker (cap 100%)", 50, 80.0, 1.18, 40.0, 1.20, gateWave = 6),
    DRAIN(WorkshopTab.SHIELD, "Drain", "% of damage dealt heals the tower (cap 5%)", 50, 150.0, 1.20, 70.0, 1.22, gateWave = 10),
    REPULSE(WorkshopTab.SHIELD, "Repulse", "Chance a hit pushes the enemy back up (cap 50%; bosses resist 80%)", 50, 60.0, 1.18, 35.0, 1.20, gateWave = 4),
    SATELLITES(WorkshopTab.SHIELD, "Satellites", "Orbiting projectiles that damage enemies they touch (up to 4)", 60, 300.0, 1.22, 120.0, 1.24, gateWave = 15),
    PULSE(WorkshopTab.SHIELD, "Pulse", "Periodic pulse that damages and pushes back nearby enemies", 80, 300.0, 1.21, 120.0, 1.23, gateWave = 18),
    LAST_STAND(WorkshopTab.SHIELD, "Last Stand", "Chance to survive a lethal hit at 1% health (cap 30%)", 60, 500.0, 1.24, 200.0, 1.26, gateWave = 25),
    FORTIFICATION(WorkshopTab.SHIELD, "Fortification", "A fortification above the tower that blocks contact and absorbs damage first (up to 200% of max health)", 40, 150.0, 1.19, 60.0, 1.21, gateWave = 12),
    RECONSTRUCTION(WorkshopTab.SHIELD, "Reconstruction", "Fortification regenerates, and rebuilds faster after it falls (min 8 s)", 55, 150.0, 1.19, 60.0, 1.21, gateWave = 12),
    CHARGES(WorkshopTab.SHIELD, "Charges", "Periodically lays charges in the lane that explode on contact", 80, 250.0, 1.21, 100.0, 1.23, gateWave = 20),

    IMPACT(WorkshopTab.SHIELD, "Impact", "How far Repulse pushes an enemy", 50, 60.0, 1.18, 35.0, 1.20, gateWave = 4),
    SATELLITE_SPIN(WorkshopTab.SHIELD, "Satellite Spin", "How fast Satellites orbit the tower", 40, 300.0, 1.22, 120.0, 1.24, gateWave = 15),
    PULSE_REACH(WorkshopTab.SHIELD, "Pulse Reach", "Radius of the Pulse", 35, 300.0, 1.21, 120.0, 1.23, gateWave = 18),
    CHARGE_DROP(WorkshopTab.SHIELD, "Charge Drop", "Chance a slain enemy leaves a Charge", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 20),
    CHARGE_YIELD(WorkshopTab.SHIELD, "Charge Yield", "Charge explosion damage as a multiple of tower damage", 80, 250.0, 1.21, 100.0, 1.23, gateWave = 20),
    CHARGE_BLAST(WorkshopTab.SHIELD, "Charge Blast", "Charge explosion radius", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 20),

    // ------------------------------------------------------------------ LEDGER
    BOUNTY_GAIN(WorkshopTab.LEDGER, "Ember Gain", "Multiplies ALL Ember income: kills, wave rewards, bosses (×100 at L1000)", 1000, 100.0, 1.16, 50.0, 1.20,
        bountySoftFrom = 200, bountySoftGrowth = 1.05, cashSoftFrom = 200, cashSoftGrowth = 1.06),
    TRIBUTE(WorkshopTab.LEDGER, "Tribute", "Multiplies ALL cash income: kills and wave rewards", 100, 60.0, 1.15, 30.0, 1.18),
    INTEREST(WorkshopTab.LEDGER, "Interest Per Wave", "Cash interest on held cash after each wave (cap 10%, max 40x wave cash)", 50, 200.0, 1.20, 80.0, 1.22, gateWave = 5),
    FREE_ASSAULT(WorkshopTab.LEDGER, "Free Assault", "Chance an in-run ASSAULT purchase is free (cap 25%)", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 8),
    FREE_SHIELD(WorkshopTab.LEDGER, "Free Shield", "Chance an in-run SHIELD purchase is free (cap 25%)", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 8),
    FREE_LEDGER(WorkshopTab.LEDGER, "Free Ledger", "Chance an in-run LEDGER purchase is free (cap 25%)", 50, 250.0, 1.21, 100.0, 1.23, gateWave = 8),
    ENEMY_DEGRADE(WorkshopTab.LEDGER, "Enemy Degrade Chance", "Chance a spawning enemy uses the stats of an earlier wave (cap 50%, 1..6 waves lower)", 50, 1000.0, 1.30, 400.0, 1.32, gateWave = 15),
    RECOVERY_AMOUNT(WorkshopTab.LEDGER, "Recovery Amount", "Heals % of max health at the end of each wave (cap 50%)", 50, 80.0, 1.17, 40.0, 1.20, gateWave = 3),
    MAX_RECOVERY(WorkshopTab.LEDGER, "Max Recovery", "Cap on the per-wave heal, % of max health (10% -> 100%)", 90, 80.0, 1.17, 40.0, 1.20, gateWave = 3),

    WAVE_STIPEND(WorkshopTab.LEDGER, "Wave Stipend", "Flat cash paid at the end of each wave", 150, 60.0, 1.15, 30.0, 1.18),
    WAVE_BOUNTY(WorkshopTab.LEDGER, "Wave Ember", "Flat Ember paid at the end of each wave", 150, 100.0, 1.16, 50.0, 1.20),
    PARCEL_CHANCE(WorkshopTab.LEDGER, "Parcel Chance", "Chance of an extra recovery parcel each wave", 60, 80.0, 1.17, 40.0, 1.20, gateWave = 3),
    INTEREST_CAP(WorkshopTab.LEDGER, "Interest Cap", "Interest is capped at this many times the wave's base cash", 90, 200.0, 1.20, 80.0, 1.22, gateWave = 5),
    BOSS_PARCEL(WorkshopTab.LEDGER, "Boss Parcel", "Chance a boss kill grants an extra recovery parcel", 40, 80.0, 1.17, 40.0, 1.20, gateWave = 10),
    ENEMY_FORCE_SKIP(WorkshopTab.LEDGER, "Enemy Force Skip", "Chance a spawning enemy keeps a lower wave's damage", 80, 1000.0, 1.30, 400.0, 1.32, gateWave = 15),
    ENEMY_BULK_SKIP(WorkshopTab.LEDGER, "Enemy Bulk Skip", "Chance a spawning enemy keeps a lower wave's health", 80, 1000.0, 1.30, 400.0, 1.32, gateWave = 15);

    /**
     * Workshop Ember cost at the current permanent level (price of the next level).
     * Chain Barrage keeps `150 × 1.22^L` through the price of L30 (`emberCost(29)`);
     * from L31 through L49 each level is the previous Ember cost × 1.5, continuous
     * from that L30 price. In-run Cash cost is unchanged ([cashCost]).
     */
    fun emberCost(permanentLevel: Int): Double {
        if (this == CHAIN_BARRAGE && permanentLevel >= 30) {
            return curve(bountyBase, bountyGrowth, bountySoftFrom, bountySoftGrowth, 29) *
                1.5.pow(permanentLevel - 29)
        }
        return curve(bountyBase, bountyGrowth, bountySoftFrom, bountySoftGrowth, permanentLevel)
    }
    fun cashCost(runLevel: Int): Double = curve(cashBase, cashGrowth, cashSoftFrom, cashSoftGrowth, runLevel)
    private fun curve(base: Double, g: Double, from: Int, soft: Double, l: Int): Double =
        if (l <= from) floor(base * g.pow(l)) else floor(base * g.pow(from) * soft.pow(l - from))

    /** Primary effect at TOTAL level [l] (units in [format]). */
    fun value(l: Int): Double = when (this) {
        DAMAGE -> damageAt(l)
        ATTACK_SPEED -> fireRateAt(l).coerceAtMost(MAX_WORKSHOP_FIRE_RATE)
        CRIT_CHANCE -> (0.01 * l).coerceAtMost(0.90)
        CRIT_FACTOR -> 1.5 + 0.08 * l
        RANGE -> GameEngine.rangeRadius(l, GameEngine.DEFAULT_WORLD_H)
        MULTISHOT -> (0.5 * l / 110.0).coerceAtMost(0.5)
        RAPID_FIRE -> (0.25 * l / 60.0).coerceAtMost(0.25)
        BOUNCE_SHOT -> (0.5 * l / 60.0).coerceAtMost(0.5)
        SUPER_CRIT -> (0.4 * l / 95.0).coerceAtMost(0.4)
        REND_ARMOR -> (0.2 * l / 60.0).coerceAtMost(0.2)
        FIRESTRIKE -> 0.80 * l / 100.0                                 // bonus multiplier at distance 1, 0 at L0
        CHAIN_BARRAGE -> (1 + l).toDouble()                            // extra targets; L0 = 1 (legacy Multishot L0)
        FIRESTORM -> 2.0 + 0.1 * l                                     // burst seconds; L0 = 2
        RICOCHET -> (1 + l).toDouble()                                 // bounces; L0 = 1
        ECHO_REACH -> 0.35 + 0.01 * l                                  // bounce range; L0 = current BOUNCE_RANGE
        CRIT_SURGE -> 1.0 + 0.05 * l                                   // super-crit factor; L0 = 1 (no extra)
        SHRED_ARMOR -> 2.0 * l / 60.0                                  // max shred; L0 = 0
        SPLASH -> (0.5 * l / 60.0)                                     // chance
        TRUE_DAMAGE -> (0.5 * l / 50.0)                                // portion that bypasses shields; L0 = 0
        BURN -> (0.2 * l / 60.0)                                       // DPS as a portion of tower damage; L0 = 0
        IMPACT -> 0.02 + 0.0012 * l                                    // push distance; L0 = Repulse.secondary(0)
        SATELLITE_SPIN -> 2.5 + 0.1 * l                                // rad/s orbit; L0 = current 2.5
        PULSE_REACH -> 0.5 + 0.02 * l                                  // pulse radius; L0 = current SHOCK_RADIUS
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
        HULL_INTEGRITY -> hullIntegrity(l)
        CORE_REPAIR -> if (l <= 0) 0.0 else CORE_REPAIR_FRACTION * hullIntegrity(l)   // HP/s before research/perk/enhancement
        BARRIER -> 0.75 * (1 - 0.985.pow(l))
        PLATING -> plating(l)
        COUNTERFIRE -> (0.02 * l).coerceAtMost(1.0)
        DRAIN -> (0.001 * l).coerceAtMost(0.05)
        REPULSE -> (0.01 * l).coerceAtMost(0.5)
        SATELLITES -> orbCount(l).toDouble()
        PULSE -> if (l == 0) 0.0 else (12.0 - 0.1 * l).coerceAtLeast(4.0)     // seconds between pulses
        LAST_STAND -> (0.005 * l).coerceAtMost(0.3)
        FORTIFICATION -> (0.05 * l).coerceAtMost(2.0)                                // x tower max health
        RECONSTRUCTION -> (30.0 - 0.4 * l).coerceAtLeast(8.0)                        // seconds to rebuild
        CHARGES -> if (l == 0) 0.0 else (10.0 - 0.1 * l).coerceAtLeast(2.0)    // seconds between mines
        BOUNTY_GAIN -> maxOf(1.0 + 0.03 * l, 100.0.pow(l / 1000.0))
        TRIBUTE -> 1.0 + 0.03 * l
        INTEREST -> (0.002 * l).coerceAtMost(0.10)
        FREE_ASSAULT, FREE_SHIELD, FREE_LEDGER -> (0.005 * l).coerceAtMost(0.25)
        ENEMY_DEGRADE -> (0.01 * l).coerceAtMost(0.5)
        RECOVERY_AMOUNT -> (0.01 * l).coerceAtMost(0.5)
        MAX_RECOVERY -> (0.10 + 0.01 * l).coerceAtMost(1.0)
    }

    /** Secondary effect where an upgrade has two numbers. */
    fun secondary(l: Int): Double = when (this) {
        SPLASH -> 0.25 * l / 60.0                                      // portion of shot damage
        BURN -> if (l <= 0) 0.0 else 2.0 + 0.05 * l                    // burn duration seconds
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
        ENEMY_DEGRADE -> (1 + l / 10).toDouble()                      // max waves degraded
        else -> 0.0
    }

    fun format(l: Int): String = format(l, value(l), secondary(l))

    /**
     * Workshop / LEDGER row text after Enhancement. Unscaled (count / geometry) lines
     * stay as [format]; scaled lines are "base ×N.NN = total", or just the total when
     * [showBase] is false (the compact in-run upgrade bar).
     */
    fun formatEnhanced(l: Int, enh: Double, showBase: Boolean = true): String {
        val base = format(l)
        if (enh == 1.0 || !enhancementScales) return base
        val total = format(l, enhancedPrimary(l, enh), enhancedSecondary(l, enh))
        return if (showBase) "$base ×${"%.2f".format(enh)} = $total" else total
    }

    /** True when Enhancement changes this upgrade's displayed magnitude, chance or factor. */
    val enhancementScales: Boolean get() = when (this) {
        ATTACK_SPEED, RANGE, CHAIN_BARRAGE, FIRESTORM, RICOCHET, ECHO_REACH,
        SATELLITE_SPIN, PULSE_REACH, CHARGE_BLAST, CHARGE_YIELD, IMPACT,
        SATELLITES, PULSE, FORTIFICATION, RECONSTRUCTION, CHARGES, BURN -> false
        else -> true
    }

    private fun enhancedPrimary(l: Int, enh: Double): Double {
        val v = value(l)
        return when (this) {
            DAMAGE, HULL_INTEGRITY, PLATING, CORE_REPAIR, FIRESTRIKE,
            WAVE_STIPEND, WAVE_BOUNTY, INTEREST_CAP, COUNTERFIRE,
            CRIT_CHANCE -> v * enh
            CRIT_FACTOR, BOUNTY_GAIN, TRIBUTE, CRIT_SURGE -> 1.0 + (v - 1.0) * enh
            BARRIER -> (v * enh).coerceAtMost(EnhancementCaps.BARRIER)
            DRAIN -> (v * enh).coerceAtMost(EnhancementCaps.LIFESTEAL)
            LAST_STAND -> (v * enh).coerceAtMost(EnhancementCaps.DEATH_DEFY)
            REPULSE -> (v * enh).coerceAtMost(EnhancementCaps.KNOCKBACK_CHANCE)
            INTEREST -> (v * enh).coerceAtMost(EnhancementCaps.INTEREST)
            FREE_ASSAULT, FREE_SHIELD, FREE_LEDGER -> (v * enh).coerceAtMost(EnhancementCaps.FREE_CHANCE)
            ENEMY_DEGRADE -> (v * enh).coerceAtMost(EnhancementCaps.DEGRADE_CHANCE)
            RECOVERY_AMOUNT -> (v * enh).coerceAtMost(EnhancementCaps.RECOVERY_AMOUNT)
            MAX_RECOVERY -> (v * enh).coerceAtMost(EnhancementCaps.MAX_RECOVERY)
            MULTISHOT -> (v * enh).coerceAtMost(EnhancementCaps.MULTISHOT_CHANCE)
            RAPID_FIRE -> (v * enh).coerceAtMost(EnhancementCaps.RAPID_CHANCE)
            BOUNCE_SHOT -> (v * enh).coerceAtMost(EnhancementCaps.BOUNCE_CHANCE)
            SUPER_CRIT -> (v * enh).coerceAtMost(EnhancementCaps.SUPER_CRIT_CHANCE)
            REND_ARMOR -> (v * enh).coerceAtMost(EnhancementCaps.REND_PER_HIT)
            SHRED_ARMOR -> v * enh
            SPLASH -> v * enh
            TRUE_DAMAGE -> (v * enh).coerceAtMost(EnhancementCaps.TRUE_DAMAGE)
            CHARGE_DROP, PARCEL_CHANCE, BOSS_PARCEL -> (v * enh).coerceAtMost(EnhancementCaps.PARCEL)
            ENEMY_FORCE_SKIP, ENEMY_BULK_SKIP -> (v * enh).coerceAtMost(EnhancementCaps.SKIP)
            else -> v
        }
    }

    private fun enhancedSecondary(l: Int, enh: Double): Double {
        val s = secondary(l)
        return when (this) {
            RAPID_FIRE -> 1.0 + (s - 1.0) * enh
            SPLASH -> s * enh
            REND_ARMOR -> (s * enh).coerceAtMost(EnhancementCaps.REND_MAX)
            SUPER_CRIT -> 1.0 + (s - 1.0) * enh
            ENEMY_DEGRADE -> s
            else -> s
        }
    }

    private fun format(l: Int, primary: Double, secondary: Double): String {
        fun pct(v: Double) = "%.1f%%".format(v * 100)
        return when (this) {
            DAMAGE, HULL_INTEGRITY -> NumberFormat.compact(primary)
            PLATING -> "-" + NumberFormat.compact(primary)
            ATTACK_SPEED -> "%.2f/s".format(primary)
            CRIT_FACTOR, BOUNTY_GAIN, TRIBUTE -> "x%.2f".format(primary)
            RANGE -> "%.2f".format(primary)
            MULTISHOT -> pct(primary)
            RAPID_FIRE -> pct(primary) + " x" + "%.2f".format(secondary)
            BOUNCE_SHOT -> pct(primary)
            SUPER_CRIT -> pct(primary)
            REND_ARMOR -> "${pct(primary)}/hit"
            FIRESTRIKE -> "+${pct(primary)} at range 1"
            CHAIN_BARRAGE, RICOCHET -> "+${primary.toInt()}"
            FIRESTORM -> "%.2fs".format(primary)
            ECHO_REACH, PULSE_REACH, CHARGE_BLAST -> "%.2f".format(primary)
            CRIT_SURGE, CHARGE_YIELD, SATELLITE_SPIN, INTEREST_CAP -> "x%.2f".format(primary)
            SHRED_ARMOR -> "max ${pct(primary)}"
            SPLASH -> "${pct(primary)} for ${pct(secondary)}"
            TRUE_DAMAGE, CHARGE_DROP, PARCEL_CHANCE, BOSS_PARCEL, ENEMY_FORCE_SKIP, ENEMY_BULK_SKIP -> pct(primary)
            BURN -> "${pct(primary)}/s ${"%.1f".format(secondary)}s"
            IMPACT -> "%.3f".format(primary)
            WAVE_STIPEND, WAVE_BOUNTY -> NumberFormat.compact(primary)
            CORE_REPAIR -> NumberFormat.compact(primary) + "/s"
            REPULSE -> pct(primary)
            SATELLITES -> "${primary.toInt()} satellites x%.2f".format(secondary)
            PULSE -> if (l == 0) "off" else "every %.1fs x%.1f".format(primary, secondary)
            FORTIFICATION -> if (l == 0) "none" else "${pct(primary)} HP"
            RECONSTRUCTION -> "%.0fs".format(primary) + ", +" + pct(secondary) + "/s"
            CHARGES -> if (l == 0) "off" else "every %.1fs x%.1f".format(primary, secondary)
            ENEMY_DEGRADE -> "${pct(primary)} (1-${secondary.toInt()} waves)"
            else -> pct(primary)
        }
    }

    companion object {
        /** 1.3.19 Damage formula: live value through L100, and a floor past L100 so no Damage level is weaker. */
        fun legacyDamage(l: Int): Double = 10.0 * (1 + 0.25 * l) * 1.012.pow(l)

        /** 1.3.19 Hull Integrity curve, kept for comparison only. Health no longer uses this as a floor. */
        fun legacyHullIntegrity(l: Int): Double {
            val poly = 12.0 * (1 + l / 10.0).pow(3)
            val over = ((l - HULL_KICK_FROM) / 1000.0).coerceAtLeast(0.0)
            return poly * kotlin.math.exp(HULL_KICKER * over * over)
        }
        const val HULL_KICK_FROM = 7000
        const val HULL_KICKER = 1.13
        const val CURVE_CAP = 10_000
        const val HULL_BASE = 12.0
        /** Compounding per-level health gain for L1..L100. L100 = 12 × 1.017^100 ≈ 64.8. */
        const val HULL_EARLY_RATE = 0.017

        /**
         * Multiplier on the L101..L9990 (and extension) rates only; last-10 jumps are unscaled.
         * 1.0 is the specified tier percentages (overshoots the 2e24 / 1e28 L10000 targets;
         * retune these two constants once the targets are confirmed).
         */
        const val DAMAGE_CURVE_SCALE = 1.0
        const val HULL_CURVE_SCALE = 1.0

        fun hullEarly(l: Int): Double = HULL_BASE * (1.0 + HULL_EARLY_RATE).pow(l.coerceAtLeast(0))

        val DAMAGE_CURVE = WorkshopGrowth(
            earlyThrough = 100,
            earlyAt = ::legacyDamage,
            tiers = listOf(
                WorkshopRateTier(500, 1.3),
                WorkshopRateTier(1500, 1.4),
                WorkshopRateTier(2100, 1.5),
                WorkshopRateTier(3000, 1.6),
                WorkshopRateTier(5000, 1.7),
                WorkshopRateTier(8000, 2.1),
            ),
            rampTo = 9990,
            rampStartPct = 3.0,
            rampEndPct = 4.0,
            cap = CURVE_CAP,
            lastStepPct = 5.0,
            scale = DAMAGE_CURVE_SCALE,
            floorAt = ::legacyDamage,
        )

        val HULL_CURVE = WorkshopGrowth(
            earlyThrough = 100,
            earlyAt = ::hullEarly,
            tiers = listOf(
                WorkshopRateTier(500, 1.8),
                WorkshopRateTier(1500, 1.9),
                WorkshopRateTier(2100, 2.0),
                WorkshopRateTier(3000, 2.1),
                WorkshopRateTier(5000, 2.2),
                WorkshopRateTier(8000, 2.6),
            ),
            rampTo = 9990,
            rampStartPct = 3.5,
            rampEndPct = 4.5,
            cap = CURVE_CAP,
            lastStepPct = 10.0,
            scale = HULL_CURVE_SCALE,
            floorAt = null,
        )

        fun damageGain(l: Int): Double = DAMAGE_CURVE.gain(l)
        fun hullGain(l: Int): Double = HULL_CURVE.gain(l)
        fun damageAt(l: Int): Double = DAMAGE_CURVE.value(l)
        fun hullIntegrity(l: Int): Double = HULL_CURVE.value(l)
        /** Core Repair at level L restores this fraction of Hull Integrity(L) per second. */
        const val CORE_REPAIR_FRACTION = 0.01
        /** Effective Core Repair = min(flat HP/s, this x current max health) per second. */
        const val CORE_REPAIR_MAX_FRACTION = 0.028

        /**
         * Plating (flat damage block) curve, shaped like The Tower's Defense Absolute: 0 at L0, relative
         * per-level gains (1/l + 1.5/(l+40)) shrink through the middle, then the same kind of kicker
         * accelerates it past L5000. Smooth and monotonic.
         *   0.6 x l x (1 + l/40)^1.5 x exp(K x max(0, (l - 5000)/1000)^2),  K chosen so L6000 ~ 2.15e7
         * L1000 ~7.9e4 · L3000 ~1.2e6 · L5000 ~4.3e6 · L6000 ~2.15e7 · L8000 ~5.1e11 · L10000 ~1.2e20
         */
        fun plating(l: Int): Double {
            if (l <= 0) return 0.0
            val poly = 0.6 * l * (1 + l / 40.0).pow(1.5)
            val over = ((l - 5000) / 1000.0).coerceAtLeast(0.0)
            return poly * kotlin.math.exp(PLATING_KICKER * over * over)
        }
        val PLATING_KICKER = kotlin.math.ln(2.15e7 / (0.6 * 6000 * (1 + 6000 / 40.0).pow(1.5)))
        /** Workshop Fire Rate reaches this at L1000 (1000x the base 1 shot/s). */
        const val MAX_WORKSHOP_FIRE_RATE = 1000.0
        /**
         * Fire Rate (shots/s) at total level [l]: the larger of the old linear ramp (1 + 0.039 l, so early levels
         * never get weaker) and a geometric ramp 1000^(l/1000), which is what takes it from 1/s to 1000/s.
         * L1 1.04, L100 4.9, L250 10.8, L500 31.6, L750 177.8, L1000 1000.
         */
        fun fireRateAt(l: Int): Double = maxOf(1.0 + 0.039 * l, 1000.0.pow(l / 1000.0))
        fun ofTab(t: WorkshopTab) = entries.filter { it.tab == t && !it.retired }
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
    fun gateOpen(u: Upgrade, save: SaveData, bypass: Boolean) = Gates.open(u.gateWave, save, bypass)

    fun canBuy(u: Upgrade, save: SaveData, bypass: Boolean): Boolean {
        val l = save.level(u)
        // Permanent Ember buys are not wave-gated: every shop row is purchasable if you can afford it.
        return !u.retired && l < WorkshopLabs.effectiveMax(u, save) && save.ember >= u.emberCost(l)
    }

    fun buy(u: Upgrade, save: SaveData, bypass: Boolean): Boolean {
        if (!canBuy(u, save, bypass)) return false
        val l = save.level(u)
        val cost = u.emberCost(l)
        save.ember -= cost
        save.workshop[u.name] = l + 1
        save.lifetime.spendEmber(EmberSpend.WORKSHOP, cost, u)
        save.lifetime.workshopLevelsBought[u.tab.ordinal]++
        return true
    }
}
