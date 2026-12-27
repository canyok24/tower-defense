package com.toasteralley.emberwatch.startup

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.GameActivity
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

/** 1.3.60: the in-game pause menu shows only the PAUSED title plus Resume, Emberwatch and Abandon Run. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class PauseMenuMinimalTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    private fun walk(v: View, out: MutableList<View> = mutableListOf()): List<View> {
        out += v
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), out)
        return out
    }
    private fun launch(): GameActivity = Robolectric.buildActivity(GameActivity::class.java).setup().get()
    private fun engine(g: GameActivity): GameEngine = ReflectionHelpers.getField(g, "engine")
    private fun panel(g: GameActivity): View = g.findViewById<View>(android.R.id.content).findViewWithTag("pausePanel")

    @Test(timeout = 60_000) fun pauseMenuShowsExactlyTwoButtonsResumeAndAbandonRun() {
        val g = launch()
        val p = panel(g)
        assertEquals("hidden while the run is playing", View.GONE, p.visibility)
        g.onBackPressedDispatcher.onBackPressed()                       // pause like a player
        assertEquals(View.VISIBLE, p.visibility)
        assertTrue(synchronized(engine(g)) { engine(g).paused })

        val all = walk(p)
        val buttons = all.filterIsInstance<Button>()
        assertEquals(buttons.joinToString { it.text.toString() }, listOf("Resume", "Emberwatch", "Abandon Run"), buttons.map { it.text.toString() })
        assertTrue("both buttons visible", buttons.all { it.visibility == View.VISIBLE })
        val texts = all.filterIsInstance<TextView>().map { it.text.toString() }.filter { it.isNotBlank() }
        assertEquals("only the title and the three buttons carry text: $texts", listOf("PAUSED", "Resume", "Emberwatch", "Abandon Run"), texts)
        for (gone in listOf("Stats", "Workshop", "Research Bay", "Research", "Ancients", "Diamond Perks", "The Forge", "Store", "Settings"))
            assertEquals("$gone removed", null, p.findViewWithTag<View>(gone))
        assertEquals("bottom tab bar removed", null, p.findViewWithTag<View>("nav:ASSAULT"))
    }

    @Test(timeout = 60_000) fun resumeButtonResumesTheRunAndHidesTheMenu() {
        val g = launch()
        g.onBackPressedDispatcher.onBackPressed()
        val p = panel(g)
        assertEquals(View.VISIBLE, p.visibility)
        p.findViewWithTag<View>("Resume").performClick()
        assertFalse("resumed", synchronized(engine(g)) { engine(g).paused })
        assertEquals(View.GONE, p.visibility)
        assertFalse(g.isFinishing)
    }

    @Test(timeout = 60_000) fun abandonRunButtonEndsTheRunAndLeavesTheGameScreen() {
        val g = launch()
        g.onBackPressedDispatcher.onBackPressed()
        val p = panel(g)
        val runsBefore = EmberwatchApp.instance.save.totalRuns
        p.findViewWithTag<View>("Abandon Run").performClick()
        assertTrue("abandon ends the run and closes the game screen", g.isFinishing)
        assertTrue("abandoned run is settled (recorded)", ReflectionHelpers.getField<Boolean>(g, "finished"))
        assertEquals(runsBefore + 1, EmberwatchApp.instance.save.totalRuns)
    }

    @Test(timeout = 60_000) fun abandonRunMatchesTheExistingQuitPath() {
        val g = launch()
        g.onBackPressedDispatcher.onBackPressed()
        assertNotNull(panel(g).findViewWithTag<View>("Abandon Run"))
        g.onQuit()                                                       // the same path the button calls
        assertTrue(g.isFinishing)
    }

    @Test(timeout = 60_000) fun pauseOverlayBackgroundIsTranslucentNotOpaque() {
        val g = launch()
        g.onBackPressedDispatcher.onBackPressed()
        val p = panel(g)
        assertEquals(View.VISIBLE, p.visibility)
        val bg = p.background
        assertTrue("pause overlay uses a color drawable", bg is ColorDrawable)
        val color = (bg as ColorDrawable).color
        val alpha = Color.alpha(color)
        assertTrue("scrim alpha must be translucent (< 255), was $alpha", alpha in 1..254)
        assertTrue("scrim is ~60% black (alpha around 0x99=153), was $alpha", alpha in 140..180)
        assertEquals("pure black RGB (no purple/blue tint)", 0, Color.red(color))
        assertEquals(0, Color.green(color))
        assertEquals(0, Color.blue(color))
    }

    @Test(timeout = 60_000) fun pauseContentSitsProportionallyAboveCenterViaWeightedSpacers() {
        val g = launch()
        g.onBackPressedDispatcher.onBackPressed()
        val p = panel(g) as LinearLayout
        val top = p.findViewWithTag<View>("pauseTopSpacer")
        val bottom = p.findViewWithTag<View>("pauseBottomSpacer")
        val content = p.findViewWithTag<View>("pauseContent")
        assertNotNull(top); assertNotNull(bottom); assertNotNull(content)
        val topW = (top!!.layoutParams as LinearLayout.LayoutParams).weight
        val botW = (bottom!!.layoutParams as LinearLayout.LayoutParams).weight
        assertEquals("top spacer weight 0.32", 0.32f, topW, 0.001f)
        assertEquals("bottom spacer weight 0.68", 0.68f, botW, 0.001f)
        assertTrue("bottom weight > top weight so content sits above mid", botW > topW)
        // After a real layout pass the content's vertical center is above the panel mid.
        val decor = g.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, 1080, 2400)
        val loc = IntArray(2)
        content!!.getLocationInWindow(loc)
        val contentMidY = loc[1] + content.height / 2
        val panelMidY = p.top + p.height / 2
        assertTrue("content mid ($contentMidY) is above panel mid ($panelMidY)", contentMidY < panelMidY)
    }

}
