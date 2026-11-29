package com.gamepadmapper

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.InputDevice
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val d by lazy { resources.displayMetrics.density }

    private lateinit var store: ProfileStore
    private lateinit var pageHome: View
    private lateinit var pageGames: View
    private lateinit var pageConfig: View
    private lateinit var tabHome: TextView
    private lateinit var tabGames: TextView
    private lateinit var tabConfig: TextView
    private lateinit var controllerStatus: TextView
    private lateinit var controllerName: TextView
    private lateinit var gameList: LinearLayout
    private lateinit var btnMyGames: View
    private lateinit var btnLogin: TextView
    private lateinit var switchVibration: Switch
    private lateinit var accessStatus: TextView
    private lateinit var themeViews: Map<String, View>

    // Prefixos de apps do sistema/fabricante que não são jogos
    private val SYSTEM_PREFIXES = listOf(
        "com.android.", "com.samsung.", "com.sec.",
        "com.google.android.", "com.qualcomm.", "com.mediatek."
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = ProfileStore(this)

        pageHome   = findViewById(R.id.pageHome)
        pageGames  = findViewById(R.id.pageGames)
        pageConfig = findViewById(R.id.pageConfig)
        tabHome    = findViewById(R.id.tabHome)
        tabGames   = findViewById(R.id.tabGames)
        tabConfig  = findViewById(R.id.tabConfig)
        controllerStatus = findViewById(R.id.controllerStatus)
        controllerName   = findViewById(R.id.controllerName)
        gameList         = findViewById(R.id.gameList)
        btnMyGames       = findViewById(R.id.btnMyGames)
        btnLogin         = findViewById(R.id.btnLogin)
        switchVibration  = findViewById(R.id.switchVibration)
        accessStatus     = findViewById(R.id.accessStatus)
        themeViews = mapOf(
            "orange" to findViewById(R.id.themeOrange),
            "blue"   to findViewById(R.id.themeBlue),
            "purple" to findViewById(R.id.themePurple),
            "red"    to findViewById(R.id.themeRed)
        )

        tabHome.setOnClickListener { showPage(0) }
        tabGames.setOnClickListener { showPage(1) }
        tabConfig.setOnClickListener { showPage(2) }
        btnMyGames.setOnClickListener { showPage(1) }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showPage(2) }
        findViewById<View>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        btnLogin.setOnClickListener {
            Toast.makeText(this, "Login Google em breve", Toast.LENGTH_SHORT).show()
        }
        switchVibration.setOnCheckedChangeListener { _, checked ->
            AppPrefs.setVibration(this, checked)
        }
        themeViews.forEach { (name, view) ->
            view.setOnClickListener {
                if (AppPrefs.accent(this) != name) {
                    AppPrefs.setAccent(this, name)
                    recreate()
                }
            }
        }

        showPage(0)
    }

    override fun onResume() {
        super.onResume()
        refresh()
        loadGames()
    }

    private fun showPage(index: Int) {
        pageHome.visibility   = if (index == 0) View.VISIBLE else View.GONE
        pageGames.visibility  = if (index == 1) View.VISIBLE else View.GONE
        pageConfig.visibility = if (index == 2) View.VISIBLE else View.GONE
        val accent = AppPrefs.color(this)
        val gray = getColor(R.color.gray)
        tabHome.setTextColor(if (index == 0) accent else gray)
        tabGames.setTextColor(if (index == 1) accent else gray)
        tabConfig.setTextColor(if (index == 2) accent else gray)
    }

    private fun refresh() {
        val accent = AppPrefs.color(this)

        // Modelo do controle Bluetooth (nome que o próprio controle envia)
        val name = detectController()
        if (name != null) {
            controllerStatus.text = "● CONECTADO"
            controllerStatus.setTextColor(accent)
            controllerName.text = name
        } else {
            controllerStatus.text = "● NENHUM CONTROLE"
            controllerStatus.setTextColor(getColor(R.color.gray))
            controllerName.text = "Ligue o Bluetooth e pareie o controle"
        }

        val serviceOn = MapperAccessibilityService.instance != null
        accessStatus.text = if (serviceOn) "Ativo" else "Desativado — toque para ativar"
        accessStatus.setTextColor(if (serviceOn) accent else getColor(R.color.gray))

        switchVibration.isChecked = AppPrefs.vibration(this)

        val mapped = store.packages()
        findViewById<TextView>(R.id.statSessions).text = mapped.size.toString()
        findViewById<TextView>(R.id.statGames).text = mapped.size.toString()
        findViewById<TextView>(R.id.statButtons).text =
            mapped.sumOf { store.load(it)?.size ?: 0 }.toString()

        applyTheme()
        showPage(currentPage())
    }

    private fun currentPage(): Int = when {
        pageGames.visibility == View.VISIBLE -> 1
        pageConfig.visibility == View.VISIBLE -> 2
        else -> 0
    }

    private fun applyTheme() {
        val accent = AppPrefs.color(this)
        val current = AppPrefs.accent(this)

        btnMyGames.background = roundRect(accent, 16f)
        btnLogin.background = roundRect(accent, 16f)
        findViewById<TextView>(R.id.statSessions).setTextColor(accent)
        findViewById<TextView>(R.id.statGames).setTextColor(accent)
        findViewById<TextView>(R.id.statButtons).setTextColor(accent)

        themeViews.forEach { (name, view) ->
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(AppPrefs.THEMES.getValue(name))
                if (name == current) setStroke((3 * d).toInt(), Color.WHITE)
            }
        }
    }

    private fun roundRect(color: Int, radiusDp: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radiusDp * d
    }

    private fun detectController(): String? {
        for (id in InputDevice.getDeviceIds()) {
            val dev = InputDevice.getDevice(id) ?: continue
            val src = dev.sources
            val isPad = (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                    (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
            if (isPad && !dev.isVirtual) return dev.name
        }
        return null
    }

    private fun installedFromStore(pkg: String): Boolean {
        return try {
            val installer = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                packageManager.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                packageManager.getInstallerPackageName(pkg)
            } ?: return false
            installer == "com.android.vending" ||
                    installer == "com.sec.android.app.samsungapps" ||
                    installer == "com.samsung.android.galaxyapps"
        } catch (e: Exception) { false }
    }

    private fun loadGames() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(intent, 0)
            .filter { info ->
                val pkg = info.activityInfo.packageName
                pkg != packageName &&
                        SYSTEM_PREFIXES.none { pkg.startsWith(it) } &&
                        installedFromStore(pkg)
            }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        gameList.removeAllViews()

        if (apps.isEmpty()) {
            gameList.addView(TextView(this).apply {
                text = "Nenhum jogo da Play Store ou Galaxy Store encontrado"
                textSize = 14f
                setTextColor(getColor(R.color.gray))
                setPadding(0, (16 * d).toInt(), 0, 0)
            })
            return
        }

        val accent = AppPrefs.color(this)

        apps.forEach { info ->
            val pkg = info.activityInfo.packageName
            val label = info.loadLabel(pm).toString()

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (14 * d).toInt(), 0, (14 * d).toInt())
                gravity = Gravity.CENTER_VERTICAL
            }

            val icon = ImageView(this).apply {
                setImageDrawable(info.loadIcon(pm))
                layoutParams = LinearLayout.LayoutParams((52 * d).toInt(), (52 * d).toInt())
                    .apply { marginEnd = (16 * d).toInt() }
            }

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(this).apply {
                text = label; textSize = 15f
                setTextColor(getColor(R.color.white))
            })
            col.addView(TextView(this).apply {
                text = pkg; textSize = 10f
                setTextColor(getColor(R.color.gray))
            })

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (8 * d).toInt(), 0, 0)
                gravity = Gravity.CENTER_VERTICAL
            }

            btnRow.addView(TextView(this).apply {
                text = "▶ ABRIR"; textSize = 12f
                setTextColor(getColor(R.color.white))
                background = GradientDrawable().apply {
                    setColor(getColor(R.color.card))
                    cornerRadius = 8 * d
                    setStroke((1 * d).toInt(), accent)
                }
                setPadding((14 * d).toInt(), (6 * d).toInt(), (14 * d).toInt(), (6 * d).toInt())
                setOnClickListener { pm.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } }
            })

            btnRow.addView(TextView(this).apply {
                text = if (store.load(pkg) != null) "✔ MAPEADO" else "MAPEAR"
                textSize = 12f
                setTextColor(accent)
                setPadding((16 * d).toInt(), (6 * d).toInt(), 0, (6 * d).toInt())
                setOnClickListener {
                    if (store.load(pkg) == null) {
                        store.save(pkg, defaultLayout(this@MainActivity))
                        text = "✔ MAPEADO"
                    }
                }
            })

            col.addView(btnRow)
            row.addView(icon)
            row.addView(col)
            gameList.addView(row)
            gameList.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                setBackgroundColor(getColor(R.color.divider))
            })
        }
    }
}
