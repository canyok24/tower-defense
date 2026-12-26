package com.toasteralley.emberwatch.core

/**
 * Lean v1.0 launch lockouts (Dec 26, 2026).
 *
 * v1.0 launches lean: the post-launch systems [PostLaunchSystem.ANCIENTS], [PostLaunchSystem.RUNES] (and Rune
 * Proficiency), [PostLaunchSystem.BLESSINGS], [PostLaunchSystem.HEIRLOOMS], [PostLaunchSystem.HEARTH_FESTIVALS] and
 * [PostLaunchSystem.GUILDS] stay fully intact in code, data and tests, but are hidden and cannot be opened while
 * [leanLaunch] is on. Only [StageDefinitions.STAGE_COUNT] (5) stages ship; Stages 6-25 stay parked.
 *
 * Everything can be switched back on without changing those systems:
 *  - [unlockAllSystemsForTesting]: test harness / full-system stress simulations.
 *  - the debug menu's "Bypass progression gates" flag (debug builds only, see [DebugGate]), passed as debugBypass.
 *  - set [leanLaunch] to false in a post-launch update to ship every system.
 *
 * Fresh-save rules that belong to the lean launch (4 starter Workshop stats, the Vault locked until Ember Tokens
 * dropped by mobs are saved) are decided here too, so one place defines the launch experience.
 */
enum class PostLaunchSystem(val label: String) {
    ANCIENTS("Ancients"),
    RUNES("Runes"),
    BLESSINGS("Blessings"),
    HEIRLOOMS("Heirlooms"),
    HEARTH_FESTIVALS("Hearth Festivals"),
    GUILDS("Guilds"),
}

object LaunchConfig {
    /** v1.0 launch default: post-launch systems are locked and hidden. */
    const val LEAN_LAUNCH_DEFAULT = true

    /** Runtime switch for the lean launch (starts at [LEAN_LAUNCH_DEFAULT]). */
    @Volatile var leanLaunch: Boolean = LEAN_LAUNCH_DEFAULT

    /** Test harness / stress-test override: exposes every post-launch system and the Vault. */
    @Volatile var unlockAllSystemsForTesting: Boolean = defaultTestOverride()

    /**
     * The JVM unit-test suite (Robolectric on the classpath, never present in the app) exercises the full
     * post-launch game, so it starts with every system exposed. Lean-launch tests turn this off explicitly.
     */
    private fun defaultTestOverride(): Boolean = try {
        Class.forName("org.robolectric.RobolectricTestRunner"); true
    } catch (e: Throwable) {
        false
    }

    /** Restores the launch defaults (used by tests to isolate themselves). */
    fun resetToLaunchDefaults() {
        leanLaunch = LEAN_LAUNCH_DEFAULT
        unlockAllSystemsForTesting = defaultTestOverride()
    }

    /** True when the full post-launch game is exposed (lean launch off, test override, or debug bypass). */
    fun allSystemsUnlocked(debugBypass: Boolean = false): Boolean =
        !leanLaunch || unlockAllSystemsForTesting || debugBypass

    /** True when [system] is available (visible and openable). */
    fun isAvailable(system: PostLaunchSystem, debugBypass: Boolean = false): Boolean = allSystemsUnlocked(debugBypass)

    fun ancientsAvailable(debugBypass: Boolean = false) = isAvailable(PostLaunchSystem.ANCIENTS, debugBypass)
    fun runesAvailable(debugBypass: Boolean = false) = isAvailable(PostLaunchSystem.RUNES, debugBypass)
    fun blessingsAvailable(debugBypass: Boolean = false) = isAvailable(PostLaunchSystem.BLESSINGS, debugBypass)
    fun heirloomsAvailable(debugBypass: Boolean = false) = isAvailable(PostLaunchSystem.HEIRLOOMS, debugBypass)
    fun hearthFestivalsAvailable(debugBypass: Boolean = false) = isAvailable(PostLaunchSystem.HEARTH_FESTIVALS, debugBypass)
    fun guildsAvailable(debugBypass: Boolean = false) = isAvailable(PostLaunchSystem.GUILDS, debugBypass)

    /** The post-launch system a Research Bay line belongs to, or null for lines that ship in v1.0. */
    fun researchOwner(p: ResearchProject): PostLaunchSystem? = when {
        BlessingResearch.isBlessingLine(p) -> PostLaunchSystem.BLESSINGS
        p.isAncientLine || p == ResearchProject.WATCHFIRE_CONVERGENCE -> PostLaunchSystem.ANCIENTS
        else -> null
    }

    /** False when [p] belongs to a post-launch system that is locked out. */
    fun researchVisible(p: ResearchProject, debugBypass: Boolean = false): Boolean {
        val owner = researchOwner(p) ?: return true
        return isAvailable(owner, debugBypass)
    }

    // ------------------------------------------------------------------ Vault (Ember Tokens)

    /** Saved Ember Tokens needed to open the Vault. */
    const val VAULT_EMBER_TOKENS_REQUIRED = 1L

    const val VAULT_LOCKED_TEXT =
        "Vault locked. The Vault unlocks once you save Ember Tokens dropped by mobs."

    /**
     * The Vault (LEDGER Workshop tab) opens once at least [VAULT_EMBER_TOKENS_REQUIRED] Ember Token dropped by mobs
     * has been saved, on saves carried over from before the lean launch ([SaveData.vaultLegacyOpen]), or with the
     * debug bypass / test override.
     */
    fun vaultOpen(save: SaveData, debugBypass: Boolean = false): Boolean =
        debugBypass || unlockAllSystemsForTesting || save.vaultLegacyOpen ||
            save.emberTokens >= VAULT_EMBER_TOKENS_REQUIRED

    /** Ember Tokens dropped by one mob kill: 1 per mob, deterministic and the same for every mob. */
    const val EMBER_TOKENS_PER_MOB = 1L
}
