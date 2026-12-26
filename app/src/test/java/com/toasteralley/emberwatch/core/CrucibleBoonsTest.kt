package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Crucible Boons: in-run perk choices every 200 waves (shortened by Wave Requirement stacks, floor 50). */
class CrucibleBoonsTest {

    private fun save(vararg research: Pair<ResearchProject, Int>, ultimates: Boolean = false) = SaveData().apply {
        for ((p, l) in research) this.research[p.saveKey] = l
        if (ultimates) Ultimate.active.forEach { uwUnlockOrder += it.name }
    }

    private fun engine(s: SaveData = SaveData(), startWave: Int = 1) =
        GameEngine(s, UltimateLoadout.from(s), 1.0, startWave = startWave, seed = 11, bypassGates = true)

    /** Jumps to [wave] and picks [b] if it is offered; otherwise picks whatever is offered first that matches. */
    private fun offerAt(e: GameEngine, wave: Int): List<CrucibleBoon> {
        e.debugJumpToWave(wave)
        return e.boonOffer()
    }

    private fun pick(e: GameEngine, b: CrucibleBoon): Boolean {
        // Keep choosing until b is offered or nothing waits (tests use a seeded engine; loop is bounded).
        repeat(40) {
            val offer = e.boonOffer()
            if (offer.isEmpty()) return false
            if (b in offer) return e.chooseBoon(b)
            return false
        }
        return false
    }

    // ------------------------------------------------------------------ cadence
    @Test fun choiceBecomesReadyEvery200Waves() {
        val e = engine()
        assertFalse(e.boonChoiceReady)
        e.debugJumpToWave(199)
        assertFalse(e.boonChoiceReady)
        e.debugJumpToWave(200)
        assertTrue(e.boonChoiceReady)
        assertEquals(2, e.boonOffer().size)
        assertEquals(400, e.boons.nextChoiceWave)
    }

    @Test fun unpickedChoicesQueueAndRiftStyleJumpsCountCrossedThresholds() {
        val e = engine()
        e.debugJumpToWave(650)
        assertEquals(3, e.boons.pending)
        assertEquals(800, e.boons.nextChoiceWave)
    }

    /** Restores a waiting choice at [wave] whose offer is exactly [offer], then picks [pick] through the engine. */
    private fun pickThroughEngine(e: GameEngine, wave: Int, offer: List<CrucibleBoon>, pick: CrucibleBoon, picked: String, lastEarned: Int, next: Int) {
        e.debugJumpToWave(wave)
        e.restoreBoons("v1|1|$next|0|0|" + offer.joinToString(",") { it.name } + "|$picked|$lastEarned")
        assertTrue("$pick should be offered", pick in e.boonOffer() || e.boons.offer.contains(pick))
        assertTrue(e.chooseBoon(pick))
    }

    @Test fun waveRequirementShortensIntervalWithFloor50() {
        assertEquals(200, CrucibleBoons.interval(0))
        assertEquals(160, CrucibleBoons.interval(1))
        assertEquals(120, CrucibleBoons.interval(2))
        assertEquals(80, CrucibleBoons.interval(3))
        assertEquals(50, CrucibleBoons.interval(4))
        assertEquals(50, CrucibleBoons.interval(5))

        val e = engine()
        e.debugJumpToWave(200)
        assertTrue(e.boonChoiceReady)
        assertEquals(400, e.boons.nextChoiceWave)

        // Stack 1 picked at wave 200 through chooseBoon: interval 160, next choice at 200 + 160 = 360.
        pickThroughEngine(e, 200, listOf(CrucibleBoon.WAVE_REQUIREMENT, CrucibleBoon.STRIKE), CrucibleBoon.WAVE_REQUIREMENT, "", 200, 400)
        assertEquals(1, e.boons.waveRequirementStacks)
        assertEquals(160, e.boons.interval)
        assertEquals(360, e.boons.nextChoiceWave)
        e.debugJumpToWave(359)
        assertFalse(e.boonChoiceReady)
        e.debugJumpToWave(360)
        assertTrue(e.boonChoiceReady)
        assertEquals(520, e.boons.nextChoiceWave)

        // Stacks 2 and 3: 120 then 80 waves.
        pickThroughEngine(e, 360, listOf(CrucibleBoon.WAVE_REQUIREMENT, CrucibleBoon.STRIKE), CrucibleBoon.WAVE_REQUIREMENT, "WAVE_REQUIREMENT", 360, 520)
        assertEquals(120, e.boons.interval)
        assertEquals(480, e.boons.nextChoiceWave)
        pickThroughEngine(e, 480, listOf(CrucibleBoon.WAVE_REQUIREMENT, CrucibleBoon.STRIKE), CrucibleBoon.WAVE_REQUIREMENT, "WAVE_REQUIREMENT,WAVE_REQUIREMENT", 480, 600)
        assertEquals(80, e.boons.interval)
        assertEquals(560, e.boons.nextChoiceWave)

        // Stack 4 would be 40 waves, held at the 50-wave floor; stack 5 stays at 50.
        pickThroughEngine(e, 560, listOf(CrucibleBoon.WAVE_REQUIREMENT, CrucibleBoon.STRIKE), CrucibleBoon.WAVE_REQUIREMENT, "WAVE_REQUIREMENT,WAVE_REQUIREMENT,WAVE_REQUIREMENT", 560, 640)
        assertEquals(50, e.boons.interval)
        assertEquals(610, e.boons.nextChoiceWave)
        pickThroughEngine(e, 610, listOf(CrucibleBoon.WAVE_REQUIREMENT, CrucibleBoon.STRIKE), CrucibleBoon.WAVE_REQUIREMENT, "WAVE_REQUIREMENT,WAVE_REQUIREMENT,WAVE_REQUIREMENT,WAVE_REQUIREMENT", 610, 660)
        assertEquals(5, e.boons.waveRequirementStacks)
        assertEquals(50, e.boons.interval)
        assertEquals(660, e.boons.nextChoiceWave)
        e.debugJumpToWave(660)
        assertTrue(e.boonChoiceReady)
        assertFalse("5 stacks is the cap", CrucibleBoon.WAVE_REQUIREMENT in e.boons.pool { true })
    }

    @Test fun firstBoonChoiceResearchGrantsAChoiceAtRunStart() {
        assertFalse(engine().boonChoiceReady)
        val e = engine(save(CrucibleBoonResearch.FIRST_CHOICE to 1))
        assertTrue(e.boonChoiceReady)
        assertEquals(200, e.boons.nextChoiceWave)
    }

    // ------------------------------------------------------------------ stacks and categories
    @Test fun standardBoonsStackUpToFiveAndSinglePickBoonsLeaveThePool() {
        val run = CrucibleBoonRun(SaveData())
        run.restore("v1|0|400|4|0||STRIKE,STRIKE,STRIKE,STRIKE|200")
        assertEquals(4, run.stacks(CrucibleBoon.STRIKE))
        assertTrue(run.eligible(CrucibleBoon.STRIKE) { true })
        run.restore("v1|0|400|5|0||STRIKE,STRIKE,STRIKE,STRIKE,STRIKE|200")
        assertEquals(5, run.stacks(CrucibleBoon.STRIKE))
        assertFalse(run.eligible(CrucibleBoon.STRIKE) { true })
        run.restore("v1|0|400|2|0||TRADE_EMBER_SURGE,ULT_HIVE|200")
        assertFalse(run.eligible(CrucibleBoon.TRADE_EMBER_SURGE) { true })
        assertFalse(run.eligible(CrucibleBoon.ULT_HIVE) { true })
        assertTrue(run.eligible(CrucibleBoon.TRADE_RICH_SPOILS) { true })
    }

    @Test fun ultimateBoonsOnlyOfferedForOwnedUltimates() {
        val run = CrucibleBoonRun(SaveData())
        assertTrue(run.pool { false }.none { it.category == BoonCategory.ULTIMATE })
        val owned = run.pool { it == Ultimate.GOLDEN_TOWER }.filter { it.category == BoonCategory.ULTIMATE }
        assertEquals(listOf(CrucibleBoon.ULT_EMBER_BOOST), owned)
        assertEquals(9, run.pool { true }.count { it.category == BoonCategory.ULTIMATE })
        assertEquals(12, CrucibleBoon.entries.count { it.category == BoonCategory.STANDARD })
        assertEquals(6, CrucibleBoon.entries.count { it.category == BoonCategory.TRADE_OFF })
    }

    @Test fun engineOffersNoUltimateBoonsWithoutUltimates() {
        val e = engine(startWave = 1)
        e.debugJumpToWave(20_000)
        // Drain every waiting choice, checking each offer.
        var guard = 0
        while (e.boonChoiceReady && guard++ < 200) {
            assertTrue(e.boonOffer().none { it.category == BoonCategory.ULTIMATE })
            e.chooseBoon(e.boonOffer().first())
        }
    }

    // ------------------------------------------------------------------ effects
    private fun runWith(s: SaveData, vararg picks: CrucibleBoon): CrucibleBoonRun {
        val run = CrucibleBoonRun(s)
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

    @Test fun standardBoonEffectsApplyToTowerStats() {
        val s = SaveData()
        val base = TowerStats.resolve(s)
        val run = CrucibleBoonRun(s)
        run.restore("v1|0|400|11|0||STRIKE,STRIKE,HULL_INTEGRITY,CORE_REPAIR,DEFENSE,EMBERPLATE,EMBER_GAIN,TRIBUTE,INTEREST,RICOCHET_TARGETS,FREE_UPGRADE_CHANCE|200")
        val out = CrucibleBoons.applyToStats(base, run, s)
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

    @Test fun tradeOffBoonsApplyPositiveAndNegativeEffects() {
        val s = SaveData()
        val base = TowerStats.resolve(s)
        val run = CrucibleBoonRun(s)
        // Directly restore a run that picked the Ember Surge and Rich Spoils trade-offs.
        run.restore("v1|0|400|2|0||TRADE_EMBER_SURGE,TRADE_RICH_SPOILS|200")
        val out = CrucibleBoons.applyToStats(base, run, s)
        assertEquals(base.emberGain * 1.80, out.emberGain, 1e-9)
        assertEquals(base.maxHealth * 0.30, out.maxHealth, 1e-9)
        assertEquals(base.tribute * 1.50, out.tribute, 1e-9)
        val fx = CrucibleBoons.effects(run, s)
        assertEquals(1.40, fx.enemySpeedMult, 1e-9)

        val run2 = CrucibleBoonRun(s)
        run2.restore("v1|0|400|3|0||TRADE_DULLED_BLADES,TRADE_FURNACE_MENDING,TRADE_SIEGE_FOCUS|200")
        val out2 = CrucibleBoons.applyToStats(base, run2, s)
        assertEquals(base.damage * 0.50 * 1.65, out2.damage, 1e-9)
        assertEquals(base.regenPerSec * 8.0, out2.regenPerSec, 1e-9)
        assertEquals(base.maxHealth * 0.40, out2.maxHealth, 1e-9)
        val fx2 = CrucibleBoons.effects(run2, s)
        assertEquals(0.50, fx2.enemyStrikeMult, 1e-9)
        assertEquals(8.0, fx2.bossHpMult, 1e-9)

        val run3 = CrucibleBoonRun(s)
        run3.restore("v1|0|400|1|0||TRADE_CLOSE_MARKSMEN|200")
        val fx3 = CrucibleBoons.effects(run3, s)
        assertEquals(2.5, fx3.rangedStrikeMult, 1e-9)
        assertEquals(0.6, fx3.rangedDistanceMult, 1e-9)
    }

    @Test fun engineAppliesTradeOffEnemyEffects() {
        val e = engine()
        val plainBoss = e.spawnBoss().maxHp
        e.restoreBoons("v1|0|400|2|0||TRADE_SIEGE_FOCUS,TRADE_CLOSE_MARKSMEN|200")
        assertEquals(8.0, e.boonEffects.bossHpMult, 1e-9)
        val boostedBoss = e.spawnBoss().maxHp
        assertEquals(plainBoss * 8.0, boostedBoss, plainBoss * 1e-6)
        val stop = e.rangedStopDistance(0.02f)
        val plain = engine().rangedStopDistance(0.02f)
        assertTrue("ranged standoff should shrink: $stop vs $plain", stop < plain)
    }

    @Test fun ultimateBoonsBoostTheirUltimates() {
        val s = save(ultimates = true)
        val run = CrucibleBoonRun(s)
        run.restore("v1|0|400|3|0||ULT_EMBER_BOOST,ULT_MAGMA_POOL,ULT_HIVE|200")
        val fx = CrucibleBoons.effects(run, s)
        assertEquals(1.5, fx.emberTowerDurationMult, 1e-9)
        assertEquals(1.25, fx.emberTowerBonusMult, 1e-9)
        assertEquals(0.15, fx.magmaCoverageBonus, 1e-9)
        assertEquals(1.5, fx.magmaDamageMult, 1e-9)
        assertEquals(2, fx.hiveExtraDrones)
        val e = engine(s)
        val before = e.magmaCoverage
        e.restoreBoons(run.encode())
        assertEquals((before + 0.15).coerceAtMost(1.0), e.magmaCoverage, 1e-9)
    }

    // ------------------------------------------------------------------ Research Bay
    @Test fun researchBayLinesExist() {
        assertEquals("Crucible Boon Choices", CrucibleBoonResearch.CHOICES.label)
        assertEquals("Standard Boon Bonus", CrucibleBoonResearch.STANDARD_BONUS.label)
        assertEquals("Trade-Off Boon Mastery", CrucibleBoonResearch.TRADE_OFF_MASTERY.label)
        assertEquals("First Boon Choice", CrucibleBoonResearch.FIRST_CHOICE.label)
        assertEquals("Ban Boons", CrucibleBoonResearch.BAN.label)
        assertEquals("Auto-Pick Boons", CrucibleBoonResearch.AUTO_PICK.label)
        assertEquals(2, CrucibleBoonResearch.CHOICES.maxLevel)
        assertEquals(ResearchTab.CORE, CrucibleBoonResearch.CHOICES.tab)
    }

    @Test fun boonChoicesResearchAddsChoicesUpToFour() {
        assertEquals(2, CrucibleBoons.choiceCount(SaveData()))
        assertEquals(3, CrucibleBoons.choiceCount(save(CrucibleBoonResearch.CHOICES to 1)))
        assertEquals(4, CrucibleBoons.choiceCount(save(CrucibleBoonResearch.CHOICES to 2)))
        assertEquals(4, CrucibleBoons.choiceCount(save(CrucibleBoonResearch.CHOICES to 9)))
        val e = engine(save(CrucibleBoonResearch.CHOICES to 2))
        e.debugJumpToWave(200)
        assertEquals(4, e.boonOffer().size)
        assertEquals(4, e.boonOffer().toSet().size)
    }

    @Test fun standardBoonBonusResearchAddsOnePercentPerLevel() {
        val s = save(CrucibleBoonResearch.STANDARD_BONUS to 25)
        assertEquals(1.25, CrucibleBoons.standardBonus(s), 1e-9)
        val base = TowerStats.resolve(s)
        val run = CrucibleBoonRun(s)
        run.restore("v1|0|400|2|0||STRIKE,STRIKE|200")
        val out = CrucibleBoons.applyToStats(base, run, s)
        assertEquals(base.damage * (1 + 0.15 * 1.25 * 2), out.damage, 1e-9)
    }

    @Test fun tradeOffMasteryImprovesGainAndEasesCost() {
        val s = save(CrucibleBoonResearch.TRADE_OFF_MASTERY to 10)
        val base = TowerStats.resolve(s)
        val run = CrucibleBoonRun(s)
        run.restore("v1|0|400|1|0||TRADE_EMBER_SURGE|200")
        val out = CrucibleBoons.applyToStats(base, run, s)
        assertEquals(base.emberGain * (1 + 0.80 * 1.30), out.emberGain, 1e-9)
        assertEquals(base.maxHealth * (1 - 0.70 * 0.70), out.maxHealth, 1e-9)
    }

    @Test fun banListKeepsBannedBoonsOutOfOffers() {
        val s = save(CrucibleBoonResearch.BAN to 2)
        assertTrue(CrucibleBoons.setBanned(s, CrucibleBoon.STRIKE, true))
        assertTrue(CrucibleBoons.setBanned(s, CrucibleBoon.TRADE_EMBER_SURGE, true))
        assertFalse("only 2 ban slots", CrucibleBoons.setBanned(s, CrucibleBoon.TRIBUTE, true))
        val run = CrucibleBoonRun(s)
        assertFalse(run.eligible(CrucibleBoon.STRIKE) { true })
        assertFalse(run.eligible(CrucibleBoon.TRADE_EMBER_SURGE) { true })
        // Without Ban Boons Research the saved bans do nothing.
        val none = SaveData().apply { crucibleBans += CrucibleBoon.STRIKE.name }
        assertTrue(CrucibleBoonRun(none).eligible(CrucibleBoon.STRIKE) { true })
        assertTrue(CrucibleBoons.setBanned(s, CrucibleBoon.STRIKE, false))
        assertTrue(CrucibleBoonRun(s).eligible(CrucibleBoon.STRIKE) { true })
    }

    @Test fun autoPickPicksWaitingChoicesOnlyWhenUnlockedAndOn() {
        val locked = engine(SaveData().apply { crucibleAutoPick = true })
        locked.debugJumpToWave(200)
        assertTrue(locked.boonChoiceReady)
        assertEquals(0, locked.boons.picksMade)

        val off = engine(save(CrucibleBoonResearch.AUTO_PICK to 1).apply { crucibleAutoPick = false })
        off.debugJumpToWave(200)
        assertTrue(off.boonChoiceReady)

        val on = engine(save(CrucibleBoonResearch.AUTO_PICK to 1).apply { crucibleAutoPick = true })
        on.debugJumpToWave(200)
        assertFalse(on.boonChoiceReady)
        assertEquals(1, on.boons.picksMade)
        assertEquals(1, on.takeAutoPickedBoons().size)
    }

    // ------------------------------------------------------------------ per-run state
    @Test fun boonsResetOnNewRunAndSurviveSnapshotRestore() {
        val e = engine()
        e.debugJumpToWave(200)
        assertTrue(e.chooseBoon(e.boonOffer().first()))
        assertEquals(1, e.boons.picksMade)
        val snap = e.encodeBoons()
        val resumed = engine()
        resumed.restoreBoons(snap)
        assertEquals(e.boons.picked, resumed.boons.picked)
        assertEquals(e.boons.nextChoiceWave, resumed.boons.nextChoiceWave)
        assertEquals(e.stats.damage, resumed.stats.damage, 1e-9)
        val fresh = engine()
        assertEquals(0, fresh.boons.picksMade)
        assertTrue(fresh.boons.picked.isEmpty())
        assertFalse(fresh.boonChoiceReady)
    }

    @Test fun offerStaysStableUntilPicked() {
        val e = engine()
        e.debugJumpToWave(200)
        val a = e.boonOffer()
        e.step()
        assertEquals(a, e.boonOffer())
        assertFalse(e.chooseBoon(CrucibleBoon.entries.first { it !in a }))
    }

    // ------------------------------------------------------------------ Strike Rate cap
    @Test fun strikeRateBoonRespects198SustainedCap() {
        val s = SaveData().apply {
            workshop[Upgrade.ATTACK_SPEED.saveKey] = 100_000
        }
        val base = TowerStats.resolve(s)
        val run = CrucibleBoonRun(s)
        run.restore("v1|0|400|5|0||STRIKE_RATE,STRIKE_RATE,STRIKE_RATE,STRIKE_RATE,STRIKE_RATE|200")
        val out = CrucibleBoons.applyToStats(base, run, s)
        assertTrue(out.fireRate <= StrikeRate.SUSTAINED_CAP + 1e-9)
        assertEquals(198.0, StrikeRate.SUSTAINED_CAP, 0.0)
        val slow = SaveData()
        val slowBase = TowerStats.resolve(slow)
        val slowOut = CrucibleBoons.applyToStats(slowBase, run, slow)
        assertEquals((slowBase.fireRate * (1 + 0.08 * 5)).coerceAtMost(198.0), slowOut.fireRate, 1e-9)
        assertTrue(slowOut.fireRate > slowBase.fireRate)
        val e = engine(s)
        e.restoreBoons(run.encode())
        assertTrue(e.stats.fireRate <= 198.0 + 1e-9)
    }

    // ------------------------------------------------------------------ wording
    @Test fun noBannedWordsInBoonCodeOrText() {
        val banned = listOf(
            Regex("exten" + "sion", RegexOption.IGNORE_CASE),
            Regex("""multi-?\s*shot""", RegexOption.IGNORE_CASE),
            Regex("""light\s+speed""", RegexOption.IGNORE_CASE),
            Regex("""rapid\s+fire""", RegexOption.IGNORE_CASE),
            Regex("""bounce\s+shot""", RegexOption.IGNORE_CASE),
            Regex("""\brend\b""", RegexOption.IGNORE_CASE),
        )
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val files = listOf("core/CrucibleBoons.kt", "ui/CrucibleBoonsUi.kt").map { File(root, "com/toasteralley/emberwatch/$it") }
        for (f in files) {
            assertTrue(f.path, f.exists())
            val text = f.readText()
            for (re in banned) assertFalse(f.name + " contains " + re.pattern, re.containsMatchIn(text))
        }
        val s = SaveData()
        for (b in CrucibleBoon.entries) for (re in banned) {
            assertFalse(b.name, re.containsMatchIn(b.label))
            assertFalse(b.name, re.containsMatchIn(CrucibleBoons.describe(b, s)))
        }
        for (p in CrucibleBoonResearch.ALL) for (re in banned) {
            assertFalse(p.name, re.containsMatchIn(p.label + " " + p.description))
        }
    }

    @Test fun boonUiUsesOnlyEmberwatchPalette() {
        assertEquals(0xFF000000.toInt(), com.toasteralley.emberwatch.ui.CrucibleBoonsUi.BLACK)
        assertEquals(0xFFFF7A1A.toInt(), com.toasteralley.emberwatch.ui.CrucibleBoonsUi.EMBER)
        assertEquals(0xFFF6E7CC.toInt(), com.toasteralley.emberwatch.ui.CrucibleBoonsUi.CREAM)
        assertEquals(0xFFE3C77A.toInt(), com.toasteralley.emberwatch.ui.CrucibleBoonsUi.GOLD)
        val colors = listOf(
            com.toasteralley.emberwatch.ui.CrucibleBoonsUi.BLACK, com.toasteralley.emberwatch.ui.CrucibleBoonsUi.EMBER,
            com.toasteralley.emberwatch.ui.CrucibleBoonsUi.CREAM, com.toasteralley.emberwatch.ui.CrucibleBoonsUi.GOLD,
            com.toasteralley.emberwatch.ui.CrucibleBoonsUi.FORGED_GOLD, com.toasteralley.emberwatch.ui.CrucibleBoonsUi.CREAM_DIM,
        )
        for (c in colors) {
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            assertTrue("blue channel must not dominate: " + Integer.toHexString(c), b <= g && b <= r)
        }
        // Every literal colour in the UI file is warm (no blue/purple), including scrims with alpha.
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val text = File(root, "com/toasteralley/emberwatch/ui/CrucibleBoonsUi.kt").readText()
        for (m in Regex("0x([0-9A-Fa-f]{8})").findAll(text)) {
            val c = m.groupValues[1].toLong(16).toInt()
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            assertTrue("cool colour in CrucibleBoonsUi.kt: " + m.value, b <= g && b <= r)
        }
    }
}
