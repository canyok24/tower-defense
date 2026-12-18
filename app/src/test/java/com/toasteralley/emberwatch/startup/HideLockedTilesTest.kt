package com.toasteralley.emberwatch.startup

import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.StageUnlocks
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.game.GameView
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ProgressionPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Hidden-until-unlocked: locked upgrade tiles are not shown at all in the Workshop, the in-run grid or the Research Bay. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class HideLockedTilesTest {
    private val save get() = EmberwatchApp.instance.save
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun android.app.Activity.tag(t: String): View? = window.decorView.findViewWithTag<View>(t)

    private fun shownWorkshop(a: android.app.Activity, tab: WorkshopTab): List<String> =
        Upgrade.ofTab(tab).filter { a.tag("ws:${it.name}") != null }.map { it.label }

    private fun openWorkshop(a: MainMenuActivity, panel: BulkPanel) {
        (a.tag("progressionPanel") as ProgressionPanel).open(panel)
    }

    private fun runView(): GameView {
        val engine = GameEngine(save, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        val view = GameView(ApplicationProvider.getApplicationContext(), engine)
        ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, 1080), ReflectionHelpers.ClassParameter.from(Int::class.java, 2400))
        return view
    }

    private fun shownRun(view: GameView, tab: WorkshopTab): List<String> {
        ReflectionHelpers.setField(view, "tab", tab)
        return view.visibleTabUpgrades().map { it.label }
    }

    @Test(timeout = 60_000) fun stage1FreshSaveShowsOnlyTheStarters() {
        val a = menu()
        openWorkshop(a, BulkPanel.LEDGER)
        assertEquals(listOf("Tribute"), shownWorkshop(a, WorkshopTab.LEDGER))
        openWorkshop(a, BulkPanel.SHIELD)
        assertEquals(listOf("Hull Integrity", "Core Repair", "Emberplate"), shownWorkshop(a, WorkshopTab.SHIELD))
        openWorkshop(a, BulkPanel.ASSAULT)
        assertEquals(listOf("Strike", "Strike Rate", "Strike Distance"), shownWorkshop(a, WorkshopTab.ASSAULT))
        assertNull("no dimmed stage-lock label", a.tag("wsGrid")!!.findViewWithTag<View>("wsStageLock"))
    }

    @Test(timeout = 60_000) fun stage1FreshSaveInRunShowsOnlyTheStarters() {
        val v = runView()
        assertEquals(listOf("Strike", "Strike Rate", "Strike Distance"), shownRun(v, WorkshopTab.ASSAULT))
        // Emberplate is a Stage 1 Shield starter, but in-run it is also wave-locked until best wave 3, so it stays hidden.
        assertEquals(3, Upgrade.PLATING.gateWave)
        assertEquals(listOf("Hull Integrity", "Core Repair"), shownRun(v, WorkshopTab.SHIELD))
        save.bestWave = 3
        assertEquals(listOf("Hull Integrity", "Core Repair", "Emberplate"), shownRun(runView(), WorkshopTab.SHIELD))
        assertEquals(listOf("Tribute"), shownRun(v, WorkshopTab.LEDGER))
    }

    @Test(timeout = 60_000) fun stage1BestWave200RevealsFirestrike() {
        // The wave-200 rule on its own (a save held on Stage 1): hidden at 199, open at 200.
        val held = SaveData().apply { legacyUnlockedStage = 1; stageBestWave[1] = 199 }
        if (Stages.highestUnlocked(held) < 2) assertFalse(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, held))
        held.stageBestWave[1] = 200
        assertTrue(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, held))

        save.stageBestWave[1] = 199
        if (Stages.highestUnlocked(save) < 2) {
            val before = menu()
            openWorkshop(before, BulkPanel.ASSAULT)
            assertFalse(shownWorkshop(before, WorkshopTab.ASSAULT).contains("Firestrike"))
        }
        save.stageBestWave[1] = 200
        save.bestWave = 200
        val a = menu()
        openWorkshop(a, BulkPanel.ASSAULT)
        assertTrue("Firestrike shown at Stage 1 best wave 200", shownWorkshop(a, WorkshopTab.ASSAULT).contains("Firestrike"))
        assertTrue("Firestrike shown in-run at Stage 1 best wave 200", shownRun(runView(), WorkshopTab.ASSAULT).contains("Firestrike"))
    }

    @Test(timeout = 60_000) fun stage5SaveShowsEveryTile() {
        save.legacyUnlockedStage = 5
        save.bestWave = 100_000
        // Milestone unlock curve: every Workshop upgrade is open once the Stage 5 milestones are completed.
        save.stageBestWave[5] = StageDefinitions.FINAL_MILESTONE_WAVE
        val a = menu()
        for ((p, t) in listOf(BulkPanel.ASSAULT to WorkshopTab.ASSAULT, BulkPanel.SHIELD to WorkshopTab.SHIELD, BulkPanel.LEDGER to WorkshopTab.LEDGER)) {
            openWorkshop(a, p)
            assertEquals("$t", Upgrade.ofTab(t).map { it.label }, shownWorkshop(a, t))
        }
        val v = runView()
        for (t in WorkshopTab.entries) assertEquals("$t in-run", Upgrade.ofTab(t).map { it.label }, shownRun(v, t))
    }

    @Test(timeout = 60_000) fun claimingAMilestoneRefreshesAnOpenWorkshopPanel() {
        val a = menu()
        openWorkshop(a, BulkPanel.ASSAULT)
        assertFalse(shownWorkshop(a, WorkshopTab.ASSAULT).contains("Firestrike"))
        // Milestone unlock curve: Firestrike opens at the Stage 1 wave-200 milestone, not when Stage 2 opens.
        save.stageBestWave[1] = StageUnlocks.FIRESTRIKE_STAGE1_WAVE
        save.stageMilestonesClaimed[1] = 0
        assertEquals(2, Stages.highestUnlocked(save))
        assertFalse("panel still shows the old tiles before the claim", shownWorkshop(a, WorkshopTab.ASSAULT).contains("Firestrike"))
        a.tag("milestones")!!.performClick()
        val claim = StageDefinitions.get(1).milestones.map { a.tag("milestone:1:${it.wave}:claim") }.firstOrNull { it != null }
        assertNotNull("a reached Stage 1 milestone is claimable", claim)
        claim!!.performClick()
        a.tag("milestonesClose")!!.performClick()
        assertTrue("claiming refreshes the open Workshop panel: Firestrike appears", shownWorkshop(a, WorkshopTab.ASSAULT).contains("Firestrike"))
    }
}
