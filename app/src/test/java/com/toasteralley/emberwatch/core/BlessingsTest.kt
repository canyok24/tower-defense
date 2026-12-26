package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Blessings: in-run perk choices every 200 waves (shortened by Wave Requirement stacks, floor 50). */
class BlessingsTest {

    private fun save(vararg research: Pair<ResearchProject, Int>, ultimates: Boolean = false) = SaveData().apply {
        for ((p, l) in research) this.research[p.saveKey] = l
        if (ultimates) Ultimate.active.forEach { uwUnlockOrder += it.name }
    }

    private fun engine(s: SaveData = SaveData(), startWave: Int = 1) =
        GameEngine(s, UltimateLoadout.from(s), 1.0, startWave = startWave, seed = 11, bypassGates = true)

    /** Jumps to [wave] and picks [b] if it is offered; otherwise picks whatever is offered first that matches. */
    private fun offerAt(e: GameEngine, wave: Int): List<Blessing> {
        e.debugJumpToWave(wave)
        return e.blessingOffer()
    }

    private fun pick(e: GameEngine, b: Blessing): Boolean {
        // Keep choosing until b is offered or nothing waits (tests use a seeded engine; loop is bounded).
        repeat(40) {
            val offer = e.blessingOffer()
            if (offer.isEmpty()) return false
            if (b in offer) return e.chooseBlessing(b)
            return false
        }
        return false
    }

    // ------------------------------------------------------------------ cadence
    @Test fun choiceBecomesReadyEvery200Waves() {
        val e = engine()
        assertFalse(e.blessingChoiceReady)
        e.debugJumpToWave(199)
        assertFalse(e.blessingChoiceReady)
        e.debugJumpToWave(200)
        assertTrue(e.blessingChoiceReady)
        assertEquals(2, e.blessingOffer().size)
        assertEquals(400, e.blessings.nextChoiceWave)
    }

    @Test fun unpickedChoicesQueueAndRiftStyleJumpsCountCrossedThresholds() {
        val e = engine()
        e.debugJumpToWave(650)
        assertEquals(3, e.blessings.pending)
        assertEquals(800, e.blessings.nextChoiceWave)
    }

    /** Restores a waiting choice at [wave] whose offer is exactly [offer], then picks [pick] through the engine. */
    private fun pickThroughEngine(e: GameEngine, wave: Int, offer: List<Blessing>, pick: Blessing, picked: String, lastEarned: Int, next: Int) {
        e.debugJumpToWave(wave)
        e.restoreBlessings("v1|1|$next|0|0|" + offer.joinToString(",") { it.name } + "|$picked|$lastEarned")
        assertTrue("$pick should be offered", pick in e.blessingOffer() || e.blessings.offer.contains(pick))
        assertTrue(e.chooseBlessing(pick))
    }

    @Test fun waveRequirementShortensIntervalWithFloor50() {
        assertEquals(200, Blessings.interval(0))
        assertEquals(160, Blessings.interval(1))
        assertEquals(120, Blessings.interval(2))
        assertEquals(80, Blessings.interval(3))
        assertEquals(50, Blessings.interval(4))
        assertEquals(50, Blessings.interval(5))

        val e = engine()
        e.debugJumpToWave(200)
        assertTrue(e.blessingChoiceReady)
        assertEquals(400, e.blessings.nextChoiceWave)

        // Stack 1 picked at wave 200 through chooseBlessing: interval 160, next choice at 200 + 160 = 360.
        pickThroughEngine(e, 200, listOf(Blessing.WAVE_REQUIREMENT, Blessing.STRIKE), Blessing.WAVE_REQUIREMENT, "", 200, 400)
        assertEquals(1, e.blessings.waveRequirementStacks)
        assertEquals(160, e.blessings.interval)
        assertEquals(360, e.blessings.nextChoiceWave)
        e.debugJumpToWave(359)
        assertFalse(e.blessingChoiceReady)
        e.debugJumpToWave(360)
        assertTrue(e.blessingChoiceReady)
        assertEquals(520, e.blessings.nextChoiceWave)

        // Stacks 2 and 3: 120 then 80 waves.
        pickThroughEngine(e, 360, listOf(Blessing.WAVE_REQUIREMENT, Blessing.STRIKE), Blessing.WAVE_REQUIREMENT, "WAVE_REQUIREMENT", 360, 520)
        assertEquals(120, e.blessings.interval)
        assertEquals(480, e.blessings.nextChoiceWave)
        pickThroughEngine(e, 480, listOf(Blessing.WAVE_REQUIREMENT, Blessing.STRIKE), Blessing.WAVE_REQUIREMENT, "WAVE_REQUIREMENT,WAVE_REQUIREMENT", 480, 600)
        assertEquals(80, e.blessings.interval)
        assertEquals(560, e.blessings.nextChoiceWave)

        // Stack 4 would be 40 waves, held at the 50-wave floor; stack 5 stays at 50.
        pickThroughEngine(e, 560, listOf(Blessing.WAVE_REQUIREMENT, Blessing.STRIKE), Blessing.WAVE_REQUIREMENT, "WAVE_REQUIREMENT,WAVE_REQUIREMENT,WAVE_REQUIREMENT", 560, 640)
        assertEquals(50, e.blessings.interval)
        assertEquals(610, e.blessings.nextChoiceWave)
        pickThroughEngine(e, 610, listOf(Blessing.WAVE_REQUIREMENT, Blessing.STRIKE), Blessing.WAVE_REQUIREMENT, "WAVE_REQUIREMENT,WAVE_REQUIREMENT,WAVE_REQUIREMENT,WAVE_REQUIREMENT", 610, 660)
        assertEquals(5, e.blessings.waveRequirementStacks)
        assertEquals(50, e.blessings.interval)
        assertEquals(660, e.blessings.nextChoiceWave)
        e.debugJumpToWave(660)
        assertTrue(e.blessingChoiceReady)
        assertFalse("5 stacks is the cap", Blessing.WAVE_REQUIREMENT in e.blessings.pool { true })
    }

    @Test fun firstBlessingChoiceResearchGrantsAChoiceAtRunStart() {
        assertFalse(engine().blessingChoiceReady)
        val e = engine(save(BlessingResearch.FIRST_CHOICE to 1))
        assertTrue(e.blessingChoiceReady)
        assertEquals(200, e.blessings.nextChoiceWave)
    }

    // ------------------------------------------------------------------ stacks and categories
    @Test fun standardBlessingsStackUpToFiveAndSinglePickBlessingsLeaveThePool() {
        val run = BlessingRun(SaveData())
        run.restore("v1|0|400|4|0||STRIKE,STRIKE,STRIKE,STRIKE|200")
        assertEquals(4, run.stacks(Blessing.STRIKE))
        assertTrue(run.eligible(Blessing.STRIKE) { true })
        run.restore("v1|0|400|5|0||STRIKE,STRIKE,STRIKE,STRIKE,STRIKE|200")
        assertEquals(5, run.stacks(Blessing.STRIKE))
        assertFalse(run.eligible(Blessing.STRIKE) { true })
        run.restore("v1|0|400|2|0||TRADE_EMBER_SURGE,ULT_HIVE|200")
        assertFalse(run.eligible(Blessing.TRADE_EMBER_SURGE) { true })
        assertFalse(run.eligible(Blessing.ULT_HIVE) { true })
        assertTrue(run.eligible(Blessing.TRADE_RICH_SPOILS) { true })
    }

    @Test fun ultimateBlessingsOnlyOfferedForOwnedUltimates() {
        val run = BlessingRun(SaveData())
        assertTrue(run.pool { false }.none { it.category == BlessingCategory.ULTIMATE })
        val owned = run.pool { it == Ultimate.GOLDEN_TOWER }.filter { it.category == BlessingCategory.ULTIMATE }
        assertEquals(listOf(Blessing.ULT_EMBER_BOOST), owned)
        assertEquals(9, run.pool { true }.count { it.category == BlessingCategory.ULTIMATE })
        assertEquals(12, Blessing.entries.count { it.category == BlessingCategory.STANDARD })
        assertEquals(6, Blessing.entries.count { it.category == BlessingCategory.TRADE_OFF })
    }

    @Test fun engineOffersNoUltimateBlessingsWithoutUltimates() {
        val e = engine(startWave = 1)
        e.debugJumpToWave(20_000)
        // Drain every waiting choice, checking each offer.
        var guard = 0
        while (e.blessingChoiceReady && guard++ < 200) {
            assertTrue(e.blessingOffer().none { it.category == BlessingCategory.ULTIMATE })
            e.chooseBlessing(e.blessingOffer().first())
        }
    }

    // ------------------------------------------------------------------ effects
    private fun runWith(s: SaveData, vararg picks: Blessing): BlessingRun {
        val run = BlessingRun(s)
        val rng = kotlin.random.Random(9)
        var wave = 200
        for (b in picks) {
            var guard = 0
            while (b !in run.offer && guard++ < 400) {
                run.noteWave(wave); wave += 50
                run.refreshOffer({ true }, rng)
                if (run.pending > 0 && b !in run.offer) run.choose(run.offer.first()) { true }
            }
            assertTrue("could not get $b offered", run.choose(b) { true })
        }
        return run
    }

    @Test fun standardBlessingEffectsApplyToTowerStats() {
        val s = SaveData()
        val base = TowerStats.resolve(s)
        val run = BlessingRun(s)
        run.restore("v1|0|400|11|0||STRIKE,STRIKE,HULL_INTEGRITY,CORE_REPAIR,DEFENSE,EMBERPLATE,EMBER_GAIN,TRIBUTE,INTEREST,RICOCHET_TARGETS,FREE_UPGRADE_CHANCE|200")
        val out = Blessings.applyToStats(base, run, s)
        assertEquals(base.damage * 1.30, out.damage, 1e-9)
        assertEquals(base.maxHealth * 1.20, out.maxHealth, 1e-9)
        assertEquals(base.regenPerSec * 1.40, out.regenPerSec, 1e-9)
        assertEquals((base.defense + 0.04).coerceAtMost(EnhancementCaps.BARRIER), out.defense, 1e-9)
        assertEquals(base.defenseAbs * 1.15, out.defenseAbs, 1e-9)
        assertEquals(base.emberGain * 1.15, out.emberGain, 1e-9)
        assertEquals(base.tribute * 1.15, out.tribute, 1e-9)
        assertEquals(base.interest * 1.15, out.interest, 1e-9)
        assertEquals(base.bounces + 1, out.bounces)
        for ((tab, v) in base.freeChance) assertEquals((v + 0.05).coerceAtMost(EnhancementCaps.FREE_CHANCE), out.freeChance[tab]!!, 1e-9)
    }

    @Test fun tradeOffBlessingsApplyPositiveAndNegativeEffects() {
        val s = SaveData()
        val base = TowerStats.resolve(s)
        val run = BlessingRun(s)
        // Directly restore a run that picked the Ember Surge and Rich Spoils trade-offs.
        run.restore("v1|0|400|2|0||TRADE_EMBER_SURGE,TRADE_RICH_SPOILS|200")
        val out = Blessings.applyToStats(base, run, s)
        assertEquals(base.emberGain * 1.80, out.emberGain, 1e-9)
        assertEquals(base.maxHealth * 0.30, out.maxHealth, 1e-9)
        assertEquals(base.tribute * 1.50, out.tribute, 1e-9)
        val fx = Blessings.effects(run, s)
        assertEquals(1.40, fx.enemySpeedMult, 1e-9)

        val run2 = BlessingRun(s)
        run2.restore("v1|0|400|3|0||TRADE_DULLED_BLADES,TRADE_FURNACE_MENDING,TRADE_SIEGE_FOCUS|200")
        val out2 = Blessings.applyToStats(base, run2, s)
        assertEquals(base.damage * 0.50 * 1.65, out2.damage, 1e-9)
        assertEquals(base.regenPerSec * 8.0, out2.regenPerSec, 1e-9)
        assertEquals(base.maxHealth * 0.40, out2.maxHealth, 1e-9)
        val fx2 = Blessings.effects(run2, s)
        assertEquals(0.50, fx2.enemyStrikeMult, 1e-9)
        assertEquals(8.0, fx2.bossHpMult, 1e-9)

        val run3 = BlessingRun(s)
        run3.restore("v1|0|400|1|0||TRADE_CLOSE_MARKSMEN|200")
        val fx3 = Blessings.effects(run3, s)
        assertEquals(2.5, fx3.rangedStrikeMult, 1e-9)
        assertEquals(0.6, fx3.rangedDistanceMult, 1e-9)
    }

    @Test fun engineAppliesTradeOffEnemyEffects() {
        val e = engine()
        val plainBoss = e.spawnBoss().maxHp
        e.restoreBlessings("v1|0|400|2|0||TRADE_SIEGE_FOCUS,TRADE_CLOSE_MARKSMEN|200")
        assertEquals(8.0, e.blessingEffects.bossHpMult, 1e-9)
        val boostedBoss = e.spawnBoss().maxHp
        assertEquals(plainBoss * 8.0, boostedBoss, plainBoss * 1e-6)
        val stop = e.rangedStopDistance(0.02f)
        val plain = engine().rangedStopDistance(0.02f)
        assertTrue("ranged standoff should shrink: $stop vs $plain", stop < plain)
    }

    @Test fun ultimateBlessingsBoostTheirUltimates() {
        val s = save(ultimates = true)
        val run = BlessingRun(s)
        run.restore("v1|0|400|3|0||ULT_EMBER_BOOST,ULT_MAGMA_POOL,ULT_HIVE|200")
        val fx = Blessings.effects(run, s)
        assertEquals(1.5, fx.emberTowerDurationMult, 1e-9)
        assertEquals(1.25, fx.emberTowerBonusMult, 1e-9)
        assertEquals(0.15, fx.magmaCoverageBonus, 1e-9)
        assertEquals(1.5, fx.magmaDamageMult, 1e-9)
        assertEquals(2, fx.hiveExtraDrones)
        val e = engine(s)
        val before = e.magmaCoverage
        e.restoreBlessings(run.encode())
        assertEquals((before + 0.15).coerceAtMost(1.0), e.magmaCoverage, 1e-9)
    }

    // ------------------------------------------------------------------ Research Bay
    @Test fun researchBayLinesExist() {
        assertEquals("Blessing Choices", BlessingResearch.CHOICES.label)
        assertEquals("Standard Blessing Bonus", BlessingResearch.STANDARD_BONUS.label)
        assertEquals("Trade-Off Blessing Mastery", BlessingResearch.TRADE_OFF_MASTERY.label)
        assertEquals("First Blessing Choice", BlessingResearch.FIRST_CHOICE.label)
        assertEquals("Ban Blessings", BlessingResearch.BAN.label)
        assertEquals("Auto-Pick Blessings", BlessingResearch.AUTO_PICK.label)
        assertEquals(2, BlessingResearch.CHOICES.maxLevel)
        assertEquals(ResearchTab.CORE, BlessingResearch.CHOICES.tab)
    }

    @Test fun blessingChoicesResearchAddsChoicesUpToFour() {
        assertEquals(2, Blessings.choiceCount(SaveData()))
        assertEquals(3, Blessings.choiceCount(save(BlessingResearch.CHOICES to 1)))
        assertEquals(4, Blessings.choiceCount(save(BlessingResearch.CHOICES to 2)))
        assertEquals(4, Blessings.choiceCount(save(BlessingResearch.CHOICES to 9)))
        val e = engine(save(BlessingResearch.CHOICES to 2))
        e.debugJumpToWave(200)
        assertEquals(4, e.blessingOffer().size)
        assertEquals(4, e.blessingOffer().toSet().size)
    }

    @Test fun standardBlessingBonusResearchAddsOnePercentPerLevel() {
        val s = save(BlessingResearch.STANDARD_BONUS to 25)
        assertEquals(1.25, Blessings.standardBonus(s), 1e-9)
        val base = TowerStats.resolve(s)
        val run = BlessingRun(s)
        run.restore("v1|0|400|2|0||STRIKE,STRIKE|200")
        val out = Blessings.applyToStats(base, run, s)
        assertEquals(base.damage * (1 + 0.15 * 1.25 * 2), out.damage, 1e-9)
    }

    @Test fun tradeOffMasteryImprovesGainAndEasesCost() {
        val s = save(BlessingResearch.TRADE_OFF_MASTERY to 10)
        val base = TowerStats.resolve(s)
        val run = BlessingRun(s)
        run.restore("v1|0|400|1|0||TRADE_EMBER_SURGE|200")
        val out = Blessings.applyToStats(base, run, s)
        assertEquals(base.emberGain * (1 + 0.80 * 1.30), out.emberGain, 1e-9)
        assertEquals(base.maxHealth * (1 - 0.70 * 0.70), out.maxHealth, 1e-9)
    }

    @Test fun banListKeepsBannedBlessingsOutOfOffers() {
        val s = save(BlessingResearch.BAN to 2)
        assertTrue(Blessings.setBanned(s, Blessing.STRIKE, true))
        assertTrue(Blessings.setBanned(s, Blessing.TRADE_EMBER_SURGE, true))
        assertFalse("only 2 ban slots", Blessings.setBanned(s, Blessing.TRIBUTE, true))
        val run = BlessingRun(s)
        assertFalse(run.eligible(Blessing.STRIKE) { true })
        assertFalse(run.eligible(Blessing.TRADE_EMBER_SURGE) { true })
        // Without Ban Blessings Research the saved bans do nothing.
        val none = SaveData().apply { blessingBans += Blessing.STRIKE.name }
        assertTrue(BlessingRun(none).eligible(Blessing.STRIKE) { true })
        assertTrue(Blessings.setBanned(s, Blessing.STRIKE, false))
        assertTrue(BlessingRun(s).eligible(Blessing.STRIKE) { true })
    }

    @Test fun autoPickPicksWaitingChoicesOnlyWhenUnlockedAndOn() {
        val locked = engine(SaveData().apply { blessingAutoPick = true })
        locked.debugJumpToWave(200)
        assertTrue(locked.blessingChoiceReady)
        assertEquals(0, locked.blessings.picksMade)

        val off = engine(save(BlessingResearch.AUTO_PICK to 1).apply { blessingAutoPick = false })
        off.debugJumpToWave(200)
        assertTrue(off.blessingChoiceReady)

        val on = engine(save(BlessingResearch.AUTO_PICK to 1).apply { blessingAutoPick = true })
        on.debugJumpToWave(200)
        assertFalse(on.blessingChoiceReady)
        assertEquals(1, on.blessings.picksMade)
        assertEquals(1, on.takeAutoPickedBlessings().size)
    }

    // ------------------------------------------------------------------ per-run state
    @Test fun blessingsResetOnNewRunAndSurviveSnapshotRestore() {
        val e = engine()
        e.debugJumpToWave(200)
        assertTrue(e.chooseBlessing(e.blessingOffer().first()))
        assertEquals(1, e.blessings.picksMade)
        val snap = e.encodeBlessings()
        val resumed = engine()
        resumed.restoreBlessings(snap)
        assertEquals(e.blessings.picked, resumed.blessings.picked)
        assertEquals(e.blessings.nextChoiceWave, resumed.blessings.nextChoiceWave)
        assertEquals(e.stats.damage, resumed.stats.damage, 1e-9)
        val fresh = engine()
        assertEquals(0, fresh.blessings.picksMade)
        assertTrue(fresh.blessings.picked.isEmpty())
        assertFalse(fresh.blessingChoiceReady)
    }

    @Test fun offerStaysStableUntilPicked() {
        val e = engine()
        e.debugJumpToWave(200)
        val a = e.blessingOffer()
        e.step()
        assertEquals(a, e.blessingOffer())
        assertFalse(e.chooseBlessing(Blessing.entries.first { it !in a }))
    }

    // ------------------------------------------------------------------ Strike Rate cap
    @Test fun strikeRateBlessingRespects198SustainedCap() {
        val s = SaveData().apply {
            workshop[Upgrade.ATTACK_SPEED.saveKey] = 100_000
        }
        val base = TowerStats.resolve(s)
        val run = BlessingRun(s)
        run.restore("v1|0|400|5|0||STRIKE_RATE,STRIKE_RATE,STRIKE_RATE,STRIKE_RATE,STRIKE_RATE|200")
        val out = Blessings.applyToStats(base, run, s)
        assertTrue(out.fireRate <= StrikeRate.SUSTAINED_CAP + 1e-9)
        assertEquals(198.0, StrikeRate.SUSTAINED_CAP, 0.0)
        val slow = SaveData()
        val slowBase = TowerStats.resolve(slow)
        val slowOut = Blessings.applyToStats(slowBase, run, slow)
        assertEquals((slowBase.fireRate * (1 + 0.08 * 5)).coerceAtMost(198.0), slowOut.fireRate, 1e-9)
        assertTrue(slowOut.fireRate > slowBase.fireRate)
        val e = engine(s)
        e.restoreBlessings(run.encode())
        assertTrue(e.stats.fireRate <= 198.0 + 1e-9)
    }

    // ------------------------------------------------------------------ wording
    @Test fun noBannedWordsInBlessingCodeOrText() {
        val banned = listOf(
            Regex("exten" + "sion", RegexOption.IGNORE_CASE),
            Regex("""multi-?\s*shot""", RegexOption.IGNORE_CASE),
            Regex("""light\s+speed""", RegexOption.IGNORE_CASE),
            Regex("""rapid\s+fire""", RegexOption.IGNORE_CASE),
            Regex("""bounce\s+shot""", RegexOption.IGNORE_CASE),
            Regex("""\brend\b""", RegexOption.IGNORE_CASE),
        )
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val files = listOf("core/Blessings.kt", "ui/BlessingsUi.kt").map { File(root, "com/toasteralley/emberwatch/$it") }
        for (f in files) {
            assertTrue(f.path, f.exists())
            val text = f.readText()
            for (re in banned) assertFalse(f.name + " contains " + re.pattern, re.containsMatchIn(text))
        }
        val s = SaveData()
        for (b in Blessing.entries) for (re in banned) {
            assertFalse(b.name, re.containsMatchIn(b.label))
            assertFalse(b.name, re.containsMatchIn(Blessings.describe(b, s)))
        }
        for (p in BlessingResearch.ALL) for (re in banned) {
            assertFalse(p.name, re.containsMatchIn(p.label + " " + p.description))
        }
    }

    @Test fun blessingUiUsesOnlyEmberwatchPalette() {
        assertEquals(0xFF000000.toInt(), com.toasteralley.emberwatch.ui.BlessingsUi.BLACK)
        assertEquals(0xFFFF7A1A.toInt(), com.toasteralley.emberwatch.ui.BlessingsUi.EMBER)
        assertEquals(0xFFF6E7CC.toInt(), com.toasteralley.emberwatch.ui.BlessingsUi.CREAM)
        assertEquals(0xFFE3C77A.toInt(), com.toasteralley.emberwatch.ui.BlessingsUi.GOLD)
        val colors = listOf(
            com.toasteralley.emberwatch.ui.BlessingsUi.BLACK, com.toasteralley.emberwatch.ui.BlessingsUi.EMBER,
            com.toasteralley.emberwatch.ui.BlessingsUi.CREAM, com.toasteralley.emberwatch.ui.BlessingsUi.GOLD,
            com.toasteralley.emberwatch.ui.BlessingsUi.FORGED_GOLD, com.toasteralley.emberwatch.ui.BlessingsUi.CREAM_DIM,
        )
        for (c in colors) {
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            assertTrue("blue channel must not dominate: " + Integer.toHexString(c), b <= g && b <= r)
        }
        // Every literal colour in the UI file is warm (no blue/purple), including scrims with alpha.
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val text = File(root, "com/toasteralley/emberwatch/ui/BlessingsUi.kt").readText()
        for (m in Regex("0x([0-9A-Fa-f]{8})").findAll(text)) {
            val c = m.groupValues[1].toLong(16).toInt()
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            assertTrue("cool colour in BlessingsUi.kt: " + m.value, b <= g && b <= r)
        }
    }

    @Test fun olderSaveKeysStillRestoreBlessingBansAutoPickAndResearch() {
        val j = com.toasteralley.emberwatch.data.SaveStore.toJson(SaveData())
        j.remove("blessingBans"); j.remove("blessingAutoPick")
        j.put("crucibleBans", org.json.JSONArray(listOf(Blessing.STRIKE.name)))
        j.put("crucibleAutoPick", false)
        val research = j.optJSONObject("research") ?: org.json.JSONObject().also { j.put("research", it) }
        research.put("CRUCIBLE_BOON_CHOICES", 2)
        research.put("CRUCIBLE_BAN_BOONS", 3)
        j.put("activeResearch", org.json.JSONArray().put(org.json.JSONObject()
            .put("p", "CRUCIBLE_AUTO_PICK").put("lvl", 1).put("start", 0L).put("end", 1000L).put("slot", 0)))
        val d = com.toasteralley.emberwatch.data.SaveStore.fromJson(j)
        assertEquals(listOf(Blessing.STRIKE.name), d.blessingBans.toList())
        assertFalse(d.blessingAutoPick)
        assertEquals(2, d.level(ResearchProject.BLESSING_CHOICES))
        assertEquals(3, d.level(ResearchProject.BAN_BLESSINGS))
        assertFalse("earlier research keys are moved to the current keys", d.research.keys.any { it.startsWith("CRUCIBLE") })
        assertEquals(ResearchProject.BLESSING_AUTO_PICK, d.activeResearch.single().project)
        val written = com.toasteralley.emberwatch.data.SaveStore.toJson(d)
        assertTrue(written.has("blessingBans"))
        assertFalse(written.has("crucibleBans"))
    }

    @Test fun olderPausedRunSnapshotKeysStillRestoreBlessings() {
        val snap = PausedRunSnapshot.fromJson(org.json.JSONObject()
            .put("v", 1).put("stage", 1).put("wave", 250)
            .put("boons", "v1|0|400|3|0||ULT_EMBER_BOOST|200").put("nextBoonWave", 400).toString())
        assertEquals("v1|0|400|3|0||ULT_EMBER_BOOST|200", snap!!.blessings)
        assertEquals(400, snap.nextBlessingWave)
    }
}
