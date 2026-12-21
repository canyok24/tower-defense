package com.toasteralley.emberwatch.core

/**
 * Catalog of Emberforge (Enhancement-tab) upgrades. Today there is a single
 * global multiplier; add a new [EmberforgeUpgrade] and a [PROJECTS] entry
 * (plus its [ResearchProject]) and the Research Bay lists it under the
 * Emberforge group automatically.
 *
 * Each line uses the same cost / time growth as Workshop research. The
 * Emberforge line itself multiplies the live Emberforge factor
 * (+0.5% per level, ×1.50 at the 100-level cap).
 */
enum class EmberforgeUpgrade(
    val label: String,
    val description: String,
    val maxLevel: Int,
    val gateWave: Int,
) {
    EMBERFORGE(
        "Emberforge",
        "Multiplies output only: damage, health, regen, plating, perks, ultimates, cash and Ember income. Percentage and chance stats are not multiplied",
        Enhancement.ENHANCEMENT_CAP,
        Gates.ENHANCEMENT_WAVE,
    );
}

object EmberforgeLabs {
    val PROJECTS: Map<EmberforgeUpgrade, ResearchProject> = mapOf(
        EmberforgeUpgrade.EMBERFORGE to ResearchProject.EMBERFORGE_EXT,
    )

    fun project(u: EmberforgeUpgrade): ResearchProject = PROJECTS.getValue(u)

    fun upgradeOf(p: ResearchProject): EmberforgeUpgrade? =
        PROJECTS.entries.firstOrNull { it.value == p }?.key

    fun lineLevels(u: EmberforgeUpgrade): Int = when {
        u.maxLevel >= 1_000 -> 100
        u.maxLevel >= 200 -> 75
        u.maxLevel >= 100 -> 50
        u.maxLevel >= 80 -> 40
        u.maxLevel >= 50 -> 30
        else -> 25
    }

    /** +0.5% Emberforge multiplier per research level (×1.50 at 100). */
    const val MULT_PER_LEVEL = 0.005

    fun effect(u: EmberforgeUpgrade, researchLevel: Int): Double {
        val cap = lineLevels(u)
        return 1.0 + MULT_PER_LEVEL * researchLevel.coerceIn(0, cap)
    }

    fun effect(u: EmberforgeUpgrade, save: SaveData): Double = effect(u, save.level(project(u)))

    /** Combined Emberforge research multiplier (product of every line). */
    fun multiplierBonus(save: SaveData): Double =
        EmberforgeUpgrade.entries.fold(1.0) { acc, u -> acc * effect(u, save) }

    /** Product of every Emberforge research line at its current cap. */
    fun maxMultiplierBonus(): Double =
        EmberforgeUpgrade.entries.fold(1.0) { acc, u -> acc * effect(u, lineLevels(u)) }
}
