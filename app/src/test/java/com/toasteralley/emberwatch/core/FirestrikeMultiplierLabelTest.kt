package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

/** 1.3.64: the Firestrike tile shows a multiplier (x1.00 at L0) instead of "+X% at range 1"; combat math unchanged. */
class FirestrikeMultiplierLabelTest {
    @Test fun firestrikeTileShowsMultiplier() {
        val prev = Locale.getDefault()
        Locale.setDefault(Locale.US)
        try {
            assertEquals("x1.00", Upgrade.FIRESTRIKE.format(0))
            assertEquals("x1.01", Upgrade.FIRESTRIKE.format(1))
            assertEquals("x1.80", Upgrade.FIRESTRIKE.format(100))
        } finally {
            Locale.setDefault(prev)
        }
    }

    @Test fun firestrikeFormulaUnchanged() {
        for (l in 0..100) assertEquals(0.80 * l / 100.0, Upgrade.FIRESTRIKE.value(l), 1e-12)
        assertEquals(GameEngine.rangeRadius(0, GameEngine.DEFAULT_WORLD_H), Upgrade.RANGE.value(0), 0.0)
        val s = SaveData()
        s.workshop[Upgrade.FIRESTRIKE.saveKey] = 50
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 1, godMode = true)
        val bonus = e.stats.damagePerMeter
        assertEquals(Upgrade.FIRESTRIKE.value(50), bonus, 1e-12)
        assertEquals(100.0, e.firestrikeDamage(100.0, e.towerX, e.towerY), 1e-9)
        assertEquals(100.0 * (1.0 + bonus * 0.5), e.firestrikeDamage(100.0, e.towerX, e.towerY - 0.5f), 1e-4)
        assertEquals(100.0 * (1.0 + bonus), e.firestrikeDamage(100.0, e.towerX, e.towerY - 1f), 1e-4)
        assertEquals(100.0 * (1.0 + bonus), e.firestrikeDamage(100.0, e.towerX, e.towerY - 1.8f), 1e-4)
    }
}
