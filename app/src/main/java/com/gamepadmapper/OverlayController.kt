package com.gamepadmapper

import android.accessibilityservice.GestureDescription
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class OverlayController(private val service: MapperAccessibilityService) {

    private class Btn(
        val label: String,
        val game: Boolean,
        val view: View,
        val lp: WindowManager.LayoutParams
    ) {
        var pending: Runnable? = null          // detecta o início do "segurar"
        var holding = false                    // dedo ainda pressionado (modo contínuo)
        var inFlight = false                   // segmento de gesto em andamento
        var lastWasFinal = false               // último segmento já encerrou o gesto
        var lastStroke: GestureDescription.StrokeDescription? = null
    }

    private val wm = service.getSystemService(WindowManager::class.java)
    private val store = ProfileStore(service)
    private val main = Handler(Looper.getMainLooper())
    private val density = service.resources.displayMetrics.density
    private val size = (52 * density).toInt()
    private val slop = 8 * density
    private val btns = mutableListOf<Btn>()
    private var activePkg: String? = null

    fun onForegroundChanged(pkg: String) {
        if (pkg == activePkg) return
        activePkg = pkg
        hide()
        val saved = store.load(pkg) ?: return
        show(saved)
    }

    fun show(layout: List<ButtonPos>) {
        hide()
        layout.forEach { addWindow(it.label, true, it.x, it.y) { b -> pressGame(b) } }
        val screenW = wm.currentWindowMetrics.bounds.width()
        val margin = (12 * density).toInt()
        addWindow(SAVE_LABEL, false, screenW - size - margin, margin) { save() }
    }

    fun hide() {
        btns.forEach {
            it.pending?.let { r -> main.removeCallbacks(r) }
            runCatching { wm.removeView(it.view) }
        }
        btns.clear()
    }

    private fun addWindow(label: String, game: Boolean, px: Int, py: Int, onTap: (Btn) -> Unit) {
        val view = TextView(service).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = if (game) 13f else 18f
            setTextColor(ORANGE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(BLACK)
                setStroke((2 * density).toInt(), ORANGE)
            }
            minimumWidth = size
            minimumHeight = size
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = px
            y = py
        }

        val btn = Btn(label, game, view, lp)
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = lp.x
                    startY = lp.y
                    moved = false
                    if (game) {
                        // Se o dedo ficar parado por HOLD_MS, começa o toque contínuo.
                        val r = Runnable { if (!moved) startHold(btn) }
                        btn.pending = r
                        main.postDelayed(r, HOLD_MS)
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (moved || abs(dx) > slop || abs(dy) > slop) {
                        moved = true
                        cancelPending(btn)
                        if (btn.holding) stopHold(btn)   // arrastar cancela o segurar
                        lp.x = startX + dx.toInt()
                        lp.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(view, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    cancelPending(btn)
                    if (btn.holding) {
                        stopHold(btn)
                    } else if (!moved && e.action == MotionEvent.ACTION_UP) {
                        onTap(btn)
                    }
                    true
                }
                else -> true
            }
        }

        wm.addView(view, lp)
        btns += btn
    }

    private fun cancelPending(btn: Btn) {
        btn.pending?.let { main.removeCallbacks(it) }
        btn.pending = null
    }

    /** Toque rápido: um único segmento curto na posição do botão. */
    private fun pressGame(btn: Btn) {
        setTouchable(btn, false)
        main.postDelayed({
            val cx = btn.lp.x + size / 2f
            val cy = btn.lp.y + size / 2f
            service.sendSegment(null, cx, cy, false) { setTouchable(btn, true) }
        }, PRESS_DELAY_MS)
    }

    /** Começa o toque contínuo enquanto o dedo estiver pressionado. */
    private fun startHold(btn: Btn) {
        btn.holding = true
        btn.lastWasFinal = false
        btn.lastStroke = null
        // Deixa o botão "transparente" ao toque para o gesto cair no jogo.
        setTouchable(btn, false)
        main.postDelayed({ holdStep(btn) }, PRESS_DELAY_MS)
        // Segurança: encerra se o evento de soltar nunca chegar.
        main.postDelayed({ if (btn.holding) stopHold(btn) }, MAX_HOLD_MS)
    }

    private fun stopHold(btn: Btn) {
        btn.holding = false
        holdStep(btn)
    }

    /**
     * Envia o próximo segmento do gesto contínuo. Um segmento só é enviado
     * depois que o anterior terminar, e o último (com willContinue = false)
     * é enviado quando o dedo solta.
     */
    private fun holdStep(btn: Btn) {
        if (btn.inFlight || btn.lastWasFinal) return
        val last = !btn.holding
        btn.inFlight = true
        btn.lastWasFinal = last
        val cx = btn.lp.x + size / 2f
        val cy = btn.lp.y + size / 2f
        try {
            btn.lastStroke = service.sendSegment(btn.lastStroke, cx, cy, !last) {
                btn.inFlight = false
                if (btn.lastWasFinal) setTouchable(btn, true) else holdStep(btn)
            }
        } catch (e: Exception) {
            btn.inFlight = false
            btn.lastWasFinal = true
            setTouchable(btn, true)
        }
    }

    private fun setTouchable(btn: Btn, on: Boolean) {
        val notTouchable = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        btn.lp.flags = if (on) btn.lp.flags and notTouchable.inv() else btn.lp.flags or notTouchable
        runCatching { wm.updateViewLayout(btn.view, btn.lp) }
    }

    private fun save() {
        val pkg = activePkg ?: return
        val layout = btns.filter { it.game }.map { ButtonPos(it.label, it.lp.x, it.lp.y) }
        store.save(pkg, layout)
        Toast.makeText(service, R.string.saved, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val SAVE_LABEL = "💾"
        private const val HOLD_MS = 150L          // tempo para considerar "segurar"
        private const val PRESS_DELAY_MS = 40L    // folga para a janela ficar não-tocável
        private const val MAX_HOLD_MS = 15_000L   // limite de segurança
        private val ORANGE = Color.rgb(255, 140, 0)
        private val BLACK = Color.BLACK
    }
}
