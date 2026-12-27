package com.toasteralley.emberwatch.startup

import com.toasteralley.emberwatch.core.WorkshopUnlocks
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.ActiveResearch
import com.toasteralley.emberwatch.core.DiamondPerk
import com.toasteralley.emberwatch.core.Enhancement
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.game.GameView
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.PerksActivity
import com.toasteralley.emberwatch.ui.ProgressionPanel
import com.toasteralley.emberwatch.ui.ResearchActivity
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

/**
 * 1.3.63: the only pop-ups left for spending are the Diamond ones: Finish Now with Diamonds in the Research Bay (Diamond-cost card).
 * Every Assault / Shield / Vault upgrade (Workshop and in-run) applies on tap with no pop-up, and starting a
 * Research Bay research applies on tap with no Okay confirm pop-up.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class PopupRulesTest {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    @Before fun fresh() { ReflectionHelpers.setField(app, "save", SaveData().apply { ember = 1e15; diamonds = 1_000_000; mithril = 100_000; bestWave = 5000; stageBestWave[1] = 5000 /* opens the Research Bay (Stage 1 Wave 40) */; WorkshopUnlocks.unlockAll(this) }) }

    private fun View.all(): List<View> { val o = mutableListOf<View>(); fun w(v: View) { o += v; if (v is ViewGroup) for (i in 0 until v.childCount) w(v.getChildAt(i)) }; w(this); return o }
    private fun android.app.Activity.v(tag: String): View = window.decorView.all().first { it.tag == tag }
    private fun android.app.Activity.has(tag: String) = window.decorView.all().any { it.tag == tag }
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun latestDialogCard(tag: String): View? {
        val d = ShadowDialog.getLatestDialog() ?: return null
        if (!d.isShowing) return null
        return d.window!!.decorView.all().firstOrNull { it.tag == tag }
    }
    private fun showingDialogs(): Int = ShadowDialog.getShownDialogs().count { it.isShowing }
    private fun android.app.Activity.assertNoUpgradePopup(where: String, dialogsBefore: Int = 0) {
        for (t in listOf("wsPopup", "wsPopupCard", "wsBuy", "wsPopupClose", "researchStartDialog")) assertFalse("$where: $t shown", has(t))
        assertNull("$where: research start dialog", latestDialogCard("researchStartDialog"))
        assertNull("$where: finish now dialog", latestDialogCard("finishNowDialog"))
        assertEquals("$where: no dialog opened by the tap", dialogsBefore, showingDialogs())
    }
    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()

    @Test fun everyWorkshopTileInAssaultShieldAndVaultBuysOnTapWithNoPopup() {
        val a = menu()
        var tapped = 0
        for ((nav, tab) in listOf("ASSAULT" to WorkshopTab.ASSAULT, "SHIELD" to WorkshopTab.SHIELD, "LEDGER" to WorkshopTab.LEDGER)) {
            a.v("nav:$nav").performClick(); idle()
            val ups = Upgrade.ofTab(tab)
            assertTrue("$nav has upgrades", ups.isNotEmpty())
            for (u in ups) {
                val before = save.level(u); val ember = save.ember
                val dialogs = showingDialogs()
                a.v("ws:${u.name}").performClick(); idle()
                assertTrue("$nav / ${u.label}: tap applies the upgrade (${before} -> ${save.level(u)})", save.level(u) > before)
                assertTrue("$nav / ${u.label}: Ember spent", save.ember < ember)
                a.assertNoUpgradePopup("$nav / ${u.label}", dialogs)
                assertEquals("Lv ${save.level(u)}", (a.v("ws:${u.name}").all().first { it.tag == "wsLevel" } as android.widget.TextView).text.toString())
                tapped++
            }
            a.v("progressionClose").performClick(); idle()
        }
        assertTrue("covered every sub-tab tile", tapped >= 3)
    }

    @Test fun inRunWorkshopPanelTilesBuyOnTapWithNoPopup() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val panel = g.v("progressionPanel") as ProgressionPanel
        for (p in listOf(com.toasteralley.emberwatch.core.BulkPanel.ASSAULT, com.toasteralley.emberwatch.core.BulkPanel.SHIELD, com.toasteralley.emberwatch.core.BulkPanel.LEDGER)) {
            panel.open(p); idle()
            val tab = when (p) {
                com.toasteralley.emberwatch.core.BulkPanel.ASSAULT -> WorkshopTab.ASSAULT
                com.toasteralley.emberwatch.core.BulkPanel.SHIELD -> WorkshopTab.SHIELD
                else -> WorkshopTab.LEDGER
            }
            for (u in Upgrade.ofTab(tab)) {
                val before = save.level(u)
                val dialogs = showingDialogs()
                g.v("ws:${u.name}").performClick(); idle()
                assertTrue("in-run $p / ${u.label}: tap applies", save.level(u) > before)
                g.assertNoUpgradePopup("in-run $p / ${u.label}", dialogs)
            }
            panel.close(); idle()
        }
    }

    @Test fun inRunCashUpgradeCellsBuyOnTapWithNoPopup() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val engine = ReflectionHelpers.getField<GameEngine>(g, "engine")
        val view = g.window.decorView.all().filterIsInstance<GameView>().first()
        ReflectionHelpers.callInstanceMethod<Unit>(view, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, 1080), ReflectionHelpers.ClassParameter.from(Int::class.java, 2400))
        synchronized(engine) { engine.debugAddCash(1e15) }
        var clock = SystemClock.uptimeMillis()
        fun ev(action: Int, x: Float, y: Float, dt: Long = 0): MotionEvent { clock += dt; return MotionEvent.obtain(clock, clock, action, x, y, 0) }
        fun tap(x: Float, y: Float) { view.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, x, y)); view.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, x, y, 40)); idle() }
        val tabs = ReflectionHelpers.getField<List<android.graphics.RectF>>(view, "tabBtns")
        for (t in WorkshopTab.entries) {
            val r = tabs[WorkshopTab.entries.indexOf(t)]; tap(r.centerX(), r.centerY())
            assertEquals(t, view.currentTab())
            val grid = view.gridViewRect()
            for ((i, u) in Upgrade.ofTab(t).withIndex()) {
                val c = view.visibleCellRect(i)
                if (c.centerY() < grid.top || c.centerY() > grid.bottom) continue   // off-screen rows need a scroll; visible ones are checked
                val before = engine.runLevel(u)
                val dialogs = showingDialogs()
                tap(c.centerX(), c.centerY())
                assertTrue("in-run cash $t / ${u.label}: tap buys", engine.runLevel(u) > before)
                g.assertNoUpgradePopup("in-run cash $t / ${u.label}", dialogs)
            }
        }
    }

    @Test fun ancientsAndForgeRowsBuyOnTapWithNoPopup() {
        val a = menu()
        a.v("nav:ENHANCEMENTS").performClick(); idle()
        val e0 = save.enhancement
        a.v("Level $e0 / ${Enhancement.ENHANCEMENT_CAP}").performClick(); idle()
        assertEquals(e0 + 1, save.enhancement)
        a.assertNoUpgradePopup("The Forge")
        a.v("progressionClose").performClick(); idle()

        a.v("nav:ANCIENTS").performClick(); idle()
        val u = Ancient.active.first()
        val cards = a.window.decorView.all().filter { it.tag == u.label }
        assertTrue("locked ancient row", cards.isNotEmpty())
        cards.first().performClick(); idle()
        a.assertNoUpgradePopup("Ancients unlock")
    }

    private fun researchTile(a: android.app.Activity, p: ResearchProject) = a.window.decorView.all().first { it is ViewGroup && it.tag == p.label }

    @Test fun startingAResearchAppliesOnTapWithNoPopup() {
        val a = menu(); a.v("nav:RESEARCH").performClick(); idle(); if (a.has("bay:0")) { a.v("bay:0").performClick(); idle() }
        val p = ResearchProject.LAB_DAMAGE
        val ember = save.ember
        val dialogs = showingDialogs()
        researchTile(a, p).performClick(); idle()
        a.assertNoUpgradePopup("research start", dialogs)
        assertEquals("research starts on tap", 1, save.activeResearch.size)
        assertEquals(p, save.activeResearch[0].project)
        assertTrue(save.ember < ember)
    }

    @Test fun startingAResearchFromTheResearchScreenAppliesOnTapWithNoPopup() {
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get(); if (a.has("bay:0")) { a.v("bay:0").performClick(); idle() }
        val p = ResearchProject.LAB_DAMAGE
        val dialogs = showingDialogs()
        researchTile(a, p).performClick(); idle()
        a.assertNoUpgradePopup("research screen start", dialogs)
        assertEquals(1, save.activeResearch.size)
    }

    @Test fun addingLevelsToARunningResearchNeedsNoPopup() {
        val p = ResearchProject.LAB_DAMAGE
        val now = System.currentTimeMillis()
        save.activeResearch += ActiveResearch(p, 1, now, now + 3_600_000L, 0)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get(); if (a.has("bay:0")) { a.v("bay:0").performClick(); idle() }
        researchTile(a, p).performClick(); idle()
        assertNull("no start pop-up for a running line", latestDialogCard("researchStartDialog"))
        assertEquals(2, save.activeResearch.single().targetLevel)
    }

    @Test fun finishNowStillShowsTheDiamondCostPopup() {
        val p = ResearchProject.LAB_DAMAGE
        val now = System.currentTimeMillis()
        save.activeResearch += ActiveResearch(p, 1, now, now + 3_600_000L, 0)
        val a = menu(); a.v("nav:RESEARCH").performClick(); idle(); if (a.has("bay:0")) { a.v("bay:0").performClick(); idle() }
        val diamonds = save.diamonds
        researchTile(a, p).all().first { it.tag == "finishNow" }.performClick(); idle()
        val card = latestDialogCard("finishNowDialog")
        assertNotNull("Finish Now Diamond-cost pop-up", card)
        assertTrue((card!!.all().first { it.tag == "finishNowCost" } as android.widget.TextView).text.contains("Diamonds"))
        assertEquals("nothing spent by opening the pop-up", diamonds, save.diamonds)
        assertEquals(1, save.activeResearch.size)
        // Confirming pays the Diamonds and completes the research.
        card.all().first { it.tag == "finishNowConfirm" }.performClick(); idle()
        assertTrue("Diamonds spent on confirm", save.diamonds < diamonds)
        assertTrue(save.activeResearch.none { it.project == p })
    }

    @Test fun finishNowFromTheResearchScreenStillShowsTheDiamondCostPopup() {
        val p = ResearchProject.LAB_DAMAGE
        val now = System.currentTimeMillis()
        save.activeResearch += ActiveResearch(p, 1, now, now + 3_600_000L, 0)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get(); if (a.has("bay:0")) { a.v("bay:0").performClick(); idle() }
        researchTile(a, p).all().first { it.tag == "finishNow" }.performClick(); idle()
        assertNotNull("Finish Now Diamond-cost pop-up", latestDialogCard("finishNowDialog"))
    }

    /**
     * Diamond purchases (Diamond Perks, Research Bay slot unlocks) have never had a confirmation pop-up in Emberwatch: they buy
     * on tap. 1.3.63 leaves that behaviour as it is (no new pop-up is added) and checks a Diamond purchase spends Diamonds.
     */
    @Test fun diamondPurchasesKeepTheirExistingOnTapBehaviour() {
        val a = Robolectric.buildActivity(PerksActivity::class.java).setup().get()
        val perk = DiamondPerk.entries.first()
        val diamonds = save.diamonds
        val row = a.window.decorView.all().firstOrNull { v -> v.isClickable && v.all().any { it is android.widget.TextView && it.text.startsWith(perk.label) } }
        assertNotNull("diamond perk row", row)
        row!!.performClick(); idle()
        assertTrue("Diamond Perk bought on tap", save.diamonds < diamonds)
        assertEquals(1, save.level(perk))
        assertNull(latestDialogCard("researchStartDialog"))

        val bay = ResearchBay(save)
        val before = save.diamonds
        val slots = bay.slotsUnlocked
        assertTrue(bay.unlockNextSlot())
        assertEquals(slots + 1, bay.slotsUnlocked)
        assertTrue(save.diamonds < before)
    }
}
