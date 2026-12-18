package com.toasteralley.emberwatch.startup

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.ui.GameActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.NavTab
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

/** 1.3.16: the fifth tab is EMBERFORGE wherever the player sees it; internal keys keep the old name. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class EmberforgeRenameTest {
    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }
    private fun texts(root: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(v: View) { if (v is TextView) out += v.text.toString(); v.contentDescription?.let { out += it.toString() }; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(root); return out
    }
    private fun android.app.Activity.v(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }

    @Test fun homeBarAndPanelSayEmberforgeAndPauseOverlayHasNoOldName() {
        assertEquals("EMBERFORGE", NavTab.ENHANCEMENTS.label)
        assertTrue("short enough for its tab", NavTab.ENHANCEMENTS.label.length <= 10)
        assertEquals("ENHANCEMENTS", NavTab.ENHANCEMENTS.name)           // internal key unchanged
        val a = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        assertEquals("EMBERFORGE", (a.v("navLabel:ENHANCEMENTS") as TextView).text.toString())
        a.v("nav:ENHANCEMENTS").performClick()
        val t = texts(a.window.decorView)
        assertTrue(t.joinToString("\n"), t.contains("Emberforge"))
        assertTrue(t.any { it.contains("Emberforge Lv 0") })
        assertFalse("no old name on screen: " + t.filter { it.contains("nhancement", true) }, t.any { it.contains("enhancement", ignoreCase = true) })

        val g = Robolectric.buildActivity(GameActivity::class.java).setup().get()
        val engine = ReflectionHelpers.getField<com.toasteralley.emberwatch.core.GameEngine>(g, "engine")
        synchronized(engine) { engine.paused = true }
        g.onPausedChanged(true)
        val pt = texts(g.window.decorView)
        // 1.3.60: the pause menu holds only Resume and Abandon Run, so no Emberforge entry remains there.
        assertFalse("no Emberforge on the minimal pause menu", pt.any { it.contains("emberforge", ignoreCase = true) })
        assertFalse("no old name in the pause overlay: " + pt.filter { it.contains("nhancement", true) }, pt.any { it.contains("enhancement", ignoreCase = true) })
    }
}
