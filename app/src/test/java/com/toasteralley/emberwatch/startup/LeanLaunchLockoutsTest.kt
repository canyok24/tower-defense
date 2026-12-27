package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.LaunchConfig
import com.toasteralley.emberwatch.core.PostLaunchSystem
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.StageUnlocks
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopTab
import com.toasteralley.emberwatch.core.WorkshopUnlocks
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.RunesActivity
import org.json.JSONObject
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Lean v1.0 launch lockouts (Dec 26, 2026), checked with the full-system test override turned off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class LeanLaunchLockoutsTest {
    private val app get() = EmberwatchApp.instance

    @Before fun leanDefaults() {
        LaunchConfig.resetToLaunchDefaults()
        LaunchConfig.unlockAllSystemsForTesting = false
        ReflectionHelpers.setField(app, "save", SaveData())
    }

    @After fun restore() {
        LaunchConfig.resetToLaunchDefaults()
        ReflectionHelpers.setField(app, "save", SaveData())
    }

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun View.find(tag: String): View? = findViewWithTag(tag)

    @Test fun postLaunchSystemsAreLockedByDefaultAndToggleBackOn() {
        assertTrue(LaunchConfig.leanLaunch)
        for (s in PostLaunchSystem.entries) assertFalse(s.label, LaunchConfig.isAvailable(s))
        assertEquals(5, StageDefinitions.STAGE_COUNT)

        LaunchConfig.unlockAllSystemsForTesting = true
        for (s in PostLaunchSystem.entries) assertTrue(s.label, LaunchConfig.isAvailable(s))
        LaunchConfig.unlockAllSystemsForTesting = false
        for (s in PostLaunchSystem.entries) assertTrue(s.label, LaunchConfig.isAvailable(s, debugBypass = true))
        LaunchConfig.leanLaunch = false
        for (s in PostLaunchSystem.entries) assertTrue(s.label, LaunchConfig.isAvailable(s))
    }

    @Test fun hubHidesAncientsRunesHeirloomsFestivalsAndGuildsInLeanLaunch() {
        val a = menu()
        val root = a.window.decorView
        assertNull("Ancients tile hidden", root.find("nav:ANCIENTS")?.takeIf { it.visibility == View.VISIBLE && it.width > 0 })
        assertNull("Runes hidden", root.find("runes"))
        assertNull("Heirlooms hidden", root.find("forgeHeirlooms"))
        assertNull("Hearth Festivals hidden", root.find("festivals"))
        assertNull("Guilds hidden", root.find("sidebar:guild"))
        assertNotNull("Workshop stays", root.find("nav:WORKSHOP"))

        // Debug bypass exposes the post-launch systems again.
        app.save.debugBypassGates = true
        val b = menu()
        val r2 = b.window.decorView
        assertNotNull("Runes with debug bypass", r2.find("runes"))
        assertNotNull("Heirlooms with debug bypass", r2.find("forgeHeirlooms"))
        assertNotNull("Festivals with debug bypass", r2.find("festivals"))
        assertNotNull("Guilds with debug bypass", r2.find("sidebar:guild"))
        assertNotNull("Ancients with debug bypass", r2.find("nav:ANCIENTS"))
    }

    @Test fun runesScreenCannotBeOpenedInLeanLaunch() {
        val r = Robolectric.buildActivity(RunesActivity::class.java).create().get()
        assertTrue(r.isFinishing)
    }

    @Test fun blessingsButtonAndPromptsAreOffInLeanLaunch() {
        val g = Robolectric.buildActivity(GameActivity::class.java).setup().visible().get()
        val row = g.findViewById<ViewGroup>(android.R.id.content).findViewWithTag<View>("blessingsRow")
        assertNotNull(row)
        assertEquals(View.GONE, row.visibility)
        val e = GameEngine(SaveData(), com.toasteralley.emberwatch.core.AncientLoadout.NONE, 1.0, seed = 3)
        e.debugJumpToWave(200)
        assertFalse(e.blessingChoiceReady)
        assertTrue(e.blessingOffer().isEmpty())
    }

    @Test fun researchBayHidesAncientsAndBlessingsLinesInLeanLaunch() {
        val s = SaveData().apply { bestWave = 100_000; legacyUnlockedStage = 5 }
        val owned = ResearchProject.entries.filter { LaunchConfig.researchOwner(it) != null }
        assertTrue(owned.isNotEmpty())
        for (p in owned) assertFalse(p.name, StageUnlocks.visibleResearch(p, s))
        LaunchConfig.unlockAllSystemsForTesting = true
        assertTrue(owned.any { StageUnlocks.visibleResearch(it, s) })
    }

    @Test fun freshSaveHasOnlyFourStarterWorkshopStats() {
        val s = SaveData()
        val open = Upgrade.entries.filter { !it.retired && StageUnlocks.isOpen(it, s) }.toSet()
        assertEquals(setOf(Upgrade.DAMAGE, Upgrade.ATTACK_SPEED, Upgrade.HEALTH, Upgrade.HEAL), open)
        assertEquals(setOf("Strike", "Strike Rate", "Health", "Heal"), open.map { it.label }.toSet())
        assertTrue(WorkshopUnlocks.needsUnlock(Upgrade.RANGE))
        assertTrue(WorkshopUnlocks.needsUnlock(Upgrade.TRIBUTE))
        assertEquals(51L, WorkshopUnlocks.unlockCost(Upgrade.RANGE))
        assertEquals(26L, WorkshopUnlocks.unlockCost(Upgrade.TRIBUTE))
        assertEquals(WorkshopTab.LEDGER, Upgrade.TRIBUTE.tab)
    }

    @Test fun legacySavesCarryStrikeDistanceAndTribute() {
        val legacy = SaveStore.toJson(SaveData().apply { bestWave = 30 })
        legacy.remove("leanStartersCarried")
        val s = SaveStore.fromJson(legacy)
        assertTrue(s.leanStartersCarried)
        assertTrue(StageUnlocks.isOpen(Upgrade.RANGE, s))
        assertTrue(StageUnlocks.isOpen(Upgrade.TRIBUTE, s))

        val fresh = SaveStore.fromJson(SaveStore.toJson(SaveData()))
        assertFalse(StageUnlocks.isOpen(Upgrade.RANGE, fresh))
        assertFalse(StageUnlocks.isOpen(Upgrade.TRIBUTE, fresh))
    }

    @Test fun vaultStaysLockedUntilMobEmberTokensAreSaved() {
        val s = SaveData()
        assertFalse(LaunchConfig.vaultOpen(s))
        assertTrue(LaunchConfig.vaultOpen(s, debugBypass = true))
        assertTrue(LaunchConfig.VAULT_LOCKED_TEXT.contains("Ember Tokens dropped by mobs"))

        // Dec 26, 2026: god mode keeps the fresh tower (Health L0 15, Strike L0 3) alive long enough to kill 3 mobs.
        val e = GameEngine(s, com.toasteralley.emberwatch.core.AncientLoadout.NONE, 1.0, seed = 4, godMode = true)
        var steps = 0
        while (e.kills < 3 && !e.gameOver && steps++ < 40_000) e.advance(0.05f)
        assertTrue("mobs were killed", e.kills >= 3)
        assertEquals(e.kills.toLong(), e.runEmberTokens)
        // Not saved until banked.
        assertEquals(0L, s.emberTokens)
        assertFalse(LaunchConfig.vaultOpen(s))
        e.takeUnbankedEmber()
        assertTrue(s.emberTokens >= 3)
        assertTrue(LaunchConfig.vaultOpen(s))
        // Banking twice does not double count.
        val saved = s.emberTokens
        e.takeUnbankedEmber()
        assertEquals(saved, s.emberTokens)

        val round = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(saved, round.emberTokens)
    }

    @Test fun legacySavesKeepTheVaultOpen() {
        val legacy = SaveStore.toJson(SaveData())
        legacy.remove("vaultLegacyOpen")
        val s = SaveStore.fromJson(legacy)
        assertTrue(s.vaultLegacyOpen)
        assertTrue(LaunchConfig.vaultOpen(s))
        assertFalse(SaveStore.fromJson(SaveStore.toJson(SaveData())).vaultLegacyOpen)
    }

    @Test fun riftLeapSkippedWavesDropEmberTokens() {
        val s = SaveData().apply {
            research[ResearchProject.CHRONO_LEAP.saveKey] = 5
            research[ResearchProject.RIFT_ODDS.saveKey] = 5
        }
        val e = GameEngine(s, com.toasteralley.emberwatch.core.AncientLoadout.NONE, 1.0, seed = 9, godMode = true)
        e.testForceLeap = true
        e.testForceLeapSize = 3
        var steps = 0
        while (e.runStats.riftLeaps == 0 && !e.gameOver && steps++ < 200_000) e.advance(0.05f)
        assertTrue("a Rift Leap happened", e.runStats.riftLeaps > 0)
        assertTrue("waves leapt", e.runStats.wavesLeapt > 0)
        // Skipped waves add their mobs' Ember Tokens on top of the one token per kill.
        assertTrue("tokens ${e.runEmberTokens} > kills ${e.kills}", e.runEmberTokens > e.kills.toLong())
    }

    @Test fun baseEmberDropsPayAtLeastBaseWithZeroMultiplier() {
        val e = GameEngine(SaveData(), com.toasteralley.emberwatch.core.AncientLoadout.NONE, 0.0, seed = 5)
        var steps = 0
        while (e.kills < 3 && !e.gameOver && steps++ < 40_000) e.advance(0.05f)
        assertTrue(e.kills >= 3)
        assertTrue("base Ember paid with 0 multiplier: " + e.runEmber, e.runEmber > 0.0)
    }
}
