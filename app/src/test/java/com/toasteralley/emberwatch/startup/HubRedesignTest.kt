package com.toasteralley.emberwatch.startup

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.HubSidebar
import com.toasteralley.emberwatch.ui.MainMenuActivity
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

    @Test fun draggingTheRightEdgeTabLeftPastHalfOpensAndAShortDragSnapsClosed() {
        val a = menu()
        val sb = a.sidebar()
        val tab = a.v("hubSidebarTab")
        val panelW = sb.v("hubSidebarPanel").width.toFloat()
        assertTrue(panelW > 0f)
        val x0 = tab.width / 2f
        drag(tab, x0, x0 - panelW * 0.7f, tab.height / 2f); idle()
        assertTrue("drag past half opens", sb.state.isOpen)
        sb.close(animated = false)
        // Slim 52 dp tiles: a quarter of the panel (39 px) is under the 48 px touch slop, so it would read as a tap.
        // Drag just past the slop but well under half the panel, which must still snap closed.
        val shortDrag = maxOf(panelW * 0.25f, android.view.ViewConfiguration.get(a).scaledTouchSlop + panelW * 0.1f)
        assertTrue("short drag stays under half the panel", shortDrag < panelW * 0.5f)
        drag(tab, x0, x0 - shortDrag, tab.height / 2f); idle()
        assertTrue("short drag snaps closed", sb.state.isClosed)
    }

    @Test fun swipingTheOpenPanelRightClosesIt() {
        val a = menu()
        val sb = a.sidebar()
        sb.open(animated = false)
        val panel = sb.v("hubSidebarPanel")
        val x0 = sb.width - panel.width * 0.9f
        drag(sb, x0, x0 + panel.width * 0.7f, panel.top + panel.height * 0.5f); idle()
        assertTrue("swipe right closes the right-edge menu", sb.state.isClosed)
    }

    private fun View.v(tag: String): View = findViewWithTag(tag)

    @Test fun sidebarIconsLeadToSettingsWorkshopAndPlaceholders() {
        val a = menu()
        val sb = a.sidebar()
        for (k in listOf("research", "guild", "settings", "leaderboards", "mail")) assertNotNull(k, a.window.decorView.findViewWithTag<View>("sidebar:" + k))
        sb.open(animated = false)
        a.v("sidebar:settings").performClick(); idle()
        assertEquals(View.VISIBLE, a.v("settingsPanel").visibility)
        assertTrue(sb.state.isClosed)
        a.v("settingsClose").performClick()
        sb.open(animated = false)
        a.v("sidebar:research").performClick(); idle()
        assertEquals(View.VISIBLE, a.v("progressionPanel").visibility)
        assertEquals(com.toasteralley.emberwatch.core.BulkPanel.RESEARCH, (a.v("progressionPanel") as com.toasteralley.emberwatch.ui.ProgressionPanel).current)
        assertNull("no Workshop entry in the pull-out menu", a.window.decorView.findViewWithTag<View>("sidebar:workshop"))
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

    @Test fun hubStartsWithTitleAndShowsNoBonusCard() {
        save.selectedStage = 2
        save.ember = 12_500.0; save.diamonds = 77
        val a = menu()
        idle()
        assertEquals("Ember 12.5K", (a.v("hubEmber") as TextView).text.toString())
        assertEquals("Diamonds 77", (a.v("hubDiamonds") as TextView).text.toString())
        assertBonusRemoved(a)
        val home = a.v("homeBlock") as android.view.ViewGroup
        assertEquals("title is the first hub item", "title", home.getChildAt(0).tag)
        assertTrue(screenTop(a.v("title")) >= screenTop(a.v("gear")) + a.v("gear").height)
        val scroll = a.v("homeScroll")
        val spacer = a.v("homeSpacer")
        val slack = (scroll.height - home.height).coerceAtLeast(0)
        val expected = ((slack * 0.42f).toInt() - (16 * a.resources.displayMetrics.density).toInt()).coerceAtLeast(0)
        assertEquals("remaining hub content is lifted", expected, spacer.height)
        assertTrue(screenTop(a.v("title")) < screenTop(a.v("stageCard")))
        assertTrue(screenTop(a.v("stageCard")) < screenTop(a.v("battle")))
    }

    private fun assertBonusRemoved(a: MainMenuActivity) {
        fun walk(v: View) {
            val tag = v.tag as? String ?: ""
            assertFalse("removed bonus view: " + tag, tag.startsWith("hubBonus") || tag.startsWith("bonusSeg:") || tag.startsWith("bonusKey:"))
            if (v is TextView) {
                val text = v.text.toString()
                assertFalse("removed bonus label: " + text, text.equals("EMBER BONUS", ignoreCase = true) ||
                    text == "all sources multiplied")
            }
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(a.window.decorView)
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
        // Changing stages must not bring the removed card back.
        assertBonusRemoved(a)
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
        for (t in listOf("WORKSHOP", "ANCIENTS", "ENHANCEMENTS", "STORE")) assertNotNull(t, a.window.decorView.findViewWithTag<View>("nav:" + t))
        assertNotNull(a.window.decorView.findViewWithTag<View>("sidebar:research"))
        assertNotNull(a.v("gear"))
    }

    private fun screenTop(v: View): Int {
        val loc = IntArray(2); v.getLocationOnScreen(loc); return loc[1]
    }

    @Test fun sidebarHasGuildAlongsideMailLeaderboardsAndSettings() {
        val a = menu()
        for (k in listOf("guild", "mail", "leaderboards", "settings")) assertNotNull(k, a.window.decorView.findViewWithTag<View>("sidebar:" + k))
        val panel = a.v("hubSidebarPanel") as android.view.ViewGroup
        val order = (0 until panel.childCount).mapNotNull { panel.getChildAt(it).tag as? String }.filter { it.startsWith("sidebar:") }
        assertEquals(listOf("sidebar:research", "sidebar:guild", "sidebar:mail", "sidebar:leaderboards", "sidebar:settings"), order)
    }

    @Test fun tappingGuildOpensTheGuildNoticePanel() {
        val a = menu()
        val sb = a.sidebar()
        sb.open(animated = false)
        a.v("sidebar:guild").performClick(); idle()
        assertEquals(View.VISIBLE, a.v("hubNoticePanel").visibility)
        assertEquals("Guild", (a.v("hubNoticeTitle") as TextView).text.toString())
        assertTrue(sb.state.isClosed)
        a.v("hubNoticeClose").performClick()
        assertEquals(View.GONE, a.v("hubNoticePanel").visibility)
    }

    @Test fun menuTabAndPopOutIconsSitNearTheTopOnTheRightEdge() {
        val a = menu()
        val sb = a.sidebar()
        sb.open(animated = false)
        val h = sb.height
        val tab = a.v("hubSidebarTab")
        val panel = a.v("hubSidebarPanel")
        assertTrue("tab in the upper part of the screen", screenTop(tab) + tab.height < h / 2)
        assertTrue("icons start in the upper part", screenTop(panel) < h / 3)
        // The tiles now sit underneath the 96 dp arrow tab, so the slim strip reaches a little past 70% of the height;
        // it still ends well above the bottom bar.
        val nav = a.v("navRow")
        assertTrue("compact icon strip ends above the bottom bar", screenTop(panel) + panel.height <= screenTop(nav))
        assertTrue("compact icon strip stays clear of the lower part of the screen", screenTop(panel) + panel.height <= h * 0.85f)
        // below the top currency / gear row
        val gear = a.v("gear")
        assertTrue("below the gear row", screenTop(tab) >= screenTop(gear) + gear.height)
        // right edge
        val loc = IntArray(2); tab.getLocationOnScreen(loc)
        assertTrue("tab hugs the right edge", loc[0] + tab.width >= sb.width - 2)
        val pl = IntArray(2); panel.getLocationOnScreen(pl)
        // The pop-out tiles sit directly underneath the arrow tab, hugging the right wall of the screen.
        assertTrue("tiles hug the right wall", pl[0] + panel.translationX + panel.width >= sb.width - 2)
        assertTrue("tiles start below the arrow tab", screenTop(panel) >= screenTop(tab) + tab.height)
        // pop-out icons only: the icon column itself draws no drawer box
        assertEquals(null, panel.background)
        // closed: icons hidden
        sb.close(animated = false)
        assertEquals(View.INVISIBLE, panel.visibility)
    }

    @Test fun menuButtonSitsBelowTheTopRowAndTheCompactTilesStackSnuglyBelowIt() {
        val a = menu()
        val sb = a.sidebar()
        sb.open(animated = false)
        idle()
        val d = a.resources.displayMetrics.density
        fun rect(v: View) = android.graphics.Rect().also { r -> val l = IntArray(2); v.getLocationOnScreen(l); r.set(l[0], l[1], l[0] + v.width, l[1] + v.height) }
        val tab = a.v("hubSidebarTab")
        val stage = rect(a.v("stageCard"))
        val gear = rect(a.v("gear"))
        val t = rect(tab)
        // Anchored to the fixed top row, independently of hub content and scrolling.
        assertEquals("button sits 32 dp below the gear row", gear.bottom + (32 * d).toInt(), t.top)
        assertTrue("button never overlaps the stage card horizontally", t.left > stage.right)
        // Compact button: about 25% smaller than the 48 dp stage selector arrows, and twice as wide as the old 18 dp strip.
        val arrow = a.v("stageUp")
        assertEquals("stage arrow is 48 dp", (48 * d).toInt(), arrow.height)
        assertTrue("button height ~36 dp (" + tab.height + ")", kotlin.math.abs(tab.height - 36 * d) <= 1.5f)
        assertTrue("button width ~36 dp (" + tab.width + ")", kotlin.math.abs(tab.width - 36 * d) <= 1.5f)
        val screenW = a.resources.displayMetrics.widthPixels
        assertTrue("button flush against the right wall", t.right >= screenW - 1)
        // Tiles: directly under the button with a tight 3-4 dp gap, 2-3 dp apart, shorter, flush right.
        val tiles = listOf("research", "guild", "mail", "leaderboards", "settings").map { rect(a.v("sidebar:" + it)) }
        val under = tiles[0].top - t.bottom
        assertTrue("Research sits 3-4 dp under the button (" + under + "px)", under >= (3 * d).toInt() - 1 && under <= (4 * d).toInt() + 1)
        for (i in 1 until tiles.size) {
            val gap = tiles[i].top - tiles[i - 1].bottom
            assertTrue("gap before tile " + i + " is 2-3 dp (" + gap + "px)", gap >= (2 * d).toInt() - 1 && gap <= (3 * d).toInt() + 1)
        }
        for ((i, r) in tiles.withIndex()) {
            assertTrue("tile " + i + " flush right", r.right >= screenW - 1)
            assertTrue("tile " + i + " is shorter, ~44-46 dp (" + r.height() + "px)", r.height() <= (47 * d).toInt())
            for (h in listOf("title", "stageCard", "battle")) {
                val hr = rect(a.v(h))
                val sep = r.left >= hr.right || r.top >= hr.bottom || r.bottom <= hr.top
                if (h != "title") assertTrue("tile " + i + " does not overlap " + h, sep)
            }
        }
        val battle = rect(a.v("battle"))
        assertTrue("tile column ends above Battle (last bottom " + tiles.last().bottom + ", battle top " + battle.top + ")", tiles.last().bottom < battle.top)
    }

    @Test fun pullOutMenuIsCompactAndDoesNotCoverTheWholeScreen() {
        val a = menu()
        val sb = a.sidebar()
        sb.open(animated = false)
        val panel = a.v("hubSidebarPanel")
        assertTrue("icon strip is narrow", panel.width < sb.width / 2)
        assertTrue("icon strip is short, not full screen", panel.height < sb.height / 2)
        val scrim = a.v("hubSidebarScrim")
        assertEquals(View.VISIBLE, scrim.visibility)
    }

    @Test fun menuTabIsAGenerousSingleTapTargetThatTogglesOpenAndClosed() {
        val a = menu()
        val sb = a.sidebar()
        val tab = a.v("hubSidebarTab")
        val d = a.resources.displayMetrics.density
        assertTrue("tab touch width >= 36dp", tab.width >= 36 * d)
        assertTrue("tab touch height >= 36dp", tab.height >= 36 * d)
        assertTrue(tab.hasOnClickListeners())
        fun touch(action: Int, x: Float, y: Float) {
            val now = android.os.SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(now, now, action, x, y, 0)
            tab.dispatchTouchEvent(e); e.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, 6f, tab.height / 2f); touch(MotionEvent.ACTION_UP, 6f, tab.height / 2f); idle()
        assertTrue("single tap opens", sb.state.isOpen)
        touch(MotionEvent.ACTION_DOWN, tab.width / 2f, tab.height / 2f)
        touch(MotionEvent.ACTION_MOVE, tab.width / 2f + 1f, tab.height / 2f + 60f)
        touch(MotionEvent.ACTION_UP, tab.width / 2f + 1f, tab.height / 2f + 60f); idle()
        assertTrue("tap with wobble closes", sb.state.isClosed)
        tab.performClick(); idle()
        assertTrue("click opens", sb.state.isOpen)
        tab.performClick(); idle()
        assertTrue("click closes", sb.state.isClosed)
    }
}
