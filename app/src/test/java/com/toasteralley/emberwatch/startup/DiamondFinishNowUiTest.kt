package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.ActiveResearch
import com.toasteralley.emberwatch.core.DiamondPacks
import com.toasteralley.emberwatch.core.DiamondRush
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.WaveTempo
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers

/** 1.3.39: Finish Now inside a researching Research Bay tile, and the five Diamond packs in the Store. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class DiamondFinishNowUiTest {
    private val DAY = 86_400_000L
    private val app get() = EmberwatchApp.instance

    @Before fun fresh() { ReflectionHelpers.setField(app, "save", SaveData()) }

    /** Fewer Diamonds than the L24 → L25 Finish Now price (about 323 Diamonds), so the shortfall layout shows. */
    private val shortDiamonds = 100L
    private fun shortBalanceText() = "Your Diamonds: " + shortDiamonds
    private fun diamondsCostText() = "Cost: " + java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(DiamondRush.cost(WaveTempo.durationMs(24))) + " Diamonds"

    private fun runningTempo(diamonds: Long) {
        val s = app.save
        s.bestWave = 500; s.diamonds = diamonds
        s.research[ResearchProject.WAVE_TEMPO.saveKey] = 24
        val now = System.currentTimeMillis()
        s.activeResearch += ActiveResearch(ResearchProject.WAVE_TEMPO, 25, now, now + WaveTempo.durationMs(24), 0)
    }

    private fun View.all(): List<View> { val o = mutableListOf<View>(); fun w(v: View) { o += v; if (v is ViewGroup) for (i in 0 until v.childCount) w(v.getChildAt(i)) }; w(this); return o }
    private fun View.text() = all().filterIsInstance<TextView>().joinToString("\n") { it.text }
    private fun android.app.Activity.tile(p: ResearchProject) = window.decorView.all().first { it is ViewGroup && it.tag == p.label } as ViewGroup

    private fun dialogCard(): View {
        val d = ShadowDialog.getLatestDialog()
        assertNotNull("Finish Now popup should be open", d)
        assertTrue(d.isShowing)
        return d.window!!.decorView.all().first { it.tag == "finishNowDialog" }
    }
    private fun View.byTag(tag: String) = all().firstOrNull { it.tag == tag }

    @Test fun finishNowButtonIsCleanInsideTheRunningTileOnly() {
        runningTempo(diamonds = 10_000)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get().also { ra -> ra.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick() }
        val tile = a.tile(ResearchProject.WAVE_TEMPO)
        val btn = tile.all().filterIsInstance<Button>().firstOrNull { it.tag == "finishNow" }
        assertNotNull("Finish Now must be inside the running tile", btn)
        assertEquals("clean label, no Diamond count", "Finish Now", btn!!.text.toString())
        assertTrue(btn.isEnabled && btn.isClickable)
        assertFalse("no Diamond number anywhere in the tile", tile.text().contains("Diamonds") || tile.text().any { it == ',' } && tile.text().contains("7,4"))
        assertEquals(1, a.window.decorView.all().count { it.tag == "finishNow" })
        val other = a.window.decorView.all().filter { it is ViewGroup && it.tag is String && it.tag != ResearchProject.WAVE_TEMPO.label }
            .firstOrNull { t -> (t as ViewGroup).all().any { it.tag == "rowButton" } }
        assertNotNull(other); assertNull((other as ViewGroup).all().firstOrNull { it.tag == "finishNow" })
    }

    @Test fun finishNowStaysTappableEvenWithZeroDiamonds() {
        runningTempo(diamonds = 0)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get().also { ra -> ra.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick() }
        val btn = a.tile(ResearchProject.WAVE_TEMPO).all().first { it.tag == "finishNow" } as Button
        assertTrue(btn.isEnabled)
        btn.performClick()
        assertNotNull(dialogCard())
        assertEquals(0L, app.save.diamonds); assertEquals(24, app.save.level(ResearchProject.WAVE_TEMPO))
    }

    @Test fun tappingFinishNowOpensThePopupShowingCostAndBalanceWithoutSpending() {
        runningTempo(diamonds = 20_000)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get().also { ra -> ra.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick() }
        a.tile(ResearchProject.WAVE_TEMPO).all().first { it.tag == "finishNow" }.performClick()
        val card = dialogCard()
        val t = card.text()
        assertTrue(t, t.contains("Wave Tempo · L24 → L25"))
        assertTrue(t, t.contains("Time remaining: 22h"))
        assertEquals(diamondsCostText(), (card.byTag("finishNowCost") as TextView).text.toString())
        assertEquals("Your Diamonds: 20,000", (card.byTag("finishNowBalance") as TextView).text.toString())
        assertNull("no shortfall line when affordable", card.byTag("finishNowNeed"))
        assertNull(card.byTag("finishNowGetDiamonds"))
        assertNotNull(card.byTag("finishNowConfirm")); assertNotNull(card.byTag("finishNowCancel"))
        assertEquals("opening the popup spends nothing", 20_000L, app.save.diamonds)
        assertEquals(1, app.save.activeResearch.size)
        // Cancel: closes, nothing changes
        card.byTag("finishNowCancel")!!.performClick()
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
        assertEquals(20_000L, app.save.diamonds); assertEquals(24, app.save.level(ResearchProject.WAVE_TEMPO))
    }

    @Test fun confirmingWithEnoughDiamondsSpendsFinishesAndPersists() {
        runningTempo(diamonds = 20_000)
        val price = DiamondRush.cost(WaveTempo.durationMs(24))
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get().also { ra -> ra.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick() }
        a.tile(ResearchProject.WAVE_TEMPO).all().first { it.tag == "finishNow" }.performClick()
        dialogCard().byTag("finishNowConfirm")!!.performClick()
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
        assertEquals(20_000 - price, app.save.diamonds)
        assertEquals(25, app.save.level(ResearchProject.WAVE_TEMPO))
        assertTrue(app.save.activeResearch.isEmpty())
        val saved = SaveStore(ApplicationProvider.getApplicationContext()).load()
        assertEquals(25, saved.level(ResearchProject.WAVE_TEMPO)); assertEquals(20_000 - price, saved.diamonds)
        assertNull(a.window.decorView.all().firstOrNull { it.tag == "finishNow" })   // list refreshed
    }

    @Test fun shortOnDiamondsShowsHowManyMoreAreNeededAndNeverDeducts() {
        runningTempo(diamonds = shortDiamonds)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get().also { ra -> ra.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick() }
        a.tile(ResearchProject.WAVE_TEMPO).all().first { it.tag == "finishNow" }.performClick()
        val card = dialogCard()
        assertEquals(diamondsCostText(), (card.byTag("finishNowCost") as TextView).text.toString())
        assertEquals(shortBalanceText(), (card.byTag("finishNowBalance") as TextView).text.toString())
        assertEquals("Need " + java.text.NumberFormat.getIntegerInstance(java.util.Locale.US).format(DiamondRush.cost(WaveTempo.durationMs(24)) - shortDiamonds) + " more Diamonds", (card.byTag("finishNowNeed") as TextView).text.toString())
        assertNull("no way to confirm without Diamonds", card.byTag("finishNowConfirm"))
        assertNotNull(card.byTag("finishNowCancel"))
        // Get Diamonds opens the Store
        card.byTag("finishNowGetDiamonds")!!.performClick()
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
        val next = shadowOf(app).nextStartedActivity
        assertEquals(StoreActivity::class.java.name, next.component!!.className)
        assertEquals(shortDiamonds, app.save.diamonds); assertEquals(24, app.save.level(ResearchProject.WAVE_TEMPO))
        assertEquals(1, app.save.activeResearch.size)
    }

    @Test fun slotRowFinishNowOpensTheSamePopup() {
        runningTempo(diamonds = shortDiamonds)
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().get()
        val slotBtn = a.window.decorView.findViewWithTag<android.view.View>("bayFinish:0") ?: a.window.decorView.all().first { (it.tag as? String)?.startsWith("bayFinish:") == true }
        slotBtn.performClick()
        val card = dialogCard()
        assertEquals(diamondsCostText(), (card.byTag("finishNowCost") as TextView).text.toString())
        assertNotNull(card.byTag("finishNowGetDiamonds"))
        assertEquals(shortDiamonds, app.save.diamonds)
    }

    @Test fun popupHandlesQueuedBatches() {
        runningTempo(diamonds = 100)
        val a0 = app.save.activeResearch[0]
        app.save.activeResearch[0] = a0.copy(targetLevel = 25)
        app.save.research[ResearchProject.WAVE_TEMPO.saveKey] = 21
        val f = com.toasteralley.emberwatch.ui.FinishNowDialog.facts(ResearchProject.WAVE_TEMPO)!!
        assertEquals("Wave Tempo · L21 → L25 (4 levels queued)", f.transition)
        assertFalse(f.enough); assertEquals(f.cost - 100, f.missing)
    }

    @Test fun storeListsAllFivePacksWithDefaultFlagged() {
        app.save.diamonds = 1_234
        val a = Robolectric.buildActivity(StoreActivity::class.java).setup().get()
        val t = a.window.decorView.text()
        for (p in DiamondPacks.ALL) {
            assertTrue("${p.title} missing\n$t", t.contains("${"%,d".format(p.diamonds)} Diamonds") && t.contains("${p.title} · \$${p.usd} pack"))
            assertTrue(t.contains(p.listPrice))
        }
        assertTrue(t.contains("DEFAULT PACK")); assertEquals(1, Regex("DEFAULT PACK").findAll(t).count())
        assertTrue(t.contains("Diamonds 1,234"))               // balance in the header
        assertTrue(t.contains("You have 1,234 Diamonds"))      // and in the Store note
        assertFalse(t.contains("Gem"))   // old currency name is gone
    }

    @Test fun billingIsWiredToCreditDiamondsAndIsIdempotent() {
        app.save.diamonds = 0
        val grant = app.billing.diamondGrant!!
        assertEquals(750L, grant("tok-1", listOf("gems_750")))
        assertEquals(0L, grant("tok-1", listOf("gems_750")))
        assertEquals(750L, app.save.diamonds)
        assertEquals(750L, SaveStore(ApplicationProvider.getApplicationContext()).load().diamonds)   // persisted
    }
}
