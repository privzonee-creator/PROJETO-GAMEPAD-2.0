package com.gamepadmapper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ButtonPos(val label: String, val x: Int, val y: Int)

val DEFAULT_BUTTONS = listOf(
    "A", "B", "X", "Y",
    "UP", "DOWN", "LEFT", "RIGHT",
    "L1", "R1", "L2", "R2",
    "START", "SELECT"
)

fun defaultLayout(context: Context): List<ButtonPos> {
    val dm = context.resources.displayMetrics
    val step = (60 * dm.density).toInt()
    val cols = 4
    val startX = dm.widthPixels / 2
    val startY = dm.heightPixels / 3
    return DEFAULT_BUTTONS.mapIndexed { i, label ->
        ButtonPos(label, startX + (i % cols) * step, startY + (i / cols) * step)
    }
}

class ProfileStore(context: Context) {

    private val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    fun load(pkg: String): List<ButtonPos>? {
        val raw = prefs.getString(pkg, null) ?: return null
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ButtonPos(o.getString("label"), o.getInt("x"), o.getInt("y"))
        }
    }

    fun save(pkg: String, buttons: List<ButtonPos>) {
        val arr = JSONArray()
        buttons.forEach {
            arr.put(JSONObject().put("label", it.label).put("x", it.x).put("y", it.y))
        }
        prefs.edit().putString(pkg, arr.toString()).apply()
    }

    fun delete(pkg: String) {
        prefs.edit().remove(pkg).apply()
    }

    fun packages(): List<String> = prefs.all.keys.sorted()
}
