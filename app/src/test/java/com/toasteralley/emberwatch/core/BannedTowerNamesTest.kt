package com.toasteralley.emberwatch.core

import com.toasteralley.emberwatch.ui.NavTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * User-visible text must never reuse The Tower's retired names: Multishot, Light Speed,
 * Rapid Fire, Bounce Shot, or Rend / Rend Armor.
 */
class BannedTowerNamesTest {

    private val banned = listOf(
        Regex("multi-?\\s*shot", RegexOption.IGNORE_CASE),
        Regex("light\\s+speed", RegexOption.IGNORE_CASE),
        Regex("rapid\\s+fire", RegexOption.IGNORE_CASE),
        Regex("bounce\\s+shot", RegexOption.IGNORE_CASE),
        Regex("\\brend\\b", RegexOption.IGNORE_CASE),
    )

    private fun assertClean(where: String, text: String?) {
        if (text.isNullOrEmpty()) return
        for (re in banned) {
            assertFalse("$where contains banned term /${re.pattern}/ in: $text", re.containsMatchIn(text))
        }
    }

    @Test fun noBannedTheTowerNamesInUserVisibleText() {
        for (u in Upgrade.entries) {
            assertClean("Upgrade.${u.name}.label", u.label)
            assertClean("Upgrade.${u.name}.description", u.description)
            for (l in listOf(0, 1, u.maxLevel)) {
                assertClean("Upgrade.${u.name}.format($l)", u.format(l))
                assertClean("Upgrade.${u.name}.formatEnhanced($l)", u.formatEnhanced(l, 2.0))
            }
        }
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

        val resRoots = listOf(
            File("src/main/res"),
            File("app/src/main/res"),
            File("/workspace/emberwatch/app/src/main/res"),
        )
        val res = resRoots.firstOrNull { it.isDirectory }
        assertTrue("strings.xml resource directory not found from ${resRoots}", res != null)
        res!!.walkTopDown().filter { it.isFile && it.extension == "xml" }.forEach { f ->
            Regex(">([^<]+)<").findAll(f.readText()).forEach { m ->
                assertClean("xml ${f.name}: ${m.groupValues[1]}", m.groupValues[1].trim())
            }
        }

        val listed = ResearchProject.entries.filter { !it.isRetired }
        val shred = listed.filter { it.label.contains("Shred Armor", ignoreCase = true) }
        assertEquals("Research Bay must show exactly one Shred Armor tile", 1, shred.size)
        assertEquals(ResearchProject.SHRED_ARMOR_EXT, shred.single())
        assertFalse("no Rend tile in the Bay", listed.any { Regex("\\brend\\b", RegexOption.IGNORE_CASE).containsMatchIn(it.label + " " + it.shortName) })
        assertEquals(ResearchProject.LIGHT_SPEED_SHOTS.label, "Instant Ember")
        assertEquals(ResearchProject.LIGHT_SPEED_SHOTS.shortName, "Instant")
        assertEquals(ResearchProject.RESEARCH_SPEED.label, "Mind of the Flame")
        assertEquals(ResearchProject.RESEARCH_SPEED.shortName, "Mind")
        assertEquals("save key unchanged", "RESEARCH_SPEED", ResearchProject.RESEARCH_SPEED.name)
        for (u in Upgrade.entries.filter { it.retired }) {
            val p = WorkshopLabs.project(u)
            assertTrue("${u.name} research is hidden from the Bay", p.isRetired)
            assertFalse("${p.label} still listed", p in listed)
        }
    }
}
