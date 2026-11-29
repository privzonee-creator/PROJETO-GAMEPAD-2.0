package com.gamepadmapper

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var store: ProfileStore
    private lateinit var status: TextView
    private lateinit var list: LinearLayout
    private lateinit var pkgInput: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        store = ProfileStore(this)
        status = findViewById(R.id.status)
        list = findViewById(R.id.profileList)
        pkgInput = findViewById(R.id.pkgInput)

        findViewById<Button>(R.id.btnAccessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btnCreate).setOnClickListener {
            val pkg = pkgInput.text.toString().trim()
            if (pkg.isEmpty()) return@setOnClickListener
            store.save(pkg, defaultLayout(this))
            pkgInput.setText("")
            refresh()
        }

        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        status.setText(
            if (MapperAccessibilityService.instance != null) R.string.status_on else R.string.status_off
        )

        list.removeAllViews()
        store.packages().forEach { pkg ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                TextView(this).apply {
                    text = pkg
                    textSize = 15f
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(
                Button(this).apply {
                    setText(R.string.delete)
                    setOnClickListener {
                        store.delete(pkg)
                        refresh()
                    }
                }
            )
            list.addView(row)
        }
    }
}
