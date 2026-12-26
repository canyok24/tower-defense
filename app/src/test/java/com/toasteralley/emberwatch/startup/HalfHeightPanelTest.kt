package com.toasteralley.emberwatch.startup

import com.toasteralley.emberwatch.core.WorkshopUnlocks
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.UltimateLoadout
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.game.GameView
import com.toasteralley.emberwatch.ui.WorkshopGridUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** 1.3.55: the in-run Assault / Shield / Ledger panel is half the screen height, scrolls, and uses tight 48 dp cells. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class HalfHeightPanelTest {
    private val W = 1080; private val H = 2400
    private lateinit var engine: GameEngine
    private lateinit var view: GameView
    private val density get() = view.resources.displayMetrics.density

    private fun layout() = ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
        ReflectionHelpers.ClassParameter.from(Int::class.java, W), ReflectionHelpers.ClassParameter.from(Int::class.java, H))

    @Before fun setUp() {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; bestWave = 100_000; stageBestWave[5] = 20_000; WorkshopUnlocks.unlockAll(this) })   // all tiles unlocked: the full grids
        engine = GameEngine(EmberwatchApp.instance.save, UltimateLoadout.NONE, 1.0, seed = 3, godMode = true)
        view = GameView(ApplicationProvider.getApplicationContext(), engine)
        layout()
    }

    @Test fun expandedPanelIsHalfTheScreenHeight() {
        assertEquals(0.5f, GameView.PANEL_HEIGHT_FRACTION, 0f)
        val p = view.panelRect()
        assertEquals("panel is half the screen", H * 0.5f, p.height(), 1.5f)
        assertEquals("panel sits on the bottom edge", H.toFloat(), p.bottom, 0.5f)
    }

    @Test fun battlefieldTowerAndBossBarGapStayAboveThePanel() {
        // Tower lock: the expanded panel overlays the battlefield; the playfield always ends at the collapsed strip top.
        val fieldBottom = view.fieldBoundsPx().second
        val hudBottom = 64f * density
        assertTrue("battlefield keeps the upper half minus the HUD", fieldBottom - hudBottom >= H * 0.5f - hudBottom - 1f)
        val ringBottom = hudBottom + (engine.towerY + GameEngine.TOWER_RADIUS) * W
        assertTrue("room under the tower ring for the boss bar", fieldBottom - ringBottom >= 14f * density)
    }

    @Test fun cellsAreAtLeast48dpWithTightGaps() {
        val c0 = view.visibleCellRect(0); val c1 = view.visibleCellRect(1); val c3 = view.visibleCellRect(3)
        assertTrue("cell height >= 48dp", c0.height() >= 48f * density - 0.5f)
        assertTrue("tight horizontal gap (<= 3dp)", c1.left - c0.right <= 3f * density + 0.5f)
        assertTrue("tight vertical gap (<= 3dp)", c3.top - c0.bottom <= 3f * density + 0.5f)
        assertTrue("first row fully inside the window (top inset)", c0.top > view.gridViewRect().top)
    }

    @Test fun scrollingToTheBottomShowsTheLastRowUnclipped() {
        for (t in WorkshopTab.entries) {
            val tabs = ReflectionHelpers.getField<List<android.graphics.RectF>>(view, "tabBtns")
            ReflectionHelpers.setField(view, "tab", t)
            layout()
            val g = view.gridViewRect()
            val ups = Upgrade.ofTab(t)
            if (view.maxScrollPx() > 0f) {
                ReflectionHelpers.setField(view, "scrollY", view.maxScrollPx())
                val last = view.visibleCellRect(ups.lastIndex)
                assertTrue("$t: last cell bottom inside window", last.bottom < g.bottom)
                assertTrue("$t: last cell top inside window", last.top >= g.top)
            } else {
                val last = view.visibleCellRect(ups.lastIndex)
                assertTrue("$t fits, last cell visible", last.bottom <= g.bottom)
            }
            assertTrue(tabs.isNotEmpty())
        }
    }

    @Test fun collapsedPanelStaysShort() {
        engine.save.runPanelCollapsed = true
        layout()
        assertTrue(view.panelRect().height() < H * 0.1f)
    }

    @Test fun workshopGridSpacingIsTighter() {
        assertTrue(WorkshopGridUi.GRID_GAP_DP < 7)
        assertTrue("tiles stay >= 48dp", WorkshopGridUi.TILE_MIN_H_DP >= 48)
    }
}
