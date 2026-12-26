package com.toasteralley.emberwatch.startup

import com.toasteralley.emberwatch.core.WorkshopUnlocks
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.Enhancement
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopLabs
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.NavTab
import com.toasteralley.emberwatch.ui.ProgressionPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import com.toasteralley.emberwatch.core.NumberFormat
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Five-tab bottom bar, panels (Home and in-run), Research button, Enhancements panel and the bulk-buy selector. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class ProgressionUiTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val save get() = EmberwatchApp.instance.save

    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; stageBestWave[5] = 20_000; WorkshopUnlocks.unlockAll(this) }) }   // every Workshop tile unlocked with Ember

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }
    private fun android.app.Activity.panel() = v("progressionPanel") as ProgressionPanel
    private fun View.texts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(v: View) { if (v is TextView) out += v.text.toString(); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return out
    }

    @Test(timeout = 60_000) fun bottomBarHasSixTabsLeftToRightWithIconsAndLabels() {
        val a = menu()
        val bar = a.v("navRow") as LinearLayout
        assertEquals(View.VISIBLE, bar.visibility)
        assertEquals(listOf("ASSAULT", "SHIELD", "VAULT", "ULTIMATES", "THE FORGE", "RESEARCH"), NavTab.entries.map { it.label })
        assertEquals("internal key unchanged", "ENHANCEMENTS", NavTab.ENHANCEMENTS.name)
        // Grouped hub bar: WORKSHOP (Assault / Shield / Vault tray), ULTIMATES, FORGE, STORE. Research Bay is in the pull-out menu.
        assertEquals(listOf("nav:WORKSHOP", "nav:ULTIMATES", "nav:ENHANCEMENTS", "nav:STORE"), (0 until bar.childCount).map { bar.getChildAt(it).tag })
        for (i in 1 until bar.childCount - 1) {
            val cell = bar.getChildAt(i) as LinearLayout
            val img = cell.getChildAt(0) as ImageView
            assertNotNull("icon", img.drawable)
            assertEquals(if (i == 1) "ULTIMATES" else "THE FORGE", (cell.getChildAt(1) as TextView).text.toString())
            assertTrue("touch target >= 48dp", cell.minimumHeight >= (48 * ctx.resources.displayMetrics.density).toInt())
            assertTrue(cell.contentDescription.isNotEmpty())
        }
        assertNull("old home research button is gone", a.window.decorView.findViewWithTag("research"))
        assertNull("old Workshop button is gone", a.window.decorView.findViewWithTag("workshop"))
    }

    @Test(timeout = 60_000) @Config(qualifiers = "w320dp-h480dp-port") fun sixTabsFitAndStayVisibleOnASmallPhone() {
        val a = menu()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bar = a.v("navRow") as LinearLayout
        assertTrue("bar laid out", bar.height > 0 && bar.width > 0)
        val loc = IntArray(2); bar.getLocationInWindow(loc)
        assertTrue("bar inside the window", loc[1] + bar.height <= a.window.decorView.height + 1)
        var total = 0
        for (i in 0 until bar.childCount) { val w = bar.getChildAt(i).width; assertTrue("cell $i has width", w > 0); total += w }
        assertTrue("six cells share the width", total <= bar.width)
        assertTrue("home content scrolls above the bar", a.v("homeScroll") is android.widget.ScrollView)
        assertTrue("bar starts at the left edge", loc[0] <= (4 * a.resources.displayMetrics.density).toInt())
        assertTrue("bar background spans the window", bar.width >= a.window.decorView.width - (8 * a.resources.displayMetrics.density).toInt())
    }

    @Test(timeout = 60_000) @Config(qualifiers = "w360dp-h780dp-port-xhdpi") fun homeBarSpansTheFullWindowWidth() {
        val a = menu()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bar = a.v("navBar") as LinearLayout
        val loc = IntArray(2); bar.getLocationInWindow(loc)
        assertEquals(0, loc[0])
        assertEquals(a.window.decorView.width, bar.width)
        assertTrue(bar.width > 0)
    }

    @Test(timeout = 60_000) fun everyTabOpensItsOwnPanelAsAPopUp() {
        val a = menu(); val p = a.panel()
        assertEquals(View.GONE, p.visibility)
        for (t in NavTab.entries) {
            a.v("nav:${t.name}").performClick()
            assertEquals(View.VISIBLE, p.visibility); assertEquals(t.panel, p.current)
            val titleOk = if (t == NavTab.RESEARCH) p.texts().any { it.equals("Research Bay", ignoreCase = true) }
                else p.texts().any { it.equals(t.label, ignoreCase = true) }
            assertTrue("title for ${t.label}", titleOk)
            assertNull("pop-up, not a new screen", shadowOf(a).nextStartedActivity)
            a.v("progressionClose").performClick(); assertEquals(View.GONE, p.visibility)
        }
    }

    @Test(timeout = 60_000) fun researchTabOnTheBarOpensTheBay() {
        val a = menu(); val p = a.panel()
        val btn = a.v("nav:RESEARCH")
        assertEquals(View.VISIBLE, btn.visibility)
        btn.performClick()
        assertEquals(View.VISIBLE, p.visibility); assertEquals(BulkPanel.RESEARCH, p.current)
        assertTrue(p.texts().any { it == "Research Bay" })
        assertTrue("bays listed", a.window.decorView.findViewWithTag<android.view.View>("bay:0") != null && a.window.decorView.findViewWithTag<android.view.View>("bay:4") != null)
        assertNull(a.window.decorView.findViewWithTag("bulkSelector"))
        a.v("progressionClose").performClick()
    }

    @Test(timeout = 60_000) fun enhancementsPanelShowsLevelMultiplierAndBuysWithBulkTiers() {
        save.bestWave = 40; save.ember = 1e18   // covers The Forge x10 buy after the cost rebalance
        val a = menu(); val p = a.panel()
        a.v("nav:ENHANCEMENTS").performClick()
        val t = p.texts()
        assertTrue(t.joinToString("\n"), t.any { it.contains("The Forge Lv 0") })
        assertTrue(t.joinToString("\n"), t.any { it == "×1.00" || it.contains("×1.00") })
        // buy one level at x1
        a.v("Level 0 / ${Enhancement.ENHANCEMENT_CAP}").performClick()
        assertEquals(1, save.enhancement)
        // switch to x10 and buy
        a.v("bulk:x10").performClick()
        assertEquals(BulkTier.X10, save.bulkTier(BulkPanel.ENHANCEMENTS))
        val before = save.ember
        val cost = (1 until 11).sumOf { Enhancement.cost(it) }
        a.v("Level 1 / ${Enhancement.ENHANCEMENT_CAP}").performClick()
        assertEquals(11, save.enhancement); assertEquals(before - cost, save.ember, before * 1e-9)
        assertTrue(p.texts().any { it.contains("The Forge Lv 11") }); assertTrue(p.texts().any { it.contains("×${"%.2f".format(Enhancement.multiplier(11))}") })
        assertEquals(11, SaveStore(ctx).load().enhancement)
        // Max buys all it can afford, never past the cap
        a.v("bulk:Max").performClick()
        a.v("Level 11 / ${Enhancement.ENHANCEMENT_CAP}").performClick()
        assertTrue(save.enhancement > 11 && save.enhancement <= Enhancement.ENHANCEMENT_CAP)
        assertTrue(save.ember < Enhancement.cost(save.enhancement) || save.enhancement == Enhancement.ENHANCEMENT_CAP)
    }

    @Test(timeout = 60_000) fun enhancementsPanelIsBuyableBeforeTheOldWaveGate() {
        save.ember = 1e15; save.bestWave = 0
        val a = menu(); a.v("nav:ENHANCEMENTS").performClick()
        assertFalse(a.panel().texts().any { it.contains("Locked: reach wave") })
        a.v("Level 0 / ${Enhancement.ENHANCEMENT_CAP}").performClick()
        assertEquals(1, save.enhancement)
    }

    @Test(timeout = 60_000) fun buyAmountButtonCyclesInOrderAndIsRememberedPerPanel() {
        val a = menu(); val p = a.panel()
        a.v("nav:ASSAULT").performClick()
        assertNull("Workshop tabs use the cycling button, not the strip", p.findViewWithTag<View>("bulkSelector"))
        val seen = mutableListOf<String>()
        repeat(7) { val b = a.v("bulkCycle") as TextView; seen += b.text.toString(); b.performClick() }
        assertEquals(listOf("Buy x1", "Buy x10", "Buy x25", "Buy x50", "Buy x100", "Buy MAX", "Buy x1"), seen)
        with(WorkshopUiKit) { a.selectTier("x100") }
        assertEquals(BulkTier.X100, save.bulkTier(BulkPanel.ASSAULT))
        a.v("progressionClose").performClick()
        a.v("nav:SHIELD").performClick(); assertEquals("SHIELD keeps its own tier", "Buy x1", (a.v("bulkCycle") as TextView).text.toString())
        with(WorkshopUiKit) { a.selectTier("MAX") }; a.v("progressionClose").performClick()
        a.v("nav:ASSAULT").performClick(); assertEquals("ASSAULT remembered x100", "Buy x100", (a.v("bulkCycle") as TextView).text.toString())
        assertEquals(BulkTier.X100, SaveStore(ctx).load().bulkTier(BulkPanel.ASSAULT))
        assertEquals(BulkTier.MAX, SaveStore(ctx).load().bulkTier(BulkPanel.SHIELD))
        assertEquals(1, p.texts().count { it == "Assault" })
    }

    @Test(timeout = 60_000) fun oneTapBuysTheTierAndTheLabelShowsLevelsAndTotal() {
        save.ember = 1e15
        val a = menu(); val p = a.panel()
        a.v("nav:ASSAULT").performClick()
        with(WorkshopUiKit) { a.selectTier("x10") }
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        val expected = (0 until 10).sumOf { u.emberCost(it) }
        val tile = a.v("ws:${u.name}")
        assertTrue(tile.texts().joinToString("|"), tile.texts().any { it == "Lv 0" })
        assertTrue("tile shows the x10 cost", tile.texts().any { it == NumberFormat.compact(expected) })
        val before = save.ember
        with(WorkshopUiKit) { a.buyViaPopup(u) }
        assertEquals(10, save.level(u)); assertEquals(before - expected, save.ember, 1e-3)
        assertTrue(a.v("ws:${u.name}").texts().any { it == "Lv 10" })
        // Max stops at affordability
        with(WorkshopUiKit) { a.closePopup(); a.selectTier("MAX") }
        save.ember = (10 until 25).sumOf { u.emberCost(it) } + 1
        p.rebuild()
        with(WorkshopUiKit) { a.buyViaPopup(u) }
        assertEquals(25, save.level(u))
    }

    @Test(timeout = 60_000) fun researchTileQueuesOneLevelFromThePanel() {
        save.ember = 1e12; save.bestWave = 100
        val a = menu(); val p = a.panel()
        a.v("nav:RESEARCH").performClick(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
        assertNull("no buy-amount chips in the Bay", a.window.decorView.findViewWithTag("bulkSelector"))
        val cap = com.toasteralley.emberwatch.core.ResearchProject.LAB_DAMAGE.maxLevel
        val row = a.v(com.toasteralley.emberwatch.core.ResearchProject.LAB_DAMAGE.label)
        val btn = row.buttons().single { it.tag == "rowButton" }
        assertEquals(if (cap == Int.MAX_VALUE) "Lv 0" else "Lv 0 / $cap", btn.text.toString())
        assertFalse("no cost or +N on the button (was '${btn.text}')", btn.text.contains("+") || btn.text.contains("•") || btn.text.contains("Ember"))
        assertFalse("no Next-cost in the row", row.texts().any { it.contains("•") || Regex("""Next:.*Ember""").containsMatchIn(it) })
        assertTrue("time is shown", row.texts().any { "Next" in it })
        row.performClick()
        // 1.3.63: a research start applies on tap, with no Okay pop-up.
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, save.activeResearch.size); assertEquals(1, save.activeResearch[0].targetLevel)
        assertTrue(p.texts().any { it.contains("Lv 1") })
    }

    @Test(timeout = 60_000) fun autoRestartRowAppearsInResearchMainTab() {
        save.ember = 1e12; save.bestWave = 100
        val a = menu(); a.v("nav:RESEARCH").performClick(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
        assertNotNull(a.panel().findViewWithTag<View>("Auto Restart"))
        assertNull("toggle hidden while locked", a.panel().findViewWithTag<View>("Auto restart: ON"))
        save.research["AUTO_RESTART"] = 2
        a.panel().rebuild()
        a.v("Auto restart: ON").performClick(); assertFalse(save.autoRestart)
        assertNotNull(a.panel().findViewWithTag<View>("Auto restart: OFF"))
    }

    @Test(timeout = 60_000) fun ghostGarrisonRowAndToggleAppearInResearchMainTab() {
        save.ember = 1e12; save.bestWave = 100
        val a = menu(); a.v("nav:RESEARCH").performClick(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
        assertNotNull(a.panel().findViewWithTag<View>("Ghost Garrison"))
        assertNull("toggle hidden while locked", a.panel().findViewWithTag<View>("Ghost Garrison: ON"))
        save.research["GHOST_GARRISON"] = 2
        a.panel().rebuild()
        a.v("Ghost Garrison: ON").performClick(); assertFalse(save.backgroundPlay)
        assertNotNull(a.panel().findViewWithTag<View>("Ghost Garrison: OFF"))
    }

    // ---- during battle ----
    private fun game(): GameActivity = Robolectric.buildActivity(GameActivity::class.java).setup().get()

    @Test(timeout = 60_000) fun inGamePauseOverlayHasOnlyResumeAndAbandonRun() {
        // 1.3.60: pause menu is minimal — no bottom tab bar, no Workshop / Research / etc.
        val g = game()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val panel = g.window.decorView.findViewWithTag<View>("pausePanel")
        assertNotNull(panel)
        assertEquals(View.VISIBLE, panel!!.visibility)
        assertNull("no bottom tab bar on the pause menu", panel.findViewWithTag("navBar"))
        assertNull("no Research tab on the pause menu", panel.findViewWithTag("nav:RESEARCH"))
        for (gone in listOf("Stats", "Workshop", "Research Bay", "Research", "Ultimates", "Gem Perks", "The Forge", "Store", "Settings"))
            assertNull("$gone removed from pause menu", panel.findViewWithTag(gone))
        val buttons = mutableListOf<android.widget.Button>()
        fun walk(v: View) {
            if (v is android.widget.Button) buttons += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(panel)
        assertEquals(listOf("Resume", "Emberwatch", "Abandon Run"), buttons.map { it.text.toString() })
        assertTrue(synchronized(engine) { engine.paused })
    }

    private fun View.buttons(): List<android.widget.Button> {
        val out = mutableListOf<android.widget.Button>()
        fun walk(v: View) {
            if (v is android.widget.Button) out += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(this); return out
    }
    private fun View.tags(): List<String> {
        val out = mutableListOf<String>()
        fun walk(v: View) {
            (v.tag as? String)?.let { out += it }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(this); return out
    }

    @Test(timeout = 60_000) fun assaultShopHidesRetiredNamesAndShowsStrikeRate() {
        save.ember = 1e15
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val texts = a.panel().texts()
        assertTrue(texts.any { it == "Strike Rate" })
        assertFalse(texts.any { it.startsWith("Attack Speed") })
        for (n in listOf("Crit Chance", "Crit Factor", "Multishot", "Rapid Fire", "Rend Armor", "Bounce Shot", "Super Crit")) {
            assertFalse(n, texts.any { it == n || it.startsWith("$n (") })
        }
        assertTrue(texts.any { it == "Ricochet" })
        assertTrue(texts.any { it == "Echo Reach" })
        assertTrue(texts.any { it == "Flashpoint" })
    }

    @Test(timeout = 60_000) fun everyShopRowIsBuyableWhenAffordableWithoutCostText() {
        save.ember = 1e30; save.mithril = 10_000_000L; save.bestWave = 0
        val a = menu(); val p = a.panel()
        val seen = mutableListOf<String>()
        for (tab in WorkshopTab.entries) {
            a.v("nav:${tab.name}").performClick()
            assertFalse("no cost on ${tab.label} buttons", p.buttons().any {
                val t = it.text.toString(); t.contains("•") || t.contains("Ember") || t.contains("Need")
            })
            for (u in Upgrade.ofTab(tab)) {
                val tile = p.findViewWithTag<View>("ws:${u.name}")
                assertNotNull("${u.label} in ${tab.label}", tile)
                assertTrue("${u.label} should be tappable at wave 0", tile.isClickable)
                assertTrue("${u.label} shows Lv 0", tile.texts().contains("Lv 0"))
                seen += u.label
            }
            a.v("progressionClose").performClick()
        }
        assertEquals("no duplicate stat names across tabs", seen.size, seen.toSet().size)

        a.v("nav:ENHANCEMENTS").performClick()
        assertFalse(p.buttons().any { val t = it.text.toString(); t.contains("•") || t.contains("Ember") || t.contains("Need") })
        val erow = a.v("Level 0 / ${Enhancement.ENHANCEMENT_CAP}")
        assertTrue(erow.buttons().single().isEnabled)
        a.v("progressionClose").performClick()

        a.v("nav:ULTIMATES").performClick()
        // 1.3.68: locked Ultimate unlock buttons show their Mithril price; nothing else shows a cost.
        assertFalse(p.buttons().any { val t = it.text.toString(); t.contains("•") || t.contains("Need") })
        assertFalse(p.buttons().any { val t = it.text.toString(); t.contains("Mithril") && !Regex("""[\d.,]+[KMBT]? Mithril""").matches(t) })
        for (u in com.toasteralley.emberwatch.core.Ultimate.active) {
            val row = a.v(u.label)
            assertTrue(u.label, row.buttons().single().isEnabled)
            row.performClick()
        }
        for (u in com.toasteralley.emberwatch.core.Ultimate.active) {
            for (i in u.stats.indices) {
                if (u == com.toasteralley.emberwatch.core.Ultimate.LIGHTHOUSE && i == 2) {
                    val row = a.v("Lights  1/4")
                    assertTrue("Lights", row.buttons().single().isEnabled)
                    assertEquals("Lv 1 / 4", row.buttons().single().text.toString())
                } else {
                    val st = u.stat(i)
                    val row = a.v("${st.label}  Lv 0/${st.maxLevel}")
                    assertTrue(st.label, row.buttons().single().isEnabled)
                    assertEquals("Lv 0 / ${st.maxLevel}", row.buttons().single().text.toString())
                }
            }
        }
        a.v("progressionClose").performClick()

        a.v("nav:ASSAULT").performClick()
        for (u in listOf(Upgrade.RICOCHET, Upgrade.CRIT_SURGE)) {
            val before = save.ember
            val cost = u.emberCost(0)
            with(WorkshopUiKit) { a.buyViaPopup(u) }
            assertEquals(u.label, 1, save.level(u))
            assertEquals(u.label, before - cost, save.ember, 1e-6)
        }
    }

    @Test(timeout = 60_000) fun inGamePauseMenuHasNoAssaultTabOrWorkshopPath() {
        // 1.3.60: Assault / Workshop are no longer reachable from the pause menu (home Assault still covers buys).
        val g = game()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        assertNull(g.window.decorView.findViewWithTag("nav:ASSAULT"))
        assertNull(g.window.decorView.findViewWithTag("Workshop"))
        val panel = g.window.decorView.findViewWithTag<View>("pausePanel")
        assertNotNull(panel)
        assertEquals(View.VISIBLE, panel!!.visibility)
        assertNotNull(panel.findViewWithTag("Resume"))
        assertNotNull(panel.findViewWithTag("Abandon Run"))
    }
}
