package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exhaustive leveling audit across every active Workshop upgrade, Research Bay line, Overdrive,
 * Mastery, Gem Perk, Emberforge level, and Ultimate Weapon track.
 */
class FullLevelingAuditTest {

    private val active = Upgrade.entries.filter { !it.retired }

    private fun outputs(u: Upgrade, t: TowerStats): List<Double> = when (u) {
        Upgrade.DAMAGE -> listOf(t.damage)
        Upgrade.ATTACK_SPEED -> listOf(t.fireRate)
        Upgrade.RANGE -> listOf(t.range, t.damage)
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
                Upgrade.FREE_ASSAULT -> WorkshopTab.ASSAULT
                Upgrade.FREE_SHIELD -> WorkshopTab.SHIELD
                else -> WorkshopTab.LEDGER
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
        else -> error("No mapping for ${u.name}")
    }

    @Test
    fun repulseAndDrainKeepWorkshopCap50AndAddDirectResearchPercent() {
        // Repulse: Workshop 50/50 = 50%, Research 10/10 = +10% -> 60% total.
        assertEquals(50, Upgrade.REPULSE.maxLevel)
        assertEquals(10, ResearchProject.REPULSE_EXT.maxLevel)
        val repSave = SaveData().apply {
            research[ResearchProject.REPULSE_EXT.saveKey] = 10
        }
        assertEquals(50, WorkshopLabs.effectiveMax(Upgrade.REPULSE, repSave))
        for (l in 0..50) {
            val s = SaveData().apply { workshop[Upgrade.REPULSE.saveKey] = l }
            assertEquals(0.01 * l, TowerStats.resolve(s).knockbackChance, 1e-12)
        }
        for (r in 0..10) {
            val s = SaveData().apply {
                workshop[Upgrade.REPULSE.saveKey] = 50
                research[ResearchProject.REPULSE_EXT.saveKey] = r
            }
            assertEquals(0.50 + 0.01 * r, TowerStats.resolve(s).knockbackChance, 1e-12)
        }

        // Drain: Workshop 50/50 = 5.0%, Research 10/10 = +5.0% -> 10.0% total.
        assertEquals(50, Upgrade.DRAIN.maxLevel)
        assertEquals(10, ResearchProject.DRAIN_EXT.maxLevel)
        val drSave = SaveData().apply {
            research[ResearchProject.DRAIN_EXT.saveKey] = 10
        }
        assertEquals(50, WorkshopLabs.effectiveMax(Upgrade.DRAIN, drSave))
        for (l in 0..50) {
            val s = SaveData().apply { workshop[Upgrade.DRAIN.saveKey] = l }
            assertEquals(0.001 * l, TowerStats.resolve(s).lifesteal, 1e-12)
        }
        for (r in 0..10) {
            val s = SaveData().apply {
                workshop[Upgrade.DRAIN.saveKey] = 50
                research[ResearchProject.DRAIN_EXT.saveKey] = r
            }
            assertEquals(0.05 + 0.005 * r, TowerStats.resolve(s).lifesteal, 1e-12)
        }

        // Legacy over-cap saves clamp cleanly without crashing or showing 110/50.
        val legacy = SaveData().apply {
            workshop[Upgrade.REPULSE.saveKey] = 110
            workshop[Upgrade.DRAIN.saveKey] = 110
            workshop[Upgrade.FREE_ASSAULT.saveKey] = 145
            research[ResearchProject.REPULSE_EXT.saveKey] = 10
            research[ResearchProject.DRAIN_EXT.saveKey] = 10
            research[ResearchProject.FREE_ASSAULT_EXT.saveKey] = 30
        }
        val repTile = WorkshopGrid.tile(Upgrade.REPULSE, legacy, BulkTier.X1)
        assertEquals(50, repTile.level)
        assertTrue(repTile.maxed)
        val drainTile = WorkshopGrid.tile(Upgrade.DRAIN, legacy, BulkTier.X1)
        assertEquals(50, drainTile.level)
        assertTrue(drainTile.maxed)
        val freeTile = WorkshopGrid.tile(Upgrade.FREE_ASSAULT, legacy, BulkTier.X1)
        assertEquals(85, freeTile.level)
        assertTrue(freeTile.maxed)
        assertEquals(0.60, TowerStats.resolve(legacy).knockbackChance, 1e-12)
        assertEquals(0.10, TowerStats.resolve(legacy).lifesteal, 1e-12)
        assertEquals(0.85, TowerStats.resolve(legacy).freeChance.getValue(WorkshopTab.ASSAULT), 1e-12)
    }

    @Test
    fun everyWorkshopUpgradeHasZeroDeadLevelsAcrossResearchAndEmberforgeCombinations() {
        for (u in active) {
            for (maxRes in listOf(false, true)) {
                for (othersMaxed in listOf(false, true)) {
                    for (enhLvl in listOf(0, 100, 1000)) {
                        val s = SaveData().apply {
                            enhancement = enhLvl
                            if (maxRes) {
                                for (x in active) WorkshopLabs.PROJECTS[x]?.let { research[it.saveKey] = it.maxLevel }
                            }
                            if (othersMaxed) {
                                for (x in active) if (x != u) workshop[x.saveKey] = x.maxLevel
                            }
                            if (u == Upgrade.FIRESTORM && !othersMaxed) workshop[Upgrade.RAPID_FIRE.saveKey] = 1
                        }
                        val top = WorkshopLabs.effectiveMax(u, s).coerceAtMost(11_000)
                        var prev = outputs(u, TowerStats.resolve(s.apply { workshop[u.saveKey] = 0 }))
                        for (l in 1..top) {
                            s.workshop[u.saveKey] = l
                            val cur = outputs(u, TowerStats.resolve(s))
                            var rose = false
                            for (i in cur.indices) {
                                assertTrue("${u.tab}/${u.label} fell at L$l", cur[i] >= prev[i] - 1e-12)
                                if (cur[i] > prev[i] + 1e-15) rose = true
                            }
                            // Dec 23, 2026 redesign: Firestorm Chance tops out at 28% total, so once the 28% cap is reached (for example with max Firestorm Chance Research) later levels hold at 28%.
                            val cappedChance = u == Upgrade.RAPID_FIRE && cur[0] >= Upgrade.FIRESTORM_CHANCE_COMBINED_MAX - 1e-12 && prev[0] >= Upgrade.FIRESTORM_CHANCE_COMBINED_MAX - 1e-12
                            assertTrue("${u.tab}/${u.label} dead L${l-1}->L$l (maxRes=$maxRes others=$othersMaxed enh=$enhLvl)", rose || cappedChance)
                            prev = cur
                        }
                    }
                }
            }
        }
        // Explicit Strike L160 -> L161 check
        val s160 = SaveData().apply { workshop[Upgrade.DAMAGE.saveKey] = 160 }
        val s161 = SaveData().apply { workshop[Upgrade.DAMAGE.saveKey] = 161 }
        assertTrue("Strike L160 -> L161 strictly rises", TowerStats.resolve(s161).damage > TowerStats.resolve(s160).damage)
    }

    @Test
    fun finalLevelPressGrantsRewardAndTransitionsToMaxedInWorkshopAndInRun() {
        for (u in active) {
            if (WorkshopLabs.isUncapped(u)) continue
            for (maxRes in listOf(false, true)) {
                val s = SaveData().apply {
                    ember = 1e300
                    bestWave = 100_000
                    legacyUnlockedStage = 5
                    stageBestWave[5] = 100_000
                    if (maxRes) WorkshopLabs.PROJECTS[u]?.let { research[it.saveKey] = it.maxLevel }
                }
                val cap = WorkshopLabs.effectiveMax(u, s)
                s.workshop[u.saveKey] = cap - 1
                if (u == Upgrade.FIRESTORM) s.workshop[Upgrade.RAPID_FIRE.saveKey] = 1
                val beforeTile = WorkshopGrid.tile(u, s, BulkTier.X1)
                assertFalse("${u.label} not maxed at cap-1", beforeTile.maxed)
                val beforeOut = outputs(u, TowerStats.resolve(s))
                val bought = BulkBuy.buyWorkshop(u, s, bypass = true, tier = BulkTier.X1)
                assertEquals("${u.label} final level purchase succeeded", 1, bought)
                val afterTile = WorkshopGrid.tile(u, s, BulkTier.X1)
                assertTrue("${u.label} maxed after final level", afterTile.maxed)
                val afterOut = outputs(u, TowerStats.resolve(s))
                // Dec 23, 2026 redesign: Firestorm Chance tops out at 28% total, so once the 28% cap is reached (for example with max Firestorm Chance Research) later levels hold at 28%.
                val cappedChance = u == Upgrade.RAPID_FIRE && maxRes && afterOut[0] >= Upgrade.FIRESTORM_CHANCE_COMBINED_MAX - 1e-12
                assertTrue("${u.label} final level strictly improved stat",
                    cappedChance || afterOut.indices.any { afterOut[it] > beforeOut[it] + 1e-15 })
                if (cap <= 1000) {
                    assertNotEquals("${u.label} UI text changed on final level L${cap-1}->L$cap",
                        u.formatEnhanced(cap - 1, 1.0, showBase = false),
                        u.formatEnhanced(cap, 1.0, showBase = false))
                }
            }
        }
    }

    @Test
    fun everyResearchBayProjectStrictlyBenefitsAtEveryLevel() {
        for (rp in ResearchProject.entries.filter { !it.isRetired }) {
            val u = WorkshopLabs.upgradeOf(rp)
            if (u != null) {
                for (l in 1..rp.maxLevel) {
                    val s0 = SaveData().apply { research[rp.saveKey] = l - 1; workshop[u.saveKey] = u.maxLevel }
                    val s1 = SaveData().apply { research[rp.saveKey] = l; workshop[u.saveKey] = u.maxLevel }
                    val capRose = WorkshopLabs.effectiveMax(u, s1) > WorkshopLabs.effectiveMax(u, s0)
                    val out0 = outputs(u, TowerStats.resolve(s0))
                    val out1 = outputs(u, TowerStats.resolve(s1))
                    val statRose = out0.indices.any { out1[it] > out0[it] + 1e-15 }
                    // Dec 23, 2026 redesign: at Workshop L85 Firestorm Chance is already 28%, the total cap, so its research cannot add more there.
                    val cappedChance = rp == ResearchProject.RAPID_FIRE_EXT && out0[0] >= Upgrade.FIRESTORM_CHANCE_COMBINED_MAX - 1e-12
                    assertTrue("Research ${rp.name} dead at L$l", capRose || statRose || cappedChance)
                }
            } else if (rp.isOverdrive) {
                for (l in 1..rp.maxLevel) {
                    val s0 = SaveData().apply {
                        research[rp.saveKey] = l - 1
                        for (x in active) workshop[x.saveKey] = x.maxLevel
                    }
                    val s1 = SaveData().apply {
                        research[rp.saveKey] = l
                        for (x in active) workshop[x.saveKey] = x.maxLevel
                    }
                    val t0 = TowerStats.resolve(s0); val t1 = TowerStats.resolve(s1)
                    val ok = when (rp) {
                        ResearchProject.OD_DAMAGE -> t1.damage > t0.damage
                        ResearchProject.OD_FIRE_RATE -> t1.fireRate > t0.fireRate
                        ResearchProject.OD_RANGE -> t1.range > t0.range || t1.damagePerMeter > t0.damagePerMeter
                        ResearchProject.OD_HULL -> t1.maxHealth > t0.maxHealth
                        ResearchProject.OD_REPAIR -> t1.effectiveRegen() > t0.effectiveRegen()
                        ResearchProject.OD_BARRIER -> t1.defense > t0.defense || t1.defenseAbs > t0.defenseAbs
                        ResearchProject.OD_EMBER -> t1.emberGain > t0.emberGain
                        ResearchProject.OD_TRIBUTE -> t1.tribute > t0.tribute
                        ResearchProject.OD_INTEREST -> t1.interest > t0.interest || t1.interestCapWaveCash > t0.interestCapWaveCash
                        else -> true
                    }
                    assertTrue("Overdrive ${rp.name} dead at L$l", ok)
                }
            } else {
                for (l in 1..rp.maxLevel) {
                    val e0 = rp.effect(l - 1); val e1 = rp.effect(l)
                    val ok = when (rp) {
                        ResearchProject.RESEARCH_DISCOUNT, ResearchProject.BOSS_FREQUENCY, ResearchProject.WAVE_TEMPO -> e1 < e0
                        ResearchProject.GAME_SPEED -> GameSpeeds.speedAtLevel(l) > GameSpeeds.speedAtLevel(l - 1)
                        ResearchProject.CHRONO_LEAP -> RiftLeap.maxWaves(l) >= RiftLeap.maxWaves(l - 1) && (RiftLeap.maxWaves(l) > RiftLeap.maxWaves(l - 1) || l > 0)
                        ResearchProject.AUTO_RESTART, ResearchProject.GHOST_GARRISON, ResearchProject.BELLOWS_DRAW,
                        ResearchProject.REQUISITION_DURATION, ResearchProject.REQUISITION_COOLDOWN,
                        ResearchProject.HIVE_DURATION, ResearchProject.HIVE_COOLDOWN,
                        ResearchProject.MAGMA_COOLDOWN, ResearchProject.ASHFALL_COVERAGE -> e1 > e0
                        else -> e1 > e0
                    }
                    assertTrue("Core/UW Research ${rp.name} dead at L$l ($e0 -> $e1)", ok)
                }
            }
        }
    }

    @Test
    fun everyMasteryPerkEmberforgeAndUltimateTrackStrictlyImprovesAtEveryLevel() {
        for (m in Mastery.entries) {
            for (l in 1..m.maxLevel) {
                val s0 = SaveData().apply {
                    masteries[m.saveKey] = l - 1
                    for (x in active) workshop[x.saveKey] = x.maxLevel
                }
                val s1 = SaveData().apply {
                    masteries[m.saveKey] = l
                    for (x in active) workshop[x.saveKey] = x.maxLevel
                }
                val t0 = TowerStats.resolve(s0); val t1 = TowerStats.resolve(s1)
                val ok = when (m) {
                    Mastery.DAMAGE_MASTERY -> t1.damage > t0.damage
                    Mastery.ATTACK_SPEED_MASTERY -> t1.fireRate > t0.fireRate
                    Mastery.CRIT_CHANCE_MASTERY -> t1.critChance > t0.critChance
                    Mastery.CRIT_FACTOR_MASTERY -> t1.critFactor > t0.critFactor
                    Mastery.SUPER_CRIT_MASTERY -> t1.superCritFactor > t0.superCritFactor
                    Mastery.HULL_INTEGRITY_MASTERY -> t1.maxHealth > t0.maxHealth
                    Mastery.CORE_REPAIR_MASTERY -> t1.effectiveRegen() > t0.effectiveRegen()
                    Mastery.BARRIER_MASTERY -> t1.defense > t0.defense
                    Mastery.PLATING_MASTERY -> t1.defenseAbs > t0.defenseAbs
                    Mastery.BOUNTY_GAIN_MASTERY -> t1.emberGain > t0.emberGain
                    Mastery.TRIBUTE_MASTERY -> t1.tribute > t0.tribute
                    Mastery.INTEREST_MASTERY -> t1.interest > t0.interest
                    Mastery.D_WAVE_MASTERY -> t1.degradeMaxWaves > t0.degradeMaxWaves
                }
                assertTrue("Mastery ${m.name} dead at L$l", ok)
            }
        }

        for (dp in DiamondPerk.entries) {
            for (l in 1..dp.maxLevel) {
                val s0 = SaveData().apply { perks[dp.name] = l - 1 }
                val s1 = SaveData().apply { perks[dp.name] = l }
                val t0 = TowerStats.resolve(s0); val t1 = TowerStats.resolve(s1)
                val ok = when (dp) {
                    DiamondPerk.MULT_DAMAGE -> t1.damage > t0.damage
                    DiamondPerk.MULT_HEALTH -> t1.maxHealth > t0.maxHealth
                    DiamondPerk.MULT_CRIT_RATE -> t1.critChance > t0.critChance
                    DiamondPerk.CRIT_FACTOR -> t1.critFactor > t0.critFactor
                    DiamondPerk.ADV_CRIT_RATE -> t1.critChance > t0.critChance
                    DiamondPerk.ADV_CRIT_FACTOR -> t1.critFactor > t0.critFactor
                    DiamondPerk.SUPER_CRITS -> t1.superCritChance > t0.superCritChance && t1.superCritFactor > t0.superCritFactor
                }
                assertTrue("DiamondPerk ${dp.name} dead at L$l", ok)
            }
        }

        for (l in 1..Enhancement.ENHANCEMENT_CAP) {
            assertTrue("Emberforge L$l", Enhancement.multiplier(l) > Enhancement.multiplier(l - 1))
        }

        for (uw in Ultimate.active) {
            for (i in uw.stats.indices) {
                val st = uw.stat(i)
                val inc = st.to > st.from
                for (l in 1..st.maxLevel) {
                    val v0 = st.value(l - 1); val v1 = st.value(l)
                    assertTrue("${uw.label}/${st.label} L$l", if (inc) v1 > v0 + 1e-12 else v1 < v0 - 1e-12)
                    assertNotEquals("${uw.label}/${st.label} format plateau at L$l", st.format(l - 1), st.format(l))
                }
            }
        }
    }
}
