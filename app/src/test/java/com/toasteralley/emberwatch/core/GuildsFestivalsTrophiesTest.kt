package com.toasteralley.emberwatch.core

import android.view.View
import org.json.JSONObject
import android.view.ViewGroup
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.ui.FestivalsAndTrophiesScreen
import com.toasteralley.emberwatch.ui.GuildsScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Guilds, Hearth Festivals and the 40 collectible Trophies. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class GuildsFestivalsTrophiesTest {

    private val day = 24L * 60 * 60 * 1000
    private val season1 = HearthFestivals.EPOCH_MS + day
    private fun seasonStart(season: Int) = HearthFestivals.EPOCH_MS + (season - 1) * HearthFestivals.SEASON_LENGTH_MS + day

    private fun unlockedSave() = SaveData().apply { stageBestWave[3] = 10 }
    private fun lockedSave() = SaveData().apply { stageBestWave[3] = 9 }

    private fun newFiles(): List<File> {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val testRoot = listOf(File("src/test/java"), File("app/src/test/java")).first { it.exists() }
        val pkg = "com/toasteralley/emberwatch"
        return listOf(
            File(root, "$pkg/core/Trophies.kt"),
            File(root, "$pkg/core/HearthFestivals.kt"),
            File(root, "$pkg/core/Guilds.kt"),
            File(root, "$pkg/ui/GuildsScreen.kt"),
            File(root, "$pkg/ui/FestivalsAndTrophiesScreen.kt"),
            File(testRoot, "$pkg/core/GuildsFestivalsTrophiesTest.kt"),
        ).onEach { assertTrue("missing ${it.path}", it.isFile) }
    }

    private fun collectText(v: View, out: MutableList<String>) {
        if (v is TextView) { out += v.text.toString(); v.hint?.let { out += it.toString() } }
        if (v is ViewGroup) for (i in 0 until v.childCount) collectText(v.getChildAt(i), out)
    }

    private fun find(v: View, tag: String): View? {
        if (v.tag == tag) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i), tag)?.let { return it }
        return null
    }

    // ------------------------------------------------------------------ Trophies

    @Test fun fortyUniqueTrophiesAcrossFourTiersAndTenSeasons() {
        val c = Trophies.CATALOG
        assertEquals(40, c.size)
        assertEquals(40, c.map { it.id }.toSet().size)
        assertEquals(40, c.map { it.name }.toSet().size)
        assertEquals(setOf(TrophyRarity.IRON, TrophyRarity.GILDED, TrophyRarity.VOLCANIC, TrophyRarity.SOVEREIGN), c.map { it.rarity }.toSet())
        for (s in 1..10) {
            val season = Trophies.forSeason(s)
            assertEquals("season $s has four Trophies", 4, season.size)
            assertEquals(4, season.map { it.rarity }.toSet().size)
        }
        assertTrue(c.all { it.bonus > 0.0 && it.legacyReturning && it.seasonId in 1..10 })
        assertTrue("every stat is covered", TrophyStat.entries.all { s -> c.any { it.stat == s } })
    }

    @Test fun trophyBonusesStackMultiplicatively() {
        val col = TrophyCollection()
        assertEquals(TrophyBonuses.NONE, Trophies.bonuses(col))
        assertTrue(col.grant("trophy_s1_iron", TrophySource.FESTIVAL_MILESTONE))
        assertFalse("granting twice does nothing", col.grant("trophy_s1_iron", TrophySource.GUILD_SHOP))
        assertFalse(col.grant("not_a_trophy", TrophySource.GUILD_SHOP))
        col.grant("trophy_s2_sovereign", TrophySource.GUILD_SHOP)
        col.grant("trophy_s8_sovereign", TrophySource.FESTIVAL_SHOP)
        val b = Trophies.bonuses(col)
        assertEquals(1.02 * 1.08 * 1.08, b.emberGain, 1e-12)
        assertEquals(1.0, b.attackDamage, 1e-12)
        assertEquals(3, Trophies.ownedCount(col))
        assertEquals(TrophySource.FESTIVAL_MILESTONE, col.sources["trophy_s1_iron"])
        assertTrue(Trophies.summaryLines(col).any { it.startsWith("Ember Gain +") })
    }

    // ------------------------------------------------------------------ Festivals

    @Test fun seasonsRotateEveryTwoWeeksThroughTenSeasons() {
        assertEquals(1, HearthFestivals.seasonId(season1))
        assertEquals(2, HearthFestivals.seasonId(seasonStart(2)))
        assertEquals(10, HearthFestivals.seasonId(seasonStart(10)))
        assertEquals(1, HearthFestivals.seasonId(seasonStart(11)))
        assertEquals(14 * day, HearthFestivals.SEASON_LENGTH_MS)
        assertEquals(14, HearthFestivals.MISSIONS.size)
        assertTrue(HearthFestivals.totalMissionMedals >= 400)
    }

    @Test fun missionCompletionAndMedalClaiming() {
        val f = FestivalState()
        val m = HearthFestivals.mission("fm_waves_50")!!
        assertEquals(0, HearthFestivals.claimMission(f, m.id, season1))
        HearthFestivals.recordProgress(f, FestivalMissionKind.WAVES_CLEARED, 30, season1)
        assertFalse(HearthFestivals.isComplete(f, m))
        val done = HearthFestivals.recordProgress(f, FestivalMissionKind.WAVES_CLEARED, 25, season1)
        assertTrue(done.any { it.id == m.id })
        assertTrue(HearthFestivals.canClaim(f, m))
        assertEquals(20, HearthFestivals.claimMission(f, m.id, season1))
        assertEquals(0, HearthFestivals.claimMission(f, m.id, season1))
        assertEquals(20, f.medals)
        assertEquals(20, f.medalsEarned)

        // Best-wave missions keep the best single run.
        HearthFestivals.recordProgress(f, FestivalMissionKind.BEST_WAVE, 90, season1)
        HearthFestivals.recordProgress(f, FestivalMissionKind.BEST_WAVE, 40, season1)
        assertEquals(90L, f.missionProgress["fm_best_wave_150"])
    }

    @Test fun milestoneTrackGrantsFeaturedTrophiesAutomatically() {
        val f = FestivalState()
        for (m in HearthFestivals.MISSIONS) HearthFestivals.recordProgress(f, m.kind, m.target, season1)
        HearthFestivals.claimAllMissions(f, season1)
        assertTrue(f.medalsEarned >= 400)
        assertTrue(f.trophies.isOwned("trophy_s1_iron"))
        assertTrue(f.trophies.isOwned("trophy_s1_volcanic"))
        assertEquals(setOf(150, 400), f.claimedMilestones)

        // Even season: Gilded at 150, Sovereign at 400.
        val s2 = seasonStart(2)
        val g = FestivalState()
        for (m in HearthFestivals.MISSIONS) HearthFestivals.recordProgress(g, m.kind, m.target, s2)
        HearthFestivals.claimAllMissions(g, s2)
        assertTrue(g.trophies.isOwned("trophy_s2_gilded"))
        assertTrue(g.trophies.isOwned("trophy_s2_sovereign"))
    }

    @Test fun festivalShopSpendsMedalsAndKeepsMilestoneProgress() {
        val f = FestivalState()
        f.medals = 500
        f.medalsEarned = 0
        assertTrue(HearthFestivals.buy(f, "fs_gems_small", season1))
        assertEquals(25L, f.pendingRewards.diamonds)
        assertTrue(HearthFestivals.buy(f, "fs_mithril", season1))
        assertEquals(10L, f.pendingRewards.mithril)
        assertTrue(HearthFestivals.buy(f, "fs_reroll", season1))
        assertEquals(5L, f.pendingRewards.rerollShards)
        assertEquals(500 - 40 - 60 - 50, f.medals)
        // Season 1 shop sells the Gilded and Sovereign Trophies.
        assertTrue(HearthFestivals.buy(f, "fs_trophy_s1_gilded", season1))
        assertTrue(f.trophies.isOwned("trophy_s1_gilded"))
        assertFalse("trophy is bought once", HearthFestivals.buy(f, "fs_trophy_s1_gilded", season1))
        f.medals = 0
        assertFalse(HearthFestivals.buy(f, "fs_embers", season1))
    }

    @Test fun newSeasonResetsMissionsButKeepsMedalsAndTrophies() {
        val f = FestivalState()
        HearthFestivals.recordProgress(f, FestivalMissionKind.RUNS_FINISHED, 3, season1)
        HearthFestivals.claimMission(f, "fm_runs_3", season1)
        f.trophies.grant("trophy_s1_iron", TrophySource.FESTIVAL_MILESTONE)
        val medals = f.medals
        assertTrue(HearthFestivals.syncSeason(f, seasonStart(2)))
        assertEquals(medals, f.medals)
        assertTrue(f.claimedMissions.isEmpty())
        assertEquals(0, f.medalsEarned)
        assertTrue(f.trophies.isOwned("trophy_s1_iron"))
    }

    @Test fun olderSeasonTrophiesBecomeLegacyReturns() {
        val f = FestivalState()
        HearthFestivals.syncSeason(f, season1)
        assertTrue("nothing is legacy during the first season", HearthFestivals.legacyTrophies(f, season1).isEmpty())
        HearthFestivals.syncSeason(f, seasonStart(3))
        val legacy = HearthFestivals.legacyTrophies(f, seasonStart(3)).map { it.seasonId }.toSet()
        assertEquals(setOf(1, 2), legacy)
    }

    // ------------------------------------------------------------------ Guilds

    @Test fun guildsUnlockAtStage3Wave10WithDebugBypass() {
        assertFalse(Guilds.isUnlocked(lockedSave()))
        assertTrue(Guilds.isUnlocked(unlockedSave()))
        assertTrue(Guilds.isUnlocked(lockedSave(), debugBypass = true))
        val w = GuildState()
        assertNotNull(Guilds.join(w, lockedSave(), "kilnwardens", season1))
        assertFalse(w.inGuild)
        assertNull(Guilds.join(w, lockedSave(), "kilnwardens", season1, debugBypass = true))
        assertTrue(w.inGuild)
    }

    @Test fun createAndJoinGuilds() {
        val w = GuildState()
        assertNotNull(Guilds.create(w, unlockedSave(), "ab", "AB", season1))
        assertNull(Guilds.create(w, unlockedSave(), "Ember Guard", "embr", season1))
        assertEquals("EMBR", w.emblemTag)
        assertTrue(w.founded)
        assertEquals(4, Guilds.mates(w).size)
        assertNotNull("already in a Guild", Guilds.join(w, unlockedSave(), "kilnwardens", season1))
        Guilds.leave(w)
        assertNull(Guilds.join(w, unlockedSave(), "obsidian_watch", season1))
        assertEquals("Obsidian Watch", w.guildName)
        assertFalse(w.founded)
        assertEquals(4, Guilds.STARTER_GUILDS.size)
    }

    @Test fun weeklyChestsPayGuildCrestsAndBitsForSoloPlayers() {
        val w = GuildState()
        Guilds.join(w, unlockedSave(), "ashen_brotherhood", season1)
        assertTrue("mates alone reach the top chest", Guilds.weeklyTotal(w, season1) >= 600)
        var crests = 0
        for (c in Guilds.CHESTS) {
            val got = Guilds.claimChest(w, c.id, season1)
            assertNotNull(got)
            crests += got!!.guildCrests
            assertNull("claimed once per week", Guilds.claimChest(w, c.id, season1))
        }
        assertEquals(crests, w.guildCrests)
        assertEquals(85, w.watchwardenBits)
        assertTrue(Guilds.contribute(w, 50, season1))
        assertEquals(50, w.playerContribution)
        // Next week chests reset.
        Guilds.syncWeek(w, season1 + 7 * day)
        assertTrue(w.claimedChests.isEmpty())
        assertEquals(0, w.playerContribution)
        assertNotNull(Guilds.claimChest(w, "chest_bronze", season1 + 7 * day))
    }

    @Test fun guildShopSellsReturningLegacyTrophyForGuildCrests() {
        val w = GuildState()
        val f = FestivalState()
        val s3 = seasonStart(3)
        Guilds.join(w, unlockedSave(), "kilnwardens", s3)
        HearthFestivals.syncSeason(f, s3)
        for (c in Guilds.CHESTS) Guilds.claimChest(w, c.id, s3)
        w.guildCrests += 2_000
        val stock = Guilds.legacyStock(f, s3)
        assertTrue(stock.isNotEmpty())
        assertTrue(stock.all { it.seasonId in 1..2 })
        val trophy = stock.first()
        val before = w.guildCrests
        assertTrue(Guilds.buy(w, f, "gs_${trophy.id}", s3))
        assertTrue(f.trophies.isOwned(trophy.id))
        assertEquals(TrophySource.GUILD_SHOP, f.trophies.sources[trophy.id])
        assertEquals(before - trophy.rarity.guildCrestPrice, w.guildCrests)
        assertFalse(Guilds.legacyStock(f, s3).any { it.id == trophy.id })

        assertTrue(Guilds.buy(w, f, "gs_gems", s3))
        assertEquals(20L, w.pendingRewards.diamonds)
        assertTrue(Guilds.buy(w, f, "gs_mithril", s3))
        assertEquals(8L, w.pendingRewards.mithril)
        assertTrue(Guilds.buy(w, f, "gs_embers", s3))
        assertEquals(40_000L, w.pendingRewards.embers)
        w.guildCrests = 0
        assertFalse(Guilds.buy(w, f, "gs_bits", s3))
    }

    @Test fun watchwardenCoreUpgradesGrantPassiveBonuses() {
        val w = GuildState()
        val f = FestivalState()
        Guilds.join(w, unlockedSave(), "cinder_covenant", season1)
        w.watchwardenBits = 1_000
        assertEquals(1.0, Guilds.coreMultiplier(w, WatchwardenCore.EMBER), 1e-12)
        assertTrue(Guilds.upgradeCore(w, WatchwardenCore.EMBER))
        assertTrue(Guilds.upgradeCore(w, WatchwardenCore.EMBER))
        assertTrue(Guilds.upgradeCore(w, WatchwardenCore.ASSAULT))
        assertEquals(2, w.coreLevel(WatchwardenCore.EMBER))
        assertEquals(1_000 - 10 - 15 - 10, w.watchwardenBits)
        val b = Guilds.bonuses(w, f)
        assertEquals(1.01 * 1.01, b.emberGain, 1e-12)
        assertEquals(1.01, b.attackDamage, 1e-12)
        assertEquals(1.0, b.hull, 1e-12)
        f.trophies.grant("trophy_s1_iron", TrophySource.FESTIVAL_MILESTONE)
        assertEquals(1.01 * 1.01 * 1.02, Guilds.bonuses(w, f).emberGain, 1e-12)
        w.watchwardenBits = 0
        assertFalse(Guilds.upgradeCore(w, WatchwardenCore.AEGIS))
        assertEquals(setOf("Ember Core", "Assault Core", "Aegis Core", "Bounty Core"), WatchwardenCore.entries.map { it.label }.toSet())
    }

    @Test fun weeklyGuildContractsAreSharedGoalsDistinctFromChests() {
        val w = GuildState()
        Guilds.join(w, unlockedSave(), "ashen_brotherhood", season1)
        val kinds = Guilds.CONTRACTS.map { it.kind }.toSet()
        assertEquals(setOf(GuildContractKind.SHARED_BOSS_KILLS, GuildContractKind.TOTAL_WAVES_CLEARED, GuildContractKind.RUN_MILESTONES), kinds)
        val bosses = Guilds.contract("contract_bosses")!!
        // Mates alone never finish a contract: the player has to contribute.
        assertFalse(Guilds.contractComplete(w, bosses, season1))
        assertNull(Guilds.claimContract(w, bosses.id, season1))
        assertTrue(Guilds.recordContractProgress(w, GuildContractKind.SHARED_BOSS_KILLS, 20, season1))
        assertEquals(20L, Guilds.playerContractProgress(w, bosses))
        assertTrue(Guilds.mateContractProgress(w, bosses, season1) > 0)
        Guilds.recordContractProgress(w, GuildContractKind.SHARED_BOSS_KILLS, 40, season1)
        assertTrue(Guilds.contractComplete(w, bosses, season1))
        val before = w.guildCrests
        val got = Guilds.claimContract(w, bosses.id, season1)
        assertNotNull(got)
        assertEquals(before + bosses.guildCrests, w.guildCrests)
        assertNull("claimed once per week", Guilds.claimContract(w, bosses.id, season1))
        // Runs contract is untouched by boss progress.
        assertEquals(0L, Guilds.playerContractProgress(w, Guilds.contract("contract_runs")!!))
        // Next week contracts reset.
        Guilds.syncWeek(w, season1 + 7 * day)
        assertTrue(w.claimedContracts.isEmpty())
        assertEquals(0L, Guilds.playerContractProgress(w, bosses))
    }

    @Test fun guildCrestsArePermanentAcrossWeeksAndSeasons() {
        val w = GuildState()
        Guilds.join(w, unlockedSave(), "kilnwardens", season1)
        for (c in Guilds.CHESTS) Guilds.claimChest(w, c.id, season1)
        val crests = w.guildCrests
        val bits = w.watchwardenBits
        assertTrue(crests > 0)
        Guilds.syncWeek(w, season1 + 21 * day)
        assertEquals(crests, w.guildCrests)
        // Many Festival Seasons later (well past Season 10) the balance is unchanged.
        Guilds.syncWeek(w, seasonStart(10) + 40 * HearthFestivals.SEASON_LENGTH_MS)
        assertEquals(crests, w.guildCrests)
        assertEquals(bits, w.watchwardenBits)
        Guilds.leave(w)
        assertEquals(crests, w.guildCrests)
        assertEquals(crests, GuildState.fromJson(w.toJson().toString()).guildCrests)
    }

    // ------------------------------------------------------------------ Persistence

    @Test fun jsonRoundTrips() {
        val w = GuildState()
        val f = FestivalState()
        val s3 = seasonStart(3)
        Guilds.create(w, unlockedSave(), "Hearthbound", "HRTH", s3)
        for (c in Guilds.CHESTS) Guilds.claimChest(w, c.id, s3)
        Guilds.contribute(w, 75, s3)
        w.watchwardenBits += 100
        Guilds.upgradeCore(w, WatchwardenCore.AEGIS)
        Guilds.buy(w, f, "gs_gems", s3)
        val legacy = Guilds.legacyStock(f, s3).first()
        Guilds.buy(w, f, "gs_${legacy.id}", s3)
        HearthFestivals.recordProgress(f, FestivalMissionKind.BOSSES_FELLED, 5, s3)
        f.medals += 100
        HearthFestivals.claimMission(f, "fm_bosses_5", s3)
        HearthFestivals.buy(f, "fs_reroll", s3)

        val w2 = GuildState.fromJson(w.toJson().toString())
        assertEquals(w.toJson().toString(), w2.toJson().toString())
        assertEquals("Hearthbound", w2.guildName)
        assertTrue(w2.founded)
        assertEquals(w.guildCrests, w2.guildCrests)
        assertEquals(1, w2.coreLevel(WatchwardenCore.AEGIS))
        assertEquals(20L, w2.pendingRewards.diamonds)

        val f2 = FestivalState.fromJson(f.toJson().toString())
        assertEquals(f.toJson().toString(), f2.toJson().toString())
        assertTrue(f2.trophies.isOwned(legacy.id))
        assertEquals(TrophySource.GUILD_SHOP, f2.trophies.sources[legacy.id])
        assertEquals(5L, f2.pendingRewards.rerollShards)

        assertFalse(GuildState.fromJson(null as String?).inGuild)
        assertEquals(0, FestivalState.fromJson("not json").medals)
    }

    // ------------------------------------------------------------------ Screens

    @Test fun screensBuildAllTabsWithGuildAndFestivalText() {
        val ctx = RuntimeEnvironment.getApplication()
        val w = GuildState()
        val f = FestivalState()
        val s3 = seasonStart(3)
        val festivals = FestivalsAndTrophiesScreen(ctx, f, w, clock = { s3 })
        festivals.open()
        assertTrue(festivals.isOpen)
        for (t in FestivalsAndTrophiesScreen.Tab.entries) {
            festivals.selectTab(t)
            assertNotNull(find(festivals, "festivalsTab:${t.name}"))
        }
        festivals.selectTab(FestivalsAndTrophiesScreen.Tab.VAULT)
        for (t in Trophies.CATALOG) assertNotNull("vault tile ${t.id}", find(festivals, "trophyTile:${t.id}"))
        festivals.selectTab(FestivalsAndTrophiesScreen.Tab.MISSIONS)
        assertNotNull(find(festivals, "festivalMission:fm_waves_50"))

        val guilds = GuildsScreen(ctx, w, f, unlockedSave(), clock = { s3 })
        guilds.open()
        assertNotNull(find(guilds, "guildCreate"))
        Guilds.join(w, unlockedSave(), "kilnwardens", s3)
        for (t in GuildsScreen.Tab.entries) {
            guilds.selectTab(t)
            assertNotNull(find(guilds, "guildsTab:${t.name}"))
        }
        guilds.selectTab(GuildsScreen.Tab.SHOP)
        assertNotNull(find(guilds, "guildShop:gs_gems"))
        guilds.selectTab(GuildsScreen.Tab.WATCHWARDEN)
        for (c in WatchwardenCore.entries) assertNotNull(find(guilds, "watchwardenCore:${c.name}"))

        val locked = GuildsScreen(ctx, GuildState(), FestivalState(), lockedSave(), clock = { s3 })
        locked.open()
        assertNotNull(find(locked, "guildsLocked"))

        val texts = ArrayList<String>()
        collectText(festivals, texts)
        collectText(guilds, texts)
        assertTrue(texts.any { it.contains("Guild Crests") })
        assertTrue(texts.none { it.contains("Guild " + "Coins") })
    }

    @Test fun screenActionsClaimAndBuy() {
        val ctx = RuntimeEnvironment.getApplication()
        val w = GuildState()
        val f = FestivalState()
        val s3 = seasonStart(3)
        HearthFestivals.recordProgress(f, FestivalMissionKind.WAVES_CLEARED, 60, s3)
        val festivals = FestivalsAndTrophiesScreen(ctx, f, w, clock = { s3 })
        festivals.open()
        find(festivals, "festivalClaim:fm_waves_50")!!.performClick()
        assertEquals(20, f.medals)

        Guilds.join(w, unlockedSave(), "kilnwardens", s3)
        val guilds = GuildsScreen(ctx, w, f, unlockedSave(), clock = { s3 })
        guilds.open()
        find(guilds, "guildChestClaim:chest_gold")!!.performClick()
        assertEquals(180, w.guildCrests)
    }

    // ------------------------------------------------------------------ Rules

    @Test fun newFilesUseOnlyWarmColors() {
        for (file in newFiles()) {
            for (m in Regex("0x([0-9A-Fa-f]{8})").findAll(file.readText())) {
                val c = m.groupValues[1].toLong(16).toInt()
                val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
                assertTrue("cool colour in ${file.name}: ${m.value}", b <= g && b <= r)
            }
        }
        for (c in GuildsScreen.PALETTE + FestivalsAndTrophiesScreen.PALETTE) {
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            assertTrue(b <= g && b <= r)
        }
        assertEquals(0xFF000000.toInt(), GuildsScreen.BLACK)
        assertEquals(0xFFE3C77A.toInt(), FestivalsAndTrophiesScreen.GOLD)
    }

    @Test fun newFilesAvoidBannedWordsAndOldCurrencyName() {
        val banned = listOf(
            Regex("exten" + "sion", RegexOption.IGNORE_CASE),
            Regex("guild " + "coins?", RegexOption.IGNORE_CASE),
            Regex("forge " + "heirloom", RegexOption.IGNORE_CASE),
            Regex("multi-?\\s*shot", RegexOption.IGNORE_CASE),
            Regex("light\\s+speed", RegexOption.IGNORE_CASE),
            Regex("rapid\\s+fire", RegexOption.IGNORE_CASE),
            Regex("bounce\\s+shot", RegexOption.IGNORE_CASE),
            Regex("\\brend\\b", RegexOption.IGNORE_CASE),
        )
        for (file in newFiles()) {
            val text = file.readText()
            for (re in banned) assertFalse("${file.name} matches /${re.pattern}/", re.containsMatchIn(text))
        }
        val labels = Trophies.CATALOG.flatMap { listOf(it.name, it.lore, it.statLabel) } +
            HearthFestivals.MISSIONS.map { it.title } + Guilds.STARTER_GUILDS.map { it.name + " " + it.motto }
        assertTrue(labels.isNotEmpty())
    }

@Test fun olderSaveKeysStillRestoreGuildMembershipAndProgress() {
        val d = unlockedSave()
        assertNull(Guilds.join(d.guildState, d, "kilnwardens", season1))
        d.guildState.guildCrests = 77
        val j = com.toasteralley.emberwatch.data.SaveStore.toJson(d)
        // Saves written before the rename stored the Guilds object under "warbandState",
        // with the membership fields "warbandId" and "warbandName".
        val g = j.getJSONObject("guildState")
        g.put("warbandId", g.remove("guildId"))
        g.put("warbandName", g.remove("guildName"))
        j.put("warbandState", j.remove("guildState"))
        val back = com.toasteralley.emberwatch.data.SaveStore.fromJson(JSONObject(j.toString()))
        assertTrue(back.guildState.inGuild)
        assertEquals("kilnwardens", back.guildState.guildId)
        assertEquals(d.guildState.guildName, back.guildState.guildName)
        assertTrue(back.guildState.guildName.isNotEmpty())
        assertEquals(77, back.guildState.guildCrests)
        val written = com.toasteralley.emberwatch.data.SaveStore.toJson(back)
        assertTrue(written.has("guildState"))
        assertFalse(written.has("warbandState"))
        assertTrue(written.getJSONObject("guildState").has("guildId"))
        assertFalse(written.getJSONObject("guildState").has("warbandId"))
    }
}
