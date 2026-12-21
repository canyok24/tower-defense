package com.toasteralley.emberwatch.core

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

/** Instant Ember records a visual for the primary target and every Chain Barrage extra target, in both firing modes. */
class InstantEmberChainBarrageVisualTest {
    private val extras = 6
    private val mobCount = 10

    private fun engine(batched: Boolean): GameEngine {
        val s = SaveData().apply {
            research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
            workshop[Upgrade.CHAIN_BARRAGE.saveKey] = extras
            if (batched) { workshop[Upgrade.ATTACK_SPEED.saveKey] = 1000; research[ResearchProject.OD_FIRE_RATE.saveKey] = 1000 }
        }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 7, godMode = true)
        assertTrue(e.stats.lightSpeed)
        if (batched) assertTrue(e.effectiveFireRate > GameEngine.BATCH_FIRE_RATE) else assertTrue(e.effectiveFireRate <= GameEngine.BATCH_FIRE_RATE)
        repeat(mobCount) {
            val a = it * 0.6283f
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + cos(a) * 0.12f, e.towerY - 0.2f + sin(a) * 0.08f)
            m.hp = 1e15; m.shield = 0.0
        }
        return e
    }

    @Test fun batchedModeRecordsPrimaryAndEveryChainBarrageExtraTarget() {
        val e = engine(batched = true)
        var best = 0
        repeat(30) {
            for (o in e.mobs) o.alive = true
            e.step()
            if (e.streamTargetCount > best) best = e.streamTargetCount
            // No duplicate entries for the same spot.
            for (i in 0 until e.streamTargetCount) for (j in i + 1 until e.streamTargetCount) {
                assertTrue(e.streamTargetX[i] != e.streamTargetX[j] || e.streamTargetY[i] != e.streamTargetY[j])
            }
        }
        assertTrue("stream targets recorded: " + best, best >= extras + 1)
        assertTrue(e.streamTimer > 0f)
    }

    @Test fun standardModeEmitsInstantEmberEffectForPrimaryAndEveryChainBarrageExtraTarget() {
        val e = engine(batched = false)
        var best = 0
        repeat(240) {
            e.step()
            val distinct = e.fx.filter { it.kind == FxKind.BEAM }.map { it.x2 to it.y2 }.toSet().size
            if (distinct > best) best = distinct
        }
        assertTrue("distinct Instant Ember targets: " + best, best >= extras + 1)
        assertTrue(e.shots.isEmpty())
    }

    @Test fun standardModeWithManyChainBarrageTargetsKeepsEveryInstantEmberEffect() {
        val s = SaveData().apply {
            research[ResearchProject.LIGHT_SPEED_SHOTS.saveKey] = 1
            workshop[Upgrade.CHAIN_BARRAGE.saveKey] = 49
        }
        val e = GameEngine(s, UltimateLoadout.NONE, 1.0, seed = 9, godMode = true)
        repeat(60) {
            val a = it * 0.1047f
            val m = e.spawnMob(MobShape.ELLIPSE, 0.5f + cos(a) * (0.06f + (it % 4) * 0.035f), e.towerY - 0.18f + sin(a) * (0.05f + (it % 4) * 0.03f))
            m.hp = 1e15; m.shield = 0.0
        }
        var best = 0
        repeat(240) {
            for (o in e.mobs) o.alive = true
            e.step()
            val distinct = e.fx.filter { it.kind == FxKind.BEAM }.map { it.x2 to it.y2 }.toSet().size
            if (distinct > best) best = distinct
        }
        assertTrue("distinct Instant Ember targets with 49 extras: " + best, best >= 50)
    }
}
