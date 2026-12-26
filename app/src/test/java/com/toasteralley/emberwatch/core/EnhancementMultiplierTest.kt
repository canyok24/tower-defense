package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnhancementMultiplierTest {

    private val enh100 = Enhancement.multiplier(100)

    private fun workshop(): SaveData = SaveData().apply {
        bestWave = 100
        // ASSAULT
        workshop[Upgrade.DAMAGE.saveKey] = 10
        workshop[Upgrade.HULL_INTEGRITY.saveKey] = 10
        workshop[Upgrade.CRIT_CHANCE.saveKey] = 10
        workshop[Upgrade.CRIT_FACTOR.saveKey] = 10
        workshop[Upgrade.RANGE.saveKey] = 10
        workshop[Upgrade.ATTACK_SPEED.saveKey] = 10
        workshop[Upgrade.FIRESTRIKE.saveKey] = 10
        workshop[Upgrade.MULTISHOT.saveKey] = 10
        workshop[Upgrade.SATELLITES.saveKey] = 5
        // SHIELD
        workshop[Upgrade.PLATING.saveKey] = 20
        workshop[Upgrade.COUNTERFIRE.saveKey] = 10
        workshop[Upgrade.BARRIER.saveKey] = 5
        workshop[Upgrade.DRAIN.saveKey] = 2
        workshop[Upgrade.LAST_STAND.saveKey] = 5
        workshop[Upgrade.CORE_REPAIR.saveKey] = 10
        workshop[Upgrade.FORTIFICATION.saveKey] = 10
        // LEDGER
        workshop[Upgrade.BOUNTY_GAIN.saveKey] = 10
        workshop[Upgrade.TRIBUTE.saveKey] = 10
        workshop[Upgrade.INTEREST.saveKey] = 4
        workshop[Upgrade.WAVE_STIPEND.saveKey] = 10
        workshop[Upgrade.WAVE_BOUNTY.saveKey] = 10
        workshop[Upgrade.FREE_ASSAULT.saveKey] = 4
        workshop[Upgrade.RECOVERY_AMOUNT.saveKey] = 5
        workshop[Upgrade.PARCEL_CHANCE.saveKey] = 10
        workshop[Upgrade.ENEMY_FORCE_SKIP.saveKey] = 10
        research[ResearchProject.STARTING_CASH.saveKey] = 5
    }

    private fun at(level: Int) = TowerStats.resolve(workshop().apply { enhancement = level })

    @Test fun assaultMagnitudesScaleByEnhancement() {
        val a = at(0); val b = at(100)
        assertEquals(1.0, a.enhancement, 0.0)
        assertEquals(enh100, b.enhancement, 1e-9)
        assertEquals(a.damage * enh100, b.damage, a.damage * 1e-9)
        assertEquals(a.maxHealth * enh100, b.maxHealth, a.maxHealth * 1e-9)
        assertEquals(a.critChance, b.critChance, 0.0)   // Dec 20, 2026: Emberforge no longer scales chance stats
        assertEquals(a.critFactor, b.critFactor, 1e-9)   // 1.3.24: Emberforge no longer scales crit factors
        assertEquals(a.damagePerMeter * enh100, b.damagePerMeter, a.damagePerMeter * 1e-9)
        // derived from damage
        assertEquals(a.orbDamage * enh100, b.orbDamage, a.orbDamage * 1e-9)
    }

    @Test fun assaultGeometryAndCountsUnscaled() {
        val a = at(0); val b = at(100)
        assertEquals(a.range, b.range, 0.0)
        assertEquals(a.fireRate, b.fireRate, 0.0)
        assertEquals(a.orbs, b.orbs)
        assertEquals(a.multishotTargets, b.multishotTargets)
        assertEquals(a.projectileSpeed, b.projectileSpeed, 0.0)
    }

    @Test fun shieldMagnitudesAndChances() {
        val a = at(0); val b = at(100)
        assertEquals(a.defenseAbs * enh100, b.defenseAbs, a.defenseAbs * 1e-9)
        assertEquals(a.thorns, b.thorns, 0.0)   // Counterfire is a percentage: not Emberforge-scaled
        assertEquals(a.regenPerSec * enh100, b.regenPerSec, a.regenPerSec * 1e-9)
        // Dec 20, 2026: percentage and chance stats are not Emberforge-scaled.
        assertEquals(a.defense, b.defense, 0.0)
        assertEquals(a.lifesteal, b.lifesteal, 0.0)
        assertEquals(a.deathDefy, b.deathDefy, 0.0)
        // wall HP inherits health (already enhanced); fortification itself is unscaled
        assertEquals(a.wallMaxHp * enh100, b.wallMaxHp, a.wallMaxHp * 1e-9)
        assertEquals(a.wallRebuildSec, b.wallRebuildSec, 0.0)
    }

    @Test fun ledgerMagnitudesAndChances() {
        val a = at(0); val b = at(100)
        assertEquals(1 + (a.emberGain - 1) * enh100, b.emberGain, 1e-9)
        assertEquals(1 + (a.tribute - 1) * enh100, b.tribute, 1e-9)
        assertEquals(a.interest, b.interest, 0.0)   // Dec 20, 2026: Interest Per Wave is a percentage
        assertEquals(a.waveStipend * enh100, b.waveStipend, a.waveStipend * 1e-9)
        assertEquals(a.waveEmber * enh100, b.waveEmber, a.waveEmber * 1e-9)
        assertEquals(a.startingCash * enh100, b.startingCash, a.startingCash * 1e-9)
        // Dec 20, 2026: free-upgrade chances, Rekindle, Extra Heal Chance and Smokescreen are not Emberforge-scaled.
        assertEquals(a.freeChance.getValue(WorkshopTab.ASSAULT), b.freeChance.getValue(WorkshopTab.ASSAULT), 0.0)
        assertEquals(a.recoveryAmount, b.recoveryAmount, 0.0)
        assertEquals(a.parcelChance, b.parcelChance, 0.0)
        assertEquals(a.forceSkip, b.forceSkip, 0.0)
    }

    @Test fun capsAreRespectedAtHighEnhancement() {
        // Dec 20, 2026: Emberforge no longer scales percentage or chance stats, so maxed levels sit at their own
        // Workshop values here (no Research Bay levels), whatever the Emberforge level.
        val s = SaveData().apply {
            enhancement = 1000
            workshop[Upgrade.BARRIER.saveKey] = Upgrade.BARRIER.maxLevel
            workshop[Upgrade.DRAIN.saveKey] = Upgrade.DRAIN.maxLevel
            workshop[Upgrade.LAST_STAND.saveKey] = Upgrade.LAST_STAND.maxLevel
            workshop[Upgrade.INTEREST.saveKey] = Upgrade.INTEREST.maxLevel
            workshop[Upgrade.FREE_ASSAULT.saveKey] = Upgrade.FREE_ASSAULT.maxLevel
            workshop[Upgrade.FREE_SHIELD.saveKey] = Upgrade.FREE_SHIELD.maxLevel
            workshop[Upgrade.FREE_LEDGER.saveKey] = Upgrade.FREE_LEDGER.maxLevel
            workshop[Upgrade.RECOVERY_AMOUNT.saveKey] = Upgrade.RECOVERY_AMOUNT.maxLevel
            workshop[Upgrade.MAX_RECOVERY.saveKey] = Upgrade.MAX_RECOVERY.maxLevel
            workshop[Upgrade.MULTISHOT.saveKey] = Upgrade.MULTISHOT.maxLevel
            workshop[Upgrade.RAPID_FIRE.saveKey] = Upgrade.RAPID_FIRE.maxLevel
            workshop[Upgrade.BOUNCE_SHOT.saveKey] = Upgrade.BOUNCE_SHOT.maxLevel
        }
        val t = TowerStats.resolve(s)
        assertEquals(100.0, t.enhancement, 1e-6)
        assertEquals(Upgrade.BARRIER.value(Upgrade.BARRIER.maxLevel), t.defense, 1e-12)
        assertEquals(Upgrade.DRAIN.value(Upgrade.DRAIN.maxLevel), t.lifesteal, 1e-12)
        assertEquals(Upgrade.LAST_STAND.value(Upgrade.LAST_STAND.maxLevel), t.deathDefy, 1e-12)
        assertEquals(Upgrade.INTEREST.value(Upgrade.INTEREST.maxLevel), t.interest, 1e-12)
        assertEquals(Upgrade.FREE_ASSAULT.value(Upgrade.FREE_ASSAULT.maxLevel), t.freeChance.getValue(WorkshopTab.ASSAULT), 1e-12)
        assertEquals(Upgrade.FREE_SHIELD.value(Upgrade.FREE_SHIELD.maxLevel), t.freeChance.getValue(WorkshopTab.SHIELD), 1e-12)
        assertEquals(Upgrade.FREE_LEDGER.value(Upgrade.FREE_LEDGER.maxLevel), t.freeChance.getValue(WorkshopTab.LEDGER), 1e-12)
        // 1.3.63: Rekindle Cap (L90 here) adds +0.1% heal per level on top of the capped Rekindle.
        assertEquals(EnhancementCaps.RECOVERY_AMOUNT + Upgrade.REKINDLE_CAP_HEAL_PER_LEVEL * Upgrade.MAX_RECOVERY.maxLevel, t.recoveryAmount, 1e-12)
        assertEquals(EnhancementCaps.MAX_RECOVERY, t.maxRecovery, 0.0)
        // 1.3.64: Chain Barrage extra shots are guaranteed; with Chain Barrage L0 there are none.
        assertEquals(0.0, t.multishotChance, 0.0)
        assertEquals(Upgrade.RAPID_FIRE.value(Upgrade.RAPID_FIRE.maxLevel), t.rapidChance, 1e-12)
        assertEquals(Upgrade.BOUNCE_SHOT.value(Upgrade.BOUNCE_SHOT.maxLevel), t.bounceChance, 1e-12)
    }

    @Test fun midRunEnhancementBuyUpdatesLiveStats() {
        val s = workshop().apply { ember = 1e12; enhancement = 0 }
        val e = GameEngine(s, UltimateLoadout.NONE, emberMultiplier = 1.0, seed = 1)
        val before = e.stats
        assertEquals(1.0, before.enhancement, 0.0)
        val healthBefore = e.health
        // Same path as the Enhancement screen: pay Ember, increment the level, then resume.
        val cost = Enhancement.cost(0)
        assertTrue(s.ember >= cost)
        s.ember -= cost
        s.enhancement = 100
        e.refreshFromSave(emberMultiplier = EmberMultipliers.total(s, emptySet(), 0L))
        val after = e.stats
        assertEquals(enh100, after.enhancement, 1e-9)
        assertEquals(before.damage * enh100, after.damage, before.damage * 1e-9)
        assertEquals(before.defenseAbs * enh100, after.defenseAbs, before.defenseAbs * 1e-9)
        assertEquals(1 + (before.emberGain - 1) * enh100, after.emberGain, 1e-9)
        assertEquals(before.waveStipend * enh100, after.waveStipend, before.waveStipend * 1e-9)
        assertEquals(before.defense, after.defense, 0.0)   // Dec 20, 2026: Barrier is a percentage
        assertEquals(before.range, after.range, 0.0)
        assertEquals(e.enhancementLevel, 100)
        // Raising max health mid-run grants the difference, like a workshop buy.
        assertEquals(healthBefore + (after.maxHealth - before.maxHealth), e.health, 1e-6)
    }

    @Test fun workshopAndResearchScreensShowEnhancedValues() {
        val enh = enh100
        val plating = Upgrade.PLATING.formatEnhanced(20, enh)
        assertTrue(plating, plating.contains("×%.2f".format(enh)))
        assertTrue(plating, plating.contains(Upgrade.PLATING.format(20)))
        val stipend = Upgrade.WAVE_STIPEND.formatEnhanced(10, enh)
        assertTrue(stipend, stipend.startsWith(Upgrade.WAVE_STIPEND.format(10)))
        assertTrue(stipend.contains("= " + NumberFormat.compact(Upgrade.WAVE_STIPEND.value(10) * enh)))
        // Dec 20, 2026: percentage stats show their plain value, with no Emberforge decoration.
        val drain = Upgrade.DRAIN.formatEnhanced(Upgrade.DRAIN.maxLevel, 100.0)
        assertEquals(Upgrade.DRAIN.format(Upgrade.DRAIN.maxLevel), drain)
        assertFalse(drain, drain.contains("×"))
        // Geometry is unchanged — no "base × N = total" decoration.
        assertEquals(Upgrade.RANGE.format(10), Upgrade.RANGE.formatEnhanced(10, enh))
        assertEquals(Upgrade.ATTACK_SPEED.format(10), Upgrade.ATTACK_SPEED.formatEnhanced(10, enh))
        val cash = ResearchProject.STARTING_CASH.formatEnhanced(5, enh)
        assertTrue(cash, cash.contains("×%.2f".format(enh)))
        assertTrue(cash, cash.contains(NumberFormat.compact(30.0 * 5 * enh)))
    }

    @Test fun waveEmberIsNotEnhancedTwiceInTheIncomePipeline() {
        val s = SaveData().apply {
            enhancement = 10
            workshop[Upgrade.WAVE_BOUNTY.saveKey] = 10 // 10 Ember
        }
        val enh = Enhancement.multiplier(10)
        assertEquals(2.0, enh, 1e-9)
        assertEquals(20.0, TowerStats.resolve(s).waveEmber, 1e-9)
        val pipeline = EmberMultipliers.total(s, emptySet(), 0L)
        assertEquals(enh * StageDefinitions.rewardMultiplier(1), pipeline, 1e-9)
        val e = GameEngine(s, UltimateLoadout.NONE, emberMultiplier = pipeline, seed = 1, startWave = 1)
        // Advance far enough that wave 1 is allowed to complete (spawn window + clear grace).
        e.debugAddCash(0.0)
        repeat(33 * 60 + 33 * 60 + 5) { e.step() }   // two 33.00 s wave cycles (26 s spawn + 7 s breather)
        // Wave bounty 10, enhanced once through the pipeline (stage reward × Enhancement, not 10 × 2 × 2).
        // Kill Ember also goes through the same pipeline, so the total can exceed the wave bounty;
        // it must stay well below a second Enhancement factor on the whole payout.
        assertTrue("runEmber=${e.runEmber}", e.runEmber + 1e-9 >= 10.0 * pipeline)
        assertTrue("runEmber=${e.runEmber} should not include enhancement twice",
            e.runEmber < 10.0 * pipeline * enh * 0.99 + 40.0 * pipeline)
    }
}
