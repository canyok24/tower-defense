package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.*
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.MainMenuActivity
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Guilds, Hearth Festivals and Trophies wired into the save, tower stats, play hooks and hub; Research Bay gate. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class LiveSystemsIntegrationTest {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    private val season3 = HearthFestivals.EPOCH_MS + 2 * HearthFestivals.SEASON_LENGTH_MS + 1000

    @Before fun freshSave() { ReflectionHelpers.setField(app, "save", SaveData()) }

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun MainMenuActivity.find(tag: String): View? = window.decorView.findViewWithTag(tag)
    private fun MainMenuActivity.v(tag: String): View = find(tag).also { assertNotNull("missing " + tag, it) }!!
    private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
    private fun texts(v: View): List<String> = when (v) {
        is TextView -> listOf(v.text.toString())
        is ViewGroup -> (0 until v.childCount).flatMap { texts(v.getChildAt(it)) }
        else -> emptyList()
    }
    private fun roundTrip(d: SaveData) = SaveStore.fromJson(JSONObject(SaveStore.toJson(d).toString()))
    private fun joined(d: SaveData = SaveData()) = d.also {
        it.stageBestWave[3] = 10
        assertNull(Guilds.join(it.guildState, it, "kilnwardens", System.currentTimeMillis()))
    }

    @Test fun guildFestivalAndTrophyStateSurviveASaveAndLoad() {
        val d = joined()
        d.guildState.guildCrests = 321
        d.guildState.watchwardenBits = 44
        d.guildState.coreLevels[WatchwardenCore.ASSAULT] = 7
        d.trophyCollection.grant("trophy_s1_sovereign", TrophySource.GUILD_SHOP)
        d.festivalState.medals = 99
        d.rerollShards = 12
        LiveProgress.waveCleared(d, 42)
        val b = roundTrip(d)
        assertEquals("kilnwardens", b.guildState.guildId)
        assertEquals(321, b.guildState.guildCrests)
        assertEquals(44, b.guildState.watchwardenBits)
        assertEquals(7, b.guildState.coreLevel(WatchwardenCore.ASSAULT))
        assertEquals(1L, b.guildState.contractProgress["contract_waves"])
        assertTrue(b.trophyCollection.isOwned("trophy_s1_sovereign"))
        assertEquals(TrophySource.GUILD_SHOP, b.trophyCollection.sources["trophy_s1_sovereign"])
        assertEquals(99, b.festivalState.medals)
        assertEquals(42L, b.festivalState.missionProgress["fm_best_wave_150"])
        assertEquals(12L, b.rerollShards)
    }

    @Test fun olderSavesLoadWithSafeDefaultsAndKeepTheirHeirlooms() {
        val j = SaveStore.toJson(SaveData().also { it.forgeHeirlooms += ForgeHeirlooms.CATALOG.first().id })
        for (k in listOf("guildState", "festivalState", "rerollShards")) j.remove(k)
        val d = SaveStore.fromJson(JSONObject(j.toString()))
        assertFalse(d.guildState.inGuild)
        assertEquals(0, d.trophyCollection.ownedCount)
        assertEquals(0L, d.rerollShards)
        assertTrue(ForgeHeirlooms.CATALOG.first().id in d.forgeHeirlooms)
    }

    @Test fun towerStatsApplyTrophiesAndWatchwardenCores() {
        val d = SaveData().also { it.workshop[Upgrade.PLATING.saveKey] = 10 }
        val base = TowerStats.resolve(d)
        val researchBase = ResearchBay.speedMultiplier(d)
        Trophies.CATALOG.forEach { d.trophyCollection.grant(it.id, TrophySource.FESTIVAL_SHOP) }
        WatchwardenCore.entries.forEach { d.guildState.coreLevels[it] = 20 }
        val t = Trophies.bonuses(d.trophyCollection)
        val core = Math.pow(1.01, 20.0)
        val s = TowerStats.resolve(d)
        fun near(name: String, expected: Double, actual: Double) = assertEquals(name, expected, actual, Math.abs(expected) * 1e-9)
        for (stat in TrophyStat.entries) assertTrue(stat.label, t.of(stat) > 1.0)
        near("Attack Damage", base.damage * t.attackDamage * core, s.damage)
        near("Health", base.maxHealth * t.hull * core, s.maxHealth)
        near("Ember Gain", base.emberGain * t.emberGain * core, s.emberGain)
        near("Tribute", base.tribute * t.tribute * core, s.tribute)
        near("Strike Speed", base.fireRate * t.strikeSpeed, s.fireRate)
        near("Crit Factor", base.critFactor * t.critFactor, s.critFactor)
        near("Emberplate", base.defenseAbs * t.emberplate, s.defenseAbs)
        near("Research Speed", researchBase * t.researchSpeed, ResearchBay.speedMultiplier(d))
    }

    @Test fun shopRewardsDrainOnceIntoTheBalances() {
        val d = joined()
        d.festivalState.medals = 1000
        d.guildState.guildCrests = 1000
        val diamonds = d.diamonds; val mithril = d.mithril; val ember = d.ember
        for (id in listOf("fs_gems_small", "fs_mithril", "fs_reroll", "fs_embers")) assertTrue(id, HearthFestivals.buy(d.festivalState, id, season3))
        for (id in listOf("gs_gems", "gs_mithril", "gs_embers")) assertTrue(id, Guilds.buy(d.guildState, d.festivalState, id, season3))
        assertTrue(LiveProgress.drainRewards(d))
        assertEquals(diamonds + 45, d.diamonds)
        assertEquals(mithril + 18, d.mithril)
        assertEquals(ember + 90_000, d.ember, 1e-6)
        assertEquals(5L, d.rerollShards)
        assertFalse("nothing left to pay twice", LiveProgress.drainRewards(d))
        assertEquals(diamonds + 45, d.diamonds)
        assertTrue(roundTrip(d).festivalState.pendingRewards.isEmpty)
    }

    @Test fun purchasesAndRunEndsMoveMissionsAndContracts() {
        val d = joined()
        d.ember = 1e9; d.diamonds = 1_000_000
        val p = d.festivalState.missionProgress
        val lines = BulkBuy.buyWorkshopGrid(Upgrade.DAMAGE, d, BulkTier.X10)
        assertTrue(lines > 0)
        assertEquals(lines.toLong(), p["fm_upgrades_25"])
        assertTrue(ResearchBay(d).unlockNextSlot())
        assertEquals(7_500L, p["fm_gems_100"])
        RunRewards.applyRunEnd(d, 33, 1)
        assertEquals(1L, p["fm_runs_3"])
        assertEquals(33L, p["fm_best_wave_150"])
        assertEquals(1L, d.guildState.contractProgress["contract_runs"])
        LiveProgress.bossFelled(d)
        assertEquals(1L, p["fm_bosses_5"])
        assertEquals(1L, d.guildState.contractProgress["contract_bosses"])
        assertEquals(LiveProgress.POINTS_PER_RUN + LiveProgress.POINTS_PER_BOSS, d.guildState.playerContribution)
        assertEquals(d.guildState.playerContribution.toLong(), d.guildState.seasonalPoints)
    }

    @Test fun aLiveRunReportsWavesAndMobsOnceEvenAfterAPauseAndRestore() {
        val d = SaveData()
        d.workshop[Upgrade.DAMAGE.saveKey] = 500
        d.workshop[Upgrade.HEALTH.saveKey] = 500
        val e = GameEngine(save = d, ancients = AncientLoadout.from(d), emberMultiplier = 1.0, stage = 1)
        var steps = 0
        while (e.runStats.wavesCleared < 3 && !e.gameOver && steps++ < 20_000) e.advance(0.05f)
        e.takeUnbankedEmber()
        val p = d.festivalState.missionProgress
        assertEquals(e.runStats.wavesCleared.toLong(), p["fm_waves_50"])
        assertTrue(e.kills > 0)
        assertEquals(e.kills.toLong(), p["fm_mobs_2500"])
        val snap = PausedRunSnapshot.fromJson(PausedRunSnapshot.capture(e).toJson())!!
        val r = GameEngine(save = d, ancients = AncientLoadout.from(d), emberMultiplier = 1.0, stage = 1)
        r.restorePausedSnapshot(snap)
        r.takeUnbankedEmber()
        assertEquals("restored kills are not counted twice", e.kills.toLong(), p["fm_mobs_2500"])
    }

    @Test fun guildEntryShowsTheUnlockTextThenOpensGuildsAndDebugBypassOpensItEarly() {
        var a = menu()
        a.v("sidebar:guild").performClick(); idle()
        assertTrue(texts(a.v("hubNoticePanel")).any { "Unlocks at Stage 3 Wave 10" in it })
        assertNull(a.find("guildsScreen"))
        save.debugBypassGates = true
        a = menu()
        a.v("sidebar:guild").performClick(); idle()
        assertEquals(View.VISIBLE, a.v("guildsScreen").visibility)
        a.onBackPressedDispatcher.onBackPressed(); idle()
        assertNull(a.find("guildsScreen"))
        save.debugBypassGates = false
        save.stageBestWave[3] = 10
        a = menu()
        a.v("sidebar:guild").performClick(); idle()
        assertEquals(View.VISIBLE, a.v("guildsScreen").visibility)
    }

    @Test fun festivalsOpenFromTheStageCardAndAPurchasePaysAtOnce() {
        save.festivalState.medals = 40
        HearthFestivals.syncSeason(save.festivalState, System.currentTimeMillis())
        val a = menu()
        a.v("festivals").performClick(); idle()
        val s = a.v("festivalsScreen") as com.toasteralley.emberwatch.ui.FestivalsAndTrophiesScreen
        assertTrue(s.isOpen)
        s.selectTab(com.toasteralley.emberwatch.ui.FestivalsAndTrophiesScreen.Tab.SHOP)
        val diamonds = save.diamonds
        a.v("festivalBuy:fs_gems_small").performClick(); idle()
        assertEquals(diamonds + 25, save.diamonds)
        assertTrue(save.festivalState.pendingRewards.isEmpty)
        assertEquals("persisted", save.diamonds, SaveStore(a).load().diamonds)
    }

    @Test fun fullResetClearsTheNewSystems() {
        val d = joined()
        d.trophyCollection.grant("trophy_s1_iron", TrophySource.FESTIVAL_SHOP); d.rerollShards = 3
        ProgressionReset.resetAll(d)
        assertFalse(d.guildState.inGuild); assertEquals(0, d.trophyCollection.ownedCount); assertEquals(0L, d.rerollShards)
    }

    // ---------------------------------------------------------------- Research Bay gate: Stage 1 Wave 40

    @Test fun researchBayOpensAtStage1Wave40() {
        assertEquals(StageUnlocks.MilestoneGate(1, 40), StageUnlocks.RESEARCH_BAY_GATE)
        val d = SaveData()
        assertFalse(StageUnlocks.researchBayOpen(d))
        assertTrue("debug bypass", StageUnlocks.researchBayOpen(d, bypass = true))
        d.stageBestWave[1] = 39
        assertFalse(StageUnlocks.researchBayOpen(d))
        d.stageBestWave[1] = 40
        assertTrue(StageUnlocks.researchBayOpen(d))
        assertTrue("later stage", StageUnlocks.researchBayOpen(SaveData().also { it.stageBestWave[2] = 40 }))
        assertEquals("Unlocks at Stage 1 Wave 40", StageUnlocks.researchBayLockText())
    }

    @Test fun savesThatAlreadyUseTheResearchBayStayOpen() {
        assertTrue(StageUnlocks.researchBayOpen(SaveData().also { it.research[ResearchProject.RESEARCH_SPEED.saveKey] = 1 }))
        assertTrue(StageUnlocks.researchBayOpen(SaveData().also { it.researchSlotsUnlocked = 5 }))
        assertTrue(StageUnlocks.researchBayOpen(SaveData().also { it.bestWave = 5000 }))
        assertTrue(StageUnlocks.researchBayOpen(SaveData().also { it.legacyUnlockedStage = 5 }))
        assertTrue(StageUnlocks.researchBayOpen(SaveData().also {
            it.activeResearch += ActiveResearch(ResearchProject.RESEARCH_SPEED, 1, 0, Long.MAX_VALUE, 0)
        }))
    }

    @Test fun lockedResearchBayPanelShowsOnlyTheUnlockText() {
        var a = menu()
        a.v("sidebar:research").performClick(); idle()
        val locked = texts(a.v("progressionPanel"))
        assertTrue(locked.toString(), locked.any { "Unlocks at Stage 1 Wave 40" in it })
        assertFalse(locked.toString(), locked.any { it.startsWith("Bay ") || "Start" in it })
        save.stageBestWave[1] = 100
        a = menu()
        a.v("sidebar:research").performClick(); idle()
        assertFalse(texts(a.v("progressionPanel")).any { "Unlocks at Stage 1 Wave 40" in it })
    }
}
