package com.toasteralley.emberwatch.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette

/**
 * Base for the progression menus (Workshop, Ancients, Diamond Perks,
 * Enhancement, Research Bay, Store, Settings). Layout is built in code: a header
 * with balances and a scrolling list of rows; [build] repopulates the list.
 */
abstract class ListScreenActivity : AppCompatActivity() {
    protected val app get() = EmberwatchApp.instance
    protected val save get() = app.save
    protected lateinit var list: LinearLayout
    private lateinit var header: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    /** Override > 0 to rebuild periodically (e.g. research timers). */
    protected open val refreshMs: Long = 0
    private val ticker = object : Runnable {
        override fun run() { onTick(); build(); handler.postDelayed(this, refreshMs) }
    }

    abstract val screenTitle: String
    /** Screen backdrop; the Workshop overrides it with its tinted ember-brown. */
    open val backdrop: Int get() = Palette.BG
    abstract fun buildRows()
    open fun onTick() {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(backdrop)
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        header = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(header)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(24)) }
        root.addView(ScrollView(this).apply { addView(list) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        edgeToEdge(root)
    }

    override fun onResume() {
        super.onResume()
        app.tickResearch()
        build()
        if (refreshMs > 0) handler.postDelayed(ticker, refreshMs)
    }

    override fun onPause() { super.onPause(); handler.removeCallbacks(ticker); app.persist() }

    fun build() {
        header.removeAllViews()
        header.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(emberButton("‹ Back") { finish() })
            addView(label("  $screenTitle", 22f, Palette.EMBER, bold = true).apply { gravity = android.view.Gravity.CENTER_VERTICAL },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
        })
        header.addView(label("Ember ${NumberFormat.compact(save.ember)}   Diamonds ${"%,d".format(save.diamonds)}   Mithril ${save.mithril}   Best wave ${save.bestWave}",
            13f, Palette.LINE).apply { setPadding(0, dp(8), 0, dp(4)) })
        list.removeAllViews()
        buildRows()
    }

    protected fun section(text: String) { list.addView(label(text, 13f, Palette.TEXT_DIM, bold = true).apply { setPadding(0, dp(16), 0, 0) }) }
    protected fun note(text: String) { list.addView(label(text, 13f, Palette.TEXT_DIM).apply { setPadding(0, dp(8), 0, 0) }) }
    protected fun addRow(title: String, desc: String, action: String?, enabled: Boolean = true, dim: Boolean = false, danger: Boolean = false,
                         hold: com.toasteralley.emberwatch.ui.Hold? = null, onClick: () -> Unit = {}) =
        list.addView(row(title, desc, action, enabled, dim, danger, hold, onHoldEnd = { app.persist(); build() }) { onClick(); app.persist(); build() })
    /** Segmented x1/x10/x25/x50/x100/Max toggle for [panel]; the choice is saved per panel. */
    protected fun addBulkSelector(panel: com.toasteralley.emberwatch.core.BulkPanel) {
        list.addView(bulkSelector(save.bulkTier(panel)) { save.setBulkTier(panel, it); app.persist(); build() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
    }
    /** Rows go into this screen's list; clicks persist and rebuild. */
    protected val sink: RowSink = object : RowSink {
        override fun note(text: String) { this@ListScreenActivity.note(text) }
        override fun section(text: String) { this@ListScreenActivity.section(text) }
        override fun row(title: String, desc: String, action: String?, enabled: Boolean, dim: Boolean, hold: com.toasteralley.emberwatch.ui.Hold?, onClick: () -> Unit) { addRow(title, desc, action, enabled, dim, hold = hold, onClick = onClick) }
        override fun progress(fraction: Double) {
            list.addView(android.widget.ProgressBar(this@ListScreenActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 1000; progress = (fraction * 1000).toInt().coerceIn(0, 1000)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)))
        }
        override fun groupHeader(title: String, tag: String, expanded: Boolean, onClick: () -> Unit) {
            list.addView(ResearchRows.groupHeaderView(this@ListScreenActivity, title, tag))
        }
        override fun custom(view: android.view.View) { list.addView(view) }
    }
    protected fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
