package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 1.3.63: no dead levels across every active Assault, Shield and Vault (Ledger) upgrade.
 *
 * For every upgrade and every reachable level step 0 -> 1 -> ... -> Research Bay max, the upgrade's
 * effective gameplay output (what the engine actually uses, after caps, ceilings and dependencies) must
 * strictly improve. Each upgrade is checked on a fresh save (only that upgrade leveled) and with every
 * other upgrade maxed, so dependency-gated stats and capped stats are both covered.
 *
 * Firestorm is the one designed exception: since 1.3.59 its burst trigger belongs to the separate
 * Firestorm Chance upgrade (locked by AssaultFiveDeadStatsFixTest / FirestormChanceTest). Firestorm is
 * therefore checked with Firestorm Chance at L1, and its duration and speed must rise at every level.
 */
class NoDeadUpgradeLevelsTest {

    private val active = Upgrade.entries.filter { !it.retired }

    private fun researchMax(u: Upgrade): Int {
        val s = SaveData().apply { WorkshopLabs.PROJECTS[u]?.let { research[it.saveKey] = WorkshopLabs.lineLevels(u) } }
        return WorkshopLabs.effectiveMax(u, s)
    }

    private fun save(u: Upgrade, l: Int, othersMaxed: Boolean) = SaveData().apply {
        for (x in active) WorkshopLabs.PROJECTS[x]?.let { research[it.saveKey] = WorkshopLabs.lineLevels(x) }
        if (othersMaxed) for (x in active) if (x != u) workshop[x.saveKey] = x.maxLevel
        if (u == Upgrade.FIRESTORM && !othersMaxed) workshop[Upgrade.RAPID_FIRE.saveKey] = 1
        workshop[u.saveKey] = l
    }

    /** Effective outputs of [u] as the engine uses them. Every entry must be non-decreasing and at least one must rise. */
    private fun outputs(u: Upgrade, t: TowerStats): List<Double> = when (u) {
        Upgrade.DAMAGE -> listOf(t.damage)
        Upgrade.ATTACK_SPEED -> listOf(t.fireRate)
        Upgrade.RANGE -> listOf(t.range, t.damage)            // past the L200 Workshop cap the radius keeps growing, and damage does too
        Upgrade.RAPID_FIRE -> listOf(t.rapidChance, t.rapidMult)
        Upgrade.FIRESTRIKE -> listOf(t.damagePerMeter)
        Upgrade.CHAIN_BARRAGE -> listOf(t.multishotChance, t.multishotTargets.toDouble())
        Upgrade.FIRESTORM -> listOf(t.rapidDuration.toDouble(), t.rapidMult)
        Upgrade.RICOCHET -> listOf(t.bounceChance, t.bounces.toDouble())
        Upgrade.ECHO_REACH -> listOf(t.bounceChance, t.bounceRange.toDouble())
        Upgrade.CRIT_SURGE -> listOf(t.superCritChance, t.superCritFactor)
        Upgrade.SHRED_ARMOR -> listOf(t.rendPerHit, t.rendMax)
        Upgrade.SPLASH -> listOf(t.splashChance, t.splashPortion, t.splashRadius.toDouble())
        Upgrade.TRUE_DAMAGE -> listOf(t.trueDamage)
        Upgrade.BURN -> listOf(t.burnDps, t.burnDuration.toDouble())
        Upgrade.HULL_INTEGRITY -> listOf(t.maxHealth)
        Upgrade.CORE_REPAIR -> listOf(t.effectiveRegen())
        Upgrade.BARRIER -> listOf(t.defense)
        Upgrade.PLATING -> listOf(t.defenseAbs)
        Upgrade.COUNTERFIRE -> listOf(t.thorns)
        Upgrade.DRAIN -> listOf(t.lifesteal)
        Upgrade.REPULSE -> listOf(t.knockbackChance, t.knockbackForce)
        Upgrade.IMPACT -> listOf(t.knockbackChance, t.knockbackForce)
        Upgrade.SATELLITES -> listOf(t.orbs.toDouble(), t.orbDamage)
        Upgrade.SATELLITE_SPIN -> listOf(t.orbs.toDouble(), t.orbSpeed.toDouble())
        Upgrade.PULSE -> listOf(if (t.shockPeriod > 0) 1000.0 - t.shockPeriod else 0.0)
        Upgrade.PULSE_DAMAGE -> listOf(if (t.shockPeriod > 0) 1.0 else 0.0, t.shockDamage)
        Upgrade.PULSE_REACH -> listOf(if (t.shockPeriod > 0) 1.0 else 0.0, t.shockRadius.toDouble())
        Upgrade.LAST_STAND -> listOf(t.deathDefy)
        Upgrade.FORTIFICATION -> listOf(t.wallMaxHp)
        Upgrade.RECONSTRUCTION -> listOf(t.wallMaxHp, -t.wallRebuildSec, t.wallRegenPerSec)
        Upgrade.CHARGES -> listOf(if (t.mineInterval > 0) 1000.0 - t.mineInterval else 0.0, t.mineDamage)
        Upgrade.CHARGE_DROP -> listOf(t.chargeDropChance, if (t.mineInterval > 0) 1.0 else 0.0)
        Upgrade.CHARGE_YIELD -> listOf(if (t.mineInterval > 0) 1.0 else 0.0, t.mineDamage)
        Upgrade.CHARGE_BLAST -> listOf(if (t.mineInterval > 0) 1.0 else 0.0, t.mineRadius.toDouble())
        Upgrade.BOUNTY_GAIN -> listOf(t.emberGain)
        Upgrade.TRIBUTE -> listOf(t.tribute)
        Upgrade.INTEREST -> listOf(t.interest)
        Upgrade.INTEREST_CAP -> listOf(t.interest, t.interestCapWaveCash)
        Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER -> {
            val tab = when (u) {
                Upgrade.FREE_ASSAULT -> WorkshopTab.ASSAULT; Upgrade.FREE_SHIELD -> WorkshopTab.SHIELD; else -> WorkshopTab.LEDGER
            }
            listOf(t.freeChance.getValue(tab), t.freeOverflowCashBonus.getValue(tab))
        }
        Upgrade.D_WAVE -> listOf(t.degradeChance, t.degradeMaxWaves.toDouble())
        Upgrade.RECOVERY_AMOUNT -> listOf(minOf(t.recoveryAmount, t.maxRecovery), (t.recoveryAmount - t.maxRecovery).coerceAtLeast(0.0))
        Upgrade.MAX_RECOVERY -> listOf(minOf(t.recoveryAmount, t.maxRecovery), t.rekindleCapOverflow)
        Upgrade.WAVE_STIPEND -> listOf(t.waveStipend)
        Upgrade.WAVE_BOUNTY -> listOf(t.waveEmber)
        Upgrade.PARCEL_CHANCE -> listOf(t.parcelChance, minOf(maxOf(t.recoveryAmount, t.parcelHealFloor), t.maxRecovery))
        Upgrade.BOSS_PARCEL -> listOf(t.bossParcelChance, t.bossParcelMult,
            minOf(maxOf(t.recoveryAmount, t.parcelHealFloor), t.maxRecovery) * t.bossParcelMult)
        Upgrade.ENEMY_FORCE_SKIP -> listOf(t.forceSkip)
        Upgrade.ENEMY_BULK_SKIP -> listOf(t.bulkSkip)
        else -> error("No output mapping for ${u.name}")
    }

    private fun checkMonotonic(u: Upgrade, othersMaxed: Boolean) {
        val top = researchMax(u).coerceAtMost(40_000)
        var prev = outputs(u, TowerStats.resolve(save(u, 0, othersMaxed)))
        for (l in 1..top) {
            val cur = outputs(u, TowerStats.resolve(save(u, l, othersMaxed)))
            var rose = false
            for (i in cur.indices) {
                assertTrue("${u.tab} ${u.label} othersMaxed=$othersMaxed output $i fell L${l - 1}=${prev[i]} -> L$l=${cur[i]}", cur[i] >= prev[i] - 1e-12)
                if (cur[i] > prev[i] + 1e-15) rose = true
            }
            // Dec 23, 2026 redesign: Firestorm Chance tops out at 28% total, so once the 28% cap is reached (for example with max Firestorm Chance Research) later levels hold at 28%.
            val cappedChance = u == Upgrade.RAPID_FIRE && cur[0] >= Upgrade.FIRESTORM_CHANCE_COMBINED_MAX - 1e-12 && prev[0] >= Upgrade.FIRESTORM_CHANCE_COMBINED_MAX - 1e-12
            assertTrue("${u.tab} ${u.label} othersMaxed=$othersMaxed dead level L${l - 1} -> L$l: $prev -> $cur", rose || cappedChance)
            prev = cur
        }
    }

    @Test fun everyUpgradeIsMapped() {
        for (u in active) outputs(u, TowerStats.resolve(SaveData()))
        assertEquals(3, WorkshopTab.entries.size)
    }

    @Test fun everyLevelStrictlyImprovesOnAFreshSave() {
        for (u in active) checkMonotonic(u, othersMaxed = false)
    }

    @Test fun everyLevelStrictlyImprovesWithOtherUpgradesMaxed() {
        for (u in active) checkMonotonic(u, othersMaxed = true)
    }

    @Test fun coreRepairKeepsImprovingPastItsCeiling() {
        // Core Repair far ahead of Hull Integrity (L0): the 2.8% ceiling is passed early, yet every level still helps.
        var prev = 0.0
        val top = researchMax(Upgrade.CORE_REPAIR)
        for (l in 1..top) {
            val t = TowerStats.resolve(SaveData().apply {
                research[WorkshopLabs.project(Upgrade.CORE_REPAIR).saveKey] = WorkshopLabs.lineLevels(Upgrade.CORE_REPAIR)
                workshop[Upgrade.CORE_REPAIR.saveKey] = l
            })
            assertTrue("Core Repair L$l effective ${t.effectiveRegen()} vs $prev", t.effectiveRegen() > prev)
            prev = t.effectiveRegen()
        }
    }

    // ------------------------------------------------------------------ real engine checks on a fresh save

    private fun engine(u: Upgrade? = null, l: Int = 0, god: Boolean = true) =
        GameEngine(SaveData().apply { if (u != null) workshop[u.saveKey] = l }, UltimateLoadout.NONE, 1.0, seed = 7, godMode = god)

    @Test fun dependentShieldStatsWorkInEngineOnFreshSave() {
        for (u in listOf(Upgrade.RECONSTRUCTION, Upgrade.SATELLITE_SPIN)) {
            val t = TowerStats.resolve(SaveData().apply { workshop[u.saveKey] = 1 })
            assertTrue("${u.label} L1 creates its own fortification/satellite", if (u == Upgrade.RECONSTRUCTION) t.wallMaxHp > 0 else t.orbs > 0)
        }
        assertTrue(TowerStats.resolve(SaveData().apply { workshop[Upgrade.PULSE_REACH.saveKey] = 1 }).shockPeriod > 0)
        for (u in listOf(Upgrade.CHARGE_DROP, Upgrade.CHARGE_YIELD, Upgrade.CHARGE_BLAST))
            assertTrue("${u.label} L1 activates charges", TowerStats.resolve(SaveData().apply { workshop[u.saveKey] = 1 }).mineInterval > 0)
        assertEquals("Impact removed: old Impact levels do nothing", 0.0, TowerStats.resolve(SaveData().apply { workshop[Upgrade.IMPACT.saveKey] = 50 }).knockbackChance, 0.0)
        assertTrue(Upgrade.IMPACT.retired)
        assertTrue(TowerStats.resolve(SaveData().apply { workshop[Upgrade.CRIT_SURGE.saveKey] = 1 }).superCritChance > 0)
        // Phoenixwall: the wall exists and regenerates.
        val e = engine(Upgrade.RECONSTRUCTION, 1)
        assertTrue(e.wallUp)
    }

    @Test fun ashdropsHealOnFreshSaveWithoutRekindle() {
        var healedWaves = 0
        val e = GameEngine(SaveData().apply { workshop[Upgrade.PARCEL_CHANCE.saveKey] = 120 }, UltimateLoadout.NONE, 1.0, seed = 3, godMode = false)
        repeat(40) {
            e.hurtTower(e.maxHealth * 0.8, piercing = true)
            val before = e.health
            e.debugFinishWave()
            if (e.health > before + 1e-9) healedWaves++
        }
        assertTrue("ashdrops healed on " + healedWaves + " of 40 waves with Rekindle L0", healedWaves > 0)
    }

    @Test fun rekindleOverflowAndYieldCeilingPayCashOnFreshSave() {
        fun waveCash(setup: SaveData.() -> Unit): Double {
            val e = GameEngine(SaveData().apply(setup), UltimateLoadout.NONE, 1.0, seed = 5, godMode = true)
            val c = e.cash
            e.debugFinishWave()
            return e.cash - c
        }
        val base = waveCash { }
        val ceiling = waveCash { workshop[Upgrade.INTEREST_CAP.saveKey] = 10 }
        assertTrue("Yield Ceiling pays interest: $base vs $ceiling", ceiling > base)
        val capped = waveCash { workshop[Upgrade.RECOVERY_AMOUNT.saveKey] = 30 }
        assertTrue("Rekindle held by the cap pays overflow cash: $base vs $capped", capped > base)
    }
}
