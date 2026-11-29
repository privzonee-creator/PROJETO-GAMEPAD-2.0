package com.gamepadmapper

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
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

    // Instaladores reconhecidos como lojas
    private val STORE_INSTALLERS = setOf(
        "com.android.vending",        // Google Play Store
        "com.sec.android.app.samsungapps", // Galaxy Store
        "com.samsung.android.galaxyapps",  // Galaxy Store (alternativo)
        "com.google.android.packageinstaller"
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

    private fun installedFromStore(pkg: String): Boolean {
        return try {
            // API 30+ usa getInstallSourceInfo
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                val info = packageManager.getInstallSourceInfo(pkg)
                val installer = info.installingPackageName ?: return false
                STORE_INSTALLERS.any { installer.startsWith(it) }
            } else {
                @Suppress("DEPRECATION")
                val installer = packageManager.getInstallerPackageName(pkg) ?: return false
                STORE_INSTALLERS.any { installer.startsWith(it) }
            }
        } catch (e: Exception) { false }
    }

    private fun loadGames() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        val apps = pm.queryIntentActivities(intent, 0)
            .filter { info ->
                val pkg = info.activityInfo.packageName
                pkg != packageName && installedFromStore(pkg)
            }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }

        gameList.removeAllViews()
        val d = resources.displayMetrics.density

        if (apps.isEmpty()) {
            gameList.addView(TextView(this).apply {
                text = "Nenhum jogo da Play Store ou Galaxy Store encontrado"
                textSize = 14f; setTextColor(getColor(R.color.gray))
                setPadding(0, 32, 0, 0)
            })
            return
        }

        apps.forEach { info ->
            val pkg   = info.activityInfo.packageName
            val label = info.loadLabel(pm).toString()

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (14*d).toInt(), 0, (14*d).toInt())
                gravity = Gravity.CENTER_VERTICAL
            }

            val icon = ImageView(this).apply {
                setImageDrawable(info.loadIcon(pm))
                layoutParams = LinearLayout.LayoutParams((52*d).toInt(),(52*d).toInt())
                    .apply { marginEnd = (16*d).toInt() }
            }

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(this).apply {
                text = label; textSize = 15f; setTextColor(getColor(R.color.white))
            })
            col.addView(TextView(this).apply {
                text = pkg; textSize = 10f; setTextColor(getColor(R.color.gray))
            })

            val btnRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, (8*d).toInt(), 0, 0)
                gravity = Gravity.CENTER_VERTICAL
            }

            btnRow.addView(TextView(this).apply {
                text = "▶ ABRIR"; textSize = 12f; setTextColor(getColor(R.color.white))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(getColor(R.color.card)); cornerRadius = 8*d
                    setStroke((1*d).toInt(), getColor(R.color.orange))
                }
                setPadding((14*d).toInt(),(6*d).toInt(),(14*d).toInt(),(6*d).toInt())
                setOnClickListener { pm.getLaunchIntentForPackage(pkg)?.let { startActivity(it) } }
            })

            btnRow.addView(TextView(this).apply {
                text = if (store.load(pkg) != null) "✔ MAPEADO" else "MAPEAR"
                textSize = 12f; setTextColor(getColor(R.color.orange))
                setPadding((16*d).toInt(),(6*d).toInt(),0,(6*d).toInt())
                setOnClickListener {
                    if (store.load(pkg) == null) {
                        store.save(pkg, defaultLayout(this@MainActivity))
                        text = "✔ MAPEADO"
                    }
                }
            })

            col.addView(btnRow)
            row.addView(icon); row.addView(col)
            gameList.addView(row)
            gameList.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1)
                setBackgroundColor(getColor(R.color.divider))
            })
        }
    }
}
