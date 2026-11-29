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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class OverlayController(private val service: MapperAccessibilityService) {

    private inner class Btn(
        val label: String,
        val view: View,
        val lp: WindowManager.LayoutParams
    ) {
        var pending: Runnable? = null
        var holding = false
        var inFlight = false
        var lastWasFinal = false
        var lastStroke: GestureDescription.StrokeDescription? = null
    }

    private val wm = service.getSystemService(WindowManager::class.java)
    private val store = ProfileStore(service)
    private val main = Handler(Looper.getMainLooper())
    private val d = service.resources.displayMetrics.density
    private val btnSize = (52 * d).toInt()
    private val slop = 8 * d

    private val btns = mutableListOf<Btn>()
    private var modMenuView: View? = null
    private var fabView: View? = null
    private var fabLp: WindowManager.LayoutParams? = null
    private var activePkg: String? = null
    private var isSaved = false

    // Lista de botões disponíveis pra adicionar
    private val ALL_BUTTONS = listOf(
        "L3", "R3",
        "▲", "▼", "◄", "►",
        "△", "□", "○", "✕",
        "L1", "L2", "R1", "R2",
        "SELECT", "START"
    )

    // ── FAB ──────────────────────────────────────────────────────────────

    private fun showFab() {
        if (fabView != null) return
        val size = (56 * d).toInt()
        val fab = TextView(service).apply {
            text = "🎮"; textSize = 22f; gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ORANGE) }
        }
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.END; x = (16*d).toInt(); y = (120*d).toInt() }

        var dX = 0f; var dY = 0f; var moved = false
        fab.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dX = e.rawX - lp.x; dY = e.rawY - lp.y; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val nx = (e.rawX - dX).toInt(); val ny = (e.rawY - dY).toInt()
                    if (moved || abs(nx - lp.x) > slop || abs(ny - lp.y) > slop) {
                        moved = true; lp.x = nx; lp.y = ny
                        runCatching { wm.updateViewLayout(fab, lp) }
                    }; true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) { if (modMenuView != null) hideModMenu() else showModMenu() }; true
                }
                else -> false
            }
        }
        wm.addView(fab, lp); fabView = fab; fabLp = lp
    }

    private fun hideFab() {
        fabView?.let { runCatching { wm.removeView(it) } }; fabView = null; fabLp = null
    }

    // ── LIFECYCLE ────────────────────────────────────────────────────────

    fun onForegroundChanged(pkg: String) {
        if (pkg == activePkg) return
        activePkg = pkg
        hideModMenu()
        btns.forEach { it.pending?.let { r -> main.removeCallbacks(r) }; runCatching { wm.removeView(it.view) } }
        btns.clear()
        isSaved = false
        showFab()
        // Se já tem perfil salvo, carrega os botões invisíveis
        val saved = store.load(pkg)
        if (saved != null) { isSaved = true; show(saved, invisible = true) }
    }

    fun onStartPressed() {
        if (activePkg == null) return
        if (modMenuView != null) hideModMenu() else showModMenu()
    }

    fun hide() {
        hideModMenu(); hideFab()
        btns.forEach { it.pending?.let { r -> main.removeCallbacks(r) }; runCatching { wm.removeView(it.view) } }
        btns.clear(); activePkg = null; isSaved = false
    }

    private fun show(layout: List<ButtonPos>, invisible: Boolean = false) {
        btns.forEach { runCatching { wm.removeView(it.view) } }; btns.clear()
        layout.forEach { bp -> addBtn(bp.label, bp.x, bp.y, invisible) }
    }

    private fun setBtnsVisible(visible: Boolean) {
        btns.forEach { btn ->
            btn.view.alpha = if (visible) 1f else 0f
            val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            btn.lp.flags = if (visible) btn.lp.flags and f.inv() else btn.lp.flags or f
            runCatching { wm.updateViewLayout(btn.view, btn.lp) }
        }
    }

    // ── MOD MENU ─────────────────────────────────────────────────────────

    fun showModMenu() {
        if (modMenuView != null) return
        setBtnsVisible(true)

        val menuW = (300 * d).toInt()
        val root = FrameLayout(service)
        val lp = WindowManager.LayoutParams(
            menuW, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = (24*d).toInt(); y = (60*d).toInt() }

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE000000")); setStroke((2*d).toInt(), ORANGE); cornerRadius = 16*d
            }
            setPadding((16*d).toInt(),(12*d).toInt(),(16*d).toInt(),(16*d).toInt())
        }

        // Header
        val header = LinearLayout(service).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(service).apply { text = "🎮"; textSize = 22f; setTextColor(ORANGE); setPadding(0,0,(8*d).toInt(),0) })
        val titleCol = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(service).apply { text = "MOD MENU"; textSize = 16f; setTextColor(ORANGE); setTypeface(null, android.graphics.Typeface.BOLD) })
        titleCol.addView(TextView(service).apply { text = "NS GAMEPAD"; textSize = 9f; setTextColor(Color.LTGRAY) })
        header.addView(titleCol)
        header.addView(TextView(service).apply { text = "✕"; textSize = 20f; setTextColor(Color.WHITE); setOnClickListener { hideModMenu() } })
        card.addView(header)
        card.addView(divider())

        // Seção: Adicionar botão
        card.addView(TextView(service).apply {
            text = "ADICIONAR BOTÃO"; textSize = 11f; setTextColor(ORANGE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            setPadding(0,(8*d).toInt(),0,(8*d).toInt())
        })

        // Grid de botões disponíveis
        val grid = buildButtonGrid()
        card.addView(grid)
        card.addView(divider())

        // Botão SALVAR
        card.addView(menuItem("💾", "SALVAR LAYOUT") { saveAndHide() })
        card.addView(divider())
        card.addView(menuItem("🗑️", "RESETAR") {
            activePkg?.let { store.delete(it) }
            btns.forEach { runCatching { wm.removeView(it.view) } }; btns.clear(); isSaved = false
            Toast.makeText(service, "Layout resetado", Toast.LENGTH_SHORT).show()
            hideModMenu()
        })
        card.addView(divider())
        card.addView(menuItem("❌", "FECHAR") { hideModMenu() })

        // Arrastar menu
        var dX2 = 0f; var dY2 = 0f
        root.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { dX2 = e.rawX - lp.x; dY2 = e.rawY - lp.y; true }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = (e.rawX - dX2).toInt(); lp.y = (e.rawY - dY2).toInt()
                    runCatching { wm.updateViewLayout(root, lp) }; true
                }
                else -> false
            }
        }

        root.addView(card); wm.addView(root, lp); modMenuView = root
    }

    private fun buildButtonGrid(): LinearLayout {
        val container = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }
        val buttonsPerRow = 4
        val available = ALL_BUTTONS.filter { label -> btns.none { it.label == label } }

        if (available.isEmpty()) {
            container.addView(TextView(service).apply {
                text = "Todos os botões já adicionados"; textSize = 12f
                setTextColor(Color.GRAY); gravity = Gravity.CENTER
                setPadding(0,(8*d).toInt(),0,(8*d).toInt())
            })
            return container
        }

        available.chunked(buttonsPerRow).forEach { rowLabels ->
            val row = LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0,(4*d).toInt(),0,(4*d).toInt())
            }
            rowLabels.forEach { label ->
                val btn = TextView(service).apply {
                    text = label; gravity = Gravity.CENTER; textSize = 13f
                    setTextColor(ORANGE)
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.parseColor("#22FF8C00"))
                        setStroke((1*d).toInt(), ORANGE)
                        cornerRadius = 8*d
                    }
                    val s = (52*d).toInt()
                    layoutParams = LinearLayout.LayoutParams(s, s).apply { marginEnd = (8*d).toInt() }
                    setOnClickListener {
                        addBtnAtCenter(label)
                        // Fecha e reabre o menu pra atualizar a lista
                        hideModMenu(); showModMenu()
                        Toast.makeText(service, "$label adicionado! Arraste para posicionar.", Toast.LENGTH_SHORT).show()
                    }
                }
                row.addView(btn)
            }
            container.addView(row)
        }
        return container
    }

    private fun hideModMenu() {
        modMenuView?.let { runCatching { wm.removeView(it) } }; modMenuView = null
        if (isSaved) setBtnsVisible(false)
    }

    private fun saveAndHide() {
        val pkg = activePkg ?: return
        val layout = btns.map { ButtonPos(it.label, it.lp.x, it.lp.y) }
        store.save(pkg, layout); isSaved = true
        hideModMenu()
        Toast.makeText(service, "✅ Layout salvo! Botões ocultos durante o jogo.", Toast.LENGTH_SHORT).show()
    }

    // ── BOTÕES OVERLAY ───────────────────────────────────────────────────

    private fun addBtnAtCenter(label: String) {
        val dm = service.resources.displayMetrics
        val cx = dm.widthPixels / 2
        val cy = dm.heightPixels / 2
        addBtn(label, cx, cy, false)
    }

    private fun addBtn(label: String, px: Int, py: Int, invisible: Boolean) {
        val isAnalog = label == "L3" || label == "R3"
        val size = if (isAnalog) (90*d).toInt() else btnSize
        val view = if (isAnalog) buildAnalog(label) else buildButton(label)

        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = px; y = py }

        val btn = Btn(label, view, lp)
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false

        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY; startX = lp.x; startY = lp.y; moved = false
                    val r = Runnable { if (!moved) startHold(btn) }
                    btn.pending = r; main.postDelayed(r, HOLD_MS); true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (moved || abs(dx) > slop || abs(dy) > slop) {
                        moved = true; btn.pending?.let { main.removeCallbacks(it) }
                        if (btn.holding) stopHold(btn)
                        lp.x = startX + dx.toInt(); lp.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(view, lp) }
                    }; true
                }
                MotionEvent.ACTION_UP -> {
                    btn.pending?.let { main.removeCallbacks(it) }
                    if (btn.holding) stopHold(btn) else if (!moved) pressGame(btn)
                    true
                }
                else -> true
            }
        }

        if (invisible) {
            view.alpha = 0f
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }

        wm.addView(view, lp); btns += btn
    }

    private fun buildButton(label: String) = TextView(service).apply {
        text = label; gravity = Gravity.CENTER; textSize = 12f; setTextColor(ORANGE)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#CC000000"))
            setStroke((2*d).toInt(), ORANGE)
        }
        minimumWidth = btnSize; minimumHeight = btnSize
    }

    private fun buildAnalog(label: String): FrameLayout {
        val outer = FrameLayout(service)
        outer.addView(View(service).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#CC000000")); setStroke((2*d).toInt(), ORANGE) }
            layoutParams = FrameLayout.LayoutParams((90*d).toInt(),(90*d).toInt())
        })
        outer.addView(View(service).apply {
            val ds = (20*d).toInt()
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ORANGE) }
            layoutParams = FrameLayout.LayoutParams(ds,ds,Gravity.CENTER)
        })
        outer.addView(TextView(service).apply {
            text = label; textSize = 10f; setTextColor(ORANGE)
            layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,FrameLayout.LayoutParams.WRAP_CONTENT,Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        })
        return outer
    }

    private fun divider() = View(service).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,1).apply { topMargin=(6*d).toInt(); bottomMargin=(6*d).toInt() }
        setBackgroundColor(Color.parseColor("#33FF8C00"))
    }

    private fun menuItem(icon: String, text: String, onClick: () -> Unit): LinearLayout {
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding((8*d).toInt(),(10*d).toInt(),(8*d).toInt(),(10*d).toInt())
            setOnClickListener { onClick() }
        }
        row.addView(TextView(service).apply { this.text = icon; textSize = 16f; setTextColor(Color.WHITE); setPadding(0,0,(12*d).toInt(),0) })
        row.addView(TextView(service).apply {
            this.text = text; textSize = 13f; setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f)
        })
        row.addView(TextView(service).apply { this.text = "›"; textSize = 18f; setTextColor(Color.GRAY) })
        return row
    }

    // ── TOQUE / HOLD ──────────────────────────────────────────────────────

    private fun vibrateTap() {
        if (!AppPrefs.vibration(service)) return
        service.getSystemService(android.os.Vibrator::class.java)
            ?.vibrate(android.os.VibrationEffect.createOneShot(20, 120))
    }

    private fun pressGame(btn: Btn) {
        vibrateTap()
        setTouchable(btn, false)
        main.postDelayed({
            val cx = btn.lp.x + btnSize/2f; val cy = btn.lp.y + btnSize/2f
            service.sendSegment(null, cx, cy, false) { setTouchable(btn, true) }
        }, 40L)
    }

    private fun startHold(btn: Btn) {
        vibrateTap()
        btn.holding = true; btn.lastWasFinal = false; btn.lastStroke = null
        setTouchable(btn, false)
        main.postDelayed({ holdStep(btn) }, 40L)
        main.postDelayed({ if (btn.holding) stopHold(btn) }, 15_000L)
    }

    private fun stopHold(btn: Btn) { btn.holding = false; holdStep(btn) }

    private fun holdStep(btn: Btn) {
        if (btn.inFlight || btn.lastWasFinal) return
        val last = !btn.holding; btn.inFlight = true; btn.lastWasFinal = last
        val cx = btn.lp.x + btnSize/2f; val cy = btn.lp.y + btnSize/2f
        try {
            btn.lastStroke = service.sendSegment(btn.lastStroke, cx, cy, !last) {
                btn.inFlight = false
                if (btn.lastWasFinal) setTouchable(btn, true) else holdStep(btn)
            }
        } catch (e: Exception) { btn.inFlight = false; btn.lastWasFinal = true; setTouchable(btn, true) }
    }

    private fun setTouchable(btn: Btn, on: Boolean) {
        val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        btn.lp.flags = if (on) btn.lp.flags and f.inv() else btn.lp.flags or f
        runCatching { wm.updateViewLayout(btn.view, btn.lp) }
    }

    companion object {
        private val ORANGE = Color.rgb(255, 140, 0)
        private const val HOLD_MS = 150L
    }
}
