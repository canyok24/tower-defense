package com.toasteralley.emberwatch.core

/**
 * Stage-gated unlocks for the public release progression, spread across the Stage 1-5 milestones.
 *
 * A fresh save (only Stage 1 unlocked) starts with exactly the lean v1.0 starter set:
 *  - ASSAULT: Strike, Strike Rate
 *  - SHIELD: Health, Heal (Dec 26, 2026: Emberplate moved behind an Ember unlock, with Barrier)
 *  - VAULT: nothing (the Vault itself opens once Ember Tokens dropped by mobs are saved)
 * Dec 26, 2026 lean v1.0 launch: Strike Distance and Tribute stopped being starters and became Ember unlocks.
 * Dec 26, 2026: every other Workshop upgrade is unlocked by buying it once with Ember (see [WorkshopUnlocks]).
 * [MILESTONE_GATES] is the old Stage 1-5 milestone schedule, kept only to carry existing saves over.
 *
 * An upgrade gated on Stage S wave W opens once the best cleared wave on Stage S, or on any later stage,
 * reaches W. Reaching a milestone therefore opens its upgrade(s) right away (milestone rewards are paid at
 * run end), normal progress through Stages 1-5 opens everything without replaying earlier stages, and
 * completing the Stage 5 milestones opens 100% of the Workshop.
 *
 * Only StageDefinitions.STAGE_COUNT (5) stages are released, so every gate is 1..5.
 * Existing saves never lose access: an upgrade with permanent levels, or a research line with
 * levels (or with its upgrade already owned), stays usable whatever the milestone progress.
 */
object StageUnlocks {
    /** One Stage milestone: Stage [stage], best cleared wave [wave]. */
    data class MilestoneGate(val stage: Int, val wave: Int) {
        /** e.g. "Stage 2 Wave 500". */
        val label: String get() = "Stage $stage Wave $wave"
    }

    /** Stage 1 starters: open from wave 0 on a fresh save. */
    val STARTERS: Set<Upgrade> = setOf(
        Upgrade.DAMAGE, Upgrade.ATTACK_SPEED,
        Upgrade.HEALTH, Upgrade.HEAL,
    )

    /**
     * Every non-starter Assault, Shield and Vault Workshop upgrade -> the milestone that unlocks it.
     * Early foundational mechanics on Stages 1-2, mid-game mechanics on Stages 3-4, endgame powerhouses on Stage 5.
     * Firestrike stays on the Stage 1 wave-200 milestone.
     */
    val MILESTONE_GATES: Map<Upgrade, MilestoneGate> = linkedMapOf(
        // ---------------- Stage 1: first foundations
        Upgrade.BOUNTY_GAIN to MilestoneGate(1, 20),          // Ember Gain (Vault)
        Upgrade.BARRIER to MilestoneGate(1, 50),              // Barrier (Shield)
        Upgrade.REPULSE to MilestoneGate(1, 100),             // Repulse (Shield)
        Upgrade.FIRESTRIKE to MilestoneGate(1, 200),          // Firestrike (Assault): Stage 1 wave 200
        Upgrade.WAVE_STIPEND to MilestoneGate(1, 500),        // Tribute Per Wave (Vault)
        Upgrade.RECOVERY_AMOUNT to MilestoneGate(1, 1_000),   // Rekindle (Vault)
        // ---------------- Stage 2: early foundations
        Upgrade.WAVE_BOUNTY to MilestoneGate(2, 20),          // Wave Ember (Vault)
        Upgrade.COUNTERFIRE to MilestoneGate(2, 50),          // Counterfire (Shield)
        Upgrade.FREE_ASSAULT to MilestoneGate(2, 100),        // Free Assault (Vault)
        Upgrade.FORTIFICATION to MilestoneGate(2, 200),       // Fortification (Shield)
        Upgrade.FREE_SHIELD to MilestoneGate(2, 500),         // Free Shield (Vault)
        Upgrade.MAX_RECOVERY to MilestoneGate(2, 1_000),      // Rekindle Cap (Vault)
        Upgrade.FREE_LEDGER to MilestoneGate(2, 2_000),       // Free Vault (Vault)
        Upgrade.DRAIN to MilestoneGate(2, 5_000),             // Drain (Shield)
        // ---------------- Stage 3: mid-game mechanics
        Upgrade.CHAIN_BARRAGE to MilestoneGate(3, 20),        // Chain Barrage (Assault)
        Upgrade.INTEREST to MilestoneGate(3, 50),             // Interest Per Wave (Vault)
        Upgrade.FIRESTORM to MilestoneGate(3, 100),           // Firestorm (Assault)
        Upgrade.INTEREST_CAP to MilestoneGate(3, 200),        // Interest Cap (Vault)
        Upgrade.RAPID_FIRE to MilestoneGate(3, 500),          // Firestorm Chance (Assault)
        Upgrade.PARCEL_CHANCE to MilestoneGate(3, 1_000),     // Extra Heal Chance (Vault)
        Upgrade.RECONSTRUCTION to MilestoneGate(3, 2_000),    // Phoenixwall (Shield)
        Upgrade.SATELLITES to MilestoneGate(3, 5_000),        // Satellites (Shield)
        // ---------------- Stage 4: mid-game mechanics
        Upgrade.RICOCHET to MilestoneGate(4, 20),             // Ricochet (Assault)
        Upgrade.SATELLITE_SPIN to MilestoneGate(4, 50),       // Wisp Whirl (Shield)
        Upgrade.ECHO_REACH to MilestoneGate(4, 100),          // Echo Reach (Assault)
        Upgrade.BOSS_PARCEL to MilestoneGate(4, 200),         // Boss Heal Chance (Vault)
        Upgrade.SPLASH to MilestoneGate(4, 500),              // Splash (Assault)
        Upgrade.PULSE to MilestoneGate(4, 1_000),             // Pulse Rate (Shield)
        Upgrade.PULSE_DAMAGE to MilestoneGate(4, 1_000),      // Pulse Damage (Shield)
        Upgrade.PULSE_REACH to MilestoneGate(4, 2_000),       // Pulse Distance (Shield)
        Upgrade.CHARGES to MilestoneGate(4, 5_000),           // Charges (Shield)
        // ---------------- Stage 5: endgame powerhouses
        Upgrade.CHARGE_DROP to MilestoneGate(5, 20),          // Charge Drop (Shield)
        Upgrade.LAST_STAND to MilestoneGate(5, 50),           // Last Stand (Shield)
        Upgrade.CHARGE_YIELD to MilestoneGate(5, 100),        // Charge Yield (Shield)
        Upgrade.CRIT_SURGE to MilestoneGate(5, 200),          // Flashpoint (Assault)
        Upgrade.CHARGE_BLAST to MilestoneGate(5, 500),        // Charge Blast (Shield)
        Upgrade.SHRED_ARMOR to MilestoneGate(5, 1_000),       // Slagmelt (Assault)
        Upgrade.D_WAVE to MilestoneGate(5, 2_000),            // D-Wave (Vault)
        Upgrade.TRUE_DAMAGE to MilestoneGate(5, 5_000),       // True Damage (Assault)
        Upgrade.BURN to MilestoneGate(5, 10_000),             // Burn (Assault)
        Upgrade.ENEMY_FORCE_SKIP to MilestoneGate(5, 15_000), // Smokescreen (Vault)
        Upgrade.ENEMY_BULK_SKIP to MilestoneGate(5, 20_000),  // Firebreak (Vault)
    )

    /** Non-workshop Research Bay projects (meta / utility), unchanged stage schedule. */
    private val RESEARCH_GATES: Map<ResearchProject, Int> = mapOf(
        ResearchProject.GAME_SPEED to 1,
        ResearchProject.RESEARCH_SPEED to 1,
        ResearchProject.RESEARCH_DISCOUNT to 1,
        ResearchProject.STARTING_CASH to 1,
        ResearchProject.LAB_DAMAGE to 2,
        ResearchProject.LAB_HEALTH to 2,
        ResearchProject.LAB_ATTACK_SPEED to 2,
        ResearchProject.PROJECTILE_VELOCITY to 2,
        ResearchProject.OD_DAMAGE to 2, ResearchProject.OD_FIRE_RATE to 2, ResearchProject.OD_RANGE to 2,
        ResearchProject.OD_HULL to 2, ResearchProject.OD_REPAIR to 2, ResearchProject.OD_TRIBUTE to 2,
        ResearchProject.BOUNTY_BONUS to 3,
        ResearchProject.CORE_YIELD to 3,
        ResearchProject.BELLOWS_DRAW to 3,
        ResearchProject.OD_BARRIER to 3, ResearchProject.OD_EMBER to 3, ResearchProject.OD_INTEREST to 3,
        ResearchProject.BOSS_FREQUENCY to 4,
        ResearchProject.AUTO_RESTART to 4,
        ResearchProject.GHOST_GARRISON to 4,
        ResearchProject.CHRONO_LEAP to 5,
        ResearchProject.RIFT_ODDS to 5,
        ResearchProject.WATCHFIRE_CONVERGENCE to 5,
        ResearchProject.LIGHT_SPEED_SHOTS to 5,
        ResearchProject.FORGE_EXT to 5,
    )

    /** Meta Research Bay lines that open at a stage wave milestone instead of a stage unlock. */
    private val RESEARCH_MILESTONE_GATES: Map<ResearchProject, MilestoneGate> = mapOf(
        ResearchProject.WAVE_TEMPO to MilestoneGate(1, 100),   // was Stage 4 unlock (Stage 3 Wave 100)
    )

    /** The milestone that unlocks meta research [p], or null when it uses the stage schedule. */
    fun milestoneGate(p: ResearchProject): MilestoneGate? = RESEARCH_MILESTONE_GATES[p]

    /**
     * Dec 26, 2026: Workshop upgrades are no longer unlocked by Stage milestones (they are Ember unlocks, see
     * [WorkshopUnlocks]), so this is always null. Kept so callers compile; [legacyMilestoneGate] is the old gate.
     */
    fun milestoneGate(u: Upgrade): MilestoneGate? = null

    /** The old Stage milestone gate of [u] (before Ember unlocks). Only used to carry existing saves over. */
    fun legacyMilestoneGate(u: Upgrade): MilestoneGate? = if (u.retired) null else MILESTONE_GATES[u]

    /** True when the old Stage milestone gate of [u] had already opened it. Only used to carry existing saves over. */
    fun legacyMilestoneOpen(u: Upgrade, save: SaveData): Boolean =
        legacyMilestoneGate(u)?.let { milestoneReached(it, save) } ?: true

    /** Retired upgrades are never sold; they report Stage 1 so nothing else changes for them. */
    fun gateStage(u: Upgrade): Int = 1

    /** Workshop research lines inherit their upgrade's stage; everything else uses the meta schedule. */
    fun gateStage(p: ResearchProject): Int {
        WorkshopLabs.upgradeOf(p)?.let { return gateStage(it) }
        milestoneGate(p)?.let { return it.stage }
        return RESEARCH_GATES[p] ?: 1
    }

    /** The whole Research Bay opens at this milestone. */
    val RESEARCH_BAY_GATE = MilestoneGate(1, 40)

    /**
     * True once the Research Bay is open: Stage 1 Wave 40 (or that wave on any later stage), or debug [bypass].
     * Existing saves that already used the Bay (levels, a running timer or a bought bay) or got past the
     * milestone before per-stage bests were stored (global best wave, legacy stage unlock) stay open.
     */
    fun researchBayOpen(save: SaveData, bypass: Boolean = false): Boolean =
        bypass || milestoneReached(RESEARCH_BAY_GATE, save) ||
            save.research.values.any { it > 0 } || save.activeResearch.isNotEmpty() ||
            save.researchSlotsUnlocked > ResearchBay.FREE_SLOTS ||
            save.bestWave > RESEARCH_BAY_GATE.wave || save.legacyUnlockedStage > 1

    fun researchBayLockText(): String = "Unlocks at ${RESEARCH_BAY_GATE.label}"

    fun highestStage(save: SaveData): Int = Stages.highestUnlocked(save)

    /** True once Stage [g]'s milestone wave is reached on Stage [g] itself or on any later stage. */
    fun milestoneReached(g: MilestoneGate, save: SaveData): Boolean =
        (g.stage..StageDefinitions.STAGE_COUNT).any { Stages.best(save, it) >= g.wave }

    /** Kept for the Firestrike Stage 1 wave-200 rule (the Stage 1 wave-200 milestone). */
    const val FIRESTRIKE_STAGE1_WAVE = 200

    /** Dec 26, 2026: open once bought with Ember ([WorkshopUnlocks]); Stage milestones no longer open Workshop upgrades. */
    fun isOpen(u: Upgrade, save: SaveData, bypass: Boolean = false): Boolean =
        WorkshopUnlocks.isUnlocked(u, save, bypass)

    fun isOpen(p: ResearchProject, save: SaveData, bypass: Boolean = false): Boolean {
        if (bypass || p.isRetired) return true
        if (save.level(p) > 0) return true
        if (save.activeResearch.any { it.project == p }) return true
        val u = WorkshopLabs.upgradeOf(p)
        // A workshop research line opens together with its upgrade (milestone, owned, or starter).
        if (u != null) return isOpen(u, save)
        // Meta lines gated on a stage wave milestone (Wave Tempo: Stage 1 Wave 100).
        milestoneGate(p)?.let { return milestoneReached(it, save) }
        // Meta / utility lines keep their stage schedule.
        return highestStage(save) >= gateStage(p)
    }

    /**
     * Hidden-until-unlocked (hide locked tiles): the upgrades of [tab] a Workshop grid shows, in tab order.
     * Locked upgrades are left out entirely (never shown dimmed); owned ones on existing saves stay.
     */
    fun visibleWorkshop(tab: WorkshopTab, save: SaveData, bypass: Boolean = false): List<Upgrade> =
        Upgrade.ofTab(tab)

    /** Hidden-until-unlocked for the Research Bay: locked projects are left out (owned / running ones stay). */
    fun visibleResearch(p: ResearchProject, save: SaveData, bypass: Boolean = false): Boolean =
        isOpen(p, save, bypass) && LaunchConfig.researchVisible(p, bypass)

    /** Dec 26, 2026: Stage milestones no longer unlock Workshop upgrades, so this is always empty. */
    fun unlocksAt(stage: Int, wave: Int): List<Upgrade> {
        return emptyList()
    }

    /** Milestone card line, e.g. "Unlocks: Barrier (Shield)"; null when the milestone unlocks nothing. */
    fun unlockText(stage: Int, wave: Int): String? {
        val ups = unlocksAt(stage, wave)
        if (ups.isEmpty()) return null
        return "Unlocks: " + ups.joinToString(", ") { "${it.label} (${it.tab.label.lowercase().replaceFirstChar { c -> c.uppercase() }})" }
    }

    /** Short tile label, e.g. "Stage 3". */
    fun shortLabel(stage: Int) = "Stage $stage"
    /** Row / pop-up label, e.g. "Unlock at Stage 3". */
    fun longLabel(stage: Int) = "Unlock at Stage $stage"

    /** Short locked label for [u]: its Ember unlock price ("Unlock 1.53K"). */
    fun shortLabel(u: Upgrade): String = WorkshopUnlocks.lockedLabel(u)
    /** Locked reason for [u], e.g. "Unlock Firestorm Duration for 1,530 Ember". */
    fun longLabel(u: Upgrade): String = WorkshopUnlocks.lockedText(u)
    /** Locked reason for research [p]: workshop lines name their upgrade's Ember unlock, meta lines their stage. */
    fun longLabel(p: ResearchProject): String = WorkshopLabs.upgradeOf(p)?.let { "Unlock ${it.label} in the Workshop first" }
        ?: milestoneGate(p)?.let { "Unlock at " + it.label } ?: longLabel(gateStage(p))
}
