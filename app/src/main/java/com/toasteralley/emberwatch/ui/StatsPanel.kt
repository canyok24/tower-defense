package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.EmberMultipliers
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.RunRecord
import com.toasteralley.emberwatch.core.StatRow
import com.toasteralley.emberwatch.core.StatSection
import com.toasteralley.emberwatch.core.Stats
import com.toasteralley.emberwatch.core.StatsContext
import com.toasteralley.emberwatch.core.StatsReport
import com.toasteralley.emberwatch.core.Ultimates
import com.toasteralley.emberwatch.core.WaveSeries

/** Report data for one tab. [core] is the five headline numbers. */
class StatsPage(val core: List<StatRow>, val sections: List<StatSection>, val note: String = "")

/**
 * Full-screen Stats panel: a ~90% opaque dark backdrop ([Stats.PANEL_SCRIM]) over the whole
 * screen so the game is faintly visible, readable cards on top. Tabs This Run / Lifetime /
 * History; collapsible sections; History run detail with an outline line chart.
 * Close with the X, back, or a swipe down from the top of the list.
 */
@SuppressLint("ViewConstructor")
class StatsPanelView(context: Context, private val host: Host) : FrameLayout(context) {
    interface Host {
        /** Lazily computed; null when no run is in progress. */
        fun runPage(): StatsPage?
        fun lifetimePage(): StatsPage
        fun history(): List<RunRecord>
        fun onCloseRequested()
        fun subtitle(): String
    }

    enum class Tab(val label: String) { RUN("This Run"), LIFETIME("Lifetime"), HISTORY("History") }

    var tab = Tab.RUN
    private var historyIndex = -1
    private val title = context.label("STATS", 22f, Palette.CORAL, bold = true)
    private val subtitle = context.label("", 12f, Palette.TEXT_DIM)
    private val tabRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, context.dp(32)) }
    private val scroll = ScrollView(context).apply { addView(content); isFillViewport = true }
    private var downY = 0f
    private var swiping = false

    init {
        tag = "statsPanel"
        setBackgroundColor(Stats.PANEL_SCRIM)
        isClickable = true; isFocusable = true      // swallow touches: nothing reaches the game behind
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(context.dp(16), context.dp(12), context.dp(16), 0)
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(title); addView(subtitle)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(context.emberButton("✕") { host.onCloseRequested() }.apply {
                tag = "statsClose"; contentDescription = "Close stats"; minWidth = context.dp(48); minimumWidth = context.dp(48)
            })
        }
        col.addView(header)
        col.addView(context.label("Swipe down or press back to close", 11f, Palette.TEXT_DIM).apply { setPadding(0, context.dp(2), 0, context.dp(6)) })
        col.addView(tabRow)
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        addView(col, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** Swipe down (from the top of the list or on the header) closes the panel. */
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downY = ev.y; swiping = false }
            MotionEvent.ACTION_MOVE -> {
                val dy = ev.y - downY
                if (!swiping && dy > context.dp(SWIPE_DP) && !scroll.canScrollVertically(-1)) {
                    swiping = true
                    host.onCloseRequested()
                    return true
                }
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean { super.onTouchEvent(event); return true }

    /** Rebuilds the visible tab, keeping the scroll position. */
    fun refresh() {
        val y = scroll.scrollY
        subtitle.text = host.subtitle()
        buildTabs()
        content.removeAllViews()
        when (tab) {
            Tab.RUN -> host.runPage()?.let { page(it) } ?: content.addView(context.label("No run in progress. Start a Battle to see This Run.", 14f, Palette.TEXT_DIM).apply { setPadding(0, context.dp(16), 0, 0) })
            Tab.LIFETIME -> page(host.lifetimePage())
            Tab.HISTORY -> history()
        }
        scroll.post { scroll.scrollTo(0, y) }
    }

    private fun buildTabs() {
        tabRow.removeAllViews()
        for (t in Tab.entries) {
            tabRow.addView(context.emberButton(t.label, t != tab) { tab = t; historyIndex = -1; scroll.scrollTo(0, 0); refresh() }.apply {
                textSize = 13f; tag = "statsTab:${t.label}"
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(4) })
        }
    }

    private fun page(p: StatsPage) {
        if (p.note.isNotEmpty()) content.addView(context.label(p.note, 12f, Palette.STEEL_LIGHT).apply { setPadding(0, context.dp(8), 0, 0) })
        content.addView(coreCard(p.core))
        for (s in p.sections) content.addView(sectionCard(s))
    }

    private fun coreCard(rows: List<StatRow>) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        background = roundedBg(Stats.PANEL_CARD, Palette.STEEL, context.dp(12).toFloat())
        setPadding(context.dp(8), context.dp(10), context.dp(8), context.dp(10))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(10) }
        for (r in rows) addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(context.label(r.value, 16f, Palette.TEXT, bold = true).apply { gravity = Gravity.CENTER })
            addView(context.label(r.label, 11f, Palette.TEXT_DIM).apply { gravity = Gravity.CENTER })
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun sectionCard(s: StatSection): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBg(Stats.PANEL_CARD, 0xFF223040.toInt(), context.dp(12).toFloat())
        setPadding(context.dp(14), context.dp(10), context.dp(14), context.dp(10))
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(8) }
        val open = s.title !in collapsed
        val head = context.label((if (open) "▾  " else "▸  ") + s.title, 15f, Palette.CORAL, bold = true).apply {
            tag = "statsSection:${s.title}"; contentDescription = s.title
            setPadding(0, context.dp(4), 0, context.dp(4))
            setOnClickListener { if (s.title in collapsed) collapsed -= s.title else collapsed += s.title; refresh() }
        }
        addView(head)
        if (open) for (r in s.rows) addView(if (r.header) context.label(r.label.uppercase(), 11f, Palette.STEEL_LIGHT, bold = true).apply {
            tag = "statsGroup:${s.title}/${r.label}"; setPadding(0, context.dp(10), 0, context.dp(2))
        } else statLine(r))
    }

    private fun statLine(r: StatRow) = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, context.dp(3), 0, context.dp(3))
        addView(context.label(r.label, 13f, Palette.TEXT_DIM), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(context.label(r.value, 13f, Palette.TEXT).apply { gravity = Gravity.END },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f))
    }

    private fun history() {
        val runs = host.history()
        if (runs.isEmpty()) { content.addView(context.label("No finished runs yet. The last ${Stats.HISTORY_CAP} runs are kept here.", 14f, Palette.TEXT_DIM).apply { setPadding(0, context.dp(16), 0, 0) }); return }
        val sel = runs.getOrNull(historyIndex)
        if (sel == null) {
            content.addView(context.label("Last ${runs.size} of up to ${Stats.HISTORY_CAP} runs, newest first. Tap a run for details.", 12f, Palette.TEXT_DIM).apply { setPadding(0, context.dp(8), 0, 0) })
            for ((i, r) in runs.withIndex().reversed()) {
                content.addView(context.row(StatsReport.historyTitle(r), StatsReport.historySummary(r), "View", true) { historyIndex = i; scroll.scrollTo(0, 0); refresh() })
            }
            return
        }
        content.addView(context.emberButton("‹ All runs") { historyIndex = -1; refresh() }.apply { tag = "statsHistoryBack" },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(8) })
        content.addView(context.label("Damage per wave (coral), damage taken (steel), health (gold dashed)", 12f, Palette.TEXT_DIM).apply { setPadding(0, context.dp(10), 0, context.dp(4)) })
        content.addView(StatsChartView(context, sel.series).apply { tag = "statsChart" },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(180)))
        for (s in StatsReport.historyDetail(sel)) content.addView(sectionCard(s))
    }

    companion object {
        const val SWIPE_DP = 90
        /** Collapsed section titles, remembered for the app session. */
        val collapsed = mutableSetOf<String>()
    }
}

/** Outline-only line chart of a run's wave-by-wave damage dealt and taken. */
@SuppressLint("ViewConstructor")
class StatsChartView(context: Context, private val series: WaveSeries) : View(context) {
    private val d = resources.displayMetrics.density
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1f * d; color = Palette.STEEL }
    private val dealt = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f * d; color = Palette.CORAL; strokeJoin = Paint.Join.ROUND }
    private val taken = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * d; color = Palette.STEEL_LIGHT; strokeJoin = Paint.Join.ROUND }
    private val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * d; color = Palette.GOLD; pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f * d, 4f * d), 0f) }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT_DIM; textSize = 10f * d; typeface = Fonts.ui() }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val l = 4f * d; val t = 14f * d; val r = width - 4f * d; val b = height - 14f * d
        c.drawRect(l, t, r, b, axis)
        val n = series.points
        if (n < 1) { c.drawText("No waves cleared", l + 6 * d, (t + b) / 2, txt); return }
        var max = 0.0
        for (i in 0 until n) { if (series.dealt[i] > max) max = series.dealt[i]; if (series.taken[i] > max) max = series.taken[i] }
        if (max <= 0 || !max.isFinite()) max = 1.0
        fun line(v: DoubleArray, p: Paint) {
            path.reset()
            for (i in 0 until n) {
                val x = if (n == 1) (l + r) / 2 else l + (r - l) * i / (n - 1)
                val y = b - ((v[i] / max).coerceIn(0.0, 1.0) * (b - t)).toFloat()
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            c.drawPath(path, p)
        }
        var hmax = 0.0; for (i in 0 until n) if (series.health[i] > hmax) hmax = series.health[i]
        if (hmax > 0) { val s = max; max = hmax; line(series.health, hp); max = s }
        line(series.taken, taken); line(series.dealt, dealt)
        c.drawText("max ${StatsReport.n(max)}", l, t - 3 * d, txt)
        c.drawText("${series.wavesRepresented} waves", l, height - 2f * d, txt)
    }
}

/**
 * Stats outside a run (management override "Open Stats"): the same full-screen panel over the
 * main background. This Run shows the in-progress run if one is registered in StatsSession.
 */
class StatsActivity : AppCompatActivity(), StatsPanelView.Host {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    private lateinit var panel: StatsPanelView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = FrameLayout(this).apply { setBackgroundColor(Palette.BG) }
        panel = StatsPanelView(this, this).apply { tab = StatsPanelView.Tab.LIFETIME }
        root.addView(panel, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        setContentView(root)
        edgeToEdge(root)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() { finish() } })
    }

    override fun onResume() { super.onResume(); panel.refresh() }

    fun context(): StatsContext = StatsUi.context(app, save.liveStats)
    override fun runPage(): StatsPage? = null
    override fun lifetimePage() = StatsUi.lifetimePage(save.lifetime, context())
    override fun history(): List<RunRecord> = save.lifetime.history
    override fun onCloseRequested() = finish()
    override fun subtitle() = "Lifetime and history · Live stats ${if (save.liveStats) "on" else "off"}"
}

/** Shared page builders for the in-run panel and [StatsActivity]. */
object StatsUi {
    fun context(app: EmberwatchApp, live: Boolean, wave: Int = 1, cash: Double = 0.0, dps: Double = 0.0, inProgress: Boolean = false): StatsContext {
        val s = app.save
        val owned = app.owned
        return StatsContext(
            wave = wave, cash = cash, currentDps = dps, inProgress = inProgress,
            ownedPacks = owned.count { it in com.toasteralley.emberwatch.core.Products.IDS },
            packMultiplier = EmberMultipliers.packs(owned), mithrilBalance = s.mithril,
            uwUnlocked = Ultimates.unlockedCount(s), uwPlus = Ultimates.plusCount(s),
            enhancementLevel = s.enhancement, bestWave = s.bestWave, liveStats = live,
            milestones = (1..5).map { s.stageMilestonesClaimed[it] ?: 0 },
            bestRun = s.lifetime.history.maxByOrNull { it.damage },
        )
    }
    fun lifetimePage(l: com.toasteralley.emberwatch.core.LifetimeStats, ctx: StatsContext) =
        StatsPage(StatsReport.coreLifetime(l), StatsReport.lifetime(l, ctx),
            "Totals of finished runs. Runs in progress are added when they end.")
}
