package com.toasteralley.emberwatch.core

/**
 * 1.3.64: stage-gated unlocks for the public release progression.
 *
 * A fresh save (only Stage 1 unlocked) starts with exactly:
 *  - ASSAULT: Strike, Fire Rate, Distance
 *  - SHIELD: Hull Integrity, Core Repair, Emberplate
 *  - VAULT: Tribute
 * Everything else opens when the player's highest unlocked stage reaches its [gateStage].
 *
 * Only StageDefinitions.STAGE_COUNT (5) stages are released, so every gate is 1..5.
 * Existing saves never lose access: an upgrade with permanent levels, or a research line with
 * levels (or with its upgrade already owned), stays usable whatever the stage.
 */
object StageUnlocks {
    private val GATES: Map<Upgrade, Int> = mapOf(
        // ASSAULT
        Upgrade.DAMAGE to 1, Upgrade.ATTACK_SPEED to 1, Upgrade.RANGE to 1,
        Upgrade.FIRESTRIKE to 2,
        Upgrade.CHAIN_BARRAGE to 3,
        Upgrade.FIRESTORM to 3, Upgrade.RAPID_FIRE to 3,
        Upgrade.RICOCHET to 4, Upgrade.ECHO_REACH to 4, Upgrade.SPLASH to 4,
        Upgrade.BURN to 5, Upgrade.TRUE_DAMAGE to 5, Upgrade.SHRED_ARMOR to 5, Upgrade.CRIT_SURGE to 5,
        // SHIELD
        Upgrade.HULL_INTEGRITY to 1, Upgrade.CORE_REPAIR to 1, Upgrade.PLATING to 1,
        Upgrade.BARRIER to 2, Upgrade.REPULSE to 2, Upgrade.IMPACT to 2,
        Upgrade.COUNTERFIRE to 3, Upgrade.DRAIN to 3, Upgrade.FORTIFICATION to 3,
        Upgrade.RECONSTRUCTION to 4, Upgrade.SATELLITES to 4, Upgrade.SATELLITE_SPIN to 4,
        Upgrade.PULSE to 5, Upgrade.PULSE_REACH to 5, Upgrade.CHARGES to 5,
        Upgrade.CHARGE_DROP to 5, Upgrade.CHARGE_YIELD to 5, Upgrade.CHARGE_BLAST to 5, Upgrade.LAST_STAND to 5,
        // VAULT
        Upgrade.TRIBUTE to 1,
        Upgrade.BOUNTY_GAIN to 2, Upgrade.WAVE_STIPEND to 2, Upgrade.WAVE_BOUNTY to 2, Upgrade.RECOVERY_AMOUNT to 2,
        Upgrade.MAX_RECOVERY to 3, Upgrade.PARCEL_CHANCE to 3, Upgrade.INTEREST to 3, Upgrade.INTEREST_CAP to 3,
        Upgrade.FREE_ASSAULT to 4, Upgrade.FREE_SHIELD to 4, Upgrade.FREE_LEDGER to 4, Upgrade.BOSS_PARCEL to 4,
        Upgrade.D_WAVE to 5, Upgrade.ENEMY_FORCE_SKIP to 5, Upgrade.ENEMY_BULK_SKIP to 5,
    )

    /** Non-workshop Research Bay projects (meta / utility). */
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
        ResearchProject.WAVE_TEMPO to 4,
        ResearchProject.CHRONO_LEAP to 5,
        ResearchProject.RIFT_ODDS to 5,
        ResearchProject.WATCHFIRE_CONVERGENCE to 5,
        ResearchProject.LIGHT_SPEED_SHOTS to 5,
        ResearchProject.EMBERFORGE_EXT to 5,
    )

    /** Retired upgrades are never sold; they report Stage 1 so nothing else changes for them. */
    fun gateStage(u: Upgrade): Int = GATES[u] ?: 1

    /** Workshop research lines inherit their upgrade's stage; everything else uses the meta schedule. */
    fun gateStage(p: ResearchProject): Int {
        WorkshopLabs.upgradeOf(p)?.let { return gateStage(it) }
        return RESEARCH_GATES[p] ?: 1
    }

    fun highestStage(save: SaveData): Int = Stages.highestUnlocked(save)

    fun isOpen(u: Upgrade, save: SaveData, bypass: Boolean = false): Boolean =
        bypass || u.retired || highestStage(save) >= gateStage(u) || save.level(u) > 0 || earlyFirestrike(u, save)

    /**
     * Extra Firestrike unlock: Stage 1 best (cleared) wave 200, i.e. the Stage 1 wave-200 milestone, in addition to
     * Stage 2. (Stage 2 normally opens at Stage 1 wave 100, so this only matters for saves that keep Stage 2 closed.)
     */
    const val FIRESTRIKE_STAGE1_WAVE = 200
    private fun earlyFirestrike(u: Upgrade, save: SaveData) =
        u == Upgrade.FIRESTRIKE && Stages.best(save, 1) >= FIRESTRIKE_STAGE1_WAVE

    fun isOpen(p: ResearchProject, save: SaveData, bypass: Boolean = false): Boolean {
        if (bypass || p.isRetired) return true
        if (highestStage(save) >= gateStage(p)) return true
        if (save.level(p) > 0) return true
        if (save.activeResearch.any { it.project == p }) return true
        val u = WorkshopLabs.upgradeOf(p)
        // A workshop research line is visible/usable whenever its upgrade is (owned, or Firestrike's wave-200 unlock).
        return u != null && (save.level(u) > 0 || earlyFirestrike(u, save))
    }

    /**
     * Hidden-until-unlocked (hide locked tiles): the upgrades of [tab] a Workshop grid shows, in tab order.
     * Stage-locked upgrades are left out entirely (never shown dimmed); owned ones on existing saves stay.
     */
    fun visibleWorkshop(tab: WorkshopTab, save: SaveData, bypass: Boolean = false): List<Upgrade> =
        Upgrade.ofTab(tab).filter { isOpen(it, save, bypass) }

    /** Hidden-until-unlocked for the Research Bay: stage-locked projects are left out (owned / running ones stay). */
    fun visibleResearch(p: ResearchProject, save: SaveData, bypass: Boolean = false): Boolean =
        isOpen(p, save, bypass)

    /** Short tile label, e.g. "Stage 3". */
    fun shortLabel(stage: Int) = "Stage $stage"
    /** Row / pop-up label, e.g. "Unlock at Stage 3". */
    fun longLabel(stage: Int) = "Unlock at Stage $stage"
}
