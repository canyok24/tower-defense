package com.toasteralley.emberwatch.core

import kotlin.math.roundToLong

/**
 * Dec 26, 2026: Workshop upgrades are no longer opened by Stage milestone gates. Every non-starter Assault,
 * Shield and Vault upgrade is bought once with Ember in the Workshop, the way The Tower opens Workshop stats
 * with Coins. Stage / wave milestone unlocks stay only for the Research Bay.
 *
 * Unlock price = The Tower's coin unlock price of the equivalent stat x [PRICE_FACTOR], rounded to a whole number.
 * [PRICE_FACTOR] is 1.02 (+2%). Stats that exist only in Emberwatch use the Tower price of the stat in the same
 * family: Splash, True Damage and Burn follow the jump-shot unlock (10,000); D-Wave follows the Enemy Level Skips (1B).
 */
object WorkshopUnlocks {
    /** +2% over The Tower's coin unlock price. */
    const val PRICE_FACTOR = 1.02

    /** The Tower coin unlock price of the equivalent stat, for every non-starter Workshop upgrade. */
    val TOWER_COIN_UNLOCK: Map<Upgrade, Long> = linkedMapOf(
        // ASSAULT
        Upgrade.RANGE to 50L,                       // Range (Strike Distance): lean v1.0 launch, no longer a starter
        Upgrade.FIRESTRIKE to 50L,                 // Damage / Meter
        Upgrade.CHAIN_BARRAGE to 400L,             // The Tower extra-target unlock
        Upgrade.FIRESTORM to 1_500L,               // The Tower burst-duration unlock
        Upgrade.RAPID_FIRE to 1_500L,              // The Tower burst-chance unlock
        Upgrade.RICOCHET to 10_000L,               // The Tower jump-shot unlock
        Upgrade.ECHO_REACH to 10_000L,             // The Tower jump-shot unlock
        Upgrade.SPLASH to 10_000L,                 // Emberwatch-only: jump-shot family
        Upgrade.TRUE_DAMAGE to 10_000L,            // Emberwatch-only: jump-shot family
        Upgrade.BURN to 10_000L,                   // Emberwatch-only: jump-shot family
        Upgrade.CRIT_SURGE to 100_000_000L,        // Super Crit
        Upgrade.SHRED_ARMOR to 500_000_000_000L,   // The Tower armor-shred unlock
        // SHIELD
        Upgrade.BARRIER to 75L,                    // Defense %
        Upgrade.PLATING to 75L,                    // Defense Absolute (unlocks with Defense % for 75 coins); Dec 26, 2026
        Upgrade.COUNTERFIRE to 500L,               // Thorns
        Upgrade.DRAIN to 2_000L,                   // Lifesteal
        Upgrade.REPULSE to 5_000L,                 // Knockback
        Upgrade.SATELLITES to 15_000L,             // Orbs
        Upgrade.SATELLITE_SPIN to 15_000L,         // Orb Speed
        Upgrade.PULSE to 100_000L,                 // Shockwave
        Upgrade.PULSE_DAMAGE to 100_000L,          // Shockwave
        Upgrade.PULSE_REACH to 100_000L,           // Shockwave
        Upgrade.CHARGES to 400_000L,               // Land Mines
        Upgrade.CHARGE_DROP to 400_000L,           // Land Mines
        Upgrade.CHARGE_YIELD to 400_000L,          // Land Mines
        Upgrade.CHARGE_BLAST to 400_000L,          // Land Mines
        Upgrade.LAST_STAND to 1_500_000L,          // Death Defy
        Upgrade.FORTIFICATION to 500_000_000L,     // Wall
        Upgrade.RECONSTRUCTION to 500_000_000L,    // Wall
        // VAULT
        Upgrade.TRIBUTE to 25L,                     // Cash Bonus (Tribute): lean v1.0 launch, no longer a starter
        Upgrade.WAVE_STIPEND to 40L,               // Cash / Wave
        Upgrade.BOUNTY_GAIN to 100L,               // Coins / Kill Bonus
        Upgrade.WAVE_BOUNTY to 100L,               // Coins / Wave
        Upgrade.FREE_ASSAULT to 800L,              // Free Upgrades
        Upgrade.FREE_SHIELD to 800L,
        Upgrade.FREE_LEDGER to 800L,
        Upgrade.INTEREST to 5_000L,                // Interest / Wave
        Upgrade.INTEREST_CAP to 5_000L,
        Upgrade.RECOVERY_AMOUNT to 1_500_000L,     // Recovery Packages
        Upgrade.MAX_RECOVERY to 1_500_000L,
        Upgrade.PARCEL_CHANCE to 1_500_000L,
        Upgrade.BOSS_PARCEL to 1_500_000L,
        Upgrade.D_WAVE to 1_000_000_000L,          // Emberwatch-only: Enemy Level Skip family
        Upgrade.ENEMY_FORCE_SKIP to 1_000_000_000L, // Enemy Attack Level Skip
        Upgrade.ENEMY_BULK_SKIP to 1_000_000_000L,  // Enemy Health Level Skip
    )

    fun priceFor(towerCoins: Long, factor: Double = PRICE_FACTOR): Long = (towerCoins * factor).roundToLong()

    /** True when [u] must be unlocked with Ember before its levels can be bought. Starters and retired lines never are. */
    fun needsUnlock(u: Upgrade): Boolean = !u.retired && u in TOWER_COIN_UNLOCK

    /** Ember price to unlock [u]; 0 for starters and retired lines. */
    fun unlockCost(u: Upgrade): Long = TOWER_COIN_UNLOCK[u]?.let { priceFor(it) } ?: 0L

    /** Unlocked: starter, retired, debug [bypass], bought with Ember, or already owned (permanent level > 0). */
    fun isUnlocked(u: Upgrade, save: SaveData, bypass: Boolean = false): Boolean =
        bypass || (u.retired && save.level(u) > 0) || (!u.retired && !needsUnlock(u)) ||
            u.saveKey in save.workshopEmberUnlocks || save.level(u) > 0

    fun canUnlock(u: Upgrade, save: SaveData): Boolean =
        needsUnlock(u) && !isUnlocked(u, save) && save.ember >= unlockCost(u).toDouble()

    /** Pays the Ember unlock price and opens [u] at level 0. Returns true when the unlock was bought. */
    fun unlock(u: Upgrade, save: SaveData): Boolean {
        if (!canUnlock(u, save)) return false
        val cost = unlockCost(u).toDouble()
        save.ember -= cost
        save.workshopEmberUnlocks += u.saveKey
        save.lifetime.spendEmber(EmberSpend.WORKSHOP, cost, u)
        return true
    }

    /** Opens every Ember-unlock upgrade without charging (test fixtures and debug tools). */
    fun unlockAll(save: SaveData) { for (u in TOWER_COIN_UNLOCK.keys) save.workshopEmberUnlocks += u.saveKey }

    /** Locked tile label, e.g. "Unlock 1.53K". */
    fun lockedLabel(u: Upgrade): String = "Unlock " + NumberFormat.compact(unlockCost(u).toDouble())

    /** Locked reason, e.g. "Unlock Firestorm Duration for 1,530 Ember". */
    fun lockedText(u: Upgrade): String = "Unlock ${u.label} for ${NumberFormat.compact(unlockCost(u).toDouble())} Ember"

    /**
     * One-time carry-over for saves written before Ember unlocks: every upgrade the old Stage milestone gates had
     * already opened (or that has levels) stays open, so no existing save loses access.
     */
    fun seedLegacyUnlocks(save: SaveData) {
        for (u in TOWER_COIN_UNLOCK.keys) {
            if (save.level(u) > 0 || StageUnlocks.legacyMilestoneOpen(u, save)) save.workshopEmberUnlocks += u.saveKey
        }
        save.workshopUnlocksSeeded = true
    }

    /**
     * Dec 26, 2026: Emberplate stopped being a Shield starter and became an Ember unlock. Every save written before
     * that change had Emberplate open from the start, so it stays open on those saves (see [SaveData.emberplateStarterCarried]).
     */
    fun carryEmberplateStarter(save: SaveData) {
        save.workshopEmberUnlocks += Upgrade.PLATING.saveKey
        save.emberplateStarterCarried = true
    }

    /**
     * Dec 26, 2026 lean v1.0 launch: Strike Distance and Tribute stopped being starters and became Ember unlocks.
     * Every save written before that change had both open from the start, so they stay open on those saves
     * (see [SaveData.leanStartersCarried]).
     */
    fun carryLeanStarters(save: SaveData) {
        save.workshopEmberUnlocks += Upgrade.RANGE.saveKey
        save.workshopEmberUnlocks += Upgrade.TRIBUTE.saveKey
        save.leanStartersCarried = true
    }
}
