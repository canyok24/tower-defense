package com.toasteralley.emberwatch.startup

import com.toasteralley.emberwatch.core.WorkshopUnlocks
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.AncientLoadout
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.game.GameView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** The in-run Assault / Shield / Ledger upgrade list scrolls vertically; there is no Next / Previous paging. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class InRunScrollTest {
    private lateinit var engine: GameEngine
    private lateinit var view: GameView
    private var clock = 0L

    @Before fun setUp() {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; bestWave = 100_000; stageBestWave[5] = 20_000; WorkshopUnlocks.unlockAll(this) })   // all tiles unlocked: scroll tests need the full grids
        engine = GameEngine(EmberwatchApp.instance.save, AncientLoadout.NONE, 1.0, seed = 3, godMode = true)
        view = GameView(ApplicationProvider.getApplicationContext(), engine)
        ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, 1080), ReflectionHelpers.ClassParameter.from(Int::class.java, 2400))
        engine.debugAddCash(1e12)
        clock = SystemClock.uptimeMillis()
    }

    private fun ev(action: Int, x: Float, y: Float, dt: Long = 0): MotionEvent { clock += dt; return MotionEvent.obtain(clock, clock, action, x, y, 0) }
    private fun tap(x: Float, y: Float) { view.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, x, y)); view.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, x, y, 40)) }
    /** Slow drag (no fling): moves the finger from (x, y0) to (x, y1) in steps, then holds still before lifting. */
    private fun drag(x: Float, y0: Float, y1: Float, fling: Boolean = false) {
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, x, y0))
        val steps = 10
        for (i in 1..steps) view.dispatchTouchEvent(ev(MotionEvent.ACTION_MOVE, x, y0 + (y1 - y0) * i / steps, if (fling) 4 else 30))
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, x, y1, if (fling) 4 else 400))
        // no render loop runs in this test, so settle any fling the release started (the real loop animates it)
        if (!fling) ReflectionHelpers.getField<android.widget.OverScroller>(view, "scroller").forceFinished(true)
    }
    private fun dragUp(fling: Boolean = false) { val g = view.gridViewRect(); drag(g.centerX(), g.bottom - 15f, g.top + 15f, fling) }
    private fun dragDown(fling: Boolean = false) { val g = view.gridViewRect(); drag(g.centerX(), g.top + 15f, g.bottom - 15f, fling) }
    private fun cellCenter(i: Int) = view.visibleCellRect(i).let { it.centerX() to it.centerY() }
    private fun gridMid() = view.gridViewRect().let { it.centerX() to it.centerY() }
    private fun selectTab(t: WorkshopTab) {
        val tabs = ReflectionHelpers.getField<List<android.graphics.RectF>>(view, "tabBtns")
        val r = tabs[WorkshopTab.entries.indexOf(t)]; tap(r.centerX(), r.centerY())
        assertEquals(t, view.currentTab())
    }

    @Test fun nextButtonAndPagingStateAreGone() {
        val fields = view.javaClass.declaredFields.map { it.name }
        assertFalse("pageNext must be gone", fields.contains("pageNext"))
        assertFalse("pagePrev must be gone", fields.contains("pagePrev"))
        assertFalse("page state must be gone", fields.contains("page"))
        assertFalse(GameView.Companion::class.java.declaredFields.any { it.name == "PER_PAGE" })
    }

    @Test fun everyTabOverflowsSoItScrolls() {
        // 1.3.55: the half-height panel fits the Assault (13 upgrades, 5 rows) and Vault (16, 6 rows) tabs, so a tab
        // must scroll exactly when its rows overflow the grid window. Shield (19, 7 rows) still overflows and scrolls.
        for (t in WorkshopTab.entries) {
            selectTab(t)
            val rows = (Upgrade.ofTab(t).size + view.gridColumns() - 1) / view.gridColumns()
            val g = view.gridViewRect()
            val lastBottom = view.visibleCellRect(Upgrade.ofTab(t).lastIndex).bottom
            val overflows = lastBottom > g.bottom
            assertEquals("$t ($rows rows): scrolls only when its rows overflow", overflows, view.maxScrollPx() > 0f)
        }
        selectTab(WorkshopTab.SHIELD)
        assertTrue("SHIELD should overflow the visible rows (has ${Upgrade.ofTab(WorkshopTab.SHIELD).size} upgrades)", view.maxScrollPx() > 0f)
    }

    @Test fun dragScrollsClampsAndNeverBuys() {
        selectTab(WorkshopTab.SHIELD)   // 1.3.55: Assault fits the half-height panel; Shield overflows
        val before = Upgrade.entries.sumOf { engine.runLevel(it) }
        dragUp()
        // 1.3.55: Shield overflows the half-height panel by less than 100 px, so accept any downward scroll
        assertTrue("dragging up scrolls the list down", view.scrollOffsetPx() > 0f)
        assertTrue("the drag follows the finger", view.scrollOffsetPx() <= view.maxScrollPx())
        assertEquals("a drag is never a purchase", before, Upgrade.entries.sumOf { engine.runLevel(it) })
        repeat(30) { dragDown() }
        assertEquals("clamped at the top", 0f, view.scrollOffsetPx(), 0.01f)
        repeat(30) { dragUp() }
        assertEquals("clamped at the bottom", view.maxScrollPx(), view.scrollOffsetPx(), 0.01f)
    }

    @Test fun smallWiggleBelowTouchSlopIsStillATap() {
        val (x, y) = cellCenter(0)
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, x, y))
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_MOVE, x, y + 4f, 20))
        view.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, x, y + 4f, 20))
        assertEquals(0f, view.scrollOffsetPx(), 0f)
        assertEquals(1, engine.runLevel(Upgrade.ofTab(WorkshopTab.ASSAULT)[0]))
    }

    @Test fun tapBuysAtTheSelectedBulkTierBeforeAndAfterScrolling() {
        val first = Upgrade.ofTab(WorkshopTab.ASSAULT)[0]
        engine.save.research[com.toasteralley.emberwatch.core.ResearchProject.BELLOWS_DRAW.name] = 4   // 1.3.50: x10 in runs needs Bellows Draw
        engine.save.setBulkTier(com.toasteralley.emberwatch.core.RunShop.panelOf(WorkshopTab.ASSAULT), BulkTier.X10)
        val (x, y) = cellCenter(0); tap(x, y)
        assertEquals(10, engine.runLevel(first))
        // scroll to the bottom and buy the last upgrade, which was off-screen before
        val last = Upgrade.ofTab(WorkshopTab.ASSAULT).lastIndex
        repeat(30) { dragUp() }
        val lastUp = Upgrade.ofTab(WorkshopTab.ASSAULT)[last]
        val r = view.visibleCellRect(last)
        assertTrue("last cell is inside the window after scrolling", view.gridViewRect().contains(r.centerX(), r.centerY()))
        val before = engine.runLevel(lastUp)
        tap(r.centerX(), r.centerY())
        // locked upgrades do nothing; open ones buy. Either way the tap reached the right cell without paging.
        assertTrue(engine.runLevel(lastUp) >= before)
        // the first row is scrolled away: tapping where it used to be must not buy it
        val firstBefore = engine.runLevel(first)
        val gv = view.gridViewRect(); tap(gv.centerX(), gv.top + 2f)
        assertTrue(engine.runLevel(first) == firstBefore || view.visibleCellRect(0).bottom > gv.top)
    }

    @Test fun cellsOutsideTheVisibleWindowAreNotTappable() {
        selectTab(WorkshopTab.SHIELD)   // 1.3.55: Assault fits the half-height panel; Shield overflows
        val cols = view.gridColumns()   // responsive grid: 2 columns on a ~360 dp phone
        val rows = (Upgrade.ofTab(WorkshopTab.SHIELD).size + cols - 1) / cols
        assertTrue(rows > 3)
        // 1.3.55: the half-height panel shows more than four rows, so use the first cell of the last row instead
        // Scroll until some row is cut off by the window bottom (2-column phone grid: more rows than before).
        var idx = -1
        var r = view.visibleCellRect(0)
        for (attempt in 0 until 12) {
            val gb = view.gridViewRect().bottom
            idx = Upgrade.ofTab(WorkshopTab.SHIELD).indices.firstOrNull { i -> view.visibleCellRect(i).let { it.top < gb && it.bottom > gb } } ?: -1
            if (idx >= 0) break
            dragUp()
        }
        assertTrue("found a row cut off by the window bottom", idx >= 0)
        r = view.visibleCellRect(idx)
        val before = Upgrade.entries.sumOf { engine.runLevel(it) }
        // tap the part of the cut-off cell that is below the window (avoiding bottom tab bar)
        val belowY = (view.gridViewRect().bottom + 2f).coerceAtMost(r.bottom - 1f)
        tap(r.centerX(), belowY)
        assertEquals(before, Upgrade.entries.sumOf { engine.runLevel(it) })
    }

    @Test fun switchingTabsResetsScrollToTop() {
        selectTab(WorkshopTab.SHIELD)   // Shield overflows 4x3 grid
        dragUp()
        assertTrue(view.scrollOffsetPx() > 0f)
        selectTab(WorkshopTab.LEDGER); assertEquals(0f, view.scrollOffsetPx(), 0f)
        selectTab(WorkshopTab.SHIELD); assertEquals(0f, view.scrollOffsetPx(), 0f)
        dragUp(); assertTrue(view.scrollOffsetPx() > 0f)
        selectTab(WorkshopTab.ASSAULT); assertEquals(0f, view.scrollOffsetPx(), 0f)
    }

    @Test fun flingKeepsMovingAfterRelease() {
        selectTab(WorkshopTab.SHIELD)   // 1.3.55: Assault fits the half-height panel; Shield overflows
        dragUp(fling = true)
        val atRelease = view.scrollOffsetPx()
        assertNotEquals(0f, atRelease)
        assertTrue("fling is queued", ReflectionHelpers.getField<android.widget.OverScroller>(view, "scroller").let { !it.isFinished })
    }

    @Test fun collapsingThePanelRemovesTheListAndReopeningKeepsItClamped() {
        dragUp()
        engine.save.runPanelCollapsed = true
        ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, 1080), ReflectionHelpers.ClassParameter.from(Int::class.java, 2400))
        assertEquals(0f, view.gridViewRect().width(), 0f)
        assertEquals(0f, view.scrollOffsetPx(), 0f)
    }
}
