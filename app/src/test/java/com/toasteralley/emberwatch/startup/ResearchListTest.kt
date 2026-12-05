package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.ProgressionReset
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.ResearchTab
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.GameActivity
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

/**
 * 1.3.16: the Research Bay ALWAYS lists every (non-retired) research line on every tab. A line below its wave gate
 * is shown locked with its unlock condition and current level; open lines show the start button. A fresh save has
 * lines with no gate at all.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class ResearchListTest {
    private val save get() = EmberwatchApp.instance.save
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }

    private fun View.rows(): List<View> {
        val out = mutableListOf<View>()
        fun walk(v: View) {
            if (v is LinearLayout && v.tag is String && v.contentDescription == v.tag) out += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(this); return out
    }
    private fun View.texts(): String {
        val sb = StringBuilder()
        fun walk(v: View) { if (v is android.widget.TextView) sb.append(v.text).append('\n'); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return sb.toString()
    }
    private fun View.button(): Button? {
        var b: Button? = null
        fun walk(v: View) { if (v is Button && v.tag == "rowButton") b = v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return b
    }

    /** Opens the Research Bay and checks every tab lists every line of that tab. Returns (listed lines, startable lines). */
    private fun checkAllTabs(a: android.app.Activity, where: String): Pair<Int, Int> {
        a.v("research").performClick()
        val p = a.v("progressionPanel") as ProgressionPanel
        var listed = 0; var startable = 0
        for (t in ResearchTab.entries) {
            a.v("researchTab:${t.label}").performClick()
            val rows = p.rows()
            val expected = ResearchProject.entries.filter { !it.isRetired && it.tab == t }
            assertTrue("$where / ${t.label}: expected lines exist", expected.isNotEmpty() || t != ResearchTab.MAIN)
            for (line in expected) {
                val row = rows.firstOrNull { (it.tag as String) == line.label || (it.tag as String).startsWith("${line.label}  Lv ") }
                assertNotNull("$where / ${t.label}: '${line.label}' is not listed", row)
                val text = row!!.texts()
                val btn = row.button()
                assertNotNull("$where / ${line.label}: has a level button", btn)
                val b = btn!!.text.toString()
                val maxed = save.level(line) >= line.maxLevel
                assertTrue("$where / ${line.label}: button is Lv N / max (was '$b')", b == "MAX" || Regex("""Lv \d+ / \d+""").matches(b))
                for (bad in listOf("+", "•", "Ember", "Need", "Gems", "Research"))
                    assertFalse("$where / ${line.label}: button '$b' contains '$bad'", b.contains(bad))
                assertFalse("$where / ${line.label}: no Next-cost in the row ('$text')", Regex("""Next:.*Ember""").containsMatchIn(text) || Regex("""\+\d+\s*•""").containsMatchIn(text))
                val gateOpen = save.bestWave >= line.gateWave
                if (!gateOpen) {
                    assertTrue("$where / ${line.label}: locked shows its unlock condition ('$text')", text.contains("Unlocks at best wave ${line.gateWave}"))
                    assertTrue("$where / ${line.label}: locked shows current level on the button", b.startsWith("Lv "))
                    assertTrue("$where / ${line.label}: locked is dimmed / not tappable", !btn.isEnabled || btn.alpha < 1f)
                    assertFalse("$where / ${line.label}: locked is not a start button", btn.isEnabled && btn.alpha == 1f)
                } else {
                    if (maxed) assertEquals("MAX", b)
                    else {
                        assertTrue("$where / ${line.label}: tappable when not maxed", btn.isEnabled)
                        assertTrue("$where / ${line.label}: time is shown ('$text')", text.contains("Next:") || text.contains("Running →") || text.contains("Complete"))
                    }
                    if (btn.isEnabled) startable++
                }
                listed++
            }
            assertTrue("$where / ${t.label}: list is non-empty", expected.all { e -> rows.any { (it.tag as String).startsWith(e.label) } })
        }
        return listed to startable
    }

    @Test(timeout = 120_000) fun freshSaveListsEveryLineAndSomeAreStartable() {
        assertEquals(0, save.bestWave)
        save.ember = 1e9
        val total = ResearchProject.entries.count { !it.isRetired }
        val (listed, startable) = checkAllTabs(menu(), "fresh")
        assertEquals(total, listed)
        assertTrue("startable on a fresh save: $startable", startable >= 3)
        // ungated starter lines exist
        assertTrue(ResearchProject.entries.filter { !it.isRetired }.count { it.gateWave == 0 } >= 3)
    }

    @Test(timeout = 120_000) fun freshSaveWithNoEmberStillListsEverything() {
        save.ember = 0.0
        val (listed, _) = checkAllTabs(menu(), "fresh/no ember")
        assertEquals(ResearchProject.entries.count { !it.isRetired }, listed)
    }

    @Test(timeout = 120_000) fun afterResetAllEverythingIsStillListed() {
        save.bestWave = 120; save.researchSlotsUnlocked = 4; save.ember = 5e6
        for (p in ResearchProject.entries) save.research[p.name] = 1
        ProgressionReset.resetPermanentProgression(save)
        save.bestWave = 0
        val (listed, startable) = checkAllTabs(menu(), "after reset")
        assertEquals(ResearchProject.entries.count { !it.isRetired }, listed)
        assertTrue(startable >= 1)
    }

    @Test(timeout = 120_000) fun midProgressSaveListsEverything() {
        save.bestWave = 12; save.ember = 2e6; save.researchSlotsUnlocked = 2
        save.research[ResearchProject.STARTING_CASH.name] = 3
        val (listed, startable) = checkAllTabs(menu(), "mid-progress")
        assertEquals(ResearchProject.entries.count { !it.isRetired }, listed)
        assertTrue(startable >= 1)
    }

    @Test(timeout = 120_000) fun researchBayButtonIsVisibleOnHomeAndPauseOverlay() {
        val a = menu()
        val b = a.v("research")
        assertEquals(View.VISIBLE, b.visibility)
        assertTrue(b.isClickable)
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        assertEquals(View.VISIBLE, g.v("research").visibility)
    }
}
