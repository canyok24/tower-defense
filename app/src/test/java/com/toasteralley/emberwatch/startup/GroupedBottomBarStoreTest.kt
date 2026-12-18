package com.toasteralley.emberwatch.startup

import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ProgressionBar
import com.toasteralley.emberwatch.ui.ProgressionPanel
import com.toasteralley.emberwatch.ui.StoreActivity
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

/** Grouped main-menu bottom bar (Workshop / Ultimates / Emberforge / Store) and the Store > Promotions page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class GroupedBottomBarStoreTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }
    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing " + tag, it) }
    private fun tags(g: ViewGroup) = (0 until g.childCount).map { g.getChildAt(it).tag }

    @Test fun bottomBarHasFourTilesWorkshopUltimatesEmberforgeStore() {
        val a = menu()
        val row = a.v("navRow") as ViewGroup
        assertEquals(listOf("nav:WORKSHOP", "nav:ULTIMATES", "nav:ENHANCEMENTS", "nav:STORE"), tags(row))
        assertNull("Research Bay left the bottom bar", (a.v("navRow") as ViewGroup).findViewWithTag<View>("nav:RESEARCH"))
        assertNotNull("Research Bay is in the pull-out menu", a.window.decorView.findViewWithTag<View>("sidebar:research"))
        for (i in 0 until row.childCount) {
            val cell = row.getChildAt(i)
            assertTrue("tile has width", cell.width > 0)
            assertTrue("touch target", cell.height >= 48 * a.resources.displayMetrics.density - 1)
        }
        val labels = (0 until row.childCount).map { ((row.getChildAt(it) as ViewGroup).getChildAt(1) as TextView).text.toString() }
        assertEquals(listOf("WORKSHOP", "ULTIMATES", "EMBERFORGE", "STORE"), labels)
    }

    @Test fun workshopTileOpensTheWorkshopDirectlyWithoutATrayAndSwitcherMovesBetweenTheThreeTabs() {
        val a = menu()
        val panel = a.v("progressionPanel") as ProgressionPanel
        assertNull("no pop-up tray on the home screen", a.window.decorView.findViewWithTag<View>("workshopTray"))
        for (t in listOf("nav:ASSAULT", "nav:SHIELD", "nav:LEDGER")) assertNull("$t not on home", (a.v("navRow") as ViewGroup).findViewWithTag<View>(t))
        a.v("nav:WORKSHOP").performClick()
        assertEquals(View.VISIBLE, panel.visibility)
        assertEquals("defaults to Assault", BulkPanel.ASSAULT, panel.current)
        assertNull(a.window.decorView.findViewWithTag<View>("workshopTray"))
        val sw = a.v("workshopSwitch") as ViewGroup
        assertEquals(View.VISIBLE, sw.visibility)
        assertEquals(listOf("wsSwitch:ASSAULT", "wsSwitch:SHIELD", "wsSwitch:LEDGER"), tags(sw))
        // switcher sits below the scrolling grid, at the bottom of the Workshop panel
        val card = a.v("progressionCard") as ViewGroup
        assertTrue(card.indexOfChild(sw) > card.indexOfChild(a.v("progressionScroll")))
        val active = a.v("wsSwitch:ASSAULT") as TextView
        assertEquals(ProgressionPanel.WORKSHOP_SWITCH_ACTIVE, active.currentTextColor)
        a.v("wsSwitch:LEDGER").performClick()
        assertEquals(BulkPanel.LEDGER, panel.current)
        assertEquals(ProgressionPanel.WORKSHOP_SWITCH_ACTIVE, (a.v("wsSwitch:LEDGER") as TextView).currentTextColor)
        a.v("wsSwitch:SHIELD").performClick()
        assertEquals(BulkPanel.SHIELD, panel.current)
        a.v("progressionClose").performClick()
        a.v("nav:WORKSHOP").performClick()
        assertEquals("reopens the last viewed Workshop tab", BulkPanel.SHIELD, panel.current)
        a.v("progressionClose").performClick()
        a.v("nav:WORKSHOP").performClick()
        assertNull("still no tray", a.window.decorView.findViewWithTag<View>("workshopTray"))
    }

    @Test fun ultimatesAndEmberforgeOpenTheirOwnPanels() {
        val a = menu()
        val panel = a.v("progressionPanel") as ProgressionPanel
        a.v("nav:ULTIMATES").performClick()
        assertEquals(BulkPanel.ULTIMATES, panel.current)
        a.v("progressionClose").performClick()
        a.v("nav:ENHANCEMENTS").performClick()
        assertEquals(BulkPanel.ENHANCEMENTS, panel.current)
    }

    @Test fun storeTileOpensTheStoreWithPromotionsAtTheTop() {
        val a = menu()
        a.v("nav:STORE").performClick()
        val next: Intent = shadowOf(a).nextStartedActivity
        assertNotNull(next)
        assertEquals(StoreActivity::class.java.name, next.component!!.className)
        val s = Robolectric.buildActivity(StoreActivity::class.java).setup().get()
        val promo = s.v("promotionsSection")
        assertEquals("PROMOTIONS", (promo as TextView).text.toString())
        for (k in listOf("run_ember_cash_2", "run_ember_cash_5", "run_ember_cash_10")) {
            assertNotNull(s.window.decorView.findViewWithTag<View>("promo:" + k))
            s.v("promoPrice:" + k).performClick()
        }
        // existing Play Billing sections are still there, below Promotions
        val texts = mutableListOf<String>()
        fun walk(v: View) { if (v is TextView) texts += v.text.toString(); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(s.window.decorView)
        assertTrue(texts.indexOf("PROMOTIONS") < texts.indexOf("GEMS"))
        assertTrue(texts.contains("EMBER PACKS"))
    }
}

