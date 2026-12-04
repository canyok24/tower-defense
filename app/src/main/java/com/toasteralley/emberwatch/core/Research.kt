package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow

/** Abstraction over System.currentTimeMillis so timers are testable. */
fun interface Clock { fun now(): Long }
object SystemClock : Clock { override fun now() = System.currentTimeMillis() }

private const val MIN = 60_000L
private const val HOUR = 60 * MIN

/**
 * Research Bay projects. Costs are Ember + real
 * wall-clock time. [gateWave] is the best wave needed before a project appears.
 */
enum class ResearchProject(
    val label: String,
    val description: String,
    val maxLevel: Int,
    val gateWave: Int,
) {
    LIGHT_SPEED_SHOTS("Light Speed Shots",
        "Shots hit instantly (hitscan beam). Projectile Velocity research converts into pure fire rate.", 1, 10),
    STARTING_CASH("Starting Cash", "+30 opening run cash per level", 25, 0),
    LAB_DAMAGE("Ember Rounds", "+6% damage per level", 40, 3),
    LAB_HEALTH("Hull Integrity Research", "+6% hull integrity (max health) per level", 40, 3),
    LAB_ATTACK_SPEED("Rapid Breech", "+3% fire rate per level", 30, 5),
    PROJECTILE_VELOCITY("Projectile Velocity", "+12% shot speed per level (after Light Speed: +3% fire rate per level)", 10, 4),
    BOUNTY_BONUS("Ember Ledger", "+4% Ember per level (multiplies all Ember income)", 30, 8),
    CORE_YIELD("Ember Siphon", "+10% Ember per level", 20, 12),
    BAY_EXPANSION("Bay Expansion", "+1 concurrent research slot", 2, 20),
    /** 14 levels: L1 = 2x … L14 = 15x. 1x is always free (L0). Only one level runs at a time. */
    GAME_SPEED("Game Speed",
        "Each level unlocks the next game-speed button (level 1 = 2x, …, level 14 = 15x). 1x is always free.", 14, 0),
    // Workshop cap extensions (one per ASSAULT / SHIELD / LEDGER upgrade).
    DAMAGE_EXT("Damage Extension",
        "Raises the Damage workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    ATTACK_SPEED_EXT("Attack Speed Extension",
        "Raises the Attack Speed workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    CRIT_CHANCE_EXT("Crit Chance Extension",
        "Raises the Crit Chance workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    CRIT_FACTOR_EXT("Crit Factor Extension",
        "Raises the Crit Factor workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    RANGE_EXT("Range Extension",
        "Raises the Range workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    MULTISHOT_EXT("Multishot Extension",
        "Raises the Multishot workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 8),
    RAPID_FIRE_EXT("Rapid Fire Extension",
        "Raises the Rapid Fire workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 10),
    BOUNCE_SHOT_EXT("Bounce Shot Extension",
        "Raises the Bounce Shot workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    SUPER_CRIT_EXT("Super Crit Extension",
        "Raises the Super Crit workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 25),
    REND_ARMOR_EXT("Rend Armor Extension",
        "Raises the Rend Armor workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    FIRESTRIKE_EXT("Firestrike Extension",
        "Raises the Firestrike workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    CHAIN_BARRAGE_EXT("Chain Barrage Extension",
        "Raises the Chain Barrage workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 8),
    FIRESTORM_EXT("Firestorm Extension",
        "Raises the Firestorm workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 10),
    RICOCHET_EXT("Ricochet Extension",
        "Raises the Ricochet workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    ECHO_REACH_EXT("Echo Reach Extension",
        "Raises the Echo Reach workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    CRIT_SURGE_EXT("Crit Surge Extension",
        "Raises the Crit Surge workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 25),
    SHRED_ARMOR_EXT("Shred Armor Extension",
        "Raises the Shred Armor workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    SPLASH_EXT("Splash Extension",
        "Raises the Splash workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    TRUE_DAMAGE_EXT("True Damage Extension",
        "Raises the True Damage workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 18),
    BURN_EXT("Burn Extension",
        "Raises the Burn workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 16),
    HULL_INTEGRITY_EXT("Hull Integrity Extension",
        "Raises the Hull Integrity workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    CORE_REPAIR_EXT("Core Repair Extension",
        "Raises the Core Repair workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    BARRIER_EXT("Barrier Extension",
        "Raises the Barrier workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    PLATING_EXT("Plating Extension",
        "Raises the Plating workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 3),
    COUNTERFIRE_EXT("Counterfire Extension",
        "Raises the Counterfire workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 6),
    DRAIN_EXT("Drain Extension",
        "Raises the Drain workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 10),
    REPULSE_EXT("Repulse Extension",
        "Raises the Repulse workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 4),
    SATELLITES_EXT("Satellites Extension",
        "Raises the Satellites workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    PULSE_EXT("Pulse Extension",
        "Raises the Pulse workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 18),
    LAST_STAND_EXT("Last Stand Extension",
        "Raises the Last Stand workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 25),
    FORTIFICATION_EXT("Fortification Extension",
        "Raises the Fortification workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    RECONSTRUCTION_EXT("Reconstruction Extension",
        "Raises the Reconstruction workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 12),
    CHARGES_EXT("Charges Extension",
        "Raises the Charges workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    IMPACT_EXT("Impact Extension",
        "Raises the Impact workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 4),
    SATELLITE_SPIN_EXT("Satellite Spin Extension",
        "Raises the Satellite Spin workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    PULSE_REACH_EXT("Pulse Reach Extension",
        "Raises the Pulse Reach workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 18),
    CHARGE_DROP_EXT("Charge Drop Extension",
        "Raises the Charge Drop workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    CHARGE_YIELD_EXT("Charge Yield Extension",
        "Raises the Charge Yield workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    CHARGE_BLAST_EXT("Charge Blast Extension",
        "Raises the Charge Blast workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 20),
    BOUNTY_GAIN_EXT("Ember Gain Extension",
        "Raises the Ember Gain workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    TRIBUTE_EXT("Tribute Extension",
        "Raises the Tribute workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    INTEREST_EXT("Interest Per Wave Extension",
        "Raises the Interest Per Wave workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    FREE_ASSAULT_EXT("Free Assault Extension",
        "Raises the Free Assault workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 8),
    FREE_SHIELD_EXT("Free Shield Extension",
        "Raises the Free Shield workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 8),
    FREE_LEDGER_EXT("Free Ledger Extension",
        "Raises the Free Ledger workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 8),
    ENEMY_DEGRADE_EXT("Enemy Degrade Chance Extension",
        "Raises the Enemy Degrade Chance workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    RECOVERY_AMOUNT_EXT("Recovery Amount Extension",
        "Raises the Recovery Amount workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 3),
    MAX_RECOVERY_EXT("Max Recovery Extension",
        "Raises the Max Recovery workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 3),
    WAVE_STIPEND_EXT("Wave Stipend Extension",
        "Raises the Wave Stipend workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    WAVE_BOUNTY_EXT("Wave Ember Extension",
        "Raises the Wave Ember workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 0),
    PARCEL_CHANCE_EXT("Parcel Chance Extension",
        "Raises the Parcel Chance workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 3),
    INTEREST_CAP_EXT("Interest Cap Extension",
        "Raises the Interest Cap workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 5),
    BOSS_PARCEL_EXT("Boss Parcel Extension",
        "Raises the Boss Parcel workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 10),
    ENEMY_FORCE_SKIP_EXT("Enemy Force Skip Extension",
        "Raises the Enemy Force Skip workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15),
    ENEMY_BULK_SKIP_EXT("Enemy Bulk Skip Extension",
        "Raises the Enemy Bulk Skip workshop cap past its base maximum. Each of 10 levels adds extra purchasable levels.", 10, 15);

    fun emberCost(level: Int): Double = when (this) {
        LIGHT_SPEED_SHOTS -> 3_000_000.0
        BAY_EXPANSION -> 250_000.0 * 8.0.pow(level)
        GAME_SPEED -> GameSpeeds.emberCost(level + 2)   // researching L (0-based) unlocks speed (L+2)x
        else -> floor(baseEmber() * 1.55.pow(level))
    }

    fun durationMs(level: Int): Long = when (this) {
        LIGHT_SPEED_SHOTS -> 20 * HOUR
        BAY_EXPANSION -> (12 + 12 * level) * HOUR
        GAME_SPEED -> GameSpeeds.durationMs(level + 2)
        else -> (baseMinutes() * 1.32.pow(level) * MIN).toLong().coerceAtMost(72 * HOUR)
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
        LIGHT_SPEED_SHOTS -> if (level > 0) 1.0 else 0.0
        STARTING_CASH -> 30.0 * level
        LAB_DAMAGE, LAB_HEALTH -> 1 + 0.06 * level
        LAB_ATTACK_SPEED -> 1 + 0.03 * level
        PROJECTILE_VELOCITY -> 1 + 0.12 * level
        BOUNTY_BONUS -> 1 + 0.04 * level
        CORE_YIELD -> 1 + 0.10 * level
        BAY_EXPANSION -> level.toDouble()
        GAME_SPEED -> (1 + level).toDouble()   // max unlocked speed multiplier
        else -> level.toDouble()               // workshop cap-extension level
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
                "x${"%.2f".format(e)} lab" + if (enh != 1.0) " · Enhancement ×${"%.2f".format(enh)} also applies to the resulting stat" else ""
            BOUNTY_BONUS, CORE_YIELD ->
                "x${"%.2f".format(e)} Ember" + if (enh != 1.0) " · Enhancement ×${"%.2f".format(enh)} also applies to all Ember income" else ""
            else -> ""
        }
    }
}

/**
 * Game-speed button: 1x is always free (research level 0). A single Research Bay
 * project, [ResearchProject.GAME_SPEED], has 14 levels: level k unlocks speed (k+1)x
 * (L1 = 2x … L14 = 15x). Durations for the original seven (2, 3, 5, 7, 10, 13, 15)
 * are exact; in-between entries were raised just enough to keep the chain
 * non-decreasing (4x 2→5d, 6x 5→8d, 8x 8→10.5d, 9x 10→11d).
 *
 * Pre-v8 saves had one project per speed (`GAME_SPEED_2X` … `GAME_SPEED_15X`);
 * [SaveMigrations] folds those into this single level.
 */
object GameSpeeds {
    const val DAY_MS = 24L * 60 * 60 * 1000
    const val MAX_LEVEL = 14
    /** Every speed the button can cycle, in ascending order. */
    val SPEEDS = IntArray(15) { it + 1 }
    val PROJECT: ResearchProject get() = ResearchProject.GAME_SPEED
    /** Old v7 per-speed research keys, used only by the v8 migration. */
    val OLD_KEYS = (2..15).map { "GAME_SPEED_${it}X" }
    fun oldKeySpeed(name: String): Int? {
        if (!name.startsWith("GAME_SPEED_") || !name.endsWith("X") || name == "GAME_SPEED") return null
        return name.removePrefix("GAME_SPEED_").removeSuffix("X").toIntOrNull()?.takeIf { it in 2..15 }
    }

    /** Wall-clock duration in days to unlock [speed] (10.5 for 8x). */
    fun durationDays(speed: Int): Double = when (speed) {
        2 -> 1.0; 3 -> 3.0; 4 -> 5.0; 5 -> 7.0; 6 -> 8.0; 7 -> 9.0
        8 -> 10.5; 9 -> 11.0; 10 -> 12.0; 11 -> 14.0; 12 -> 16.0
        13 -> 20.0; 14 -> 30.0; 15 -> 50.0
        else -> 0.0
    }
    fun durationMs(speed: Int): Long = (durationDays(speed) * DAY_MS).toLong()

    /** Ember cost of unlocking [speed]. Escalates along the chain; 5x matches Light Speed Shots (3M). */
    fun emberCost(speed: Int): Double = when (speed) {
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

    fun formatDays(days: Double): String = when {
        days == 1.0 -> "1 day"
        days == days.toLong().toDouble() -> "${days.toLong()} days"
        else -> "$days days"
    }
    fun formatEmber(v: Double): String {
        val n = v.toLong()
        val s = n.toString()
        return s.reversed().chunked(3).joinToString(",").reversed()
    }
    /** Research Bay row: current cap and the next level's time + cost. */
    fun rowDescription(save: SaveData): String {
        val lvl = save.level(PROJECT).coerceIn(0, MAX_LEVEL)
        val current = 1 + lvl
        if (lvl >= MAX_LEVEL) return "Game Speed — up to ${current}x (complete). 1x is always free."
        val next = current + 1
        return "Game Speed — up to ${current}x; next: ${next}x, ${formatDays(durationDays(next))}, " +
            "${formatEmber(emberCost(next))} Ember"
    }

    fun level(save: SaveData) = save.level(PROJECT).coerceIn(0, MAX_LEVEL)
    /** Highest researched speed (1 at L0, 15 at L14). */
    fun maxUnlockedSpeed(save: SaveData) = 1 + level(save)
    fun isUnlocked(save: SaveData, speed: Int) = speed in 1..maxUnlockedSpeed(save)
    fun unlocked(save: SaveData): List<Int> = (1..maxUnlockedSpeed(save)).toList()
    /** Debug / tests: set Game Speed to level 14 and drop a running timer. */
    fun unlockAll(save: SaveData) {
        save.research[PROJECT.name] = MAX_LEVEL
        save.activeResearch.removeAll { it.project == PROJECT }
    }
    fun allUnlocked(save: SaveData) = level(save) >= MAX_LEVEL
    /** How many speeds above 1x are researched (0..14). */
    fun unlockedCount(save: SaveData) = level(save)

    /** Index into [SPEEDS] of a researched speed; 0 (1x) if [index] is missing or locked. */
    fun clampIndex(save: SaveData, index: Int): Int {
        val speed = SPEEDS.getOrNull(index)
        return if (speed != null && isUnlocked(save, speed)) index else 0
    }
    /** Next researched speed, wrapping back to 1x. Stays on 1x when nothing else is unlocked. */
    fun cycleIndex(save: SaveData, index: Int): Int {
        val avail = unlocked(save)
        if (avail.size <= 1) return 0
        val current = SPEEDS.getOrElse(clampIndex(save, index)) { 1 }
        val next = avail[(avail.indexOf(current) + 1) % avail.size]
        return SPEEDS.indexOf(next)
    }
}

/** Research Bay logic over a [SaveData]. Pure Kotlin; persistence is the caller's job. */
class ResearchBay(private val save: SaveData, private val clock: Clock = SystemClock) {
    companion object { const val BASE_SLOTS = 2 }

    val slots: Int get() = BASE_SLOTS + save.level(ResearchProject.BAY_EXPANSION)

    fun isActive(p: ResearchProject) = save.activeResearch.any { it.project == p }

    fun gateOpen(p: ResearchProject, bypass: Boolean) = bypass || save.bestWave >= p.gateWave

    sealed interface StartResult {
        data object Ok : StartResult
        data class Blocked(val reason: String) : StartResult
    }

    fun check(p: ResearchProject, bypass: Boolean = false): StartResult {
        val lvl = save.level(p)
        return when {
            lvl >= p.maxLevel -> StartResult.Blocked("Maxed")
            isActive(p) -> StartResult.Blocked("In progress")
            !gateOpen(p, bypass) -> StartResult.Blocked("Reach wave ${p.gateWave}")
            save.activeResearch.size >= slots -> StartResult.Blocked("All slots busy")
            save.ember < p.emberCost(lvl) -> StartResult.Blocked("Need Ember")
            else -> StartResult.Ok
        }
    }

    fun start(p: ResearchProject, bypass: Boolean = false): StartResult {
        val r = check(p, bypass)
        if (r != StartResult.Ok) return r
        val lvl = save.level(p)
        save.ember -= p.emberCost(lvl)
        val now = clock.now()
        save.activeResearch += ActiveResearch(p, lvl + 1, now, now + p.durationMs(lvl))
        return r
    }

    fun remainingMs(a: ActiveResearch) = (a.endMs - clock.now()).coerceAtLeast(0)

    /** Completes every finished timer. Returns the projects completed. */
    fun tick(): List<ResearchProject> {
        val now = clock.now()
        val done = save.activeResearch.filter { it.endMs <= now }
        done.forEach { finish(it) }
        return done.map { it.project }
    }

    /** Management override: finish all running research immediately. */
    fun completeAllNow(): List<ResearchProject> {
        val all = save.activeResearch.toList()
        all.forEach { finish(it) }
        return all.map { it.project }
    }

    private fun finish(a: ActiveResearch) {
        save.activeResearch.remove(a)
        save.research[a.project.name] = maxOf(save.level(a.project), a.targetLevel)
    }
}
