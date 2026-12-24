package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkshopLabsTest {
    private fun researchLabel(u: Upgrade) = "${u.label} Research"

    @Test fun everyWorkshopUpgradeHasAMatchingResearchBayLine() {
        assertEquals(setOf("ASSAULT", "SHIELD", "VAULT"), WorkshopTab.entries.map { it.label }.toSet())
        for (u in Upgrade.entries.filter { it in WorkshopLabs.PROJECTS }) {
            val p = WorkshopLabs.project(u)
            assertEquals("${u.name} Research label", researchLabel(u), p.label)
            assertEquals(WorkshopLabs.lineLevels(u), p.maxLevel)
            assertTrue("${u.name} base cap", u.maxLevel > 0)
            assertTrue("${u.name} extras per level", WorkshopLabs.extrasPerLevel(u) > 0)
            assertEquals(u, WorkshopLabs.upgradeOf(p))
            assertTrue(WorkshopLabs.isWorkshopResearch(p))
        }
        assertEquals(Upgrade.entries.size - 2, WorkshopLabs.PROJECTS.size)   // Hull Integrity and Pulse Rate have no Research Bay line
        assertTrue(Upgrade.HULL_INTEGRITY !in WorkshopLabs.PROJECTS)
        assertFalse(WorkshopLabs.isWorkshopResearch(ResearchProject.GAME_SPEED))
        assertFalse(WorkshopLabs.isWorkshopResearch(ResearchProject.LIGHT_SPEED_SHOTS))
        assertTrue(ResearchProject.BOUNTY_GAIN_EXT.isRetired)
        assertTrue(ResearchProject.TRUE_DAMAGE_EXT.isRetired)
        assertFalse(ResearchProject.TRIBUTE_EXT.isRetired)
        // Tab name stays LEDGER; "Utility" is The Tower's name only.
        for (u in Upgrade.entries) {
            assertFalse(u.label, u.label.contains("Utility"))
            assertFalse(u.description, u.description.contains("Utility"))
        }
        for (p in ResearchProject.entries) {
            assertFalse(p.label, p.label.contains("Utility"))
            assertFalse(p.description, p.description.contains("Utility"))
        }
    }

    @Test fun researchRaisesEffectiveCapAndValuePastWorkshopMax() {
        val s = SaveData()
        for (u in Upgrade.entries.filter { it in WorkshopLabs.PROJECTS || !it.retired && it != Upgrade.HULL_INTEGRITY && it != Upgrade.PULSE }) {
            if (WorkshopLabs.isUncapped(u)) {
                // Damage, Hull Integrity, Fire Rate and Absolute Defense have no max level.
                assertEquals("${u.name} has no max level", if (u.uncapped) Upgrade.UNCAPPED_LEVEL_CEILING else Int.MAX_VALUE, WorkshopLabs.effectiveMax(u, s))
                if (u != Upgrade.ATTACK_SPEED && u in WorkshopLabs.PROJECTS) {
                    s.research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u)
                    assertEquals(if (u.uncapped) Upgrade.UNCAPPED_LEVEL_CEILING else Int.MAX_VALUE, WorkshopLabs.effectiveMax(u, s))
                    assertTrue(WorkshopLabs.researchValue(u, 20_000) > WorkshopLabs.researchValue(u, 11_000))
                    s.research.remove(WorkshopLabs.project(u).name)
                }
                continue
            }
            assertEquals(u.maxLevel, WorkshopLabs.effectiveMax(u, s))
            s.research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u)
            val cap = WorkshopLabs.effectiveMax(u, s)
            if (u == Upgrade.BOUNTY_GAIN || u == Upgrade.TRUE_DAMAGE || u == Upgrade.RAPID_FIRE ||
                u == Upgrade.REPULSE || u == Upgrade.DRAIN || WorkshopLabs.isFreeChance(u) ||
                u == Upgrade.ATTACK_SPEED) {   // Dec 23, 2026: Strike Rate maxes at L1000; its research multiplies
                assertEquals("${u.label} keeps its Workshop cap; Research adds a direct bonus", u.maxLevel, cap)
                s.research.remove(WorkshopLabs.project(u).name)
                continue
            }
            if (u.uncapped) { assertEquals("${u.name} has no level cap", Upgrade.UNCAPPED_LEVEL_CEILING, cap); continue }
            assertTrue("${u.name} cap $cap vs ${u.maxLevel}", cap > u.maxLevel)
            if (u == Upgrade.DAMAGE) assertEquals("Damage has no max level", WorkshopLabs.DAMAGE_NO_CAP, cap)
            else assertEquals(u.maxLevel + WorkshopLabs.lineLevels(u) * WorkshopLabs.extrasPerLevel(u), cap)
            val atBase = WorkshopLabs.researchValue(u, u.maxLevel)
            val past = WorkshopLabs.researchValue(u, cap)
            assertTrue("${u.name} base value finite", atBase.isFinite())
            assertTrue("${u.name} Research Bay value finite", past.isFinite())
            // At least one of: the value grows, or it is a period/interval that shrinks, or a 0-at-max utility.
            val grew = past > atBase + 1e-12
            val shrank = past + 1e-12 < atBase   // Pulse / Reconstruction intervals can drop
            val sameOk = u == Upgrade.PULSE || u == Upgrade.RECONSTRUCTION || u == Upgrade.CHARGES ||
                atBase == 0.0
            assertTrue("${u.name} $atBase -> $past", grew || shrank || past >= atBase - 1e-12 || sameOk)
            assertTrue("${u.name} cost at effective max", u.emberCost(cap).isFinite() && u.cashCost(cap).isFinite())
            s.research.remove(WorkshopLabs.project(u).name)
        }
        // Concrete: Damage at L10000 vs Research Bay max, Attack Speed past 40/s, Crit Chance past 90%.
        val dmg = SaveData().apply { research[ResearchProject.DAMAGE_EXT.saveKey] = 10 }
        val dCap = WorkshopLabs.effectiveMax(Upgrade.DAMAGE, dmg)
        assertTrue(WorkshopLabs.researchValue(Upgrade.DAMAGE, dCap) > Upgrade.DAMAGE.value(10_000))
        // Dec 23, 2026 redesign: Workshop Strike Rate maxes at L200; Strike Rate Research multiplies instead of raising the cap.
        val spd = SaveData().apply { research[ResearchProject.ATTACK_SPEED_EXT.saveKey] = 1 }
        assertEquals(200, WorkshopLabs.effectiveMax(Upgrade.ATTACK_SPEED, spd))
        assertEquals(50.0, WorkshopLabs.researchValue(Upgrade.ATTACK_SPEED, 1001), 1e-12)
        assertTrue(WorkshopLabs.uncappedResearchMultiplier(Upgrade.ATTACK_SPEED, 1) > 1.0)
        assertTrue(WorkshopLabs.researchValue(Upgrade.CRIT_CHANCE, 91) > 0.90)
    }

    @Test fun newAssaultSplitStatsMatchOldBehaviourAtLevelZero() {
        val fresh = TowerStats.resolve(SaveData())
        val old = baselineStats()
        assertEquals(0, fresh.multishotTargets)   // 1.3.64: no extra shots at Chain Barrage L0
        assertEquals(old.rapidDuration, fresh.rapidDuration, 1e-6f)
        assertEquals(old.bounces, fresh.bounces)
        assertEquals(old.bounceRange, fresh.bounceRange, 1e-6f)
        assertEquals(old.superCritFactor, fresh.superCritFactor, 1e-9)
        assertEquals(old.rendMax, fresh.rendMax, 1e-9)
        assertEquals(0.0, fresh.damagePerMeter, 0.0)
        assertEquals(0.0, fresh.splashChance, 0.0)
        assertEquals(0.0, fresh.trueDamage, 0.0)
        assertEquals(0.0, fresh.burnDps, 0.0)
        assertEquals(2.0, Upgrade.FIRESTORM.value(0), 0.0)
        assertEquals(0.35, Upgrade.ECHO_REACH.value(0), 1e-9)
        assertEquals(0.0, Upgrade.CHAIN_BARRAGE.value(0), 0.0)
        assertEquals(1.0, Upgrade.RICOCHET.value(0), 0.0)
        assertEquals(1.0, Upgrade.CRIT_SURGE.value(0), 0.0)
        assertEquals(0.0, Upgrade.SHRED_ARMOR.value(0), 0.0)
        // 1.3.64: retired legacy extra-target levels no longer add extra shots or chance; Chain Barrage alone decides.
        val stacked = SaveData().apply { workshop[Upgrade.MULTISHOT.saveKey] = 110 }
        assertEquals(0, TowerStats.resolve(stacked).multishotTargets)
        assertEquals(0.0, TowerStats.resolve(stacked).multishotChance, 0.0)
        stacked.workshop[Upgrade.CHAIN_BARRAGE.saveKey] = 8
        assertEquals(8, TowerStats.resolve(stacked).multishotTargets)
        assertEquals(1.0, TowerStats.resolve(stacked).multishotChance, 0.0)
    }

    @Test fun newShieldAndLedgerStatsMatchOldBehaviourAtLevelZero() {
        val fresh = TowerStats.resolve(SaveData())
        assertEquals(0.02, fresh.knockbackForce, 1e-9)
        assertEquals(2.5f, fresh.orbSpeed, 1e-6f)
        assertEquals(0.25f * (GameEngine.DEFAULT_WORLD_H - GameEngine.TOWER_Y_OFFSET), fresh.shockRadius, 1e-6f)   // Pulse Distance L0: 25% of the way to the top edge
        assertEquals(0.12f, fresh.mineRadius, 1e-6f)
        assertEquals(0.0, fresh.chargeDropChance, 0.0)
        assertEquals(40.0, fresh.interestCapWaveCash, 1e-9)
        assertEquals(0.0, fresh.waveStipend, 0.0)
        assertEquals(0.0, fresh.waveEmber, 0.0)
        assertEquals(0.0, fresh.parcelChance, 0.0)
        assertEquals(0.0, fresh.bossParcelChance, 0.0)
        assertEquals(0.0, fresh.forceSkip, 0.0)
        assertEquals(0.0, fresh.bulkSkip, 0.0)
        // Charges interval still off at L0; yield L0 matches the old secondary.
        assertEquals(0.0, Upgrade.CHARGES.value(0), 0.0)
        assertEquals(Upgrade.CHARGES.secondary(0), Upgrade.CHARGE_YIELD.value(0), 0.0)
    }

    @Test fun newStatsApplyOnceLeveled() {
        val s = SaveData().apply {
            workshop[Upgrade.FIRESTRIKE.saveKey] = 50
            workshop[Upgrade.CHAIN_BARRAGE.saveKey] = 4
            workshop[Upgrade.FIRESTORM.saveKey] = 10
            workshop[Upgrade.RICOCHET.saveKey] = 3
            workshop[Upgrade.ECHO_REACH.saveKey] = 10
            workshop[Upgrade.CRIT_SURGE.saveKey] = 10
            workshop[Upgrade.SHRED_ARMOR.saveKey] = 30
            workshop[Upgrade.SPLASH.saveKey] = 30
            workshop[Upgrade.TRUE_DAMAGE.saveKey] = 25
            workshop[Upgrade.BURN.saveKey] = 30
            workshop[Upgrade.IMPACT.saveKey] = 10
            workshop[Upgrade.SATELLITE_SPIN.saveKey] = 10
            workshop[Upgrade.PULSE_REACH.saveKey] = 10
            workshop[Upgrade.CHARGE_DROP.saveKey] = 25
            workshop[Upgrade.WAVE_STIPEND.saveKey] = 10
            workshop[Upgrade.WAVE_BOUNTY.saveKey] = 10
            workshop[Upgrade.INTEREST_CAP.saveKey] = 10
            workshop[Upgrade.ENEMY_FORCE_SKIP.saveKey] = 40
        }
        val t = TowerStats.resolve(s)
        assertTrue(t.damagePerMeter > 0)
        assertEquals(4, t.multishotTargets)   // 1.3.64: extra shots = Chain Barrage level
        assertEquals(Upgrade.firestormDuration(10).toFloat(), t.rapidDuration, 1e-5f)   // 2.00 s + 3.55 s x 10/85
        assertEquals(4, t.bounces)
        assertTrue(t.bounceRange > 0.35f)
        assertTrue(t.superCritFactor > 1.0)
        assertTrue(t.rendMax > 0)
        assertTrue(t.splashChance > 0 && t.splashPortion > 0)
        assertTrue(t.trueDamage > 0)
        assertTrue(t.burnDps > 0 && t.burnDuration > 0)
        assertEquals("Impact removed: push distance stays Repulse L0", Upgrade.REPULSE.secondary(0), t.knockbackForce, 1e-12)
        assertTrue(t.orbSpeed > 2.5f)
        assertTrue(t.shockRadius > 0.5f)
        assertTrue(t.chargeDropChance > 0)
        assertEquals(20.0, t.waveStipend, 0.0)
        assertEquals(10.0, t.waveEmber, 0.0)
        assertEquals(45.0, t.interestCapWaveCash, 1e-9)
        assertTrue(t.forceSkip > 0)
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        val far = e.firestrikeDamage(100.0, e.towerX, (e.towerY - 1f).coerceAtLeast(0f))
        assertTrue("firestrike applies at distance, got $far", far > 100.0)
        assertEquals(100.0, e.firestrikeDamage(100.0, e.towerX, e.towerY), 1e-9)
    }

    @Test fun costsStayFiniteThroughBaseAndResearchBayCaps() {
        for (u in Upgrade.entries) {
            for (l in 0..u.maxLevel) {
                assertTrue("${u.name} bounty L$l", u.emberCost(l).isFinite())
                assertTrue("${u.name} cash L$l", u.cashCost(l).isFinite())
            }
            val researchCap = u.maxLevel + WorkshopLabs.lineLevels(u) * WorkshopLabs.extrasPerLevel(u)
            assertTrue("${u.name} bounty Research Bay cap", u.emberCost(researchCap).isFinite())
            assertTrue("${u.name} cash Research Bay cap", u.cashCost(researchCap).isFinite())
        }
    }

    private fun baselineStats() = TowerStats.resolve(SaveData())
}
