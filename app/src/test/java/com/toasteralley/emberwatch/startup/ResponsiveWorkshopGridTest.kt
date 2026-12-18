package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ResponsiveTileGrid
import com.toasteralley.emberwatch.ui.WorkshopGridColumns
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Responsive Assault / Shield / Vault Workshop grids: 2 columns on a ~360 dp phone, more on wider windows. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class ResponsiveWorkshopGridTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    @Test fun columnHelperBreakpoints() {
        assertEquals(2, WorkshopGridColumns.PHONE_COLUMNS)
        assertEquals(2, WorkshopGridColumns.columnsFor(320f))
        assertEquals(2, WorkshopGridColumns.columnsFor(360f))
        assertEquals(2, WorkshopGridColumns.columnsFor(411f))
        assertEquals(3, WorkshopGridColumns.columnsFor(600f))
        assertEquals(4, WorkshopGridColumns.columnsFor(800f))
    }

    private fun firstRowCount(grid: View): Int = ((grid as ViewGroup).getChildAt(0) as ViewGroup).childCount

    private fun openTab(tab: NavTabName): Pair<MainMenuActivity, View> {
        val a = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        a.window.decorView.findViewWithTag<View>("nav:$tab").performClick()
        return a to a.window.decorView.findViewWithTag<View>("wsGrid")
    }

    @Test fun phoneWidthShowsTwoColumnsInAssaultShieldAndVault() {
        for (tab in listOf("ASSAULT", "SHIELD", "LEDGER")) {
            val (_, grid) = openTab(tab)
            assertTrue(grid is ResponsiveTileGrid)
            assertEquals("$tab columns", 2, (grid as ResponsiveTileGrid).columns)
            assertEquals("$tab first row", 2, firstRowCount(grid))
            // tiles in the first row sit side by side
            val row = (grid as ViewGroup).getChildAt(0) as ViewGroup
            assertEquals(row.getChildAt(0).top, row.getChildAt(1).top)
            if (grid.width > 0) assertTrue("$tab side by side: ${row.getChildAt(0).left},${row.getChildAt(1).left} w=${grid.width} rowW=${row.width} kids=${row.childCount}", row.getChildAt(1).left > row.getChildAt(0).left)
        }
    }

    @Test @Config(qualifiers = "w600dp-h960dp-xhdpi") fun mediumEmulatorWidthShowsThreeColumns() {
        val (_, grid) = openTab("ASSAULT")
        assertEquals(3, (grid as ResponsiveTileGrid).columns)
    }

    @Test @Config(qualifiers = "w800dp-h1280dp-xhdpi") fun wideEmulatorWidthShowsFourColumns() {
        val (_, grid) = openTab("SHIELD")
        assertEquals(4, (grid as ResponsiveTileGrid).columns)
        assertEquals(4, firstRowCount(grid))
        assertTrue(Upgrade.ofTab(WorkshopTab.SHIELD).isNotEmpty())
    }

    @Test fun resizingTheWindowReflowsTheGrid() {
        val (a, grid) = openTab("ASSAULT")
        assertEquals(2, (grid as ResponsiveTileGrid).columns)
        val d = a.resources.displayMetrics.density
        fun relayout(dp: Int) {
            val px = (dp * d).toInt()
            grid.measure(View.MeasureSpec.makeMeasureSpec(px, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(4000, View.MeasureSpec.AT_MOST))
            grid.layout(0, 0, px, grid.measuredHeight)
        }
        relayout(640); assertEquals(3, grid.columns)
        relayout(760); assertEquals(4, grid.columns)
        relayout(360); assertEquals(2, grid.columns)
    }
}
private typealias NavTabName = String

