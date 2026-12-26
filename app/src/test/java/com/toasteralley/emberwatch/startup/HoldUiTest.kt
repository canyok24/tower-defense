package com.toasteralley.emberwatch.startup

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.BulkPanel
import com.toasteralley.emberwatch.core.BulkTier
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopLabs
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.ui.MainMenuActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** Press-and-hold on real upgrade rows: 250 ms delay, 50 buys/s, in-place row updates, stop conditions, one toast. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class HoldUiTest {
    private val save get() = EmberwatchApp.instance.save
    private val looper get() = shadowOf(Looper.getMainLooper())
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { legacyUnlockedStage = 5; stageBestWave[1] = 100 /* opens the Research Bay */ }); ShadowToast.reset() }

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }
    private fun View.button(): Button { var b: Button? = null; fun w(v: View) { if (v is Button && v.tag == "rowButton") b = v; if (v is ViewGroup) for (i in 0 until v.childCount) w(v.getChildAt(i)) }; w(this); return b!! }
    private fun ev(action: Int, x: Float = 5f, y: Float = 5f) = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, x, y, 0)
    private fun idle(ms: Long) = looper.idleFor(Duration.ofMillis(ms))

    /** The Workshop tile itself is the tap and hold target (1.3.59: no details pop-up). */
    private fun android.app.Activity.buyButton(u: Upgrade): View = v("ws:${u.name}")
    private fun android.app.Activity.tileLevel(u: Upgrade): String = (v("ws:${u.name}").findViewWithTag<android.widget.TextView>("wsLevel")).text.toString()
    private fun android.app.Activity.assertNoPopup() = org.junit.Assert.assertNull("no details pop-up", window.decorView.findViewWithTag<View>("wsPopup"))

    @Test fun holdOnWorkshopTileBuysAt50PerSecondAfter250msAndUpdatesTheTileInPlace() {
        save.ember = 1e30
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        val buy = a.buyButton(u)
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN))
        idle(240); assertEquals("nothing before the 250 ms delay", 0, save.level(u))
        idle(20);  assertEquals("first buy at 250 ms", 1, save.level(u))
        idle(1000)
        val n = save.level(u)
        assertTrue("about 50 buys in the next second (was $n)", n in 49..53)
        assertSame("same tile while held", buy, a.v("ws:${u.name}"))
        assertEquals("Lv $n", a.tileLevel(u))
        a.assertNoPopup()
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_UP)); idle(100)
        assertEquals("release does not add a click on top", n, save.level(u))
        idle(500); assertEquals("nothing after release", n, save.level(u))
        assertEquals("tile after the final rebuild", "Lv $n", (a.v("ws:${u.name}").findViewWithTag<android.widget.TextView>("wsLevel")).text.toString())
    }

    @Test fun aQuickTapOnATileStillBuysExactlyOnce() {
        save.ember = 1e30
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        val buy = a.buyButton(u)
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN)); idle(80); buy.dispatchTouchEvent(ev(MotionEvent.ACTION_UP)); idle(400)
        assertEquals(1, save.level(u))
    }

    @Test fun holdUsesTheSelectedBuyAmountPerStep() {
        save.ember = 1e30; save.setBulkTier(BulkPanel.ASSAULT, BulkTier.X10)
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        val buy = a.buyButton(u)
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN)); idle(250 + 100)
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_UP)); idle(50)
        assertTrue("multiples of 10 levels (was ${save.level(u)})", save.level(u) % 10 == 0 && save.level(u) >= 50)
    }

    @Test fun holdStopsWhenBrokeWithOneToast() {
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        save.ember = u.emberCost(0) + u.emberCost(1) + u.emberCost(2) + 0.5     // exactly 3 levels
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val buy = a.buyButton(u)
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN)); idle(3000)
        assertEquals(3, save.level(u))
        assertEquals("one 'Not enough' toast, not one per tick", 1, ShadowToast.shownToastCount())
        assertEquals("Not enough Ember", ShadowToast.getTextOfLatestToast())
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_UP)); idle(100)
        assertEquals(3, save.level(u)); assertEquals(1, ShadowToast.shownToastCount())
    }

    @Test fun holdStopsWhenMaxedAndTheTileTurnsGold() {
        val u = Upgrade.RANGE; val cap = WorkshopLabs.effectiveMax(u, save)
        save.bestWave = 100; save.workshop[u.saveKey] = cap - 4; save.ember = 1e30
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val buy = a.buyButton(u)
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN)); idle(2000)
        assertEquals(cap, save.level(u)); assertEquals(0, ShadowToast.shownToastCount())
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_UP)); idle(100)
        a.assertNoPopup()
        assertEquals("MAXED", a.v("ws:${u.name}").findViewWithTag<android.widget.TextView>("wsMaxed").text.toString())
    }

    @Test fun movingTheFingerOffBuyStopsTheRepeat() {
        save.ember = 1e30
        val a = menu(); a.v("nav:ASSAULT").performClick()
        val u = Upgrade.ofTab(WorkshopTab.ASSAULT).first()
        val buy = a.buyButton(u)
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN)); idle(400)
        val n = save.level(u); assertTrue(n > 3)
        buy.dispatchTouchEvent(ev(MotionEvent.ACTION_MOVE, x = -80f, y = -80f)); idle(1000)
        assertEquals(n, save.level(u))
    }

    @Test fun holdOnAnEnhancementAndAnAncientRow() {
        save.ember = 1e30
        val a = menu(); a.v("nav:ENHANCEMENTS").performClick()
        val cap = com.toasteralley.emberwatch.core.Enhancement.ENHANCEMENT_CAP
        val row = a.v("Level 0 / $cap")
        row.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN)); idle(1250); row.dispatchTouchEvent(ev(MotionEvent.ACTION_UP)); idle(50)
        assertTrue("enhancement ${save.enhancement}", save.enhancement in 49..53)
    }

    @Test fun holdOnAResearchRowKeepsAddingLevelsToOneTimer() {
        save.ember = 1e30; save.researchSlotsUnlocked = 1
        val a = menu(); a.v("nav:RESEARCH").performClick(); looper.idle(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick(); looper.idle()
        val p = ResearchProject.OD_DAMAGE
        a.v(p.label).performClick(); looper.idle(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick(); looper.idle()          // starting closes the picker, so reopen the bay; 1.3.63: the start applies on tap, no pop-up
        assertEquals(1, save.activeResearch.single().targetLevel)
        val row = a.v(p.label)
        row.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN)); idle(250); idle(1000)
        row.dispatchTouchEvent(ev(MotionEvent.ACTION_UP)); idle(100)
        val act = save.activeResearch.single()               // still ONE timer in ONE slot
        assertEquals(p, act.project)
        assertTrue("levels queued ${act.targetLevel}", act.targetLevel in 50..54)
        assertEquals("time is the sum of the per-level times", act.targetLevel * 864_000L, act.endMs - act.startMs)
    }

    @Test fun holdOnAResearchRowStopsAtMaxedLine() {
        save.ember = 1e30; save.research[ResearchProject.OD_DAMAGE.saveKey] = 990
        val a = menu(); a.v("nav:RESEARCH").performClick(); looper.idle(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick(); looper.idle()
        a.v(ResearchProject.OD_DAMAGE.label).performClick(); looper.idle(); a.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick(); looper.idle()
        val row = a.v(ResearchProject.OD_DAMAGE.label)
        row.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN)); idle(3000)
        assertEquals(1000, save.activeResearch.single().targetLevel)
        row.dispatchTouchEvent(ev(MotionEvent.ACTION_UP)); idle(100)
    }
}
