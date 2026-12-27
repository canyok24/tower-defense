package com.toasteralley.emberwatch.core

import org.junit.Assert.assertTrue
import org.junit.Test

class SimulationTest {
    private val OLD_SIX = listOf(Upgrade.DAMAGE, Upgrade.ATTACK_SPEED, Upgrade.CRIT_CHANCE, Upgrade.CRIT_FACTOR, Upgrade.HEALTH, Upgrade.BARRIER)

    private fun run(save: SaveData, buy: Boolean, maxSeconds: Int = 4 * 3600, god: Boolean = false, seed: Long = 7): GameEngine {
        val e = GameEngine(save, AncientLoadout.from(save), 1.0, seed = seed, godMode = god)
        var t = 0
        while (!e.gameOver && t < maxSeconds * 60) {
            e.step(); t++
            if (buy && t % 30 == 0) listOf(Upgrade.DAMAGE, Upgrade.ATTACK_SPEED, Upgrade.HEALTH).minByOrNull { e.runUpgradeCost(it) }?.let { e.buyRunUpgrade(it) }
        }
        return e
    }

    @Test fun freshTowerFallsEventuallyAndEarnsBounty() {
        val e = run(SaveData(), buy = true)
        println("fresh tower: wave ${e.wave}, bounty ${e.runEmber}, kills ${e.kills}, over=${e.gameOver}")
        assertTrue(e.gameOver)
        assertTrue("fresh wave ${e.wave}", e.wave in 1..600)   // Dec 26, 2026: Health L0 15 and Strike L0 3 make the fresh tower fall on wave 2   // 1.3.52 Steady fire rate climbs faster early (+0.152/level), with a 4 h limit the fresh tower falls at ~wave 508. Damage + health curve rewrites combined: early Damage grows ~+1.5/level and Hull grows faster, fresh tower reaches ~104
        assertTrue("fresh ember ${e.runEmber}", e.runEmber > 0.0)   // Dec 26, 2026: the fresh tower falls on wave 2 with about 5 Ember
    }

    @Test fun upgradedTowerGoesFurther() {
        val fresh = run(SaveData(), buy = true).wave
        val s = SaveData().apply {
            OLD_SIX.forEach { workshop[it.saveKey] = 40 }
            uwUnlockOrder += listOf(Ancient.INFERNO_RING.name, Ancient.FIRECHAIN.name)
            for (i in 0 until 3) { uwStats["INFERNO_RING.$i"] = 3; uwStats["FIRECHAIN.$i"] = 3 }
            research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
        }
        val e = run(s, buy = true)
        println("upgraded tower: wave ${e.wave} vs fresh $fresh, bounty ${e.runEmber}, diamonds ${e.runDiamonds}")
        assertTrue(e.wave > fresh)
    }

    @Test fun endlessWavesWithGodModeNoCrash() {
        val s = SaveData().apply { Upgrade.entries.forEach { workshop[it.saveKey] = minOf(200, it.maxLevel) } }
        val e = GameEngine(s, AncientLoadout.all(level = 30, plus = true), 1.0, startWave = 990, seed = 2, godMode = true)
        repeat(60 * 600) { e.step() }
        println("god mode from 990: wave ${e.wave}, mobs ${e.mobs.size}, diamonds ${e.runDiamonds}")
        assertTrue(e.wave > 990)
        assertTrue(!e.gameOver)
        assertTrue(e.mobs.size <= GameEngine.MAX_MOBS)
        e.debugSkipWaves(10); e.debugSpawnBoss()
        assertTrue(e.bossAlive)
    }
}
