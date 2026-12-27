package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * Release stress suite (Dec 26, 2026): hundreds of real-engine runs in both launch modes.
 *  - Lean v1.0 launch: 64 first-time players x 5 runs in a row (320 runs), from a fresh save.
 *  - Full system: 300 runs with randomised Ancients, Runes, Rune Proficiency, Blessings, Heirlooms, The Forge,
 *    Research Bay, Guilds, Hearth Festivals and every wave band up to past Stage 1 Wave 20,000.
 * Every run checks for exceptions, NaN / Infinity and broken limits, and every save survives a save / load round trip.
 */
class ReleaseStressTest {
    @Before fun defaults() { LaunchConfig.resetToLaunchDefaults() }
    @After fun restore() { LaunchConfig.resetToLaunchDefaults() }

    private fun ok(name: String, v: Double, ctx: String) = assertTrue("$name = $v ($ctx)", v.isFinite() && v >= 0.0)

    private fun checkEngine(e: GameEngine, ctx: String) {
        ok("health", e.health, ctx); ok("maxHealth", e.maxHealth, ctx); ok("cash", e.cash, ctx); ok("runEmber", e.runEmber, ctx)
        ok("damage", e.effectiveDamage, ctx); ok("fireRate", e.effectiveFireRate, ctx); ok("wallHp", e.wallHp, ctx)
        assertTrue("health above max ($ctx)", e.health <= e.maxHealth * 1.000001)
        assertTrue("mobs ${e.mobs.size} ($ctx)", e.mobs.size <= GameEngine.MAX_MOBS + HollowEye.MAX_ALIVE)
        for (m in e.mobs) {
            assertTrue("mob position ($ctx)", m.x.isFinite() && m.y.isFinite())
            assertTrue("mob hp ${m.hp} ($ctx)", m.hp.isFinite() && m.maxHp.isFinite() && m.maxHp > 0 && m.shield.isFinite() && m.damage.isFinite())
        }
    }

    private fun roundTrip(s: SaveData, ctx: String): SaveData {
        val json = SaveStore.toJson(s).toString()
        assertFalse("save has NaN / Infinity ($ctx)", json.contains("NaN") || json.contains("Infinity"))
        val back = SaveStore.fromJson(org.json.JSONObject(json))
        assertEquals(ctx, s.ember, back.ember, abs(s.ember) * 1e-9)
        assertEquals(ctx, s.workshop.filterValues { it > 0 }, back.workshop.filterValues { it > 0 })
        assertEquals(ctx, s.research.filterValues { it > 0 }, back.research.filterValues { it > 0 })
        assertEquals(ctx, s.emberTokens, back.emberTokens)
        return back
    }

    // ------------------------------------------------------------------ Lean v1.0 launch

    @Test fun leanLaunchFirstTimePlayersSurvive320Runs() {
        LaunchConfig.unlockAllSystemsForTesting = false
        var runs = 0; var waves = 0L; var best = 0; val firstWaves = ArrayList<Int>()
        for (player in 0 until 64) {
            var save = SaveData()
            val rng = Random(player)
            // First login: 4 starters, the Vault and the Research Bay locked, no post-launch system.
            val starters = Upgrade.entries.filter { !it.retired && WorkshopUnlocks.isUnlocked(it, save) }.map { it.label }.toSet()
            assertEquals(setOf("Strike", "Strike Rate", "Health", "Heal"), starters)
            assertFalse(LaunchConfig.vaultOpen(save)); assertFalse(StageUnlocks.researchBayOpen(save))
            for (s in PostLaunchSystem.entries) assertFalse(LaunchConfig.isAvailable(s))
            for (run in 0 until 5) {
                val ctx = "player $player run $run"
                val zeroMultiplier = player % 8 == 7
                val vaultAtStart = LaunchConfig.vaultOpen(save)
                val stage = if (player % 4 == 3) Stages.highestUnlocked(save) else 1
                save.selectedStage = stage
                val e = GameEngine(save, emberMultiplier = if (zeroMultiplier) 0.0 else EmberMultipliers.total(save, emptySet(), 0L),
                    stage = stage, seed = player * 1000L + run)
                assertEquals("runs start on wave 1", 1, e.wave)
                val buyable = Upgrade.entries.filter { !it.retired }
                var t = 0
                while (!e.gameOver && t < 60 * 60 * 22) {      // up to 22 game minutes (about 40 waves) per run
                    e.step(); t++
                    if (t % 45 == 0) {
                        val u = buyable[rng.nextInt(buyable.size)]
                        val open = e.isRunUpgradeOpen(u)
                        if (!open) assertEquals(BuyResult.LOCKED, e.buyRunUpgrade(u))
                        if (u.tab == WorkshopTab.LEDGER && !LaunchConfig.vaultOpen(save)) assertFalse("Vault closed ($ctx)", open)
                        listOf(Upgrade.DAMAGE, Upgrade.ATTACK_SPEED, Upgrade.HEALTH, Upgrade.HEAL).minBy { e.runUpgradeCost(it) }.let { e.buyRunUpgrade(it) }
                    }
                    if (t % 120 == 0) {
                        checkEngine(e, ctx)
                        assertFalse("no Blessing prompt in lean launch ($ctx)", e.blessingChoiceReady)
                        assertTrue("no Ancient in lean launch ($ctx)", Ancient.active.none { e.has(it) })
                    }
                }
                assertTrue("mobs drop Ember Tokens ($ctx)", e.kills == 0 || e.runEmberTokens >= e.kills.toLong())
                if (e.kills >= 10) assertTrue("base Ember always pays, multiplier x0 included ($ctx): ${e.runEmber}", e.runEmber >= 1.0)
                save.ember += e.takeUnbankedEmber()
                RunRewards.applyRunEnd(save, e.wave, stage)
                if (e.kills > 0) assertTrue("Vault opens once Ember Tokens are saved ($ctx)", LaunchConfig.vaultOpen(save))
                assertEquals("Research Bay opens exactly at Stage 1 Wave 40 ($ctx)",
                    (1..StageDefinitions.STAGE_COUNT).any { Stages.best(save, it) >= 40 } || save.bestWave > 40, StageUnlocks.researchBayOpen(save))
                if (run == 0) { assertFalse(vaultAtStart); firstWaves += e.wave }
                // Spend like a new player: unlock and buy whatever is affordable, in a random order.
                repeat(60) {
                    val u = buyable[rng.nextInt(buyable.size)]
                    val before = save.ember
                    if (!WorkshopUnlocks.isUnlocked(u, save)) WorkshopUnlocks.unlock(u, save) else Workshop.buy(u, save, false)
                    assertTrue("Ember never goes negative ($ctx)", save.ember >= 0.0 && save.ember <= before)
                }
                if (StageUnlocks.researchBayOpen(save)) {
                    val bay = ResearchBay(save)
                    for (p in ResearchProject.entries) {
                        if (!LaunchConfig.researchVisible(p)) assertFalse("hidden line ${p.label}", StageUnlocks.visibleResearch(p, save))
                        else if (StageUnlocks.visibleResearch(p, save)) bay.start(p)
                    }
                }
                save = roundTrip(save, ctx)
                runs++; waves += e.wave; best = maxOf(best, e.wave)
            }
        }
        println("STRESS lean: runs=$runs waves=$waves best=$best firstRunWaves=${firstWaves.min()}..${firstWaves.max()}")
        assertEquals(320, runs)
    }

    @Test fun leanLaunchStagesOpenOneByOneAtWave100() {
        LaunchConfig.unlockAllSystemsForTesting = false
        val save = SaveData()
        for (n in 1..5) {
            assertEquals(n, Stages.highestUnlocked(save))
            RunRewards.applyRunEnd(save, 100, n)      // fell on wave 100: 99 cleared
            assertEquals("99 cleared waves are not enough", n, Stages.highestUnlocked(save))
            RunRewards.applyRunEnd(save, 101, n)
            assertEquals(minOf(n + 1, 5), Stages.highestUnlocked(save))
        }
        for (s in PostLaunchSystem.entries) assertFalse(s.label, LaunchConfig.isAvailable(s))
    }

    // ------------------------------------------------------------------ Every system unlocked

    private fun fullSave(rng: Random, now: Long): SaveData = SaveData().apply {
        ember = 1e40; diamonds = 10_000_000; mithril = 1_000_000; bestWave = 20_000; emberTokens = 1_000_000
        for (n in 1..5) stageBestWave[n] = 20_000
        WorkshopUnlocks.unlockAll(this)
        val depth = rng.nextDouble()
        for (p in ResearchProject.entries) if (!p.isRetired && rng.nextDouble() < 0.8) research[p.saveKey] = (p.maxLevel * depth * rng.nextDouble(0.5, 1.0)).toInt().coerceAtMost(p.maxLevel)
        for (u in Upgrade.entries) if (!u.retired && rng.nextDouble() < 0.9)
            workshop[u.saveKey] = (minOf(WorkshopLabs.effectiveMax(u, this), 12_000) * depth * rng.nextDouble(0.3, 1.0)).toInt()
        enhancement = rng.nextInt(0, Enhancement.ENHANCEMENT_CAP + 1)
        for (u in Ancient.active.shuffled(rng).take(rng.nextInt(1, 10))) {
            uwUnlockOrder += u.name
            for (i in u.stats.indices) uwStats["${u.name}.$i"] = rng.nextInt(0, u.stat(i).maxLevel + 1)
        }
        if (uwUnlockOrder.size == 9) for (u in Ancient.active) if (rng.nextBoolean()) uwPlus += u.name
        for (r in Rune.entries) if (rng.nextDouble() < 0.9) runeCopies[r.id] = rng.nextInt(1, Runes.MAX_COPIES + 1)
        for (r in Rune.entries.shuffled(rng)) { Runes.toggleEquip(this, r); if (rng.nextBoolean()) Runes.gainProficiency(this, r) }
        ForgeHeirlooms.evaluate(this)
        lifetime.kills = 1_000_000_000; lifetime.bossesKilled = 1_000_000; totalRuns = 100_000
        ForgeHeirlooms.evaluate(this)
        blessingAutoPick = rng.nextBoolean()
        // Guilds and Hearth Festivals
        Guilds.join(guildState, this, Guilds.STARTER_GUILDS[rng.nextInt(Guilds.STARTER_GUILDS.size)].id, now)
        for (k in GuildContractKind.entries) Guilds.recordContractProgress(guildState, k, 1_000_000, now)
        for (c in Guilds.CONTRACTS) Guilds.claimContract(guildState, c.id, now)
        for (i in Guilds.guildShopItems(festivalState, now)) Guilds.buy(guildState, festivalState, i.id, now)
        for (core in WatchwardenCore.entries) repeat(5) { Guilds.upgradeCore(guildState, core) }
        for (k in FestivalMissionKind.entries) HearthFestivals.recordProgress(festivalState, k, 1_000_000_000, now)
        HearthFestivals.claimAllMissions(festivalState, now); HearthFestivals.grantMilestones(festivalState, now)
        for (i in HearthFestivals.shopItems(now)) HearthFestivals.buy(festivalState, i.id, now)
    }

    @Test fun fullSystemSurvives300RandomRuns() {
        LaunchConfig.unlockAllSystemsForTesting = true
        val now = 1_798_300_000_000L
        val starts = listOf(1, 24, 59, 99, 250, 999, 2_500, 9_999, 19_990, 20_001)
        var runs = 0; var waves = 0L; var falls = 0; var blessings = 0
        val rosterSeen = HashSet<RosterMob>(); val fired = HashSet<Ancient>()
        for (i in 0 until 300) {
            val rng = Random(9_000 + i)
            val save = fullSave(rng, now + i * 86_400_000L)
            val stage = 1 + i % 5
            save.selectedStage = stage
            val start = starts[i % starts.size]
            val ctx = "full run $i stage $stage wave $start"
            val stats = TowerStats.resolve(save)
            assertTrue("Ricochet caps ($ctx)", stats.bounceChance <= 0.65 + 1e-9 || Runes.equipped(save).isNotEmpty())
            assertTrue("Strike Distance cap ($ctx)", stats.range <= GameEngine.strikeDistanceCap(GameEngine.DEFAULT_WORLD_H) + 1e-6)
            val e = GameEngine(save, emberMultiplier = EmberMultipliers.total(save, emptySet(), now), stage = stage,
                enhancementLevel = save.enhancement, startWave = start, seed = i.toLong(), godMode = i % 3 != 0)
            val from = e.wave
            for (t in 0 until 60 * 70) {
                if (e.gameOver) break
                e.step()
                if (t % 600 == 300) for (u in Ancient.active) if (e.has(u) && e.debugTrigger(u)) fired += u
                if (t % 30 == 0) {
                    checkEngine(e, ctx)
                    if (e.blessingChoiceReady) e.blessingOffer().firstOrNull()?.let { if (e.chooseBlessing(it)) blessings++ }
                    e.mobs.forEach { m -> m.roster?.let { rosterSeen += it } }
                    Upgrade.entries[rng.nextInt(Upgrade.entries.size)].let { if (!it.retired) e.buyRunUpgrade(it) }
                }
            }
            save.ember += e.takeUnbankedEmber(); ok("bank", save.ember, ctx)
            if (e.gameOver) falls++
            RunRewards.applyRunEnd(save, e.wave, stage)
            val back = roundTrip(save, ctx)
            assertEquals(ctx, save.uwUnlockOrder, back.uwUnlockOrder); assertEquals(ctx, save.runeCopies, back.runeCopies)
            runs++; waves += e.wave - from + 1
        }
        println("STRESS full: runs=$runs waves=$waves falls=$falls blessings=$blessings roster=${rosterSeen.size} ancientsFired=${fired.size}")
        assertEquals(300, runs)
        assertEquals("all 12 mobs met", RosterMob.entries.toSet(), rosterSeen)
        assertEquals("all 7 timed Ancients fired", 7, fired.size)
    }

    @Test fun stage1Wave20000TargetIsExact() {
        assertEquals(6.97e20, WaveRules.hpScale(20_000), 0.005e20)
        assertEquals(3.86e9, WaveRules.damageScale(20_000), 0.005e9)
        assertEquals(1.0, StageDefinitions.get(1).hpMult, 0.0); assertEquals(1.0, StageDefinitions.get(1).damageMult, 0.0)
        for (n in 1..25) for (w in intArrayOf(1, 100, 1_000, 20_000)) {
            assertTrue((WaveRules.hpScale(w) * StageDefinitions.planned(n).hpMult).isFinite())
            assertTrue((WaveRules.damageScale(w) * StageDefinitions.planned(n).damageMult).isFinite())
        }
    }

    @Test fun theForgeCostsStayFiniteAndRising() {
        var last = 0.0
        for (l in 0 until Enhancement.ENHANCEMENT_CAP) { val c = Enhancement.cost(l); assertTrue(c.isFinite() && c > last); last = c }
        assertEquals(5e9, Enhancement.cost(0), 1.0)
    }
}
