package com.toasteralley.emberwatch.startup

import android.view.View
import androidx.appcompat.app.AlertDialog
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.ProgressionReset
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.ResearchTab
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StageUnlocks
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ProgressionPanel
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.Shadows.shadowOf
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
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { stageBestWave[1] = 100 }) }   // the Bay opens at Stage 1 Wave 40

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }

    private var listedHidden = 0
    private fun expected0(g: ResearchTab) = ResearchProject.entries.any { !it.isRetired && it.tab == g && StageUnlocks.visibleResearch(it, save) }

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

    /** Opens the Research Bay and checks the grouped list contains every non-retired line. Returns (listed, startable). */
    private fun checkGroupedList(a: android.app.Activity, where: String): Pair<Int, Int> {
        a.v("nav:RESEARCH").performClick(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
        val p = a.v("progressionPanel") as ProgressionPanel
        assertNull("$where: no buy-amount chips", a.window.decorView.findViewWithTag("bulkSelector"))
        assertNull("$where: no research tab strip", a.window.decorView.findViewWithTag("researchTabs"))
        assertNotNull("$where: search stays", a.v("researchSearch"))
        // Hidden-until-unlocked: a group shows only when it has at least one stage-open line.
        for (g in ResearchTab.entries) {
            val any = expected0(g)
            if (any) assertNotNull("$where: group ${g.label}", a.window.decorView.findViewWithTag<View>("researchGroup:${g.name}"))
            else assertNull("$where: group ${g.label} has no unlocked line and is hidden", a.window.decorView.findViewWithTag<View>("researchGroup:${g.name}"))
        }
        val rows = p.rows()
        var listed = 0; var startable = 0; listedHidden = 0
        val all = ResearchProject.entries.filter { !it.isRetired }
        val expected = all.filter { StageUnlocks.visibleResearch(it, save) }
        for (line in all - expected.toSet()) {
            val hiddenRow = rows.firstOrNull { (it.tag as String) == line.label || (it.tag as String).startsWith("${line.label}  Lv ") }
            assertNull("$where: stage-locked '${line.label}' is hidden", hiddenRow)
            listedHidden++
        }
        for (line in expected) {
            val row = rows.firstOrNull { (it.tag as String) == line.label || (it.tag as String).startsWith("${line.label}  Lv ") }
            assertNotNull("$where: '${line.label}' is not listed", row)
            val text = row!!.texts()
            val btn = row.button()
            assertNotNull("$where / ${line.label}: has a level button", btn)
            val b = btn!!.text.toString()
            val maxed = save.level(line) >= line.maxLevel
            assertTrue("$where / ${line.label}: button is Lv N / max (was '$b')", b == "MAX" || Regex("""Lv \d+ / \d+""").matches(b))
            for (bad in listOf("+", "•", "Ember", "Need", "Diamonds", "Research"))
                assertFalse("$where / ${line.label}: button '$b' contains '$bad'", b.contains(bad))
            assertFalse("$where / ${line.label}: no Next-cost in the row ('$text')", Regex("""Next:.*Ember""").containsMatchIn(text) || Regex("""\+\d+\s*•""").containsMatchIn(text))
            // Hidden-until-unlocked: stage-locked lines are not listed; wave-locked (stage-open) lines still show their condition.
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
                    assertTrue("$where / ${line.label}: time is shown ('$text')", text.contains("Next:") || text.contains("Running:") || text.contains("Complete"))
                }
                if (btn.isEnabled) startable++
            }
            listed++
        }
        assertEquals("$where: listed + hidden = all lines", all.size, listed + listedHidden)
        return listed to startable
    }

    @Test(timeout = 120_000) fun freshSaveListsEveryLineAndSomeAreStartable() {
        assertEquals(0, save.bestWave)
        save.ember = 1e9
        val total = ResearchProject.entries.count { !it.isRetired && StageUnlocks.visibleResearch(it, save) }
        assertTrue("fresh save hides some stage-locked lines", total < ResearchProject.entries.count { !it.isRetired })
        val (listed, startable) = checkGroupedList(menu(), "fresh")
        assertEquals(total, listed)
        assertTrue("startable on a fresh save: $startable", startable >= 3)
        // ungated starter lines exist
        assertTrue(ResearchProject.entries.filter { !it.isRetired }.count { it.gateWave == 0 } >= 3)
    }

    @Test(timeout = 120_000) fun freshSaveWithNoEmberStillListsEverything() {
        save.ember = 0.0
        val (listed, _) = checkGroupedList(menu(), "fresh/no ember")
        assertEquals(ResearchProject.entries.count { !it.isRetired && StageUnlocks.visibleResearch(it, save) }, listed)
    }

    @Test(timeout = 120_000) fun afterResetAllEverythingIsStillListed() {
        save.bestWave = 120; save.researchSlotsUnlocked = 4; save.ember = 5e6
        for (p in ResearchProject.entries) save.research[p.saveKey] = 1
        ProgressionReset.resetPermanentProgression(save)
        save.bestWave = 0
        val (listed, startable) = checkGroupedList(menu(), "after reset")
        assertEquals(ResearchProject.entries.count { !it.isRetired && StageUnlocks.visibleResearch(it, save) }, listed)
        assertTrue(startable >= 1)
    }

    @Test(timeout = 120_000) fun midProgressSaveListsEverything() {
        save.bestWave = 12; save.ember = 2e6; save.researchSlotsUnlocked = 2
        save.research[ResearchProject.STARTING_CASH.saveKey] = 3
        val (listed, startable) = checkGroupedList(menu(), "mid-progress")
        assertEquals(ResearchProject.entries.count { !it.isRetired && StageUnlocks.visibleResearch(it, save) }, listed)
        assertTrue(startable >= 1)
    }

    @Test(timeout = 120_000) fun researchBayTabIsVisibleOnHomeAndGoneFromPauseOverlay() {
        val a = menu()
        val b = a.v("nav:RESEARCH")
        assertEquals(View.VISIBLE, b.visibility)
        assertTrue(b.isClickable)
        assertNull("home research button is gone", a.window.decorView.findViewWithTag("research"))
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        // 1.3.60: the pause menu no longer carries the bottom tab bar (only Resume and Abandon Run).
        assertNull("pause overlay tab bar is gone", g.window.decorView.findViewWithTag("nav:RESEARCH"))
        assertNull("pause research button is gone", g.window.decorView.findViewWithTag("research"))
    }

    @Test(timeout = 60_000) fun researchBayHasNoBuyChipsOrToggleTabs() {
        val a = menu(); a.v("nav:RESEARCH").performClick(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
        assertNull(a.window.decorView.findViewWithTag("bulkSelector"))
        assertNull(a.window.decorView.findViewWithTag("researchTabs"))
        for (tag in listOf("bulk:x1", "bulk:x10", "bulk:x25", "bulk:x50", "bulk:x100", "bulk:Max"))
            assertNull("chip $tag", a.window.decorView.findViewWithTag(tag))
        assertNotNull(a.v("researchSearch"))
        assertTrue((a.v("progressionPanel") as ProgressionPanel).texts().lineSequence().none { it == "MAIN" || it == "Main" })
    }

    @Test(timeout = 60_000) fun searchFiltersTheGroupedListAndHidesEmptyGroups() {
        save.ember = 1e9
        val a = menu(); a.v("nav:RESEARCH").performClick(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
        a.v("researchSearch").performClick()
        val d = ShadowDialog.getLatestDialog() as AlertDialog
        val edit = findEdit(d)
        assertNotNull("search field", edit)
        edit!!.setText("Health")
        d.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val searchLabel = (a.v("researchSearchLabel") as android.widget.TextView).text.toString()
        assertTrue("search applied (label was '$searchLabel')", searchLabel.contains("Health", ignoreCase = true))
        val p = a.v("progressionPanel") as ProgressionPanel
        val rows = p.rows()
        fun matches(line: ResearchProject) =
            line.label.contains("Health", ignoreCase = true) || line.shortName.contains("Health", ignoreCase = true)
        val visible = ResearchProject.entries.filter { !it.isRetired && matches(it) && StageUnlocks.visibleResearch(it, save) }
        assertTrue("expected Health matches", visible.isNotEmpty())
        for (line in visible) assertTrue(line.label, rows.any { (it.tag as String) == line.label })
        val hidden = ResearchProject.entries.filter { !it.isRetired && !matches(it) }
        for (line in hidden) assertTrue("${line.label} hidden", rows.none { (it.tag as String) == line.label })
        // Groups with no match are omitted.
        val presentGroups = ResearchTab.entries.filter { g -> visible.any { it.tab == g } }.map { "researchGroup:${it.name}" }
        val missingGroups = ResearchTab.entries.filter { g -> visible.none { it.tab == g } }.map { "researchGroup:${it.name}" }
        for (tag in presentGroups) assertNotNull(tag, a.window.decorView.findViewWithTag<View>(tag))
        for (tag in missingGroups) assertNull(tag, a.window.decorView.findViewWithTag(tag))
        a.v("researchSearch").performClick() // Clear
        assertNotNull(a.v("researchGroup:CORE"))
        assertNotNull(a.v("researchGroup:ASSAULT"))
        assertNotNull(a.v("researchGroup:SHIELD"))
        assertNotNull(a.v("researchGroup:LEDGER"))
    }

    @Test(timeout = 60_000) fun everyGroupStaysOpenWithItsTilesVisible() {
        // Bay opened by the debug unlock, so the save itself is still a fresh Stage 1 save.
        save.stageBestWave.clear(); save.debugResearchTabUnlocked = true
        val a = menu(); a.v("nav:RESEARCH").performClick(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
        // Hidden-until-unlocked: groups with no stage-open line (The Forge on a fresh Stage 1 save) are not shown.
        for (g in ResearchTab.entries) {
            if (expected0(g)) assertNotNull(a.v("researchGroup:${g.name}"))
            else assertNull("group ${g.name} hidden", a.window.decorView.findViewWithTag<View>("researchGroup:${g.name}"))
        }
        // A tile from each group is visible without tapping a header.
        assertNotNull(a.v(ResearchProject.GAME_SPEED.label))
        // Hidden-until-unlocked: the Stage 2 lab lines are not listed on a fresh Stage 1 save; Stage 1 lines are.
        assertNull(a.window.decorView.findViewWithTag<View>(ResearchProject.LAB_DAMAGE.label))
        assertNull(a.window.decorView.findViewWithTag<View>(ResearchProject.LAB_HEALTH.label))
        assertNotNull(a.v(ResearchProject.RESEARCH_SPEED.label))
        assertNotNull(a.v(ResearchProject.STARTING_CASH.label))
        a.v("researchGroup:CORE").performClick()
        assertNotNull("groups do not collapse", a.v(ResearchProject.GAME_SPEED.label))
    }

    private fun findEdit(d: AlertDialog): EditText? {
        fun walk(v: View): EditText? {
            if (v is EditText) return v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))?.let { return it }
            return null
        }
        return walk(d.window!!.decorView)
    }
}
