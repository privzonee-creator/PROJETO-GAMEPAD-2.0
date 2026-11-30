package com.gamepadmapper

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ButtonPos(val label: String, val x: Int, val y: Int, val keyCode: Int = 0)

// Perfil começa vazio: você adiciona os botões pelo painel (SELECIONAR BOTÃO)
@Suppress("UNUSED_PARAMETER")
fun defaultLayout(context: Context): List<ButtonPos> = emptyList()

class ProfileStore(context: Context) {

    private val prefs = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)

    fun load(pkg: String): List<ButtonPos>? {
        val raw = prefs.getString(pkg, null) ?: return null
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ButtonPos(o.getString("label"), o.getInt("x"), o.getInt("y"), o.optInt("key", 0))
        }
    }

    fun save(pkg: String, buttons: List<ButtonPos>) {
        val arr = JSONArray()
        buttons.forEach {
            arr.put(
                JSONObject()
                    .put("label", it.label)
                    .put("x", it.x)
                    .put("y", it.y)
                    .put("key", it.keyCode)
            )
        }
        prefs.edit().putString(pkg, arr.toString()).apply()
    }

    fun delete(pkg: String) {
        prefs.edit().remove(pkg).apply()
    }

    fun packages(): List<String> = prefs.all.keys.sorted()
}
