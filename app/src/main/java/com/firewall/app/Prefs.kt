package com.firewall.app

import android.content.Context

object Prefs {
    private const val FILE = "firewall_prefs"
    private const val KEY_BLOCKED = "blocked"
    private const val KEY_RUNNING = "running"
    private const val KEY_WG_CONFIG = "wg_config"

    private fun sp(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun getBlocked(c: Context): Set<String> =
        sp(c).getStringSet(KEY_BLOCKED, emptySet()) ?: emptySet()

    fun setBlocked(c: Context, set: Set<String>) {
        sp(c).edit().putStringSet(KEY_BLOCKED, HashSet(set)).apply()
    }

    fun isRunning(c: Context): Boolean = sp(c).getBoolean(KEY_RUNNING, false)

    fun setRunning(c: Context, v: Boolean) {
        sp(c).edit().putBoolean(KEY_RUNNING, v).apply()
    }

    /** نص ملف WireGuard المستورد (يُحفظ داخل مساحة التطبيق الخاصة فقط). */
    fun getWgConfig(c: Context): String? = sp(c).getString(KEY_WG_CONFIG, null)

    fun setWgConfig(c: Context, text: String?) {
        sp(c).edit().putString(KEY_WG_CONFIG, text).apply()
    }
}
