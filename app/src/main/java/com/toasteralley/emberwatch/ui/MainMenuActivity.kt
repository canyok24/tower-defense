package com.toasteralley.emberwatch.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.toasteralley.emberwatch.BuildConfig
import com.toasteralley.emberwatch.EmberwatchApp
import com.toasteralley.emberwatch.R
import com.toasteralley.emberwatch.core.DebugGate
import com.toasteralley.emberwatch.core.NumberFormat
import com.toasteralley.emberwatch.core.Palette
import com.toasteralley.emberwatch.core.SecretGesture
import com.toasteralley.emberwatch.core.StageDefinitions
import com.toasteralley.emberwatch.core.Stages
import com.toasteralley.emberwatch.debug.DebugTools
import kotlinx.coroutines.launch

/**
 * Hub: title, balances, and a single Battle button. Stage is chosen after tapping Battle.
 * Progression screens (Workshop, Research Bay, Research, Ultimates, Perks, Enhancement, Store)
 * live on the in-run pause menu.
 *
 * Hidden management override (debug builds only): hold the gear icon for 2 s, then tap
 * the EMBERWATCH title 5 times within 3 s.
 */
class MainMenuActivity : AppCompatActivity() {
    private val app get() = EmberwatchApp.instance
    private val save get() = app.save
    private val gesture = SecretGesture()
    private lateinit var content: LinearLayout
    private var gearDownAt = 0L

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundResource(R.drawable.menu_background)
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val top = FrameLayout(this)
        val gear = ImageButton(this).apply {
            setImageResource(R.drawable.ic_settings); background = null
            contentDescription = getString(R.string.settings)
            tag = "gear"
            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> gearDownAt = System.currentTimeMillis()
                    MotionEvent.ACTION_UP -> {
                        val held = System.currentTimeMillis() - gearDownAt
                        if (held >= SecretGesture.LONG_PRESS_MS && DebugTools.AVAILABLE) gesture.onSettingsHeld(held)
                        else v.performClick()
                    }
                }
                true
            }
            setOnClickListener { startActivity(Intent(this@MainMenuActivity, SettingsActivity::class.java)) }
        }
        top.addView(gear, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END))
        root.addView(top)
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        edgeToEdge(root)
        lifecycleScope.launch { app.billing.owned.collect { build() } }
    }

    override fun onResume() {
        super.onResume()
        app.tickResearch()
        app.billing.restorePurchasesAsync()
        build()
    }

    private fun build() {
        content.removeAllViews()
        val title = label(getString(R.string.menu_title), 40f, Palette.CORAL, bold = true).apply {
            gravity = Gravity.CENTER; letterSpacing = 0.12f; setPadding(0, dp(24), 0, 0)
            tag = "title"
            setOnClickListener {
                if (DebugGate.canOpen(BuildConfig.DEBUG && DebugTools.AVAILABLE, gesture.onTitleTap())) DebugTools.openMenu(this@MainMenuActivity)
            }
        }
        content.addView(title)
        content.addView(label(getString(R.string.menu_subtitle), 15f, Palette.STEEL_LIGHT).apply { gravity = Gravity.CENTER })
        val now = System.currentTimeMillis()
        content.addView(label("Best wave ${save.bestWave} · Bounty ${NumberFormat.compact(save.bounty)} · ◆ ${save.diamonds} · Cores ${save.cores}\n" +
            "Bounty multiplier x${NumberFormat.compact(app.displayBountyMultiplier(now))}",
            13f, Palette.TEXT_DIM).apply { gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(24)) })
        content.addView(emberButton(getString(R.string.battle)) { pickStageThenBattle() }.apply {
            textSize = 20f; tag = "battle"
            background = roundedBg(Palette.CORAL_DIM, Palette.CORAL, dp(12).toFloat())
        }, LinearLayout.LayoutParams(dp(280), dp(60)).apply { topMargin = dp(16) })
    }

    /** Stage is chosen here, not mid-run: the engine locks the stage at run start. */
    private fun pickStageThenBattle() {
        val max = Stages.highestUnlocked(save, app.bypassGates)
        save.selectedStage = save.selectedStage.coerceIn(1, max)
        val labels = (1..max).map { n ->
            val def = StageDefinitions.get(n)
            val mark = if (n == save.selectedStage) " · selected" else ""
            "Stage $n  (HP x${NumberFormat.compact(def.hpMult)}, Bounty x${NumberFormat.compact(def.bountyMult)}, best ${Stages.best(save, n)})$mark"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Choose stage")
            .setItems(labels) { _, i ->
                save.selectedStage = i + 1; app.persist()
                startActivity(Intent(this, GameActivity::class.java))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }
}
