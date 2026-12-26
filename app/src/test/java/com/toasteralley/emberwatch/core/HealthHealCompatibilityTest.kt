package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 26, 2026: Hull Integrity -> Health and Core Repair -> Heal. Saves written before the rename keep their
 * Workshop, Research Bay and Mastery levels, their Blessing bans and their Blessing run snapshots.
 * Also covers the Emberplate carry-over: saves written while Emberplate was a Shield starter keep it open.
 */
class HealthHealCompatibilityTest {

    @Test fun oldWorkshopResearchAndMasteryKeysMoveToHealthAndHeal() {
        val workshop = mutableMapOf("HULL_INTEGRITY" to 120, "CORE_REPAIR" to 45, "DAMAGE" to 7)
        val masteries = mutableMapOf("HULL_INTEGRITY_MASTERY" to 9, "CORE_REPAIR_MASTERY" to 4)
        val unlocks = mutableSetOf("BARRIER")
        SaveMigrations.migrateLegacyHealthHealKeys(workshop, masteries, unlocks)
        val s = SaveData().apply { this.workshop.putAll(workshop); this.masteries.putAll(masteries) }
        assertEquals(120, s.level(Upgrade.HEALTH))
        assertEquals(45, s.level(Upgrade.HEAL))
        assertEquals(7, s.level(Upgrade.DAMAGE))
        assertEquals(9, s.level(Mastery.HEALTH_MASTERY))
        assertEquals(4, s.level(Mastery.HEAL_MASTERY))
        assertFalse("HULL_INTEGRITY" in workshop); assertFalse("CORE_REPAIR" in workshop)
        assertFalse("HULL_INTEGRITY_MASTERY" in masteries); assertFalse("CORE_REPAIR_MASTERY" in masteries)
        assertEquals(Upgrade.HEALTH, Upgrade.entries.first { it.label == "Health" })
        assertEquals(Upgrade.HEAL, Upgrade.entries.first { it.label == "Heal" })
    }

    @Test fun oldHealResearchKeyAndMasteryTimersResolve() {
        assertEquals(ResearchProject.HEAL_EXT, ResearchProject.fromSaveKey("CORE_REPAIR_EXT"))
        val research = mutableMapOf("CORE_REPAIR_EXT" to 6)
        ResearchProject.migrateLegacyHealKeys(research)
        assertEquals(mapOf("HEAL_EXT" to 6), research)
        assertEquals(Mastery.HEALTH_MASTERY, Mastery.fromSaveKey("HULL_INTEGRITY_MASTERY"))
        assertEquals(Mastery.HEAL_MASTERY, Mastery.fromSaveKey("CORE_REPAIR_MASTERY"))
        assertEquals(Mastery.HEALTH_MASTERY, Mastery.fromSaveKey("HEALTH_MASTERY"))
    }

    @Test fun oldBlessingNamesStillResolveInBansAndSnapshots() {
        assertEquals(Blessing.HEALTH, Blessing.fromSaveName("HULL_INTEGRITY"))
        assertEquals(Blessing.HEAL, Blessing.fromSaveName("CORE_REPAIR"))
        val s = SaveData()
        s.blessingBans += "HULL_INTEGRITY"
        s.blessingBans += "CORE_REPAIR"
        s.research[BlessingResearch.BAN.saveKey] = 5
        val banned = Blessings.banned(s)
        assertTrue(Blessing.HEALTH in banned && Blessing.HEAL in banned)
        assertTrue(Blessings.setBanned(s, Blessing.HEALTH, false))
        assertFalse(Blessing.HEALTH in Blessings.banned(s))

        val run = BlessingRun(SaveData())
        run.restore("v1|0|400|11|0||STRIKE,STRIKE,HULL_INTEGRITY,CORE_REPAIR,DEFENSE|200")
        val base = TowerStats.resolve(SaveData())
        val out = Blessings.applyToStats(base, run, SaveData())
        assertEquals(base.maxHealth * 1.20, out.maxHealth, 1e-9)
        assertEquals(base.regenPerSec * 1.40, out.regenPerSec, 1e-9)
    }

    @Test fun emberplateIsAnEmberUnlockAt77AndOlderSavesKeepIt() {
        assertEquals(77L, WorkshopUnlocks.unlockCost(Upgrade.PLATING))
        assertEquals(WorkshopUnlocks.unlockCost(Upgrade.BARRIER), WorkshopUnlocks.unlockCost(Upgrade.PLATING))
        assertTrue(WorkshopUnlocks.needsUnlock(Upgrade.PLATING))
        assertTrue(WorkshopUnlocks.needsUnlock(Upgrade.BARRIER))
        val fresh = SaveData()
        assertFalse(WorkshopUnlocks.isUnlocked(Upgrade.PLATING, fresh))
        assertTrue(WorkshopUnlocks.isUnlocked(Upgrade.HEALTH, fresh))
        assertTrue(WorkshopUnlocks.isUnlocked(Upgrade.HEAL, fresh))

        val older = SaveData().apply { emberplateStarterCarried = false }
        WorkshopUnlocks.carryEmberplateStarter(older)
        assertTrue(WorkshopUnlocks.isUnlocked(Upgrade.PLATING, older))
        assertTrue(older.emberplateStarterCarried)
    }

    @Test fun blessingRicochetTargetsNeverPassTenJumps() {
        val s = SaveData().apply {
            research[WorkshopLabs.project(Upgrade.RICOCHET).saveKey] = WorkshopLabs.lineLevels(Upgrade.RICOCHET)
            workshop[Upgrade.RICOCHET.saveKey] = 58
        }
        val base = TowerStats.resolve(s)
        assertEquals(10, base.bounces)
        val run = BlessingRun(s)
        run.restore("v1|0|400|11|0||RICOCHET_TARGETS,RICOCHET_TARGETS|200")
        assertEquals(10, Blessings.applyToStats(base, run, s).bounces)
    }
}
