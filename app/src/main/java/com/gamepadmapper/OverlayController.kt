package com.gamepadmapper

import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class OverlayController(private val service: MapperAccessibilityService) {

    private inner class Btn(
        val label: String,
        val keyCode: Int,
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
    private val overlayFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    private val launchers: Set<String> = findLaunchers()

    private val btns = mutableListOf<Btn>()
    private var fabView: View? = null
    private var fabLp: WindowManager.LayoutParams? = null
    private var fabOn = false
    private var menuRoot: View? = null
    private var menuCard: LinearLayout? = null
    private var menuLp: WindowManager.LayoutParams? = null
    private var dragDX = 0f
    private var dragDY = 0f
    private var activePkg: String? = null
    private var isSaved = false
    private var captureMode = false

    // Troca de app é "debounced": eventos em rajada (splash, launcher, etc.)
    // contam como uma única troca, sem recriar nada na tela.
    private var pendingPkg: String? = null
    private val applyRunnable = Runnable { pendingPkg?.let { applyForeground(it) } }

    init {
        createFab()
    }

    // ── EVENTOS DE JANELA ────────────────────────────────────────────

    fun onForegroundChanged(pkg: String) {
        if (pkg == SYSTEM_UI) return
        pendingPkg = pkg
        main.removeCallbacks(applyRunnable)
        main.postDelayed(applyRunnable, DEBOUNCE_MS)
    }

    private fun applyForeground(pkg: String) {
        val inGame = pkg != service.packageName && pkg !in launchers
        if (!inGame) {
            closeGame()
            setFabOn(false)
            return
        }
        setFabOn(true)
        if (pkg == activePkg) return          // mesmo app: nada muda
        closeGame()
        activePkg = pkg
        store.load(pkg)?.let { saved ->
            isSaved = true
            show(saved, invisible = true)
        }
    }

    fun hide() {
        main.removeCallbacks(applyRunnable)
        closeGame()
        fabView?.let { runCatching { wm.removeView(it) } }
        fabView = null
        fabLp = null
    }

    // Remove botões e painel do jogo atual, mantendo o botão flutuante
    private fun closeGame() {
        hideModMenu()
        btns.forEach { b ->
            b.pending?.let { main.removeCallbacks(it) }
            runCatching { wm.removeView(b.view) }
        }
        btns.clear()
        isSaved = false
        activePkg = null
    }

    // ── TECLAS DO CONTROLE ───────────────────────────────────────────

    fun onKey(e: KeyEvent): Boolean {
        if (activePkg == null) return false
        val down = e.action == KeyEvent.ACTION_DOWN
        val up = e.action == KeyEvent.ACTION_UP
        if (!down && !up) return false

        if (e.keyCode == KeyEvent.KEYCODE_BUTTON_START) {
            if (down && e.repeatCount == 0) toggleMenu()
            return true
        }

        if (captureMode) {
            if (down && e.repeatCount == 0) addFromCapture(e.keyCode)
            return true
        }

        val btn = btns.firstOrNull { it.keyCode != 0 && it.keyCode == e.keyCode } ?: return false
        if (down && e.repeatCount == 0 && !btn.holding) startHold(btn)
        if (up && btn.holding) stopHold(btn)
        return true
    }

    // ── BOTÃO FLUTUANTE (criado uma vez, só mostra/esconde) ──────────

    private fun createFab() {
        val size = (56 * d).toInt()
        val fab = TextView(service).apply {
            text = "🎮"
            textSize = 22f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ORANGE)
            }
        }
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            overlayFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (16 * d).toInt()
            y = (120 * d).toInt()
        }

        fab.alpha = 0f
        var dX = 0f
        var dY = 0f
        var moved = false
        fab.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dX = e.rawX - lp.x; dY = e.rawY - lp.y; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val nx = (e.rawX - dX).toInt()
                    val ny = (e.rawY - dY).toInt()
                    if (moved || abs(nx - lp.x) > slop || abs(ny - lp.y) > slop) {
                        moved = true
                        lp.x = nx
                        lp.y = ny
                        runCatching { wm.updateViewLayout(fab, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) toggleMenu()
                    true
                }
                else -> true
            }
        }
        wm.addView(fab, lp)
        fabView = fab
        fabLp = lp
        fabOn = false
    }

    private fun setFabOn(on: Boolean) {
        if (fabOn == on) return
        fabOn = on
        val fab = fabView ?: return
        val lp = fabLp ?: return
        fab.alpha = if (on) 1f else 0f
        val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        lp.flags = if (on) lp.flags and f.inv() else lp.flags or f
        runCatching { wm.updateViewLayout(fab, lp) }
    }

    private fun findLaunchers(): Set<String> {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return service.packageManager.queryIntentActivities(home, 0)
            .map { it.activityInfo.packageName }
            .toSet()
    }

    // ── PAINEL (MOD MENU) ────────────────────────────────────────────

    private fun toggleMenu() {
        if (menuRoot != null) hideModMenu() else showModMenu()
    }

    private fun showModMenu() {
        if (menuRoot != null) return
        if (btns.isNotEmpty()) setBtnsVisible(true)

        val root = FrameLayout(service)
        val lp = WindowManager.LayoutParams(
            (300 * d).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            overlayFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (24 * d).toInt()
            y = (60 * d).toInt()
        }
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE000000"))
                setStroke((2 * d).toInt(), ORANGE)
                cornerRadius = 16 * d
            }
            val p = (16 * d).toInt()
            setPadding(p, (12 * d).toInt(), p, p)
        }
        root.addView(card)
        wm.addView(root, lp)
        menuRoot = root
        menuCard = card
        menuLp = lp
        renderMenu()
    }

    private fun renderMenu() {
        val card = menuCard ?: return
        card.removeAllViews()

        val header = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(tv("🎮", 22f, ORANGE).apply { setPadding(0, 0, (8 * d).toInt(), 0) })
        val titleCol = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(tv("MOD MENU", 16f, ORANGE, bold = true))
        titleCol.addView(tv("NS GAMEPAD", 9f, Color.LTGRAY))
        header.addView(titleCol)
        header.addView(tv("✕", 20f, Color.WHITE).apply { setOnClickListener { hideModMenu() } })
        header.setOnTouchListener { _, e ->
            val lp = menuLp ?: return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragDX = e.rawX - lp.x; dragDY = e.rawY - lp.y; true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = (e.rawX - dragDX).toInt()
                    lp.y = (e.rawY - dragDY).toInt()
                    menuRoot?.let { runCatching { wm.updateViewLayout(it, lp) } }
                    true
                }
                else -> true
            }
        }
        card.addView(header)
        card.addView(divider())

        if (captureMode) {
            card.addView(tv("APERTE UM BOTÃO NO CONTROLE", 13f, ORANGE, bold = true))
            card.addView(tv("O botão apertado vira um botão no jogo. START não pode ser usado.", 10f, Color.GRAY))
            card.addView(item("✖", "CANCELAR", false) {
                captureMode = false
                renderMenu()
            })
        } else {
            card.addView(item("＋", "SELECIONAR BOTÃO", true) {
                captureMode = true
                renderMenu()
            })
        }
        card.addView(divider())

        card.addView(tv("BOTÕES (${btns.size})", 11f, ORANGE, bold = true))
        if (btns.isEmpty()) card.addView(tv("Nenhum botão ainda", 12f, Color.GRAY))
        btns.toList().forEach { card.addView(buttonRow(it)) }
        card.addView(divider())

        card.addView(item("💾", "SALVAR E OCULTAR", false) { saveAndHide() })
        card.addView(item("🗑️", "RESETAR", false) { resetLayout() })
        card.addView(item("❌", "FECHAR", false) { hideModMenu() })
    }

    private fun buttonRow(b: Btn): LinearLayout {
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        val origin = if (b.keyCode != 0) "controle" else "toque"
        row.addView(tv("${b.label}  ·  $origin", 14f, Color.WHITE, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(tv("REMOVER", 11f, Color.GRAY).apply {
            setOnClickListener { removeBtn(b) }
        })
        return row
    }

    private fun item(icon: String, label: String, highlighted: Boolean, onClick: () -> Unit): LinearLayout {
        val fg = if (highlighted) Color.BLACK else Color.WHITE
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt())
            if (highlighted) {
                background = GradientDrawable().apply {
                    setColor(ORANGE)
                    cornerRadius = 8 * d
                }
            }
            setOnClickListener { onClick() }
        }
        row.addView(tv(icon, 16f, fg).apply { setPadding(0, 0, (12 * d).toInt(), 0) })
        row.addView(tv(label, 13f, fg, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(tv("›", 18f, if (highlighted) Color.BLACK else Color.GRAY))
        return row
    }

    private fun hideModMenu() {
        menuRoot?.let { runCatching { wm.removeView(it) } }
        menuRoot = null
        menuCard = null
        menuLp = null
        captureMode = false
        if (isSaved) setBtnsVisible(false)
    }

    private fun saveAndHide() {
        autosave()
        hideModMenu()
        toast("✅ Layout salvo. Botões ocultos durante o jogo.")
    }

    private fun resetLayout() {
        activePkg?.let { store.delete(it) }
        btns.toList().forEach { b ->
            b.pending?.let { main.removeCallbacks(it) }
            runCatching { wm.removeView(b.view) }
        }
        btns.clear()
        isSaved = false
        renderMenu()
        toast("Layout resetado")
    }

    private fun removeBtn(b: Btn) {
        b.pending?.let { main.removeCallbacks(it) }
        runCatching { wm.removeView(b.view) }
        btns.remove(b)
        autosave()
        renderMenu()
    }

    // ── CAPTURA PELO CONTROLE ────────────────────────────────────────

    private fun addFromCapture(code: Int) {
        val name = keyName(code)
        if (name == null) {
            toast("Esse botão não é suportado. Tente outro.")
            return
        }
        if (btns.any { it.keyCode == code }) {
            toast("$name já está adicionado")
            return
        }
        val dm = service.resources.displayMetrics
        addBtn(name, dm.widthPixels / 2 - btnSize / 2, dm.heightPixels / 2 - btnSize / 2, false, code)
        captureMode = false
        autosave()
        renderMenu()
        toast("$name adicionado! Arraste até o botão do jogo.")
    }

    private fun keyName(code: Int): String? = when (code) {
        KeyEvent.KEYCODE_BUTTON_A -> "A"
        KeyEvent.KEYCODE_BUTTON_B -> "B"
        KeyEvent.KEYCODE_BUTTON_X -> "X"
        KeyEvent.KEYCODE_BUTTON_Y -> "Y"
        KeyEvent.KEYCODE_BUTTON_L1 -> "L1"
        KeyEvent.KEYCODE_BUTTON_R1 -> "R1"
        KeyEvent.KEYCODE_BUTTON_L2 -> "L2"
        KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"
        KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"
        KeyEvent.KEYCODE_BUTTON_SELECT -> "SELECT"
        KeyEvent.KEYCODE_DPAD_UP -> "UP"
        KeyEvent.KEYCODE_DPAD_DOWN -> "DOWN"
        KeyEvent.KEYCODE_DPAD_LEFT -> "LEFT"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "RIGHT"
        else -> null
    }

    // ── SALVAMENTO AUTOMÁTICO (local) ────────────────────────────────

    private fun autosave() {
        val pkg = activePkg ?: return
        store.save(pkg, btns.map { ButtonPos(it.label, it.lp.x, it.lp.y, it.keyCode) })
        isSaved = true
    }

    // ── BOTÕES DO OVERLAY ────────────────────────────────────────────

    private fun show(layout: List<ButtonPos>, invisible: Boolean) {
        layout.forEach { addBtn(it.label, it.x, it.y, invisible, it.keyCode) }
    }

    private fun setBtnsVisible(visible: Boolean) {
        btns.forEach { btn ->
            btn.view.alpha = if (visible) 1f else 0f
            val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            btn.lp.flags = if (visible) btn.lp.flags and f.inv() else btn.lp.flags or f
            runCatching { wm.updateViewLayout(btn.view, btn.lp) }
        }
    }

    private fun addBtn(label: String, px: Int, py: Int, invisible: Boolean, keyCode: Int) {
        val isAnalog = label == "L3" || label == "R3"
        val size = if (isAnalog) (90 * d).toInt() else btnSize
        val view = if (isAnalog) buildAnalog(label) else buildButton(label)

        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            overlayFlags,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = px
            y = py
        }

        val btn = Btn(label, keyCode, view, lp)
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        view.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = lp.x; startY = lp.y
                    moved = false
                    val r = Runnable { if (!moved) startHold(btn) }
                    btn.pending = r
                    main.postDelayed(r, HOLD_MS)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (moved || abs(dx) > slop || abs(dy) > slop) {
                        moved = true
                        btn.pending?.let { main.removeCallbacks(it) }
                        if (btn.holding) stopHold(btn)
                        lp.x = startX + dx.toInt()
                        lp.y = startY + dy.toInt()
                        runCatching { wm.updateViewLayout(view, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    btn.pending?.let { main.removeCallbacks(it) }
                    when {
                        btn.holding -> stopHold(btn)
                        moved -> autosave()
                        else -> pressGame(btn)
                    }
                    true
                }
                else -> true
            }
        }

        if (invisible) {
            view.alpha = 0f
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }

        wm.addView(view, lp)
        btns += btn
    }

    private fun buildButton(label: String) = TextView(service).apply {
        text = label
        gravity = Gravity.CENTER
        textSize = 12f
        setTextColor(ORANGE)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor("#CC000000"))
            setStroke((2 * d).toInt(), ORANGE)
        }
        minimumWidth = btnSize
        minimumHeight = btnSize
    }

    private fun buildAnalog(label: String): FrameLayout {
        val outer = FrameLayout(service)
        outer.addView(View(service).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#CC000000"))
                setStroke((2 * d).toInt(), ORANGE)
            }
            layoutParams = FrameLayout.LayoutParams((90 * d).toInt(), (90 * d).toInt())
        })
        outer.addView(View(service).apply {
            val ds = (20 * d).toInt()
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ORANGE)
            }
            layoutParams = FrameLayout.LayoutParams(ds, ds, Gravity.CENTER)
        })
        outer.addView(TextView(service).apply {
            text = label
            textSize = 10f
            setTextColor(ORANGE)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            )
        })
        return outer
    }

    // ── AUXILIARES DE UI ─────────────────────────────────────────────

    private fun divider() = View(service).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
            topMargin = (6 * d).toInt()
            bottomMargin = (6 * d).toInt()
        }
        setBackgroundColor(Color.parseColor("#33FF8C00"))
    }

    private fun tv(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(service).apply {
        text = s
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
    }

    private fun toast(msg: String) {
        Toast.makeText(service, msg, Toast.LENGTH_SHORT).show()
    }

    // ── TOQUES (tap e contínuo) ──────────────────────────────────────

    private fun vibrateTap() {
        if (!AppPrefs.vibration(service)) return
        service.getSystemService(android.os.Vibrator::class.java)
            ?.vibrate(android.os.VibrationEffect.createOneShot(20, 120))
    }

    private fun pressGame(btn: Btn) {
        vibrateTap()
        setTouchable(btn, false)
        main.postDelayed({
            val cx = btn.lp.x + btnSize / 2f
            val cy = btn.lp.y + btnSize / 2f
            service.sendSegment(null, cx, cy, false) { setTouchable(btn, true) }
        }, PRESS_DELAY_MS)
    }

    private fun startHold(btn: Btn) {
        vibrateTap()
        btn.holding = true
        btn.lastWasFinal = false
        btn.lastStroke = null
        setTouchable(btn, false)
        main.postDelayed({ holdStep(btn) }, PRESS_DELAY_MS)
        main.postDelayed({ if (btn.holding) stopHold(btn) }, MAX_HOLD_MS)
    }

    private fun stopHold(btn: Btn) {
        btn.holding = false
        holdStep(btn)
    }

    private fun holdStep(btn: Btn) {
        if (btn.inFlight || btn.lastWasFinal) return
        val last = !btn.holding
        btn.inFlight = true
        btn.lastWasFinal = last
        val cx = btn.lp.x + btnSize / 2f
        val cy = btn.lp.y + btnSize / 2f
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
        val f = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        btn.lp.flags = if (on) btn.lp.flags and f.inv() else btn.lp.flags or f
        runCatching { wm.updateViewLayout(btn.view, btn.lp) }
    }

    companion object {
        private val ORANGE = Color.rgb(255, 140, 0)
        private const val SYSTEM_UI = "com.android.systemui"
        private const val DEBOUNCE_MS = 400L
        private const val HOLD_MS = 150L
        private const val PRESS_DELAY_MS = 40L
        private const val MAX_HOLD_MS = 15_000L
    }
}
