package com.gamepadmapper

import android.content.Context

object AppPrefs {

    val THEMES = linkedMapOf(
        "orange" to 0xFFFF8C00.toInt(),
        "blue" to 0xFF2196F3.toInt(),
        "purple" to 0xFF9C27B0.toInt(),
        "red" to 0xFFE53935.toInt()
    )

    private const val FILE = "app_prefs"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun accent(ctx: Context): String = prefs(ctx).getString("accent", "orange") ?: "orange"

    fun setAccent(ctx: Context, name: String) {
        prefs(ctx).edit().putString("accent", name).apply()
    }

    fun color(ctx: Context): Int = THEMES[accent(ctx)] ?: THEMES.getValue("orange")

    fun vibration(ctx: Context): Boolean = prefs(ctx).getBoolean("vibration", true)

    fun setVibration(ctx: Context, on: Boolean) {
        prefs(ctx).edit().putBoolean("vibration", on).apply()
    }
}
