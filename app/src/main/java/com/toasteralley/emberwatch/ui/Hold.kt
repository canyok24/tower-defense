package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.toasteralley.emberwatch.core.HoldRepeater
import com.toasteralley.emberwatch.core.HoldStep

/** What a shop row currently shows. Re-rendered in place after every auto-repeat buy (no panel rebuild). */
class RowSpec(val title: String, val desc: String, val action: String?, val enabled: Boolean, val dim: Boolean = false)

/**
 * Press-and-hold behaviour of one upgrade row: [step] buys once (at the panel's selected bulk tier) and reports
 * whether to keep going; [spec] re-renders the row from the new state; [currency] names what ran out ("Ember").
 */
class Hold(val currency: String, val step: () -> HoldStep, val spec: () -> RowSpec)

/**
 * Attaches press-and-hold auto-repeat to [view]: after 250 ms held it buys every 20 ms (50/s), updating only this
 * row via [onSpec], and stops when maxed, out of currency ("Not enough X" once), released, or the finger leaves
 * the view. A quick tap still goes through the normal click. [onStep] runs after every buy (cheap header refresh),
 * [onEnd] once when a hold that bought anything finishes (persist + full rebuild). [now] and [handler] are injectable.
 */
class HoldTouch(
    private val view: View,
    hold: Hold,
    private val onSpec: (RowSpec) -> Unit,
    private val onStep: () -> Unit,
    private val onEnd: () -> Unit,
    private val toast: (String) -> Unit,
    private val now: () -> Long = { SystemClock.uptimeMillis() },
    private val handler: Handler = Handler(Looper.getMainLooper()),
) : View.OnTouchListener {
    private val currency = hold.currency
    private val spec = hold.spec
    private val repeater = HoldRepeater { val r = hold.step(); onSpec(spec()); onStep(); r }
    private val tick = object : Runnable {
        override fun run() {
            val before = repeater.count
            repeater.advance(now())
            if (repeater.repeating && before == 0) view.parent?.requestDisallowInterceptTouchEvent(true)
            if (repeater.count > before && repeater.shouldHaptic()) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            if (repeater.active) handler.postDelayed(this, repeater.intervalMs.toLong().coerceAtLeast(1L)) else finish()
        }
    }
    private var ended = true

    private fun finish() {
        if (ended) return
        ended = true
        handler.removeCallbacks(tick)
        if (repeater.stopReason == HoldStep.BROKE) toast("Not enough $currency")
        if (repeater.count > 0) handler.post { onEnd() }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(v: View, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                ended = false
                repeater.press(now())
                handler.removeCallbacks(tick); handler.postDelayed(tick, repeater.initialDelayMs)
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!ended && (e.x < 0 || e.y < 0 || e.x > v.width || e.y > v.height)) { repeater.cancel(); finish() }
            }
            MotionEvent.ACTION_UP -> {
                val swallow = repeater.release(); finish()
                return swallow          // a hold that repeated must not also fire the click
            }
            MotionEvent.ACTION_CANCEL -> { repeater.cancel(); finish() }
        }
        return false
    }
}
