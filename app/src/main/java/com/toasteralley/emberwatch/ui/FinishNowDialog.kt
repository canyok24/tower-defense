package com.toasteralley.emberwatch.ui

import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.LinearLayout
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.core.DiamondRush
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.ResearchBay
import com.toasteralley.emberwatch.core.ResearchProject

/**
 * The "Finish Now" pop-up: tapping Finish Now on a researching tile (or its slot row) never spends anything by itself.
 * It opens this dark ember-brown card showing the research line and level step, the time left, the Diamond cost, the
 * player's Diamond balance and, when short, how many more Diamonds are needed. With enough Diamonds the buttons are Finish Now
 * (pay, complete, save) and Cancel; otherwise Get Diamonds (opens the Store, which lists the Diamond packs first) and Cancel.
 *
 * Tags: dialog card "finishNowDialog"; texts "finishNowTitle", "finishNowLine", "finishNowTime", "finishNowCost",
 * "finishNowBalance", "finishNowNeed" (only when short); buttons "finishNowConfirm" or "finishNowGetDiamonds", and "finishNowCancel".
 */
object FinishNowDialog {
    /** Plain text of the facts the card shows (also used by tests). */
    data class Facts(val title: String, val transition: String, val remainingMs: Long, val cost: Long, val diamonds: Long) {
        val enough get() = diamonds >= cost
        val missing get() = (cost - diamonds).coerceAtLeast(0)
    }

    /** Current facts for [p]'s running timer, or null when it is not researching. */
    fun facts(p: ResearchProject): Facts? {
        val save = EmberwatchApp.instance.save
        val a = save.activeResearch.firstOrNull { it.project == p } ?: return null
        val bay = ResearchBay(save)
        val from = save.level(p); val to = a.targetLevel
        val step = "L$from → L$to" + if (to - from > 1) " (${to - from} levels queued)" else ""
        val left = bay.remainingMs(a)
        return Facts(p.label, "${p.label} · $step", left, DiamondRush.cost(left), save.diamonds)
    }

    fun diamonds(n: Long): String = diamondsText(n)

    /** Shows the card; [onChange] runs after Diamonds were spent (to rebuild the list behind it). */
    fun show(ctx: Context, p: ResearchProject, onChange: () -> Unit = {}): Dialog? {
        val f = facts(p) ?: return null
        val dlg = Dialog(ctx)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        fun line(text: String, size: Float, color: Int, tag: String, bold: Boolean = false, top: Int = 6) =
            ctx.label(text, size, color, bold).apply {
                this.tag = tag; gravity = Gravity.CENTER
                setPadding(0, ctx.dp(top), 0, 0)
            }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; tag = "finishNowDialog"
            background = roundedBg(Palette.WS_BG, Palette.EMBER, ctx.dp(16).toFloat(), ctx.dp(2))
            setPadding(ctx.dp(20), ctx.dp(18), ctx.dp(20), ctx.dp(16))
            addView(line("Finish Now", 22f, Palette.EMBER, "finishNowTitle", bold = true, top = 0))
            addView(line(f.transition, 15f, Palette.TEXT, "finishNowLine", bold = true, top = 10))
            addView(line("Time remaining: ${NumberFormat.duration(f.remainingMs)}", 14f, Palette.TEXT_SOFT, "finishNowTime"))
            addView(line("Cost: ${diamonds(f.cost)} Diamonds", 24f, Palette.EMBER, "finishNowCost", bold = true, top = 14))
            addView(line("Your Diamonds: ${diamonds(f.diamonds)}", 15f, Palette.TEXT, "finishNowBalance", top = 8))
            if (!f.enough) addView(line("Need ${diamonds(f.missing)} more Diamonds", 15f, Palette.LAVA, "finishNowNeed", bold = true, top = 8))
            val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, ctx.dp(18), 0, 0) }
            val cancel = ctx.emberButton("Cancel", enabled = true, dim = true) { dlg.dismiss() }.apply { tag = "finishNowCancel" }
            val main = if (f.enough) ctx.emberButton("Finish Now") {
                dlg.dismiss()
                val bay = ResearchBay(EmberwatchApp.instance.save)
                // The price only falls as time passes, so the charge is never more than the cost shown.
                if (bay.finishNow(p)) { EmberwatchApp.instance.persist(); onChange() }
            }.apply { tag = "finishNowConfirm" }
            else ctx.emberButton("Get Diamonds", danger = true) {
                dlg.dismiss()
                EmberwatchApp.instance.persist()
                val i = Intent(ctx, StoreActivity::class.java)
                if (ctx !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(i)
            }.apply { tag = "finishNowGetDiamonds" }
            val lp = { LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ctx.dp(4); marginEnd = ctx.dp(4) } }
            buttons.addView(cancel, lp()); buttons.addView(main, lp())
            addView(buttons)
        }
        dlg.setContentView(card, ViewGroup.LayoutParams(ctx.dp(300), ViewGroup.LayoutParams.WRAP_CONTENT))
        dlg.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dlg.window?.setDimAmount(0.7f)
        dlg.setCanceledOnTouchOutside(true)   // small dialog: a tap outside the card closes it
        dlg.show()
        return dlg
    }
}
