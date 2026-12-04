package com.toasteralley.emberwatch.core

import kotlin.math.floor
import kotlin.math.pow

/** Abstraction over System.currentTimeMillis so timers are testable. */
fun interface Clock { fun now(): Long }
object SystemClock : Clock { override fun now() = System.currentTimeMillis() }

private const val MIN = 60_000L
private const val HOUR = 60 * MIN

/**
 * Research Bay projects. Costs are Bounty + Research Cores; durations are real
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
    BOUNTY_BONUS("Bounty Ledger", "+4% Bounty per level (multiplies all Bounty income)", 30, 8),
    CORE_YIELD("Core Siphon", "+10% Research Cores per level", 20, 12),
    BAY_EXPANSION("Bay Expansion", "+1 concurrent research slot", 2, 20),
    // Game-speed unlocks: 1x is always free (no project). Each is a single level and
    // requires the previous speed in the chain (see [requires]).
    GAME_SPEED_2X("Game Speed 2x", "Unlock the 2x game-speed button. 1x is always available.", 1, 0),
    GAME_SPEED_3X("Game Speed 3x", "Unlock the 3x game-speed button. Requires Game Speed 2x.", 1, 0),
    GAME_SPEED_4X("Game Speed 4x", "Unlock the 4x game-speed button. Requires Game Speed 3x.", 1, 0),
    GAME_SPEED_5X("Game Speed 5x", "Unlock the 5x game-speed button. Requires Game Speed 4x.", 1, 0),
    GAME_SPEED_6X("Game Speed 6x", "Unlock the 6x game-speed button. Requires Game Speed 5x.", 1, 0),
    GAME_SPEED_7X("Game Speed 7x", "Unlock the 7x game-speed button. Requires Game Speed 6x.", 1, 0),
    GAME_SPEED_8X("Game Speed 8x", "Unlock the 8x game-speed button. Requires Game Speed 7x.", 1, 0),
    GAME_SPEED_9X("Game Speed 9x", "Unlock the 9x game-speed button. Requires Game Speed 8x.", 1, 0),
    GAME_SPEED_10X("Game Speed 10x", "Unlock the 10x game-speed button. Requires Game Speed 9x.", 1, 0),
    GAME_SPEED_11X("Game Speed 11x", "Unlock the 11x game-speed button. Requires Game Speed 10x.", 1, 0),
    GAME_SPEED_12X("Game Speed 12x", "Unlock the 12x game-speed button. Requires Game Speed 11x.", 1, 0),
    GAME_SPEED_13X("Game Speed 13x", "Unlock the 13x game-speed button. Requires Game Speed 12x.", 1, 0),
    GAME_SPEED_14X("Game Speed 14x", "Unlock the 14x game-speed button. Requires Game Speed 13x.", 1, 0),
    GAME_SPEED_15X("Game Speed 15x", "Unlock the 15x game-speed button. Requires Game Speed 14x.", 1, 0);

    /** The game-speed multiplier this project unlocks, or null if this isn't a speed project. */
    val gameSpeed: Int? get() = GameSpeeds.speedOf(this)
    /** Previous project in the game-speed chain, or null. */
    val requires: ResearchProject? get() = gameSpeed?.let { GameSpeeds.projectOf(it - 1) }

    fun bountyCost(level: Int): Double = when (this) {
        LIGHT_SPEED_SHOTS -> 3_000_000.0
        BAY_EXPANSION -> 250_000.0 * 8.0.pow(level)
        else -> gameSpeed?.let { GameSpeeds.bountyCost(it) } ?: floor(baseBounty() * 1.55.pow(level))
    }

    fun coreCost(level: Int): Long = when (this) {
        LIGHT_SPEED_SHOTS -> 50
        BAY_EXPANSION -> 40L + 60L * level
        else -> gameSpeed?.let { GameSpeeds.coreCost(it) } ?: (2 + 2 * level).toLong()
    }

    fun durationMs(level: Int): Long = when (this) {
        LIGHT_SPEED_SHOTS -> 20 * HOUR
        BAY_EXPANSION -> (12 + 12 * level) * HOUR
        else -> gameSpeed?.let { GameSpeeds.durationMs(it) }
            ?: (baseMinutes() * 1.32.pow(level) * MIN).toLong().coerceAtMost(72 * HOUR)
    }

    private fun baseBounty() = when (this) {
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
        else -> gameSpeed?.let { if (level > 0) it.toDouble() else 0.0 } ?: 0.0
    }
}

/**
 * Game-speed button: 1x is always free; 2x..15x are single-level Research Bay projects
 * in a sequential chain. Durations for the original seven (2, 3, 5, 7, 10, 13, 15) are
 * exactly as specified; in-between entries were raised just enough to keep the chain
 * non-decreasing (4x 2→5d, 6x 5→8d, 8x 8→10.5d, 9x 10→11d).
 */
object GameSpeeds {
    const val DAY_MS = 24L * 60 * 60 * 1000
    /** Every speed the button can cycle, in ascending order. */
    val SPEEDS = IntArray(15) { it + 1 }

    fun speedOf(p: ResearchProject): Int? {
        val n = p.name.removePrefix("GAME_SPEED_").removeSuffix("X").toIntOrNull()
        return n.takeIf { p.name.startsWith("GAME_SPEED_") && it in 2..15 }
    }
    fun projectOf(speed: Int): ResearchProject? =
        if (speed in 2..15) ResearchProject.valueOf("GAME_SPEED_${speed}X") else null
    val PROJECTS: List<ResearchProject> get() = (2..15).map { projectOf(it)!! }

    /** Wall-clock duration in days (10.5 for 8x). */
    fun durationDays(speed: Int): Double = when (speed) {
        2 -> 1.0; 3 -> 3.0; 4 -> 5.0; 5 -> 7.0; 6 -> 8.0; 7 -> 9.0
        8 -> 10.5; 9 -> 11.0; 10 -> 12.0; 11 -> 14.0; 12 -> 16.0
        13 -> 20.0; 14 -> 30.0; 15 -> 50.0
        else -> 0.0
    }
    fun durationMs(speed: Int): Long = (durationDays(speed) * DAY_MS).toLong()

    /** Bounty cost of unlocking [speed]. Escalates along the chain; 5x matches Light Speed Shots (3M). */
    fun bountyCost(speed: Int): Double = when (speed) {
        2 -> 250_000.0; 3 -> 750_000.0; 4 -> 1_500_000.0; 5 -> 3_000_000.0
        6 -> 6_000_000.0; 7 -> 12_000_000.0; 8 -> 25_000_000.0; 9 -> 50_000_000.0
        10 -> 100_000_000.0; 11 -> 200_000_000.0; 12 -> 400_000_000.0
        13 -> 800_000_000.0; 14 -> 1_500_000_000.0; 15 -> 3_000_000_000.0
        else -> 0.0
    }
    fun coreCost(speed: Int): Long = when (speed) {
        2 -> 15; 3 -> 25; 4 -> 40; 5 -> 60; 6 -> 90; 7 -> 130
        8 -> 180; 9 -> 250; 10 -> 350; 11 -> 500; 12 -> 700
        13 -> 1_000; 14 -> 1_400; 15 -> 2_000
        else -> 0
    }

    fun isUnlocked(save: SaveData, speed: Int) =
        speed == 1 || (projectOf(speed)?.let { save.level(it) > 0 } == true)
    fun unlocked(save: SaveData): List<Int> = SPEEDS.filter { isUnlocked(save, it) }
    /** Debug / tests: mark every 2x–15x project complete. 1x needs no research. */
    fun unlockAll(save: SaveData) { for (p in PROJECTS) save.research[p.name] = p.maxLevel.coerceAtLeast(1) }
    fun allUnlocked(save: SaveData) = PROJECTS.all { save.level(it) > 0 }
    fun unlockedCount(save: SaveData) = PROJECTS.count { save.level(it) > 0 }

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
            p.requires?.let { save.level(it) < 1 } == true -> StartResult.Blocked("Research ${p.requires!!.label} first")
            save.activeResearch.size >= slots -> StartResult.Blocked("All slots busy")
            save.bounty < p.bountyCost(lvl) -> StartResult.Blocked("Need Bounty")
            save.cores < p.coreCost(lvl) -> StartResult.Blocked("Need cores")
            else -> StartResult.Ok
        }
    }

    fun start(p: ResearchProject, bypass: Boolean = false): StartResult {
        val r = check(p, bypass)
        if (r != StartResult.Ok) return r
        val lvl = save.level(p)
        save.bounty -= p.bountyCost(lvl)
        save.cores -= p.coreCost(lvl)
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
