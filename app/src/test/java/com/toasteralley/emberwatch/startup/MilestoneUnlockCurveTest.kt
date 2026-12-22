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
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ProgressionPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Stage 1-5 milestone unlock curve: every hidden Workshop upgrade opens at one Stage 1-5 milestone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class MilestoneUnlockCurveTest {
    private val save get() = EmberwatchApp.instance.save
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    private val tabs = listOf(WorkshopTab.ASSAULT, WorkshopTab.SHIELD, WorkshopTab.LEDGER)
    private val allUpgrades: List<Upgrade> get() = tabs.flatMap { Upgrade.ofTab(it) }
    private fun milestoneWaves(stage: Int) = StageDefinitions.get(stage).milestones.map { it.wave }
    private fun openSet(s: SaveData) = allUpgrades.filter { StageUnlocks.isOpen(it, s) }.toSet()

    /** Save that has cleared every Stage 1-5 milestone up to and including Stage [stage] wave [wave], in curve order. */
    private fun progressTo(stage: Int, wave: Int) = SaveData().apply {
        for (n in 1 until stage) stageBestWave[n] = StageDefinitions.FINAL_MILESTONE_WAVE
        stageBestWave[stage] = wave
    }

    @Test fun everyWorkshopUpgradeIsAStarterOrMappedToARealStage1To5Milestone() {
        val starters = setOf(
            Upgrade.DAMAGE, Upgrade.ATTACK_SPEED, Upgrade.RANGE,
            Upgrade.HULL_INTEGRITY, Upgrade.CORE_REPAIR, Upgrade.PLATING, Upgrade.TRIBUTE,
        )
        assertEquals(starters, StageUnlocks.STARTERS)
        for (u in allUpgrades.filter { !it.retired }) {   // retired upgrades (Impact, Dec 22, 2026) have no gate
            if (u in starters) {
                assertFalse("${u.label} is a starter", u in StageUnlocks.MILESTONE_GATES)
                continue
            }
            val g = StageUnlocks.milestoneGate(u)
            assertNotNull("${u.label} (${u.tab}) must be mapped to a milestone", g)
            assertTrue("${u.label} stage ${g!!.stage}", g.stage in 1..StageDefinitions.STAGE_COUNT)
            assertTrue("${u.label} wave ${g.wave} is a Stage ${g.stage} milestone", g.wave in milestoneWaves(g.stage))
        }
        // Nothing outside the three Workshop tabs is mapped, and no retired upgrade is mapped.
        for (u in StageUnlocks.MILESTONE_GATES.keys) assertTrue(u.label, u in allUpgrades && !u.retired)
        assertEquals(Upgrade.FIRESTRIKE, StageUnlocks.unlocksAt(1, 200).single())
    }

    @Test fun freshStage1SaveOpensOnlyTheSevenStarters() {
        val s = SaveData()
        assertEquals(1, Stages.highestUnlocked(s))
        assertEquals(listOf("Strike", "Strike Rate", "Strike Distance"), Upgrade.ofTab(WorkshopTab.ASSAULT).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        assertEquals(listOf("Hull Integrity", "Core Repair", "Emberplate"), Upgrade.ofTab(WorkshopTab.SHIELD).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        assertEquals(listOf("Tribute"), Upgrade.ofTab(WorkshopTab.LEDGER).filter { StageUnlocks.isOpen(it, s) }.map { it.label })
        // Reaching Stage 2 (Stage 1 wave 100) no longer opens a whole stage bundle: only the milestones reached so far.
        s.stageBestWave[1] = 100
        assertEquals(2, Stages.highestUnlocked(s))
        assertEquals(StageUnlocks.STARTERS + setOf(Upgrade.BOUNTY_GAIN, Upgrade.BARRIER, Upgrade.REPULSE), openSet(s))
        assertFalse("Firestrike waits for Stage 1 wave 200", StageUnlocks.isOpen(Upgrade.FIRESTRIKE, s))
    }

    @Test fun advancingThroughStage1To5MilestonesProgressivelyUnlocksEachMappedUpgrade() {
        val curve = mutableListOf<Pair<Int, Int>>()
        for (n in 1..StageDefinitions.STAGE_COUNT) for (w in milestoneWaves(n)) curve += n to w
        var previous = StageUnlocks.STARTERS.toSet()
        var steps = 0
        for ((stage, wave) in curve) {
            val now = openSet(progressTo(stage, wave))
            val expectedNew = StageUnlocks.unlocksAt(stage, wave).toSet()
            assertTrue("Stage $stage wave $wave never re-locks anything", now.containsAll(previous))
            assertEquals("Stage $stage wave $wave opens exactly its mapped upgrades", previous + expectedNew, now)
            if (expectedNew.isNotEmpty()) steps++
            previous = now
        }
        assertEquals("every mapped upgrade opened by the end", allUpgrades.toSet(), previous)
        assertTrue("unlocks are spread over many milestones, got $steps", steps >= 30)
        // Just before a milestone, its upgrade is still closed.
        val before = progressTo(5, 20_000).apply { stageBestWave[5] = 19_999 }
        assertFalse(StageUnlocks.isOpen(Upgrade.ENEMY_BULK_SKIP, before))
        assertTrue(StageUnlocks.isOpen(Upgrade.ENEMY_FORCE_SKIP, before))
    }

    @Test fun laterStageProgressAlsoOpensEarlierStageMilestones() {
        // Stage 1 wave-1000 Rekindle: reached by clearing wave 1000 on Stage 3 without replaying Stage 1.
        // (Impact used to hold this gate; Impact was removed on Dec 22, 2026.)
        val s = SaveData().apply { stageBestWave[1] = 150; stageBestWave[2] = 100; stageBestWave[3] = 999 }
        assertFalse(StageUnlocks.isOpen(Upgrade.RECOVERY_AMOUNT, s))
        s.stageBestWave[3] = 1_000
        assertTrue(StageUnlocks.isOpen(Upgrade.RECOVERY_AMOUNT, s))
    }

    @Test fun completingStage5MilestonesUnlocksEveryWorkshopUpgrade() {
        val s = SaveData().apply { stageBestWave[5] = StageDefinitions.FINAL_MILESTONE_WAVE }
        assertEquals(allUpgrades.toSet(), openSet(s))
        for (p in ResearchProject.entries.filter { !it.isRetired && WorkshopLabs.upgradeOf(it) != null })
            assertTrue("${p.label} opens with its upgrade", StageUnlocks.isOpen(p, s))
    }

    @Test fun pairedResearchBayLinesOpenWithTheirWorkshopUpgrade() {
        for (u in allUpgrades.filter { !it.retired }) {   // retired upgrades (Impact, Dec 22, 2026) have no gate
            // Hull Integrity has no Research Bay line (removed), so it has nothing paired to check.
            if (u !in WorkshopLabs.PROJECTS) continue
            val p = WorkshopLabs.project(u)
            if (p.isRetired) continue
            val g = StageUnlocks.milestoneGate(u) ?: continue
            val before = SaveData().apply { stageBestWave[g.stage] = g.wave - 1 }
            assertEquals("${u.label} before", StageUnlocks.isOpen(u, before), StageUnlocks.isOpen(p, before))
            assertFalse(StageUnlocks.isOpen(p, before))
            val at = SaveData().apply { stageBestWave[g.stage] = g.wave }
            assertTrue("${p.label} opens at ${g.label}", StageUnlocks.isOpen(p, at))
        }
        // Meta / utility Research Bay lines keep their stage schedule.
        val fresh = SaveData()
        assertTrue(StageUnlocks.isOpen(ResearchProject.GAME_SPEED, fresh))
        assertFalse(StageUnlocks.isOpen(ResearchProject.WAVE_TEMPO, fresh))
        assertFalse(StageUnlocks.isOpen(ResearchProject.WAVE_TEMPO, SaveData().apply { stageBestWave[1] = 99 }))
        assertTrue(StageUnlocks.isOpen(ResearchProject.WAVE_TEMPO, SaveData().apply { stageBestWave[1] = 100 }))
        assertEquals("Unlock at Stage 1 Wave 100", StageUnlocks.longLabel(ResearchProject.WAVE_TEMPO))
        // Old saves that already own Wave Tempo keep it open whatever their Stage 1 best wave.
        assertTrue(StageUnlocks.isOpen(ResearchProject.WAVE_TEMPO, SaveData().apply { research[ResearchProject.WAVE_TEMPO.saveKey] = 3 }))
    }

    @Test fun existingSavesKeepOwnedUpgradesAndTheirResearchOpen() {
        val s = SaveData()
        s.workshop[Upgrade.BURN.saveKey] = 2
        assertTrue(StageUnlocks.isOpen(Upgrade.BURN, s))
        assertTrue(StageUnlocks.isOpen(WorkshopLabs.project(Upgrade.BURN), s))
        assertFalse(StageUnlocks.isOpen(Upgrade.TRUE_DAMAGE, s))
    }

    private fun android.app.Activity.tag(t: String): View? = window.decorView.findViewWithTag<View>(t)

    @Test(timeout = 60_000) fun milestoneCardsNameTheWorkshopUpgradesTheyUnlock() {
        val a = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        a.tag("milestones")!!.performClick()
        for (m in StageDefinitions.get(1).milestones) {
            val line = a.tag("milestone:1:${m.wave}:unlocks") as TextView?
            val expected = StageUnlocks.unlockText(1, m.wave)
            if (expected == null) assertTrue("wave ${m.wave} unlocks nothing", line == null)
            else assertEquals("wave ${m.wave}", expected, line?.text?.toString())
        }
        assertEquals("Unlocks: Firestrike (Assault)", (a.tag("milestone:1:200:unlocks") as TextView).text.toString())
        assertEquals("Unlocks: Barrier (Shield)", (a.tag("milestone:1:50:unlocks") as TextView).text.toString())
        assertEquals("Unlocks: Ember Gain (Vault)", (a.tag("milestone:1:20:unlocks") as TextView).text.toString())
    }

    @Test(timeout = 60_000) fun claimingAMilestoneShowsItsUpgradeInTheOpenWorkshop() {
        val a = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        (a.tag("progressionPanel") as ProgressionPanel).open(BulkPanel.SHIELD)
        fun shown() = Upgrade.ofTab(WorkshopTab.SHIELD).filter { a.tag("ws:${it.name}") != null }.map { it.label }
        assertFalse(shown().contains("Barrier"))
        save.stageBestWave[1] = 50
        save.stageMilestonesClaimed[1] = 0
        assertFalse("not refreshed before the claim", shown().contains("Barrier"))
        a.tag("milestones")!!.performClick()
        val claim = a.tag("milestone:1:50:claim")
        assertNotNull("Stage 1 wave 50 milestone is claimable", claim)
        claim!!.performClick()
        a.tag("milestonesClose")!!.performClick()
        assertTrue("claiming refreshes the open Workshop: Barrier appears", shown().contains("Barrier"))
    }
}
