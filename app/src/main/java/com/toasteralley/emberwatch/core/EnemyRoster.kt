package com.toasteralley.emberwatch.core

/**
 * The locked 12-mob roster (Dec 26, 2026): four tiers of three mobs each.
 *
 *   Common    : Trooper (yellow circle), Scout (four-point star), Crusher (six-point star)
 *   Advanced  : Archer (chevron), Cleric (green dart + heal aura), Boss (double octagon, the wave boss)
 *   Elite     : Sniper (elongated hexagon), Suppressor (heptagon), Detonator (octagon)
 *   Legendary : Shatterer (nonagon), Sovereign Warlord (decagon), Centurion (nested octagons)
 *
 * Each roster mob keeps the stable [MobShape] constant (and so the ordinal / save key) of the outline it uses.
 * Shapes outside the roster stay in the enum only so older saves and codex entries still load; they no longer spawn.
 */
enum class RosterTier(val label: String) { COMMON("Common"), ADVANCED("Advanced"), ELITE("Elite"), LEGENDARY("Legendary") }

enum class RosterMob(
    val shape: MobShape,
    val label: String,
    val rosterTier: RosterTier,
    /** Base Ember dropped on kill, before every Ember multiplier. */
    val baseEmber: Double,
    /** Chance that the base Ember drop happens (Trooper: 20%; every other mob: always). */
    val dropChance: Double = 1.0,
) {
    TROOPER(MobShape.ELLIPSE, "Trooper", RosterTier.COMMON, 1.0, 0.20),
    SCOUT(MobShape.HEPTAGON, "Scout", RosterTier.COMMON, 1.0),
    CRUSHER(MobShape.OCTAGON, "Crusher", RosterTier.COMMON, 1.0),
    ARCHER(MobShape.CHEVRON, "Archer", RosterTier.ADVANCED, 2.0),
    CLERIC(MobShape.ARROWHEAD, "Cleric", RosterTier.ADVANCED, 2.0),
    BOSS(MobShape.SPIRAL, "Boss", RosterTier.ADVANCED, 10.0),
    SNIPER(MobShape.CRESCENT, "Sniper", RosterTier.ELITE, 4.0),
    SUPPRESSOR(MobShape.TRAPEZOID, "Suppressor", RosterTier.ELITE, 4.0),
    DETONATOR(MobShape.RING, "Detonator", RosterTier.ELITE, 4.0),
    SHATTERER(MobShape.NONAGON, "Shatterer", RosterTier.LEGENDARY, 5.0),
    SOVEREIGN_WARLORD(MobShape.DECAGON, "Sovereign Warlord", RosterTier.LEGENDARY, 5.0),
    CENTURION(MobShape.STAR, "Centurion", RosterTier.LEGENDARY, 5.0);

    companion object {
        private val byShape: Map<MobShape, RosterMob> = entries.associateBy { it.shape }

        /** The roster mob drawn with [shape], or null for a retired shape or the Hollow Eye. */
        fun of(shape: MobShape): RosterMob? = byShape[shape]

        /** Roster mobs that spawn as regular wave mobs (every roster mob except the wave Boss). */
        fun pool(tier: RosterTier): List<RosterMob> = entries.filter { it.rosterTier == tier && it != BOSS }

        val ROSTER_SHAPES: Set<MobShape> = byShape.keys

        // ---- ability tuning ----
        /** Cleric: heal aura radius (world units) and the share of max HP restored per second to mobs inside it. */
        const val CLERIC_AURA_RADIUS = 0.22f
        const val CLERIC_HEAL_PER_SEC = 0.03
        /** Sniper: stops this far (world units) below the top edge, charges its laser, then fires one heavy shot. */
        const val SNIPER_EDGE_DEPTH = 0.10f
        const val SNIPER_CHARGE_SECONDS = 2.0f
        const val SNIPER_SHOT_MULT = 3.0
        const val SNIPER_SHOT_VISIBLE = 0.25f
        /** Suppressor: flat Strike Rate cut while its beam touches the tower; never stacks. */
        const val SUPPRESSOR_STRIKE_RATE_CUT = 0.30
        /** Detonator: blast radius as a share of tower range; damage from 1.5x to 4x the wave attack, 5x on contact. */
        const val DETONATOR_BLAST_RANGE_SHARE = 0.35f
        const val DETONATOR_MIN_MULT = 1.5
        const val DETONATOR_MAX_MULT = 4.0
        const val DETONATOR_CONTACT_MULT = 5.0
        /** Shatterer: tower Shield damage reduction is cut by this share while any Shatterer lives. */
        const val SHATTERER_SHIELD_CUT = 0.25
        /** Sovereign Warlord Haste-Core: field radius (world units) and speed multiplier inside it. */
        const val HASTE_RADIUS = 0.25f
        const val HASTE_MULT = 2f
        /** Centurion Unstoppable March: crowd-control immune while above this share of max HP. */
        const val CENTURION_IMMUNE_ABOVE = 0.5
        /** Legendary arrival cue length (seconds). */
        const val LEGENDARY_CUE_SECONDS = 1.5f

        /**
         * Base Ember a kill of [shape] drops before multipliers, as an expected value (Trooper: 1 x 20% = 0.2).
         * Retired shapes and the Hollow Eye keep a plain 1 base Ember so nothing ever drops nothing.
         */
        fun expectedBaseEmber(shape: MobShape, isBoss: Boolean): Double {
            if (isBoss) return BOSS.baseEmber
            val r = of(shape) ?: return 1.0
            return r.baseEmber * r.dropChance
        }
    }
}
