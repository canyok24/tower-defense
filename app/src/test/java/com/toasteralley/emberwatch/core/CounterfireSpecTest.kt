package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dec 18, 2026 Counterfire spec:
 *  - 0% at L0, strictly rising, exactly 99% at the final Workshop level (L50).
 *  - Non-boss enemies that hit the tower lose Counterfire% of their max health: at 99% a regular mob
 *    survives the first hit with 1% and dies on the second.
 *  - Bosses: one Counterfire tick every 2.0 s of contact; 30% of boss max health at 99%, 31% at 100%,
 *    40% at 200%, hard-capped at 40% above 200%.
 */
class CounterfireSpecTest {

    private fun cfSave(level: Int, research: Boolean = false, enhancement: Int = 0) = SaveData().apply {
        workshop[Upgrade.COUNTERFIRE.saveKey] = level
        workshop[Upgrade.HULL_INTEGRITY.saveKey] = 9_000
        if (research) this.research[WorkshopLabs.project(Upgrade.COUNTERFIRE).saveKey] = WorkshopLabs.lineLevels(Upgrade.COUNTERFIRE)
        this.enhancement = enhancement
    }

    private fun engine(level: Int, research: Boolean = false, enhancement: Int = 0) =
        GameEngine(cfSave(level, research, enhancement), UltimateLoadout.NONE, 1.0, seed = 7, bypassGates = true)

    private fun total(m: Mob) = m.hp + m.shield

    // ------------------------------------------------------------------ Workshop curve

    @Test fun workshopCurveIsZeroAtZeroAndExactly99AtFinalWorkshopLevel() {
        val u = Upgrade.COUNTERFIRE
        assertEquals(50, u.maxLevel)
        assertEquals(0.0, u.value(0), 0.0)
        assertEquals(0.99, u.value(u.maxLevel), 1e-12)
        assertEquals(0.0198, u.value(1), 1e-12)
        assertEquals(0.99, TowerStats.resolve(cfSave(u.maxLevel)).thorns, 1e-12)
        assertEquals(0.0, TowerStats.resolve(cfSave(0)).thorns, 0.0)
    }

    @Test fun everyWorkshopAndResearchLevelStrictlyIncreases() {
        val u = Upgrade.COUNTERFIRE
        val top = WorkshopLabs.effectiveMax(u, cfSave(0, research = true))
        assertTrue(top > u.maxLevel)
        var prev = TowerStats.resolve(cfSave(0, research = true)).thorns
        for (l in 1..top) {
            val cur = TowerStats.resolve(cfSave(l, research = true)).thorns
            assertTrue("Counterfire L${l - 1}=$prev -> L$l=$cur", cur > prev)
            prev = cur
        }
        // Research Bay levels continue +1.98% per level past 99%.
        assertEquals(0.99 * top / 50.0, prev, 1e-12)
    }

    // ------------------------------------------------------------------ non-boss enemies

    @Test fun regularMobAtFinalWorkshopLevelSurvivesFirstHitAndDiesOnSecond() {
        val e = engine(Upgrade.COUNTERFIRE.maxLevel)
        assertEquals(0.99, e.stats.thorns, 1e-12)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.3f)
        assertEquals(0.0, m.shield, 0.0)
        e.hurtTower(1.0, piercing = false, attacker = m)
        assertTrue("mob survives the first Counterfire hit", m.alive)
        assertEquals(0.01 * m.maxHp, m.hp, m.maxHp * 1e-9)
        e.hurtTower(1.0, piercing = false, attacker = m)
        assertFalse("mob dies on the second Counterfire hit", m.alive)
    }

    @Test fun regularMobLosesCounterfirePercentOfItsMaxHealthPerHit() {
        val e = engine(25)   // 49.5%
        assertEquals(0.495, e.stats.thorns, 1e-12)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.3f)
        val before = m.hp
        e.hurtTower(1.0, piercing = false, attacker = m)
        assertEquals(0.495 * m.maxHp, before - m.hp, m.maxHp * 1e-9)
    }

    @Test fun regularMobDiesInOneHitWhenCounterfireReaches100Percent() {
        val e = engine(60, research = true)   // 118.8%
        assertTrue(e.stats.thorns >= 1.0)
        val m = e.spawnMob(MobShape.ELLIPSE, 0.5f, 0.3f)
        e.hurtTower(1.0, piercing = false, attacker = m)
        assertFalse(m.alive)
    }

    @Test fun bossTakesNoCounterfireFromItsOwnContactHits() {
        val e = engine(Upgrade.COUNTERFIRE.maxLevel)
        val b = e.spawnBoss()
        val before = total(b)
        repeat(5) { e.hurtTower(1.0, piercing = false, attacker = b) }
        assertEquals(before, total(b), 1e-9)
    }

    // ------------------------------------------------------------------ boss formula

    @Test fun bossTickFractionFollowsSpec() {
        assertEquals(0.0, Counterfire.bossTickFraction(0.0), 0.0)
        assertEquals(0.0, Counterfire.bossTickFraction(-0.5), 0.0)
        assertEquals(0.15, Counterfire.bossTickFraction(0.495), 1e-12)
        assertEquals(0.30, Counterfire.bossTickFraction(0.99), 1e-12)
        assertEquals(0.305, Counterfire.bossTickFraction(0.995), 1e-12)
        assertEquals(0.31, Counterfire.bossTickFraction(1.00), 1e-12)
        assertEquals(0.355, Counterfire.bossTickFraction(1.50), 1e-12)
        assertEquals(0.40, Counterfire.bossTickFraction(2.00), 1e-12)
        assertEquals(0.40, Counterfire.bossTickFraction(2.50), 1e-12)
        assertEquals(0.40, Counterfire.bossTickFraction(3.00), 1e-12)
        assertEquals(0.40, Counterfire.bossTickFraction(50.0), 1e-12)
        var prev = 0.0
        for (i in 1..200) {
            val v = Counterfire.bossTickFraction(i / 100.0)
            assertTrue("monotonic at ${i}%", v > prev)
            prev = v
        }
        for (i in 201..1000) assertEquals(0.40, Counterfire.bossTickFraction(i / 100.0), 0.0)
    }

    // ------------------------------------------------------------------ boss combat simulation

    private class Trace(val boss: Mob, val hp: List<Double>, val ticks: List<Int>, val aliveAt: List<Boolean>)

    /**
     * Pins a boss to the tower and steps [steps] times. A Counterfire tick is detected from the boss's own
     * 2 s clock jumping back up, so tower shots (which also damage the boss) never confuse tick detection.
     */
    private fun trace(level: Int, research: Boolean, enhancement: Int, steps: Int): Trace {
        val e = engine(level, research, enhancement)
        val b = e.spawnBoss()
        val hp = ArrayList<Double>(); val ticks = ArrayList<Int>(); val alive = ArrayList<Boolean>()
        for (i in 1..steps) {
            b.x = e.towerX; b.y = e.towerY
            val timerBefore = b.counterfireTimer
            val contactBefore = b.counterfireContact
            e.step()
            if (contactBefore && b.counterfireTimer > timerBefore) ticks += i
            hp += total(b); alive += b.alive
        }
        return Trace(b, hp, ticks, alive)
    }

    /** Counterfire damage of the tick at [step] (1-based): boss HP lost that step minus the same step's loss with Counterfire L0. */
    private fun tickDamage(with: Trace, without: Trace, step: Int): Double {
        val i = step - 1
        val start = with.boss.maxHp + with.boss.maxShield
        val lostWith = (if (i == 0) start else with.hp[i - 1]) - with.hp[i]
        val lostWithout = (if (i == 0) start else without.hp[i - 1]) - without.hp[i]
        return lostWith - lostWithout
    }

    /** Runs the boss with Counterfire and with Counterfire L0; checks the first tick lands at 2.0 s and returns its damage as a fraction of boss max HP. */
    private fun firstTickFraction(level: Int, research: Boolean, enhancement: Int, expectedFraction: Double?): Double {
        val steps = 60 * 3
        val with = trace(level, research, enhancement, steps)
        val without = trace(0, research, enhancement, steps)
        assertTrue("boss Counterfire ticked", with.ticks.isNotEmpty())
        assertEquals("first boss Counterfire tick at 2.0 s", 120, with.ticks.first())
        assertTrue("boss alive through the first tick", with.aliveAt[119] && without.aliveAt[119])
        val d = tickDamage(with, without, 120)
        if (expectedFraction != null) assertEquals(expectedFraction * with.boss.maxHp, d, with.boss.maxHp * 1e-9)
        return d / with.boss.maxHp
    }

    @Test fun bossAt99PercentLoses30PercentOfMaxHealthEvery2Seconds() {
        assertEquals(0.99, engine(50).stats.thorns, 1e-12)
        firstTickFraction(50, research = false, enhancement = 0, expectedFraction = 0.30)
        val with = trace(50, false, 0, 60 * 7)
        val without = trace(0, false, 0, 60 * 7)
        var checked = 0
        for (s in with.ticks) {
            if (!with.aliveAt[s - 1] || !without.aliveAt[s - 1]) break
            assertEquals("tick at step $s", 0.30 * with.boss.maxHp, tickDamage(with, without, s), with.boss.maxHp * 1e-9)
            checked++
        }
        assertTrue("checked $checked ticks", checked >= 2)
    }

    @Test fun bossTicksEvery2SecondsNotEveryFrameAndNotFaster() {
        // Low Counterfire so the boss survives long enough to see several ticks.
        val with = trace(10, research = false, enhancement = 0, steps = 60 * 10 + 30)
        assertEquals(listOf(120, 240, 360, 480, 600), with.ticks)
        assertTrue(with.aliveAt.last())
    }

    @Test fun bossAt100PercentLoses31Percent() {
        assertEquals(0.31, Counterfire.bossTickFraction(1.0), 1e-12)
        // Dec 20, 2026: Emberforge no longer multiplies Counterfire (a percentage of enemy max health), so bracket
        // 100% Counterfire with Research Bay levels instead: Workshop L50 = 99%, Research Bay level 51 = 100.98%.
        val below = engine(50, research = true, enhancement = 0).stats.thorns
        val above = engine(51, research = true, enhancement = 0).stats.thorns
        assertTrue("bracket $below .. $above", below < 1.0 && above > 1.0)
        val dBelow = firstTickFraction(50, true, 0, Counterfire.bossTickFraction(below))
        val dAbove = firstTickFraction(51, true, 0, Counterfire.bossTickFraction(above))
        assertTrue("31% lies between the bracketing ticks: $dBelow .. $dAbove", dBelow < 0.31 && dAbove > 0.31)
        // Emberforge levels no longer move Counterfire.
        assertEquals(below, engine(50, research = true, enhancement = 60).stats.thorns, 0.0)
        // Research Bay level 51 = 100.98%: just over 31%.
        val l51 = engine(51, research = true).stats.thorns
        assertEquals(0.99 * 51 / 50.0, l51, 1e-12)
        val d51 = firstTickFraction(51, true, 0, Counterfire.bossTickFraction(l51))
        assertTrue("L51 boss tick $d51", d51 > 0.31 && d51 < 0.32)
    }

    @Test fun bossAt200PercentAndBeyondIsCappedAt40Percent() {
        assertEquals(0.40, Counterfire.bossTickFraction(2.0), 1e-12)
        val top = WorkshopLabs.effectiveMax(Upgrade.COUNTERFIRE, cfSave(0, research = true))
        val thornsTop = engine(top, research = true).stats.thorns
        assertTrue("research max Counterfire $thornsTop > 200%", thornsTop > 2.0)
        firstTickFraction(top, research = true, enhancement = 0, expectedFraction = 0.40)
        // Dec 20, 2026: Emberforge no longer raises Counterfire; the research max (about 218%) is still past 200%, and
        // Emberforge levels on top of it leave it unchanged and still at the 40% boss cap.
        val thornsNoEnh = engine(top, research = true, enhancement = 0).stats.thorns
        for (enh in listOf(2, 5, 20)) {
            val th = engine(top, research = true, enhancement = enh).stats.thorns
            assertTrue("enh $enh -> $th", th >= 2.0)
            assertEquals("enh $enh", thornsNoEnh, th, 0.0)
            assertEquals(0.40, Counterfire.bossTickFraction(th), 0.0)
            val with = trace(top, true, enh, 60 * 3)
            val without = trace(0, true, enh, 60 * 3)
            if (with.ticks.isEmpty() || !with.aliveAt[119] || !without.aliveAt[119]) continue
            assertEquals("enh $enh", 0.40 * with.boss.maxHp, tickDamage(with, without, with.ticks.first()), with.boss.maxHp * 1e-9)
        }
    }

    @Test fun bossCounterfireClockResetsWhenTheBossLeavesContact() {
        val e = engine(50)
        val control = engine(0)
        val b = e.spawnBoss(); val c = control.spawnBoss()
        fun pin() { b.x = e.towerX; b.y = e.towerY; c.x = control.towerX; c.y = control.towerY }
        fun away() { b.x = e.towerX; b.y = e.towerY - 0.6f; c.x = control.towerX; c.y = control.towerY - 0.6f }
        // 1.5 s of contact, then pushed away for 1 s, then contact again.
        repeat(90) { pin(); e.step(); control.step() }
        assertTrue(b.engaged)
        b.engaged = false
        away()
        e.step(); control.step()
        assertFalse(b.counterfireContact)
        assertEquals(0f, b.counterfireTimer, 0f)
        val gapBefore = total(c) - total(b)
        // Back in contact: the first tick comes a full 2.0 s after re-contact.
        var firstTick = -1
        for (i in 1..200) {
            pin(); e.step(); control.step()
            if (firstTick < 0 && (total(c) - total(b)) - gapBefore > b.maxHp * 1e-6) firstTick = i
        }
        assertEquals(120, firstTick)
    }
}
