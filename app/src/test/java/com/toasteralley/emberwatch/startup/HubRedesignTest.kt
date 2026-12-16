package com.toasteralley.emberwatch.startup

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.HubBonusBreakdown
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.HubSidebar
import com.toasteralley.emberwatch.ui.MainMenuActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class HubRedesignTest {
    private val save get() = EmberwatchApp.instance.save
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }
    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun MainMenuActivity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing " + tag, it) }
    private fun MainMenuActivity.sidebar() = v("hubSidebar") as HubSidebar
    private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))

    private fun drag(target: View, fromX: Float, toX: Float, y: Float) {
        val t0 = SystemClock.uptimeMillis()
        fun send(action: Int, x: Float, t: Long) {
            val e = MotionEvent.obtain(t0, t, action, x, y, 0)
            target.dispatchTouchEvent(e); e.recycle()
        }
        send(MotionEvent.ACTION_DOWN, fromX, t0)
        for (i in 1..6) send(MotionEvent.ACTION_MOVE, fromX + (toX - fromX) * i / 6f, t0 + i * 40L)
        send(MotionEvent.ACTION_UP, toX, t0 + 7 * 40L)
    }

    @Test fun tappingTheTabOpensAndClosesTheSidebar() {
        val a = menu()
        val sb = a.sidebar()
        assertTrue(sb.state.isClosed)
        a.v("hubSidebarTab").performClick(); idle()
        assertTrue(sb.state.isOpen); assertTrue(sb.isOpen)
        assertEquals(View.VISIBLE, a.v("hubSidebarScrim").visibility)
        a.v("hubSidebarTab").performClick(); idle()
        assertTrue(sb.state.isClosed)
    }

    @Test fun tappingOutsideAndBackCloseTheSidebar() {
        val a = menu()
        val sb = a.sidebar()
        sb.open(animated = false)
        a.v("hubSidebarScrim").performClick(); idle()
        assertTrue("tap outside closes", sb.state.isClosed)
        sb.open(animated = false)
        a.onBackPressedDispatcher.onBackPressed(); idle()
        assertTrue("back closes", sb.state.isClosed)
        assertFalse(a.isFinishing)
    }

    @Test fun draggingTheTabRightPastHalfOpensAndAShortDragSnapsClosed() {
        val a = menu()
        val sb = a.sidebar()
        val tab = a.v("hubSidebarTab")
        val panelW = sb.v("hubSidebarPanel").width.toFloat()
        assertTrue(panelW > 0f)
        drag(tab, 10f, 10f + panelW * 0.7f, tab.height / 2f); idle()
        assertTrue("drag past half opens", sb.state.isOpen)
        sb.close(animated = false)
        drag(tab, 10f, 10f + panelW * 0.25f, tab.height / 2f); idle()
        assertTrue("short drag snaps closed", sb.state.isClosed)
    }

    @Test fun swipingTheOpenPanelLeftClosesIt() {
        val a = menu()
        val sb = a.sidebar()
        sb.open(animated = false)
        val panel = sb.v("hubSidebarPanel")
        drag(sb, panel.width * 0.5f, panel.width * 0.5f - panel.width * 0.7f, panel.height * 0.8f); idle()
        assertTrue("swipe left closes", sb.state.isClosed)
    }

    private fun View.v(tag: String): View = findViewWithTag(tag)

    @Test fun sidebarIconsLeadToSettingsWorkshopAndPlaceholders() {
        val a = menu()
        val sb = a.sidebar()
        for (k in listOf("settings", "leaderboards", "mail", "workshop")) assertNotNull(k, a.window.decorView.findViewWithTag<View>("sidebar:" + k))
        sb.open(animated = false)
        a.v("sidebar:settings").performClick(); idle()
        assertEquals(View.VISIBLE, a.v("settingsPanel").visibility)
        assertTrue(sb.state.isClosed)
        a.v("settingsClose").performClick()
        sb.open(animated = false)
        a.v("sidebar:workshop").performClick(); idle()
        assertEquals(View.VISIBLE, a.v("progressionPanel").visibility)
        a.v("progressionClose").performClick()
        sb.open(animated = false)
        a.v("sidebar:mail").performClick(); idle()
        assertEquals(View.VISIBLE, a.v("hubNoticePanel").visibility)
        assertEquals("Mail", (a.v("hubNoticeTitle") as TextView).text.toString())
        a.onBackPressedDispatcher.onBackPressed()
        assertEquals(View.GONE, a.v("hubNoticePanel").visibility)
        sb.open(animated = false)
        a.v("sidebar:leaderboards").performClick(); idle()
        assertEquals("Leaderboards", (a.v("hubNoticeTitle") as TextView).text.toString())
        a.v("hubNoticeClose").performClick()
        assertEquals(View.GONE, a.v("hubNoticePanel").visibility)
    }

    @Test fun bonusPanelShowsTheRealTotalAndEverySource() {
        save.selectedStage = 2
        save.ember = 12_500.0; save.gems = 77
        val a = menu()
        val src = HubBonusBreakdown.sources(save, EmberwatchApp.instance.owned)
        assertEquals(HubBonusBreakdown.format(HubBonusBreakdown.total(src)), (a.v("hubBonusTotal") as TextView).text.toString())
        for (s in src) {
            assertEquals(HubBonusBreakdown.format(s.factor), (a.v("bonusSeg:" + s.key) as TextView).text.toString())
            assertNotNull(a.v("bonusKey:" + s.key))
        }
        assertEquals("Ember 12.5K", (a.v("hubEmber") as TextView).text.toString())
        assertEquals("Gems 77", (a.v("hubGems") as TextView).text.toString())
        // bonus readout is above the title, not under the stage card
        val b = IntArray(2); val t = IntArray(2)
        a.v("hubBonus").getLocationOnScreen(b); a.v("title").getLocationOnScreen(t)
        assertTrue("bonus " + b[1] + " h" + a.v("hubBonus").height + " title " + t[1] + " decor " + a.window.decorView.height, b[1] + a.v("hubBonus").height <= t[1] + 1)
    }

    @Test fun tierSelectorStepsThroughStagesAndShowsEachBestWave() {
        save.stageBestWave[1] = 120; save.stageBestWave[2] = 17
        val a = menu()
        assertEquals("Best wave 120", (a.v("stageInfo") as TextView).text.toString())
        assertFalse(a.v("stageDown").isEnabled)
        a.v("stageUp").performClick(); idle()
        assertEquals(2, save.selectedStage)
        assertEquals("STAGE 2", (a.v("stageLabel") as TextView).text.toString())
        assertEquals("Best wave 17", (a.v("stageInfo") as TextView).text.toString())
        assertTrue(a.v("stageDown").isEnabled)
        // bonus panel follows the selected stage
        assertEquals(HubBonusBreakdown.format(com.toasteralley.emberwatch.core.StageDefinitions.get(2).bountyMult), (a.v("bonusSeg:stage") as TextView).text.toString())
        a.v("stageDown").performClick(); idle()
        assertEquals(1, save.selectedStage)
        assertEquals("Best wave 120", (a.v("stageInfo") as TextView).text.toString())
        repeat(6) { a.v("stageUp").performClick(); idle() }
        assertEquals(5, save.selectedStage)
        assertFalse(a.v("stageUp").isEnabled)
    }

    @Test fun battleAndBottomBarStayReachable() {
        val a = menu()
        assertNotNull(a.v("battle")); assertNotNull(a.v("navBar"))
        for (t in listOf("ASSAULT", "SHIELD", "LEDGER", "ULTIMATES", "ENHANCEMENTS", "RESEARCH")) assertNotNull(t, a.window.decorView.findViewWithTag<View>("nav:" + t))
        assertNotNull(a.v("gear"))
    }
}
