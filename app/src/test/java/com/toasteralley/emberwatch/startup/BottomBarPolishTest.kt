package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.CutCornerTileDrawable
import com.toasteralley.emberwatch.ui.HubSidebar
import com.toasteralley.emberwatch.ui.MainMenuActivity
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
import kotlin.math.abs

/** Bottom-bar polish: uniform 26 dp icons, aligned Store icon and label, four-corner-cut tiles, and a stationary home screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class BottomBarPolishTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }
    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().also { ShadowLooper.idleMainLooper() }.get()
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing " + tag, it) }
    private fun rect(v: View): Rect { val l = IntArray(2); v.getLocationOnScreen(l); return Rect(l[0], l[1], l[0] + v.width, l[1] + v.height) }
    private val keys = listOf("WORKSHOP", "ULTIMATES", "ENHANCEMENTS", "STORE")

    private fun render(a: MainMenuActivity): Bitmap {
        val d = a.window.decorView
        val bmp = Bitmap.createBitmap(d.width, d.height, Bitmap.Config.ARGB_8888)
        d.draw(Canvas(bmp))
        return bmp
    }

    private fun isGold(c: Int): Boolean { val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255; return r > 120 && g > 80 && b < 150 && r > b + 40 }

    @Test fun allFourBottomBarIconsShareTheSameSizeAndVerticalAlignment() {
        val a = menu()
        val d = a.resources.displayMetrics.density
        val icons = keys.map { rect(a.v("navIcon:" + it)) }
        val labels = keys.map { rect(a.v("navLabel:" + it)) }
        val tiles = keys.map { rect(a.v("nav:" + it)) }
        for (i in keys.indices) {
            assertEquals(keys[i] + " icon width", (26 * d).toInt(), icons[i].width())
            assertEquals(keys[i] + " icon height", (26 * d).toInt(), icons[i].height())
            assertEquals(keys[i] + " icon top", icons[0].top, icons[i].top)
            assertEquals(keys[i] + " icon bottom", icons[0].bottom, icons[i].bottom)
            assertEquals(keys[i] + " label top", labels[0].top, labels[i].top)
            assertEquals(keys[i] + " label bottom", labels[0].bottom, labels[i].bottom)
            assertEquals(keys[i] + " tile top", tiles[0].top, tiles[i].top)
            assertEquals(keys[i] + " tile bottom", tiles[0].bottom, tiles[i].bottom)
            assertTrue(keys[i] + " icon centred in its tile", abs(icons[i].exactCenterX() - tiles[i].exactCenterX()) <= 1f)
        }
        assertTrue("Workshop icon is an ImageView", a.v("navIcon:WORKSHOP") is ImageView)
    }

    @Test fun drawnBottomBarGlyphsHaveMatchingHeightAndCentre() {
        val a = menu()
        val bmp = render(a)
        val bands = keys.map { k ->
            val icon = rect(a.v("navIcon:" + k))
            val tile = rect(a.v("nav:" + k))
            var top = Int.MAX_VALUE; var bottom = -1
            // Scan the icon box plus a small margin, skipping the tile rim.
            for (y in icon.top - 4 until icon.bottom + 4) for (x in tile.left + 12 until tile.right - 12) {
                val c = bmp.getPixel(x, y)
                if (((c shr 16) and 255) > 60 || ((c shr 8) and 255) > 60) { if (y < top) top = y; if (y > bottom) bottom = y }
            }
            Triple(k, top, bottom)
        }
        val heights = bands.map { it.third - it.second + 1 }
        val centres = bands.map { (it.second + it.third) / 2f }
        for (i in keys.indices) {
            assertTrue(keys[i] + " glyph drawn", heights[i] > 0)
            assertTrue(keys[i] + " glyph height " + heights[i] + " vs Workshop " + heights[0], abs(heights[i] - heights[0]) <= heights[0] * 0.15f)
            assertTrue(keys[i] + " glyph centre " + centres[i] + " vs Workshop " + centres[0], abs(centres[i] - centres[0]) <= 4f)
        }
    }

    @Test fun allFourBottomBarTilesCutAllFourCorners() {
        val a = menu()
        for (k in keys) {
            val bg = a.v("nav:" + k).background
            assertTrue(k + " uses the cut-corner tile", bg is CutCornerTileDrawable)
            assertTrue(k + " cuts all four corners", (bg as CutCornerTileDrawable).allCorners)
        }
        val bmp = render(a)
        for (k in keys) {
            val t = rect(a.v("nav:" + k))
            val y = t.top + 2
            assertFalse(k + " top-left corner is cut", isGold(bmp.getPixel(t.left + 1, y)))
            assertFalse(k + " top-right corner is cut", isGold(bmp.getPixel(t.right - 2, y)))
            val yb = t.bottom - 3
            assertFalse(k + " bottom-left corner is cut", isGold(bmp.getPixel(t.left + 1, yb)))
            assertFalse(k + " bottom-right corner is cut", isGold(bmp.getPixel(t.right - 2, yb)))
            assertTrue(k + " top edge drawn between the cuts", isGold(bmp.getPixel(t.centerX(), t.top + 1)) || isGold(bmp.getPixel(t.centerX(), t.top + 2)))
        }
    }

    @Test fun homeScreenStaysStationaryWhenTheSlideOutMenuOpens() {
        val a = menu()
        val tags = listOf("homeBlock", "hubBonus", "title", "stageArrows", "stageCard", "battle")
        fun snapshot() = tags.map { t -> val v = a.v(t); listOf(rect(v).left, rect(v).top, v.width, v.height, v.scaleX, v.scaleY, v.translationX, (v as? TextView)?.textScaleX ?: 1f) }
        val before = snapshot()
        val sb = a.v("hubSidebar") as HubSidebar
        sb.open(animated = false)
        ShadowLooper.idleMainLooper()
        assertEquals("home content unchanged while the slide-out menu is open", before, snapshot())
        val block = a.v("homeBlock")
        assertEquals(1f, block.scaleX, 0f); assertEquals(1f, block.scaleY, 0f); assertEquals(0f, block.translationX, 0f)
        assertEquals(1f, a.v("title").scaleX, 0f)
        sb.close(animated = false)
        ShadowLooper.idleMainLooper()
        assertEquals("home content unchanged after closing", before, snapshot())
    }

    @Test fun mainMenuHasNoBlueOrPurplePixels() {
        val a = menu()
        for (open in listOf(false, true)) {
            if (open) { (a.v("hubSidebar") as HubSidebar).open(animated = false); ShadowLooper.idleMainLooper() }
            val bmp = render(a)
            var bad = 0
            for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
                val c = bmp.getPixel(x, y); val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                if (b > r + 25 && b > g + 25) bad++
                else if (b > g + 25 && r > g + 25 && b > 60) bad++
            }
            assertEquals("blue/purple pixels (sidebar open=" + open + ")", 0, bad)
        }
    }

    private fun labelOf(a: MainMenuActivity, key: String): TextView =
        ((a.v("sidebar:" + key)) as android.view.ViewGroup).let { g -> (0 until g.childCount).map { g.getChildAt(it) }.filterIsInstance<TextView>().first() }

    @Test fun openSlideOutTilesHugTheRightWallBelowTheArrowAndClearTheCentredHub() {
        val a = menu()
        val sb = a.v("hubSidebar") as HubSidebar
        sb.open(animated = false)
        ShadowLooper.idleMainLooper()
        val d = a.resources.displayMetrics.density
        val screenW = a.resources.displayMetrics.widthPixels
        val tab = rect(a.v("hubSidebarTab"))
        val tiles = listOf("research", "guild", "mail", "leaderboards", "settings").map { rect(a.v("sidebar:" + it)) }
        for ((i, t) in tiles.withIndex()) assertTrue("tile " + i + " hugs the right wall", t.right >= screenW - 1)
        assertTrue("first tile sits below the arrow tab", tiles[0].top >= tab.bottom)
        val tilesLeft = tiles.minOf { it.left }
        for (tag in listOf("hubBonus", "stageCard", "battle")) {
            assertTrue(tag + " right " + rect(a.v(tag)).right + " clears tiles left " + tilesLeft, rect(a.v(tag)).right < tilesLeft)
        }
        // EMBERWATCH: drawn glyph bounds, since the title view spans the full width.
        val title = a.v("title") as TextView
        val t = title.text.toString()
        val ink = android.graphics.Rect(); title.paint.getTextBounds(t, 0, t.length, ink)
        val titleRight = rect(title).exactCenterX() + (ink.right - ink.left) / 2f
        assertTrue("title right " + titleRight + " clears tiles left " + tilesLeft, titleRight < tilesLeft)
        val block = a.v("homeBlock")
        assertEquals(1f, block.scaleX, 0f); assertEquals(1f, block.scaleY, 0f); assertEquals(0f, block.translationX, 0f)
        assertEquals("Research", labelOf(a, "research").text.toString())
        // Sidebar labels fit whole inside their tile with clear space to the gold border.
        for (k in listOf("research", "guild", "mail", "leaderboards", "settings")) {
            val tv = labelOf(a, k)
            val lay = tv.layout
            assertNotNull(k + " label laid out", lay)
            assertEquals(k + " label not ellipsized", 0, lay.getEllipsisCount(0))
            val textW = tv.paint.measureText(tv.text.toString())
            assertTrue(k + " label fits inside its tile with padding", textW <= tv.width - tv.paddingLeft - tv.paddingRight + 1f)
        }
        // Ember Bonus source names are shown whole.
        val names = mutableListOf<TextView>()
        fun walk(v: View) { if (v is TextView) names += v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(a.v("hubBonusKey"))
        val shown = names.map { it.text.toString() }
        for (n in listOf("Ember Gain", "Packs", "Ember Ledger", "Ember Siphon", "Emberforge", "Milestones")) assertTrue("bonus lists " + n, shown.contains(n))
        for (tv in names.filter { it.tag == null && it.text.isNotEmpty() && !it.text.toString().startsWith("x") }) {
            val lay = tv.layout ?: continue
            assertEquals("bonus label '" + tv.text + "' not ellipsized", 0, lay.getEllipsisCount(0))
            assertTrue("bonus label '" + tv.text + "' fits", tv.paint.measureText(tv.text.toString()) <= tv.width + 1f)
        }
        assertTrue("density", d > 0f)
    }
}
