package com.gamepadmapper

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var store: ProfileStore
    private lateinit var pageHome: View
    private lateinit var pageGames: View
    private lateinit var pageConfig: View
    private lateinit var tabHome: TextView
    private lateinit var tabGames: TextView
    private lateinit var tabConfig: TextView
    private lateinit var controllerStatus: TextView
    private lateinit var gameList: LinearLayout

    private val SYSTEM_BLACKLIST = setOf(
        "com.android", "com.google.android.googlequicksearchbox",
        "com.samsung", "com.sec", "com.qualcomm", "com.mediatek",
        "com.miui", "com.huawei", "com.lge", "com.sonyericsson",
        "com.htc", "com.motorola", "com.oneplus", "com.oppo",
        "com.vivo", "com.zte", "com.transsion", "com.infinix",
        "com.tecno", "android", "com.google.android.apps",
        "com.google.android.gms", "com.google.android.gsf"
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
        gameList   = findViewById(R.id.gameList)

        tabHome.setOnClickListener { showPage(0) }
        tabGames.setOnClickListener { showPage(1) }
        tabConfig.setOnClickListener { showPage(2) }
        findViewById<View>(R.id.btnMyGames).setOnClickListener { showPage(1) }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showPage(2) }
        findViewById<View>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        showPage(0)
        loadGames()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun showPage(index: Int) {
        pageHome.visibility   = if (index == 0) View.VISIBLE else View.GONE
        pageGames.visibility  = if (index == 1) View.VISIBLE else View.GONE
        pageConfig.visibility = if (index == 2) View.VISIBLE else View.GONE
        val ORANGE = getColor(R.color.orange)
        val GRAY   = getColor(R.color.gray)
        tabHome.setTextColor(if (index == 0) ORANGE else GRAY)
        tabGames.setTextColor(if (index == 1) ORANGE else GRAY)
        tabConfig.setTextColor(if (index == 2) ORANGE else GRAY)
    }

    private fun refresh() {
        val active = MapperAccessibilityService.instance != null
        controllerStatus.text = if (active) "● CONECTADO" else "● AGUARDANDO CONEXÃO..."
        controllerStatus.setTextColor(
            if (active) getColor(R.color.orange) else getColor(R.color.gray)
        )
        findViewById<TextView>(R.id.statSessions).text = store.packages().size.toString()
        findViewById<TextView>(R.id.statGames).text    = store.packages().size.toString()
        findViewById<TextView>(R.id.statButtons).text  =
            store.packages().sumOf { store.load(it)?.size ?: 0 }.toString()
    }

    private fun isGame(info: ResolveInfo, pm: PackageManager): Boolean {
        val pkg = info.activityInfo.packageName
        if (pkg == packageName) return false
        if (SYSTEM_BLACKLIST.any { pkg.startsWith(it) }) return false
        val appInfo = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull() ?: return false
        val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
        val isUpdated = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        if (isSystem && !isUpdated) return false
        return true
    }

    private fun loadGames() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(intent, PackageManager.GET_META_DATA)
            .filter { isGame(it, pm) }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        gameList.removeAllViews()

        if (apps.isEmpty()) {
            gameList.addView(TextView(this).apply {
                text = "Nenhum app encontrado"
                textSize = 14f
                setTextColor(getColor(R.color.gray))
                setPadding(0, 32, 0, 0)
            })
            return
        }

        apps.forEach { info ->
            val pkg   = info.activityInfo.packageName
            val label = info.loadLabel(pm).toString()

            // Row
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 16, 0, 16)
                gravity = android.view.Gravity.CENTER_VERTICAL
            }

            // Ícone
            val icon = ImageView(this).apply {
                setImageDrawable(info.loadIcon(pm))
                layoutParams = LinearLayout.LayoutParams(80, 80).apply { marginEnd = 20 }
            }

            // Coluna central
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(this).apply {
                text = label; textSize = 15f
                setTextColor(getColor(R.color.white))
            })
            col.addView(TextView(this).apply {
                text = pkg; textSize = 11f
                setTextColor(getColor(R.color.gray))
            })

            // Botões lado a lado
            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 8, 0, 0)
            }

            // ABRIR JOGO
            val btnOpen = TextView(this).apply {
                text = "▶ ABRIR"
                textSize = 12f
                setTextColor(getColor(R.color.white))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(getColor(R.color.card))
                    cornerRadius = 8 * resources.displayMetrics.density
                    setStroke(1, getColor(R.color.orange))
                }
                setPadding(16, 8, 16, 8)
                setOnClickListener {
                    val launchIntent = pm.getLaunchIntentForPackage(pkg)
                    if (launchIntent != null) startActivity(launchIntent)
                }
            }

            // MAPEAR
            val btnMap = TextView(this).apply {
                text = if (store.load(pkg) != null) "✔ MAPEADO" else "MAPEAR"
                textSize = 12f
                setTextColor(getColor(R.color.orange))
                setPadding(20, 8, 0, 8)
                setOnClickListener {
                    if (store.load(pkg) == null) {
                        store.save(pkg, defaultLayout(this@MainActivity))
                        text = "✔ MAPEADO"
                    }
                }
            }

            btnRow.addView(btnOpen)
            btnRow.addView(btnMap)
            col.addView(btnRow)

            row.addView(icon)
            row.addView(col)

            // Divisor
            val divider = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1
                )
                setBackgroundColor(getColor(R.color.divider))
            }

            gameList.addView(row)
            gameList.addView(divider)
        }
    }
}
