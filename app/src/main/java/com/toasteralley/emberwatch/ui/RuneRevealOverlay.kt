package com.toasteralley.emberwatch.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.toasteralley.emberwatch.core.RuneRarity

/**
 * Full-screen obsidian Rune Reveal overlay for 1x and 10x Gem draws, AFK Arena style.
 * 1x: one large forged card back flips and scales in at the centre with a rarity pulse glow.
 * 10x: ten forged cards in a 2-3-3-2 portrait grid flip in one after another.
 * A tap anywhere while the reveal plays snaps every card to its revealed face (never closes).
 * Once every card is revealed the CONTINUE / DRAW AGAIN bar appears; CONTINUE or a tap outside the
 * card grid and buttons closes the overlay.
 */
@SuppressLint("ViewConstructor")
class RuneRevealOverlay(
    context: Context,
    private val onClosed: () -> Unit,
    private val onDrawAgain: (Int) -> Unit,
) : FrameLayout(context) {
    val session = RuneRevealSession()
    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = (v * density).toInt()

    private val title = TextView(context)
    private val grid = LinearLayout(context)
    private val actions = LinearLayout(context)
    private val hint = TextView(context)
    private val column = LinearLayout(context)
    private val cards = ArrayList<RuneCardView>()
    private val glows = ArrayList<GlowView>()
    private val holders = ArrayList<FrameLayout>()
    private var running: AnimatorSet? = null
    private val pending = ArrayList<Runnable>()

    init {
        tag = "runeRevealOverlay"
        setBackgroundColor(SCRIM)
        isClickable = true
        isFocusable = true
        visibility = View.GONE

        column.orientation = LinearLayout.VERTICAL
        column.gravity = Gravity.CENTER_HORIZONTAL
        addView(column, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        title.apply {
            tag = "runeRevealTitle"
            text = "CINDER RUNES"
            setTextColor(RuneCardPalette.RARE_BANNER)
            textSize = 22f
            typeface = Fonts.typeface(bold = true)
            letterSpacing = 0.12f
            gravity = Gravity.CENTER
        }
        column.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(28f)
        })
        grid.orientation = LinearLayout.VERTICAL
        grid.gravity = Gravity.CENTER
        grid.tag = "runeRevealGrid"
        grid.isClickable = true   // taps on the grid (including gaps between cards) are not "outside"
        column.addView(grid, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        actions.orientation = LinearLayout.HORIZONTAL
        actions.gravity = Gravity.CENTER
        actions.tag = "runeRevealActions"
        actions.visibility = View.INVISIBLE
        actions.addView(actionButton("CONTINUE", "runeRevealContinue") { if (session.continuePressed()) hide() })
        actions.addView(actionButton("DRAW AGAIN", "runeRevealDrawAgain") {
            if (session.isRevealed) { val n = session.drawCount; session.close(); hide(); onDrawAgain(n) }
        })
        column.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8f)
        })
        hint.apply {
            tag = "runeRevealHint"
            text = "Tap to reveal"
            setTextColor(RuneCardPalette.COMMON_BORDER)
            textSize = 12f
            gravity = Gravity.CENTER
        }
        column.addView(hint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4f); bottomMargin = dp(20f)
        })
    }

    private fun actionButton(label: String, tag: String, onClick: () -> Unit) = TextView(context).apply {
        text = label
        this.tag = tag
        setTextColor(RuneCardPalette.RARE_BANNER)
        textSize = 14f
        typeface = Fonts.typeface(bold = true)
        gravity = Gravity.CENTER
        setPadding(dp(18f), dp(11f), dp(18f), dp(11f))
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFF140F06.toInt())
            setStroke(dp(1.5f).coerceAtLeast(1), RuneCardPalette.RARE_BORDER)
            cornerRadius = dp(6f).toFloat()
        }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            leftMargin = dp(8f); rightMargin = dp(8f)
        }
    }

    val isOpen get() = session.isOpen

    /** Opens the overlay and starts the reveal for [cards]. */
    fun show(cards: List<RuneRevealCard>, drawCount: Int) {
        cancelAnimations()
        session.open(cards, drawCount)
        visibility = View.VISIBLE
        bringToFront()
        buildGrid(cards, session.drawCount)
        actions.visibility = View.INVISIBLE
        hint.visibility = View.VISIBLE
        title.text = if (session.drawCount >= 10) "CINDER RUNES · ×10" else "CINDER RUNES"
        startReveal()
    }

    private fun buildGrid(list: List<RuneRevealCard>, drawCount: Int) {
        grid.removeAllViews()
        cards.clear(); glows.clear(); holders.clear()
        val rows = RuneRevealSession.rowLayout(list.size)
        val screenW = resources.displayMetrics.widthPixels
        var cardW = if (drawCount >= 10 || list.size > 1) ((screenW - dp(40f)) / 3.35f).toInt() else (screenW * 0.58f).toInt()
        val availH = (if (grid.height > 0) grid.height else (resources.displayMetrics.heightPixels - dp(190f))) - dp(8f)
        val maxCardH = availH / rows.size.coerceAtLeast(1) - dp(12f)
        if (maxCardH > 0) cardW = minOf(cardW, (maxCardH / 1.42f).toInt())
        val cardH = (cardW * 1.42f).toInt()
        var index = 0
        for (n in rows) {
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            repeat(n) {
                if (index >= list.size) return@repeat
                val i = index++
                val data = list[i]
                val holder = FrameLayout(context)
                val glow = GlowView(context, data.rune.rarity).apply { alpha = 0f }
                val card = RuneCardView(context).apply {
                    large = true
                    tag = "runeRevealCard" + i
                    bind(data.rune, data.rankAfter, data.copiesAfter, badge = data.badge, faceDown = true)
                    cameraDistance = 9000f * density
                    isClickable = true
                }
                holder.addView(glow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                holder.addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT).apply {
                    val m = dp(6f); setMargins(m, m, m, m)
                })
                row.addView(holder, LinearLayout.LayoutParams(cardW + dp(12f), cardH + dp(12f)))
                cards += card; glows += glow; holders += holder
            }
            grid.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
    }

    private fun startReveal() {
        val single = cards.size == 1
        val flipMs = if (single) 520L else 300L
        val stagger = if (single) 0L else 170L
        cards.forEachIndexed { i, card ->
            card.alpha = 0f
            card.scaleX = 0.55f; card.scaleY = 0.55f
            card.rotationY = 0f
            val start = Runnable {
                if (!session.isRevealing) return@Runnable
                val grow = AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(card, View.ALPHA, 0f, 1f),
                        ObjectAnimator.ofFloat(card, View.SCALE_X, 0.55f, 1.06f),
                        ObjectAnimator.ofFloat(card, View.SCALE_Y, 0.55f, 1.06f),
                    )
                    duration = if (single) 260L else 150L
                    interpolator = DecelerateInterpolator()
                }
                val half1 = ObjectAnimator.ofFloat(card, View.SCALE_X, 1.06f, 0f).apply { duration = flipMs / 2; interpolator = AccelerateDecelerateInterpolator() }
                val half2 = ObjectAnimator.ofFloat(card, View.SCALE_X, 0f, 1f).apply { duration = flipMs / 2; interpolator = AccelerateDecelerateInterpolator() }
                half1.addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) { if (session.isRevealing) card.showFaceDown(false) }
                })
                val settle = AnimatorSet().apply {
                    playTogether(
                        ObjectAnimator.ofFloat(card, View.SCALE_Y, 1.06f, 1f),
                        ObjectAnimator.ofFloat(glows[i], View.ALPHA, 0f, glowStrength(session.cards[i].rune.rarity), 0.35f),
                    )
                    duration = if (single) 320L else 180L
                }
                val seq = AnimatorSet().apply {
                    playSequentially(grow, half1, half2, settle)
                    addListener(object : AnimatorListenerAdapter() {
                        var cancelled = false
                        override fun onAnimationCancel(animation: Animator) { cancelled = true }
                        override fun onAnimationEnd(animation: Animator) {
                            if (cancelled || !session.isRevealing) return
                            session.cardRevealed()
                            if (session.isRevealed) onAllRevealed()
                        }
                    })
                }
                seq.start()
                running = running ?: seq
                started += seq
            }
            pending += start
            postDelayed(start, 80L + i * stagger)
        }
    }

    private val started = ArrayList<AnimatorSet>()

    private fun glowStrength(r: RuneRarity) = when (r) {
        RuneRarity.COMMON -> 0.45f
        RuneRarity.RARE -> 0.7f
        RuneRarity.EPIC -> 1f
    }

    private fun cancelAnimations() {
        pending.forEach { removeCallbacks(it) }
        pending.clear()
        started.forEach { it.cancel() }
        started.clear()
        running = null
    }

    /** Snaps every card to its fully revealed face. */
    private fun snapAllRevealed() {
        cancelAnimations()
        cards.forEachIndexed { i, card ->
            card.animate().cancel()
            card.showFaceDown(false)
            card.alpha = 1f; card.scaleX = 1f; card.scaleY = 1f; card.rotationY = 0f
            glows[i].alpha = 0.35f
        }
    }

    private fun onAllRevealed() {
        actions.visibility = View.VISIBLE
        hint.visibility = View.GONE
    }

    private fun hide() {
        cancelAnimations()
        visibility = View.GONE
        onClosed()
    }

    /** Tap routing, also used by tests. [outside] = the tap landed outside the card grid and the action bar. */
    fun handleTap(outside: Boolean): RevealTap {
        val result = session.tap(outside)
        when (result) {
            RevealTap.SKIPPED_TO_REVEALED -> { snapAllRevealed(); onAllRevealed() }
            RevealTap.DISMISSED -> hide()
            RevealTap.IGNORED -> {}
        }
        return result
    }

    /** Back button: while revealing, skip to revealed; once revealed, close. Returns true if the overlay handled it. */
    fun onBack(): Boolean {
        if (!session.isOpen) return false
        if (session.isRevealing) handleTap(outside = false) else { session.close(); hide() }
        return true
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        // While the reveal plays, every tap anywhere is the skip tap.
        return session.isRevealing || super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_UP) {
            val outside = !inside(grid, ev.x, ev.y) && !(actions.visibility == View.VISIBLE && inside(actions, ev.x, ev.y))
            handleTap(outside)
        }
        return true
    }

    private fun inside(v: View, x: Float, y: Float): Boolean {
        if (v.visibility != View.VISIBLE) return false
        val l = v.left.toFloat(); val t = v.top.toFloat()
        return x >= l && x <= l + v.width && y >= t && y <= t + v.height
    }

    /** Soft radial rarity glow behind a revealed card. */
    private class GlowView(context: Context, private val rarity: RuneRarity) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val color = RuneCardPalette.banner(rarity)
            paint.shader = RadialGradient(w / 2f, h / 2f, maxOf(w, h) / 2f, (color and 0x00FFFFFF) or 0xAA000000.toInt(), color and 0x00FFFFFF, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, paint)
        }
    }

    companion object {
        /** Deep obsidian scrim. */
        const val SCRIM = 0xFF000000.toInt()
    }
}
