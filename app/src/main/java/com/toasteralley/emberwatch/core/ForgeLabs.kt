package com.toasteralley.emberwatch.core

/**
 * Catalog of The Forge (Enhancement-tab) upgrades. Today there is a single
 * global multiplier; add a new [ForgeUpgrade] and a [PROJECTS] entry
 * (plus its [ResearchProject]) and the Research Bay lists it under the
 * The Forge group automatically.
 *
 * Each line uses the same cost / time growth as Workshop research. The
 * The Forge line itself multiplies the live factor of The Forge
 * (+0.5% per level, ×1.50 at the 100-level cap).
 */
enum class ForgeUpgrade(
    val label: String,
    val description: String,
    val maxLevel: Int,
    val gateWave: Int,
) {
    FORGE(
        "The Forge",
        "Multiplies output only: damage, health, regen, plating, perks, ultimates, cash and Ember income. Percentage and chance stats are not multiplied",
        Enhancement.ENHANCEMENT_CAP,
        Gates.ENHANCEMENT_WAVE,
    );
}

object ForgeLabs {
    val PROJECTS: Map<ForgeUpgrade, ResearchProject> = mapOf(
        ForgeUpgrade.FORGE to ResearchProject.FORGE_EXT,
    )

    fun project(u: ForgeUpgrade): ResearchProject = PROJECTS.getValue(u)

    fun upgradeOf(p: ResearchProject): ForgeUpgrade? =
        PROJECTS.entries.firstOrNull { it.value == p }?.key

    fun lineLevels(u: ForgeUpgrade): Int = when {
        u.maxLevel >= 1_000 -> 100
        u.maxLevel >= 200 -> 75
        u.maxLevel >= 100 -> 50
        u.maxLevel >= 80 -> 40
        u.maxLevel >= 50 -> 30
        else -> 25
    }

    /** +0.5% The Forge multiplier per research level (×1.50 at 100). */
    const val MULT_PER_LEVEL = 0.005

    fun effect(u: ForgeUpgrade, researchLevel: Int): Double {
        val cap = lineLevels(u)
        return 1.0 + MULT_PER_LEVEL * researchLevel.coerceIn(0, cap)
    }

    fun effect(u: ForgeUpgrade, save: SaveData): Double = effect(u, save.level(project(u)))

    /** Combined The Forge research multiplier (product of every line). */
    fun multiplierBonus(save: SaveData): Double =
        ForgeUpgrade.entries.fold(1.0) { acc, u -> acc * effect(u, save) }

    /** Product of every research line of The Forge at its current cap. */
    fun maxMultiplierBonus(): Double =
        ForgeUpgrade.entries.fold(1.0) { acc, u -> acc * effect(u, lineLevels(u)) }
}
