package com.toasteralley.emberwatch.startup

import android.content.Context
import android.view.View
import android.widget.LinearLayout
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
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { com.toasteralley.emberwatch.core.WorkshopUnlocks.unlockAll(this) })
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

    @Test(timeout = 60_000) @Config(qualifiers = "w360dp-h780dp-port-xhdpi")
    fun stageArrowsSitUnderTheTitleAndTheCardIsCentered() {
        assertHomeStageStackCentered(menu())
    }

    @Test(timeout = 60_000) @Config(qualifiers = "w320dp-h568dp-port-mdpi")
    fun stageStackStaysCenteredOnANarrowPhone() {
        assertHomeStageStackCentered(menu())
    }

    @Test(timeout = 60_000) @Config(qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun stageStackStaysCenteredOnAWidePhone() {
        assertHomeStageStackCentered(menu())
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
        assertEquals(View.VISIBLE, a.v("milestonesPanel").visibility)
        assertNull("no compact dialog", ShadowDialog.getLatestDialog()?.takeIf { it.isShowing })
        assertNull("milestones never start a run", shadowOf(a).nextStartedActivity)
        assertTrue((a.v("stageInfo") as TextView).text.contains("Best wave"))
    }

    @Test(timeout = 60_000) fun bestWaveShowsTheCountOnlyWithoutAMax() {
        save.stageBestWave[1] = 42
        val a = menu()
        val info = (a.v("stageInfo") as TextView).text.toString()
        assertEquals("Best wave 42", info)
        assertFalse("cap must not appear: $info", info.contains("/"))
        assertFalse(info.contains("${StageDefinitions.get(1).fullRewardWave}"))
    }

    @Test(timeout = 60_000) fun milestonesOverlayOpensAndClosesWithBack() {
        val a = menu()
        val panel = a.v("milestonesPanel")
        assertEquals(View.GONE, panel.visibility)
        a.v("milestones").performClick()
        assertEquals(View.VISIBLE, panel.visibility)
        assertNull("no dialog", ShadowDialog.getLatestDialog()?.takeIf { it.isShowing })
        assertNull("overlay, not a new screen", shadowOf(a).nextStartedActivity)
        assertTrue((a.v("milestonesTitle") as TextView).text.toString().contains("Stage 1"))
        assertNotNull(a.v("milestonesScroll"))
        assertEquals("Best wave 0", (a.v("milestonesBest") as TextView).text.toString())
        a.onBackPressedDispatcher.onBackPressed()
        assertEquals(View.GONE, panel.visibility)
        assertFalse(a.isFinishing)
        a.v("milestones").performClick()
        a.v("milestonesClose").performClick()
        assertEquals(View.GONE, a.v("milestonesPanel").visibility)
    }
    private fun MainMenuActivity.panel() = v("progressionPanel") as com.toasteralley.emberwatch.ui.ProgressionPanel

    @Test(timeout = 60_000) fun assaultShieldLedgerPanelsOpenFromTheBarBuyAndClose() {
        save.ember = 1e12
        val a = menu()
        val panel = a.panel()
        assertEquals(View.GONE, panel.visibility)
        val tabs = mapOf("ASSAULT" to com.toasteralley.emberwatch.core.WorkshopTab.ASSAULT, "SHIELD" to com.toasteralley.emberwatch.core.WorkshopTab.SHIELD,
            "LEDGER" to com.toasteralley.emberwatch.core.WorkshopTab.LEDGER)
        for ((label, tab) in tabs) {
            a.v("nav:$label").performClick()
            assertEquals(View.VISIBLE, panel.visibility)
            assertNull("pop-up, not a new screen", shadowOf(a).nextStartedActivity)
            val u = com.toasteralley.emberwatch.core.Upgrade.ofTab(tab).first {
                com.toasteralley.emberwatch.core.Workshop.canBuy(it, save, EmberwatchApp.instance.bypassGates)
            }
            val before = save.ember; val lvl = save.level(u); val cost = u.emberCost(lvl)
            val cap = com.toasteralley.emberwatch.core.WorkshopLabs.effectiveMax(u, save)
            val tile = panel.findViewWithTag<View>("ws:${u.name}")
            assertNotNull("tile for ${u.label}", tile)
            tile.performClick(); assertEquals("1.3.59: a tile tap buys directly", lvl + 1, save.level(u))
            assertNull("no details pop-up", a.window.decorView.findViewWithTag<View>("wsPopup"))
            assertEquals(lvl + 1, save.level(u))
            assertEquals(before - cost, save.ember, 1e-6)
            val disk = SaveStore(ctx).load()
            assertEquals(lvl + 1, disk.level(u)); assertEquals(save.ember, disk.ember, 1e-6)
            assertEquals("tile refreshed", "Lv ${lvl + 1}", panel.findViewWithTag<View>("ws:${u.name}").findViewWithTag<TextView>("wsLevel").text.toString())
            assertNotNull(cap)
            a.v("progressionClose").performClick(); assertEquals(View.GONE, panel.visibility)
        }
        // enhanced value text is the same as the Workshop screen's
        save.enhancement = 3
        a.v("nav:ASSAULT").performClick()
        val texts = mutableListOf<String>()
        fun walk(v: View) { if (v is TextView) texts += v.text.toString(); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(panel)
        val dmg = com.toasteralley.emberwatch.core.Upgrade.DAMAGE
        val enh = com.toasteralley.emberwatch.core.Enhancement.multiplier(3)
        val compact = dmg.formatEnhanced(save.level(dmg), enh, showBase = false)
        assertTrue("compact enhanced Damage value `$compact`\n" + texts.joinToString("\n"), texts.any { it == compact || compact in it })
        assertFalse("no enhancement breakdown\n" + texts.joinToString("\n"), texts.any { Regex("[x×]\\d+\\.\\d{2} = ").containsMatchIn(it) })
        // closes: X (above), back, tap outside; a tap on the card does not close
        a.onBackPressedDispatcher.onBackPressed(); assertEquals(View.GONE, panel.visibility); assertFalse(a.isFinishing)
        a.v("nav:ASSAULT").performClick(); a.v("progressionCard").performClick(); assertEquals(View.VISIBLE, panel.visibility)
        panel.performClick(); assertEquals(View.GONE, panel.visibility)
    }

    @Test(timeout = 60_000) @Config(qualifiers = "w320dp-h480dp-port") fun panelScrollsOnSmallPortraitPhone() {
        val a = menu()
        a.v("nav:ASSAULT").performClick()
        val scroll = a.v("progressionScroll") as android.widget.ScrollView
        val content = scroll.getChildAt(0)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("card fits the screen", a.v("progressionCard").height <= a.window.decorView.height)
        assertTrue("list is longer than the viewport, so it scrolls", content.height > scroll.height)
    }


    @Test(timeout = 60_000) fun homeHasNoTaglineOrGlobalStatLine() {
        val a = menu()
        val texts = textsOf(a.window.decorView)
        val joined = texts.joinToString("\n")
        assertFalse("tagline removed", texts.any { it == a.getString(com.toasteralley.emberwatch.R.string.menu_subtitle) })
        assertTrue("stage best wave is 'Best wave N'\n$joined", texts.any { it.matches(Regex("Best wave \\d+")) })
        assertFalse("best wave must not show a cap\n$joined", texts.any { it.startsWith("Best wave") && it.contains("/") })
        assertFalse("global Ember/Diamonds/Mithril line removed\n$joined",
            texts.any { it.contains(" · Ember ") && it.contains(" · Diamonds ") && it.contains(" · Mithril ") })
        assertFalse("global Ember multiplier line removed\n$joined",
            texts.any { it.contains("Ember multiplier") })
        assertNotNull(a.v("sidebar:research"))
        assertEquals("Research", (a.v("sidebar:research") as android.view.ViewGroup).let { g -> (0 until g.childCount).map { g.getChildAt(it) }.filterIsInstance<android.widget.TextView>().first() }.text.toString())
        assertNotNull(a.v("battle"))
        assertNotNull(a.v("navBar"))
    }

    @Test(timeout = 60_000) fun stageRewardMultiplierShowsUnderTheNameEvenWhenLocked() {
        val a = menu()
        assertEquals(StageDefinitions.rewardMultiplierLabel(1), (a.v("stageReward") as TextView).text.toString())
        assertEquals(1f, a.v("stageReward").alpha)
        val unlockedInfo = (a.v("stageInfo") as TextView).text.toString()
        assertTrue(unlockedInfo, unlockedInfo.startsWith("Best wave"))
        assertFalse("no cap in $unlockedInfo", unlockedInfo.contains("/"))
        assertFalse("duplicate Ember x dropped from stageInfo: $unlockedInfo", unlockedInfo.contains("Ember x"))

        a.v("stageUp").performClick(); a.v("stageUp").performClick()
        assertEquals(3, save.selectedStage)
        assertEquals(StageDefinitions.rewardMultiplierLabel(3), (a.v("stageReward") as TextView).text.toString())
        assertEquals("Reward multiplier ×4.1", (a.v("stageReward") as TextView).text.toString())
        assertTrue("locked reward line is dimmed", a.v("stageReward").alpha < 1f)
        val lockedInfo = (a.v("stageInfo") as TextView).text.toString()
        assertTrue(lockedInfo, lockedInfo.contains("unlocks at wave"))
        assertFalse(lockedInfo.contains("Ember x"))
    }

    private fun textsOf(root: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(v: View) {
            if (v is TextView) out += v.text.toString()
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root); return out
    }

    private fun assertHomeStageStackCentered(a: MainMenuActivity) {
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val title = a.v("title")
        val arrows = a.v("stageArrows") as LinearLayout
        val up = a.v("stageUp")
        val down = a.v("stageDown")
        val card = a.v("stageCardHost")
        val battle = a.v("battle")
        assertEquals(LinearLayout.HORIZONTAL, arrows.orientation)
        fun loc(v: View): IntArray { val p = IntArray(2); v.getLocationInWindow(p); return p }
        val tLoc = loc(title); val ar = loc(arrows); val u = loc(up); val d = loc(down); val c = loc(card); val b = loc(battle)
        assertTrue("arrows under the title (arrows.top=${ar[1]} title.bottom=${tLoc[1] + title.height})", ar[1] >= tLoc[1] + title.height - 2)
        assertTrue("card under the arrows (card.top=${c[1]} arrows.bottom=${ar[1] + arrows.height})", c[1] >= ar[1] + arrows.height - 2)
        assertTrue("Battle under the card (battle.top=${b[1]} card.bottom=${c[1] + card.height})", b[1] >= c[1] + card.height - 2)
        assertTrue("up and down share a row", kotlin.math.abs((u[1] + up.height / 2) - (d[1] + down.height / 2)) <= 2)
        assertTrue("up is to the left of down", u[0] + up.width <= d[0] + 1)
        fun midX(v: View): Int { val p = loc(v); return p[0] + v.width / 2 }
        val mid = a.window.decorView.width / 2
        val slack = (8 * a.resources.displayMetrics.density).toInt().coerceAtLeast(8)
        for ((name, v) in listOf("title" to title, "arrows" to arrows, "card" to card, "battle" to battle)) {
            val cx = midX(v)
            assertTrue("$name center $cx vs screen mid $mid (w=${v.width}, screen=${a.window.decorView.width})", kotlin.math.abs(cx - mid) <= slack)
        }
        val inset = (8 * a.resources.displayMetrics.density).toInt().coerceAtLeast(8)
        val gap = battle.width - card.width
        assertTrue("card is 8dp in from each side of Battle (card=${card.width}, battle=${battle.width}, expected gap=${inset * 2})", kotlin.math.abs(gap - inset * 2) <= 2)
        val stageCard = a.v("stageCard")
        assertTrue("card content is laid out", stageCard.width > 0 && stageCard.height > 0)
        fun assertFits(v: android.view.View, parent: android.view.View, name: String) {
            val vp = loc(v); val pp = loc(parent)
            assertTrue("$name left ${vp[0]} >= card ${pp[0]}", vp[0] >= pp[0] - 1)
            assertTrue("$name right ${vp[0] + v.width} <= card ${pp[0] + parent.width}", vp[0] + v.width <= pp[0] + parent.width + 1)
        }
        for (tag in listOf("stageArt", "stageLabel", "stageReward", "stageInfo", "milestones")) {
            assertFits(a.v(tag), stageCard, tag)
        }
    }

}
