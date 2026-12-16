package com.toasteralley.emberwatch.startup

import android.app.Activity
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.Upgrade
import com.toasteralley.emberwatch.core.WorkshopGrid
import com.toasteralley.emberwatch.core.WorkshopTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.robolectric.Shadows.shadowOf

/** Shared helpers for the Workshop tile grid (tiles "ws:NAME", buy amount "bulkCycle"). Since 1.3.59 a tile tap buys directly. */
internal object WorkshopUiKit {
    val tabNames = WorkshopTab.entries.map { it.name }

    fun Activity.find(tag: String): View = window.decorView.findViewWithTag<View>(tag).also { assertNotNull("missing $tag", it) }

    fun Activity.tile(u: Upgrade): View = find("ws:${u.name}")

    fun View.textOf(tag: String): String? = findViewWithTag<TextView>(tag)?.text?.toString()

    fun View.allTexts(): List<String> {
        val out = mutableListOf<String>()
        fun walk(v: View) { if (v is TextView) out += v.text.toString(); if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(this); return out
    }

    fun Activity.levelShown(u: Upgrade): String = tile(u).textOf("wsLevel")!!

    /** Taps the tile once, which buys the selected amount directly (1.3.59: no details pop-up). */
    fun Activity.buyViaPopup(u: Upgrade) {
        tile(u).performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** No details pop-up exists any more (1.3.59); kept so older call sites stay readable. */
    fun Activity.closePopup() {}

    /** No upgrade pop-up of any kind is on screen. */
    fun Activity.assertNoPopup(where: String) {
        for (tag in listOf("wsPopup", "wsPopupCard", "wsBuy", "researchStartDialog", "finishNowDialog"))
            assertNull("$where: unexpected pop-up $tag", window.decorView.findViewWithTag<View>(tag))
    }

    /** Cycles the buy-amount button until it reads "Buy [label]" ("x1", "x10", ... "MAX"). */
    fun Activity.selectTier(label: String) {
        repeat(7) {
            val b = find("bulkCycle") as TextView
            if (b.text.toString() == "Buy $label") return
            b.performClick()
        }
        fail("buy amount never reached $label")
    }

    /** Every tile of [tab]: name, "Lv N" without a denominator, value, and either a cost or gold MAXED. */
    fun Activity.assertWorkshopTiles(tab: WorkshopTab, where: String) {
        val save = EmberwatchApp.instance.save
        val grid = find("wsGrid")
        assertFalse("$where: no → on tiles", grid.allTexts().any { it.contains("→") })
        for (u in Upgrade.ofTab(tab)) {
            val t = tile(u)
            assertEquals("$where / ${u.label}: name", u.label, t.textOf("wsName"))
            val lv = t.textOf("wsLevel")!!
            assertTrue("$where / ${u.label}: level '$lv' has no denominator", Regex("""Lv \d+""").matches(lv))
            assertEquals(WorkshopGrid.levelLabel(save.level(u)), lv)
            assertFalse("$where / ${u.label}: no '/' anywhere", t.allTexts().any { Regex("""\d+\s*/\s*\d+""").containsMatchIn(it) })
            assertTrue("$where / ${u.label}: value", !t.textOf("wsValue").isNullOrBlank())
            assertTrue("$where / ${u.label}: tappable", t.isClickable)
            if (WorkshopGrid.isMaxed(u, save)) {
                assertEquals("MAXED", t.textOf("wsMaxed")); assertNull("maxed shows no cost", t.textOf("wsCost"))
            } else {
                assertTrue("$where / ${u.label}: cost", !t.textOf("wsCost").isNullOrBlank()); assertNull(t.textOf("wsMaxed"))
            }
        }
    }
}
