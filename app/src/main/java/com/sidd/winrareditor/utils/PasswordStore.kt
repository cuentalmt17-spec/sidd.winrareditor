package com.sidd.winrareditor.utils

import android.content.Context
import org.json.JSONArray

object PasswordStore {
    private const val PREFS_NAME = "sidd_winrar_prefs"
    private const val KEY_PASSWORDS = "historial_passwords"

    fun obtenerTodas(context: Context): List<String> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PASSWORDS, "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val vistas = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val p = arr.optString(i)
                if (p.isNotEmpty()) vistas.add(p)
            }
            vistas.toList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun guardar(context: Context, password: String) {
        if (password.isEmpty()) return
        val lista = obtenerTodas(context).toMutableList()
        lista.removeAll { it == password }
        lista.add(0, password)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PASSWORDS, JSONArray(lista).toString()).apply()
    }

    fun eliminar(context: Context, password: String) {
        val lista = obtenerTodas(context).toMutableList()
        lista.removeAll { it == password }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_PASSWORDS, JSONArray(lista).toString()).apply()
    }
}
