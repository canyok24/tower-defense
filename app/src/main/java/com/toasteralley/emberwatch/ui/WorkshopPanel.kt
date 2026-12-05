package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.WorkshopTab

/**
 * Workshop as a pop-up panel on the main menu: ASSAULT / SHIELD / LEDGER tabs with the same rows
 * as the Workshop screen ([WorkshopRows]). The card is capped to the screen and its list scrolls,
 * so it fits small portrait phones. Closes with X, back (host calls [close]) or a tap outside.
 */
@SuppressLint("ViewConstructor")
class WorkshopPanel(private val activity: Activity, private val onClosed: () -> Unit = {}) : FrameLayout(activity) {
    var tab = WorkshopTab.ASSAULT
        private set
    private val balance = activity.label("", 13f, Palette.TEXT_DIM)
    private val tabs = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
    private val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, activity.dp(8)) }
    private val scroll = ScrollView(activity).apply { addView(list); tag = "workshopScroll" }
    val isOpen get() = visibility == View.VISIBLE

    init {
        tag = "workshopPanel"
        visibility = View.GONE
        setBackgroundColor(0xB30B0E13.toInt())
        isClickable = true
        setOnClickListener { close() }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; tag = "workshopCard"; isClickable = true
            background = roundedBg(Palette.BG_PANEL, Palette.STEEL, activity.dp(14).toFloat())
            setPadding(activity.dp(14), activity.dp(10), activity.dp(14), activity.dp(12))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(activity.label("Workshop", 20f, Palette.CORAL, bold = true)); addView(balance)
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(activity.label("✕", 20f, Palette.TEXT).apply {
                    tag = "workshopClose"; contentDescription = "Close Workshop"
                    gravity = Gravity.CENTER; minWidth = activity.dp(44); minHeight = activity.dp(44)
                    setOnClickListener { close() }
                })
            })
            addView(tabs, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(6) })
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        // Fill the screen minus margins: the list scrolls inside the card on any phone height.
        addView(card, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
            val m = activity.dp(14); setMargins(m, activity.dp(32), m, activity.dp(32))
        })
    }

    fun open() { rebuild(); visibility = View.VISIBLE }
    fun close() { if (!isOpen) return; visibility = View.GONE; onClosed() }
    fun selectTab(t: WorkshopTab) { tab = t; scroll.scrollTo(0, 0); rebuild() }

    fun rebuild() {
        val app = EmberwatchApp.instance
        balance.text = "Ember ${NumberFormat.compact(app.save.ember)}"
        tabs.removeAllViews()
        for (t in WorkshopTab.entries) tabs.addView(activity.emberButton(t.label, t != tab) { selectTab(t) }.apply {
            textSize = 12f; tag = "workshopTab:${t.label}"
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = activity.dp(4) })
        val y = scroll.scrollY
        list.removeAllViews()
        WorkshopRows.build(tab, object : WorkshopRows.Sink {
            override fun note(text: String) { list.addView(activity.label(text, 13f, Palette.TEXT_DIM).apply { setPadding(0, activity.dp(8), 0, 0) }) }
            override fun row(title: String, desc: String, action: String?, enabled: Boolean, onClick: () -> Unit) {
                list.addView(activity.row(title, desc, action, enabled) { onClick(); app.persist(); rebuild() })
            }
        })
        scroll.post { scroll.scrollTo(0, y) }
    }
}
