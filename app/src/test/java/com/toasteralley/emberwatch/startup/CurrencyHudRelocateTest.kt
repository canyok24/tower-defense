package com.toasteralley.emberwatch.startup

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.AncientLoadout
import com.toasteralley.emberwatch.core.GameEngine
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.game.GameView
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** Currency readouts sit off the top-left corner on the Main Menu and on the in-run battle screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = EmberwatchApp::class, qualifiers = "w360dp-h800dp-xxhdpi")
class CurrencyHudRelocateTest {
    private val save get() = EmberwatchApp.instance.save

    @Before fun freshSave() {
        ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData())
    }

    private fun menu(): MainMenuActivity = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
    private fun MainMenuActivity.v(tag: String): View =
        window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing " + tag, it) }
    private fun idle() = shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))

    private fun loc(v: View): IntArray = IntArray(2).also { v.getLocationOnScreen(it) }

    @Test fun mainMenuCurrencySitsCenteredUnderTheTitleAndOffTheTopHeader() {
        save.ember = 12_500.0
        save.diamonds = 77
        val a = menu()
        idle()
        assertEquals("Ember 12.5K", (a.v("hubEmber") as TextView).text.toString())
        assertEquals("Diamonds 77", (a.v("hubDiamonds") as TextView).text.toString())

        val currency = a.v("hubCurrency")
        val title = a.v("title")
        val gear = a.v("gear")
        val arrows = a.v("stageArrows")
        val bonus = a.v("hubBonus")
        val c = loc(currency)
        val t = loc(title)
        val g = loc(gear)
        val ar = loc(arrows)
        val b = loc(bonus)

        assertTrue("currency is below the title", c[1] >= t[1] + title.height - 1)
        assertTrue("currency is above the stage arrows", c[1] + currency.height <= ar[1] + 1)
        assertTrue("currency is below the bonus panel", c[1] >= b[1] + bonus.height - 1)
        assertTrue("currency left the top header", c[1] >= g[1] + gear.height - 1)

        val screenW = a.window.decorView.width
        val center = c[0] + currency.width / 2f
        assertTrue("currency is centered, center=$center screen=$screenW", kotlin.math.abs(center - screenW / 2f) <= 8f * a.resources.displayMetrics.density)
        assertTrue("currency is not pinned to the top-left", c[0] > 24f * a.resources.displayMetrics.density)
    }

    private val W = 1080
    private val H = 2400

    private fun battle(collapsed: Boolean): GameView {
        save.runPanelCollapsed = collapsed
        val e = GameEngine(save, AncientLoadout.NONE, 1.0, seed = 3, godMode = true)
        val v = GameView(ApplicationProvider.getApplicationContext(), e)
        ReflectionHelpers.callInstanceMethod<Unit>(
            v, "layout",
            ReflectionHelpers.ClassParameter.from(Int::class.java, W),
            ReflectionHelpers.ClassParameter.from(Int::class.java, H),
        )
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        ReflectionHelpers.callInstanceMethod<Unit>(v, "render", ReflectionHelpers.ClassParameter.from(Canvas::class.java, Canvas(bmp)))
        return v
    }

    private fun assertStripPlacement(v: GameView, collapsed: Boolean) {
        val strip = v.currencyStripRect()
        val panel = v.panelRect()
        assertFalse("currency strip is laid out", strip.isEmpty)
        val density = W / 360f
        val hudBottom = 64f * density
        assertTrue("currency is below the top HUD, top=${strip.top}", strip.top >= hudBottom - 1f)
        assertTrue("currency is not in the top-left corner", strip.left > W * 0.18f)
        val center = (strip.left + strip.right) / 2f
        assertTrue("currency is horizontally centered, center=$center", kotlin.math.abs(center - W / 2f) <= 2f)
        assertTrue("currency stays above the upgrade panel, bottom=${strip.bottom} panel=${panel.top}", strip.bottom <= panel.top + 1f)
        if (collapsed) {
            val towerTop = v.towerScreenY() - GameEngine.TOWER_RADIUS * W
            assertTrue("collapsed currency sits above the tower ring, bottom=${strip.bottom} towerTop=$towerTop", strip.bottom <= towerTop + 1f)
        } else {
            val overlay = v.overlayRect()
            assertFalse(overlay.isEmpty)
            assertTrue("open currency stays above the expanded sheet", strip.bottom <= overlay.top + 1f)
        }
    }

    @Test fun inRunCurrencyIsCenteredAndClearWhenTheUpgradePanelIsCollapsed() {
        assertStripPlacement(battle(collapsed = true), collapsed = true)
    }

    @Test fun inRunCurrencyIsCenteredAndClearWhenTheUpgradePanelIsOpen() {
        assertStripPlacement(battle(collapsed = false), collapsed = false)
    }
}
