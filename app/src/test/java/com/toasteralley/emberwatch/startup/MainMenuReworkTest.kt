package com.toasteralley.emberwatch.startup

import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.core.StageDefinitions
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

/** Battle starts at once; a single-stage up/down selector sits above it; Settings and Workshop are pop-ups on the menu. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class MainMenuReworkTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val save get() = EmberwatchApp.instance.save

    @Before fun freshSave() {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
    }
    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun MainMenuActivity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }
    private fun unlockStage2() { save.stageBestWave[1] = StageDefinitions.get(2).unlockWave }

    private fun MainMenuActivity.shownStage(): String = (v("stageLabel") as TextView).text.toString()

    @Test(timeout = 60_000) fun battleLaunchesGameDirectlyWithTheSelectedStageAndNoDialog() {
        unlockStage2()
        val a = menu()
        a.v("stageUp").performClick()
        assertEquals("STAGE 2", a.shownStage())
        a.v("battle").performClick()
        assertNull("no dialog after Battle", ShadowDialog.getLatestDialog()?.takeIf { it.isShowing })
        val started = shadowOf(a).nextStartedActivity
        assertNotNull("Battle must start a run", started)
        assertEquals(GameActivity::class.java.name, started.component!!.className)
        assertEquals(2, save.selectedStage)
        val g = Robolectric.buildActivity(GameActivity::class.java, started).setup().get()
        assertEquals(2, ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine").stage)
    }

    @Test(timeout = 60_000) fun stageSelectionPersistsInTheSave() {
        unlockStage2()
        val a = menu()
        a.v("stageUp").performClick()
        assertEquals("STAGE 2", a.shownStage())
        val disk = SaveStore(ctx).load()
        assertEquals(2, disk.selectedStage)
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", disk)
        assertEquals("STAGE 2", menu().shownStage())
    }

    @Test(timeout = 60_000) fun onlyTheSelectedStageIsShown() {
        val a = menu()
        assertNotNull(a.v("stageSelector"))
        assertEquals("STAGE 1", a.shownStage())
        assertNull("no chip row", a.window.decorView.findViewWithTag("stageChips"))
        for (n in 1..5) assertNull("stage chip $n should not be shown", a.window.decorView.findViewWithTag("stage:$n"))
    }

    @Test(timeout = 60_000) fun arrowsStepWithoutWrappingAndAreDimmedAtTheEnds() {
        val a = menu()
        assertFalse("down disabled on stage 1", a.v("stageDown").isEnabled)
        assertTrue(a.v("stageUp").isEnabled)
        assertTrue("48 dp touch target", a.v("stageUp").minimumHeight >= a.resources.displayMetrics.density * 48 - 0.5f)
        assertEquals("Next stage", a.v("stageUp").contentDescription.toString())
        assertEquals("Previous stage", a.v("stageDown").contentDescription.toString())
        a.v("stageDown").performClick()
        assertEquals(1, save.selectedStage)
        repeat(4) { a.v("stageUp").performClick() }
        assertEquals("STAGE 5", a.shownStage()); assertEquals(5, save.selectedStage)
        assertFalse("up disabled on stage 5", a.v("stageUp").isEnabled)
        assertTrue(a.v("stageDown").isEnabled)
        a.v("stageUp").performClick()
        assertEquals(5, save.selectedStage)
        a.v("stageDown").performClick()
        assertEquals("STAGE 4", a.shownStage())
    }

    @Test(timeout = 60_000) fun lockedStagesCanBeSteppedToButBattleIsDisabled() {
        val a = menu()
        a.v("stageUp").performClick(); a.v("stageUp").performClick()
        assertEquals(3, save.selectedStage)
        assertEquals("STAGE 3", a.shownStage())
        assertTrue(a.v("stageLabel").alpha < 1f)
        val note = (a.v("stageInfo") as TextView).text.toString()
        assertTrue(note, note.contains("Stage 3 unlocks at wave ${StageDefinitions.get(3).unlockWave}"))
        assertFalse("Battle disabled on a locked stage", a.v("battle").isEnabled)
        a.v("battle").performClick()
        assertNull("locked Battle must not start a run", shadowOf(a).nextStartedActivity)
        assertEquals(3, save.selectedStage)
        val disk = SaveStore(ctx).load()
        assertEquals("locked selection persists", 3, disk.selectedStage)
    }

    @Test(timeout = 60_000) fun settingsOpensAsPopUpOnTheSameActivityAndCloses() {
        val a = menu()
        val panel = a.v("settingsPanel")
        assertEquals(View.GONE, panel.visibility)
        a.v("gear").performClick()
        assertEquals(View.VISIBLE, panel.visibility)
        assertNull("no new screen", shadowOf(a).nextStartedActivity)
        for (row in listOf("Restore purchases", "Reset progress", "Reset statistics")) assertNotNull(row, panel.findViewWithTag<View>(row))
        assertNotNull(panel.findViewWithTag<View>("Live stats: ON"))
        // Live stats toggles in place and persists
        panel.findViewWithTag<View>("Live stats: ON").performClick()
        assertFalse(save.liveStats); assertNotNull(panel.findViewWithTag<View>("Live stats: OFF"))
        // X closes
        a.v("settingsClose").performClick(); assertEquals(View.GONE, panel.visibility)
        // back closes (and does not finish the menu)
        a.v("gear").performClick(); a.onBackPressedDispatcher.onBackPressed()
        assertEquals(View.GONE, panel.visibility); assertFalse(a.isFinishing)
        // tap outside closes; tap on the card does not
        a.v("gear").performClick()
        a.v("settingsCard").performClick(); assertEquals(View.VISIBLE, panel.visibility)
        panel.performClick(); assertEquals(View.GONE, panel.visibility)
    }

    @Test(timeout = 60_000) fun milestonesStayReachableFromTheMenu() {
        val a = menu()
        a.v("milestones").performClick()
        val d = ShadowDialog.getLatestDialog()
        assertNotNull(d); assertTrue(d.isShowing)
        assertNull("milestones never start a run", shadowOf(a).nextStartedActivity)
        assertTrue((a.v("stageInfo") as TextView).text.contains("best wave"))
    }
    @Test(timeout = 60_000) fun workshopPanelOpensOnHomeHasAllTabsBuysAndCloses() {
        save.ember = 1e12
        val a = menu()
        val panel = a.v("workshopPanel") as com.toasteralley.emberwatch.ui.WorkshopPanel
        assertEquals(View.GONE, panel.visibility)
        a.v("workshop").performClick()
        assertEquals(View.VISIBLE, panel.visibility)
        assertNull("pop-up, not a new screen", shadowOf(a).nextStartedActivity)
        for (label in listOf("ASSAULT", "SHIELD", "LEDGER")) assertNotNull(label, panel.findViewWithTag<View>("workshopTab:$label"))
        assertEquals(listOf("ASSAULT", "SHIELD", "LEDGER"), com.toasteralley.emberwatch.core.WorkshopTab.entries.map { it.label })
        // Buy one permanent level on each tab: Ember goes down by the row's cost and the save persists.
        for (tab in com.toasteralley.emberwatch.core.WorkshopTab.entries) {
            panel.findViewWithTag<View>("workshopTab:${tab.label}").performClick()
            assertEquals(tab, panel.tab)
            val u = com.toasteralley.emberwatch.core.Upgrade.ofTab(tab).first {
                com.toasteralley.emberwatch.core.Workshop.canBuy(it, save, EmberwatchApp.instance.bypassGates)
            }
            val before = save.ember; val lvl = save.level(u); val cost = u.emberCost(lvl)
            val row = panel.findViewWithTag<View>("${u.label}  Lv $lvl/${u.maxLevel}")
            assertNotNull("row for ${u.label}", row)
            row.performClick()
            assertEquals(lvl + 1, save.level(u))
            assertEquals(before - cost, save.ember, 1e-6)
            val disk = SaveStore(ctx).load()
            assertEquals(lvl + 1, disk.level(u)); assertEquals(save.ember, disk.ember, 1e-6)
            assertNotNull("row refreshed", panel.findViewWithTag<View>("${u.label}  Lv ${lvl + 1}/${u.maxLevel}"))
        }
        // enhanced value text is the same as the Workshop screen's
        save.enhancement = 3
        panel.selectTab(com.toasteralley.emberwatch.core.WorkshopTab.ASSAULT)
        val texts = mutableListOf<String>()
        fun walk(v: View) { if (v is TextView) texts += v.text.toString(); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(panel)
        assertTrue(texts.joinToString("\n"), texts.any { Regex("[x×]\\d+\\.\\d{2} = ").containsMatchIn(it) })
        // closes: X, back, tap outside
        a.v("workshopClose").performClick(); assertEquals(View.GONE, panel.visibility)
        a.v("workshop").performClick(); a.onBackPressedDispatcher.onBackPressed(); assertEquals(View.GONE, panel.visibility); assertFalse(a.isFinishing)
        a.v("workshop").performClick(); a.v("workshopCard").performClick(); assertEquals(View.VISIBLE, panel.visibility)
        panel.performClick(); assertEquals(View.GONE, panel.visibility)
    }

    @Test(timeout = 60_000) @Config(qualifiers = "w320dp-h480dp-port") fun workshopPanelScrollsOnSmallPortraitPhone() {
        val a = menu()
        a.v("workshop").performClick()
        val scroll = a.v("workshopScroll") as android.widget.ScrollView
        val content = scroll.getChildAt(0)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("card fits the screen", a.v("workshopCard").height <= a.window.decorView.height)
        assertTrue("list is longer than the viewport, so it scrolls", content.height > scroll.height)
    }
}
