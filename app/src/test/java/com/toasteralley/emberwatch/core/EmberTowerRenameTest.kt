package com.toasteralley.emberwatch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** "Ember Boost" was renamed "Ember Tower" everywhere; only saved enum keys keep their old spelling. */
class EmberTowerRenameTest {

    private fun sourceRoots() = listOf("src/main", "src/debug", "app/src/main", "app/src/debug").map { File(it) }.filter { it.isDirectory }

    @Test fun noEmberBoostTextRemainsInAppSource() {
        val roots = sourceRoots()
        assertTrue("app source roots found", roots.isNotEmpty())
        val old = Regex("ember[ _-]?boost", RegexOption.IGNORE_CASE)
        val offenders = mutableListOf<String>()
        var scanned = 0
        for (root in roots) for (f in root.walkTopDown()) {
            if (!f.isFile || f.extension !in setOf("kt", "java", "xml")) continue
            scanned++
            f.readLines().forEachIndexed { i, line ->
                // ULT_EMBER_BOOST is the saved Crucible Boon ban / run-snapshot key and is deliberately unchanged.
                val cleaned = line.replace("ULT_EMBER_BOOST", "")
                if (old.containsMatchIn(cleaned)) offenders += "${f.path}:${i + 1}: ${line.trim()}"
            }
        }
        assertTrue("scanned app source files", scanned > 20)
        assertEquals("old Ember Boost wording remains:\n" + offenders.joinToString("\n"), 0, offenders.size)
    }

    @Test fun displayNamesAreEmberTowerAndSaveKeysAreUnchanged() {
        assertEquals("Ember Tower", Ultimate.GOLDEN_TOWER.label)
        assertEquals("Ember Tower+", Ultimate.GOLDEN_TOWER.plusLabel)
        assertEquals("Ember Tower", DamageKind.GOLDEN_TOWER.label)
        assertEquals("GOLDEN_TOWER", Ultimate.GOLDEN_TOWER.name)
        assertEquals("Ember Tower Boon", CrucibleBoon.ULT_EMBER_BOOST.label)
        assertEquals("ULT_EMBER_BOOST", CrucibleBoon.ULT_EMBER_BOOST.name)
        assertFalse(Ultimate.entries.any { it.label.contains("Boost", ignoreCase = true) || it.plusLabel.contains("Boost", ignoreCase = true) })
    }

    @Test fun savedBoonKeyStillRestoresTheEmberTowerBoon() {
        val s = SaveData()
        val run = CrucibleBoonRun(s)
        run.restore("v1|0|400|3|0||ULT_EMBER_BOOST|200")
        val fx = CrucibleBoons.effects(run, s)
        assertEquals(CrucibleBoons.EMBER_TOWER_DURATION, fx.emberTowerDurationMult, 1e-9)
        assertEquals(CrucibleBoons.EMBER_TOWER_BONUS, fx.emberTowerBonusMult, 1e-9)
    }
}
