package com.toasteralley.emberwatch.startup

import android.content.Context
import android.content.DialogInterface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.ResearchProject
import com.toasteralley.emberwatch.core.SaveData
import com.toasteralley.emberwatch.core.StageUnlocks
import com.toasteralley.emberwatch.core.Ancient
import com.toasteralley.emberwatch.core.Ancients
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.data.SaveStore
import com.toasteralley.emberwatch.debug.DebugMenuActivity
import com.toasteralley.emberwatch.ui.MainMenuActivity
import com.toasteralley.emberwatch.ui.NavTab
import com.toasteralley.emberwatch.ui.ProgressionPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = EmberwatchApp::class)
class DebugResetAllTest {
    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val save get() = EmberwatchApp.instance.save

    @Before fun freshSave() { ReflectionHelpers.setField(EmberwatchApp.instance, "save", SaveData()) }

    private fun launchMenu(): DebugMenuActivity =
        Robolectric.buildActivity(DebugMenuActivity::class.java).setup().get()

    private fun findTagged(root: View, title: String): View? {
        if (root.tag == title || root.contentDescription == title) return root
        if (root is ViewGroup) for (i in 0 until root.childCount) findTagged(root.getChildAt(i), title)?.let { return it }
        return null
    }
    private fun row(activity: android.app.Activity, title: String): View {
        val v = findTagged(activity.window.decorView, title)
        assertNotNull("row '$title' not in the debug list", v)
        return v!!
    }
    private fun android.app.Activity.v(tag: String): View =
        window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }
    private fun android.app.Activity.panel() = v("progressionPanel") as ProgressionPanel

    private fun View.buttons(): List<Button> {
        val out = mutableListOf<Button>()
        fun walk(v: View) { if (v is Button) out += v; if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return out
    }
    private fun ProgressionPanel.rowCards(): List<View> {
        val out = mutableListOf<View>()
        fun walk(v: View) {
            if (v is android.widget.LinearLayout && v.tag is String && v.contentDescription == v.tag) out += v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(this)
        return out.filter { (it.tag as String).let { t ->
            !t.startsWith("nav:") && !t.startsWith("bulk") && t != "progressionPanel"
                && !t.startsWith("Slot ") && !t.startsWith("   Auto-research")
                && !t.startsWith("Auto restart:") && !t.startsWith("Ghost Garrison:")
        } }
    }

    private fun fattenProgression() {
        save.bestWave = 200
        save.researchSlotsUnlocked = 3
        save.enhancement = 12
        save.autoRestart = false
        save.backgroundPlay = false
        save.speedIndex = 3
        for (u in Upgrade.entries) save.workshop[u.saveKey] = 5
        for (u in Ancient.active) {
            Ancients.unlock(save, u)
            save.uwStats["${u.name}.0"] = 2
            save.uwPlus += u.name
        }
        for (p in ResearchProject.entries) save.research[p.saveKey] = 1
        save.ember = 99_000.0
        save.diamonds = 42
        save.mithril = 17
        EmberwatchApp.instance.persist()
    }

    @Test(timeout = 60_000) fun resetAllAsksForConfirmAndCancelLeavesProgress() {
        fattenProgression()
        val menu = launchMenu()
        row(menu, "Reset All").performClick()
        clickDialog(DialogInterface.BUTTON_NEGATIVE)
        assertEquals(5, save.level(Upgrade.entries.first()))
        assertEquals(12, save.enhancement)
        assertFalse(save.autoRestart)
        assertEquals(1, save.level(ResearchProject.entries.first()))
    }

    @Test(timeout = 90_000) fun resetAllConfirmWipesEveryShopTabAllResearchAndCurrencies() {
        fattenProgression()
        val menu = launchMenu()
        row(menu, "Reset All").performClick()
        clickDialog(DialogInterface.BUTTON_POSITIVE)

        for (u in Upgrade.entries) assertEquals(u.name, 0, save.level(u))
        assertTrue(save.uwUnlockOrder.isEmpty())
        assertTrue(save.uwStats.isEmpty())
        assertTrue(save.uwPlus.isEmpty())
        assertEquals(0, save.enhancement)
        for (p in ResearchProject.entries) assertEquals(p.name, 0, save.level(p))
        assertTrue(save.autoRestart)
        assertTrue(save.backgroundPlay)
        assertEquals(0, save.speedIndex)
        // 1.3.58: debug Reset All is a full wipe, so currencies, best wave and research slots go back to fresh too.
        assertEquals(0.0, save.ember, 0.0)
        assertEquals(0L, save.diamonds)
        assertEquals(0L, save.mithril)
        assertEquals(0, save.bestWave)
        assertEquals(4, save.researchSlotsUnlocked)   // 1.3.67 Burnished Gold UI: fresh saves start with the 4 free Research Bays

        val disk = SaveStore(ctx).load()
        for (u in Upgrade.entries) assertEquals(u.name, 0, disk.level(u))
        for (p in ResearchProject.entries) assertEquals(p.name, 0, disk.level(p))
        assertEquals(0, disk.enhancement)

        // Every shop row of all home tabs reports level 0 (locked Ancients stay locked; research slots/toggles skipped).
        val home = Robolectric.buildActivity(MainMenuActivity::class.java).setup().get()
        for (t in NavTab.entries) {
            home.v("nav:${t.name}").performClick(); home.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
            if (t.name in WorkshopUiKit.tabNames) {
                for (u in Upgrade.ofTab(com.toasteralley.emberwatch.core.WorkshopTab.valueOf(t.name))) {
                    // Hidden-until-unlocked: after a full wipe only the Stage 1 starters are shown (Lv 0); the rest are absent.
                    if (u in StageUnlocks.STARTERS) {
                        assertEquals("${t.label} / ${u.label}: level 0", "Lv 0", with(WorkshopUiKit) { home.levelShown(u) })
                    } else {
                        // Dec 26, 2026: after a full wipe the non-starters are shown locked, waiting for their Ember unlock.
                        val tile = home.window.decorView.findViewWithTag<android.view.View>("ws:${u.name}")
                        assertTrue("${t.label} / ${u.label}: locked tile is shown", tile != null)
                        assertEquals("${t.label} / ${u.label}: locked", "Locked", with(WorkshopUiKit) { home.levelShown(u) })
                        assertFalse("${t.label} / ${u.label}: not unlocked", com.toasteralley.emberwatch.core.WorkshopUnlocks.isUnlocked(u, save))
                    }
                }
                home.v("progressionClose").performClick()
                continue
            }
            if (t == NavTab.RESEARCH) {
                // A full wipe closes the Research Bay again until Stage 1 Wave 40.
                assertFalse(StageUnlocks.researchBayOpen(save))
                assertNull("no research bays after a full wipe", home.window.decorView.findViewWithTag<android.view.View>("bay:0"))
                home.v("progressionClose").performClick()
                continue
            }
            val rows = home.panel().rowCards()
            assertTrue("${t.label}: rows present", rows.isNotEmpty())
            for (r in rows.filter { it.tag != "‹ Bays" }) {
                val title = r.tag as String
                val text = r.buttons().single().text.toString()
                if (t == NavTab.ANCIENTS) {
                    assertTrue("$title: locked or level 0 (was '$text')",
                        (text.startsWith("Lv 0 / ") || text == "Lv 0") || title.contains("locked", ignoreCase = true) || text.contains("Unlock") || text == "Unlock" || Regex("""[\d,]+ Mithril""").matches(text))   // 1.3.68: locked unlock tiles show the Mithril price
                } else {
                    assertTrue("${t.label} / $title: level 0 (was '$text')", text.startsWith("Lv 0 / ") || text == "Lv 0")
                }
            }
            home.v("progressionClose").performClick()
        }
        home.v("nav:RESEARCH").performClick(); home.window.decorView.findViewWithTag<android.view.View>("bay:0")?.performClick()
        val researchBits = textsOf(home.panel())
        assertFalse("research should not show a levelled project", researchBits.any { Regex("""Lv [1-9]""").containsMatchIn(it) })
    }

    private fun textsOf(root: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(v: View) {
            if (v is TextView) out += v.text.toString()
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root); return out
    }

    private fun clickDialog(button: Int) {
        shadowOf(android.os.Looper.getMainLooper()).idle()
        val d = ShadowDialog.getLatestDialog()
        assertNotNull("confirm dialog", d)
        assertTrue(d.isShowing)
        val alert = d as AlertDialog
        val btn = alert.getButton(button)
        assertNotNull("dialog button $button", btn)
        btn.performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()
    }

}
