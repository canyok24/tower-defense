package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.data.SaveStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoRestartTest {
    private val sec = 1_000L; private val min = 60 * sec; private val day = 24 * 60 * min
    private fun save(level: Int) = SaveData().apply { research[ResearchProject.AUTO_RESTART.saveKey] = level }

    @Test fun delayTableMatchesTheSpec() {
        val expected = longArrayOf(60 * min, 35 * min, 20 * min, 12 * min, 6 * min, 4 * min, 2 * min, 75 * sec, 45 * sec, 25 * sec)
        for (l in 1..10) assertEquals("L$l", expected[l - 1], AutoRestart.delayMs(l))
        assertEquals(10, AutoRestart.DELAYS_MS.size)
        for (i in 1 until 10) assertTrue(AutoRestart.DELAYS_MS[i] < AutoRestart.DELAYS_MS[i - 1])
        assertEquals(25 * sec, AutoRestart.delayMs(99))   // clamped
    }

    @Test fun levelZeroIsLockedAndGatesEverything() {
        assertNull(AutoRestart.delayMs(0)); assertNull(AutoRestart.delayMs(-3))
        val s = save(0)
        assertFalse(AutoRestart.isUnlocked(s)); assertFalse(AutoRestart.isActive(s))
        assertNull(AutoRestart.begin(s)); assertNull(AutoRestart.delayMs(s))
        val s1 = save(1)
        assertTrue(AutoRestart.isUnlocked(s1)); assertTrue("default ON once unlocked", s1.autoRestart); assertTrue(AutoRestart.isActive(s1))
        assertNotNull(AutoRestart.begin(s1))
    }

    @Test fun toggleOffPreventsAutoRestart() {
        val s = save(5); s.autoRestart = false
        assertTrue(AutoRestart.isUnlocked(s)); assertFalse(AutoRestart.isActive(s))
        assertNull(AutoRestart.begin(s))
        s.autoRestart = true
        assertNotNull(AutoRestart.begin(s))
    }

    @Test fun countdownFiresOnceWhenDueAndNotWhenCancelled() {
        var now = 10_000L
        val s = save(10)                                   // 25 s
        val c = AutoRestart.begin(s, Clock { now })!!
        assertEquals(25 * sec, c.delayMs); assertEquals("Auto restart in 0:25", c.text())
        now += 10 * sec; assertEquals("Auto restart in 0:15", c.text()); assertFalse(c.poll())
        now += 14_500; assertEquals("Auto restart in 0:01", c.text()); assertFalse(c.poll())
        now += 600; assertTrue(c.poll()); assertFalse("fires once", c.poll()); assertEquals("Auto restart in 0:00", c.text())
        val c2 = AutoRestart.begin(s, Clock { now })!!
        c2.cancel(); now += 60 * sec
        assertFalse(c2.poll()); assertFalse(c2.fireNow())
        val c3 = AutoRestart.begin(s, Clock { now })!!
        assertTrue(c3.fireNow()); assertFalse(c3.fireNow())
    }

    @Test fun clockFormat() {
        assertEquals("0:25", AutoRestart.clock(25 * sec)); assertEquals("1:15", AutoRestart.clock(75 * sec))
        assertEquals("60:00", AutoRestart.clock(60 * min)); assertEquals("0:00", AutoRestart.clock(0)); assertEquals("0:00", AutoRestart.clock(-5))
        assertEquals("0:01", AutoRestart.clock(1))
    }

    @Test fun researchLineHasTenLevelsEscalatingToExactlyTenDays() {
        val p = ResearchProject.AUTO_RESTART
        assertEquals(10, p.maxLevel); assertEquals(ResearchTab.CORE, p.tab); assertFalse(p.isRetired)
        var prevD = 0L; var prevC = 0.0
        for (l in 0 until 10) {
            val d = p.durationMs(l); val c = p.emberCost(l)
            assertTrue("L${l + 1} time rises", d > prevD); assertTrue("L${l + 1} cost rises", c > prevC)
            prevD = d; prevC = c
        }
        // documented table (README): H h M m per level
        val hm = listOf(2 to 0, 3 to 24, 5 to 48, 9 to 52, 16 to 48, 28 to 35, 48 to 39, 82 to 50, 140 to 59)
        for ((i, e) in hm.withIndex()) assertEquals("L${i + 1}", (e.first * 60L + e.second) * min, p.durationMs(i))
        assertEquals(2 * 60 * min, p.durationMs(0))
        assertEquals("L10 takes exactly 10 days", 10 * day, p.durationMs(9))
        assertEquals(1_000_000.0, p.emberCost(0), 0.0); assertEquals(512_000_000.0, p.emberCost(9), 0.0)
        // costs in line with other lines: between Boss Frequency's first level and Game Speed's last
        assertTrue(p.emberCost(0) >= BossFrequency.emberCost(0)); assertTrue(p.emberCost(9) <= GameSpeeds.emberCost(15))
        assertEquals(15, p.gateWave)
    }

    @Test fun persistsInTheSaveWithOnDefaultAndKeepsOffAcrossReload() {
        val s = save(4); s.autoRestart = false
        val back = SaveStore.fromJson(SaveStore.toJson(s))
        assertEquals(4, AutoRestart.level(back)); assertFalse(back.autoRestart)
        // an old v11 save without the key loads as ON
        val json = SaveStore.toJson(save(2)); json.remove("autoRestart"); json.remove("bulkTiers")
        assertTrue(SaveStore.fromJson(json).autoRestart)
        assertEquals(SaveData.CURRENT_VERSION, SaveStore.fromJson(json).version)
    }

    @Test fun researchBayCanResearchItThroughTheNormalFlow() {
        val s = SaveData().apply { ember = 1e12; bestWave = 20; legacyUnlockedStage = 5 }
        val bay = ResearchBay(s)
        assertEquals(ResearchBay.StartResult.Ok, bay.startBulk(ResearchProject.AUTO_RESTART, BulkTier.X1))
        bay.completeAllNow()
        assertEquals(1, AutoRestart.level(s)); assertEquals(60 * min, AutoRestart.delayMs(s))
        assertTrue(ResearchBay(SaveData().apply { ember = 1e12; bestWave = 14; legacyUnlockedStage = 5 }).check(ResearchProject.AUTO_RESTART) is ResearchBay.StartResult.Blocked)
    }
}
