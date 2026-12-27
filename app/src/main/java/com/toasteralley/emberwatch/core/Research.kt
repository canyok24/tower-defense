package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow

/** Abstraction over System.currentTimeMillis so timers are testable. */
fun interface Clock { fun now(): Long }
object SystemClock : Clock { override fun now() = System.currentTimeMillis() }

private const val MIN = 60_000L
private const val HOUR = 60 * MIN
private const val MAX_LINE_MS = 7 * 24 * HOUR
private const val WORKSHOP_LINE_BASE_EMBER = 1_000.0
private const val ANCIENT_LINE_BASE_EMBER = 250_000.0

/** 1.3.64: research time of L1..L10 (index = 0-based level) for Assault / Shield / Vault workshop lines. */
private val WORKSHOP_EARLY_MS = longArrayOf(
    3 * MIN, 15 * MIN, 45 * MIN, 60 * MIN, 90 * MIN, 150 * MIN, 240 * MIN, 330 * MIN, 450 * MIN, 600 * MIN,
)

/**
 * Research Bay lines. Every level costs Ember up front plus real wall-clock time.
 * [gateWave] is the best wave needed before a line appears. Workshop research
 * lines (`*_EXT`, one per ASSAULT / SHIELD / LEDGER upgrade) are deep: their
 * length comes from [WorkshopLabs.lineLevels]. Enum names are save keys; never rename.
 */
enum class ResearchProject(
    val label: String,
    private val baseDescription: String,
    private val baseMaxLevel: Int,
    val gateWave: Int,
) {
    LIGHT_SPEED_SHOTS("Instant Ember",
        "Shots hit instantly (hitscan beam). Projectile Velocity research converts into pure fire rate.", 1, 10),
    STARTING_CASH("Starting Cash", "+30 opening run cash per level", 25, 0),
    LAB_DAMAGE("Ember Rounds", "+6% damage per level", 40, 3),
    LAB_HEALTH("Health Research", "+6% health (max health) per level", 40, 3),
    LAB_ATTACK_SPEED("Rapid Breech", "+" + StrikeRate.pctText((StrikeRate.BREECH_MAX - 1) / 30) + " Strike Rate per level (x" + StrikeRate.multText(StrikeRate.BREECH_MAX) + " at level 30)", 30, 5),
    PROJECTILE_VELOCITY("Projectile Velocity", "+12% shot speed per level (after Instant Ember: +" + StrikeRate.pctText((StrikeRate.VELOCITY_MAX - 1) / 10) + " Strike Rate per level, x" + StrikeRate.multText(StrikeRate.VELOCITY_MAX) + " at level 10)", 10, 4),
    BOUNTY_BONUS("Ember Ledger", "+4% Ember per level (multiplies all Ember income)", 30, 8),
    CORE_YIELD("Ember Siphon", "+10% Ember per level", 20, 12),
    /** Retired in v11 (slots are bought with Diamonds). Kept so old saves parse; v11 turns its levels into slots. */
    BAY_EXPANSION("Bay Expansion", "Retired: research slots are now unlocked with Diamonds", 2, 20),
    /** 15 levels: L1 = 1.5x, L2 = 2x … L15 = 15x. 1x is always free (L0). Only one level runs at a time. */
    GAME_SPEED("Game Speed",
        "Each level unlocks the next game-speed button (level 1 = 1.5x, level 2 = 2x, …, level 15 = 15x). 1x is always free.", 15, 0),
    /** Meta lab: +0.02x research speed per level (x2.98 at 99). Does not speed up its own levels. */
    RESEARCH_SPEED("Mind of the Flame",
        "+0.02x research speed per level (x2.98 at max). Does not speed up its own levels.", 99, 0),
    /** Meta lab: -0.3% Ember cost per level (-29.7% at 99). Does not discount its own levels. */
    RESEARCH_DISCOUNT("Research Discount",
        "-0.3% research Ember cost per level (-29.7% at max). Does not discount its own levels.", 99, 0),
    /** 5 levels: L1 = boss every 9 waves … L5 = every 5. L0 (unresearched) stays every 10. */
    BOSS_FREQUENCY("Boss Frequency",
        "Each level makes the Boss appear one wave sooner (L0 = every 10 waves, L5 = every 5).", 5, 10),
    /** 10 levels (L0 = locked): restart the run on the same stage after the tower falls; see [AutoRestart]. */
    AUTO_RESTART("Auto Restart",
        "Restarts the run on the same stage by itself after the tower falls. Level 1 waits 60 min; level 10 waits 25 s.", 10, 15),
    /** 100 ranks: maximum waves a rift can jump (L1 = 15 … L100 = 150, valid sizes only). See [RiftLeap]. */
    CHRONO_LEAP("Chrono Leap",
        "The maximum waves a rift can jump when it opens. Rank 1 allows 15 waves; rank 100 allows 150. An opened rift is common (skips 15–25 waves), rare (45–65) or lucky (125–150).", 100, RiftLeap.GATE_WAVE),
    /** 100 ranks: chance a rift opens after a cleared wave (23/3000 per rank, 23/30 at 100). See [RiftLeap]. */
    RIFT_ODDS("Rift Odds",
        "Chance, after a wave is cleared, that a Chrono Leap rift opens. Rank 100 reaches 76.7%: 1 in 2 (50%) common, 1 in 6 (about 16.7%) rare and 1 in 10 (10%) lucky leaps at max Chrono Leap.", 100, RiftLeap.GATE_WAVE),
    /** 5 levels (L0 = locked): the run keeps playing after you leave the app, up to a longer time away per level. See [BackgroundPlay]. */
    GHOST_GARRISON("Ghost Garrison",
        "Your garrison keeps fighting while you are away: the run no longer pauses when you leave the app. Level 1 allows 30 min away; level 5 has no limit.", 5, BackgroundPlay.GATE_WAVE),
    /** 1 level: every Watchfire covers the whole field. Requires wave 80 and all 4 Watchfires. */
    WATCHFIRE_CONVERGENCE("Watchfire Convergence",
        "Every Watchfire covers the entire field. Four lights at max Strike then multiply every enemy by 5 × 5 × 5 × 5 = 625.", 1, 80),
    /** 25 levels (Core): shortens the wave spawn window from 26.00 s at level 0 down to 13.00 s at level 25. See [WaveTempo]. */
    WAVE_TEMPO("Wave Tempo",
        "Shortens the wave spawn window. Each wave spawns its mobs over 26.00 s at level 0, down to 13.00 s at level 25 at 1x speed.", WaveTempo.MAX_LEVEL, WaveTempo.GATE_WAVE),
    // Workshop Research Bay lines (one per ASSAULT / SHIELD / LEDGER upgrade).
    DAMAGE_EXT("Strike Research",
        "Adds +0.01% Strike damage per level (+1.00% at level 100).", 100, 0),
    ATTACK_SPEED_EXT("Strike Rate Research",
        "Adds +0.01% Strike Rate per level (+1.00% at level 100).", 100, 0),
    CRIT_CHANCE_EXT("Crit Chance Research",
        "Raises the Crit Chance workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    CRIT_FACTOR_EXT("Crit Factor Research",
        "Raises the Crit Factor workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    RANGE_EXT("Strike Distance Research",
        "Raises the Strike Distance workshop cap past its base maximum, up to 95% of the way to the top edge. Each level adds extra purchasable levels.", 10, 0),
    MULTISHOT_EXT("Legacy Extra Targets Research",
        "Retired workshop research line.", 10, 8),
    RAPID_FIRE_EXT("Firestorm Chance Research",
        "Adds +0.1% Firestorm trigger chance per level (+20% at level 200) toward the 28% trigger cap.", 200, 10),
    BOUNCE_SHOT_EXT("Legacy Jump Shot Research",
        "Retired workshop research line.", 10, 12),
    SUPER_CRIT_EXT("Super Crit Research",
        "Raises the Super Crit workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 25),
    REND_ARMOR_EXT("Legacy Armor Shred Research",
        "Retired workshop research line.", 10, 20),
    FIRESTRIKE_EXT("Firestrike Research",
        "Raises the Firestrike workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    CHAIN_BARRAGE_EXT("Chain Barrage Research",
        "Raises the Chain Barrage workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 8),
    FIRESTORM_EXT("Firestorm Duration Research",
        "Raises the Firestorm workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 10),
    RICOCHET_EXT("Ricochet Research",
        "Raises the Ricochet workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    ECHO_REACH_EXT("Echo Reach Research",
        "Raises the Echo Reach workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    CRIT_SURGE_EXT("Flashpoint Research",
        "Raises the Flashpoint workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 25),
    SHRED_ARMOR_EXT("Slagmelt Research",
        "Raises the Slagmelt workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    SPLASH_EXT("Splash Research",
        "Raises the Splash workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    TRUE_DAMAGE_EXT("True Damage Research",
        "Raises the True Damage workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 18),
    BURN_EXT("Burn Research",
        "Raises the Burn workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 16),
    HEAL_EXT("Heal Research",
        "Raises the Heal workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    BARRIER_EXT("Barrier Research",
        "Raises the Barrier workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    PLATING_EXT("Emberplate Research",
        "Adds +0.01% Emberplate per level (+1.00% at level 100).", 100, 3),
    COUNTERFIRE_EXT("Counterfire Research",
        "Raises the Counterfire workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 6),
    DRAIN_EXT("Drain Research",
        "Adds +0.5% Drain per level (+5.0% at level 10), stacked on top of the 5.0% Workshop cap (10.0% total). Does not raise the Workshop level cap.", 10, 10),
    REPULSE_EXT("Repulse Research",
        "Adds +1% Repulse chance per level (+10% at level 10), stacked on top of the 50% Workshop cap (60% total). Does not raise the Workshop level cap.", 10, 4),
    SATELLITES_EXT("Satellites Research",
        "Raises the Satellites workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    PULSE_EXT("Pulse Research",
        "Raises the Pulse workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 18),
    LAST_STAND_EXT("Last Stand Research",
        "Raises the Last Stand workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 25),
    FORTIFICATION_EXT("Fortification Research",
        "Raises the Fortification workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    RECONSTRUCTION_EXT("Phoenixwall Research",
        "Raises the Phoenixwall workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    CHARGES_EXT("Charges Research",
        "Raises the Charges workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    IMPACT_EXT("Impact Research",
        "Raises the Impact workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 4),
    SATELLITE_SPIN_EXT("Wisp Whirl Research",
        "Raises the Wisp Whirl workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    PULSE_REACH_EXT("Pulse Distance Research",
        "Raises the Pulse Distance workshop cap past its base maximum. Each of 20 levels adds 2 purchasable levels, up to L75 (100% of the way to the top edge).", 20, 18),
    CHARGE_DROP_EXT("Charge Drop Research",
        "Raises the Charge Drop workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    CHARGE_YIELD_EXT("Charge Yield Research",
        "Raises the Charge Yield workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    CHARGE_BLAST_EXT("Charge Blast Research",
        "Raises the Charge Blast workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    BOUNTY_GAIN_EXT("Ember Gain Research",
        "Raises the Ember Gain workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    TRIBUTE_EXT("Tribute Research",
        "Raises the Tribute workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    INTEREST_EXT("Interest Per Wave Research",
        "Raises the Interest Per Wave workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    FREE_ASSAULT_EXT("Free Assault Research",
        "Adds up to +32% Free Assault chance across 30 levels. Below 85% it raises the trigger chance; overflow past 85% pays bonus wave-end cash each wave. Does not raise the Workshop level cap.", 30, 8),
    FREE_SHIELD_EXT("Free Shield Research",
        "Adds up to +32% Free Shield chance across 30 levels. Below 85% it raises the trigger chance; overflow past 85% pays bonus wave-end cash each wave. Does not raise the Workshop level cap.", 30, 8),
    FREE_LEDGER_EXT("Free Vault Research",
        "Adds up to +32% Free Vault chance across 30 levels. Below 85% it raises the trigger chance; overflow past 85% pays bonus wave-end cash each wave. Does not raise the Workshop level cap.", 30, 8),
    D_WAVE_EXT("D-Wave Research",
        "Raises the D-Wave workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    RECOVERY_AMOUNT_EXT("Rekindle Research",
        "Raises the Rekindle workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 3),
    MAX_RECOVERY_EXT("Rekindle Cap Research",
        "Raises the Rekindle Cap workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 3),
    WAVE_STIPEND_EXT("Tribute Per Wave Research",
        "Raises the Tribute Per Wave workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    WAVE_BOUNTY_EXT("Wave Ember Research",
        "Raises the Wave Ember workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    PARCEL_CHANCE_EXT("Extra Heal Chance Research",
        "Raises the Extra Heal Chance workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 3),
    INTEREST_CAP_EXT("Interest Cap Research",
        "Raises the Interest Cap workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    BOSS_PARCEL_EXT("Boss Heal Chance Research",
        "Raises the Boss Heal Chance workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 10),
    ENEMY_FORCE_SKIP_EXT("Smokescreen Research",
        "Raises the Smokescreen workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    ENEMY_BULK_SKIP_EXT("Firebreak Research",
        "Raises the Firebreak workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),

    // Overdrive lines (1.3.16): nine always-open lines, 1,000 levels each, ×100 to the stat at L1000 (see [Overdrive]).
    OD_DAMAGE("Strike Overdrive", "Multiplies damage per shot. Smooth curve: ×100 at level 1000 (×1.0046 per level).", 1000, 0),
    OD_FIRE_RATE("Strike Rate Overdrive", "Multiplies shots per second. ×" + StrikeRate.multText(StrikeRate.OVERDRIVE_MAX) + " at level 1000. Sustained Strike Rate tops out at 198 shots per second; Firestorm bursts go above that.", 1000, 0),
    OD_RANGE("Strike Distance Overdrive", "Multiplies tower Strike Distance (stops growing at 95% of the way to the top edge). ×100 at level 1000.", 1000, 0),
    OD_HULL("Health Overdrive", "Multiplies Health (max health). ×100 at level 1000.", 1000, 0),
    OD_REPAIR("Heal Overdrive", "Multiplies Heal (health per second; the 2.8% of max health/s ceiling still applies). ×100 at level 1000.", 1000, 0),
    OD_BARRIER("Barrier Overdrive", "Multiplies Barrier damage reduction (the Barrier cap still applies). ×100 at level 1000.", 1000, 0),
    OD_EMBER("Ember Gain Overdrive", "Multiplies the Ember Gain stat (all Ember income). ×100 at level 1000.", 1000, 0),
    OD_TRIBUTE("Tribute Overdrive", "Multiplies the Tribute stat (all cash income). ×100 at level 1000.", 1000, 0),
    OD_INTEREST("Interest Overdrive", "Multiplies Interest Per Wave (the 10% interest cap still applies). ×100 at level 1000.", 1000, 0),
    /** 4 levels (L0 = x1 only): unlocks the in-run bulk-buy multipliers one tier per level. See [BellowsDraw]. */
    /** Blessings: +1 blessing choice per level (2 choices by default, 4 at level 2). See [Blessings]. */
    BLESSING_CHOICES("Blessing Choices",
        "Offers one more Blessing to pick from per level. Runs offer 2 choices by default, up to 4 at level 2.", 2, 100),
    /** Blessings: +1% to every Standard Blessing effect per level (+25% at level 25). */
    BLESSING_STANDARD_BONUS("Standard Blessing Bonus",
        "Strengthens every Standard Blessing by 1% per level (+25% at level 25).", 25, 100),
    /** Blessings: improves Trade-Off Blessings, +3% to the gain and -3% off the cost per level. */
    BLESSING_TRADE_OFF_MASTERY("Trade-Off Blessing Mastery",
        "Improves every Trade-Off Blessing: the gain grows 3% and the cost shrinks 3% per level.", 10, 100),
    /** Blessings: 1 level, grants one Blessing choice at the start of every run. */
    FIRST_BLESSING("First Blessing Choice",
        "Grants one Blessing choice at the start of every run.", 1, 100),
    /** Blessings: each level lets you ban one more blessing from being offered (up to 5). */
    BAN_BLESSINGS("Ban Blessings",
        "Lets you ban Blessings so they are never offered. Each level adds one ban slot, up to 5.", 5, 100),
    /** Blessings: 1 level, unlocks Auto-Pick with an on/off toggle in the Active Blessings panel. */
    BLESSING_AUTO_PICK("Auto-Pick Blessings",
        "Unlocks Auto-Pick: waiting Blessing choices are picked for you (Ancient Blessings first, then Standard, then Trade-Off). Toggle it in the Active Blessings panel.", 1, 100),
    BELLOWS_DRAW("Multi-Buy",
        "Unlock bigger buy multipliers during runs. Level 1 unlocks x10, level 2 x25, level 3 x50, level 4 x100 and Max. Runs start with x1 only.", 4, BellowsDraw.GATE_WAVE),
    FORGE_EXT("The Forge Research",
        "Each of 100 levels adds +0.5% to The Forge multiplier (×1.50 at max).", 100, 30),

    // Ancient Research Bay lines (Requisition / Hive): added after the Mithril Duration / Cooldown stats.
    /** 12 levels: +5 s Requisition uptime per level (+60 s at 12), taking the maxed 60 s Mithril Duration to 120 s. */
    REQUISITION_DURATION("Requisition Duration Research",
        "Adds +5 s to Requisition's Duration per level: +60 s at level 12. With the Mithril Duration maxed at 60 s, Requisition stays active for 120 s (2 minutes).", 12, 20),
    /** 10 levels: -2 s Requisition cooldown per level (-20 s at 10), taking the maxed 60 s Mithril Cooldown to 40 s. */
    REQUISITION_COOLDOWN("Requisition Cooldown Research",
        "Cuts 2 s off Requisition's Cooldown per level: -20 s at level 10. With the Mithril Cooldown maxed at 60 s, Requisition fires every 40 s.", 10, 20),
    /** 12 levels: +5 s Hive uptime per level (+60 s at 12), taking the maxed 60 s Mithril Duration to 120 s. */
    HIVE_DURATION("Hive Duration Research",
        "Adds +5 s to Hive's Duration per level: +60 s at level 12. With the Mithril Duration maxed at 60 s, Hive stays active for 120 s (2 minutes).", 12, 20),
    /** 10 levels: -2 s Hive cooldown per level (-20 s at 10), taking the maxed 60 s Mithril Cooldown to 40 s. */
    HIVE_COOLDOWN("Hive Cooldown Research",
        "Cuts 2 s off Hive's Cooldown per level: -20 s at level 10. With the Mithril Cooldown maxed at 60 s, Hive fires every 40 s.", 10, 20),
    /** 15 levels: -2 s Magma Pool cooldown per level (-30 s at 15), taking the maxed 40 s Mithril Cooldown to 10 s. */
    MAGMA_COOLDOWN("Magma Pool Cooldown Research",
        "Cuts 2 s off Magma Pool's Cooldown per level: -30 s at level 15. With the Mithril Cooldown maxed at 40 s, Magma Pool fires every 10 s.", 15, 20),
    /** 10 levels: +2.5% Ashfall coverage per level (+25% at 10), taking the maxed 60% Mithril Coverage to 85% of the field. */
    // Dec 22, 2026: Pulse split. Old "Pulse Research" levels move here (save key PULSE_EXT kept on the old line).
    PULSE_DAMAGE_EXT("Pulse Damage Research",
        "Raises the Pulse Damage workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 18),
    ASHFALL_COVERAGE("Ashfall Coverage Research",
        "Adds +2.5% of the field to Ashfall's Coverage per level: +25% at level 10. With the Mithril Coverage maxed at 60%, Ashfall covers 85% of the field.", 10, 20);

    /**
     * Key this project is stored under in saves. Normally the enum name; D-Wave Research keeps its legacy key
     * "ENEMY_DEGRADE_EXT" so existing saves keep their levels after the 1.3.46 identifier rename.
     */
    val saveKey: String get() = if (this == D_WAVE_EXT) "ENEMY_DEGRADE_EXT" else name

    companion object {
        /** Research Bay lines for Blessings were stored under earlier keys; map them so existing saves keep their levels. */
        private val LEGACY_BLESSING_KEYS = mapOf(
            "CRUCIBLE_BOON_CHOICES" to BLESSING_CHOICES,
            "CRUCIBLE_STANDARD_BONUS" to BLESSING_STANDARD_BONUS,
            "CRUCIBLE_TRADE_OFF_MASTERY" to BLESSING_TRADE_OFF_MASTERY,
            "CRUCIBLE_FIRST_BOON" to FIRST_BLESSING,
            "CRUCIBLE_BAN_BOONS" to BAN_BLESSINGS,
            "CRUCIBLE_AUTO_PICK" to BLESSING_AUTO_PICK,
        )

        /** Heal Research was stored as CORE_REPAIR_EXT before the Heal rename; map it so existing saves keep their levels. */
        private val LEGACY_HEAL_KEYS = mapOf(
            "CORE_REPAIR_EXT" to HEAL_EXT,
        )

        /** The Forge Research line was stored under its earlier key; map it so existing saves keep their level. */
        private val LEGACY_FORGE_KEYS = mapOf(
            "EMBERFORGE_EXT" to FORGE_EXT,
        )

        /** Resolves a stored research key, including the earlier Blessings keys, or null if unknown. */
        fun fromSaveKey(raw: String): ResearchProject? =
            entries.firstOrNull { it.saveKey == raw } ?: LEGACY_BLESSING_KEYS[raw] ?: LEGACY_FORGE_KEYS[raw]
                ?: LEGACY_HEAL_KEYS[raw]

        /** Moves levels stored under the earlier Blessings keys onto the current keys. */
        fun migrateLegacyBlessingKeys(research: MutableMap<String, Int>) {
            for ((old, p) in LEGACY_BLESSING_KEYS) research.remove(old)?.let { research[p.saveKey] = maxOf(research[p.saveKey] ?: 0, it) }
        }

        /** Moves levels stored under the earlier Heal Research key onto the current key. */
        fun migrateLegacyHealKeys(research: MutableMap<String, Int>) {
            for ((old, p) in LEGACY_HEAL_KEYS) research.remove(old)?.let { research[p.saveKey] = maxOf(research[p.saveKey] ?: 0, it) }
        }

        /** Moves the level stored under the earlier The Forge Research key onto the current key. */
        fun migrateLegacyForgeKeys(research: MutableMap<String, Int>) {
            for ((old, p) in LEGACY_FORGE_KEYS) research.remove(old)?.let { research[p.saveKey] = maxOf(research[p.saveKey] ?: 0, it) }
        }
    }

    /** True for the 55 Workshop research lines. */
    val isWorkshopLine: Boolean get() = name.endsWith("_EXT")
    val isRetired: Boolean get() = this == BAY_EXPANSION || this == BOUNTY_GAIN_EXT ||
        this == TRUE_DAMAGE_EXT || this == PULSE_EXT || (WorkshopLabs.upgradeOf(this)?.retired == true)
    /** One of the nine Overdrive lines. */
    val isOverdrive: Boolean get() = name.startsWith("OD_")
    val isMeta: Boolean get() = this == RESEARCH_SPEED || this == RESEARCH_DISCOUNT
    /** One of the Ancient Research Bay lines (Requisition / Hive Duration / Cooldown, Magma Pool Cooldown, Ashfall Coverage). */
    val isAncientLine: Boolean get() = this == REQUISITION_DURATION || this == REQUISITION_COOLDOWN || this == HIVE_DURATION || this == HIVE_COOLDOWN ||
        this == MAGMA_COOLDOWN || this == ASHFALL_COVERAGE

    val maxLevel: Int get() = WorkshopLabs.upgradeOf(this)?.let { WorkshopLabs.lineLevels(it) }
        ?: ForgeLabs.upgradeOf(this)?.let { ForgeLabs.lineLevels(it) }
        ?: baseMaxLevel

    val description: String get() = when (this) {
        RAPID_FIRE_EXT, REPULSE_EXT, DRAIN_EXT,
        FREE_ASSAULT_EXT, FREE_SHIELD_EXT, FREE_LEDGER_EXT,
        DAMAGE_EXT, ATTACK_SPEED_EXT, PLATING_EXT -> baseDescription
        else -> WorkshopLabs.upgradeOf(this)?.let { u ->
            "Deep research: each of ${WorkshopLabs.lineLevels(u)} levels adds +${WorkshopLabs.extrasPerLevel(u)} " +
                "${u.label} Workshop levels past the base cap of ${u.maxLevel}."
        } ?: baseDescription
    }

    /**
     * Research Bay group this line is listed under. Workshop Research Bay lines follow
     * their upgrade's workshop tab automatically, so a new upgrade appears in the
     * matching Bay group as soon as it is wired in [WorkshopLabs.PROJECTS].
     * Unique labs and Overdrives have a fixed category; everything else is Core.
     */
    val tab: ResearchTab get() {
        WorkshopLabs.upgradeOf(this)?.let { return ResearchTab.valueOf(it.tab.name) }
        ForgeLabs.upgradeOf(this)?.let { return ResearchTab.FORGE }
        return when (this) {
            LAB_DAMAGE, LAB_ATTACK_SPEED, LIGHT_SPEED_SHOTS, PROJECTILE_VELOCITY,
            OD_DAMAGE, OD_FIRE_RATE, OD_RANGE -> ResearchTab.ASSAULT
            LAB_HEALTH, OD_HULL, OD_REPAIR, OD_BARRIER -> ResearchTab.SHIELD
            STARTING_CASH, BOUNTY_BONUS, CORE_YIELD,
            OD_EMBER, OD_TRIBUTE, OD_INTEREST -> ResearchTab.LEDGER
            else -> ResearchTab.CORE
        }
    }

    /**
     * Brief one-line explanation shown inside this line's Research Bay tile (Dec 26, 2026): what one level does.
     * Kept to [TILE_LINE_MAX] characters so it fits one line of a three-across tile on a phone.
     */
    val tileLine: String get() = when (this) {
        LIGHT_SPEED_SHOTS -> "Shots hit instantly"
        STARTING_CASH -> "+30 starting cash"
        LAB_DAMAGE -> "+6% Strike damage"
        LAB_HEALTH -> "+6% max Health"
        LAB_ATTACK_SPEED -> "+" + StrikeRate.pctText((StrikeRate.BREECH_MAX - 1) / 30) + " Strike Rate"
        PROJECTILE_VELOCITY -> "+12% shot speed"
        BOUNTY_BONUS -> "+4% all Ember earned"
        CORE_YIELD -> "+10% all Ember earned"
        GAME_SPEED -> "Unlocks faster speeds"
        RESEARCH_SPEED -> "+0.02x research speed"
        RESEARCH_DISCOUNT -> "-0.3% research cost"
        BOSS_FREQUENCY -> "Bosses 1 wave sooner"
        AUTO_RESTART -> "Restarts runs for you"
        CHRONO_LEAP -> "Longer wave leaps"
        RIFT_ODDS -> "Leaps open more often"
        GHOST_GARRISON -> "Runs go on while away"
        WATCHFIRE_CONVERGENCE -> "Lights cover the field"
        WAVE_TEMPO -> "-0.52 s wave spawn time"
        BELLOWS_DRAW -> "Unlocks bigger buy sizes"
        BLESSING_CHOICES -> "+1 Blessing to pick from"
        BLESSING_STANDARD_BONUS -> "+1% Standard Blessings"
        BLESSING_TRADE_OFF_MASTERY -> "+3% gain, -3% cost"
        FIRST_BLESSING -> "Start with a Blessing"
        BAN_BLESSINGS -> "+1 Blessing ban slot"
        BLESSING_AUTO_PICK -> "Picks Blessings for you"
        OD_DAMAGE -> "Multiplies Strike"
        OD_FIRE_RATE -> "Multiplies Strike Rate"
        OD_RANGE -> "Multiplies Distance"
        OD_HULL -> "Multiplies max Health"
        OD_REPAIR -> "Multiplies Heal"
        OD_BARRIER -> "Multiplies Barrier"
        OD_EMBER -> "Multiplies Ember Gain"
        OD_TRIBUTE -> "Multiplies Tribute"
        OD_INTEREST -> "Multiplies Interest"
        FORGE_EXT -> "+0.5% The Forge output"
        REQUISITION_DURATION -> "+5 s Requisition time"
        REQUISITION_COOLDOWN -> "-2 s Requisition wait"
        HIVE_DURATION -> "+5 s Hive time"
        HIVE_COOLDOWN -> "-2 s Hive cooldown"
        MAGMA_COOLDOWN -> "-2 s Magma Pool wait"
        ASHFALL_COVERAGE -> "+2.5% Ashfall coverage"
        DAMAGE_EXT -> "+0.01% Strike damage"
        ATTACK_SPEED_EXT -> "+0.01% Strike Rate"
        PLATING_EXT -> "+0.01% Emberplate"
        RAPID_FIRE_EXT -> "+0.1% Firestorm chance"
        DRAIN_EXT -> "+0.5% Drain"
        REPULSE_EXT -> "+1% Repulse chance"
        FREE_ASSAULT_EXT -> "Raises Free Assault odds"
        FREE_SHIELD_EXT -> "Raises Free Shield odds"
        FREE_LEDGER_EXT -> "Raises Free Vault odds"
        else -> WorkshopLabs.upgradeOf(this)?.let {
            "+" + WorkshopLabs.extrasPerLevel(it) + " " + tileCapName(it) + " max Lv"
        } ?: baseDescription
    }

    /** Short caption on a Research Bay tile. The tile's tag stays [label] so tests stay unique. */
    val shortName: String get() = when (this) {
        LIGHT_SPEED_SHOTS -> "Instant"
        STARTING_CASH -> "Start Cash"
        LAB_DAMAGE -> "Rounds"
        LAB_HEALTH -> "Health Lab"
        LAB_ATTACK_SPEED -> "Breech"
        PROJECTILE_VELOCITY -> "Velocity"
        BOUNTY_BONUS -> "Ledger"
        CORE_YIELD -> "Siphon"
        GAME_SPEED -> "Game Speed"
        RESEARCH_SPEED -> "Mind"
        RESEARCH_DISCOUNT -> "Discount"
        BOSS_FREQUENCY -> "Bosses"
        AUTO_RESTART -> "Restart"
        CHRONO_LEAP -> "Leap"
        RIFT_ODDS -> "Rift"
        GHOST_GARRISON -> "Garrison"
        WATCHFIRE_CONVERGENCE -> "Watchfire"
        WAVE_TEMPO -> "Tempo"
        BELLOWS_DRAW -> "Multi-Buy"
        BLESSING_CHOICES -> "Blessing Choices"
        BLESSING_STANDARD_BONUS -> "Blessing Bonus"
        BLESSING_TRADE_OFF_MASTERY -> "Trade-Off"
        FIRST_BLESSING -> "First Blessing"
        BAN_BLESSINGS -> "Ban Blessings"
        BLESSING_AUTO_PICK -> "Auto-Pick"
        OD_DAMAGE -> "Strike OD"
        OD_FIRE_RATE -> "Rate OD"
        OD_RANGE -> "Strike Distance OD"
        OD_HULL -> "Health OD"
        OD_REPAIR -> "Heal OD"
        OD_BARRIER -> "Barrier OD"
        OD_EMBER -> "Ember OD"
        OD_TRIBUTE -> "Tribute OD"
        OD_INTEREST -> "Interest OD"
        FORGE_EXT -> "The Forge"
        REQUISITION_DURATION -> "Req Uptime"
        REQUISITION_COOLDOWN -> "Req Cool"
        HIVE_DURATION -> "Hive Uptime"
        HIVE_COOLDOWN -> "Hive Cool"
        MAGMA_COOLDOWN -> "Pool Cool"
        ASHFALL_COVERAGE -> "Ash Cover"
        else -> WorkshopLabs.upgradeOf(this)?.let { shortUpgradeLabel(it.label) } ?: label
    }

    /**
     * Base Ember cost of researching level [level] -> [level] + 1, before Research Discount.
     * Workshop lines: 1,000 x g^L with g chosen so the last level of any line costs 1e9x the first
     * (escalating, finite at every level). Meta labs: 20,000 / 25,000 x 1.17^L.
     */
    fun emberCost(level: Int): Double = when {
        this == LIGHT_SPEED_SHOTS -> 3_000_000.0
        this == WATCHFIRE_CONVERGENCE -> 8_000_000.0
        this == BAY_EXPANSION -> 250_000.0 * 8.0.pow(level)
        this == GAME_SPEED -> GameSpeeds.emberCost(level + 1)   // researching L (0-based) buys research level L+1
        this == RESEARCH_SPEED -> floor(20_000.0 * 1.17.pow(level))
        this == RESEARCH_DISCOUNT -> floor(25_000.0 * 1.17.pow(level))
        this == BOSS_FREQUENCY -> BossFrequency.emberCost(level)
        this == AUTO_RESTART -> AutoRestart.emberCost(level)
        this == GHOST_GARRISON -> BackgroundPlay.emberCost(level)
        this == CHRONO_LEAP || this == RIFT_ODDS -> RiftLeap.emberCost(level)
        this == WAVE_TEMPO -> WaveTempo.emberCost(level)
        this == BELLOWS_DRAW -> BellowsDraw.emberCost(level)
        BlessingResearch.isBlessingLine(this) -> BlessingResearch.emberCost(this, level)
        isAncientLine -> floor(ANCIENT_LINE_BASE_EMBER * 1.6.pow(level))
        isOverdrive -> Overdrive.emberCost(level)
        isWorkshopLine -> floor(WORKSHOP_LINE_BASE_EMBER * 1e9.pow(level.coerceAtLeast(0).toDouble() / maxLevel))
        else -> floor(baseEmber() * 1.55.pow(level))
    }

    /**
     * Base duration of level [level] -> [level] + 1, before Mind of the Flame.
     * Assault / Shield / Vault workshop lines (1.3.64): L1 3 min, L2 15 min, L3 45 min, L4 1 h,
     * L5 1.5 h, L6 2.5 h, L7 4 h, L8 5.5 h, L9 7.5 h, L10 10 h, then geometrically from 10 h at L10
     * to 7 days at the last level. The Forge Research keeps 10 min at L0 growing to 7 days.
     * Meta labs: 30 min x 1.06^L (about 6.3 days at L98).
     */
    fun durationMs(level: Int): Long = when {
        this == LIGHT_SPEED_SHOTS -> 20 * HOUR
        this == WATCHFIRE_CONVERGENCE -> 48 * HOUR
        this == BAY_EXPANSION -> (12 + 12 * level) * HOUR
        this == GAME_SPEED -> GameSpeeds.durationMs(level + 1)
        this == BOSS_FREQUENCY -> BossFrequency.durationMs(level)
        this == AUTO_RESTART -> AutoRestart.durationMs(level)
        this == GHOST_GARRISON -> BackgroundPlay.durationMs(level)
        this == CHRONO_LEAP || this == RIFT_ODDS -> RiftLeap.durationMs(level)
        this == WAVE_TEMPO -> WaveTempo.durationMs(level)
        this == BELLOWS_DRAW -> BellowsDraw.durationMs(level)
        BlessingResearch.isBlessingLine(this) -> BlessingResearch.durationMs(this, level)
        isAncientLine -> (2.0 * HOUR * 1.35.pow(level)).toLong().coerceAtMost(MAX_LINE_MS)
        isOverdrive -> Overdrive.durationMs(level)
        isMeta -> (30.0 * 1.06.pow(level) * MIN).toLong().coerceAtMost(MAX_LINE_MS)
        isWorkshopLine && tab != ResearchTab.FORGE -> workshopTabLineDurationMs(level)
        // The Forge Research keeps the old 10 min -> 7 day geometric curve.
        isWorkshopLine -> (10.0 * MIN * (MAX_LINE_MS / (10.0 * MIN)).pow(level.coerceAtLeast(0).toDouble() / (maxLevel - 1).coerceAtLeast(1)))
            .toLong().coerceIn(10 * MIN, MAX_LINE_MS)
        else -> (baseMinutes() * 1.32.pow(level) * MIN).toLong().coerceAtMost(72 * HOUR)
    }

    /**
     * 1.3.64 research time curve for Assault, Shield and Vault workshop lines.
     * [level] is 0-based: level 0 researches L1.
     */
    private fun workshopTabLineDurationMs(level: Int): Long {
        val l = level.coerceAtLeast(0)
        if (l < WORKSHOP_EARLY_MS.size) return WORKSHOP_EARLY_MS[l]
        val last = (maxLevel - 1).coerceAtLeast(WORKSHOP_EARLY_MS.size)
        val t = (l - (WORKSHOP_EARLY_MS.size - 1)).toDouble() / (last - (WORKSHOP_EARLY_MS.size - 1)).coerceAtLeast(1)
        val start = 10.0 * HOUR
        return (start * (MAX_LINE_MS / start).pow(t)).toLong().coerceIn(10 * HOUR, MAX_LINE_MS)
    }

    private fun baseEmber() = when (this) {
        STARTING_CASH -> 400.0; LAB_DAMAGE -> 600.0; LAB_HEALTH -> 600.0
        LAB_ATTACK_SPEED -> 900.0; PROJECTILE_VELOCITY -> 800.0; BOUNTY_BONUS -> 1500.0
        CORE_YIELD -> 3000.0; else -> 1000.0
    }

    private fun baseMinutes() = when (this) {
        STARTING_CASH -> 5.0; LAB_DAMAGE -> 10.0; LAB_HEALTH -> 10.0; LAB_ATTACK_SPEED -> 15.0
        PROJECTILE_VELOCITY -> 12.0; BOUNTY_BONUS -> 20.0; CORE_YIELD -> 30.0; else -> 10.0
    }

    /** Multiplicative effect (or additive amount for STARTING_CASH / slots). */
    fun effect(level: Int): Double = when (this) {
        LIGHT_SPEED_SHOTS, WATCHFIRE_CONVERGENCE -> if (level > 0) 1.0 else 0.0
        STARTING_CASH -> 30.0 * level
        LAB_DAMAGE, LAB_HEALTH -> 1 + 0.06 * level
        LAB_ATTACK_SPEED -> StrikeRate.breech(level)
        PROJECTILE_VELOCITY -> 1 + 0.12 * level
        BOUNTY_BONUS -> 1 + 0.04 * level
        CORE_YIELD -> 1 + 0.10 * level
        BAY_EXPANSION -> level.toDouble()
        GAME_SPEED -> (1 + level).toDouble()   // max unlocked speed multiplier
        RESEARCH_SPEED -> 1 + 0.02 * level.coerceIn(0, 99)
        RESEARCH_DISCOUNT -> 1 - 0.003 * level.coerceIn(0, 99)
        BOSS_FREQUENCY -> BossFrequency.interval(level).toDouble()
        CHRONO_LEAP -> RiftLeap.maxWaves(level).toDouble()
        RIFT_ODDS -> RiftLeap.chance(level)
        WAVE_TEMPO -> WaveTempo.waveSeconds(level).toDouble()    // wave spawn window in seconds at 1x
        OD_FIRE_RATE -> StrikeRate.overdrive(level)
        OD_DAMAGE, OD_RANGE, OD_HULL, OD_REPAIR, OD_BARRIER, OD_EMBER, OD_TRIBUTE, OD_INTEREST -> Overdrive.mult(level)
        FORGE_EXT -> ForgeLabs.effect(ForgeUpgrade.FORGE, level)
        else -> level.toDouble()               // Workshop Research Bay level
    }

    /**
     * Research Bay value text after Enhancement. Starting Cash is a magnitude and is
     * multiplied. Labs that already compose with Enhancement in [TowerStats] show the
     * current multiplier and the Enhancement factor so the player can see both.
     */
    fun formatEnhanced(level: Int, enh: Double): String {
        val e = effect(level)
        return when (this) {
            STARTING_CASH -> {
                val total = e * enh
                if (enh == 1.0) "+${NumberFormat.compact(e)} opening cash"
                else "+${NumberFormat.compact(e)} ×${"%.2f".format(enh)} = +${NumberFormat.compact(total)} opening cash"
            }
            LAB_DAMAGE, LAB_HEALTH ->
                "x${"%.2f".format(e)} lab" + if (enh != 1.0) " · The Forge ×${"%.2f".format(enh)} also applies to the resulting stat" else ""
            OD_DAMAGE, OD_FIRE_RATE, OD_RANGE, OD_HULL, OD_REPAIR, OD_BARRIER, OD_EMBER, OD_TRIBUTE, OD_INTEREST ->
                "Now ×${"%.3f".format(e)}"
            BOUNTY_BONUS, CORE_YIELD ->
                "x${"%.2f".format(e)} Ember" + if (enh != 1.0) " · The Forge ×${"%.2f".format(enh)} also applies to all Ember income" else ""
            FORGE_EXT -> "x${"%.2f".format(e)} The Forge multiplier"
            REPULSE_EXT -> "+${"%.0f".format(WorkshopLabs.repulseResearchBonus(level) * 100)}% Repulse chance (up to +10% on top of the 50% Workshop cap)"
            DRAIN_EXT -> "+${"%.1f".format(WorkshopLabs.drainResearchBonus(level) * 100)}% Drain (up to +5.0% on top of the 5.0% Workshop cap)"
            DAMAGE_EXT -> "×${"%.4f".format(WorkshopLabs.uncappedResearchMultiplier(Upgrade.DAMAGE, level))} Strike damage"
            ATTACK_SPEED_EXT -> "×${"%.4f".format(WorkshopLabs.uncappedResearchMultiplier(Upgrade.ATTACK_SPEED, level))} Strike Rate"
            PLATING_EXT -> "×${"%.4f".format(WorkshopLabs.uncappedResearchMultiplier(Upgrade.PLATING, level))} Emberplate"
            FREE_ASSAULT_EXT, FREE_SHIELD_EXT, FREE_LEDGER_EXT -> {
                val u = WorkshopLabs.upgradeOf(this)!!
                val bonus = WorkshopLabs.freeChanceResearchBonus(u, level)
                "+${"%.1f".format(bonus * 100)}% free-upgrade chance (overflow past 85% pays bonus wave-end cash)"
            }
            else -> ""
        }
    }
}

/**
 * Game-speed button: 1x is always free (research level 0). A single Research Bay
 * project, [ResearchProject.GAME_SPEED], has 15 levels: L1 = 1.5x, L2 = 2x, L3 = 3x … L15 = 15x
 * (capped at 15x since 1.3.61). Durations follow the owner's schedule:
 * 1 min, 5 min, 30 min, 1 h, 10 h, 30 h, 90 h, then x1.1 per level (see [GameSpeeds.durationMs]).
 *
 * Pre-v8 saves had one project per speed (`GAME_SPEED_2X` … `GAME_SPEED_15X`);
 * [SaveMigrations] folds those into this single level.
 */
/**
 * Boss Frequency research. Level 0 (the default for every existing save) keeps the
 * historical "every 10 waves" schedule. Each level shortens the gap by one wave,
 * down to every 5 at level 5. Ember costs escalate like the early Game Speed chain
 * but sit a little higher, because more bosses means more loot.
 */
object BossFrequency {
    const val MAX_LEVEL = 5
    const val DEFAULT_INTERVAL = 10
    const val MIN_INTERVAL = 5
    val PROJECT: ResearchProject get() = ResearchProject.BOSS_FREQUENCY

    fun interval(level: Int): Int =
        (DEFAULT_INTERVAL - level.coerceIn(0, MAX_LEVEL)).coerceAtLeast(MIN_INTERVAL)

    fun interval(save: SaveData): Int = interval(save.level(PROJECT))

    /** Base Ember cost of researching level [level] -> [level] + 1, before Research Discount. */
    fun emberCost(level: Int): Double = when (level.coerceAtLeast(0)) {
        0 -> 500_000.0
        1 -> 1_500_000.0
        2 -> 4_000_000.0
        3 -> 10_000_000.0
        else -> 25_000_000.0
    }

    /** Base duration of level [level] -> [level] + 1 (1 day, 2 days, …, 5 days), before Mind of the Flame. */
    fun durationMs(level: Int): Long = (level + 1).coerceIn(1, MAX_LEVEL) * GameSpeeds.DAY_MS

    fun rowDescription(save: SaveData): String {
        val lvl = save.level(PROJECT).coerceIn(0, MAX_LEVEL)
        val current = interval(lvl)
        if (lvl >= MAX_LEVEL) return "Boss Frequency — every $current waves (complete)."
        val next = interval(lvl + 1)
        return "Boss Frequency — every $current waves; next: every $next waves."
    }
}

object GameSpeeds {
    const val DAY_MS = 24L * 60 * 60 * 1000
    const val MAX_LEVEL = 15
    /**
     * Every speed the button can cycle, in ascending order: index = research level.
     * L0 1x, L1 1.5x, L2 2x, L3 3x, …, L15 15x (1.3.61: capped at 15x, 1.5x inserted at L1).
     */
    val SPEEDS = floatArrayOf(1f, 1.5f, 2f, 3f, 4f, 5f, 6f, 7f, 8f, 9f, 10f, 11f, 12f, 13f, 14f, 15f)
    const val MAX_SPEED = 15f
    val PROJECT: ResearchProject get() = ResearchProject.GAME_SPEED
    /** Old v7 per-speed research keys, used only by the v8 migration. */
    val OLD_KEYS = (2..15).map { "GAME_SPEED_${it}X" }
    fun oldKeySpeed(name: String): Int? {
        if (!name.startsWith("GAME_SPEED_") || !name.endsWith("X") || name == "GAME_SPEED") return null
        return name.removePrefix("GAME_SPEED_").removeSuffix("X").toIntOrNull()?.takeIf { it in 2..15 }
    }

    /**
     * Duration curve for research level [level]:
     * L1 (1.5x) 1 min, L2 (2x) 5 min, L3 (3x) 30 min, L4 (4x) 1 h, L5 (5x) 10 h, L6 (6x) 30 h,
     * L7 (7x) 90 h; L8 (8x) onward is the previous level x1.1 (L8 99 h ... L14 175.38 h, L15 192.92 h).
     */
    private val MINUTE_MS = 60_000L
    private val HOUR_MS = 60 * MINUTE_MS
    fun durationMs(level: Int): Long {
        return when {
            level == 1 -> 1 * MINUTE_MS
            level == 2 -> 5 * MINUTE_MS
            level == 3 -> 30 * MINUTE_MS
            level == 4 -> 1 * HOUR_MS
            level == 5 -> 10 * HOUR_MS
            level == 6 -> 30 * HOUR_MS
            level == 7 -> 90 * HOUR_MS
            level in 8..MAX_LEVEL -> Math.round(90.0 * 1.1.pow(level - 7) * HOUR_MS)
            else -> 0L
        }
    }
    /** Wall-clock duration in days of research level [level] (derived from [durationMs]). */
    fun durationDays(level: Int): Double = durationMs(level).toDouble() / DAY_MS

    /**
     * Ember cost of research level [level] (1..15). L1 150, L2 1,500, L3 20,000, L4 100,000,
     * L5 250,000, L6 1,000,000; L7..L15 grow x2.5 per level: round(1,000,000 x 2.5^(level-6)),
     * so L15 = 3,814,697,266.
     */
    fun emberCost(level: Int): Double = when (level) {
        1 -> 150.0; 2 -> 1_500.0; 3 -> 20_000.0; 4 -> 100_000.0
        5 -> 250_000.0; 6 -> 1_000_000.0
        in 7..MAX_LEVEL -> Math.round(1_000_000.0 * 2.5.pow(level - 6)).toDouble()
        else -> 0.0
    }
    /** Ember price paid in 1.3.60 and earlier for the old per-speed project unlocking [oldSpeed]x (v7 refunds only). */
    fun legacyEmberCost(oldSpeed: Int): Double = when (oldSpeed) {
        2 -> 250_000.0; 3 -> 750_000.0; 4 -> 1_500_000.0; 5 -> 3_000_000.0
        6 -> 6_000_000.0; 7 -> 12_000_000.0; 8 -> 25_000_000.0; 9 -> 50_000_000.0
        10 -> 100_000_000.0; 11 -> 200_000_000.0; 12 -> 400_000_000.0
        13 -> 800_000_000.0; 14 -> 1_500_000_000.0; 15 -> 3_000_000_000.0
        else -> 0.0
    }
    /** Pre-v10 second-currency (Cores) cost, used only when refunding gapped v7 game-speed timers. */
    fun legacyCoreCost(speed: Int): Long = when (speed) {
        2 -> 15; 3 -> 25; 4 -> 40; 5 -> 60; 6 -> 90; 7 -> 130
        8 -> 180; 9 -> 250; 10 -> 350; 11 -> 500; 12 -> 700
        13 -> 1_000; 14 -> 1_400; 15 -> 2_000
        else -> 0
    }

    fun formatEmber(v: Double): String {
        val n = v.toLong()
        val s = n.toString()
        return s.reversed().chunked(3).joinToString(",").reversed()
    }
    /** Speed multiplier unlocked at research level [level] (L0 1x, L1 1.5x, L2 2x … L15 15x). */
    fun speedAtLevel(level: Int): Float = SPEEDS[level.coerceIn(0, MAX_LEVEL)]

    /** "1x", "1.5x", "2x" … "15x": whole numbers without ".0". */
    fun label(speed: Float): String =
        if (speed == Math.floor(speed.toDouble()).toFloat()) "${speed.toInt()}x" else "${speed}x"

    /** Research Bay row: current cap and the next level's time. */
    fun rowDescription(save: SaveData): String {
        val lvl = level(save)
        val current = label(speedAtLevel(lvl))
        if (lvl >= MAX_LEVEL) return "Game Speed — up to $current (complete). 1x is always free."
        val next = label(speedAtLevel(lvl + 1))
        return "Game Speed — up to $current; next: $next, ${NumberFormat.duration(durationMs(lvl + 1))}"
    }

    fun level(save: SaveData) = save.level(PROJECT).coerceIn(0, MAX_LEVEL)
    /** Highest researched speed (1x at L0, 1.5x at L1, 15x at L15). */
    fun maxUnlockedSpeed(save: SaveData): Float = speedAtLevel(level(save))
    fun isUnlocked(save: SaveData, speed: Float) = SPEEDS.any { it == speed } && speed <= maxUnlockedSpeed(save)
    fun isUnlocked(save: SaveData, speed: Int) = isUnlocked(save, speed.toFloat())
    fun unlocked(save: SaveData): List<Float> = (0..level(save)).map { SPEEDS[it] }

    /** Stats bucket (0..14 = 1x..15x) for a speed; 1.5x is counted with 1x. */
    fun statsBucket(speed: Float): Int = (Math.round(speed) - 1).coerceIn(0, 14)

    /**
     * v12 -> v13: before 1.3.63 index i meant speed (i+1)x (0 = 1x … 15 = 16x). Now index 0 = 1x,
     * 1 = 1.5x, and index n = nx for n >= 2. Keep the same chosen speed where it still exists
     * (old 16x becomes 15x).
     */
    fun migrateSpeedIndexV13(old: Int): Int = when {
        old <= 0 -> 0
        old >= MAX_LEVEL -> MAX_LEVEL
        else -> old + 1
    }
    /** Debug / tests: set Game Speed to level 15 and drop a running timer. */
    fun unlockAll(save: SaveData) {
        save.research[PROJECT.saveKey] = MAX_LEVEL
        save.activeResearch.removeAll { it.project == PROJECT }
    }
    /** Debug: drop Game Speed back to L0 (only 1x, which is always free) and cancel a running timer. */
    fun lockAll(save: SaveData) {
        save.research.remove(PROJECT.saveKey)
        save.activeResearch.removeAll { it.project == PROJECT }
        save.speedIndex = 0
    }
    fun allUnlocked(save: SaveData) = level(save) >= MAX_LEVEL
    /** How many speeds above 1x are researched (0..15). */
    fun unlockedCount(save: SaveData) = level(save)

    /** Index into [SPEEDS] of a researched speed; 0 (1x) if [index] is missing or locked. */
    fun clampIndex(save: SaveData, index: Int): Int {
        val speed = SPEEDS.getOrNull(index)
        return if (speed != null && isUnlocked(save, speed)) index else 0
    }
    /**
     * Debug shortcut on the in-run speed button (3-second hold): when [debugAllowed] (see [DebugGate.speedHoldUnlock]) and not every
     * speed is unlocked yet, unlock all 15 speed levels and return true (the caller persists and shows a toast).
     * Otherwise nothing changes and it returns false, so release builds behave exactly as before.
     */
    fun debugHoldUnlockAll(debugAllowed: Boolean, save: SaveData): Boolean {
        if (!debugAllowed || allUnlocked(save)) return false
        unlockAll(save)
        return true
    }

    /** Next researched speed, wrapping back to 1x. Stays on 1x when nothing else is unlocked. */
    fun cycleIndex(save: SaveData, index: Int): Int {
        val avail = unlocked(save)
        if (avail.size <= 1) return 0
        val current = SPEEDS.getOrElse(clampIndex(save, index)) { 1f }
        val next = avail[(avail.indexOf(current) + 1) % avail.size]
        return SPEEDS.indexOfFirst { it == next }.coerceAtLeast(0)
    }
}

/**
 * Overdrive research (1.3.16): nine lines that are open from the very first run (no wave gate), three per tab:
 * ASSAULT (Damage, Fire Rate, Range), SHIELD (Health, Heal, Barrier), LEDGER (Ember Gain, Tribute,
 * Interest Per Wave). Each has [MAX_LEVEL] levels and multiplies its stat by `100^(L/1000)`: ×1.0046 per level,
 * exactly ×100 at level 1000 (L250 = ×3.16, L500 = ×10, L750 = ×31.6). Only COMPLETED levels count (the level is
 * written when the timer finishes). Caps that already existed on a stat still clamp the result.
 *
 * Cost: 500 Ember at L0 growing geometrically to 5e16 at L999. Time (before Mind of the Flame; same for all nine
 * lines): levels 1-100 take 24 h in total (864 s each), levels 101-1000 take 100 days in total (9,600 s = 2 h 40 min each).
 */
object Overdrive {
    const val MAX_LEVEL = 1000
    const val MAX_MULT = 100.0
    private const val FIRST_EMBER = 500.0
    private const val LAST_EMBER = 5e16
    /** Levels 1-100: 24 h in total, evenly = 864 s each. Levels 101-1000: 100 days in total, evenly = 9,600 s each. */
    const val EARLY_LEVELS = 100
    const val EARLY_LEVEL_MS = 864_000L
    const val LATE_LEVEL_MS = 9_600_000L
    val LINES: List<ResearchProject> get() = ResearchProject.entries.filter { it.isOverdrive }

    fun mult(level: Int): Double = MAX_MULT.pow(level.coerceIn(0, MAX_LEVEL) / MAX_LEVEL.toDouble())
    private fun frac(level: Int) = level.coerceIn(0, MAX_LEVEL - 1) / (MAX_LEVEL - 1).toDouble()
    fun emberCost(level: Int): Double = floor(FIRST_EMBER * (LAST_EMBER / FIRST_EMBER).pow(frac(level)))
    /** Base time of level [level] -> [level] + 1 (0-based), before Mind of the Flame. */
    fun durationMs(level: Int): Long = if (level.coerceAtLeast(0) < EARLY_LEVELS) EARLY_LEVEL_MS else LATE_LEVEL_MS
    /** Multiplier of one line for a save (completed levels only). Strike Rate Overdrive uses its own smaller curve (Dec 23, 2026). */
    fun of(save: SaveData, p: ResearchProject): Double =
        if (p == ResearchProject.OD_FIRE_RATE) StrikeRate.overdrive(save.level(p)) else mult(save.level(p))
}

/** Longest [ResearchProject.tileLine] that fits one line of a three-across Research Bay tile. */
const val TILE_LINE_MAX = 25

/** Compact Workshop stat name used inside [ResearchProject.tileLine]. */
private fun tileCapName(u: Upgrade) = when (u.label) {
    "Strike Distance" -> "Distance"
    "Firestorm Duration" -> "Firestorm"
    "Interest Per Wave" -> "Interest"
    "Tribute Per Wave" -> "Wave Tribute"
    "Extra Heal Chance" -> "Extra Heal"
    "Boss Heal Chance" -> "Boss Heal"
    else -> u.label
}

private fun shortUpgradeLabel(label: String) = when (label) {
    "Health" -> "Health"
    "Heal" -> "Heal"
    "Interest Per Wave" -> "Interest"
    "Crit Chance" -> "Crits"
    "Crit Factor" -> "Crit x"
    "Flashpoint" -> "Flashpoint"
    "Super Crit" -> "Super"
    "Strike Rate" -> "Rate"
    "Ember Gain" -> "Ember"
    "True Damage" -> "True Dmg"
    "Chain Barrage" -> "Barrage"
    "Echo Reach" -> "Echo"
    "Slagmelt" -> "Slagmelt"
    else -> label
}

/**
 * Research Bay list groups. CORE holds run- and bay-wide systems that are not a
 * workshop or The Forge category (Game Speed, research meta, Auto Restart,
 * Chrono Leap, and similar). FORGE holds research for every line of The Forge
 * (Enhancement-tab) upgrade.
 */
enum class ResearchTab(val label: String) {
    CORE("Core"), ASSAULT("Assault"), SHIELD("Shield"), LEDGER("Vault"), FORGE("The Forge");
}
