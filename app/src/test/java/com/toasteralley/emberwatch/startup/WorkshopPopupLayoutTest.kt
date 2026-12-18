package com.toasteralley.emberwatch.startup

import android.view.View
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ProgressionPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Hub Workshop pop-up sits above the bottom bar (Workshop / Ultimates / Emberforge / Store stay visible) and is trimmed ~1 inch from the top. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class WorkshopPopupLayoutTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { ember = 1_000_000.0; bestWave = 500 }) }
    private val W = 1080; private val H = 2400
    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get().also { layout(it) }
    /** Lay the window out at 1080x2400 (Robolectric does not always size the decor view on its own). */
    private fun layout(a: MainMenuActivity) {
        val decor = a.window.decorView
        repeat(3) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, W, H)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
    }
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag(tag)
    private fun top(v: View): Int { val l = IntArray(2); v.getLocationOnScreen(l); return l[1] }

    @Test fun workshopCardEndsAboveTheBottomBarOnAllThreeTabs() {
        val a = menu()
        a.v("nav:WORKSHOP").performClick()
        val d = a.resources.displayMetrics.density
        for (tab in listOf(null, "wsSwitch:SHIELD", "wsSwitch:LEDGER", "wsSwitch:ASSAULT")) {
            if (tab != null) a.v(tab).performClick()
            layout(a)
            val bar = a.v("navBar")
            val panel = a.v("progressionPanel")
            val card = a.v("progressionCard")
            val sw = a.v("workshopSwitch")
            assertTrue("pop-up host ends at or above the bottom bar ($tab)", top(panel) + panel.height <= top(bar))
            assertTrue("card ends above the bottom bar ($tab)", top(card) + card.height <= top(bar))
            assertTrue("Assault / Shield / Vault switcher is above the bottom bar ($tab)", top(sw) + sw.height <= top(bar))
            for (t in listOf("nav:WORKSHOP", "nav:ULTIMATES", "nav:ENHANCEMENTS", "nav:STORE")) {
                val cell = a.v(t)
                assertEquals("$t visible", View.VISIBLE, cell.visibility)
                assertTrue("$t below the card", top(cell) >= top(card) + card.height)
            }
            // Card top sits 132 dp from the top of the screen (about 1 inch on a phone).
            val expectTop = (ProgressionPanel.HUB_WORKSHOP_TOP_MARGIN_DP * d).toInt()
            assertEquals("card top trimmed ($tab)", expectTop.toFloat(), top(card).toFloat(), d + 1f)
            // Header + tile grid moved up 56 dp (750 -> 582 px) to fill the gap under the card top: tight 10 dp padding only.
            assertEquals("tile grid raised ($tab)", 582f, top(a.v("wsGrid")).toFloat(), 0.5f)
            assertTrue("no empty gap above the tile grid ($tab)", top(a.v("wsGrid")) - top(card) < 70 * d)
        }
    }

    @Test fun ultimatesAndEmberforgePopupsAlsoEndAboveTheBottomBar() {
        val a = menu()
        for (t in listOf("nav:ULTIMATES", "nav:ENHANCEMENTS")) {
            a.v(t).performClick(); layout(a)
            val bar = a.v("navBar"); val card = a.v("progressionCard")
            assertTrue("$t card ends above the bottom bar", top(card) + card.height <= top(bar))
            a.v("progressionClose").performClick()
        }
    }

    @Test fun bottomBarTilesStillWorkWhileTheWorkshopIsOpen() {
        val a = menu()
        val panel = a.v("progressionPanel") as ProgressionPanel
        a.v("nav:WORKSHOP").performClick()
        a.v("nav:ULTIMATES").performClick()
        assertEquals(com.toasteralley.emberwatch.core.BulkPanel.ULTIMATES, panel.current)
    }
}

