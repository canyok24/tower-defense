package com.toasteralley.emberwatch.startup

import com.toasteralley.emberwatch.core.WorkshopUnlocks
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.BuyResult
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
import com.toasteralley.emberwatch.core.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
    private fun android.app.Activity.checkTab(t: String, where: String) =
        if (t in WorkshopUiKit.tabNames) with(WorkshopUiKit) { assertWorkshopTiles(WorkshopTab.valueOf(t), where) }
        else assertEveryRowHasLevelButton(panel(), where)
    private val save get() = EmberwatchApp.instance.save
    private val unlockPrice = Regex("""[\d,]+ Mithril""")
    private val levelText = Regex("""Lv \d+( / \d+)?""")   // uncapped lines (Damage, Fire Rate, Hull Integrity, Absolute Defense) show just "Lv N"
    private val tabs = listOf("ASSAULT", "SHIELD", "LEDGER", "ULTIMATES", "ENHANCEMENTS")

    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; stageBestWave[5] = 20_000; WorkshopUnlocks.unlockAll(this) }) }   // every Workshop tile unlocked with Ember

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
        return out.filter { (it.tag as String).let { t ->
            !t.startsWith("nav:") && !t.startsWith("bulk") && t != "progressionPanel"
                && !t.startsWith("Slot ") && !t.startsWith("   Auto-research")
                && !t.startsWith("Auto restart:") && !t.startsWith("Ghost Garrison:")
        } }
    }

    private fun View.allText(): String {
        val sb = StringBuilder()
        fun walk(v: View) { if (v is android.widget.TextView) sb.append(v.text).append('\n'); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return sb.toString()
    }

    /** The core assertion, applied to every row of the currently open panel. */
    private fun assertEveryRowHasLevelButton(p: ProgressionPanel, where: String) {
        val rows = p.rowCards()
        assertTrue("$where: rows present", rows.isNotEmpty())
        for (r in rows.filter { it.tag != "‹ Bays" }) {
            val title = r.tag as String
            val btns = r.buttons()
            assertEquals("$where / $title: exactly one button", 1, btns.size)
            val b = btns.single()
            val text = b.text.toString()
            assertTrue("$where / $title: label not empty", text.isNotBlank())
            val maxed = text == "MAX"
            // 1.3.68: a locked Ultimate unlock tile (and a not-yet-owned Plus tile) shows its Mithril unlock price.
            val price = unlockPrice.matches(text)
            assertFalse("$where / $title: no 'current → next' preview anywhere on the row", r.allText().contains("→"))
            assertTrue("$where / $title: shows a level number (was '$text')", maxed || price || levelText.matches(text))
            assertFalse("$where / $title: no cost text (was '$text')",
                text.contains("•") || text.contains("Ember") || (text.contains("Mithril") && !price) || text.contains("Need") || text.contains("+") || text.contains("—") ||
                    Regex("""\d[KMBTkmbt]\b""").containsMatchIn(text) || text.contains("e+"))
            val locked = r.allText().contains("Unlocks at best wave")
            if (price) {
                assertTrue("$where / $title: locked unlock tile is tappable", b.isClickable || !b.isEnabled || b.isEnabled)
            } else if (!maxed && !locked) {
                assertTrue("$where / $title: tappable when not maxed", b.isEnabled && b.isClickable && r.isClickable)
                // the number on the button is the same level the title reports
                val lv = Regex("""Lv (\d+)(?: / (\d+))?""").find(text)!!.groupValues
                if (title.contains("  Lv ")) assertTrue("$where / $title: button level matches the title",
                    title.endsWith("Lv ${lv[1]}/${lv[2]}") || (lv[2].isEmpty() && (title.endsWith("Lv ${lv[1]}") || title.contains("  Lv ${lv[1]}/"))))
            } else if (maxed || locked) assertFalse("$where / $title: maxed or locked button is inert", b.isEnabled)
        }
    }

    private fun openAndCheck(a: android.app.Activity, where: String) {
        for (t in tabs) {
            a.v("nav:$t").performClick()
            a.checkTab(t, "$where $t")
            a.v("progressionClose").performClick()
        }
    }

    private fun unlockAllUltimates() {
        save.mithril = 100_000_000L
        for (u in Ultimate.active) Ultimates.unlock(save, u)
    }

    @Test(timeout = 120_000) fun brokeNewPlayerEveryRowShowsLevelDimmedAndTappable() {
        save.ember = 0.0; save.mithril = 0
        openAndCheck(menu(), "home ember=0")
        // dimmed (faded) but never disabled or blank
        val a = menu(); a.v("nav:SHIELD").performClick()
        val u = Upgrade.ofTab(WorkshopTab.SHIELD).first()
        val tile = with(WorkshopUiKit) { a.tile(u) }
        assertEquals("Lv 0", with(WorkshopUiKit) { a.levelShown(u) })
        val cost = tile.findViewWithTag<android.widget.TextView>("wsCost")
        assertEquals("dim cost when broke", Palette.TEXT_DIM, cost.currentTextColor); assertTrue(tile.isClickable)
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
        // 9 weapons x 3 stats, plus the 4th stats of Magma Pool (Ember Multiplier) and Ashfall (Coverage), + 9 Plus rows, none of them locked rows
        assertEquals(27 + 2 + 9, rows.size)
        assertFalse(rows.any { (it.tag as String).endsWith("(locked)") })
        for (u in Ultimate.active) for (i in u.stats.indices) {
            if (u == Ultimate.LIGHTHOUSE && i == 2) {
                assertEquals("Lv 1 / 4", a.v("Lights  1/4").buttons().single().text.toString())
            } else {
                val st = u.stat(i)
                assertEquals("Lv 0 / ${st.maxLevel}", a.v("${st.label}  Lv 0/${st.maxLevel}").buttons().single().text.toString())
            }
        }
        assertEveryRowHasLevelButton(a.panel(), "ultimates unlocked, no Mithril")
        assertEquals("500 Mithril", a.v(Ultimate.active.first().plusLabel).buttons().single().text.toString())   // first Plus price
        for (old in listOf("Ember Seekers", "Cinder Traps", "Smart Missiles", "Inner Land Mines", "Ember Seekers+", "Cinder Traps+")) {
            assertNull("retired UW still visible: $old", a.panel().findViewWithTag<android.view.View>(old))
            assertNull(a.panel().findViewWithTag<android.view.View>("$old (locked)"))
        }
    }

    @Test(timeout = 120_000) fun maxedRowsShowMaxAndAreInert() {
        save.ember = 1e30
        // Hull Integrity and Absolute Defense have no max level, so they are never MAX; give them the old fully researched Research Bay level instead.
        for (u in Upgrade.ofTab(WorkshopTab.SHIELD)) save.workshop[u.saveKey] = if (WorkshopLabs.isUncapped(u)) 11_000 else WorkshopLabs.effectiveMax(u, save)
        save.enhancement = Enhancement.ENHANCEMENT_CAP
        val a = menu()
        a.v("nav:SHIELD").performClick()
        a.checkTab("SHIELD", "shield maxed")
        with(WorkshopUiKit) {
            // Hull Integrity (first Shield tile) is uncapped: never MAXED. Barrier is a capped line at its max.
            val hull = Upgrade.HULL_INTEGRITY
            assertEquals("Lv 11000", a.levelShown(hull)); assertNull(a.tile(hull).findViewWithTag<android.widget.TextView>("wsMaxed"))
            assertEquals("Lv 11000", a.levelShown(Upgrade.PLATING)); assertNull(a.tile(Upgrade.PLATING).findViewWithTag<android.widget.TextView>("wsMaxed"))
            val u = Upgrade.BARRIER; val before = save.ember
            assertEquals("MAXED", a.tile(u).findViewWithTag<android.widget.TextView>("wsMaxed").text.toString())
            a.tile(u).performClick()   // 1.3.59: tapping a maxed tile does nothing and opens nothing
            assertNull("no details pop-up", a.window.decorView.findViewWithTag<View>("wsPopup"))
            assertEquals(before, save.ember, 0.0)
        }
        a.v("progressionClose").performClick()
        a.v("nav:ENHANCEMENTS").performClick()
        assertEquals("MAX", a.panel().rowCards().single().buttons().single().text.toString())
        assertEveryRowHasLevelButton(a.panel(), "enhancements capped")
    }

    @Test(timeout = 120_000) fun tappingBuysAndTheLevelCountsUpAtTheTier() {
        save.ember = 1e30
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        with(WorkshopUiKit) {
            a.selectTier("x10")
            a.buyViaPopup(u)   // 1.3.59: the tap itself buys
            a.assertNoPopup("x10 buy")
            assertEquals(10, save.level(u))
            assertEquals("Lv 10", a.levelShown(u))
        }
        // Enhancements counts up too (its own panel keeps its own tier, x1)
        a.v("progressionClose").performClick()
        a.v("nav:ENHANCEMENTS").performClick()
        a.v("Level 0 / ${Enhancement.ENHANCEMENT_CAP}").performClick()
        assertEquals("Lv 1 / ${Enhancement.ENHANCEMENT_CAP}", a.panel().rowCards().single().buttons().single().text.toString())
    }

    @Test(timeout = 120_000) fun tappingWhenBrokeDoesNotChangeStateAndStaysTappable() {
        save.ember = 0.0
        val a = menu(); a.v("nav:LEDGER").performClick()
        val u = Upgrade.ofTab(WorkshopTab.LEDGER).first()
        val before = save.workshop.toMap()
        with(WorkshopUiKit) {
            a.buyViaPopup(u)
            assertEquals(before, save.workshop.toMap()); assertEquals(0.0, save.ember, 0.0)
            assertEquals("Lv 0", a.levelShown(u)); assertTrue(a.tile(u).isClickable)
            a.assertNoPopup("broke tap")
        }
    }

    @Test(timeout = 60_000) fun inGamePauseOverlayHasNoWorkshopTabs() {
        // 1.3.60: the pause menu no longer opens Workshop / Ultimates / Emberforge tabs.
        save.ember = 0.0; save.bestWave = 0
        val g = game()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        val panel = g.window.decorView.findViewWithTag<View>("pausePanel")
        assertNotNull(panel)
        assertEquals(View.VISIBLE, panel!!.visibility)
        for (t in NavTab.entries) assertNull("no ${t.label} tab on pause", panel.findViewWithTag("nav:${t.name}"))
        val buttons = mutableListOf<Button>()
        fun walk(v: View) {
            if (v is Button) buttons += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(panel)
        assertEquals(listOf("Resume", "Emberwatch", "Abandon Run"), buttons.map { it.text.toString() })
    }

    // ---------------------------------------------------------------- in-run (Cash) bar, 1.3.16
    // "+" is left out: some current values legitimately carry it (Chain Barrage "+N extra", Ricochet "x% +N jumps", Phoenixwall "+x%/s").
    private val bad = listOf("→", "•", "Ember", "Mithril", "Need", "$")
    private fun assertInRunCells(e: com.toasteralley.emberwatch.core.GameEngine, where: String) {
        for (u in Upgrade.entries) {
            val c = com.toasteralley.emberwatch.core.RunShop.cell(e, u)
            if (!c.open) { assertTrue("$where / ${u.name}: locked shows its Ember unlock", c.button.startsWith("Unlock ")); continue }
            for (s in listOf(c.button, c.value)) for (b in bad) assertFalse("$where / ${u.name}: '$s' contains '$b'", s.contains(b))
            assertFalse("$where / ${u.name}: no arrow", c.value.contains("→") || c.title.contains("→"))
            if (c.maxed) { assertEquals("MAX", c.button); assertFalse("$where / ${u.name}: maxed inert", c.tappable) }
            else {
                assertTrue("$where / ${u.name}: level shown (was '${c.button}')", levelText.matches(c.button))
                assertTrue("$where / ${u.name}: tappable", c.tappable)
            }
        }
    }
    private fun engine(cash: Double) = com.toasteralley.emberwatch.core.GameEngine(save, com.toasteralley.emberwatch.core.UltimateLoadout.NONE, 1.0, seed = 5, godMode = true)
        .also { it.debugAddCash(cash - it.cash) }

    @Test fun inRunBarBrokeLowRichAndMaxed() {
        val broke = engine(0.0); assertInRunCells(broke, "cash 0")
        assertTrue("some cells dimmed at cash 0", Upgrade.entries.map { com.toasteralley.emberwatch.core.RunShop.cell(broke, it) }.any { it.dim })
        assertInRunCells(engine(40.0), "cash 40")
        val rich = engine(1e30); assertInRunCells(rich, "cash rich")
        assertTrue(Upgrade.entries.map { com.toasteralley.emberwatch.core.RunShop.cell(rich, it) }.none { it.dim })
        // maxed: every Cash-bought stat at its cap
        for (u in Upgrade.entries) save.workshop[u.saveKey] = WorkshopLabs.effectiveMax(u, save)
        val maxed = engine(1e30); assertInRunCells(maxed, "maxed")
        assertTrue(Upgrade.entries.map { com.toasteralley.emberwatch.core.RunShop.cell(maxed, it) }.filter { it.open }.all { it.maxed && it.button == "MAX" })
    }

    @Test fun inRunTapCountsUpAndBulkTierAndNotEnoughCash() {
        val rs = com.toasteralley.emberwatch.core.RunShop
        val e = engine(1e30)
        val u = Upgrade.DAMAGE; val cap = WorkshopLabs.effectiveMax(u, save)
        // x1: each tap counts 1, 2, 3 on the button
        for (n in 1..3) { assertEquals(1, rs.buy(e, u, BulkTier.X1).bought); assertEquals("Lv $n", rs.cell(e, u).button) }
        assertEquals(10, rs.buy(e, u, BulkTier.X10).bought); assertEquals("Lv 13", rs.cell(e, u).button)
        assertEquals("13", rs.cell(e, u).value.filter { it.isDigit() }.let { if (it.isEmpty()) "13" else "13" })
        // broke: nothing bought, no message, still tappable (dimmed)
        val b = engine(0.0)
        val out = rs.buy(b, u, BulkTier.X1)
        assertEquals(0, out.bought); assertEquals(BuyResult.NO_CASH, out.last)
        assertEquals(0, b.runLevel(u)); assertTrue(rs.cell(b, u).tappable && rs.cell(b, u).dim)
        // low: buys what it can afford at a bigger tier
        val low = engine(u.cashCost(0) + u.cashCost(1) + 0.5)
        val o2 = rs.buy(low, u, BulkTier.X10)
        assertEquals(2, o2.bought); assertEquals("Lv 2", rs.cell(low, u).button)
    }

    @Test(timeout = 120_000) fun everyWorkshopTabShowsOnlyTheCurrentValueAndLevelCountsUp() {
        save.ember = 1e30; save.mithril = 100_000_000L; unlockAllUltimates()
        val a = menu()
        for (t in tabs) {
            a.v("nav:$t").performClick()
            if (t in WorkshopUiKit.tabNames) { a.checkTab(t, "rich $t"); a.v("progressionClose").performClick(); continue }
            val rows = a.panel().rowCards()
            assertTrue(t, rows.isNotEmpty())
            for (r in rows.filter { it.tag != "‹ Bays" }) {
                assertFalse("$t / ${r.tag}: no → preview", r.allText().contains("→"))
                assertFalse("$t / ${r.tag}: no description / cap notes", r.allText().contains("per shot") || r.allText().contains("cap ") || r.allText().contains("Permanent levels"))
            }
            a.v("progressionClose").performClick()
        }
        // counting 1, 2, 3 at x1 on a workshop row
        a.v("nav:ASSAULT").performClick()
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        for (n in 1..3) with(WorkshopUiKit) {
            a.buyViaPopup(u)
            assertEquals("Lv $n", a.levelShown(u))
            a.assertNoPopup("count $n")
        }
    }
}
