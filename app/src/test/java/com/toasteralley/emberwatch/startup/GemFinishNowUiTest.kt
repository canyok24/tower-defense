package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.ActiveResearch
import com.toasteralley.emberwatch.core.GemPacks
import com.toasteralley.emberwatch.core.GemRush
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.ResearchActivity
import com.toasteralley.emberwatch.ui.StoreActivity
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
import org.robolectric.util.ReflectionHelpers

/** 1.3.39: Finish Now inside a researching Research Bay tile, and the five Gem packs in the Store. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class GemFinishNowUiTest {
    private val DAY = 86_400_000L
    private val app get() = EmberwatchApp.instance

    @Before fun fresh() { ReflectionHelpers.setField(app, "save", SaveData()) }

    private fun runningTempo(gems: Long) {
        val s = app.save
        s.bestWave = 500; s.gems = gems
        s.research[ResearchProject.WAVE_TEMPO.name] = 149
        val now = System.currentTimeMillis()
        s.activeResearch += ActiveResearch(ResearchProject.WAVE_TEMPO, 150, now, now + 120 * DAY, 0)
    }

    private fun View.all(): List<View> { val o = mutableListOf<View>(); fun w(v: View) { o += v; if (v is ViewGroup) for (i in 0 until v.childCount) w(v.getChildAt(i)) }; w(this); return o }
    private fun View.text() = all().filterIsInstance<TextView>().joinToString("\n") { it.text }
    private fun android.app.Activity.tile(p: ResearchProject) = window.decorView.all().first { it is ViewGroup && it.tag == p.label } as ViewGroup

    @Test fun finishNowButtonAppearsInsideTheRunningTileOnly() {
        runningTempo(gems = 10_000)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get()
        val tile = a.tile(ResearchProject.WAVE_TEMPO)
        val btn = tile.all().filterIsInstance<Button>().firstOrNull { it.tag == "finishNow" }
        assertNotNull("Finish Now must be inside the running tile", btn)
        assertTrue(btn!!.text.toString().startsWith("Finish Now"))
        assertTrue(btn.text.toString(), btn.text.toString().contains("7,43"))   // ~7,436 Gems
        assertTrue(btn.text.toString().endsWith("Gems"))
        assertTrue(btn.isEnabled)
        // exactly one researching line -> exactly one Finish Now in the whole screen
        assertEquals(1, a.window.decorView.all().count { it.tag == "finishNow" })
        // an idle tile has none
        val other = a.window.decorView.all().filter { it is ViewGroup && it.tag is String && it.tag != ResearchProject.WAVE_TEMPO.label }
            .firstOrNull { t -> (t as ViewGroup).all().any { it.tag == "rowButton" } }
        assertNotNull(other); assertNull((other as ViewGroup).all().firstOrNull { it.tag == "finishNow" })
    }

    @Test fun tappingFinishNowSpendsGemsFinishesAndPersists() {
        runningTempo(gems = 10_000)
        val price = GemRush.cost(120 * DAY)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get()
        a.tile(ResearchProject.WAVE_TEMPO).all().first { it.tag == "finishNow" }.performClick()
        assertEquals(10_000 - price, app.save.gems)
        assertEquals(150, app.save.level(ResearchProject.WAVE_TEMPO))
        assertTrue(app.save.activeResearch.isEmpty())
        val saved = SaveStore(ApplicationProvider.getApplicationContext()).load()
        assertEquals(150, saved.level(ResearchProject.WAVE_TEMPO)); assertEquals(10_000 - price, saved.gems)
        // the rebuilt tile no longer offers Finish Now and the freed slot shows empty
        assertNull(a.window.decorView.all().firstOrNull { it.tag == "finishNow" })
    }

    @Test fun notEnoughGemsLooksDarkAndDoesNothing() {
        runningTempo(gems = 100)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get()
        val btn = a.tile(ResearchProject.WAVE_TEMPO).all().first { it.tag == "finishNow" } as Button
        btn.performClick()
        assertEquals(100L, app.save.gems); assertEquals(149, app.save.level(ResearchProject.WAVE_TEMPO))
        assertEquals(1, app.save.activeResearch.size)
        assertNotNull(a.window.decorView.all().firstOrNull { it.tag == "finishNow" })
    }

    @Test fun storeListsAllFivePacksWithDefaultFlagged() {
        app.save.gems = 1_234
        val a = Robolectric.buildActivity(StoreActivity::class.java).setup().get()
        val t = a.window.decorView.text()
        for (p in GemPacks.ALL) {
            assertTrue("${p.title} missing\n$t", t.contains("${"%,d".format(p.gems)} Gems") && t.contains("${p.title} · \$${p.usd} pack"))
            assertTrue(t.contains(p.listPrice))
        }
        assertTrue(t.contains("DEFAULT PACK")); assertEquals(1, Regex("DEFAULT PACK").findAll(t).count())
        assertTrue(t.contains("Gems 1,234"))               // balance in the header
        assertTrue(t.contains("You have 1,234 Gems"))      // and in the Store note
        assertFalse(t.contains("Diamond"))
    }

    @Test fun billingIsWiredToCreditGemsAndIsIdempotent() {
        app.save.gems = 0
        val grant = app.billing.gemGrant!!
        assertEquals(750L, grant("tok-1", listOf("gems_750")))
        assertEquals(0L, grant("tok-1", listOf("gems_750")))
        assertEquals(750L, app.save.gems)
        assertEquals(750L, SaveStore(ApplicationProvider.getApplicationContext()).load().gems)   // persisted
    }
}
