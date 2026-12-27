package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkshopTest {
    private fun names(t: WorkshopTab) = Upgrade.ofTab(t).map { it.label }

    @Test fun tabsHaveExactlyTheListedUpgrades() {
        assertEquals(listOf("Strike", "Strike Rate", "Strike Distance",
            "Firestrike", "Chain Barrage", "Firestorm Duration", "Firestorm Chance", "Ricochet",
            "Echo Reach", "Flashpoint", "Slagmelt", "Splash", "True Damage", "Burn"), names(WorkshopTab.ASSAULT))
        assertEquals(listOf("Health", "Heal", "Barrier", "Emberplate", "Counterfire", "Drain", "Repulse",
            "Satellites", "Pulse Rate", "Pulse Damage", "Last Stand", "Fortification", "Phoenixwall", "Charges",
            "Wisp Whirl", "Pulse Distance", "Charge Drop", "Charge Yield", "Charge Blast"), names(WorkshopTab.SHIELD))
        assertEquals(listOf("Ember Gain", "Tribute", "Interest Per Wave", "Free Assault", "Free Shield", "Free Vault",
            "D-Wave", "Rekindle", "Rekindle Cap",
            "Tribute Per Wave", "Wave Ember", "Extra Heal Chance", "Interest Cap", "Boss Heal Chance",
            "Smokescreen", "Firebreak"), names(WorkshopTab.LEDGER))
        assertEquals(14, Upgrade.ofTab(WorkshopTab.ASSAULT).size)
        assertEquals(19, Upgrade.ofTab(WorkshopTab.SHIELD).size)
        assertEquals(16, Upgrade.ofTab(WorkshopTab.LEDGER).size)
        assertEquals("VAULT", WorkshopTab.LEDGER.label)
        assertEquals(listOf("ASSAULT", "SHIELD", "VAULT"), WorkshopTab.entries.map { it.label })
        val banned = listOf("Utility", "Defense tab", "Coins Per Kill", "Cash Bonus", "Enemy Level Skip",
            // retired Shield labels
            "Health Regen", "Defense %", "Defense Absolute", "Thorns", "Lifesteal", "Knockback", "Orbs", "Shockwave",
            "Death Defy", "Wall Health", "Wall Rebuild", "Land Mines")
        fun String.has(b: String) = Regex("\\b" + Regex.escape(b) + "(?![A-Za-z])", RegexOption.IGNORE_CASE).containsMatchIn(this)
        for (u in Upgrade.entries) {
            for (b in banned) {
                assertFalse("${u.name} label $b", u.label.has(b))
                assertFalse("${u.name} desc $b", u.description.has(b))
                for (l in listOf(0, 1, u.maxLevel)) assertFalse("${u.name} format $b", u.format(l).has(b))
            }
            // Dec 26, 2026: "Health" is the locked Shield stat name (was Hull Integrity).
        }
        for (r in ResearchProject.entries) for (b in banned + "Wall Plating") assertFalse(r.label.has(b))
        // currency is "Ember" everywhere: no user-facing "coin"
        for (u in Upgrade.entries) for (t in listOf(u.label, u.description, u.format(1))) assertFalse(t, t.has("coin") || t.has("coins"))
        for (r in ResearchProject.entries) assertFalse(r.label.has("coin") || r.description.has("coin") || r.description.has("coins"))
    }

    @Test fun percentagesAreCapped() {
        for (u in Upgrade.entries) {
            val v = u.value(u.maxLevel); assertTrue(u.name, v.isFinite())
            assertTrue(u.name, u.value(u.maxLevel + 500).isFinite())
        }
        assertEquals(0.85, Upgrade.FREE_ASSAULT.value(1000), 1e-9)   // Dec 20, 2026: 1% per level, 85% at L85
        assertEquals(0.5, Upgrade.D_WAVE.value(1000), 1e-9)
        assertEquals(0.3, Upgrade.LAST_STAND.value(1000), 1e-9)
        assertEquals(0.05, Upgrade.DRAIN.value(1000), 1e-9)
        assertEquals(1.0, Upgrade.MAX_RECOVERY.value(1000), 1e-9)
        assertEquals(4, Upgrade.orbCount(1000))
        assertTrue(Upgrade.BARRIER.value(10_000) <= 0.75)
    }

    @Test fun assaultMaxLevelsAndCaps() {
        val expect = mapOf(Upgrade.DAMAGE to 10_000, Upgrade.ATTACK_SPEED to 200, Upgrade.CRIT_CHANCE to 90, Upgrade.CRIT_FACTOR to 175,
            Upgrade.RANGE to 200, Upgrade.MULTISHOT to 110, Upgrade.RAPID_FIRE to 85, Upgrade.BOUNCE_SHOT to 60,
            Upgrade.SUPER_CRIT to 95, Upgrade.REND_ARMOR to 60)
        for ((u, m) in expect) assertEquals(u.name, m, u.maxLevel)
        assertEquals(Upgrade.fireRateAt(1000), Upgrade.ATTACK_SPEED.value(1000), 1e-9)
        assertEquals(12.0 * Math.pow(175 / 125.0, Math.log(50.0 / 12.0) / Math.log(200.0 / 125.0)), Upgrade.ATTACK_SPEED.value(175), 1e-9)   // Blaze (default) power tail to 50/s at L200
        assertEquals(50.0, Upgrade.ATTACK_SPEED.value(200), 1e-12)
        assertEquals(0.90, Upgrade.CRIT_CHANCE.value(90), 1e-9); assertEquals(0.89, Upgrade.CRIT_CHANCE.value(89), 1e-9)
        assertEquals(1.5 + 0.08 * 175, Upgrade.CRIT_FACTOR.value(175), 1e-9)
        assertEquals(GameEngine.RANGE_BASE_FRAC * (GameEngine.DEFAULT_WORLD_H - GameEngine.TOWER_Y_OFFSET), Upgrade.RANGE.value(0), 1e-12)
        assertEquals(GameEngine.RANGE_MAX_FRAC * (GameEngine.DEFAULT_WORLD_H - GameEngine.TOWER_Y_OFFSET), Upgrade.RANGE.value(200), 1e-12)
        assertTrue(Upgrade.RANGE.value(199) < Upgrade.RANGE.value(200))
        assertTrue(Upgrade.RANGE.value(45) > Upgrade.RANGE.value(0))

        assertEquals(0.5, Upgrade.MULTISHOT.value(110), 1e-9); assertEquals(3.0, Upgrade.MULTISHOT.secondary(110), 0.0)
        assertTrue(Upgrade.MULTISHOT.value(109) < 0.5)
        assertEquals(0.28, Upgrade.RAPID_FIRE.value(85), 1e-9); assertEquals(0.28 / 85, Upgrade.RAPID_FIRE.value(1), 1e-9);   // Dec 20, 2026 Firestorm Chance: +1% per level, 1% at L1, 85% at L85 assertEquals(3.0, Upgrade.RAPID_FIRE.secondary(60), 1e-9)
        assertEquals(0.5, Upgrade.BOUNCE_SHOT.value(60), 1e-9); assertEquals(3.0, Upgrade.BOUNCE_SHOT.secondary(60), 0.0)
        assertEquals(0.4, Upgrade.SUPER_CRIT.value(95), 1e-9); assertTrue(Upgrade.SUPER_CRIT.value(94) < 0.4)
        assertEquals(0.2, Upgrade.REND_ARMOR.value(60), 1e-9); assertEquals(2.0, Upgrade.REND_ARMOR.secondary(60), 1e-9)
        // Damage keeps 25 x 1.14^L bounty (15 x 1.16^L cash) exactly where specified, finite to 10,000.
        // Dec 19, 2026: the Ember price is one tenth through L150 and back on the original curve from L300.
        // Dec 26, 2026: Strike (Assault) no longer gets that discount, so L0 is the original 25.
        assertEquals(25.0, Upgrade.DAMAGE.emberCost(0), 0.0)
        // Dec 21, 2026: from L74 Strike follows its own curve, one sixth of 1% under the reference Damage price.
        assertEquals(88_994.0, Upgrade.DAMAGE.emberCost(100), 88_994.0 * 0.0002)
        assertEquals(23_611_878.0, Upgrade.DAMAGE.emberCost(1000), 23_611_878.0 * 0.0002)
        assertEquals(1_560_000_000.0, Upgrade.DAMAGE.emberCost(5000), 0.0)
        // Dec 26, 2026: the 2.9x stretch is removed; Strike's in-run Cash is 15 x 1.16^L x 0.99.
        for (l in listOf(0, 100, 2500)) {
            val expected = 0.99 * 15 * Math.pow(1.16, l.toDouble())
            assertEquals(expected, Upgrade.DAMAGE.cashCost(l), expected * 1e-12)
        }
        assertEquals(14.85, Upgrade.DAMAGE.cashCost(0), 1e-9)
        assertTrue(Upgrade.DAMAGE.emberCost(10_000).isFinite() && Upgrade.DAMAGE.cashCost(10_000).isFinite())
        assertTrue(Upgrade.DAMAGE.value(10_000).isFinite())
    }

    @Test fun emberGainReachesExactly100AtLevel1000AndNeverWeakensPriorLevels() {
        val u = Upgrade.BOUNTY_GAIN
        assertEquals(1000, u.maxLevel)
        assertEquals(100.0, u.value(1000), 0.0)
        assertEquals(1.0, u.value(0), 0.0)
        assertEquals(1.03, u.value(1), 1e-12)
        assertEquals(4.0, u.value(100), 0.0)
        assertEquals(8.5, u.value(250), 1e-12)
        assertEquals(16.0, u.value(500), 0.0)
        assertEquals(Math.pow(100.0, 0.75), u.value(750), 1e-12)
        // In-run Cash Ember Gain shares this definition (same enum, same cap and curve).
        assertEquals(u, Upgrade.entries.first { it.label == "Ember Gain" })
        for (l in 0..1000) {
            val v = u.value(l)
            val legacy = 1.0 + 0.03 * l
            val power = Math.pow(100.0, l / 1000.0)
            assertTrue("L$l $v < legacy $legacy", v + 1e-12 >= legacy)
            assertTrue("L$l $v < power $power", v + 1e-12 >= power)
            assertEquals("L$l", maxOf(legacy, power), v, 1e-12)
            if (l > 0) assertTrue("not monotonic at L$l", v + 1e-15 >= u.value(l - 1))
        }
        // Dec 19, 2026: costs follow the shared 4-tier Ember Gain / Tribute curve (see GainTributeCostCurveTest).
        assertEquals(100.0, u.emberCost(0), 0.0)   // Dec 26, 2026: Vault upgrades pay the original Ember price again (10 while the early-game discount applied)
        assertEquals(50.0, u.cashCost(0), 0.0)
        assertEquals(105.0, u.emberCost(1), 0.0)   // original 4-tier curve price
        for (l in 1..1000) {
            assertTrue("ember rising L$l", u.emberCost(l) > u.emberCost(l - 1))
            assertTrue("cash rising L$l", u.cashCost(l) > u.cashCost(l - 1))
        }
        assertTrue(u.emberCost(1000).isFinite() && u.cashCost(1000).isFinite())
        // Existing saves keep their level and can buy past the old cap of 100, but never past 1000.
        val s = SaveData().apply { workshop[u.saveKey] = 100; ember = 1e12 }
        assertEquals(100, s.level(u))
        assertEquals(1000, WorkshopLabs.effectiveMax(u, s))
        assertTrue(Workshop.canBuy(u, s, bypass = true))
        // Already-researched Ember Gain Research is ignored (no cap raise, no Ember refund).
        val researched = SaveData().apply {
            workshop[u.saveKey] = 1000
            research[ResearchProject.BOUNTY_GAIN_EXT.saveKey] = WorkshopLabs.lineLevels(u)
            ember = 1e300
        }
        assertEquals(1000, WorkshopLabs.effectiveMax(u, researched))
        assertEquals(0, WorkshopLabs.extraLevels(u, researched))
        assertFalse(Workshop.canBuy(u, researched, bypass = true))
        assertEquals(100.0, u.value(WorkshopLabs.effectiveMax(u, researched)), 0.0)
        // Tribute Research is untouched and still raises its cap.
        val tribute = SaveData().apply { research[ResearchProject.TRIBUTE_EXT.saveKey] = WorkshopLabs.lineLevels(Upgrade.TRIBUTE) }
        assertTrue(WorkshopLabs.effectiveMax(Upgrade.TRIBUTE, tribute) > Upgrade.TRIBUTE.maxLevel)
        assertEquals(1000, Upgrade.TRIBUTE.maxLevel)
        assertEquals(100.0, Upgrade.TRIBUTE.value(1000), 1e-9)
    }

    @Test fun highFireRateFiresSeveralShotsPerStep() {
        // L200 is 50/s; full Strike Rate Overdrive (x1.25) takes it to 62.5/s, batched per tick
        val s = SaveData().apply { workshop[Upgrade.ATTACK_SPEED.saveKey] = 200; workshop[Upgrade.DAMAGE.saveKey] = 0; research[ResearchProject.OD_FIRE_RATE.saveKey] = 1000 }
        val rate = TowerStats.resolve(s).fireRate
        assertEquals(Upgrade.fireRateAt(200) * 1.25, rate, 1e-6)
        val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 7, godMode = true)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, e.towerY - 0.35f); m.hp = 1e300
        repeat(600) { e.step() }                               // 10 s
        // batches (floor(accum) per tick): rate x 10 shots in 10 s
        assertEquals(rate * 10, e.shotsFired.toDouble(), rate * 10 * 0.01)
        // with research on top the rate is no longer held by the old tower ceiling
        val r = SaveData().apply { workshop[Upgrade.ATTACK_SPEED.saveKey] = 200; research[ResearchProject.LAB_ATTACK_SPEED.saveKey] = ResearchProject.LAB_ATTACK_SPEED.maxLevel }
        val lab = ResearchProject.LAB_ATTACK_SPEED
        assertEquals(Upgrade.fireRateAt(200) * lab.effect(lab.maxLevel), TowerStats.resolve(r).fireRate, 1e-6)
        assertEquals(StrikeRate.BREECH_MAX, lab.effect(lab.maxLevel), 1e-12)
    }

    @Test fun hullIntegrityCurve() {
        val u = Upgrade.HEALTH
        assertEquals(15.0, u.value(0), 0.0)
        assertEquals(Upgrade.healthCurve(100), u.value(100), 0.0)
        assertEquals(2.0754e4, u.value(100), 10.0)
        assertEquals(120_000_000_000.0, u.value(10_000), 0.0)
        var prev = -1.0
        for (l in 0..20_000) { val v = u.value(l); assertTrue("L$l $v", v > prev && v.isFinite()); prev = v }
        for (l in 0..u.maxLevel step 50) assertTrue(u.emberCost(l).isFinite() && u.cashCost(l).isFinite())
        assertEquals(kotlin.math.floor(20 * Math.pow(1.13, 5000.0)), u.emberCost(5000), 0.0)
        // Health Research still composes multiplicatively
        val s = SaveData().apply { workshop[u.saveKey] = 100; research[ResearchProject.LAB_HEALTH.saveKey] = 5 }
        assertEquals(u.value(100) * ResearchProject.LAB_HEALTH.effect(5), TowerStats.resolve(s).maxHealth, 1e-6)
    }

    @Test fun coreRepairIsProportionalToHull() {
        val u = Upgrade.HEAL
        assertEquals(10_000, u.maxLevel)
        assertEquals(0.0, u.value(0), 0.0)
        for (l in listOf(1, 50, 1000, 5000, 7000, 10_000))
            assertEquals(0.01 * Upgrade.HEALTH.value(l), u.value(l), u.value(l) * 1e-12)
        var prev = -1.0
        for (l in 0..u.maxLevel) { val v = u.value(l); assertTrue(v > prev && v.isFinite()); prev = v }
        for (l in 0..u.maxLevel step 50) assertTrue(u.emberCost(l).isFinite() && u.cashCost(l).isFinite())
        assertEquals(kotlin.math.floor(30 * Math.pow(1.15, 4500.0)), u.emberCost(4500), 0.0)
        assertTrue(u.format(1000).contains("/s") && !u.format(1000).contains("max"))
        // research / perk / enhancement scale regen exactly like max health
        val base = SaveData().apply { workshop[u.saveKey] = 200; workshop[Upgrade.HEALTH.saveKey] = 200 }
        val boosted = SaveData().apply { workshop[u.saveKey] = 200; workshop[Upgrade.HEALTH.saveKey] = 200; research[ResearchProject.LAB_HEALTH.saveKey] = 10 }
        val a = TowerStats.resolve(base); val b = TowerStats.resolve(boosted)
        assertEquals(a.maxHealth * 0.01, a.regenPerSec, 1e-9)
        assertEquals(b.regenPerSec / a.regenPerSec, b.maxHealth / a.maxHealth, 1e-9)
        // regen is flat HP/s in the engine
        val e = GameEngine(base, AncientLoadout.NONE, 1.0, seed = 1, godMode = false)
        e.hurtTower(e.maxHealth * 0.5, piercing = true)
        val h = e.health
        repeat(60) { e.step() }
        assertTrue(e.health - h >= a.regenPerSec * 0.95)
        assertEquals(a.regenPerSec, a.effectiveRegen(), 0.0)                 // 1% < 2.8% ceiling
        // ceiling: high Heal on a low hull is capped at 2.8% of max health per second
        val capped = SaveData().apply { workshop[u.saveKey] = 2000 }
        val c = TowerStats.resolve(capped)
        assertTrue(c.regenPerSec > 0.028 * c.maxHealth)
        // 1.3.63: past the 2.8% ceiling Heal keeps growing slowly (logarithmic) instead of going flat.
        val ceil = 0.028 * c.maxHealth
        assertEquals(ceil * (1.0 + TowerStats.HEAL_OVER_CEILING_GAIN * Math.log(c.regenPerSec / ceil)), c.effectiveRegen(), 1e-12)
        assertTrue(c.effectiveRegen() > ceil)
        val ec = GameEngine(capped, AncientLoadout.NONE, 1.0, seed = 1)
        ec.hurtTower(ec.maxHealth * 0.9, piercing = true)
        val hc = ec.health
        repeat(60) { ec.step() }
        // 1.3.63: the engine applies the slow over-ceiling growth too.
        assertEquals(c.effectiveRegen(), ec.health - hc, c.effectiveRegen() * 0.02)
    }

    @Test fun platingCurve() {
        val u = Upgrade.PLATING
        assertEquals(10_000, u.maxLevel)
        assertEquals(0.0, u.value(0), 0.0)
        // Dec 22, 2026: reference Defense Absolute value curve (0.006% higher), slow power ramp past L5,000.
        assertEquals(80_214_388.0521576 * 1.00006, u.value(5_000), 80_214_388.0 * 1e-4)
        assertEquals(u.value(5_000) * Math.pow(1.2, EmberplateCurves.VALUE_TAIL_POWER), u.value(6000), u.value(6000) * 1e-9)
        assertEquals(u.value(5_000) * Math.pow(2.0, EmberplateCurves.VALUE_TAIL_POWER), u.value(10_000), u.value(10_000) * 1e-9)
        var prev = -1.0
        for (l in 0..u.maxLevel) { val v = u.value(l); assertTrue("L$l", v > prev && v.isFinite()); prev = v }
        fun rel(l: Int) = u.value(l + 1) / u.value(l)
        assertTrue(rel(100) > rel(1000)); assertTrue(rel(1000) > rel(4900))
        // Slow power ramp: relative gain per level keeps shrinking past L5,000.
        assertTrue(rel(8000) < rel(5001))
        for (l in 0..u.maxLevel step 50) assertTrue(u.emberCost(l).isFinite() && u.cashCost(l).isFinite())
        // Dec 22, 2026: Emberplate Ember is the reference Defense Absolute coin curve scaled to 78,597,346 at L5,000.
        assertEquals(78_597_346.0, u.emberCost(5000), 0.0)
        assertTrue(u.emberCost(4500) < u.emberCost(5000))
        // Dec 22, 2026: Emberplate in-run Cash is the reference Defense Absolute cash curve 0.006% cheaper.
        assertEquals(4_000_515.0 * 0.99994 * 0.99, u.cashCost(2500), 2.0)   // Dec 26, 2026: x0.99
    }

    @Test fun permanentAndRunLevelsStack() {
        val s = SaveData().apply { ember = 1e6; workshop[Upgrade.DAMAGE.saveKey] = 10 }
        val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 1)
        val before = e.stats.damage
        assertEquals(TowerStats.resolve(s).damage, before, 1e-9)
        e.debugAddCash(1e6)
        assertEquals(BuyResult.BOUGHT, e.buyRunUpgrade(Upgrade.DAMAGE))
        assertEquals(11, e.totalLevel(Upgrade.DAMAGE))
        assertEquals(Upgrade.DAMAGE.value(11) * e.stats.enhancement, e.stats.damage, 1e-9)
        assertEquals(10, s.level(Upgrade.DAMAGE)) // permanent untouched; run levels reset with the next engine
        assertEquals(0, GameEngine(s, AncientLoadout.NONE, 1.0).runLevel(Upgrade.DAMAGE))
        // gate + max respected in-run
        assertEquals(BuyResult.LOCKED, e.buyRunUpgrade(Upgrade.SUPER_CRIT))
        s.workshop[Upgrade.RANGE.saveKey] = Upgrade.RANGE.maxLevel
        assertEquals(BuyResult.MAXED, GameEngine(s, AncientLoadout.NONE, 1.0).buyRunUpgrade(Upgrade.RANGE))
        // permanent purchase with bounty
        assertTrue(Workshop.buy(Upgrade.HEALTH, s, false))
        assertEquals(1, s.level(Upgrade.HEALTH))
        assertTrue(s.ember < 1e6)
    }

    @Test fun freeUpgradeChanceApplied() {
        val s = SaveData().apply { bestWave = 100; workshop[Upgrade.FREE_ASSAULT.saveKey] = 50 }
        val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 42)
        e.debugAddCash(1e300)
        var spent = 0.0; var free = 0
        repeat(400) {
            val cost = e.runUpgradeCost(Upgrade.DAMAGE); val cash = e.cash
            if (e.buyRunUpgrade(Upgrade.DAMAGE) == BuyResult.FREE) { free++; assertEquals(cash, e.cash, 0.0) } else spent += cost
        }
        assertTrue("free=$free", free in 160..240)      // ~50% of 400 (Workshop L50 = 50%)
        assertEquals(free, e.freePurchases)
        // other tabs don't get Free Assault
        repeat(100) { assertTrue(e.buyRunUpgrade(Upgrade.HEALTH) != BuyResult.FREE) }
    }

    @Test fun enemyDegradeLowersStatWave() {
        val s = SaveData().apply { workshop[Upgrade.D_WAVE.saveKey] = 50 }
        val e = GameEngine(s, AncientLoadout.NONE, 1.0, startWave = 100, seed = 3)
        val mobs = (1..400).map { e.spawnMob(MobShape.ELLIPSE) }
        val degraded = mobs.filter { it.statWave < 100 }
        assertTrue(degraded.size in 140..260)                      // ~50%
        assertTrue(degraded.all { it.statWave >= 100 - 6 })        // 1..6 waves lower at L50
        val full = mobs.first { it.statWave == 100 }
        val low = degraded.first()
        assertTrue(low.maxHp < full.maxHp)
        assertEquals(WaveRules.hpScale(low.statWave) * WaveRules.veteran(MobProfiles.of(MobShape.ELLIPSE), low.statWave).hp, low.maxHp, low.maxHp * 1e-9)
        assertEquals(full.bounty, low.bounty, 1e-9)                  // rewards stay at the current wave
        val none = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, startWave = 100, seed = 3)
        assertTrue((1..200).all { none.spawnMob(MobShape.ELLIPSE).statWave == 100 })
    }

    @Test fun bountyAndTributeInPipelines() {
        val s = SaveData().apply { workshop[Upgrade.BOUNTY_GAIN.saveKey] = 10; workshop[Upgrade.TRIBUTE.saveKey] = 20 }
        val e = GameEngine(s, AncientLoadout.NONE, emberMultiplier = 3.0, seed = 1)
        val m = e.spawnMob(MobShape.HEPTAGON, 0.5f, 0.5f)   // Scout: always drops its base Ember
        val cash0 = e.cash
        e.hit(m, 1e12)
        assertEquals(m.bounty * 3.0 * 1.3, e.runEmber, 1e-9)
        // Stage 1 reward multiplier x1.6 applies to cash too, Tribute L20 = x1.6.
        assertEquals(m.cash * StageDefinitions.get(1).bountyMult * 1.6, e.cash - cash0, 1e-9)
    }

    @Test fun lastStand() {
        fun survivals(level: Int): Int {
            var n = 0
            repeat(1000) { seed ->
                val s = SaveData().apply { workshop[Upgrade.LAST_STAND.saveKey] = level }
                val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = seed.toLong())
                e.hurtTower(e.maxHealth * 10, piercing = true)
                if (e.health > 0) { n++; assertEquals(maxOf(1.0, e.maxHealth * 0.01), e.health, 1e-9) }
            }
            return n
        }
        assertEquals(0, survivals(0))
        assertTrue(survivals(60) in 240..360)                      // cap 30%
    }

    @Test fun wallAbsorbsBeforeTower() {
        val s = SaveData().apply { workshop[Upgrade.FORTIFICATION.saveKey] = 10 }   // wall = 50% of max HP
        val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 1)
        assertEquals(e.maxHealth * 0.5, e.wallHp, 1e-9)
        val hp0 = e.health
        e.hurtTower(e.maxHealth * 0.3, piercing = false)
        assertEquals(hp0, e.health, 1e-9)
        assertEquals(e.maxHealth * 0.2, e.wallHp, 1e-9)
        e.hurtTower(e.maxHealth * 0.3, piercing = false)           // 0.2 absorbed, 0.1 through
        assertFalse(e.wallUp)
        assertEquals(hp0 - e.maxHealth * 0.1, e.health, 1e-9)
        assertTrue(e.wallRadius > GameEngine.TOWER_RADIUS)
        // contact mobs stop at the wall while it stands
        val e2 = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 2)
        val m = e2.spawnMob(MobShape.ARROWHEAD, 0.5f, e2.worldH * 0.5f)
        repeat(60 * 20) { e2.step() }
        if (m.alive && m.engaged && e2.wallUp) assertTrue(kotlin.math.hypot(m.x - e2.towerX, m.y - e2.towerY) >= e2.wallRadius + m.radius - 1e-3f)
    }

    @Test fun platingAndCounterfire() {
        val s = SaveData().apply { workshop[Upgrade.PLATING.saveKey] = 10; workshop[Upgrade.COUNTERFIRE.saveKey] = 50 }
        val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 1)
        val abs = Upgrade.PLATING.value(10)
        val m = e.spawnMob(MobShape.ROUNDED_RECT, 0.5f, 1.0f)
        val hp0 = e.health; val mobHp = m.hp + m.shield
        e.hurtTower(abs + 5, piercing = false, attacker = m)
        assertEquals(hp0 - 5, e.health, 1e-9)
        assertTrue(m.hp + m.shield < mobHp || !m.alive)            // 100% thorns reflected
        // 1.3.64: the shared Emberplate pool was already spent by the first hit, so this one gets through.
        e.hurtTower(abs / 2, piercing = false)
        assertEquals(hp0 - 5 - abs / 2, e.health, 1e-9)
        // A fresh engine's pool is full: a hit no bigger than Emberplate does 0.
        val e2 = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 2)
        val hp2 = e2.health
        e2.hurtTower(abs / 2, piercing = false)
        assertEquals(hp2, e2.health, 1e-9)                       // Absolute Defense: a hit no bigger than the block does 0
    }

    @Test fun recoveryCappedByMaxRecovery() {
        val s = SaveData().apply { workshop[Upgrade.RECOVERY_AMOUNT.saveKey] = 50 }  // 50%, max recovery 10%
        val e = GameEngine(s, AncientLoadout.NONE, 1.0, seed = 1, startWave = 1)
        e.hurtTower(e.maxHealth * 0.6, piercing = true)
        val hp = e.health
        repeat(60 * 40) { if (e.wave == 1) e.step() }
        assertTrue(e.health - hp <= e.maxHealth * 0.10 + 1e-6 + e.maxHealth * 0.0)
    }
    @Test fun retiredAssaultUpgradesStayInTheSaveButLeaveTheShop() {
        val retired = listOf(Upgrade.CRIT_CHANCE, Upgrade.CRIT_FACTOR, Upgrade.MULTISHOT, Upgrade.REND_ARMOR, Upgrade.BOUNCE_SHOT, Upgrade.SUPER_CRIT)
        assertFalse("1.3.59: back in the shop as Firestorm Chance", Upgrade.RAPID_FIRE.retired)
        assertTrue(Upgrade.RAPID_FIRE in Upgrade.ofTab(WorkshopTab.ASSAULT))
        for (u in retired) {
            assertTrue(u.retired)
            assertFalse(Upgrade.ofTab(WorkshopTab.ASSAULT).contains(u))
        }
        assertEquals("Strike Rate", Upgrade.ATTACK_SPEED.label)
        assertFalse(Upgrade.ATTACK_SPEED.retired)
        assertTrue(Upgrade.RICOCHET in Upgrade.ofTab(WorkshopTab.ASSAULT))
        assertTrue(Upgrade.ECHO_REACH in Upgrade.ofTab(WorkshopTab.ASSAULT))
        assertTrue(Upgrade.CRIT_SURGE in Upgrade.ofTab(WorkshopTab.ASSAULT))
        val save = SaveData().apply {
            ember = 1e15
            workshop[Upgrade.CRIT_CHANCE.saveKey] = 40
            workshop[Upgrade.CRIT_FACTOR.saveKey] = 10
            workshop[Upgrade.MULTISHOT.saveKey] = 20
            workshop[Upgrade.RAPID_FIRE.saveKey] = 15
            workshop[Upgrade.REND_ARMOR.saveKey] = 30
        }
        val stats = TowerStats.resolve(save)
        assertEquals(0.40, stats.critChance, 1e-9)
        assertEquals(1.5 + 0.08 * 10, stats.critFactor, 1e-9)
        // 1.3.64: the retired legacy extra-target line no longer grants a Chain Barrage chance.
        assertEquals(20, save.level(Upgrade.MULTISHOT))
        assertEquals(0.0, stats.multishotChance, 0.0)
        assertEquals(Upgrade.RAPID_FIRE.value(15), stats.rapidChance, 1e-9)
        assertEquals(Upgrade.REND_ARMOR.value(30), stats.rendPerHit, 1e-9)
        assertEquals(0, BulkBuy.buyWorkshop(Upgrade.CRIT_CHANCE, save, true, BulkTier.MAX))
        assertEquals(40, save.level(Upgrade.CRIT_CHANCE))
        val labels = Upgrade.ofTab(WorkshopTab.ASSAULT).map { it.label } +
            Upgrade.ofTab(WorkshopTab.SHIELD).map { it.label } +
            Upgrade.ofTab(WorkshopTab.LEDGER).map { it.label }
        assertEquals(labels.size, labels.toSet().size)
        assertFalse("Attack Speed" in labels)
        for (n in listOf("Crit Chance", "Crit Factor", "Multishot", "Rapid Fire", "Rend Armor")) assertFalse(n in labels)
    }

    @Test fun shredArmorValueKeepsGrowingAtMaxWithEnhancement() {
        val enh = 1.5
        val u = Upgrade.SHRED_ARMOR
        assertTrue(u.maxLevel == 60)
        val v59 = u.value(59) * enh
        val v60 = u.value(60) * enh
        assertTrue("base formula must still grow L59→L60", u.value(60) > u.value(59))
        assertTrue("enhanced shred must grow L59→L60, got $v59 then $v60", v60 > v59)
        assertTrue(v60 > 2.0) // past the old 200% ceiling
        val f59 = u.formatEnhanced(59, enh, showBase = false)
        val f60 = u.formatEnhanced(60, enh, showBase = false)
        fun pct(s: String) = s.substringAfter("max ").removeSuffix("%").toDouble()
        assertTrue("display $f59 -> $f60", pct(f60) > pct(f59))
        fun statsAt(level: Int): TowerStats {
            val s = SaveData().apply {
                workshop[Upgrade.SHRED_ARMOR.saveKey] = level
                enhancement = 100
            }
            return TowerStats.resolve(s)
        }
        val a = statsAt(59); val b = statsAt(60)
        assertTrue(a.enhancement > 1.0)
        assertTrue("combat rendMax ${a.rendMax} -> ${b.rendMax}", b.rendMax > a.rendMax)
    }

    @Test fun splashValueKeepsGrowingAtMaxWithEnhancement() {
        val enh = 3.0 // would have pinned chance at the old 100% cap from L48
        val u = Upgrade.SPLASH
        assertEquals(60, u.maxLevel)
        assertTrue(u.value(60) * enh > 1.0)
        assertTrue(u.value(60) > u.value(59))
        assertTrue(u.secondary(60) > u.secondary(59))
        val f59 = u.formatEnhanced(59, enh, showBase = false)
        val f60 = u.formatEnhanced(60, enh, showBase = false)
        assertTrue("display $f59 -> $f60", f59 != f60)
        fun chance(s: String) = s.substringBefore("%").toDouble()
        fun portion(s: String) = s.substringAfter("for ").removeSuffix("%").toDouble()
        assertTrue(chance(f60) > chance(f59))
        assertTrue(portion(f60) > portion(f59))
        fun statsAt(level: Int): TowerStats {
            val s = SaveData().apply {
                workshop[Upgrade.SPLASH.saveKey] = level
                enhancement = 100
            }
            return TowerStats.resolve(s)
        }
        val a = statsAt(59); val b = statsAt(60)
        assertTrue(a.enhancement > 1.0)
        assertTrue("splashChance ${a.splashChance} -> ${b.splashChance}", b.splashChance > a.splashChance)
        assertTrue("splashPortion ${a.splashPortion} -> ${b.splashPortion}", b.splashPortion > a.splashPortion)
    }

    @Test fun chainBarrageCapsAt49AndFiftyTargets() {
        val u = Upgrade.CHAIN_BARRAGE
        assertEquals(49, u.maxLevel)
        assertEquals(0.0, u.value(0), 0.0)   // 1.3.64: guaranteed extra shots = level
        assertEquals(8.0, u.value(8), 0.0)
        assertEquals(49.0, u.value(49), 0.0)
        assertEquals(49, WorkshopLabs.effectiveMax(u, SaveData()))
        val stats = TowerStats.resolve(SaveData().apply { workshop[u.saveKey] = 49 })
        assertEquals(49, stats.multishotTargets)
        // In-run levels use the same cap and extra shots = level
        val run = TowerStats.resolve(SaveData(), runLevels = IntArray(Upgrade.entries.size).also { it[u.ordinal] = 49 })
        assertEquals(49, run.multishotTargets)
        // Dec 21, 2026: Chain Barrage Cash is the soft 2.9x curve for L1-L20, then x1.75 per level from the L20 price.
        // Dec 26, 2026: stretch removed, prices x0.99.
        val l20 = 0.99 * 70 * Math.pow(1.24, 19.0)
        for (l in listOf(0, 19)) {
            assertEquals("cash L$l", 0.99 * 70 * Math.pow(1.24, l.toDouble()), u.cashCost(l), 1e-9)
        }
        for (l in listOf(29, 30, 31, 48)) {
            assertEquals("cash L$l", l20 * Math.pow(1.75, (l - 19).toDouble()), u.cashCost(l), l20 * Math.pow(1.75, (l - 19).toDouble()) * 1e-12)
        }
    }

    @Test fun chainBarrageWorkshopEmberPricesUseTheDec22Curve() {
        val u = Upgrade.CHAIN_BARRAGE
        // Dec 22, 2026: gentle L1-L20, smoothly steeper L21-L49, gentler L50-L99 (see ChainBarrageEmberPriceTest).
        // Dec 26, 2026: Assault upgrades no longer get the early-game Ember discount, so these are the Dec 22 table prices.
        assertEquals(2_000.0, u.emberCost(0), 0.0)
        assertEquals(29_810.0, u.emberCost(9), 0.0)
        assertEquals(600_000.0, u.emberCost(19), 0.0)
        for (p in 1..98) assertTrue("rising at L${p + 1}", u.emberCost(p) > u.emberCost(p - 1))
        for (p in 0..98) assertTrue("finite L${p + 1}", u.emberCost(p).isFinite())
        // Bulk-buy quotes the same emberCost function
        val save = SaveData().apply { ember = 1e18; workshop[u.saveKey] = 8 }
        val quote = BulkBuy.quote(8, u.maxLevel, save.ember, BulkTier.X10) { u.emberCost(it) }
        var expected = 0.0
        for (l in 8 until 8 + quote.levels) expected += u.emberCost(l)
        assertEquals(expected, quote.cost, 1e-6)
    }

    @Test fun freeChanceWorkshopIsOnePercentPerLevelUpTo85() {
        for (u in listOf(Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER)) {
            assertEquals(u.name, 85, u.maxLevel)
            assertEquals(u.name, 0.0, u.value(0), 0.0)
            for (l in 1..85) assertEquals(u.name + " L" + l, 0.01 * l, u.value(l), 1e-12)
            assertEquals(u.name, 0.50, u.value(50), 1e-12)
            assertEquals(u.name, 0.85, u.value(u.maxLevel), 1e-12)
            assertEquals(u.name, 0.85, u.value(1_000), 1e-12)
            assertEquals(u.name, 0.85, WorkshopLabs.FREE_CHANCE_WORKSHOP_CAP, 0.0)
            // Workshop L85 alone gives 85%.
            val s = SaveData().apply { workshop[u.saveKey] = 85 }
            val tab = if (u == Upgrade.FREE_ASSAULT) WorkshopTab.ASSAULT else if (u == Upgrade.FREE_SHIELD) WorkshopTab.SHIELD else WorkshopTab.LEDGER
            assertEquals(u.name, 0.85, TowerStats.resolve(s).freeChance.getValue(tab), 1e-12)
            // Research Bay line length unchanged (30 levels) after the base max moved from L50 to L85.
            assertEquals(u.name, 30, WorkshopLabs.lineLevels(u))
        }
    }

    @Test fun freeChanceResearchHelpsBelowThe85CapAndNeverExceedsIt() {
        for (u in listOf(Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER)) {
            val tab = if (u == Upgrade.FREE_ASSAULT) WorkshopTab.ASSAULT else if (u == Upgrade.FREE_SHIELD) WorkshopTab.SHIELD else WorkshopTab.LEDGER
            // Workshop L20 (20%) + full Research bonus (+32%) = 52%: Research still helps below the cap.
            val low = SaveData().apply {
                workshop[u.saveKey] = 20
                research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u)
            }
            assertEquals(u.name, 0.32, WorkshopLabs.freeChanceResearchBonus(u, low), 1e-12)
            assertEquals(u.name, 0.52, TowerStats.resolve(low).freeChance.getValue(tab), 1e-12)
            // Workshop L60 (60%) + full Research bonus would be 92%: held at 85%.
            val mid = SaveData().apply {
                workshop[u.saveKey] = 60
                research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u)
            }
            assertEquals(u.name, 0.85, TowerStats.resolve(mid).freeChance.getValue(tab), 1e-12)
            // Everything maxed, including levels past L85: still 85%.
            mid.workshop[u.saveKey] = WorkshopLabs.effectiveMax(u, mid)
            assertEquals(u.name, 0.85, TowerStats.resolve(mid).freeChance.getValue(tab), 1e-12)
        }
    }

    @Test fun freeChanceResearchBonusScalesWithResearchLevel() {
        for (u in listOf(Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER)) {
            val cap = WorkshopLabs.lineLevels(u)
            assertEquals(u.name, 0.0, WorkshopLabs.freeChanceResearchBonus(u, 0), 0.0)
            assertEquals(u.name, 0.16, WorkshopLabs.freeChanceResearchBonus(u, cap / 2), 1e-12)
            assertEquals(u.name, 0.32, WorkshopLabs.freeChanceResearchBonus(u, cap), 1e-12)
        }
    }

    @Test fun freeChanceIsClampedAt85AndIgnoresForge() {
        for (u in listOf(Upgrade.FREE_ASSAULT, Upgrade.FREE_SHIELD, Upgrade.FREE_LEDGER)) {
            val tab = if (u == Upgrade.FREE_ASSAULT) WorkshopTab.ASSAULT else if (u == Upgrade.FREE_SHIELD) WorkshopTab.SHIELD else WorkshopTab.LEDGER
            for (enh in listOf(0, 1, 50, 1000)) {
                val s = SaveData().apply {
                    enhancement = enh
                    research[WorkshopLabs.project(u).saveKey] = WorkshopLabs.lineLevels(u)
                }
                s.workshop[u.saveKey] = WorkshopLabs.effectiveMax(u, s)
                val chance = TowerStats.resolve(s).freeChance.getValue(tab)
                assertEquals(u.name + " enh=" + enh, 0.85, chance, 1e-12)
            }
            // The Forge never inflates a low level: L1 stays 1%.
            for (enh in listOf(0, 100, 1000)) {
                val s = SaveData().apply { enhancement = enh; workshop[u.saveKey] = 1 }
                assertEquals(u.name + " L1 enh=" + enh, 0.01, TowerStats.resolve(s).freeChance.getValue(tab), 1e-12)
            }
            assertFalse(u.name, u.enhancementScales)
            assertEquals(u.name, u.format(10), u.formatEnhanced(10, 5.0))
        }
        assertEquals(0.85, EnhancementCaps.FREE_CHANCE, 0.0)
        assertEquals(0.85, WorkshopLabs.FREE_CHANCE_TOTAL_CAP, 0.0)
    }

    @Test fun interestPerWaveIgnoresForge() {
        val u = Upgrade.INTEREST
        assertFalse(u.enhancementScales)
        for (enh in listOf(0, 100, 1000)) {
            for (l in listOf(1, 15, 25, 50)) {
                val s = SaveData().apply { enhancement = enh; workshop[u.saveKey] = l }
                assertEquals("L$l enh=$enh", 0.002 * l, TowerStats.resolve(s).interest, 1e-12)
            }
        }
        assertEquals(u.format(15), u.formatEnhanced(15, 5.0))
        assertEquals(0.10, Upgrade.INTEREST.value(50), 1e-12)
    }
}
