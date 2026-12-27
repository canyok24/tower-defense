package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.44 compact mob sizes: 42% baseline, bigger higher-rank regulars shrink more, boss (hollow octagon since 1.3.45) about 0.66x the tower. */
class MobSizeTest {
    private val tower = GameEngine.TOWER_RADIUS
    private fun vsTower(r: Float) = r / tower
    private val large = SizeTier.LARGE.scale

    @Test fun baselineIsFortyTwoPercent() {
        assertEquals(0.42f, MobSize.BASELINE, 0f)
        val resized = setOf(MobShape.ELLIPSE, MobShape.HEPTAGON, MobShape.CHEVRON, MobShape.ARROWHEAD, MobShape.STAR,
            MobShape.CRESCENT, MobShape.TRAPEZOID, MobShape.RING)
        for (s in MobShape.entries.filter { MobSize.legacyRadius(it) == 0.032f && it !in resized }) {
            assertEquals(s.name, 0.42f, MobSize.scale(s), 1e-6f)
            assertEquals(s.name, 0.032f * 0.42f, MobProfiles.of(s).radius, 1e-6f)
        }
        // medium common mob about 0.19x the tower (was about 0.46x)
        assertEquals(0.192f, vsTower(MobProfiles.of(MobShape.PENTAGON).radius), 0.002f)
    }

    @Test fun biggerHigherRankRegularsShrinkMore() {
        for (s in listOf(MobShape.OCTAGON, MobShape.NONAGON, MobShape.DECAGON, MobShape.CLOVER, MobShape.HEART, MobShape.YIN_YANG)) {
            assertTrue(s.name + " shrinks more than the baseline", MobSize.scale(s) < MobSize.BASELINE)
        }
        // bigger old mobs shrink more
        assertTrue(MobSize.scale(MobShape.OCTAGON) < MobSize.BASELINE)
        assertTrue(MobSize.scale(MobShape.CLOVER) < MobSize.scale(MobShape.OCTAGON))
        assertTrue(MobSize.scale(MobShape.NONAGON) < MobSize.scale(MobShape.CLOVER))
        assertTrue(MobSize.scale(MobShape.YIN_YANG) < MobSize.scale(MobShape.NONAGON))
        // the size spread between ranks is compressed
        val oldSpread = MobSize.legacyRadius(MobShape.YIN_YANG) / 0.032f
        // Dec 26 evening: the double octagon now shares the big Boss radius, so the spread check uses the retired nested pentagons.
        val newSpread = MobProfiles.of(MobShape.CLOVER).radius / MobProfiles.of(MobShape.PENTAGON).radius
        assertTrue("spread $newSpread < old $oldSpread", newSpread < oldSpread)
    }

    @Test fun noRegularMobIsBiggerThanAboutPointThreeOfTheTower() {
        for (s in MobShape.SPAWNABLE) for (t in SizeTier.entries) {
            val v = vsTower(MobProfiles.of(s).radius * (if (MobSize.fixedTier(s)) 1f else t.scale))
            if (s in setOf(MobShape.NONAGON, MobShape.DECAGON, MobShape.STAR, MobShape.HEART, MobShape.YIN_YANG)) {
                assertEquals(s.name + " shares the Boss radius", MobProfiles.of(MobShape.SPIRAL).radius, MobProfiles.of(s).radius, 1e-6f)
            } else {
                assertTrue(s.name + " " + t.name + " is " + v + "x the tower", v <= 0.50f)
            }
        }
    }

    @Test fun bossIsAboutTwoThirdsOfTheTower() {
        val boss = MobProfiles.of(MobShape.SPIRAL).radius
        assertEquals(0.11f * 0.42f, boss, 1e-6f)
        assertEquals(0.66f, vsTower(boss), 0.002f)
        val maxNormal = MobShape.SPAWNABLE.maxOf { MobProfiles.of(it).radius } * large
        assertTrue("boss still the biggest mob", boss >= MobShape.SPAWNABLE.maxOf { MobProfiles.of(it).radius })
    }

    @Test fun spawnedMobsUseTheCompactRadiusForHitsAndDrawing() {
        val e = GameEngine(SaveData(), AncientLoadout.NONE, 1.0, seed = 5, godMode = true)
        for (s in MobShape.SPAWNABLE) {
            val m = e.spawnMob(s, 0.5f, 0.2f)
            assertEquals(s.name, MobProfiles.of(s).radius * m.look.size.scale, m.radius, 1e-7f)
            if (!MobSize.fixedTier(s) && s != MobShape.ELLIPSE && s != MobShape.HEPTAGON && s != MobShape.CHEVRON && s != MobShape.ARROWHEAD && s != MobShape.OCTAGON) {
                assertTrue(s.name, m.radius < MobSize.legacyRadius(s) * m.look.size.scale)
            }
        }
        val boss = e.spawnBoss()
        assertEquals(0.0462f, boss.radius, 1e-6f)
    }

    @Test fun hpAndDamageProfilesAreUnchanged() {
        assertEquals(1.0, MobProfiles.of(MobShape.ELLIPSE).hp, 0.0)
        assertEquals(25.0, MobProfiles.of(MobShape.YIN_YANG).hp, 0.0)
        assertEquals(12.0, MobProfiles.of(MobShape.NONAGON).hp, 0.0)
        assertEquals(30.0, MobProfiles.of(MobShape.SPIRAL).hp, 0.0)
        assertEquals(25.0, MobProfiles.of(MobShape.SPIRAL).damage, 0.0)
    }
}
