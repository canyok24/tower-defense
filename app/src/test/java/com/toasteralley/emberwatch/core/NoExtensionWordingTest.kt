package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.ui.NavTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The game has no "extension": Research Bay lines are named "<Upgrade> Research"
 * (for example "Emberforge Research"). No player-facing text may say "extension".
 */
class NoExtensionWordingTest {

    /** "<Upgrade> Research"; Hull Integrity's line is "Hull Integrity Research Bay" because the Shield lab is already "Hull Integrity Research". */
    private fun researchLabel(u: Upgrade) =
        if (u == Upgrade.HULL_INTEGRITY) "Hull Integrity Research Bay" else "${u.label} Research"

    private val banned = Regex("extension", RegexOption.IGNORE_CASE)

    private fun assertClean(where: String, text: String?) {
        if (text.isNullOrEmpty()) return
        assertFalse("$where says \"extension\": $text", banned.containsMatchIn(text))
    }

    @Test fun researchBayLinesUseResearchNaming() {
        assertEquals("Emberforge Research", ResearchProject.EMBERFORGE_EXT.label)
        for (u in Upgrade.entries) {
            val p = WorkshopLabs.project(u) ?: continue
            assertEquals("${u.name} Research Bay line label", researchLabel(u), p.label)
        }
        for (p in ResearchProject.entries.filter { it.isWorkshopLine }) {
            assertTrue("${p.name} label uses Research naming: ${p.label}", p.label.endsWith(" Research") || p.label.endsWith(" Research Bay"))
        }
    }

    @Test fun saveKeysOfResearchLinesAreUnchanged() {
        // Enum names are save keys; the display rename must not touch them.
        assertEquals("ENEMY_DEGRADE_EXT", ResearchProject.D_WAVE_EXT.saveKey)
        for (p in ResearchProject.entries.filter { it.isWorkshopLine && it != ResearchProject.D_WAVE_EXT }) {
            assertEquals(p.name, p.saveKey)
            assertTrue("${p.name} keeps its _EXT save key", p.saveKey.endsWith("_EXT"))
        }
        assertEquals("EMBERFORGE_EXT", ResearchProject.EMBERFORGE_EXT.saveKey)
    }

    @Test fun noExtensionWordingInUserVisibleText() {
        for (u in Upgrade.entries) {
            assertClean("Upgrade.${u.name}.label", u.label)
            assertClean("Upgrade.${u.name}.description", u.description)
            for (l in listOf(0, 1, u.maxLevel)) {
                assertClean("Upgrade.${u.name}.format($l)", u.format(l))
                assertClean("Upgrade.${u.name}.formatEnhanced($l)", u.formatEnhanced(l, 2.0))
            }
        }
        val labels = ResearchProject.entries.filter { !it.isRetired }.map { it.label }
        assertEquals("Research Bay line labels are unique", labels.size, labels.toSet().size)
        for (p in ResearchProject.entries) {
            assertClean("Research.${p.name}.label", p.label)
            assertClean("Research.${p.name}.description", p.description)
            assertClean("Research.${p.name}.shortName", p.shortName)
            assertClean("Research.${p.name}.formatEnhanced(0)", p.formatEnhanced(0, 1.0))
            assertClean("Research.${p.name}.formatEnhanced(max)", p.formatEnhanced(p.maxLevel.coerceAtLeast(1), 2.0))
        }
        for (k in DamageKind.entries) assertClean("DamageKind.${k.name}", k.label)
        for (k in EmberSpend.entries) assertClean("EmberSpend.${k.name}", k.label)
        for (k in EmberSource.entries) assertClean("EmberSource.${k.name}", k.label)
        for (k in DiamondPerk.entries) {
            assertClean("DiamondPerk.${k.name}.label", k.label)
            assertClean("DiamondPerk.${k.name}.description", k.description)
        }
        for (k in Mastery.entries) {
            assertClean("Mastery.${k.name}.label", k.label)
            assertClean("Mastery.${k.name}.description", k.description)
        }
        for (k in Ultimate.entries) {
            assertClean("Ultimate.${k.name}.label", k.label)
            assertClean("Ultimate.${k.name}.description", k.description)
            assertClean("Ultimate.${k.name}.plusLabel", k.plusLabel)
            assertClean("Ultimate.${k.name}.plusDescription", k.plusDescription)
            for (s in k.stats) {
                assertClean("Ultimate.${k.name}.stat ${s.label}", s.label)
                assertClean("Ultimate.${k.name}.stat unit ${s.label}", s.unit)
            }
        }
        for (k in GameAchievement.entries) assertClean("GameAchievement.${k.name}", k.label)
        for (k in MobShape.entries) assertClean("MobShape.${k.name}.label", k.label)
        for (k in WorkshopTab.entries) assertClean("WorkshopTab.${k.name}", k.label)
        for (k in ResearchTab.entries) assertClean("ResearchTab.${k.name}", k.label)
        for (k in ResearchCategory.entries) assertClean("ResearchCategory.${k.name}", k.label)
        for (k in NavTab.entries) {
            assertClean("NavTab.${k.name}.label", k.label)
            assertClean("NavTab.${k.name}.description", k.description)
        }
        for (k in EmberforgeUpgrade.entries) {
            assertClean("EmberforgeUpgrade.${k.name}.label", k.label)
            assertClean("EmberforgeUpgrade.${k.name}.description", k.description)
        }

        val run = RunStats()
        val life = LifetimeStats()
        for (k in DamageKind.entries) {
            run.damageByKind[k.ordinal] = 10.0
            life.damageByKind[k.ordinal] = 10.0
        }
        run.shotsAttempted = 10
        life.shotsAttempted = 10
        val ctx = StatsContext(bestWave = 80, enhancementLevel = 10, inProgress = true)
        for (sec in StatsReport.run(run, life, ctx) + StatsReport.lifetime(life, ctx)) {
            assertClean("stats section ${sec.title}", sec.title)
            for (row in sec.rows) {
                assertClean("stats ${sec.title} / ${row.label}", row.label)
                assertClean("stats value ${sec.title} / ${row.label}", row.value)
            }
        }

        val resRoots = listOf(File("src/main/res"), File("app/src/main/res"))
        val res = resRoots.firstOrNull { it.isDirectory }
        assertTrue("strings.xml resource directory not found", res != null)
        res!!.walkTopDown().filter { it.isFile && it.extension == "xml" }.forEach { f ->
            Regex(">([^<]+)<").findAll(f.readText()).forEach { m ->
                assertClean("xml ${f.name}: ${m.groupValues[1]}", m.groupValues[1].trim())
            }
        }
    }

    /** Source scan: string literals shown by the app (main + debug sources), comments excluded. */
    @Test fun noExtensionWordingInAppStringLiterals() {
        val roots = listOf("src/main", "src/debug", "app/src/main", "app/src/debug").map { File(it) }.filter { it.isDirectory }
        assertTrue("app sources not found", roots.isNotEmpty())
        val literal = Regex(""""((?:\\.|[^"\\\n])*)""")
        var scanned = 0
        for (root in roots) {
            root.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.forEach { f ->
                scanned++
                val text = f.readText()
                    .replace(Regex("/\\*[\\s\\S]*?\\*/"), "")
                    .lines().joinToString("\n") { it.replace(Regex("(?<!:)//.*$"), "") }
                literal.findAll(text).forEach { m -> assertClean("${f.path}", m.groupValues[1]) }
            }
        }
        assertTrue("scanned source files", scanned > 0)
    }
}
