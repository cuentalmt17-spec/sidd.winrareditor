package com.sidd.winrareditor.utils

import android.content.Context
import com.sidd.winrareditor.ui.MkvDialogs
import java.io.File

object MkvBatchController {

    private val patronEp = Regex("""(\d+)\.(\d+)(?:\[([^\]]+)\])?""")

    fun construirNombreMkv(context: Context, baseName: String, archivo: File): String {
        val baseLimpio = baseName.trim()
        val ext = archivo.extension.lowercase()
        val match = patronEp.find(archivo.nameWithoutExtension)

        if (match == null) {
            return if (ext.isNotEmpty()) "$baseLimpio.$ext" else baseLimpio
        }

        val temporada = match.groupValues[1].toIntOrNull() ?: 1
        val episodioStr = match.groupValues[2]
        val episodioNum = episodioStr.toIntOrNull() ?: 0
        val corcheteOriginal = match.groupValues.getOrNull(3)?.trim().orEmpty()

        val acumuladoDb = AnimeSeasonsDb.calcularAcumulado(context, baseLimpio, temporada, episodioNum)
        val sufijo = when {
            acumuladoDb != null -> "[$acumuladoDb]"
            corcheteOriginal.isNotEmpty() -> "[$corcheteOriginal]"
            else -> ""
        }

        return "$baseLimpio $temporada.$episodioStr$sufijo.$ext"
    }

    suspend fun ejecutarAuto(
        context: Context,
        videos: List<File>,
        baseName: String,
        onProgreso: (texto: String, pct: Int) -> Unit,
        onEstado: (titulo: String, detalle: String) -> Unit
    ): Pair<Int, String> {
        val reporte = mutableListOf<String>()
        var okCount = 0

        for ((idxVid, vid) in videos.withIndex()) {
            val info = MkvInspector.analizarInfo(vid)
            if (info.error != null) {
                reporte.add("✕ ${vid.name} (${info.error})")
                continue
            }
            val nombreFinal = if (baseName.isNotEmpty()) construirNombreMkv(context, baseName, vid) else vid.name
            val tituloVideo = nombreFinal.substringBeforeLast('.')

            // --- AUDIO ---
            val audiosSpa = info.audios.mapIndexed { i, t -> i to t }.filter { MkvEditor.esEspanol(it.second.idioma) }
            val audiosElegidos: List<Int> = when {
                audiosSpa.isEmpty() -> emptyList()
                audiosSpa.size == 1 -> listOf(audiosSpa.first().first)
                else -> {
                    val latinos = audiosSpa.filter { MkvEditor.pareceLatino(it.second.nombre) }
                    if (latinos.isNotEmpty()) {
                        latinos.map { it.first }
                    } else {
                        val noEspana = audiosSpa.filter { !MkvEditor.pareceEspana(it.second.nombre) }
                        if (noEspana.size == 1) {
                            listOf(noEspana.first().first)
                        } else {
                            val elegidos = MkvDialogs.pedirAudioAmbiguo(context, vid, noEspana.ifEmpty { audiosSpa })
                            if (elegidos == null) {
                                reporte.add("⊘ ${vid.name} (omitido en audio)")
                                continue
                            }
                            elegidos
                        }
                    }
                }
            }

            // --- SUBTÍTULOS ---
            val subsSpa = info.subs.mapIndexed { i, t -> i to t }.filter { MkvEditor.esEspanol(it.second.idioma) }
            val decisionesSubs = mutableMapOf<Int, MkvDialogs.AccionSub>()
            when {
                subsSpa.isEmpty() -> {}
                subsSpa.size == 1 -> {
                    val (idxS, tS) = subsSpa.first()
                    decisionesSubs[idxS] = if (MkvEditor.pareceForzado(tS)) MkvDialogs.AccionSub.FORZADA else MkvDialogs.AccionSub.NORMAL
                }
                else -> {
                    val forzados = subsSpa.filter { MkvEditor.pareceForzado(it.second) }
                    if (forzados.size == 1) {
                        decisionesSubs[forzados.first().first] = MkvDialogs.AccionSub.FORZADA
                    } else {
                        onEstado("Leyendo subtítulos...", "Extrayendo líneas de ${vid.name}...")
                        val previews = subsSpa.map { (i, t) ->
                            Triple(i, t, MkvEditor.extraerPreviewSubtitulo(context, vid, i))
                        }
                        val res = MkvDialogs.pedirSubAmbiguo(context, vid, previews)
                        if (res == null) {
                            reporte.add("⊘ ${vid.name} (omitido en subs)")
                            continue
                        }
                        decisionesSubs.putAll(res)
                    }
                }
            }

            val configs = mutableListOf<MkvEditor.TrackEditConfig>()
            info.videos.forEachIndexed { i, v ->
                configs.add(MkvEditor.TrackEditConfig(1, i, true, tituloVideo, true, false, v))
            }
            audiosElegidos.forEachIndexed { orden, aIdx ->
                val title = if (audiosElegidos.size == 1) "Español Latino" else "Español Latino v${orden + 1}"
                configs.add(MkvEditor.TrackEditConfig(2, aIdx, true, title, orden == 0, false, info.audios[aIdx]))
            }
            decisionesSubs.forEach { (sIdx, accion) ->
                if (accion == MkvDialogs.AccionSub.DESCARTAR) return@forEach
                val esForz = accion == MkvDialogs.AccionSub.FORZADA
                configs.add(
                    MkvEditor.TrackEditConfig(
                        17, sIdx, true,
                        if (esForz) "Español Latino [Forzada]" else "Español Latino",
                        esForz, esForz, info.subs[sIdx]
                    )
                )
            }

            val salida = File(vid.parentFile, nombreFinal)
            onProgreso("Auto ${idxVid + 1}/${videos.size}: ${vid.name}", 0)
            val ok = MkvEditor.aplicarEdicion(vid, salida, configs) { pct ->
                onProgreso("Auto ${idxVid + 1}/${videos.size}: ${vid.name}", pct)
            }
            if (ok) {
                okCount++
                reporte.add("✓ ${vid.name} → $nombreFinal")
            } else {
                reporte.add("✕ ${vid.name} (falló remux)")
            }
        }
        return okCount to reporte.joinToString("\n")
    }

    suspend fun ejecutarManual(
        context: Context,
        videos: List<File>,
        baseName: String,
        onProgreso: (texto: String, pct: Int) -> Unit
    ): Pair<Int, String> {
        data class TareaPendiente(val vid: File, val nombreFinal: String, val configs: List<MkvEditor.TrackEditConfig>)

        val reporte = mutableListOf<String>()
        val pendientes = mutableListOf<TareaPendiente>()
        var canceladoTotal = false

        for (vid in videos) {
            val info = MkvInspector.analizarInfo(vid)
            if (info.error != null) {
                reporte.add("✕ ${vid.name} (${info.error})")
                continue
            }
            val nombreFinal = if (baseName.isNotEmpty()) construirNombreMkv(context, baseName, vid) else vid.name
            val tituloVideo = nombreFinal.substringBeforeLast('.')

            when (val res = MkvDialogs.editarMkvManual(context, info, tituloVideo)) {
                is MkvDialogs.ResultadoManual.Aplicar -> {
                    pendientes.add(TareaPendiente(vid, nombreFinal, res.configs))
                }
                is MkvDialogs.ResultadoManual.Omitir -> {
                    reporte.add("⊘ ${vid.name} (omitido)")
                }
                is MkvDialogs.ResultadoManual.Cancelar -> {
                    if (pendientes.isEmpty()) {
                        reporte.add("⊘ Edición cancelada.")
                        canceladoTotal = true
                        break
                    } else {
                        val cancelarTodo = MkvDialogs.confirmarCancelarCambios(context, pendientes.size)
                        if (cancelarTodo) {
                            reporte.add("⊘ Edición cancelada (sin aplicar cambios).")
                            canceladoTotal = true
                        } else {
                            reporte.add("⊘ Se canceló el resto; aplicando ${pendientes.size} cambio(s) ya seleccionados.")
                        }
                        break
                    }
                }
            }
        }

        if (canceladoTotal || pendientes.isEmpty()) {
            return 0 to reporte.joinToString("\n").ifBlank { "⊘ Sin cambios aplicados." }
        }

        var okCount = 0
        for ((idx, tarea) in pendientes.withIndex()) {
            val salida = File(tarea.vid.parentFile, tarea.nombreFinal)
            onProgreso("Manual ${idx + 1}/${pendientes.size}: ${tarea.vid.name}", 0)
            val ok = MkvEditor.aplicarEdicion(tarea.vid, salida, tarea.configs) { pct ->
                onProgreso("Manual ${idx + 1}/${pendientes.size}: ${tarea.vid.name}", pct)
            }
            if (ok) {
                okCount++
                reporte.add("✓ ${tarea.vid.name} → ${tarea.nombreFinal}")
            } else {
                reporte.add("✕ ${tarea.vid.name} (falló remux)")
            }
        }
        return okCount to reporte.joinToString("\n")
    }
}
