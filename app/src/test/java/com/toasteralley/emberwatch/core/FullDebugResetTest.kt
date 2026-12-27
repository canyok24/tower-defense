package com.toasteralley.emberwatch.core

import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.debug.DebugGrants
import com.toasteralley.emberwatch.debug.DebugMenuActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import org.junit.After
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

/** 1.3.58: debug Reset All is a true full wipe (x582 Ember bonus -> exactly x1), plus the debug currency grants. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class FullDebugResetTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save

    @Before fun fresh() {
        ReflectionHelpers.setField(app, "save", SaveData())
        RunRegistry.reclaim(); RunRegistry.liveEngine = null
        app.billing.debugClearAllEntitlements()
    }

    @After fun cleanup() { RunRegistry.reclaim(); RunRegistry.liveEngine = null; app.billing.debugClearAllEntitlements() }

    private fun fatten(): Double {
        Products.ALL.forEach { app.billing.debugGrant(it.id, true) }
        save.apply {
            ember = 9.9e12; diamonds = 4_321; mithril = 876
            bestWave = 1_500; totalRuns = 77
            selectedStage = 5; legacyUnlockedStage = 5
            for (n in 1..5) { stageBestWave[n] = 1_000; stageMilestonesClaimed[n] = StageDefinitions.get(n).milestones.size }
            enhancement = 40
            researchSlotsUnlocked = 5
            researchAutoSlots += setOf(0, 1)
            autoRestart = false; backgroundPlay = false; speedIndex = 6
            soundOn = false; liveStats = false; runPanelCollapsed = true
            runsSinceInterstitial = 3; boostUntilMs = 123L
            bulkTiers["ASSAULT"] = "X10"
            pendingLifetime = "{}"
            debugGodMode = true; debugBypassGates = true; debugStartWave = 300; debugResearchTabUnlocked = true
            awardedEvents += "event"
            processedStoneTokens += "token"
        }
        Upgrade.entries.forEach { save.workshop[it.saveKey] = 50 }
        ResearchProject.entries.forEach { save.research[it.saveKey] = it.maxLevel.coerceAtLeast(1) }
        save.activeResearch += ActiveResearch(ResearchProject.entries.first(), 2, 0L, 10_000L, 0)
        DiamondPerk.entries.forEach { save.perks[it.name] = 1 }
        Mastery.entries.forEach { save.masteries[it.saveKey] = 1 }
        Ancient.active.forEach { save.uwUnlockOrder += it.name; save.uwStats["${it.name}.0"] = 3; save.uwPlus += it.name }
        save.lifetime.markPlayed()
        val bonus = app.displayEmberMultiplier()
        println("Ember bonus before reset: x$bonus (packs x${EmberMultipliers.packs(app.owned)})")
        return bonus
    }

    private fun launchMenu(): DebugMenuActivity = Robolectric.buildActivity(DebugMenuActivity::class.java).setup().get()

    private fun find(root: View, title: String): View? {
        if (root.tag == title || root.contentDescription == title) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), title)?.let { return it }
        return null
    }
    private fun rows(a: android.app.Activity, title: String): List<View> {
        val out = mutableListOf<View>()
        fun walk(v: View) { if (v.tag == title || v.contentDescription == title) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(a.window.decorView); return out
    }
    private fun buttons(v: View): List<Button> {
        val out = mutableListOf<Button>()
        fun walk(x: View) { if (x is Button) out += x; if (x is ViewGroup) for (i in 0 until x.childCount) walk(x.getChildAt(i)) }
        walk(v); return out
    }
    private fun texts(v: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(x: View) { if (x is TextView && x !is Button) out += x.text.toString(); if (x is ViewGroup) for (i in 0 until x.childCount) walk(x.getChildAt(i)) }
        walk(v); return out
    }
    private fun clickDialog(button: Int) {
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val d = ShadowDialog.getLatestDialog() as? AlertDialog
        assertNotNull("dialog", d)
        d!!.getButton(button).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

    private fun assertFresh(s: SaveData) {
        val f = SaveData()
        assertEquals(0.0, s.ember, 0.0); assertEquals(0L, s.diamonds); assertEquals(0L, s.mithril)
        assertEquals(0, s.bestWave); assertEquals(0, s.totalRuns)
        assertEquals(1, s.selectedStage); assertEquals(1, s.legacyUnlockedStage)
        assertTrue(s.stageBestWave.isEmpty()); assertTrue(s.stageMilestonesClaimed.isEmpty())
        assertTrue(s.workshop.isEmpty()); assertTrue(s.perks.isEmpty())
        assertTrue(s.uwUnlockOrder.isEmpty()); assertTrue(s.uwStats.isEmpty()); assertTrue(s.uwPlus.isEmpty())
        assertTrue(s.awardedEvents.isEmpty()); assertTrue(s.processedStoneTokens.isEmpty())
        assertEquals(0, s.enhancement)
        assertTrue(s.research.isEmpty()); assertTrue(s.activeResearch.isEmpty()); assertTrue(s.researchAutoSlots.isEmpty())
        assertEquals(f.researchSlotsUnlocked, s.researchSlotsUnlocked)
        assertTrue(s.masteries.isEmpty()); assertTrue(s.activeMastery.isEmpty())
        assertEquals(f.boostUntilMs, s.boostUntilMs); assertEquals(f.runsSinceInterstitial, s.runsSinceInterstitial)
        assertEquals(f.soundOn, s.soundOn); assertEquals(0, s.speedIndex); assertEquals(f.runPanelCollapsed, s.runPanelCollapsed)
        assertEquals(f.liveStats, s.liveStats); assertTrue(s.bulkTiers.isEmpty())
        assertTrue(s.autoRestart); assertTrue(s.backgroundPlay)
        assertNull(s.pendingLifetime)
        assertEquals(0L, s.lifetime.runsPlayed)
        assertFalse(s.debugGodMode); assertFalse(s.debugBypassGates); assertEquals(1, s.debugStartWave); assertFalse(s.debugResearchTabUnlocked)
        assertEquals(f.version, s.version)
    }

    @Test(timeout = 120_000) fun debugResetAllTurnsX582OrMoreIntoExactlyX1AndWipesEverything() {
        val before = fatten()
        assertEquals(360.0, EmberMultipliers.packs(app.owned), 1e-9)
        assertTrue("started at x$before, expected >= 582", before >= 582.0)
        val engine = app.newEngine(save.selectedStage)
        assertTrue(engine.emberMultiplier > 1.0)
        RunRegistry.liveEngine = engine

        val menu = launchMenu()
        rows(menu, "Reset All").single().performClick()
        clickDialog(DialogInterface.BUTTON_POSITIVE)

        assertFresh(save)
        assertFresh(SaveStore(ctx).load())
        assertTrue("owned packs cleared: ${app.owned}", app.owned.isEmpty())
        assertEquals(1.0, EmberMultipliers.packs(app.owned), 0.0)
        // A brand-new account's Ember bonus is x1.60, not x1.00: Stage 1 has a built-in x1.6 reward multiplier.
        val freshApp = EmberMultipliers.total(SaveData(), emptySet(), System.currentTimeMillis())
        assertEquals(1.6, freshApp, 1e-9)
        assertEquals(freshApp, EmberMultipliers.total(save, app.owned, System.currentTimeMillis()), 0.0)
        assertEquals(freshApp, app.emberMultiplier(), 0.0)
        assertEquals("display bonus equals a brand-new account", 1.6, app.displayEmberMultiplier(), 1e-9)
        assertEquals("live engine cached multiplier refreshed", freshApp, engine.emberMultiplier, 0.0)
        // Excluding the built-in Stage 1 x1.6, every player-earned source is exactly x1.
        assertEquals(1.0, app.displayEmberMultiplier() / StageDefinitions.get(save.selectedStage).bountyMult, 1e-9)
    }

    @Test(timeout = 60_000) fun resetAllCancelLeavesEverything() {
        val before = fatten()
        val menu = launchMenu()
        rows(menu, "Reset All").single().performClick()
        clickDialog(DialogInterface.BUTTON_NEGATIVE)
        assertEquals(4_321L, save.diamonds)
        assertEquals(before, app.displayEmberMultiplier(), 1e-9)
    }

    @Test fun partialResetStillKeepsCurrenciesForExistingCallers() {
        save.ember = 5.0; save.diamonds = 3
        ProgressionReset.resetPermanentProgression(save)
        assertEquals(5.0, save.ember, 0.0); assertEquals(3L, save.diamonds)
    }

    // ------------------------------------------------------------ currency grants

    @Test(timeout = 120_000) fun getRowsAreLabelledGetAndAddExactlyTenThousandAndPersist() {
        save.diamonds = 5; save.mithril = 7; save.ember = 11.0
        val menu = launchMenu()
        for ((title, _) in listOf("Get 10,000 Diamonds" to 0, "Get 10,000 Mithril" to 0, "Get 10,000 Ember" to 0)) {
            val rs = rows(menu, title)
            assertEquals("$title appears in the research section and in Balances", 2, rs.size)
            for (r in rs) {
                assertEquals("Get", buttons(r).single().text.toString())
                assertFalse(texts(r).any { it.contains("not set", ignoreCase = true) })
            }
        }
        assertTrue(rows(menu, "Grant Diamonds").isEmpty())
        rows(menu, "Get 10,000 Diamonds").forEach { it.performClick() }
        rows(menu, "Get 10,000 Mithril").forEach { it.performClick() }
        rows(menu, "Get 10,000 Ember").forEach { it.performClick() }
        assertEquals(5L + 20_000, save.diamonds)
        assertEquals(7L + 20_000, save.mithril)
        assertEquals(11.0 + 20_000, save.ember, 0.0)
        val disk = SaveStore(ctx).load()
        assertEquals(save.diamonds, disk.diamonds); assertEquals(save.mithril, disk.mithril); assertEquals(save.ember, disk.ember, 0.0)
    }

    @Test fun grantHelpersSupportScientificNotationAndIgnoreBadInput() {
        assertEquals(1e15, DebugGrants.parseAmount("1e15")!!, 0.0)
        assertEquals(2.5e9, DebugGrants.parseAmount(" 2.5E9 ")!!, 0.0)
        assertEquals(12.5, DebugGrants.parseAmount("12.5")!!, 0.0)
        for (bad in listOf(null, "", "abc", "-5", "0", "NaN", "Infinity", "1e999")) assertNull("$bad", DebugGrants.parseAmount(bad))

        assertTrue(DebugGrants.grantEmber(save, DebugGrants.parseAmount("1e15")))
        assertEquals(1e15, save.ember, 0.0)
        assertFalse(DebugGrants.grantEmber(save, DebugGrants.parseAmount("-1e15")))
        assertFalse(DebugGrants.grantEmber(save, DebugGrants.parseAmount("nope")))
        assertEquals(1e15, save.ember, 0.0)

        assertTrue(DebugGrants.grantMithril(save, DebugGrants.parseAmount("1e4")))
        assertEquals(10_000L, save.mithril)
        assertFalse(DebugGrants.grantMithril(save, -3.0))
        assertEquals(10_000L, save.mithril)

        assertTrue(DebugGrants.grantDiamonds(save, 10_000.0)); assertEquals(10_000L, save.diamonds)

        assertEquals(10_000L, DebugGrants.getDiamonds(SaveData()))
        assertEquals(10_000L, DebugGrants.getMithril(SaveData()))
        assertEquals(10_000.0, DebugGrants.getEmber(SaveData()), 0.0)
    }

    @Test fun grantCashAddsToActiveRunOnly() {
        val e = app.newEngine(1)
        val start = e.cash
        assertTrue(DebugGrants.grantCash(e, DebugGrants.parseAmount("1e15")))
        assertEquals(start + 1e15, e.cash, 0.0)
        assertFalse(DebugGrants.grantCash(e, DebugGrants.parseAmount("-10")))
        assertFalse(DebugGrants.grantCash(null, 100.0))
        assertEquals(start + 1e15, e.cash, 0.0)

        RunRegistry.liveEngine = e
        assertTrue(RunRegistry.activeEngine === e)
        val menu = launchMenu()
        assertEquals(1, rows(menu, "Grant Cash").size)
        RunRegistry.liveEngine = null
        assertNull(RunRegistry.activeEngine)
    }
}
