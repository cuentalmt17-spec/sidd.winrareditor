package com.sidd.winrareditor.utils

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object AnimeSeasonsDb {

    private const val PREFS = "sidd_winrar_prefs"
    private const val KEY = "anime_seasons_db_json"

    data class AnimeEntry(
        val nombre: String,
        val temporadas: List<Int> // índice 0 = Temporada 1, índice 1 = Temporada 2, etc.
    )

    fun cargarTodos(context: Context): MutableList<AnimeEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val out = mutableListOf<AnimeEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val nombre = obj.optString("nombre").trim()
                if (nombre.isEmpty()) continue
                val tArr = obj.optJSONArray("temporadas") ?: JSONArray()
                val temps = mutableListOf<Int>()
                for (j in 0 until tArr.length()) {
                    temps.add(tArr.optInt(j, 0).coerceAtLeast(0))
                }
                out.add(AnimeEntry(nombre, temps))
            }
        } catch (_: Exception) {}
        return out
    }

    fun guardarTodos(context: Context, lista: List<AnimeEntry>) {
        val arr = JSONArray()
        lista.forEach { entry ->
            val obj = JSONObject().apply {
                put("nombre", entry.nombre.trim())
                put("temporadas", JSONArray(entry.temporadas))
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, arr.toString())
            .apply()
    }

    fun guardarOActualizar(context: Context, entry: AnimeEntry) {
        val lista = cargarTodos(context)
        val idx = lista.indexOfFirst { it.nombre.equals(entry.nombre.trim(), ignoreCase = true) }
        if (idx >= 0) lista[idx] = entry else lista.add(entry)
        guardarTodos(context, lista.sortedBy { it.nombre.lowercase() })
    }

    fun eliminar(context: Context, nombre: String) {
        val lista = cargarTodos(context).filterNot { it.nombre.equals(nombre.trim(), ignoreCase = true) }
        guardarTodos(context, lista)
    }

    fun buscar(context: Context, nombreBase: String): AnimeEntry? {
        val limpio = nombreBase.trim()
        if (limpio.isEmpty()) return null
        return cargarTodos(context).firstOrNull { it.nombre.equals(limpio, ignoreCase = true) }
    }

    /**
     * Calcula el episodio acumulado para T2+.
     * - Si es T1 devuelve null (no lleva corchetes).
     * - Si no existe el anime o falta alguna temporada previa (> 0), devuelve null.
     * Ej: T1=24, T2=24 -> 2.2 devuelve 26; 3.5 devuelve 53.
     */
    fun calcularAcumulado(context: Context, nombreBase: String, temporada: Int, episodio: Int): Int? {
        if (temporada < 2) return null
        val entry = buscar(context, nombreBase) ?: return null
        val previasNecesarias = temporada - 1
        if (entry.temporadas.size < previasNecesarias) return null
        var sumaPrevia = 0
        for (i in 0 until previasNecesarias) {
            val cant = entry.temporadas[i]
            if (cant <= 0) return null
            sumaPrevia += cant
        }
        return sumaPrevia + episodio
    }
}
