package com.toasteralley.emberwatch.startup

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

    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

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
        val bar = a.v("navBar") as LinearLayout
        assertEquals(View.VISIBLE, bar.visibility)
        assertEquals(listOf("ASSAULT", "SHIELD", "LEDGER", "ULTIMATES", "EMBERFORGE", "RESEARCH"), NavTab.entries.map { it.label })
        assertEquals("internal key unchanged", "ENHANCEMENTS", NavTab.ENHANCEMENTS.name)
        assertEquals(listOf("nav:ASSAULT", "nav:SHIELD", "nav:LEDGER", "nav:ULTIMATES", "nav:ENHANCEMENTS", "nav:RESEARCH"), (0 until bar.childCount).map { bar.getChildAt(it).tag })
        for (i in 0 until bar.childCount) {
            val cell = bar.getChildAt(i) as LinearLayout
            val img = cell.getChildAt(0) as ImageView
            assertNotNull("icon ${NavTab.entries[i].label}", img.drawable)
            assertEquals(NavTab.entries[i].label, (cell.getChildAt(1) as TextView).text.toString())
            assertTrue("touch target >= 48dp", cell.minimumHeight >= (48 * ctx.resources.displayMetrics.density).toInt())
            assertTrue(cell.contentDescription.isNotEmpty())
        }
        assertNull("old home research button is gone", a.window.decorView.findViewWithTag("research"))
        assertNull("old Workshop button is gone", a.window.decorView.findViewWithTag("workshop"))
    }

    @Test(timeout = 60_000) @Config(qualifiers = "w320dp-h480dp-port") fun sixTabsFitAndStayVisibleOnASmallPhone() {
        val a = menu()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val bar = a.v("navBar") as LinearLayout
        assertTrue("bar laid out", bar.height > 0 && bar.width > 0)
        val loc = IntArray(2); bar.getLocationInWindow(loc)
        assertTrue("bar inside the window", loc[1] + bar.height <= a.window.decorView.height + 1)
        var total = 0
        for (i in 0 until bar.childCount) { val w = bar.getChildAt(i).width; assertTrue("cell $i has width", w > 0); total += w }
        assertTrue("six cells share the width", total <= bar.width)
        assertTrue("home content scrolls above the bar", a.v("homeScroll") is android.widget.ScrollView)
        assertEquals("bar starts at the left edge", 0, loc[0])
        assertEquals("bar background spans the window", a.window.decorView.width, bar.width)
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
        assertTrue("slots listed", p.texts().any { it.startsWith("Slot 1") })
        assertNull(a.window.decorView.findViewWithTag("bulkSelector"))
        a.v("progressionClose").performClick()
    }

    @Test(timeout = 60_000) fun enhancementsPanelShowsLevelMultiplierAndBuysWithBulkTiers() {
        save.bestWave = 40; save.ember = 1e15
        val a = menu(); val p = a.panel()
        a.v("nav:ENHANCEMENTS").performClick()
        val t = p.texts()
        assertTrue(t.joinToString("\n"), t.any { it.contains("Emberforge Lv 0") })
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
        assertTrue(p.texts().any { it.contains("Emberforge Lv 11") }); assertTrue(p.texts().any { it.contains("×${"%.2f".format(Enhancement.multiplier(11))}") })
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

    @Test(timeout = 60_000) fun bulkSelectorHasSixSegmentsInOrderAndRememberedPerPanel() {
        val a = menu(); val p = a.panel()
        a.v("nav:ASSAULT").performClick()
        val strip = a.v("bulkSelector") as LinearLayout
        assertEquals(listOf("x1", "x10", "x25", "x50", "x100", "Max"), (0 until strip.childCount).map { (strip.getChildAt(it) as TextView).text.toString() })
        assertTrue(a.v("bulk:x1").isSelected)
        a.v("bulk:x100").performClick()
        assertEquals(BulkTier.X100, save.bulkTier(BulkPanel.ASSAULT)); assertTrue(a.v("bulk:x100").isSelected)
        a.v("progressionClose").performClick()
        a.v("nav:SHIELD").performClick(); assertTrue("SHIELD keeps its own tier", a.v("bulk:x1").isSelected)
        a.v("bulk:Max").performClick(); a.v("progressionClose").performClick()
        a.v("nav:ASSAULT").performClick(); assertTrue("ASSAULT remembered x100", a.v("bulk:x100").isSelected)
        assertEquals(BulkTier.X100, SaveStore(ctx).load().bulkTier(BulkPanel.ASSAULT))
        assertEquals(BulkTier.MAX, SaveStore(ctx).load().bulkTier(BulkPanel.SHIELD))
        assertEquals(1, p.texts().count { it == "Assault" })
    }

    @Test(timeout = 60_000) fun oneTapBuysTheTierAndTheLabelShowsLevelsAndTotal() {
        save.ember = 1e15
        val a = menu(); val p = a.panel()
        a.v("nav:ASSAULT").performClick(); a.v("bulk:x10").performClick()
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        val cap = WorkshopLabs.effectiveMax(u, save)
        val expected = (0 until 10).sumOf { u.emberCost(it) }
        val row = a.v("${u.label}  Lv 0/$cap")
        assertTrue(row.texts().joinToString("|"), row.texts().any { it == "Lv 0 / $cap" })
        assertFalse("no cost on the button", row.texts().any { it.contains("•") || it.contains("Ember") })
        val before = save.ember
        row.performClick()
        assertEquals(10, save.level(u)); assertEquals(before - expected, save.ember, 1e-3)
        assertNotNull(p.findViewWithTag<View>("${u.label}  Lv 10/$cap"))
        // Max stops at affordability
        a.v("bulk:Max").performClick()
        save.ember = (10 until 25).sumOf { u.emberCost(it) } + 1
        a.v("${u.label}  Lv 10/$cap").performClick()
        assertEquals(25, save.level(u))
    }

    @Test(timeout = 60_000) fun researchTileQueuesOneLevelFromThePanel() {
        save.ember = 1e12; save.bestWave = 100
        val a = menu(); val p = a.panel()
        a.v("nav:RESEARCH").performClick()
        assertNull("no buy-amount chips in the Bay", a.window.decorView.findViewWithTag("bulkSelector"))
        val cap = com.toasteralley.emberwatch.core.ResearchProject.LAB_DAMAGE.maxLevel
        val row = a.v(com.toasteralley.emberwatch.core.ResearchProject.LAB_DAMAGE.label)
        val btn = row.buttons().single { it.tag == "rowButton" }
        assertEquals("Lv 0 / $cap", btn.text.toString())
        assertFalse("no cost or +N on the button (was '${btn.text}')", btn.text.contains("+") || btn.text.contains("•") || btn.text.contains("Ember"))
        assertFalse("no Next-cost in the row", row.texts().any { it.contains("•") || Regex("""Next:.*Ember""").containsMatchIn(it) })
        assertTrue("time is shown", row.texts().any { "Next" in it })
        row.performClick()
        assertEquals(1, save.activeResearch.size); assertEquals(1, save.activeResearch[0].targetLevel)
        assertTrue(p.texts().any { it.contains("Running: Lv 1") })
    }

    @Test(timeout = 60_000) fun autoRestartRowAppearsInResearchMainTab() {
        save.ember = 1e12; save.bestWave = 100
        val a = menu(); a.v("nav:RESEARCH").performClick()
        assertNotNull(a.panel().findViewWithTag<View>("Auto Restart"))
        assertNull("toggle hidden while locked", a.panel().findViewWithTag<View>("Auto restart: ON"))
        save.research["AUTO_RESTART"] = 2
        a.panel().rebuild()
        a.v("Auto restart: ON").performClick(); assertFalse(save.autoRestart)
        assertNotNull(a.panel().findViewWithTag<View>("Auto restart: OFF"))
    }

    @Test(timeout = 60_000) fun ghostGarrisonRowAndToggleAppearInResearchMainTab() {
        save.ember = 1e12; save.bestWave = 100
        val a = menu(); a.v("nav:RESEARCH").performClick()
        assertNotNull(a.panel().findViewWithTag<View>("Ghost Garrison"))
        assertNull("toggle hidden while locked", a.panel().findViewWithTag<View>("Ghost Garrison: ON"))
        save.research["GHOST_GARRISON"] = 2
        a.panel().rebuild()
        a.v("Ghost Garrison: ON").performClick(); assertFalse(save.backgroundPlay)
        assertNotNull(a.panel().findViewWithTag<View>("Ghost Garrison: OFF"))
    }

    // ---- during battle ----
    private fun game(): GameActivity = Robolectric.buildActivity(GameActivity::class.java).setup().get()

    @Test(timeout = 60_000) fun inGamePauseOverlayHasTheSameSixTabsIncludingResearch() {
        save.ember = 1e12; save.bestWave = 40
        val g = game()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val decor = g.window.decorView
        val dw = if (decor.width > 0) decor.width else g.resources.displayMetrics.widthPixels
        val dh = if (decor.height > 0) decor.height else g.resources.displayMetrics.heightPixels
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(dw, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dh, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, decor.measuredWidth, decor.measuredHeight)
        val bar = g.v("navBar") as LinearLayout
        assertEquals(listOf("nav:ASSAULT", "nav:SHIELD", "nav:LEDGER", "nav:ULTIMATES", "nav:ENHANCEMENTS", "nav:RESEARCH"), (0 until bar.childCount).map { bar.getChildAt(it).tag })
        val loc = IntArray(2); bar.getLocationInWindow(loc)
        assertEquals("pause bar starts at the left edge", 0, loc[0])
        assertEquals("pause bar spans the window", decor.width, bar.width)
        val p = g.panel()
        for (t in NavTab.entries) {
            g.v("nav:${t.name}").performClick()
            assertEquals(View.VISIBLE, p.visibility); assertEquals(t.panel, p.current)
            g.onBackPressedDispatcher.onBackPressed(); assertEquals(View.GONE, p.visibility)
        }
        g.v("nav:RESEARCH").performClick(); assertEquals(BulkPanel.RESEARCH, p.current)
        g.v("progressionClose").performClick()
        // a buy during the run reaches the live engine
        g.v("nav:ENHANCEMENTS").performClick(); g.v("bulk:x10").performClick()
        g.v("Level 0 / ${Enhancement.ENHANCEMENT_CAP}").performClick()
        assertEquals(10, save.enhancement)
        assertEquals(10, ReflectionHelpers.getField<Int>(engine, "enhancementLevel"))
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

    @Test(timeout = 60_000) fun assaultShopHidesRetiredNamesAndShowsFireRate() {
        save.ember = 1e15
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val tags = a.panel().tags()
        assertTrue(tags.any { it.startsWith("Fire Rate  Lv") })
        assertFalse(tags.any { it.startsWith("Attack Speed") })
        for (n in listOf("Crit Chance", "Crit Factor", "Multishot", "Rapid Fire", "Rend Armor", "Bounce Shot", "Super Crit")) {
            assertFalse(n, tags.any { it == n || it.startsWith("$n  Lv") || it.startsWith("$n (") })
        }
        assertTrue(tags.any { it.startsWith("Ricochet  Lv") })
        assertTrue(tags.any { it.startsWith("Echo Reach  Lv") })
        assertTrue(tags.any { it.startsWith("Crit Surge  Lv") })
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
                val cap = WorkshopLabs.effectiveMax(u, save)
                val row = p.findViewWithTag<View>("${u.label}  Lv 0/$cap")
                assertNotNull("${u.label} in ${tab.label}", row)
                val btn = row.buttons().single()
                assertTrue("${u.label} should be enabled at wave 0", btn.isEnabled)
                assertEquals("${u.label} ${btn.text}", "Lv 0 / $cap", btn.text.toString())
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
        assertFalse(p.buttons().any { val t = it.text.toString(); t.contains("•") || t.contains("Mithril") || t.contains("Need") })
        for (u in com.toasteralley.emberwatch.core.Ultimate.active) {
            val row = a.v("${u.label} (locked)")
            assertTrue(u.label, row.buttons().single().isEnabled)
            row.performClick()
        }
        for (u in com.toasteralley.emberwatch.core.Ultimate.active) {
            for (i in 0 until 3) {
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
            val cap = WorkshopLabs.effectiveMax(u, save)
            val before = save.ember
            val cost = u.emberCost(0)
            a.v("${u.label}  Lv 0/$cap").performClick()
            assertEquals(u.label, 1, save.level(u))
            assertEquals(u.label, before - cost, save.ember, 1e-6)
        }
    }

    @Test(timeout = 60_000) fun inGamePauseAssaultHidesRetiredAndBuysRicochet() {
        save.ember = 1e15; save.bestWave = 0
        val g = game()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        g.v("nav:ASSAULT").performClick()
        val tags = g.panel().tags()
        assertTrue(tags.any { it.startsWith("Fire Rate  Lv") })
        for (n in listOf("Crit Chance", "Crit Factor", "Multishot", "Rapid Fire", "Rend Armor", "Attack Speed", "Bounce Shot", "Super Crit")) {
            assertFalse(n, tags.any { it == n || it.startsWith("$n  Lv") })
        }
        val u = Upgrade.RICOCHET
        val cap = WorkshopLabs.effectiveMax(u, save)
        g.v("${u.label}  Lv 0/$cap").performClick()
        assertEquals(1, save.level(u))
        val stats = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.TowerStats>(engine, "stats")
        assertTrue(stats.bounces >= 2)
    }
}
