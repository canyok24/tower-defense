package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.Enhancement
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Ultimate
import com.toasteralley.emberwatch.core.Ultimates
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopLabs
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.NavTab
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
 * 1.3.13 regression: on every bottom-bar tab, EVERY row has a tappable button that always shows the row's
 * level counting up toward its max ("Lv 12 / 50", or "MAX"). It is never blank and never shows a cost. An
 * unaffordable row is dimmed but still shows its level (1.3.12 showed a faint, disabled "—" instead).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class ShopButtonsTest {
    private val save get() = EmberwatchApp.instance.save
    private val levelText = Regex("""Lv \d+ / \d+""")
    private val tabs = listOf("ASSAULT", "SHIELD", "LEDGER", "ULTIMATES", "ENHANCEMENTS")

    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun game(): GameActivity = Robolectric.buildActivity(GameActivity::class.java).setup().get()
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }
    private fun android.app.Activity.panel() = v("progressionPanel") as ProgressionPanel

    private fun View.buttons(): List<Button> {
        val out = mutableListOf<Button>()
        fun walk(v: View) { if (v is Button) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return out
    }
    /** Row cards of a panel: tagged LinearLayouts that carry a "rowButton" (or should). Notes/sections/selector have no row tag. */
    private fun ProgressionPanel.rowCards(): List<View> {
        val out = mutableListOf<View>()
        fun walk(v: View) {
            if (v is LinearLayout && v.tag is String && v.contentDescription == v.tag) out += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(this)
        return out.filter { (it.tag as String).let { t -> !t.startsWith("nav:") && !t.startsWith("bulk") && t != "progressionPanel" } }
    }

    /** The core assertion, applied to every row of the currently open panel. */
    private fun assertEveryRowHasLevelButton(p: ProgressionPanel, where: String) {
        val rows = p.rowCards()
        assertTrue("$where: rows present", rows.isNotEmpty())
        for (r in rows) {
            val title = r.tag as String
            val btns = r.buttons()
            assertEquals("$where / $title: exactly one button", 1, btns.size)
            val b = btns.single()
            val text = b.text.toString()
            assertTrue("$where / $title: label not empty", text.isNotBlank())
            val maxed = text == "MAX"
            assertTrue("$where / $title: shows a level number (was '$text')", maxed || levelText.matches(text))
            assertFalse("$where / $title: no cost text (was '$text')",
                text.contains("•") || text.contains("Ember") || text.contains("Mithril") || text.contains("Need") || text.contains("+") || text.contains("—") ||
                    Regex("""\d[KMBTkmbt]\b""").containsMatchIn(text) || text.contains("e+"))
            if (!maxed) {
                assertTrue("$where / $title: tappable when not maxed", b.isEnabled && b.isClickable && r.isClickable)
                // the number on the button is the same level the title reports
                val lv = Regex("""Lv (\d+) / (\d+)""").find(text)!!.groupValues
                if (title.contains("  Lv ")) assertTrue("$where / $title: button level matches the title", title.endsWith("Lv ${lv[1]}/${lv[2]}"))
            } else assertFalse("$where / $title: maxed button is inert", b.isEnabled)
        }
    }

    private fun openAndCheck(a: android.app.Activity, where: String) {
        for (t in tabs) {
            a.v("nav:$t").performClick()
            assertEveryRowHasLevelButton(a.panel(), "$where $t")
            a.v("progressionClose").performClick()
        }
    }

    private fun unlockAllUltimates() {
        save.mithril = 100_000_000L
        for (u in Ultimate.entries) Ultimates.unlock(save, u)
    }

    @Test(timeout = 120_000) fun brokeNewPlayerEveryRowShowsLevelDimmedAndTappable() {
        save.ember = 0.0; save.mithril = 0
        openAndCheck(menu(), "home ember=0")
        // dimmed (faded) but never disabled or blank
        val a = menu(); a.v("nav:SHIELD").performClick()
        val b = a.panel().rowCards().first().buttons().single()
        assertTrue(b.text.toString(), b.text.toString().startsWith("Lv 0 / "))
        assertTrue("dimmed", b.alpha < 1f); assertTrue(b.isEnabled)
    }

    @Test(timeout = 120_000) fun lowEmberMixOfAffordableAndUnaffordableRows() {
        save.ember = 20.0
        openAndCheck(menu(), "home ember=20")
    }

    @Test(timeout = 120_000) fun richPlayerEveryRowAndEveryBulkTier() {
        save.ember = 1e30; save.mithril = 100_000_000L
        for (tier in BulkTier.entries) {
            for (p in com.toasteralley.emberwatch.core.BulkPanel.entries) if (p != com.toasteralley.emberwatch.core.BulkPanel.RESEARCH) save.setBulkTier(p, tier)
            openAndCheck(menu(), "home rich ${tier.label}")
        }
    }

    @Test(timeout = 120_000) fun unlockedUltimatesShowStatLevelsAndPlusRows() {
        save.ember = 0.0; unlockAllUltimates(); save.mithril = 0
        val a = menu(); a.v("nav:ULTIMATES").performClick()
        val rows = a.panel().rowCards()
        // 9 weapons x 3 stats + 9 Plus rows, none of them locked rows
        assertEquals(27 + 9, rows.size)
        assertFalse(rows.any { (it.tag as String).endsWith("(locked)") })
        for (u in Ultimate.entries) for (i in 0 until 3) {
            val st = u.stat(i)
            assertEquals("Lv 0 / ${st.maxLevel}", a.v("${st.label}  Lv 0/${st.maxLevel}").buttons().single().text.toString())
        }
        assertEveryRowHasLevelButton(a.panel(), "ultimates unlocked, no Mithril")
        assertEquals("Lv 0 / 1", a.v(Ultimate.entries.first().plusLabel).buttons().single().text.toString())
    }

    @Test(timeout = 120_000) fun maxedRowsShowMaxAndAreInert() {
        save.ember = 1e30
        for (u in Upgrade.ofTab(WorkshopTab.SHIELD)) save.workshop[u.name] = WorkshopLabs.effectiveMax(u, save)
        save.enhancement = Enhancement.ENHANCEMENT_CAP
        val a = menu()
        a.v("nav:SHIELD").performClick()
        assertTrue(a.panel().rowCards().all { it.buttons().single().text.toString() == "MAX" })
        assertEveryRowHasLevelButton(a.panel(), "shield maxed")
        a.v("progressionClose").performClick()
        a.v("nav:ENHANCEMENTS").performClick()
        assertEquals("MAX", a.panel().rowCards().single().buttons().single().text.toString())
        assertEveryRowHasLevelButton(a.panel(), "enhancements capped")
    }

    @Test(timeout = 120_000) fun tappingBuysAndTheLevelCountsUpAtTheTier() {
        save.ember = 1e30
        val a = menu(); a.v("nav:ASSAULT").performClick(); a.v("bulk:x10").performClick()
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first(); val cap = WorkshopLabs.effectiveMax(u, save)
        a.v("${u.label}  Lv 0/$cap").performClick()
        assertEquals(10, save.level(u))
        assertEquals("Lv 10 / $cap", a.v("${u.label}  Lv 10/$cap").buttons().single().text.toString())
        // Enhancements counts up too (its own panel keeps its own tier, x1)
        a.v("progressionClose").performClick()
        a.v("nav:ENHANCEMENTS").performClick()
        a.v("Level 0 / ${Enhancement.ENHANCEMENT_CAP}").performClick()
        assertEquals("Lv 1 / ${Enhancement.ENHANCEMENT_CAP}", a.panel().rowCards().single().buttons().single().text.toString())
    }

    @Test(timeout = 120_000) fun tappingWhenBrokeDoesNotChangeStateAndStaysTappable() {
        save.ember = 0.0
        val a = menu(); a.v("nav:LEDGER").performClick()
        val row = a.panel().rowCards().first()
        val before = save.workshop.toMap()
        row.buttons().single().performClick()
        assertEquals(before, save.workshop.toMap()); assertEquals(0.0, save.ember, 0.0)
        val again = a.panel().rowCards().first().buttons().single()
        assertTrue(again.text.toString().startsWith("Lv 0 / ")); assertTrue(again.isEnabled)
    }

    @Test(timeout = 120_000) fun inGamePauseOverlayHasLevelButtonsOnEveryTab() {
        save.ember = 0.0; save.bestWave = 0
        val g = game()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        for (t in NavTab.entries) {
            g.v("nav:${t.label}").performClick()
            assertEveryRowHasLevelButton(g.panel(), "in-game ${t.label} ember=0")
            g.onBackPressedDispatcher.onBackPressed()
        }
    }
}
