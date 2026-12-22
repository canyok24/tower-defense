package com.toasteralley.emberwatch.core

/**
 * Hollow Eye (Dec 22, 2026): a high-tier elite that appears from wave [START_WAVE] on every stage, at most
 * [MAX_ALIVE] alive at a time. It hovers at range, slowly charges for [CHARGE_SECONDS] of game time (its slit
 * opens as it charges) and then fires one beam. The beam ignores the Wall, Barrier and Emberplate and hits Hull Integrity
 * directly; the normal death saves still apply once Hull reaches zero, and the x0.12 enemy damage scale applies.
 * It takes damage and dies to regular tower hits like any other mob. Repulse pushes it back like other mobs,
 * and as a high-tier elite it negates 30% of Repulse pushes.
 */
object HollowEye {
    /** First wave on which a Hollow Eye can appear (every stage). */
    const val START_WAVE = 1_000
    /** Most Hollow Eyes alive at once. */
    const val MAX_ALIVE = 1
    /** Game seconds of charge before each beam. */
    const val CHARGE_SECONDS = 5f
    /** Seconds the fired beam stays visible. */
    const val BEAM_SECONDS = 0.35f
    /** Health multiplier relative to the wave's baseline mob health. */
    const val HP_MULT = 20.0
    /** Beam damage multiplier relative to the wave's baseline mob damage (before the x0.12 enemy damage scale). */
    const val DAMAGE_MULT = 8.0
    /** Cash / bounty multiplier. */
    const val BOUNTY = 12.0
    /** Seconds between spawn checks once it is allowed and none is alive (after one dies, the next comes this soon). */
    const val RESPAWN_SECONDS = 8f
}
