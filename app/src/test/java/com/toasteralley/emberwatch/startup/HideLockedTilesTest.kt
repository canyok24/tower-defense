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
import com.toasteralley.emberwatch.core.AncientLoadout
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
        val engine = GameEngine(save, AncientLoadout.NONE, 1.0, seed = 3, godMode = true)
        val view = GameView(ApplicationProvider.getApplicationContext(), engine)
        ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, 1080), ReflectionHelpers.ClassParameter.from(Int::class.java, 2400))
        return view
    }

    private fun shownRun(view: GameView, tab: WorkshopTab): List<String> {
        ReflectionHelpers.setField(view, "tab", tab)
        return view.visibleTabUpgrades().map { it.label }
    }

    @Test(timeout = 60_000) fun stage1FreshSaveShowsEveryWorkshopTileWithLockedOnesLocked() {
        val a = menu()
        for ((panel, t) in listOf(BulkPanel.ASSAULT to WorkshopTab.ASSAULT, BulkPanel.SHIELD to WorkshopTab.SHIELD, BulkPanel.LEDGER to WorkshopTab.LEDGER)) {
            openWorkshop(a, panel)
            assertEquals("$t", Upgrade.ofTab(t).map { it.label }, shownWorkshop(a, t))
            for (u in Upgrade.ofTab(t)) {
                val level = (a.tag("ws:${u.name}")!!.findViewWithTag<android.widget.TextView>("wsLevel")).text.toString()
                if (u in StageUnlocks.STARTERS) assertEquals(u.label, "Lv 0", level) else assertEquals(u.label, "Locked", level)
            }
        }
    }

    @Test(timeout = 60_000) fun stage1FreshSaveInRunShowsOnlyTheStarters() {
        val v = runView()
        assertEquals(listOf("Strike", "Strike Rate"), shownRun(v, WorkshopTab.ASSAULT))
        // Dec 26, 2026: Emberplate is an Ember unlock now, so a fresh run shows only Health and Heal on Shield.
        assertEquals(listOf("Health", "Heal"), shownRun(v, WorkshopTab.SHIELD))
        // Lean v1.0 launch: Tribute is an Ember unlock now, so a fresh run shows no Vault upgrades.
        assertEquals(emptyList<String>(), shownRun(v, WorkshopTab.LEDGER))
    }

    @Test(timeout = 60_000) fun stageMilestonesDoNotRevealOrUnlockFirestrike() {
        val held = SaveData().apply { legacyUnlockedStage = 1; stageBestWave[1] = 199 }
        assertFalse(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, held))
        held.stageBestWave[1] = 200
        assertFalse("Stage 1 wave 200 no longer opens Firestrike", StageUnlocks.isOpen(Upgrade.FIRESTRIKE, held))
        held.ember = 1e6
        assertTrue(com.toasteralley.emberwatch.core.WorkshopUnlocks.unlock(Upgrade.FIRESTRIKE, held))
        assertTrue(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, held))

        save.stageBestWave[1] = 200
        save.bestWave = 200
        val a = menu()
        openWorkshop(a, BulkPanel.ASSAULT)
        // Locked tiles are shown with their Ember unlock price.
        assertTrue("Firestrike tile shown locked", shownWorkshop(a, WorkshopTab.ASSAULT).contains("Firestrike"))
        assertEquals("Locked", (a.tag("ws:${Upgrade.FIRESTRIKE.name}")!!.findViewWithTag<android.widget.TextView>("wsLevel")).text.toString())
        assertFalse("Firestrike stays hidden in-run until unlocked", shownRun(runView(), WorkshopTab.ASSAULT).contains("Firestrike"))
    }

    @Test(timeout = 60_000) fun unlockingWithEmberOpensTilesInTheWorkshopAndInRun() {
        save.legacyUnlockedStage = 5
        save.bestWave = 100_000
        save.stageBestWave[5] = StageDefinitions.FINAL_MILESTONE_WAVE
        com.toasteralley.emberwatch.core.WorkshopUnlocks.unlockAll(save)
        val a = menu()
        for ((p, t) in listOf(BulkPanel.ASSAULT to WorkshopTab.ASSAULT, BulkPanel.SHIELD to WorkshopTab.SHIELD, BulkPanel.LEDGER to WorkshopTab.LEDGER)) {
            openWorkshop(a, p)
            assertEquals("$t", Upgrade.ofTab(t).map { it.label }, shownWorkshop(a, t))
            for (u in Upgrade.ofTab(t)) assertEquals(u.label, "Lv 0", (a.tag("ws:${u.name}")!!.findViewWithTag<android.widget.TextView>("wsLevel")).text.toString())
        }
        val v = runView()
        for (t in WorkshopTab.entries) assertEquals("$t in-run", Upgrade.ofTab(t).map { it.label }, shownRun(v, t))
    }

    @Test(timeout = 60_000) fun tappingALockedTileBuysItsEmberUnlock() {
        save.ember = 50.0
        val a = menu()
        openWorkshop(a, BulkPanel.ASSAULT)
        val tile = a.tag("ws:${Upgrade.FIRESTRIKE.name}")!!
        tile.performClick()
        assertFalse("51 Ember needed", StageUnlocks.isOpen(Upgrade.FIRESTRIKE, save))
        assertEquals(50.0, save.ember, 0.0)
        save.ember = 51.0
        a.tag("ws:${Upgrade.FIRESTRIKE.name}")!!.performClick()
        assertTrue(StageUnlocks.isOpen(Upgrade.FIRESTRIKE, save))
        assertEquals(0.0, save.ember, 0.0)
        assertEquals(0, save.level(Upgrade.FIRESTRIKE))
    }
}
