package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 20, 2026: "Ember forge is not supposed to be multiplying percentage and chance. Ember forge is
 * supposed to be multiplying only the output."
 *
 * The Forge multiplies only the output stats: Strike, Hull Integrity, Core Repair, Emberplate, Firestrike,
 * Tribute Per Wave, Wave Ember, Ember Gain, Tribute and Interest Cap. Every percentage or chance stat keeps
 * its Workshop / Research Bay value at any The Forge level, in TowerStats and in the Workshop display.
 */
class ForgeOutputOnlyTest {

    private val outputStats = setOf(
        Upgrade.DAMAGE, Upgrade.HULL_INTEGRITY, Upgrade.CORE_REPAIR, Upgrade.PLATING, Upgrade.FIRESTRIKE,
        Upgrade.WAVE_STIPEND, Upgrade.WAVE_BOUNTY, Upgrade.BOUNTY_GAIN, Upgrade.TRIBUTE, Upgrade.INTEREST_CAP,
    )

    private val hugeEnh = 100.0

    /** Every upgrade at [level], every Workshop Research Bay line maxed, The Forge level [enhLevel]. */
    private fun loaded(enhLevel: Int, level: Int = 20) = SaveData().apply {
        bestWave = 100_000
        for (u in Upgrade.entries) workshop[u.saveKey] = minOf(level, u.maxLevel)
        for (p in ResearchProject.entries) research[p.saveKey] = p.maxLevel
        // Keep The Forge Research line at 0 so the baseline really has The Forge x1.
        research[ResearchProject.FORGE_EXT.saveKey] = 0
        enhancement = enhLevel
    }

    private fun maxedForge(level: Int = 20) = loaded(Enhancement.ENHANCEMENT_CAP, level).apply {
        research[ResearchProject.FORGE_EXT.saveKey] = ForgeLabs.lineLevels(ForgeUpgrade.FORGE)
    }

    @Test fun onlyOutputStatsAreMarkedAsForgeScaled() {
        for (u in Upgrade.entries) {
            assertEquals(u.name, u in outputStats, u.enhancementScales)
        }
        // Strike Rate and Strike Distance are never The Forge-scaled.
        assertFalse(Upgrade.ATTACK_SPEED.enhancementScales)
        assertFalse(Upgrade.RANGE.enhancementScales)
    }

    @Test fun workshopDisplayLeavesEveryPercentageAndChanceStatUnchangedAtHugeForge() {
        for (u in Upgrade.entries) {
            if (u in outputStats) continue
            for (l in listOf(0, 1, 5, minOf(20, u.maxLevel), u.maxLevel)) {
                assertEquals(u.name + " L" + l, u.format(l), u.formatEnhanced(l, hugeEnh))
                assertEquals(u.name + " L" + l + " compact", u.format(l), u.formatEnhanced(l, hugeEnh, showBase = false))
            }
        }
        // Named checks from the request.
        for (u in listOf(
            Upgrade.CRIT_CHANCE, Upgrade.BARRIER, Upgrade.INTEREST, Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD,
            Upgrade.FREE_LEDGER, Upgrade.RECOVERY_AMOUNT, Upgrade.MAX_RECOVERY, Upgrade.PARCEL_CHANCE,
            Upgrade.BOSS_PARCEL, Upgrade.ENEMY_FORCE_SKIP, Upgrade.ENEMY_BULK_SKIP, Upgrade.RAPID_FIRE,
            Upgrade.TRUE_DAMAGE, Upgrade.COUNTERFIRE, Upgrade.DRAIN, Upgrade.LAST_STAND, Upgrade.REPULSE,
            Upgrade.SPLASH, Upgrade.SHRED_ARMOR, Upgrade.CHARGE_DROP, Upgrade.SUPER_CRIT,
        )) {
            val l = minOf(10, u.maxLevel)
            assertEquals(u.name, u.format(l), u.formatEnhanced(l, hugeEnh))
        }
    }

    @Test fun workshopDisplayStillScalesOutputStats() {
        val enh = Enhancement.multiplier(100)
        assertTrue(enh > 1.0)
        val tag = "×" + "%.2f".format(enh)
        for (u in outputStats) {
            val l = minOf(10, u.maxLevel)
            val shown = u.formatEnhanced(l, enh)
            assertTrue(u.name + ": " + shown, shown.contains(tag))
        }
        assertTrue(Upgrade.PLATING.formatEnhanced(20, enh).contains("= " + NumberFormat.compact(Upgrade.PLATING.value(20) * enh)))
        assertTrue(Upgrade.WAVE_STIPEND.formatEnhanced(10, enh).contains("= " + NumberFormat.compact(Upgrade.WAVE_STIPEND.value(10) * enh)))
        assertTrue(Upgrade.WAVE_BOUNTY.formatEnhanced(10, enh).contains("= " + NumberFormat.compact(Upgrade.WAVE_BOUNTY.value(10) * enh)))
        assertTrue(Upgrade.INTEREST_CAP.formatEnhanced(10, enh).contains("= x%.2f".format(Upgrade.INTEREST_CAP.value(10) * enh)))
        // Firestrike shows its multiplier 1 + bonus, with the bonus scaled.
        assertTrue(Upgrade.FIRESTRIKE.formatEnhanced(10, enh).contains("= x%.2f".format(1.0 + Upgrade.FIRESTRIKE.value(10) * enh)))
        // Ember Gain and Tribute scale the bonus part only: 1 + (v - 1) x enh.
        assertTrue(Upgrade.BOUNTY_GAIN.formatEnhanced(10, enh).contains("= x%.2f".format(1.0 + (Upgrade.BOUNTY_GAIN.value(10) - 1.0) * enh)))
        assertTrue(Upgrade.TRIBUTE.formatEnhanced(10, enh).contains("= x%.2f".format(1.0 + (Upgrade.TRIBUTE.value(10) - 1.0) * enh)))
    }

    @Test fun towerStatsLeavesEveryPercentageAndChanceStatUnchangedAtMaxForge() {
        val base = TowerStats.resolve(loaded(0))
        val forged = TowerStats.resolve(maxedForge())
        assertEquals(1.0, base.enhancement, 0.0)
        assertTrue("max The Forge " + forged.enhancement, forged.enhancement >= hugeEnh)

        // Percentage / chance stats.
        assertEquals(base.critChance, forged.critChance, 0.0)
        assertEquals(base.superCritChance, forged.superCritChance, 0.0)
        assertEquals(base.defense, forged.defense, 0.0)                 // Barrier
        assertEquals(base.lifesteal, forged.lifesteal, 0.0)             // Drain
        assertEquals(base.deathDefy, forged.deathDefy, 0.0)             // Last Stand
        assertEquals(base.knockbackChance, forged.knockbackChance, 0.0) // Repulse
        assertEquals(base.thorns, forged.thorns, 0.0)                   // Counterfire (% of enemy max health)
        assertEquals(base.interest, forged.interest, 0.0)               // Interest Per Wave
        for (tab in WorkshopTab.entries) {
            assertEquals(tab.name, base.freeChance.getValue(tab), forged.freeChance.getValue(tab), 0.0)
        }
        assertEquals(base.degradeChance, forged.degradeChance, 0.0)     // D-Wave
        assertEquals(base.forceSkip, forged.forceSkip, 0.0)             // Smokescreen
        assertEquals(base.bulkSkip, forged.bulkSkip, 0.0)               // Firebreak
        assertEquals(base.recoveryAmount, forged.recoveryAmount, 0.0)   // Rekindle
        assertEquals(base.maxRecovery, forged.maxRecovery, 0.0)         // Rekindle Cap
        assertEquals(base.parcelChance, forged.parcelChance, 0.0)       // Extra Heal Chance
        assertEquals(base.bossParcelChance, forged.bossParcelChance, 0.0)
        assertEquals(base.rapidChance, forged.rapidChance, 0.0)         // Firestorm Chance
        assertEquals(base.bounceChance, forged.bounceChance, 0.0)       // Ricochet / Echo Reach
        assertEquals(base.multishotChance, forged.multishotChance, 0.0)
        assertEquals(base.rendPerHit, forged.rendPerHit, 0.0)           // Slagmelt
        assertEquals(base.rendMax, forged.rendMax, 0.0)
        assertEquals(base.splashChance, forged.splashChance, 0.0)
        assertEquals(base.splashPortion, forged.splashPortion, 0.0)
        assertEquals(base.trueDamage, forged.trueDamage, 0.0)
        assertEquals(base.chargeDropChance, forged.chargeDropChance, 0.0)
        assertEquals(base.burnDps, forged.burnDps, 0.0)
        assertEquals(base.wallRegenPerSec, forged.wallRegenPerSec, 0.0)
        // Crit factors stay unscaled (1.3.24).
        assertEquals(base.critFactor, forged.critFactor, 0.0)
        assertEquals(base.superCritFactor, forged.superCritFactor, 0.0)
        // Strike Rate and Strike Distance stay unscaled.
        assertEquals(base.fireRate, forged.fireRate, 0.0)
        assertEquals(base.range, forged.range, 0.0)
    }

    @Test fun towerStatsStillScalesOutputStatsAtMaxForge() {
        val base = TowerStats.resolve(loaded(0))
        val forged = TowerStats.resolve(maxedForge())
        val e = forged.enhancement
        fun scaled(name: String, a: Double, b: Double) = assertEquals(name, a * e, b, kotlin.math.abs(a * e) * 1e-9)
        scaled("Strike", base.damage, forged.damage)
        scaled("Hull Integrity", base.maxHealth, forged.maxHealth)
        scaled("Core Repair", base.regenPerSec, forged.regenPerSec)
        scaled("Emberplate", base.defenseAbs, forged.defenseAbs)
        scaled("Firestrike", base.damagePerMeter, forged.damagePerMeter)
        scaled("Tribute Per Wave", base.waveStipend, forged.waveStipend)
        scaled("Wave Ember", base.waveEmber, forged.waveEmber)
        scaled("Interest Cap", base.interestCapWaveCash, forged.interestCapWaveCash)
        scaled("Starting Cash", base.startingCash, forged.startingCash)
        assertEquals("Ember Gain", 1.0 + (base.emberGain - 1.0) * e, forged.emberGain, 1e-9)
        assertEquals("Tribute", 1.0 + (base.tribute - 1.0) * e, forged.tribute, 1e-9)
        assertTrue(base.damage > 0 && base.waveStipend > 0 && base.interestCapWaveCash > 0)
    }

    @Test fun lowLevelPercentageStatsAreNotInflatedByForge() {
        // The reported symptoms: low-level percentage stats jumping to their caps at The Forge level 1+.
        for (u in listOf(Upgrade.INTEREST, Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER,
            Upgrade.MAX_RECOVERY, Upgrade.PARCEL_CHANCE, Upgrade.ENEMY_FORCE_SKIP, Upgrade.ENEMY_BULK_SKIP, Upgrade.RAPID_FIRE)) {
            val s0 = SaveData().apply { workshop[u.saveKey] = 1 }
            val s1 = SaveData().apply { workshop[u.saveKey] = 1; enhancement = Enhancement.ENHANCEMENT_CAP }
            val a = TowerStats.resolve(s0); val b = TowerStats.resolve(s1)
            assertEquals(u.name, u.format(1), u.formatEnhanced(1, b.enhancement))
            when (u) {
                Upgrade.INTEREST -> assertEquals(a.interest, b.interest, 0.0)
                Upgrade.FREE_ASSAULT -> assertEquals(a.freeChance.getValue(WorkshopTab.ASSAULT), b.freeChance.getValue(WorkshopTab.ASSAULT), 0.0)
                Upgrade.FREE_SHIELD -> assertEquals(a.freeChance.getValue(WorkshopTab.SHIELD), b.freeChance.getValue(WorkshopTab.SHIELD), 0.0)
                Upgrade.FREE_LEDGER -> assertEquals(a.freeChance.getValue(WorkshopTab.LEDGER), b.freeChance.getValue(WorkshopTab.LEDGER), 0.0)
                Upgrade.MAX_RECOVERY -> assertEquals(a.maxRecovery, b.maxRecovery, 0.0)
                Upgrade.PARCEL_CHANCE -> assertEquals(a.parcelChance, b.parcelChance, 0.0)
                Upgrade.ENEMY_FORCE_SKIP -> assertEquals(a.forceSkip, b.forceSkip, 0.0)
                Upgrade.ENEMY_BULK_SKIP -> assertEquals(a.bulkSkip, b.bulkSkip, 0.0)
                else -> assertEquals(a.rapidChance, b.rapidChance, 0.0)
            }
        }
    }

    @Test fun forgeScreenDescribesOutputOnlyScaling() {
        val note = com.toasteralley.emberwatch.ui.EnhancementRows.OUTPUT_ONLY_NOTE
        assertTrue(note, note.contains("output only"))
        assertTrue(note, note.contains("Percentage and chance stats are not multiplied"))
        assertTrue(ForgeUpgrade.FORGE.description.contains("output only"))
    }

    @Test fun forgeCostRebalanceKeepsMultipliersAndRaisesEmberPrices() {
        assertEquals(1.0, Enhancement.multiplier(0), 1e-9)
        assertEquals(2.0, Enhancement.multiplier(10), 1e-9)
        assertEquals(5.86, Enhancement.multiplier(50), 0.005)
        assertEquals(9.57, Enhancement.multiplier(100), 0.005)
        assertEquals(19.87, Enhancement.multiplier(250), 0.005)
        assertEquals(39.46, Enhancement.multiplier(500), 0.005)
        assertEquals(100.0, Enhancement.multiplier(1000), 1e-6)
        assertEquals(150.0, Enhancement.maxMultiplier(), 1e-6)
        assertEquals(5e9, Enhancement.cost(0), 0.0)
        assertTrue(Enhancement.cumulativeCost(10) in 35e15..50e15)
        assertTrue(Enhancement.cumulativeCost(70) in 441e21..1e24)
        assertTrue(Enhancement.cost(999) >= 1e27 && Enhancement.cost(999).isFinite())
        for (l in 0 until 1000) assertTrue("L$l", Enhancement.cost(l + 1) > Enhancement.cost(l))
    }
}
