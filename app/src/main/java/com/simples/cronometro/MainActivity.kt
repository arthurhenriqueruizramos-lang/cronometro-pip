package com.simples.cronometro

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Rational
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {

    companion object {
        private const val ACTION_TOGGLE = "com.simples.cronometro.TOGGLE"
        private const val ACTION_RESET = "com.simples.cronometro.RESET"
        private const val PREFS = "cronometro"
        private const val TICK_MS = 33L
    }

    private lateinit var timeText: TextView
    private lateinit var hintText: TextView
    private lateinit var lapsScroll: ScrollView
    private lateinit var lapsContainer: LinearLayout
    private lateinit var controls: View
    private lateinit var spacerTop: View
    private lateinit var btnStart: ImageButton
    private lateinit var btnReset: ImageButton
    private lateinit var btnLap: ImageButton
    private lateinit var btnPip: ImageButton

    // Estado do cronômetro (baseado em SystemClock.elapsedRealtime, que não muda se o relógio do sistema mudar)
    private var running = false
    private var startBase = 0L      // elapsedRealtime() - tempo já acumulado, quando rodando
    private var accumulated = 0L    // tempo acumulado quando pausado
    private val laps = mutableListOf<Long>()

    private var inPip = false

    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            renderTime()
            if (running) handler.postDelayed(this, TICK_MS)
        }
    }

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_TOGGLE -> toggle()
                ACTION_RESET -> reset()
            }
        }
    }

    // ---------------------------------------------------------------- ciclo de vida

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        timeText = findViewById(R.id.timeText)
        hintText = findViewById(R.id.hintText)
        lapsScroll = findViewById(R.id.lapsScroll)
        lapsContainer = findViewById(R.id.lapsContainer)
        controls = findViewById(R.id.controls)
        spacerTop = findViewById(R.id.spacerTop)
        btnStart = findViewById(R.id.btnStart)
        btnReset = findViewById(R.id.btnReset)
        btnLap = findViewById(R.id.btnLap)
        btnPip = findViewById(R.id.btnPip)

        btnStart.setOnClickListener { haptic(it); toggle() }
        timeText.setOnClickListener { haptic(it); toggle() }
        btnReset.setOnClickListener { haptic(it); reset() }
        btnLap.setOnClickListener { haptic(it); addLap() }
        btnPip.setOnClickListener { haptic(it); enterPip() }

        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            btnPip.visibility = View.GONE
        }

        val filter = IntentFilter().apply {
            addAction(ACTION_TOGGLE)
            addAction(ACTION_RESET)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(pipReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(pipReceiver, filter)
        }

        loadState()
        rebuildLaps()
        updateUi()
    }

    override fun onResume() {
        super.onResume()
        updateUi()
    }

    override fun onStop() {
        super.onStop()
        saveState()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        try { unregisterReceiver(pipReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    // Android 8–11: entra em PiP sozinho ao sair do app com o cronômetro rodando.
    // No Android 12+ isso é feito por setAutoEnterEnabled (transição mais suave).
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (running && Build.VERSION.SDK_INT < 31) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
        applyPipLayout()
    }

    // ---------------------------------------------------------------- ações

    private fun elapsed(): Long =
        if (running) SystemClock.elapsedRealtime() - startBase else accumulated

    private fun toggle() {
        if (running) {
            accumulated = elapsed()
            running = false
        } else {
            startBase = SystemClock.elapsedRealtime() - accumulated
            running = true
        }
        updateUi()
        saveState()
    }

    private fun reset() {
        running = false
        accumulated = 0L
        laps.clear()
        rebuildLaps()
        updateUi()
        saveState()
    }

    private fun addLap() {
        if (!running) return
        laps.add(elapsed())
        addLapRow(laps.size - 1)
        lapsScroll.post { lapsScroll.smoothScrollTo(0, 0) }
        saveState()
    }

    private fun enterPip() {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            Toast.makeText(this, R.string.pip_unsupported, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            enterPictureInPictureMode(buildPipParams())
        } catch (e: Exception) {
            Toast.makeText(this, R.string.pip_unsupported, Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------------------------------------------------------- interface

    private fun updateUi() {
        handler.removeCallbacks(ticker)
        if (running) handler.post(ticker) else renderTime()

        btnStart.setImageResource(if (running) R.drawable.ic_pause else R.drawable.ic_play)
        btnStart.backgroundTintList = ColorStateList.valueOf(
            getColor(if (running) R.color.pause else R.color.accent)
        )
        btnStart.contentDescription = getString(if (running) R.string.pause else R.string.start)

        btnLap.isEnabled = running
        btnLap.alpha = if (running) 1f else 0.35f
        val hasTime = running || accumulated > 0
        btnReset.isEnabled = hasTime
        btnReset.alpha = if (hasTime) 1f else 0.35f

        hintText.visibility = if (!inPip && !hasTime) View.VISIBLE else View.INVISIBLE
        if (inPip) hintText.visibility = View.GONE

        // Mantém a tela ligada enquanto cronometra
        if (running) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        // Atualiza os botões da janela PiP e o auto-PiP
        try { setPictureInPictureParams(buildPipParams()) } catch (_: Exception) {}
    }

    private fun renderTime() {
        timeText.text = format(elapsed())
    }

    private fun applyPipLayout() {
        val normal = if (inPip) View.GONE else View.VISIBLE
        controls.visibility = normal
        lapsScroll.visibility = normal
        btnPip.visibility = if (inPip || !packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) View.GONE else View.VISIBLE
        spacerTop.visibility = normal

        val lp = timeText.layoutParams as LinearLayout.LayoutParams
        if (inPip) {
            lp.height = 0
            lp.weight = 1f
            timeText.setPadding(dp(8), 0, dp(8), 0)
        } else {
            lp.height = dp(140)
            lp.weight = 0f
            timeText.setPadding(dp(20), 0, dp(20), 0)
        }
        timeText.layoutParams = lp
        updateUi()
    }

    private fun rebuildLaps() {
        lapsContainer.removeAllViews()
        for (i in laps.indices) addLapRow(i)
    }

    /** Adiciona a volta [index] no topo da lista: "Volta N   +parcial   total". */
    private fun addLapRow(index: Int) {
        val total = laps[index]
        val split = if (index == 0) total else total - laps[index - 1]

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, dp(10))
        }
        fun cell(text: String, weight: Float, gravity: Int, colorRes: Int) = TextView(this).apply {
            this.text = text
            this.gravity = gravity
            setTextColor(getColor(colorRes))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            fontFeatureSettings = "tnum"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        }
        row.addView(cell("${getString(R.string.lap)} ${index + 1}", 1f, Gravity.START, R.color.muted))
        row.addView(cell("+" + format(split), 1.2f, Gravity.CENTER, R.color.muted))
        row.addView(cell(format(total), 1.2f, Gravity.END, R.color.text))

        val divider = View(this).apply {
            setBackgroundColor(getColor(R.color.surface))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        }
        lapsContainer.addView(divider, 0)
        lapsContainer.addView(row, 0)
    }

    // ---------------------------------------------------------------- PiP

    private fun buildPipParams(): PictureInPictureParams {
        val toggleAction = RemoteAction(
            Icon.createWithResource(this, if (running) R.drawable.ic_pause else R.drawable.ic_play),
            getString(if (running) R.string.pause else R.string.start),
            getString(if (running) R.string.pause else R.string.start),
            broadcast(ACTION_TOGGLE, 1)
        )
        val resetAction = RemoteAction(
            Icon.createWithResource(this, R.drawable.ic_reset),
            getString(R.string.reset),
            getString(R.string.reset),
            broadcast(ACTION_RESET, 2)
        )
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
            .setActions(listOf(toggleAction, resetAction))
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setAutoEnterEnabled(running)
            builder.setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    private fun broadcast(action: String, code: Int): PendingIntent =
        PendingIntent.getBroadcast(
            this, code,
            Intent(action).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    // ---------------------------------------------------------------- persistência

    private fun saveState() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putBoolean("running", running)
            .putLong("startBase", startBase)
            .putLong("accumulated", accumulated)
            .putString("laps", laps.joinToString(","))
            .apply()
    }

    private fun loadState() {
        val p = getSharedPreferences(PREFS, MODE_PRIVATE)
        running = p.getBoolean("running", false)
        startBase = p.getLong("startBase", 0L)
        accumulated = p.getLong("accumulated", 0L)
        laps.clear()
        p.getString("laps", "")!!.split(",").mapNotNullTo(laps) { it.toLongOrNull() }
        // Se o aparelho reiniciou, elapsedRealtime voltou a zero: descarta o estado inválido.
        if (running && startBase > SystemClock.elapsedRealtime()) {
            running = false
            accumulated = 0L
            laps.clear()
        }
    }

    // ---------------------------------------------------------------- utilidades

    private fun format(ms: Long): String {
        val cs = (ms / 10) % 100
        val s = (ms / 1000) % 60
        val m = (ms / 60_000) % 60
        val h = ms / 3_600_000
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, cs)
        else String.format(Locale.US, "%02d:%02d.%02d", m, s, cs)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun haptic(v: View) {
        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
}
