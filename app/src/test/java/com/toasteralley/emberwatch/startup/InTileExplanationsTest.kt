package com.toasteralley.emberwatch.startup

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.*
import com.toasteralley.emberwatch.ui.AncientsActivity
import com.toasteralley.emberwatch.ui.BlessingsUi
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.ResearchActivity
import org.junit.After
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers

/**
 * Mandatory in-tile explanations (Dec 26, 2026): one brief line on every Research Bay tile and every Blessing, a detailed
 * description on all nine Ancients. Checked on the real screens at phone width, together with the no blue / purple UI rule.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xhdpi")
class InTileExplanationsTest {
    private val shots: java.io.File? = System.getenv("EMBERWATCH_SHOTS")?.let { java.io.File(it).apply { mkdirs() } }
    private fun set(s: SaveData) = ReflectionHelpers.setField(EmberwatchApp.instance, "save", s)
    @Before fun fresh() {
        LaunchConfig.resetToLaunchDefaults()
        set(SaveData().apply {
            ember = 1e15; diamonds = 1_000_000; mithril = 100_000; bestWave = 20_000
            for (n in 1..5) stageBestWave[n] = 20_000
            WorkshopUnlocks.unlockAll(this)
            uwUnlockOrder += listOf(Ancient.EMBER_TOWER.name, Ancient.LIGHTHOUSE.name); uwStats["LIGHTHOUSE.2"] = 3
        })
    }
    @After fun restore() { LaunchConfig.resetToLaunchDefaults(); set(SaveData()) }

    private fun View.all(): List<View> { val o = ArrayList<View>(); fun w(v: View) { o += v; if (v is ViewGroup) for (i in 0 until v.childCount) w(v.getChildAt(i)) }; w(this); return o }
    private val bannedWords = Regex("\\b(extension|ultimate|marksm[ae]n|gunner|healer|medic|protector|deep research)\\b", RegexOption.IGNORE_CASE)

    private fun isBlueOrPurple(p: Int): Boolean {
        val hsv = FloatArray(3); Color.colorToHSV(p, hsv)
        return Color.alpha(p) > 40 && hsv[2] > 0.15f && hsv[1] > 0.25f && hsv[0] in 180f..320f
    }
    /** Draws [v] at full size, saves a screenshot when EMBERWATCH_SHOTS is set, and fails on any blue or purple pixel. */
    private fun assertPalette(name: String, v: View) {
        val bmp = Bitmap.createBitmap(v.width.coerceAtLeast(1), v.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.BLACK); v.draw(c)
        shots?.let { d -> java.io.File(d, "$name.png").outputStream().use { o -> bmp.compress(Bitmap.CompressFormat.PNG, 90, o) } }
        val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        assertEquals("$name has blue / purple pixels", 0, px.count { isBlueOrPurple(it) })
        println("PALETTE $name ${bmp.width}x${bmp.height} blue/purple=0")
    }
    private fun content(a: Activity): View = a.window.decorView.all().filterIsInstance<ScrollView>().maxByOrNull { it.getChildAt(0)?.height ?: 0 }?.getChildAt(0) ?: a.window.decorView
    private fun idle() = ShadowLooper.idleMainLooper()

    @Test fun everyResearchBayTileShowsOneBriefLine() {
        val a = Robolectric.buildActivity(ResearchActivity::class.java).setup().visible().get(); idle()
        a.window.decorView.findViewWithTag<View>("bay:0").performClick(); idle()
        val lines = ResearchProject.entries.filter { !it.isRetired && StageUnlocks.visibleResearch(it, EmberwatchApp.instance.save) }
        assertEquals("every live line is on the screen in full-system mode", ResearchProject.entries.count { !it.isRetired }, lines.size)
        for (p in lines) {
            assertTrue(p.label + ": " + p.tileLine, p.tileLine.isNotBlank() && p.tileLine.length <= com.toasteralley.emberwatch.core.TILE_LINE_MAX && '\n' !in p.tileLine)
            assertFalse(p.tileLine, bannedWords.containsMatchIn(p.tileLine))
            val tile = a.window.decorView.all().first { it is ViewGroup && it.tag == p.label }
            val line = tile.findViewWithTag<TextView>("researchLine")
            assertNotNull(p.label, line)
            assertEquals(p.tileLine, line.text.toString()); assertEquals(View.VISIBLE, line.visibility)
            assertEquals("${p.label} fits one line", 1, line.lineCount)
            val w = line.layout.getLineWidth(0)
            assertTrue("${p.label}: \"${p.tileLine}\" is ${w}px in ${line.width}px", w <= line.width)
        }
        println("AUDIT research tiles=${lines.size}")
        assertPalette("research", content(a))
    }

    @Test fun everyBlessingShowsOneBriefLine() {
        val save = EmberwatchApp.instance.save
        for (u in Ancient.active) if (u.name !in save.uwUnlockOrder) save.uwUnlockOrder += u.name
        val shown = HashSet<Blessing>()
        val a = Robolectric.buildActivity(GameActivity::class.java).setup().visible().get(); idle()
        val engine: GameEngine = ReflectionHelpers.getField(a, "engine")
        val ui = BlessingsUi(a, a.findViewById(android.R.id.content), { engine }, {})
        synchronized(engine) { engine.debugJumpToWave(200) }
        val offer = BlessingRun::class.java.getDeclaredField("offer").apply { isAccessible = true }
        for (group in Blessing.entries.chunked(3)) {
            synchronized(engine) { engine.blessingOffer(); offer.set(engine.blessings, group) }
            ui.openChoice(); idle()
            for (b in group) {
                val card = a.window.decorView.all().firstOrNull { it.tag == "blessingCard:" + b.name } ?: continue
                val line = card.findViewWithTag<TextView>("blessingLine")
                assertTrue(b.label, line.text.isNotBlank()); assertFalse(line.text.toString(), bannedWords.containsMatchIn(b.label + " " + line.text))
                assertEquals(b.label + ": " + line.text, 1, line.lineCount)
                assertTrue(b.label + " fits: " + line.text, line.layout.getLineWidth(0) <= line.width)
                shown += b
            }
            if (group.first() == Blessing.entries.first() || Blessing.TRADE_CLOSE_MARKSMEN in group) assertPalette("blessings-" + group.first().name.lowercase(), a.window.decorView.all().first { it.tag == "blessingCard:" + group.first().name }.parent as View)
        }
        println("AUDIT blessings=${shown.size}/${Blessing.entries.size}")
        assertEquals(Blessing.entries.toSet(), shown)
    }

    @Test fun everyAncientShowsItsDetailedDescription() {
        val a = Robolectric.buildActivity(AncientsActivity::class.java).setup().visible().get(); idle()
        val texts = a.window.decorView.all().filterIsInstance<TextView>().map { it.text.toString() }
        for (u in Ancient.active) {
            assertTrue(u.label + " is detailed", u.description.length >= 300)
            assertTrue(u.label, "Overlaps:" in u.description && "Reaches:" in u.description)
            assertFalse(u.label, bannedWords.containsMatchIn(u.description))
            assertTrue(u.label + " shown in its tile", u.description in texts)
        }
        assertEquals(9, Ancient.active.size)
        println("AUDIT ancients=${Ancient.active.size}")
        assertPalette("ancients", content(a))
    }

    @Test fun hubBattleAndLeanScreensHaveNoBlueOrPurple() {
        for (lean in listOf(false, true)) {
            LaunchConfig.unlockAllSystemsForTesting = !lean
            if (lean) set(SaveData())
            val tag = if (lean) "lean" else "full"
            val m = Robolectric.buildActivity(MainMenuActivity::class.java).setup().visible().get(); idle()
            assertPalette("hub-$tag", m.window.decorView)
            for (nav in listOf("nav:ASSAULT", "nav:SHIELD", "nav:LEDGER", "nav:ENHANCEMENTS", "nav:RESEARCH")) {
                val v = m.window.decorView.findViewWithTag<View>(nav) ?: continue
                v.performClick(); idle()
                assertPalette("hub-$tag-" + nav.substringAfter(':').lowercase(), m.window.decorView)
                m.window.decorView.findViewWithTag<View>("progressionClose")?.performClick(); idle()
            }
        }
    }
}
