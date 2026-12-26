package com.toasteralley.emberwatch.startup

import android.view.View
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.StageUnlocks
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopLabs
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.core.WorkshopUnlocks
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ProgressionPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * Dec 26, 2026: Workshop upgrades are Ember unlocks, not Stage milestone unlocks. Stage / wave milestone unlocks
 * stay only for the Research Bay (Stage 1 Wave 100 opens the Bay, Wave Tempo opens at Stage 1 Wave 100).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class MilestoneUnlockCurveTest {
    private val save get() = EmberwatchApp.instance.save
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    private val tabs = listOf(WorkshopTab.ASSAULT, WorkshopTab.SHIELD, WorkshopTab.LEDGER)
    private val allUpgrades: List<Upgrade> get() = tabs.flatMap { Upgrade.ofTab(it) }
    private fun openSet(s: SaveData) = allUpgrades.filter { StageUnlocks.isOpen(it, s) }.toSet()

    @Test fun everyWorkshopUpgradeIsAStarterOrAnEmberUnlockAndNoMilestoneOpensOne() {
        val starters = setOf(
            Upgrade.DAMAGE, Upgrade.ATTACK_SPEED, Upgrade.RANGE,
            Upgrade.HULL_INTEGRITY, Upgrade.CORE_REPAIR, Upgrade.PLATING, Upgrade.TRIBUTE,
        )
        assertEquals(starters, StageUnlocks.STARTERS)
        for (u in allUpgrades) {
            assertNull("${u.label} has no live Stage milestone gate", StageUnlocks.milestoneGate(u))
            if (u in starters) {
                assertFalse("${u.label} is a starter", WorkshopUnlocks.needsUnlock(u))
            } else {
                assertTrue("${u.label} (${u.tab}) is an Ember unlock", WorkshopUnlocks.needsUnlock(u))
                assertTrue("${u.label} unlock price", WorkshopUnlocks.unlockCost(u) > 0)
            }
        }
        for (n in 1..StageDefinitions.STAGE_COUNT) for (m in StageDefinitions.get(n).milestones) {
            assertTrue("Stage $n wave ${m.wave} unlocks no Workshop upgrade", StageUnlocks.unlocksAt(n, m.wave).isEmpty())
            assertNull(StageUnlocks.unlockText(n, m.wave))
        }
    }

    @Test fun emberUnlockPricesAreTowerCoinPricesPlusTwoPercent() {
        assertEquals(1.02, WorkshopUnlocks.PRICE_FACTOR, 0.0)
        assertEquals(51L, WorkshopUnlocks.unlockCost(Upgrade.FIRESTRIKE))
        assertEquals(408L, WorkshopUnlocks.unlockCost(Upgrade.CHAIN_BARRAGE))
        assertEquals(1_530L, WorkshopUnlocks.unlockCost(Upgrade.FIRESTORM))
        assertEquals(1_530L, WorkshopUnlocks.unlockCost(Upgrade.RAPID_FIRE))
        assertEquals(10_200L, WorkshopUnlocks.unlockCost(Upgrade.RICOCHET))
        assertEquals(77L, WorkshopUnlocks.unlockCost(Upgrade.BARRIER))
        assertEquals(102L, WorkshopUnlocks.unlockCost(Upgrade.BOUNTY_GAIN))
        assertEquals(41L, WorkshopUnlocks.unlockCost(Upgrade.WAVE_STIPEND))
        assertEquals(510_000_000_000L, WorkshopUnlocks.unlockCost(Upgrade.SHRED_ARMOR))
        assertEquals(0L, WorkshopUnlocks.unlockCost(Upgrade.DAMAGE))
    }

    @Test fun freshStage1SaveOpensOnlyTheSevenStarters() {
        val s = SaveData()
        assertEquals(1, Stages.highestUnlocked(s))
        assertEquals(listOf("Strike", "Strike Rate", "Strike Distance"), Upgrade.ofTab(WorkshopTab.ASSAULT).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        assertEquals(listOf("Hull Integrity", "Core Repair", "Emberplate"), Upgrade.ofTab(WorkshopTab.SHIELD).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        assertEquals(listOf("Tribute"), Upgrade.ofTab(WorkshopTab.LEDGER).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        s.stageBestWave[1] = 100
        assertEquals(2, Stages.highestUnlocked(s))
        assertEquals("Stage milestones no longer open Workshop upgrades", StageUnlocks.STARTERS, openSet(s))
    }

    @Test fun stageProgressNeverUnlocksWorkshopUpgradesButEmberDoes() {
        for (n in 1..StageDefinitions.STAGE_COUNT) for (m in StageDefinitions.get(n).milestones) {
            val s = SaveData().apply {
                for (k in 1 until n) stageBestWave[k] = StageDefinitions.FINAL_MILESTONE_WAVE
                stageBestWave[n] = m.wave
            }
            assertEquals("Stage $n wave ${m.wave}", StageUnlocks.STARTERS, openSet(s))
        }
        val done = SaveData().apply { stageBestWave[5] = StageDefinitions.FINAL_MILESTONE_WAVE }
        assertEquals(StageUnlocks.STARTERS, openSet(done))
        // Buying the Ember unlock opens it; too little Ember buys nothing.
        val s = SaveData().apply { ember = 1_529.0 }
        assertFalse(WorkshopUnlocks.unlock(Upgrade.FIRESTORM, s))
        s.ember = 1_530.0
        assertTrue(WorkshopUnlocks.unlock(Upgrade.FIRESTORM, s))
        assertEquals(0.0, s.ember, 0.0)
        assertTrue(StageUnlocks.isOpen(Upgrade.FIRESTORM, s))
        assertEquals(0, s.level(Upgrade.FIRESTORM))
        assertFalse(WorkshopUnlocks.unlock(Upgrade.FIRESTORM, s))
    }

    @Test fun unlockingEveryUpgradeWithEmberOpensTheWholeWorkshop() {
        val s = SaveData().apply { WorkshopUnlocks.unlockAll(this) }
        assertEquals(allUpgrades.toSet(), openSet(s))
        for (p in ResearchProject.entries.filter { !it.isRetired && WorkshopLabs.upgradeOf(it) != null })
            assertTrue("${p.label} opens with its upgrade", StageUnlocks.isOpen(p, s))
    }

    @Test fun pairedResearchBayLinesOpenWithTheirWorkshopUpgradeEmberUnlock() {
        for (u in allUpgrades) {
            if (u !in WorkshopLabs.PROJECTS) continue
            val p = WorkshopLabs.project(u)
            if (p.isRetired) continue
            val fresh = SaveData()
            assertEquals("${u.label} fresh", StageUnlocks.isOpen(u, fresh), StageUnlocks.isOpen(p, fresh))
            if (!WorkshopUnlocks.needsUnlock(u)) continue
            assertFalse(StageUnlocks.isOpen(p, fresh))
            val bought = SaveData().apply { workshopEmberUnlocks += u.saveKey }
            assertTrue("${p.label} opens with ${u.label}", StageUnlocks.isOpen(p, bought))
        }
        // Meta / utility Research Bay lines keep their stage schedule.
        val fresh = SaveData()
        assertTrue(StageUnlocks.isOpen(ResearchProject.GAME_SPEED, fresh))
        assertFalse(StageUnlocks.isOpen(ResearchProject.WAVE_TEMPO, fresh))
        assertFalse(StageUnlocks.isOpen(ResearchProject.WAVE_TEMPO, SaveData().apply { stageBestWave[1] = 99 }))
        assertTrue(StageUnlocks.isOpen(ResearchProject.WAVE_TEMPO, SaveData().apply { stageBestWave[1] = 100 }))
        assertEquals("Unlock at Stage 1 Wave 100", StageUnlocks.longLabel(ResearchProject.WAVE_TEMPO))
        assertTrue(StageUnlocks.isOpen(ResearchProject.WAVE_TEMPO, SaveData().apply { research[ResearchProject.WAVE_TEMPO.saveKey] = 3 }))
        // The Research Bay itself still opens at Stage 1 Wave 100.
        assertFalse(StageUnlocks.researchBayOpen(SaveData().apply { stageBestWave[1] = 99 }))
        assertTrue(StageUnlocks.researchBayOpen(SaveData().apply { stageBestWave[1] = 100 }))
    }

    @Test fun existingSavesKeepOwnedUpgradesAndTheirResearchOpen() {
        val s = SaveData()
        s.workshop[Upgrade.BURN.saveKey] = 2
        assertTrue(StageUnlocks.isOpen(Upgrade.BURN, s))
        assertTrue(StageUnlocks.isOpen(WorkshopLabs.project(Upgrade.BURN), s))
        assertFalse(StageUnlocks.isOpen(Upgrade.TRUE_DAMAGE, s))
    }

    @Test fun savesFromBeforeEmberUnlocksKeepWhatTheirMilestonesOpened() {
        val old = SaveData().apply { stageBestWave[1] = 200 }
        assertFalse(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, old))
        WorkshopUnlocks.seedLegacyUnlocks(old)
        assertTrue("Firestrike was opened by the old Stage 1 wave-200 milestone", StageUnlocks.isOpen(Upgrade.FIRESTRIKE, old))
        assertTrue(StageUnlocks.isOpen(Upgrade.BARRIER, old))
        assertFalse("Chain Barrage was not reached yet", StageUnlocks.isOpen(Upgrade.CHAIN_BARRAGE, old))
    }

    private fun android.app.Activity.tag(t: String): View? = window.decorView.findViewWithTag<View>(t)

    @Test(timeout = 60_000) fun milestoneCardsNoLongerNameWorkshopUpgrades() {
        val a = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        a.tag("milestones")!!.performClick()
        for (m in StageDefinitions.get(1).milestones) {
            assertNull("wave ${m.wave}", a.tag("milestone:1:${m.wave}:unlocks") as TextView?)
        }
    }

    @Test(timeout = 60_000) fun lockedWorkshopTilesAreShownWithTheirEmberUnlockPriceAndUnlockOnTap() {
        save.ember = 100.0
        val a = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        (a.tag("progressionPanel") as ProgressionPanel).open(BulkPanel.SHIELD)
        val barrier = a.tag("ws:${Upgrade.BARRIER.name}")
        assertTrue("locked Barrier tile is shown", barrier != null)
        assertEquals("Locked", (barrier!!.findViewWithTag<TextView>("wsLevel")).text.toString())
        barrier.performClick()
        assertTrue("Barrier unlocked for 77 Ember", StageUnlocks.isOpen(Upgrade.BARRIER, save))
        assertEquals(100.0 - 77.0, save.ember, 0.0)
        // Reaching milestones does not unlock anything in the Workshop.
        save.stageBestWave[1] = 100
        assertFalse(StageUnlocks.isOpen(Upgrade.REPULSE, save))
    }
}
