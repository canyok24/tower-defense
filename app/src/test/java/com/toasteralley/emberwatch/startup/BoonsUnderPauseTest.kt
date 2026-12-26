package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.ChamferedBoonDrawable
import com.toasteralley.emberwatch.ui.CrucibleBoonsUi
import com.toasteralley.emberwatch.ui.GameActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** Crucible Boons control sits under the in-run pause button, below the top HUD, as a cut-corner rectangle. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BoonsUnderPauseTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    private fun launch(): GameActivity = Robolectric.buildActivity(GameActivity::class.java).setup().visible().get()
    private fun content(g: GameActivity) = g.findViewById<ViewGroup>(android.R.id.content)

    private fun insets(top: Int): WindowInsetsCompat = WindowInsetsCompat.Builder()
        .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, top, 0, 0))
        .build()

    @Test fun topMarginFormulaClearsTheHudForAnyStatusBarInset() {
        for (density in listOf(1f, 1.5f, 2f, 2.625f, 3f, 4f)) {
            for (insetDp in listOf(0, 24, 32, 48, 59)) {
                val inset = (insetDp * density).toInt()
                val top = CrucibleBoonsUi.boonsTopMarginPx(inset, density)
                val hudBottom = inset + 64f * density
                assertTrue("density $density inset $insetDp: top $top must be below HUD bottom $hudBottom", top >= hudBottom + 6f * density - 1f)
                assertTrue("gap stays small", top <= hudBottom + 8f * density + 1f)
            }
        }
        assertEquals((10 * 3f + 0.5f).toInt(), CrucibleBoonsUi.boonsRightMarginPx(3f))
    }

    @Test(timeout = 60_000) fun boonsButtonIsRightAlignedBelowTheHudAndFollowsTheStatusBarInset() {
        val g = launch()
        val row = content(g).findViewWithTag<LinearLayout>("crucibleBoonsRow")
        val button = content(g).findViewWithTag<TextView>("crucibleBoonsButton")
        val ready = content(g).findViewWithTag<TextView>("crucibleBoonReady")
        val density = g.resources.displayMetrics.density
        val lp = row.layoutParams as FrameLayout.LayoutParams
        assertEquals("right edge", Gravity.TOP or Gravity.END, lp.gravity)
        assertEquals("aligned with the pause button right edge (10 dp)", CrucibleBoonsUi.boonsRightMarginPx(density), lp.rightMargin)
        assertEquals(LinearLayout.VERTICAL, row.orientation)
        assertEquals("Boons is the top item, directly under pause", button, row.getChildAt(0))
        assertEquals("ready indicator stacks under Boons", ready, row.getChildAt(1))

        for (insetDp in listOf(24, 48, 0)) {
            val inset = (insetDp * density).toInt()
            ViewCompat.dispatchApplyWindowInsets(row, insets(inset))
            val now = row.layoutParams as FrameLayout.LayoutParams
            assertEquals("inset $insetDp dp", CrucibleBoonsUi.boonsTopMarginPx(inset, density), now.topMargin)
            assertTrue("below HUD bottom", now.topMargin >= inset + 64f * density)
        }

        // Laid out on screen: the row starts below the HUD and its right edge is 10 dp from the screen edge.
        val inset = (48 * density).toInt()
        ViewCompat.dispatchApplyWindowInsets(row, insets(inset))
        val root = row.parent as View
        root.measure(
            View.MeasureSpec.makeMeasureSpec(root.width.coerceAtLeast(1), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(root.height.coerceAtLeast(1), View.MeasureSpec.EXACTLY),
        )
        root.layout(root.left, root.top, root.left + root.measuredWidth, root.top + root.measuredHeight)
        assertTrue("row and root laid out: row ${row.width}x${row.height}, root ${root.width}x${root.height}", row.width > 0 && root.width > 0)
        if (row.width > 0 && root.width > 0) {
            assertTrue("row top ${row.top} below HUD", row.top >= inset + 64f * density)
            val rightGap = root.width - row.right
            assertTrue("right gap $rightGap ~ 10 dp", kotlin.math.abs(rightGap - 10f * density) <= 1.5f)
        }
    }

    @Test(timeout = 60_000) fun boonsAndReadyUseChamferedPaletteBackgrounds() {
        val g = launch()
        val button = content(g).findViewWithTag<TextView>("crucibleBoonsButton")
        val ready = content(g).findViewWithTag<TextView>("crucibleBoonReady")
        val normal = button.background as ChamferedBoonDrawable
        assertEquals(CrucibleBoonsUi.BLACK, normal.fill)
        assertEquals(CrucibleBoonsUi.EMBER, normal.stroke)
        assertEquals(CrucibleBoonsUi.CREAM, button.currentTextColor)
        val readyBg = ready.background as ChamferedBoonDrawable
        assertEquals(CrucibleBoonsUi.EMBER, readyBg.fill)
        assertEquals(CrucibleBoonsUi.EMBER, readyBg.stroke)
        assertEquals(CrucibleBoonsUi.BLACK, ready.currentTextColor)

        // Ready state appears when a boon choice is waiting.
        val engine: GameEngine = ReflectionHelpers.getField(g, "engine")
        synchronized(engine) { engine.debugJumpToWave(200) }
        assertTrue(synchronized(engine) { engine.boonChoiceReady })
        org.robolectric.shadows.ShadowLooper.idleMainLooper(400, java.util.concurrent.TimeUnit.MILLISECONDS)
        assertEquals(View.VISIBLE, ready.visibility)
    }

    @Test fun chamferedDrawableCutsTopLeftAndBottomRightCornersOnly() {
        val w = 120; val h = 60
        val d = ChamferedBoonDrawable(CrucibleBoonsUi.BLACK, CrucibleBoonsUi.EMBER, 3f, 18f)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, w, h)
        d.draw(Canvas(bmp))
        fun a(x: Int, y: Int) = (bmp.getPixel(x, y) ushr 24) and 0xFF
        assertEquals("top-left corner cut away", 0, a(1, 1))
        assertEquals("bottom-right corner cut away", 0, a(w - 2, h - 2))
        assertTrue("top-right corner kept", a(w - 2, 1) > 200)
        assertTrue("bottom-left corner kept", a(1, h - 2) > 200)
        assertEquals("black fill", CrucibleBoonsUi.BLACK, bmp.getPixel(w / 2, h / 2))
        // Outline pixels are Ember Orange; nothing blue or purple anywhere.
        var ember = 0
        for (y in 0 until h) for (x in 0 until w) {
            val c = bmp.getPixel(x, y)
            if (((c ushr 24) and 0xFF) == 0) continue
            val r = (c shr 16) and 0xFF; val gg = (c shr 8) and 0xFF; val b = c and 0xFF
            assertTrue("blue/purple pixel at $x,$y: " + Integer.toHexString(c), b <= gg && b <= r)
            if (c == CrucibleBoonsUi.EMBER) ember++
        }
        assertTrue("ember outline drawn", ember > 20)
    }
}
