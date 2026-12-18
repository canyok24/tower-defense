package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.core.Ultimates
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ProgressionPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** 1.3.68 Ultimates tab: locked Ultimates show their name only inside the unlock tile (no heading above, no "(locked)"), and the unlock button shows the Mithril price. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class UltimatesLockedTilesTest {
    private val save get() = EmberwatchApp.instance.save

    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; stageBestWave[5] = 20_000; mithril = 10_000_000L }) }

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }
    private fun android.app.Activity.panel() = v("progressionPanel") as ProgressionPanel

    private fun View.all(): List<View> {
        val out = mutableListOf<View>()
        fun walk(v: View) { out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return out
    }
    private fun View.texts(): List<String> = all().filterIsInstance<TextView>().map { it.text.toString() }
    private fun View.buttons(): List<Button> = all().filterIsInstance<Button>()

    @Test(timeout = 120_000) fun lockedUltimatesShowNameOnlyInsideTileWithoutLockedText() {
        val a = menu(); a.v("nav:ULTIMATES").performClick()
        val p = a.panel()
        val texts = p.texts()
        assertFalse("no (locked) text anywhere in the Ultimates tab", texts.any { it.contains("(locked)", ignoreCase = true) })
        assertFalse(p.all().any { (it.tag as? String)?.contains("(locked)") == true })
        for (u in Ultimate.active) {
            assertFalse("no heading above locked ${u.label}", texts.any { it == u.label.uppercase() })
            val tile = a.v(u.label)
            assertTrue("${u.label} name is inside its unlock tile", tile.texts().any { it == u.label })
            val price = Ultimate.UNLOCK_COSTS[0]   // next unlock price by slot order, the same on every locked tile
            assertEquals("${u.label} unlock button shows the Mithril price", "$price Mithril", tile.buttons().single().text.toString())
        }
    }

    @Test(timeout = 120_000) fun unlockedUltimatesKeepHeadingAboveStatTilesAndLockedOnesDoNot() {
        val first = Ultimate.active[0]; val second = Ultimate.active[1]
        Ultimates.unlock(save, first)
        val a = menu(); a.v("nav:ULTIMATES").performClick()
        val texts = a.panel().texts()
        assertTrue("unlocked ${first.label} keeps its heading", texts.any { it == first.label.uppercase() })
        for (u in Ultimate.active.drop(1)) assertFalse("no heading above locked ${u.label}", texts.any { it == u.label.uppercase() })
        assertFalse(texts.any { it.contains("(locked)", ignoreCase = true) })
        // after the first unlock, every remaining locked tile is priced as the 2nd slot
        assertEquals("${"%,d".format(Ultimate.UNLOCK_COSTS[1])} Mithril", a.v(second.label).buttons().single().text.toString())
    }

    @Test(timeout = 120_000) fun unownedPlusRowsShowMithrilPriceWithoutLockedText() {
        for (u in Ultimate.active) Ultimates.unlock(save, u)
        val a = menu(); a.v("nav:ULTIMATES").performClick()
        val texts = a.panel().texts()
        assertFalse(texts.any { it.contains("(locked)", ignoreCase = true) })
        for (u in Ultimate.active) assertTrue(texts.any { it == u.label.uppercase() })
        assertEquals("${Ultimate.PLUS_COSTS[0]} Mithril", a.v(Ultimate.active.first().plusLabel).buttons().single().text.toString())
    }
}
