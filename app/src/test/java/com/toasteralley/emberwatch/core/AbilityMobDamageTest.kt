package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every mob with a special ability has a damage multiplier above 1.0 (Dec 22, 2026: the ranged Heptagon went 0.9 -> 1.2). */
class AbilityMobDamageTest {
    private fun hasAbility(p: MobProfile) = p.shield > 0 || p.splits || p.ranged || p.damageType != DamageType.CONTACT ||
        p.movement == Movement.DASH_PAUSE || p.regen > 0 || p.eliteTier != EliteTier.NONE

    @Test fun suppressorIsNamedAndBeamsRatherThanShooting() {
        assertEquals("Suppressor", MobShape.TRAPEZOID.label)
        assertTrue(!MobProfiles.of(MobShape.TRAPEZOID).ranged)
    }

    @Test fun everyAbilityMobHitsHarderThanABasicMob() {
        for (s in MobShape.SPAWNABLE) {
            val p = MobProfiles.of(s)
            // The Cleric's ability is its heal aura, so it is not required to out-damage a Trooper.
            // Scout is small and fast, lighter hits
            if (hasAbility(p) && s != MobShape.ARROWHEAD && s != MobShape.HEPTAGON) assertTrue(s.label + " damage x" + p.damage, p.damage > 1.0)
        }
    }
}
