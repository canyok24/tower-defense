package com.toasteralley.emberwatch.ui

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.toasteralley.emberwatch.core.BonusSource
import com.toasteralley.emberwatch.core.HubBonusBreakdown
import com.toasteralley.emberwatch.core.HubSidebarState
import com.toasteralley.emberwatch.core.Palette
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Ember-shaded segment colours for the bonus bar, all warm (no purple / blue). */
private val SEGMENT_COLORS = intArrayOf(
    0xFFFF7A1A.toInt(), 0xFFF6E7CC.toInt(), 0xFFC9540C.toInt(), 0xFFD8A55E.toInt(),
    0xFFFFA552.toInt(), 0xFF8E4A1C.toInt(), 0xFFB9A98A.toInt(),
)

// =====================================================================  Sidebar glyphs
enum class HubGlyph { GEAR, TROPHY, MAIL, PALETTE, MENU, GUILD, STORE, FLASK }

/** Draws one crisp outlined hub icon in Ember / Cream strokes. */
class HubGlyphView(context: Context, private val glyph: HubGlyph, private val color: Int = Palette.TEXT) : View(context) {
    /**
     * Bottom-bar STORE: draw the storefront enlarged and optically centred so it fills its box like the
     * Workshop icon. The raw glyph spans only ~82% of the box height (stroke edges about -0.40 s to +0.42 s
     * around the centre), so it is scaled up and nudged up by 0.01 s.
     */
    var fillView: Boolean = false
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; this.color = color
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val cx = width / 2f; val cy = height / 2f
        p.strokeWidth = s * 0.075f
        p.color = color
        path.reset()
        val scaled = fillView && glyph == HubGlyph.STORE
        if (scaled) {
            c.save()
            c.translate(cx, cy)
            c.scale(STORE_FILL_SCALE, STORE_FILL_SCALE)
            c.translate(-cx, -cy - s * 0.01f)
            // Keep the outline weight close to the other bottom-bar glyphs instead of thickening it fully.
            p.strokeWidth = s * 0.075f / STORE_FILL_SCALE * 1.1f
        }
        when (glyph) {
            HubGlyph.GEAR -> {
                // Ring with eight radial teeth.
                c.drawCircle(cx, cy, s * 0.27f, p)
                c.drawCircle(cx, cy, s * 0.10f, p)
                val tw = p.strokeWidth
                p.strokeWidth = s * 0.11f
                for (i in 0 until 8) {
                    val t = (Math.PI * i / 4).toFloat()
                    c.drawLine(cx + cos(t) * s * 0.28f, cy + sin(t) * s * 0.28f, cx + cos(t) * s * 0.41f, cy + sin(t) * s * 0.41f, p)
                }
                p.strokeWidth = tw
            }
            HubGlyph.TROPHY -> {
                val w = s * 0.46f; val top = cy - s * 0.38f; val bot = cy + s * 0.06f
                path.moveTo(cx - w / 2, top); path.lineTo(cx + w / 2, top)
                path.cubicTo(cx + w / 2, bot, cx + w * 0.2f, bot + s * 0.1f, cx, bot + s * 0.1f)
                path.cubicTo(cx - w * 0.2f, bot + s * 0.1f, cx - w / 2, bot, cx - w / 2, top)
                c.drawPath(path, p)
                // handles
                c.drawArc(RectF(cx - w / 2 - s * 0.16f, top + s * 0.02f, cx - w / 2 + s * 0.06f, top + s * 0.26f), 90f, 180f, false, p)
                c.drawArc(RectF(cx + w / 2 - s * 0.06f, top + s * 0.02f, cx + w / 2 + s * 0.16f, top + s * 0.26f), 270f, 180f, false, p)
                c.drawLine(cx, bot + s * 0.1f, cx, cy + s * 0.3f, p)
                c.drawLine(cx - s * 0.2f, cy + s * 0.36f, cx + s * 0.2f, cy + s * 0.36f, p)
                c.drawLine(cx - s * 0.12f, cy + s * 0.3f, cx + s * 0.12f, cy + s * 0.3f, p)
            }
            HubGlyph.MAIL -> {
                val l = cx - s * 0.4f; val r = cx + s * 0.4f; val t = cy - s * 0.28f; val b = cy + s * 0.28f
                c.drawRoundRect(RectF(l, t, r, b), s * 0.06f, s * 0.06f, p)
                path.moveTo(l + s * 0.03f, t + s * 0.04f); path.lineTo(cx, cy + s * 0.06f); path.lineTo(r - s * 0.03f, t + s * 0.04f)
                c.drawPath(path, p)
            }
            HubGlyph.PALETTE -> {
                val rect = RectF(cx - s * 0.42f, cy - s * 0.38f, cx + s * 0.42f, cy + s * 0.38f)
                path.addArc(rect, 40f, 300f)
                // thumb hole notch
                path.cubicTo(cx + s * 0.1f, cy + s * 0.36f, cx + s * 0.02f, cy + s * 0.12f, cx + s * 0.2f, cy + s * 0.08f)
                path.cubicTo(cx + s * 0.36f, cy + s * 0.04f, cx + s * 0.44f, cy + s * 0.2f, cx + s * 0.32f, cy + s * 0.27f)
                c.drawPath(path, p)
                fill.color = color
                c.drawCircle(cx - s * 0.18f, cy - s * 0.14f, s * 0.055f, fill)
                c.drawCircle(cx + s * 0.04f, cy - s * 0.24f, s * 0.055f, fill)
                c.drawCircle(cx + s * 0.22f, cy - s * 0.1f, s * 0.055f, fill)
                c.drawCircle(cx - s * 0.24f, cy + s * 0.1f, s * 0.055f, fill)
            }
            HubGlyph.GUILD -> {
                // Guild banner: a pole with a swallow-tailed pennant and an ember star.
                val px = cx - s * 0.3f
                c.drawLine(px, cy - s * 0.4f, px, cy + s * 0.4f, p)
                path.moveTo(px, cy - s * 0.36f)
                path.lineTo(cx + s * 0.38f, cy - s * 0.36f)
                path.lineTo(cx + s * 0.24f, cy - s * 0.12f)
                path.lineTo(cx + s * 0.38f, cy + s * 0.12f)
                path.lineTo(px, cy + s * 0.12f)
                c.drawPath(path, p)
                fill.color = color
                c.drawCircle(cx + s * 0.02f, cy - s * 0.12f, s * 0.06f, fill)
            }
            HubGlyph.STORE -> {
                // Storefront: awning with a scalloped edge over a shop front with a door.
                val l = cx - s * 0.38f; val r = cx + s * 0.38f
                path.moveTo(l, cy - s * 0.12f); path.lineTo(l + s * 0.08f, cy - s * 0.36f)
                path.lineTo(r - s * 0.08f, cy - s * 0.36f); path.lineTo(r, cy - s * 0.12f)
                c.drawPath(path, p)
                for (i in 0 until 3) {
                    val x0 = l + (r - l) * i / 3f; val x1 = l + (r - l) * (i + 1) / 3f
                    c.drawArc(RectF(x0, cy - s * 0.2f, x1, cy - s * 0.04f), 0f, 180f, false, p)
                }
                c.drawRect(RectF(l + s * 0.05f, cy - s * 0.04f, r - s * 0.05f, cy + s * 0.38f), p)
                c.drawRect(RectF(cx - s * 0.08f, cy + s * 0.12f, cx + s * 0.08f, cy + s * 0.38f), p)
            }
            HubGlyph.FLASK -> {
                // Research Bay: conical flask with a neck and a liquid line.
                path.moveTo(cx - s * 0.1f, cy - s * 0.38f); path.lineTo(cx - s * 0.1f, cy - s * 0.12f)
                path.lineTo(cx - s * 0.36f, cy + s * 0.32f)
                path.quadTo(cx - s * 0.38f, cy + s * 0.4f, cx - s * 0.28f, cy + s * 0.4f)
                path.lineTo(cx + s * 0.28f, cy + s * 0.4f)
                path.quadTo(cx + s * 0.38f, cy + s * 0.4f, cx + s * 0.36f, cy + s * 0.32f)
                path.lineTo(cx + s * 0.1f, cy - s * 0.12f); path.lineTo(cx + s * 0.1f, cy - s * 0.38f)
                c.drawPath(path, p)
                c.drawLine(cx - s * 0.16f, cy - s * 0.38f, cx + s * 0.16f, cy - s * 0.38f, p)
                c.drawLine(cx - s * 0.22f, cy + s * 0.16f, cx + s * 0.22f, cy + s * 0.16f, p)
            }
            HubGlyph.MENU -> {
                for (i in -1..1) c.drawLine(cx - s * 0.22f, cy + i * s * 0.18f, cx + s * 0.22f, cy + i * s * 0.18f, p)
            }
        }
        if (scaled) c.restore()
    }

    companion object {
        /** Enlargement of the bottom-bar STORE glyph: ~0.82 of the box becomes ~0.97. */
        const val STORE_FILL_SCALE = 1.18f
    }
}

// =====================================================================  Sliding sidebar
/**
 * Right-edge sliding sidebar for the hub. A narrow vertical gauge tab sits on the right edge; tapping it opens the
 * panel, dragging it right pulls the panel out under the finger. The panel reveals its icon buttons top-down.
 * On release the panel snaps open or closed (a fling wins). While open, a swipe left on the panel, a tap on the
 * dimmed area outside, the tab, or Back closes it.
 *
 * Touches outside the tab pass through while closed, so the hub underneath stays usable.
 * Tags: "hubSidebar", "hubSidebarTab", "hubSidebarPanel", "hubSidebarScrim", "sidebar:guild|mail|leaderboards|settings|workshop".
 *
 * Global outlined UI: the tab sits near the top of the right edge, just below the currency / gear row. Opening it pops
 * out only the outlined corner-cut icon tiles (Guild, Mail, Leaderboards, Settings, Workshop) beside the tab; there is
 * no full-height drawer box.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class HubSidebar(
    private val activity: Activity,
    private val onSettings: () -> Unit,
    private val onWorkshop: () -> Unit,
    private val onPlaceholder: (title: String, body: String) -> Unit,
    private val onGuild: () -> Unit,
) : FrameLayout(activity) {
    val state = HubSidebarState()
    private val panelWidth = activity.dp(PANEL_DP)
    private val tabWidth = activity.dp(TAB_W_DP)
    private val tabHeight = activity.dp(TAB_H_DP)
    private val touchSlop = ViewConfiguration.get(activity).scaledTouchSlop
    private var animator: ValueAnimator? = null
    private val icons = ArrayList<View>()

    private val scrim = View(activity).apply {
        tag = "hubSidebarScrim"; setBackgroundColor(0x00000000); alpha = 0f; visibility = View.GONE // compact slide-out: no full-screen dim
        setOnClickListener { close() }
    }
    private val panel = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL; tag = "hubSidebarPanel"
        // Pop-out icons only: the column itself has no background, each icon tile is its own outlined tile.
        background = null
        gravity = Gravity.CENTER_HORIZONTAL
        isClickable = true
    }
    private val tab = SidebarTab(activity).apply {
        tag = "hubSidebarTab"; contentDescription = "Menu"
        isClickable = true; isFocusable = true
        setOnClickListener { toggle() }
    }

    init {
        tag = "hubSidebar"
        clipChildren = false
        addView(scrim, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addIcon("research", "Research", HubGlyph.FLASK) { close(animated = false); onWorkshop() }
        // Legacy alias so existing callers/tests that look up "nav:RESEARCH" on the hub still open the Research Bay.
        panel.addView(View(activity).apply {
            tag = "nav:RESEARCH"; visibility = View.VISIBLE; alpha = 0f
            setOnClickListener { close(animated = false); onWorkshop() }
        }, LinearLayout.LayoutParams(0, 0))
        if (com.toasteralley.emberwatch.core.LaunchConfig.guildsAvailable(com.toasteralley.emberwatch.EmberwatchApp.instance.bypassGates)) addIcon("guild", "Guild", HubGlyph.GUILD) {
            close(animated = false); onGuild()
        }
        addIcon("mail", "Mail", HubGlyph.MAIL) {
            close(animated = false); onPlaceholder("Mail", "Your inbox is empty. Mail is coming soon.")
        }
        addIcon("leaderboards", "Leaderboards", HubGlyph.TROPHY) {
            close(animated = false); onPlaceholder("Leaderboards", "Leaderboards are coming soon.")
        }
        addIcon("settings", "Settings", HubGlyph.GEAR) { close(animated = false); onSettings() }
        addView(panel, LayoutParams(panelWidth, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.TOP).apply {
            topMargin = panelTop()
        })
        addView(tab, LayoutParams(tabWidth, tabHeight, Gravity.END or Gravity.TOP).apply { topMargin = topOffset() })
        panel.setOnTouchListener(PanelSwipe())
        tab.setOnTouchListener(TabDrag())
        applyProgress()
    }

    private fun addIcon(key: String, label: String, glyph: HubGlyph, onClick: () -> Unit) {
        val cell = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            tag = "sidebar:$key"; contentDescription = label
            isClickable = true; isFocusable = true
            background = TileKit.menuDrawable(activity.resources.displayMetrics.density, TileTone.TILE, cutDp = 9f)
            elevation = activity.dp(6).toFloat()
            // Shorter tiles (~45 dp) so the five-tile column stays compact and ends well above Battle.
            setPadding(0, activity.dp(4), 0, activity.dp(3))
            addView(HubGlyphView(activity, glyph, Palette.TEXT), LinearLayout.LayoutParams(activity.dp(23), activity.dp(23)))
            addView(activity.label(label, 9f, Palette.TEXT, bold = true).apply {
                gravity = Gravity.CENTER; maxLines = 1
                // Slim right-wall tiles: keep 3 dp clear of the gold border on each side, shrinking long names to fit.
                setPadding(activity.dp(3), 0, activity.dp(3), 0)
                androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 6, 9, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                includeFontPadding = false
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(2) })
            setOnClickListener { onClick() }
        }
        icons += cell
        panel.addView(cell, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            // Compressed stack: the tiles sit snugly together (3 dp between tiles) so they do not stretch down the screen.
            leftMargin = 0; rightMargin = 0; bottomMargin = activity.dp(TILE_GAP_DP)
        })
    }

    private var topInset = 0
    /** Top of the arrow tab measured from the top of this overlay; -1 until the EMBER BONUS card has been laid out. */
    private var alignedTop = -1

    /** The pop-out tiles sit directly underneath the right-edge arrow tab. */
    private fun panelTop() = topOffset() + tabHeight + activity.dp(PANEL_BELOW_TAB_DP)
    /** Level with the top edge of the EMBER BONUS card; before that card is laid out, just below the currency / gear row. */
    private fun topOffset() = if (alignedTop >= 0) alignedTop else topInset + activity.dp(TOP_GAP_DP)

    /**
     * Put the arrow tab on the same level as the EMBER BONUS card: the tab's top edge meets the card's top edge.
     * The position is taken from the card's laid-out place plus any scroll, so scrolling never moves the tab.
     */
    private fun alignTabToBonus() {
        val bonus = activity.window?.decorView?.findViewWithTag<View>("hubBonus") ?: return
        if (bonus.height <= 0 || !bonus.isAttachedToWindow || !isAttachedToWindow) return
        val b = IntArray(2); val s = IntArray(2)
        bonus.getLocationOnScreen(b); getLocationOnScreen(s)
        var scrolled = 0
        var p = bonus.parent
        while (p is View) { scrolled += (p as View).scrollY; p = (p as View).parent }
        val gear = activity.window?.decorView?.findViewWithTag<View>("gear")
        var minTop = topInset
        if (gear != null && gear.height > 0) {
            val g = IntArray(2); gear.getLocationOnScreen(g)
            minTop = maxOf(minTop, g[1] - s[1] + gear.height + activity.dp(8))
        }
        val target = maxOf(b[1] - s[1] + scrolled, minTop)
        if (target == alignedTop) return
        alignedTop = target
        (panel.layoutParams as LayoutParams).topMargin = panelTop()
        (tab.layoutParams as LayoutParams).topMargin = topOffset()
        panel.requestLayout(); tab.requestLayout()
    }

    private val alignListener = android.view.ViewTreeObserver.OnGlobalLayoutListener { alignTabToBonus() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalLayoutListener(alignListener)
        post { alignTabToBonus() }
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalLayoutListener(alignListener)
        super.onDetachedFromWindow()
    }
    /** Top inset so the Menu tab and the pop-out icons clear the status bar and sit below the currency / gear row. */
    fun applyTopInset(top: Int) {
        topInset = top
        (panel.layoutParams as LayoutParams).topMargin = panelTop()
        (tab.layoutParams as LayoutParams).topMargin = topOffset()
        panel.requestLayout(); tab.requestLayout()
    }

    val isOpen get() = state.targetOpen

    fun open(animated: Boolean = true) = settleTo(true, animated)
    fun close(animated: Boolean = true) = settleTo(false, animated)
    fun toggle() = settleTo(!state.targetOpen, true)

    private fun settleTo(open: Boolean, animated: Boolean) {
        animator?.cancel()
        if (open) state.open() else state.close()
        val target = if (open) 1f else 0f
        if (!animated) { state.setProgress(target); applyProgress(); return }
        // state.open()/close() already set progress to the end; animate from where the panel visually is.
        animateFrom(visualProgress, target)
    }

    private var visualProgress = 0f

    private fun animateFrom(from: Float, to: Float) {
        animator?.cancel()
        if (abs(from - to) < 0.001f) { state.setProgress(to); applyProgress(); return }
        animator = ValueAnimator.ofFloat(from, to).apply {
            duration = (HubSidebarState.ANIM_MS * abs(to - from)).toLong().coerceAtLeast(90L)
            interpolator = DecelerateInterpolator()
            addUpdateListener { state.setProgress(it.animatedValue as Float); applyProgress() }
            start()
        }
    }

    /** Preview helper: show the panel part-way through a slide. */
    fun previewProgress(p: Float) { animator?.cancel(); state.setProgress(p); applyProgress() }

    private fun applyProgress() {
        val p = state.progress
        visualProgress = p
        // Right edge. Closed: hidden off the right edge behind the tab. Open: floating just left of the Menu tab.
        // Open: flush against the right edge (0 dp in), underneath the arrow tab, so the tiles use the right gutter only.
        val openX = -activity.dp(OPEN_EDGE_DP).toFloat()
        panel.translationX = (panelWidth + activity.dp(OPEN_EDGE_DP)) * (1f - p) + openX * p
        panel.visibility = if (p <= 0f) View.INVISIBLE else View.VISIBLE
        tab.translationX = 0f
        tab.openAmount = p
        scrim.visibility = if (p <= 0f) View.GONE else View.VISIBLE
        scrim.alpha = p
        scrim.isClickable = p > 0f
        icons.forEachIndexed { i, v ->
            val r = state.iconReveal(i, icons.size)
            v.alpha = r
            v.translationX = (1f - r) * activity.dp(18)
        }
        tab.contentDescription = if (state.targetOpen) "Close menu" else "Menu"
    }

    /** Shared drag bookkeeping for the tab and the open panel. */
    private abstract inner class DragBase {
        var downX = 0f; var downY = 0f; var lastX = 0f; var moved = false; var horizontal = false
        var startProgress = 0f
        var tracker: VelocityTracker? = null

        fun down(e: MotionEvent) {
            animator?.cancel()
            downX = e.rawX; downY = e.rawY; lastX = e.rawX; moved = false; horizontal = false
            startProgress = state.progress
            tracker?.recycle(); tracker = VelocityTracker.obtain(); tracker?.addMovement(e)
        }

        /** Returns true once the gesture is recognised as a horizontal drag. */
        fun move(e: MotionEvent): Boolean {
            tracker?.addMovement(e)
            val dx = e.rawX - downX; val dy = e.rawY - downY
            val starting = !horizontal && abs(dx) > touchSlop && abs(dx) > abs(dy)
            if (starting) { horizontal = true; state.beginDrag() }
            if (horizontal) {
                // Right-edge menu: dragging left (negative dx) pulls the icons out.
                // Right-edge menu: dragging left (negative dx) pulls the icons out.
                // Once the drag is recognised, count the travel since the finger went down, so the touch slop is not
                // lost; on the slim 52 dp tiles that lost travel kept a drag past half from reaching half.
                state.dragBy(-(e.rawX - (if (starting) downX else lastX)), panelWidth.toFloat())
                applyProgress()
            }
            lastX = e.rawX
            moved = moved || abs(dx) > touchSlop || abs(dy) > touchSlop
            return horizontal
        }

        fun velocity(): Float {
            val t = tracker ?: return 0f
            t.computeCurrentVelocity(1000)
            return -t.xVelocity
        }
    }

    private inner class TabDrag : DragBase(), OnTouchListener {
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { down(e); parent?.requestDisallowInterceptTouchEvent(true) }
                MotionEvent.ACTION_MOVE -> move(e)
                MotionEvent.ACTION_UP -> {
                    if (horizontal) {
                        val open = state.release(velocity())
                        settleTo(open, true)
                    } else v.performClick()   // any non-drag release is a plain tap: toggles open/closed
                    tracker?.recycle(); tracker = null
                }
                MotionEvent.ACTION_CANCEL -> {
                    if (horizontal) settleTo(state.release(0f), true)
                    tracker?.recycle(); tracker = null
                }
            }
            return true
        }
    }

    private inner class PanelSwipe : DragBase(), OnTouchListener {
        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> down(e)
                MotionEvent.ACTION_MOVE -> move(e)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (horizontal) settleTo(state.release(velocity()), true)
                    tracker?.recycle(); tracker = null
                }
            }
            // Let taps reach the icon buttons; drags are tracked here on the panel itself.
            return horizontal && e.actionMasked != MotionEvent.ACTION_DOWN
        }

        // Intercept horizontal drags that start on an icon button so a swipe left closes the panel.
        init {
            panel.setOnHierarchyChangeListener(null)
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        // While the panel is open, catch a horizontal swipe anywhere on the panel (even starting on an icon).
        if (state.progress > 0f && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            val p = state.progress
            val panelRight = width + panel.translationX
            val onPanel = ev.x >= panelRight - panelWidth - tabWidth && ev.y >= panel.top && ev.y <= panel.bottom
            if (onPanel && panelIntercept.move(ev)) return true
        }
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) panelIntercept.down(ev)
        if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (panelIntercept.horizontal) { settleTo(state.release(panelIntercept.velocity()), true); panelIntercept.horizontal = false; return true }
        }
        return super.onInterceptTouchEvent(ev)
    }

    /** Once a horizontal swipe on the open panel is intercepted, the rest of the gesture arrives here. */
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (panelIntercept.horizontal) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_MOVE -> panelIntercept.move(ev)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    settleTo(state.release(if (ev.actionMasked == MotionEvent.ACTION_UP) panelIntercept.velocity() else 0f), true)
                    panelIntercept.horizontal = false
                }
            }
            return true
        }
        return super.onTouchEvent(ev)
    }

    private val panelIntercept = object : DragBase() {}

    /**
     * Compact right-edge Menu button, styled like the stage selector arrows (Burnished Gold chamfered tile) but about
     * 25% smaller (36 x 36 dp), flush against the right wall, with a sideways chevron: points left (<) when closed to
     * pull the menu out, right (>) when open to tuck it back in.
     */
    private inner class SidebarTab(context: Context) : View(context) {
        var openAmount = 0f
            set(value) { field = value; invalidate() }
        private val bg = TileKit.menuDrawable(activity.resources.displayMetrics.density, TileTone.TILE, cutDp = 6f)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()
        override fun onDraw(c: Canvas) {
            val w = width; val h = height
            if (w <= 0 || h <= 0) return
            bg.setBounds(0, 0, w, h)
            bg.draw(c)
            val cx = w / 2f; val cy = h / 2f
            val arm = min(w, h) * 0.22f
            p.strokeWidth = activity.dp(3f).toFloat().coerceAtLeast(3f)
            p.color = Palette.TEXT
            // Blend from pointing left (closed) to pointing right (open).
            val dir = 1f - 2f * openAmount.coerceIn(0f, 1f)
            path.reset()
            path.moveTo(cx + arm * 0.55f * dir, cy - arm)
            path.lineTo(cx - arm * 0.7f * dir, cy)
            path.lineTo(cx + arm * 0.55f * dir, cy + arm)
            c.drawPath(path, p)
        }
    }

    companion object {
        const val PANEL_DP = 52
        /** Gap between the open pop-out tiles and the right screen edge: none, the tiles hug the right wall. */
        const val OPEN_EDGE_DP = 0
        /** Gap between the bottom of the arrow tab and the first pop-out tile. */
        const val PANEL_BELOW_TAB_DP = 4
        /** Gap between neighbouring pop-out tiles. */
        const val TILE_GAP_DP = 3
        /** Compact right-edge Menu button, about 25% smaller than the 48 dp stage selector arrows. */
        const val TAB_W_DP = 36
        const val TAB_H_DP = 36
        const val TOP_GAP_DP = 150
    }
}

// =====================================================================  Bonus readout
/**
 * Hub Ember bonus readout: the total on the left of a ring gauge whose arc is split into one segment per real
 * bonus source (sized by ln of its factor), with a compact two-column key of colour chips underneath.
 * Not a stacked list. Tags: "hubBonus", "hubBonusTotal", "bonusSeg:<key>", "bonusKey:<key>".
 */
@SuppressLint("ViewConstructor")
class HubBonusPanel(private val activity: Activity) : LinearLayout(activity) {
    private var sources: List<BonusSource> = emptyList()
    private val total = activity.label("", 22f, Palette.EMBER, bold = true).apply { tag = "hubBonusTotal"; gravity = Gravity.CENTER }
    private val ring = Ring(activity)
    private val key = LinearLayout(activity).apply { orientation = VERTICAL; tag = "hubBonusKey" }

    init {
        orientation = VERTICAL; tag = "hubBonus"
        background = TileKit.menuDrawable(activity.resources.displayMetrics.density, TileTone.TILE, cutDp = 12f)
        setPadding(activity.dp(9), activity.dp(8), activity.dp(9), activity.dp(10))
        val top = LinearLayout(activity).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(LinearLayout(activity).apply {
            orientation = VERTICAL
            addView(activity.label("EMBER BONUS", 11f, Palette.TEXT_DIM, bold = true).apply { letterSpacing = 0.22f })
            addView(total)
            addView(activity.label("all sources multiplied", 10f, Palette.TEXT_DIM))
        }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(ring, LayoutParams(activity.dp(64), activity.dp(64)))
        addView(top, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        addView(key, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(6) })
    }

    fun bind(list: List<BonusSource>) {
        sources = list
        total.text = HubBonusBreakdown.format(HubBonusBreakdown.total(list))
        ring.invalidate()
        key.removeAllViews()
        list.chunked(2).forEach { pair ->
            val row = LinearLayout(activity).apply { orientation = HORIZONTAL }
            pair.forEach { s ->
                val idx = list.indexOf(s)
                row.addView(LinearLayout(activity).apply {
                    orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    tag = "bonusKey:" + s.key
                    addView(View(activity).apply { background = roundedBg(SEGMENT_COLORS[idx % SEGMENT_COLORS.size], 0, activity.dp(2).toFloat(), 0) },
                        LayoutParams(activity.dp(9), activity.dp(9)).apply { rightMargin = activity.dp(4) })
                    addView(activity.label(s.label, 11f, Palette.TEXT_SOFT).apply {
                        maxLines = 1
                        // Narrow centred hub column: shrink the source name to fit instead of clipping it.
                        androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 7, 11, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
                    },
                        LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    addView(activity.label(HubBonusBreakdown.format(s.factor), 11f, if (s.factor > 1.0001) Palette.TEXT else Palette.TEXT_DIM, bold = true).apply {
                        tag = "bonusSeg:" + s.key
                    })
                }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = activity.dp(6) })
            }
            if (pair.size == 1) row.addView(View(activity), LayoutParams(0, 1, 1f))
            key.addView(row, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = activity.dp(2) })
        }
    }

    private inner class Ring(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT }
        private val rect = RectF()
        override fun onDraw(c: Canvas) {
            val sw = activity.dp(7).toFloat()
            val pad = sw / 2 + activity.dp(2)
            rect.set(pad, pad, width - pad, height - pad)
            p.strokeWidth = sw; p.color = 0xFF2A221B.toInt()
            c.drawArc(rect, 0f, 360f, false, p)
            if (sources.isEmpty()) return
            val shares = HubBonusBreakdown.shares(sources)
            val gap = if (shares.count { it > 0 } > 1) 3f else 0f
            var start = -90f
            shares.forEachIndexed { i, sh ->
                val sweep = (sh * 360.0).toFloat()
                if (sweep > 0.01f) {
                    p.color = SEGMENT_COLORS[i % SEGMENT_COLORS.size]
                    c.drawArc(rect, start + gap / 2, (sweep - gap).coerceAtLeast(0.6f), false, p)
                }
                start += sweep
            }
            // inner tick marks, like a gauge
            p.strokeWidth = activity.dp(1).toFloat(); p.color = Palette.LINE_SOFT
            val cx = width / 2f; val cy = height / 2f; val r1 = rect.width() / 2 - sw * 0.9f; val r2 = r1 - activity.dp(3)
            for (k in 0 until 12) {
                val a = Math.toRadians(k * 30.0)
                c.drawLine(cx + cos(a).toFloat() * r1, cy + sin(a).toFloat() * r1, cx + cos(a).toFloat() * r2, cy + sin(a).toFloat() * r2, p)
            }
        }
    }
}

// =====================================================================  Placeholder sheet
/** Simple "coming soon" sheet in the hub's own style for sidebar entries without a screen yet. */
@SuppressLint("ViewConstructor")
class HubNoticePanel(private val activity: Activity) : FrameLayout(activity) {
    private val title = activity.label("", 20f, Palette.EMBER, bold = true)
    private val body = activity.label("", 14f, Palette.TEXT)
    val isOpen get() = visibility == View.VISIBLE

    init {
        tag = "hubNoticePanel"; visibility = View.GONE
        setBackgroundColor(0xB3000000.toInt()); isClickable = true
        setOnClickListener { close() }
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL; tag = "hubNoticeCard"; isClickable = true
            background = roundedBg(0xFF160D07.toInt(), Palette.EMBER, activity.dp(16).toFloat(), activity.dp(2))
            setPadding(activity.dp(20), activity.dp(18), activity.dp(20), activity.dp(18))
            gravity = Gravity.CENTER_HORIZONTAL
            addView(title.apply { gravity = Gravity.CENTER; tag = "hubNoticeTitle" })
            addView(body.apply { gravity = Gravity.CENTER; tag = "hubNoticeBody"; setPadding(0, activity.dp(8), 0, activity.dp(14)) })
            addView(activity.emberButton("Close") { close() }.apply { tag = "hubNoticeClose" },
                LinearLayout.LayoutParams(activity.dp(140), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        addView(card, LayoutParams(activity.dp(300), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    // The Close button is a Button; hide it with the sheet so the hub still has exactly one visible Button (Battle).
    private val closeButton: View = findViewWithTag("hubNoticeClose")
    init { closeButton.visibility = View.GONE }

    fun open(t: String, b: String) { title.text = t; body.text = b; closeButton.visibility = View.VISIBLE; visibility = View.VISIBLE }
    fun close() { visibility = View.GONE; closeButton.visibility = View.GONE }
}

@Suppress("unused")
private val keepColorImport = Color.BLACK
