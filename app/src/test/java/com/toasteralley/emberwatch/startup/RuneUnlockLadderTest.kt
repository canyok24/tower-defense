package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.Rune
import com.toasteralley.emberwatch.core.Runes
import com.toasteralley.emberwatch.core.RuneRarity
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.ui.RunesActivity
import com.toasteralley.emberwatch.ui.RuneCardPalette
import com.toasteralley.emberwatch.ui.RuneCardView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import java.io.File
import kotlin.random.Random

/** Rune stage unlock ladder (Stages 1-10), Stage 14 presets, preset auto-save, slot-tap unequip and card flip. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class RuneUnlockLadderTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { diamonds = 10_000 }) }

    private fun reachStage(save: SaveData, stage: Int) { for (n in 1 until stage) save.stageBestWave[n] = 1_000 }

    private fun names(stage: Int) = Rune.entries.filter { it.unlockStage == stage }.map { it.runeName }.toSet()

    private fun walk(v: View, out: MutableList<View> = mutableListOf()): List<View> {
        out += v
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out)
        return out
    }

    private fun launch(): RunesActivity = Robolectric.buildActivity(RunesActivity::class.java).setup().get()
    private fun view(a: RunesActivity, tag: String): View = a.findViewById<View>(android.R.id.content).findViewWithTag(tag)
    private fun card(a: RunesActivity, tag: String) = view(a, tag) as RuneCardView
    private fun tip(a: RunesActivity) = view(a, "runeTooltip") as TextView
    private fun settleFlip() = ShadowLooper.idleMainLooper(1_000)

    // ------------------------------------------------------------ ladder
    @Test fun ladderCoversAll32RunesAcrossStages1To10() {
        assertEquals(32, Rune.entries.size)
        assertTrue(Rune.entries.all { it.unlockStage in 1..10 })
        assertEquals(12, Rune.entries.count { it.rarity == RuneRarity.COMMON })
        assertEquals(9, Rune.entries.count { it.rarity == RuneRarity.RARE })
        assertEquals(11, Rune.entries.count { it.rarity == RuneRarity.EPIC })
        assertEquals(setOf("Rune of Might", "Rune of Iron", "Rune of Cadence", "Rune of Embers"), names(1))
        assertEquals(setOf("Rune of Mending", "Rune of Aegis", "Rune of Bastion", "Rune of Tribute"), names(2))
        assertEquals(setOf("Rune of Precision", "Rune of Sight", "Rune of Mire", "Rune of Swarm"), names(3))
        assertEquals(setOf("Rune of Fortune", "Rune of Spoils", "Rune of First Surge"), names(4))
        assertEquals(setOf("Rune of the Rift", "Rune of Orbit", "Rune of Sundering"), names(5))
        assertEquals(setOf("Rune of Rekindling", "Rune of Cindertrap", "Rune of Essence", "Rune of Incineration", "Rune of Chains"), names(6))
        assertEquals(setOf("Rune of Overheat", "Rune of the Ward"), names(7))
        assertEquals(setOf("Rune of Tempo", "Rune of Vengeance"), names(8))
        assertEquals(setOf("Rune of Cataclysm", "Rune of Hellfire"), names(9))
        assertEquals(setOf("Rune of the Phoenix", "Rune of Apex Spark", "Rune of Conflagration"), names(10))
        // Commons by Stage 3, Rares across 4-6, Epics across 6-10.
        assertTrue(Rune.entries.filter { it.rarity == RuneRarity.COMMON }.all { it.unlockStage in 1..3 })
        assertTrue(Rune.entries.filter { it.rarity == RuneRarity.RARE }.all { it.unlockStage in 4..6 })
        assertTrue(Rune.entries.filter { it.rarity == RuneRarity.EPIC }.all { it.unlockStage in 6..10 })
        assertEquals(8, Rune.entries.count { it.unlockStage <= 2 })
    }

    @Test fun highestStageReachedFollowsStageUnlocksBeyondReleasedStages() {
        val save = SaveData()
        assertEquals(1, Runes.highestStageReached(save))
        for (stage in 2..16) {
            reachStage(save, stage)
            assertEquals(stage, Runes.highestStageReached(save))
        }
        val released = SaveData().also { reachStage(it, 4) }
        assertEquals(Stages.highestUnlocked(released), Runes.highestStageReached(released))
    }

    @Test fun ownedCopiesFromOlderSavesStayUnlocked() {
        val save = SaveData()
        assertFalse(Runes.isRuneUnlocked(Rune.PHOENIX, save))
        save.runeCopies[Rune.PHOENIX.id] = 2
        assertTrue(Runes.isRuneUnlocked(Rune.PHOENIX, save))
        assertTrue(Rune.PHOENIX in Runes.drawPool(save))
    }

    // ------------------------------------------------------------ draws
    @Test fun stageOneDrawsOnlyYieldStageOneRunes() {
        val save = SaveData().apply { diamonds = 1_000_000 }
        val stageOne = Rune.entries.filter { it.unlockStage == 1 }.toSet()
        val rng = Random(11)
        val seen = HashSet<Rune>()
        repeat(25) {
            val ok = Runes.draw(save, 10, rng) as Runes.DrawResult.Ok
            assertEquals(10, ok.drawn.size)
            seen += ok.drawn
        }
        assertEquals(stageOne, seen)
        assertTrue(save.runeCopies.keys.all { Rune.byId(it)!! in stageOne })
    }

    @Test fun stageFourIncludesStageFourRaresAndStageTenUnlocksAll() {
        val s4 = SaveData().also { reachStage(it, 4) }
        val pool4 = Runes.drawPool(s4)
        assertEquals(15, pool4.size)
        assertTrue(pool4.all { it.unlockStage <= 4 })
        assertTrue(listOf(Rune.FORTUNE, Rune.SPOILS, Rune.FIRST_SURGE).all { it in pool4 })
        val seen = HashSet<Rune>()
        val rng = Random(5)
        repeat(5000) { seen += Runes.rollOne(s4, rng)!! }
        assertTrue(seen.any { it.rarity == RuneRarity.RARE })
        assertTrue(seen.none { it.rarity == RuneRarity.EPIC })

        val s10 = SaveData().also { reachStage(it, 10) }
        assertEquals(32, Runes.drawPool(s10).size)
        assertEquals(32, Runes.unlockedRunes(s10).size)
        assertNull(Runes.nextRuneUnlockStage(s10))
        for (stage in 1..10) {
            val s = SaveData().also { reachStage(it, stage) }
            assertEquals(Rune.entries.count { it.unlockStage <= stage }, Runes.unlockedRunes(s).size)
        }
    }

    @Test fun maxedUnlockedRunesReportTheNextUnlockStage() {
        val save = SaveData().apply { diamonds = 1_000 }
        for (r in Rune.entries.filter { it.unlockStage == 1 }) save.runeCopies[r.id] = 80
        assertTrue(Runes.drawPool(save).isEmpty())
        val blocked = Runes.draw(save, 1) as Runes.DrawResult.Blocked
        assertEquals("All unlocked runes are maxed — reach Stage 2 to unlock more", blocked.reason)
        assertEquals(1_000, save.diamonds)
        val blocked10 = Runes.draw(save, 10) as Runes.DrawResult.Blocked
        assertEquals(blocked.reason, blocked10.reason)
        reachStage(save, 2)
        assertTrue(Runes.draw(save, 1) is Runes.DrawResult.Ok)
        // Everything maxed at Stage 10: the old message.
        val all = SaveData().apply { diamonds = 1_000; reachStage(this, 10) }
        for (r in Rune.entries) all.runeCopies[r.id] = 80
        assertEquals("Every Rune is maxed", (Runes.draw(all, 1) as Runes.DrawResult.Blocked).reason)
    }

    // ------------------------------------------------------------ presets
    @Test fun presetsLockedBelowStage14AndOpenAtStage14() {
        assertEquals(14, Runes.PRESETS_UNLOCK_STAGE)
        for (stage in 1..13) {
            val s = SaveData().also { reachStage(it, stage) }
            assertFalse("stage " + stage, Runes.isPresetsUnlocked(s))
            assertTrue(Runes.isPresetAvailable(s, 0))
            assertFalse(Runes.isPresetAvailable(s, 1))
            assertFalse(Runes.isPresetAvailable(s, 2))
        }
        val s14 = SaveData().also { reachStage(it, 14) }
        assertTrue(Runes.isPresetsUnlocked(s14))
        assertTrue(Runes.isPresetAvailable(s14, 2))

        val save = SaveData().also { reachStage(it, 13) }
        save.runeSlotsUnlocked = 16
        save.runeCopies[Rune.MIGHT.id] = 1
        save.runeCopies[Rune.IRON.id] = 1
        Runes.toggleEquip(save, Rune.MIGHT)
        save.runePresets[1] = Rune.IRON.id
        val before = Runes.equipped(save)
        assertFalse(Runes.applyPreset(save, 1))
        assertFalse(Runes.applyPreset(save, 2))
        assertEquals(before, Runes.equipped(save))
        assertEquals(0, Runes.activePreset(save))
        reachStage(save, 14)
        assertTrue(Runes.applyPreset(save, 1))
        assertEquals(listOf(Rune.IRON), Runes.equipped(save))
        assertEquals(1, Runes.activePreset(save))
        assertTrue(Runes.applyPreset(save, 0))
        assertEquals(before, Runes.equipped(save))
    }

    @Test fun equipAndUnequipAutoSaveTheActivePreset() {
        val save = SaveData().also { reachStage(it, 14) }
        save.runeSlotsUnlocked = 16
        for (r in listOf(Rune.MIGHT, Rune.IRON, Rune.EMBERS)) save.runeCopies[r.id] = 1
        Runes.toggleEquip(save, Rune.MIGHT)
        Runes.toggleEquip(save, Rune.IRON)
        assertEquals("might,iron", save.runePresets[0])
        Runes.toggleEquip(save, Rune.IRON)
        assertEquals("might", save.runePresets[0])
        // Switch to Preset 2 and edit: only Preset 2 changes.
        assertTrue(Runes.applyPreset(save, 1))
        assertTrue(Runes.equipped(save).isEmpty())
        Runes.toggleEquip(save, Rune.EMBERS)
        assertEquals("embers", save.runePresets[1])
        assertEquals("might", save.runePresets[0])
        assertTrue(Runes.applyPreset(save, 0))
        assertEquals(listOf(Rune.MIGHT), Runes.equipped(save))
        assertTrue(Runes.applyPreset(save, 1))
        assertEquals(listOf(Rune.EMBERS), Runes.equipped(save))
        // Active preset survives a save round trip.
        val back = SaveStore.fromJson(SaveStore.toJson(save))
        assertEquals(1, back.runeActivePreset)
    }

    @Test fun olderSaveLoadoutSeedsPresetOne() {
        val save = SaveData()
        save.runeCopies[Rune.MIGHT.id] = 1
        save.runeEquipped.add(Rune.MIGHT.id)
        Runes.seedPresets(save)
        assertEquals("might", save.runePresets[0])
    }

    // ------------------------------------------------------------ screen
    @Test fun presetRowHasThreeCleanBoxesAndLockedHint() {
        val a = launch()
        val all = walk(a.findViewById(android.R.id.content))
        assertTrue(all.none { (it.tag as? String)?.startsWith("runePresetSave") == true })
        assertTrue(all.none { it is TextView && it.text.toString().startsWith("Save ") })
        for (i in 0 until 3) {
            val b = view(a, "runePreset" + i) as TextView
            assertEquals("Preset " + (i + 1), b.text.toString())
            assertEquals(1, b.maxLines)
        }
        assertEquals("Presets unlock at Stage 14", (view(a, "runePresetLockHint") as TextView).text.toString())
        // Tapping locked Preset 2 / 3 does nothing.
        view(a, "runePreset1").performClick()
        view(a, "runePreset2").performClick()
        assertEquals(0, EmberwatchApp.instance.save.runeActivePreset)
        // Laid out on one line with the full label visible.
        val root = a.findViewById<View>(android.R.id.content)
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 2400)
        val boxes = (0 until 3).map { view(a, "runePreset" + it) as TextView }
        assertEquals(1, boxes.map { it.top + (it.parent as View).top }.toSet().size)
        for (b in boxes) assertTrue(b.text.toString() + " fits", b.paint.measureText(b.text.toString()) <= b.width - b.paddingLeft - b.paddingRight)
    }

    @Test fun presetsSwitchOnTapOnceStage14IsReached() {
        val save = EmberwatchApp.instance.save
        reachStage(save, 14)
        save.runeCopies[Rune.MIGHT.id] = 1
        save.runeCopies[Rune.IRON.id] = 1
        save.runeEquipped.add(Rune.MIGHT.id)
        save.runePresets.addAll(listOf("might", "iron", ""))
        val a = launch()
        assertNull(a.findViewById<View>(android.R.id.content).findViewWithTag<View>("runePresetLockHint"))
        view(a, "runePreset1").performClick()
        assertEquals(1, save.runeActivePreset)
        assertEquals(listOf(Rune.IRON.id), save.runeEquipped)
        assertEquals(Rune.IRON, card(a, "runeSlot0").rune)
        view(a, "runePreset0").performClick()
        assertEquals(listOf(Rune.MIGHT.id), save.runeEquipped)
    }

    @Test fun lockedCollectionCardsShowStageBadgeAndCannotEquip() {
        val a = launch()
        assertFalse(card(a, "rune:might").locked)
        val phoenix = card(a, "rune:phoenix")
        assertTrue(phoenix.locked)
        assertEquals(10, phoenix.lockStage)
        phoenix.performClick()
        assertTrue(tip(a).text.toString().startsWith("Rune of the Phoenix · Unlocks at Stage 10 · "))
        assertFalse(view(a, "runeEquipToggle").isEnabled)
        card(a, "rune:might").performClick()
        assertFalse(tip(a).text.toString().contains("Unlocks at Stage"))
    }

    @Test fun tappingAnOccupiedLoadoutSlotUnequipsAndAutoSaves() {
        val save = EmberwatchApp.instance.save
        save.runeCopies[Rune.MIGHT.id] = 1
        save.runeCopies[Rune.IRON.id] = 1
        save.runeEquipped.addAll(listOf(Rune.MIGHT.id, Rune.IRON.id))
        val a = launch()
        card(a, "runeSlot0").performClick()
        assertEquals(listOf(Rune.IRON.id), save.runeEquipped)
        assertEquals("iron", save.runePresets[0])
        assertEquals(Rune.IRON, card(a, "runeSlot0").rune)
        // Long-press on a loadout slot keeps the rune equipped and flips it to its info back.
        card(a, "runeSlot0").performLongClick()
        settleFlip()
        assertEquals(listOf(Rune.IRON.id), save.runeEquipped)
        assertTrue(card(a, "runeSlot0").infoBack)
    }

    // ------------------------------------------------------------ flip to the info back
    @Test fun longPressFlipsCardToBackAndTapOrHoldFlipsBack() {
        val save = EmberwatchApp.instance.save
        save.runeCopies[Rune.MIGHT.id] = 3
        val a = launch()
        val might = card(a, "rune:might")
        assertFalse(might.infoBack)
        might.performLongClick()
        settleFlip()
        val flipped = card(a, "rune:might")
        assertTrue(flipped.infoBack)
        assertEquals(listOf("Attack Damage ×1.13"), flipped.backLines)
        assertEquals(1f, flipped.scaleX, 0f)
        // Tap on a flipped card flips it back (and does not change the selection).
        flipped.performClick()
        settleFlip()
        assertFalse(card(a, "rune:might").infoBack)
        // Hold flips, hold again flips back.
        card(a, "rune:might").performLongClick(); settleFlip()
        assertTrue(card(a, "rune:might").infoBack)
        card(a, "rune:might").performLongClick(); settleFlip()
        assertFalse(card(a, "rune:might").infoBack)
        // Locked card back says "Unlocks Stage X".
        card(a, "rune:phoenix").performLongClick(); settleFlip()
        assertTrue(card(a, "rune:phoenix").infoBack)
        assertEquals(10, card(a, "rune:phoenix").lockStage)
    }

    @Test fun briefBackTextForAll32RunesIsConciseAndLive() {
        val expectedRank1 = mapOf(
            Rune.MIGHT to "Attack Damage ×1.05", Rune.CADENCE to "Strike Speed ×1.03",
            Rune.IRON to "Health ×1.05", Rune.MENDING to "Health Regen ×1.05",
            Rune.BASTION to "Emberplate ×1.05", Rune.EMBERS to "Ember Gain ×1.05",
        )
        for (r in Rune.entries) {
            val lines = Runes.briefBack(r, 1)
            assertTrue(r.runeName, lines.isNotEmpty() && lines.size <= 2)
            for (l in lines) {
                assertFalse(l.contains("\n"))
                assertTrue(r.runeName + " back line too long: " + l, l.length <= 24)
                assertTrue(r.runeName + " needs a live value: " + lines, lines.any { l2 -> l2.any { it.isDigit() } })
            }
            expectedRank1[r]?.let { assertEquals(listOf(it), lines) }
            // Live: rank 7 differs from rank 1.
            assertNotEquals(r.runeName, lines, Runes.briefBack(r, 7))
        }
        assertEquals(listOf("Attack Damage ×1.50"), Runes.briefBack(Rune.MIGHT, 7))
        assertEquals(listOf("Health ×1.50"), Runes.briefBack(Rune.IRON, 7))
        assertEquals(listOf("Strike Speed ×1.30"), Runes.briefBack(Rune.CADENCE, 7))
        // Rune Proficiency raises the shown value.
        val proficient = Runes.briefBack(Rune.MIGHT, 7, proficient = true)
        assertEquals(listOf("Attack Damage ×1.63"), proficient)
    }

    // ------------------------------------------------------------ palette and wording
    @Test fun ladderFilesAvoidBluePurpleAndBannedWords() {
        for (c in RuneCardPalette.all) {
            val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
            assertTrue("leans blue: " + Integer.toHexString(c), b <= maxOf(r, g))
        }
        val roots = listOf("src/main/java/com/toasteralley/emberwatch", "app/src/main/java/com/toasteralley/emberwatch")
        val base = roots.map { File(it) }.first { it.isDirectory }
        val files = listOf("ui/RunesActivity.kt", "ui/RuneCardView.kt").map { File(base, it) }
        val banned = listOf("exten" + "sion", "Multi" + "shot", "Light " + "Speed", "Rapid " + "Fire", "Bounce " + "Shot", "Rend")
        for (f in files) {
            assertTrue(f.path, f.isFile)
            val text = f.readText()
            for (w in banned) {
                val hit = if (w == "Rend") Regex("\\bRend\\b").containsMatchIn(text) else text.contains(w, ignoreCase = true)
                assertFalse(f.name + " contains " + w, hit)
            }
            for (m in Regex("0x([0-9A-Fa-f]{8})").findAll(text)) {
                val c = m.groupValues[1].toLong(16).toInt()
                val r = (c shr 16) and 0xFF; val g = (c shr 8) and 0xFF; val b = c and 0xFF
                assertTrue(f.name + " colour " + m.value + " leans blue", b <= maxOf(r, g))
            }
        }
    }
}
