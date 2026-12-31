package com.toasteralley.emberwatch.startup

import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.AncientLoadout
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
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

/** HUD Layout 02 (1.3.92): translucent slide-up drawer with 4-across cards, flush tower above pedestal, and permanent bottom tabs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class HalfHeightPanelTest {
    private val W = 1080; private val H = 2400
    private lateinit var engine: GameEngine
    private lateinit var view: GameView
    private var density = 3f

    @Before fun setUp() {
        val save = SaveData().apply {
            runPanelCollapsed = false
            for (u in Upgrade.entries) workshopEmberUnlocks += u.saveKey
        }
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", save)
        engine = GameEngine(save, AncientLoadout.NONE, 1.0, seed = 3, godMode = true)
        view = GameView(ApplicationProvider.getApplicationContext(), engine)
        density = view.resources.displayMetrics.density
        layout()
    }

    private fun layout() = ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
        ReflectionHelpers.ClassParameter.from(Int::class.java, W), ReflectionHelpers.ClassParameter.from(Int::class.java, H))

    @Test fun expandedPanelIsHalfTheScreenHeight() {
        val h = view.panelRect().height()
        assertTrue("expanded HUD Layout 02 drawer is ~45-52% of screen height (got $h)", h in H * 0.42f..H * 0.55f)
    }

    @Test fun battlefieldTowerAndBossBarGapStayAboveThePanel() {
        val (fieldTop, fieldBottom) = view.fieldBoundsPx()
        val ringBottom = fieldTop + (engine.towerY + GameEngine.TOWER_RADIUS) * W.toFloat()
        assertTrue("tower ring stays flush above the collapsed pedestal", fieldBottom - ringBottom >= 0f)
    }

    @Test fun cellsAreAtLeast48dpWithTightGaps() {
        assertEquals("HUD Layout 02 uses 4 columns across", 4, view.gridColumns())
        val c0 = view.visibleCellRect(0); val c1 = view.visibleCellRect(1); val c4 = view.visibleCellRect(4)
        assertTrue("cell height >= 48dp", c0.height() >= 48f * density - 0.5f)
        assertTrue("clean horizontal gap (<= 6dp)", c1.left - c0.right <= 6f * density + 0.5f)
        assertTrue("clean vertical gap (<= 6dp)", c4.top - c0.bottom <= 6f * density + 0.5f)
        assertTrue("first row fully inside the window (top inset)", c0.top > view.gridViewRect().top)
    }

    @Test fun scrollingToTheBottomShowsTheLastRowUnclipped() {
        for (t in WorkshopTab.entries) {
            val tabs = ReflectionHelpers.getField<List<RectF>>(view, "tabBtns")
            ReflectionHelpers.setField(view, "tab", t)
            layout()
            val g = view.gridViewRect()
            val ups = view.visibleTabUpgrades()
            if (view.maxScrollPx() > 0f) {
                ReflectionHelpers.setField(view, "scrollY", view.maxScrollPx())
                val last = view.visibleCellRect(ups.lastIndex)
                assertTrue("$t: last cell bottom inside window", last.bottom <= g.bottom)
                assertTrue("$t: last cell top inside window", last.top >= g.top)
            } else if (ups.isNotEmpty()) {
                val last = view.visibleCellRect(ups.lastIndex)
                assertTrue("$t fits, last cell visible", last.bottom <= g.bottom)
            }
            assertEquals(4, tabs.size)
        }
    }

    @Test fun collapsedPanelStaysShort() {
        engine.save.runPanelCollapsed = true
        layout()
        assertTrue("collapsed pedestal + health rail + tabs stays under 20% of screen height", view.panelRect().height() < H * 0.20f)
    }

    @Test fun workshopGridSpacingIsTighter() {
        assertTrue(WorkshopGridUi.GRID_GAP_DP < 7)
        assertTrue("tiles stay >= 48dp", WorkshopGridUi.TILE_MIN_H_DP >= 48)
    }
}
