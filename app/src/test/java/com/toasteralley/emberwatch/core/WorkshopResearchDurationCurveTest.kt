package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** 1.3.64: research time curve for Assault, Shield and Vault workshop research lines. */
class WorkshopResearchDurationCurveTest {
    private val MIN = 60_000L
    private val HOUR = 60 * MIN
    private val DAY = 24 * HOUR
    private val WEEK = 7 * DAY

    private val early = listOf(
        3 * MIN, 15 * MIN, 45 * MIN, 1 * HOUR, 90 * MIN,
        150 * MIN, 4 * HOUR, 330 * MIN, 450 * MIN, 10 * HOUR,
    )

    private fun tabLines() = Upgrade.entries.filter { it in WorkshopLabs.PROJECTS }.map { WorkshopLabs.project(it) }

    @Test fun firstTenLevelsMatchTheRequestedCurveForEveryWorkshopLine() {
        assertEquals(listOf(3L, 15L, 45L, 60L, 90L, 150L, 240L, 330L, 450L, 600L), early.map { it / MIN })
        assertTrue(tabLines().size >= 40)
        for (p in tabLines()) {
            for (l in 0 until 10) assertEquals("${p.name} L${l + 1}", early[l], p.durationMs(l))
        }
    }

    @Test fun strikeFireRateHullCoreRepairBarrierEmberplateUseTheNewCurve() {
        val named = listOf(
            Upgrade.DAMAGE, Upgrade.ATTACK_SPEED,
            Upgrade.CORE_REPAIR, Upgrade.BARRIER, Upgrade.PLATING,
        )
        val tabs = named.map { WorkshopLabs.project(it).tab }.toSet()
        assertTrue(ResearchTab.ASSAULT in tabs && ResearchTab.SHIELD in tabs)
        for (u in named) {
            val p = WorkshopLabs.project(u)
            assertEquals("${u.name} L1", 3 * MIN, p.durationMs(0))
            assertEquals("${u.name} L5", 90 * MIN, p.durationMs(4))
            assertEquals("${u.name} L10", 10 * HOUR, p.durationMs(9))
        }
        val byTab = tabLines().groupBy { it.tab }
        for (tab in listOf(ResearchTab.ASSAULT, ResearchTab.SHIELD, ResearchTab.LEDGER)) {
            val lines = byTab[tab].orEmpty()
            assertTrue("$tab has workshop lines", lines.isNotEmpty())
            for (p in lines) assertEquals("${p.name} (${tab}) L1", 3 * MIN, p.durationMs(0))
        }
    }

    @Test fun everyLevelUpToMaxIsStrictlyIncreasingAndEndsAtSevenDays() {
        for (p in tabLines()) {
            assertTrue("${p.name} depth", p.maxLevel >= 10)
            for (l in 1 until p.maxLevel) {
                assertTrue(
                    "${p.name} L${l + 1} (${p.durationMs(l)}) > L$l (${p.durationMs(l - 1)})",
                    p.durationMs(l) > p.durationMs(l - 1),
                )
            }
            if (p.maxLevel > 10) {
                assertEquals("${p.name} last level is 7 days", WEEK.toDouble(), p.durationMs(p.maxLevel - 1).toDouble(), 1_000.0)
                for (l in 9 until p.maxLevel) assertTrue(p.durationMs(l) in 10 * HOUR..WEEK)
                // L11 continues the geometric climb from 10 h without jumping straight to 7 days.
                assertTrue("${p.name} L11 smooth", p.durationMs(10) < 2 * 10 * HOUR)
            } else {
                assertEquals("${p.name} L10 is 10 h", 10 * HOUR, p.durationMs(9))
            }
            // Geometric: equal ratio between consecutive steps after L10 (within rounding).
            if (p.maxLevel - 1 > 12) {
                val r1 = p.durationMs(11).toDouble() / p.durationMs(10)
                val r2 = p.durationMs(12).toDouble() / p.durationMs(11)
                assertEquals("${p.name} geometric", r1, r2, 0.001)
            }
        }
        assertEquals(3 * MIN, WorkshopLabs.project(Upgrade.DAMAGE).durationMs(-3))
    }

    @Test fun nonWorkshopLinesAreUnchanged() {
        val forge = ResearchProject.EMBERFORGE_EXT
        assertEquals("Emberforge keeps 10 min at L0", 10 * MIN, forge.durationMs(0))
        val old = (10.0 * MIN * (WEEK.toDouble() / (10.0 * MIN)).pow(5.0 / (forge.maxLevel - 1))).toLong()
        assertEquals(old, forge.durationMs(5))
        assertEquals(30 * MIN, ResearchProject.RESEARCH_SPEED.durationMs(0))
        assertEquals(30 * MIN, ResearchProject.RESEARCH_DISCOUNT.durationMs(0))
        assertEquals(20 * HOUR, ResearchProject.LIGHT_SPEED_SHOTS.durationMs(0))
        assertEquals(GameSpeeds.durationMs(1), ResearchProject.GAME_SPEED.durationMs(0))
        assertEquals(864_000L, ResearchProject.OD_DAMAGE.durationMs(0))
    }
}
