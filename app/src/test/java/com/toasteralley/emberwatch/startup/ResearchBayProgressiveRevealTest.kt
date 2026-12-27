package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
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
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

/** Research Bay shows every unlocked bay plus ONLY the single next locked bay; prices are Diamonds only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class ResearchBayProgressiveRevealTest {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    @Before fun freshSave() { ReflectionHelpers.setField(app, "save", SaveData().apply { diamonds = 200_000; ember = 1e12; stageBestWave[1] = 100 }) }

    private fun open(): MainMenuActivity {
        val a = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        a.window.decorView.findViewWithTag<View>("nav:RESEARCH")!!.performClick()
        return a
    }
    private fun MainMenuActivity.tag(t: String): View? = window.decorView.findViewWithTag<View>(t)
    private fun View.texts(): String {
        val sb = StringBuilder()
        fun walk(v: View) { if (v is TextView) sb.append(v.text).append('\n'); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return sb.toString()
    }
    private fun checkReveal(a: MainMenuActivity, unlocked: Int, price: String?) {
        for (i in 0 until unlocked) assertNotNull("Bay ${i + 1} open", a.tag("bay:$i"))
        for (i in 0 until ResearchBay.MAX_SLOTS) {
            if (i > unlocked || (i == unlocked && price == null)) assertNull("Bay ${i + 1} hidden", a.tag("bay:$i"))
        }
        if (price != null) {
            val btn = a.tag("bayUnlock:$unlocked")
            assertNotNull("Bay ${unlocked + 1} locked unlock button", btn)
            assertEquals(price, (btn as TextView).text.toString())
            assertTrue(a.window.decorView.texts().contains("Bay ${unlocked + 1} (locked)"))
        }
        val all = a.window.decorView.texts()
        assertFalse("no dollar amounts", all.contains("\$"))
        assertFalse("no Slot wording", all.contains("Slot"))
    }

    @Test(timeout = 60_000) fun freshSaveShowsFourFreeBaysAndOnlyLockedBay5() {
        assertEquals(4, ResearchBay(save).slotsUnlocked)
        checkReveal(open(), 4, "7,500 Diamonds")
    }

    @Test(timeout = 60_000) fun unlockingBay5RevealsLockedBay6Only() {
        val a = open()
        a.tag("bayUnlock:4")!!.performClick()
        assertEquals(5, ResearchBay(save).slotsUnlocked)
        assertEquals(200_000L - 7_500L, save.diamonds)
        a.window.decorView.findViewWithTag<View>("nav:RESEARCH")?.let { }
        checkReveal(a, 5, "22,500 Diamonds")
    }

    @Test(timeout = 60_000) fun unlockingBay6RevealsLockedBay7() {
        ResearchBay(save).apply { unlockNextSlot(); unlockNextSlot() }
        assertEquals(6, ResearchBay(save).slotsUnlocked)
        val a = open()
        checkReveal(a, 6, "75,000 Diamonds")
        a.tag("bayUnlock:6")!!.performClick()
        assertEquals(7, ResearchBay(save).slotsUnlocked)
        checkReveal(a, 7, null)
    }

    @Test(timeout = 60_000) fun choosingAnotherLineInABusyBayIsBlockedAndKeepsTheTimer() {
        val bay = ResearchBay(save)
        val first = ResearchProject.STARTING_CASH
        assertEquals(ResearchBay.StartResult.Ok, bay.start(first, bypass = true, slot = 0))
        val before = save.activeResearch.single { it.slot == 0 }
        val a = open()
        a.tag("bay:0")!!.performClick()
        val other = ResearchProject.entries.first { !it.isRetired && it != first && bay.gateOpen(it, false) && !bay.isActive(it) }
        val tile = a.window.decorView.findViewWithTag<View>(other.label)
        assertNotNull("picker tile ${other.label}", tile)
        tile!!.performClick()
        val after = save.activeResearch.filter { it.slot == 0 }
        assertEquals(1, after.size)
        assertEquals(first, after[0].project)
        assertEquals(before.endMs, after[0].endMs)
        assertFalse(bay.isActive(other))
        assertEquals("Bay 1 is busy", ShadowToast.getTextOfLatestToast())
    }
}
