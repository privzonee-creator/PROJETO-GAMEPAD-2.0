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
    private var sessions = 0
    private var gamesCount = 0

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

        // Tabs
        tabHome.setOnClickListener { showPage(0) }
        tabGames.setOnClickListener { showPage(1) }
        tabConfig.setOnClickListener { showPage(2) }

        // Botões home
        findViewById<View>(R.id.btnMyGames).setOnClickListener { showPage(1) }
        findViewById<View>(R.id.btnSettings).setOnClickListener { showPage(2) }

        // Config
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
        pageHome.visibility  = if (index == 0) View.VISIBLE else View.GONE
        pageGames.visibility = if (index == 1) View.VISIBLE else View.GONE
        pageConfig.visibility= if (index == 2) View.VISIBLE else View.GONE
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
        sessions = store.packages().size
        gamesCount = store.packages().size
        findViewById<TextView>(R.id.statSessions).text = sessions.toString()
        findViewById<TextView>(R.id.statGames).text = gamesCount.toString()
        findViewById<TextView>(R.id.statButtons).text =
            store.packages().sumOf { store.load(it)?.size ?: 0 }.toString()
    }

    private fun loadGames() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val apps: List<ResolveInfo> = pm.queryIntentActivities(intent, PackageManager.GET_META_DATA)
            .sortedBy { it.loadLabel(pm).toString() }

        gameList.removeAllViews()
        apps.forEach { info ->
            val pkg = info.activityInfo.packageName
            val label = info.loadLabel(pm).toString()

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, 20, 0, 20)
            }

            val icon = ImageView(this).apply {
                setImageDrawable(info.loadIcon(pm))
                layoutParams = LinearLayout.LayoutParams(96, 96).apply { marginEnd = 24 }
            }

            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val name = TextView(this).apply {
                text = label
                textSize = 15f
                setTextColor(getColor(R.color.white))
            }

            val pkgTv = TextView(this).apply {
                text = pkg
                textSize = 11f
                setTextColor(getColor(R.color.gray))
            }

            val btn = TextView(this).apply {
                text = if (store.load(pkg) != null) "✔ MAPEADO" else "MAPEAR"
                textSize = 12f
                setTextColor(getColor(R.color.orange))
                setPadding(0, 8, 0, 0)
                setOnClickListener {
                    if (store.load(pkg) == null) {
                        store.save(pkg, defaultLayout(this@MainActivity))
                        text = "✔ MAPEADO"
                    }
                }
            }

            col.addView(name)
            col.addView(pkgTv)
            col.addView(btn)
            row.addView(icon)
            row.addView(col)

            val divider = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1
                ).apply { topMargin = 2 }
                setBackgroundColor(getColor(R.color.divider))
            }

            gameList.addView(row)
            gameList.addView(divider)
        }
    }
}
