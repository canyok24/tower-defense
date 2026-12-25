package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.CinderRune
import com.toasteralley.emberwatch.core.CinderRunes
import com.toasteralley.emberwatch.core.RuneRarity
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.CinderRunesActivity
import com.toasteralley.emberwatch.ui.RevealTap
import com.toasteralley.emberwatch.ui.RuneCardPalette
import com.toasteralley.emberwatch.ui.RuneCardView
import com.toasteralley.emberwatch.ui.RuneRevealOverlay
import com.toasteralley.emberwatch.ui.RuneRevealSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.io.File

/** Cinder Runes forged cards and the AFK Arena-style draw reveal (1x / 10x, tap-to-skip). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class CinderRuneRevealTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData().apply { gems = 10_000 }) }

    private fun walk(v: View, out: MutableList<View> = mutableListOf()): List<View> {
        out += v
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out)
        return out
    }

    private fun launch(): CinderRunesActivity = Robolectric.buildActivity(CinderRunesActivity::class.java).setup().get()
    private fun overlay(a: CinderRunesActivity): RuneRevealOverlay =
        a.findViewById<View>(android.R.id.content).findViewWithTag("runeRevealOverlay")

    // ------------------------------------------------------------ NEW / RANK UP
    @Test fun newAndRankUpDetection() {
        val might = CinderRune.MIGHT
        val cadence = CinderRune.CADENCE
        // Might unowned -> NEW; Cadence at 2 copies -> 3 copies reaches Rank 2 -> RANK UP!
        val cards = RuneRevealSession.classify(mapOf(cadence.id to 2), listOf(might, cadence))
        assertTrue(cards[0].isNew); assertFalse(cards[0].rankUp); assertEquals("NEW", cards[0].badge)
        assertEquals(1, cards[0].rankAfter)
        assertFalse(cards[1].isNew); assertTrue(cards[1].rankUp); assertEquals("RANK UP!", cards[1].badge)
        assertEquals(2, cards[1].rankAfter)
    }

    @Test fun duplicateInOneTenDrawUsesRunningCopies() {
        val might = CinderRune.MIGHT
        // 0 -> 1 (NEW), 1 -> 2 (no rank change), 2 -> 3 (Rank 2, RANK UP!)
        val cards = RuneRevealSession.classify(emptyMap(), listOf(might, might, might))
        assertEquals("NEW", cards[0].badge)
        assertEquals(null, cards[1].badge)
        assertEquals("RANK UP!", cards[2].badge)
        assertEquals(listOf(1, 2, 3), cards.map { it.copiesAfter })
    }

    @Test fun ownedCopyWithoutRankChangeHasNoBadge() {
        val cards = RuneRevealSession.classify(mapOf(CinderRune.IRON.id to 1), listOf(CinderRune.IRON))
        assertEquals(null, cards[0].badge)
        assertEquals("2/3", cards[0].progressText)
    }

    @Test fun tenDrawGridIsTwoThreeThreeTwo() {
        assertEquals(listOf(1), RuneRevealSession.rowLayout(1))
        assertEquals(listOf(2, 3, 3, 2), RuneRevealSession.rowLayout(10))
    }

    // ------------------------------------------------------------ state machine
    @Test fun singleDrawRevealSkipThenClose() {
        val s = RuneRevealSession()
        s.open(RuneRevealSession.classify(emptyMap(), listOf(CinderRune.MIGHT)), 1)
        assertTrue(s.isRevealing); assertFalse(s.showsActions)
        assertEquals(RevealTap.SKIPPED_TO_REVEALED, s.tap(outsideGridAndButtons = true))
        assertTrue("skip never closes", s.isOpen)
        assertTrue(s.isRevealed); assertTrue(s.showsActions); assertTrue(s.isCardRevealed(0))
        assertEquals(RevealTap.IGNORED, s.tap(outsideGridAndButtons = false))
        assertTrue(s.isOpen)
        assertEquals(RevealTap.DISMISSED, s.tap(outsideGridAndButtons = true))
        assertFalse(s.isOpen)
    }

    @Test fun tenDrawStaggeredRevealAndContinue() {
        val s = RuneRevealSession()
        val drawn = List(10) { CinderRune.entries[it] }
        s.open(RuneRevealSession.classify(emptyMap(), drawn), 10)
        assertEquals(10, s.drawCount)
        repeat(4) { s.cardRevealed() }
        assertTrue(s.isRevealing)
        assertTrue(s.isCardRevealed(3)); assertFalse(s.isCardRevealed(4))
        // Skip mid-stagger: all revealed, still open.
        assertEquals(RevealTap.SKIPPED_TO_REVEALED, s.tap(outsideGridAndButtons = false))
        assertTrue(s.isOpen)
        for (i in 0 until 10) assertTrue(s.isCardRevealed(i))
        assertTrue(s.continuePressed())
        assertFalse(s.isOpen)
    }

    @Test fun tenDrawFinishesOnItsOwn() {
        val s = RuneRevealSession()
        s.open(RuneRevealSession.classify(emptyMap(), List(10) { CinderRune.entries[it] }), 10)
        repeat(9) { s.cardRevealed() }
        assertTrue(s.isRevealing)
        s.cardRevealed()
        assertTrue(s.isRevealed)
    }

    // ------------------------------------------------------------ activity wiring
    @Test fun loadoutAndCollectionUseForgedCards() {
        val a = launch()
        val all = walk(a.findViewById(android.R.id.content))
        val runeTiles = all.filter { (it.tag as? String)?.startsWith("rune:") == true }
        assertEquals(32, runeTiles.size)
        assertTrue(runeTiles.all { it is RuneCardView })
        val slots = all.filter { (it.tag as? String)?.startsWith("runeSlot") == true }
        assertTrue(slots.isNotEmpty() && slots.all { it is RuneCardView })
        // Tap still shows the compact one-line effect.
        runeTiles.first().performClick()
        val tip = a.findViewById<View>(android.R.id.content).findViewWithTag<TextView>("runeTooltip")
        assertTrue(tip.text.toString().contains("·"))
    }

    @Test fun drawOneOpensRevealAndTapSkipsThenCloses() {
        val a = launch()
        val o = overlay(a)
        assertEquals(View.GONE, o.visibility)
        a.findViewById<View>(android.R.id.content).findViewWithTag<View>("runeDraw1").performClick()
        assertEquals(View.VISIBLE, o.visibility)
        assertTrue(o.session.isRevealing)
        assertEquals(1, o.session.cards.size)
        val actions = o.findViewWithTag<View>("runeRevealActions")
        assertEquals(View.INVISIBLE, actions.visibility)
        assertEquals(RevealTap.SKIPPED_TO_REVEALED, o.handleTap(outside = true))
        assertEquals(View.VISIBLE, o.visibility)
        assertEquals(View.VISIBLE, actions.visibility)
        val card = o.findViewWithTag<RuneCardView>("runeRevealCard0")
        assertNotNull(card)
        assertFalse("card snapped face-up", ReflectionHelpers.getField<Boolean>(card, "faceDown"))
        assertEquals(RevealTap.DISMISSED, o.handleTap(outside = true))
        assertEquals(View.GONE, o.visibility)
    }

    @Test fun drawTenShowsTenCardsInFourRows() {
        val a = launch()
        a.findViewById<View>(android.R.id.content).findViewWithTag<View>("runeDraw10").performClick()
        val o = overlay(a)
        assertEquals(View.VISIBLE, o.visibility)
        assertEquals(10, o.session.cards.size)
        for (i in 0 until 10) assertNotNull(o.findViewWithTag<View>("runeRevealCard" + i))
        val grid = o.findViewWithTag<ViewGroup>("runeRevealGrid")
        assertEquals(4, grid.childCount)
        assertEquals(listOf(2, 3, 3, 2), (0 until grid.childCount).map { (grid.getChildAt(it) as ViewGroup).childCount })
        // Back while revealing skips, back again closes.
        assertTrue(o.onBack()); assertTrue(o.session.isRevealed); assertEquals(View.VISIBLE, o.visibility)
        assertTrue(o.onBack()); assertEquals(View.GONE, o.visibility)
    }

    @Test fun drawAgainRepeatsTheSameDraw() {
        val a = launch()
        a.findViewById<View>(android.R.id.content).findViewWithTag<View>("runeDraw10").performClick()
        val o = overlay(a)
        o.handleTap(outside = false)
        val gemsBefore = EmberwatchApp.instance.save.gems
        o.findViewWithTag<View>("runeRevealDrawAgain").performClick()
        assertEquals(gemsBefore - CinderRunes.DRAW10_COST, EmberwatchApp.instance.save.gems)
        assertEquals(View.VISIBLE, o.visibility)
        assertTrue(o.session.isRevealing)
    }

    // ------------------------------------------------------------ palette and wording
    private fun channels(c: Int) = Triple((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)

    @Test fun noBlueOrPurpleInRuneCardPalette() {
        for (c in RuneCardPalette.all + RuneRevealOverlay.SCRIM) {
            val (r, g, b) = channels(c)
            assertTrue("blue channel too strong: " + Integer.toHexString(c), b <= maxOf(r, g))
        }
        assertEquals(0xFF000000.toInt(), RuneCardPalette.OBSIDIAN)
        assertEquals(0xFFB9AD96.toInt(), RuneCardPalette.border(RuneRarity.COMMON))
        assertEquals(0xFFE3C77A.toInt(), RuneCardPalette.border(RuneRarity.RARE))
        assertEquals(0xFFFF7A1A.toInt(), RuneCardPalette.border(RuneRarity.EPIC))
    }

    @Test fun newRuneFilesAvoidBannedWords() {
        val roots = listOf("src/main/java/com/toasteralley/emberwatch/ui", "app/src/main/java/com/toasteralley/emberwatch/ui")
        val dir = roots.map { File(it) }.first { it.isDirectory }
        val files = listOf("CinderRunesActivity.kt", "RuneReveal.kt", "RuneCardView.kt", "RuneRevealOverlay.kt").map { File(dir, it) }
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
                val (r, g, b) = channels(c)
                assertTrue(f.name + " colour " + m.value + " leans blue", b <= maxOf(r, g))
            }
        }
    }
}
