package com.sidd.winrareditor.utils

import android.content.Context
import android.media.MediaMetadataRetriever
import com.antonkarpenko.ffmpegkit.FFmpegKit
import com.antonkarpenko.ffmpegkit.ReturnCode
import java.io.File
import java.util.Locale

object MkvEditor {

    data class TrackEditConfig(
        val tipo: Int, // 1 = Video, 2 = Audio, 17 = Sub
        val streamIndexRelativo: Int, // 0, 1, 2... dentro de su tipo
        val mantener: Boolean,
        val nuevoTitulo: String,
        val isDefault: Boolean,
        val isForced: Boolean,
        val original: MkvInspector.MkvTrack
    )

    data class SubPreview(
        val totalLineas: Int,
        val muestras: List<String>
    )

    private val codigosEspanol = setOf("spa", "es", "es-419", "es-mx", "es-ar", "es-la", "lat")

    fun esEspanol(codigo: String?): Boolean {
        val c = codigo?.trim()?.lowercase(Locale.ROOT) ?: return false
        return c in codigosEspanol || c.startsWith("es-")
    }

    fun pareceLatino(nombre: String?): Boolean {
        val n = nombre?.lowercase(Locale.ROOT) ?: return false
        return n.contains("latino") || n.contains("latin") || n.contains("latam") ||
            n.contains("mex") || n.contains("es-419")
    }

    fun pareceEspana(nombre: String?): Boolean {
        val n = nombre?.lowercase(Locale.ROOT) ?: return false
        return n.contains("españa") || n.contains("espana") || n.contains("castellano") ||
            n.contains("gallego") || n.contains("iberic") || n.contains("es-es")
    }

    fun pareceForzado(track: MkvInspector.MkvTrack): Boolean {
        if (track.isForced) return true
        val n = track.nombre?.lowercase(Locale.ROOT) ?: return false
        return n.contains("forz") || n.contains("forced") || n.contains("cartel") ||
            n.contains("letrero") || n.contains("signs") || n.contains("songs")
    }

    private fun obtenerDuracionMs(archivo: File): Long {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(archivo.absolutePath)
            mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { mmr.release() } catch (_: Exception) {}
        }
    }

    private fun escaparArg(valor: String): String {
        val limpio = valor.replace("\"", "\\\"")
        return "\"$limpio\""
    }

    /**
     * Extrae 8 segundos de una pista de audio (arrancando desde el seg 20 si el video dura más de 45s)
     * para reproducir como vista previa en el diálogo.
     */
    fun extraerClipAudioPreview(
        context: Context,
        mkvFile: File,
        audioIndexRelativo: Int
    ): File? {
        val outDir = File(context.cacheDir, "mkv_previews").apply { mkdirs() }
        val outFile = File(outDir, "preview_a_${audioIndexRelativo}_${System.currentTimeMillis()}.mp3")
        if (outFile.exists()) outFile.delete()

        val durMs = obtenerDuracionMs(mkvFile)
        val startSeg = if (durMs > 45_000L) 20 else 0
        val cmd = "-y -ss $startSeg -t 8 -i ${escaparArg(mkvFile.absolutePath)} " +
            "-map 0:a:$audioIndexRelativo -vn -sn -ac 2 -b:a 96k ${escaparArg(outFile.absolutePath)}"

        val session = FFmpegKit.execute(cmd)
        return if (ReturnCode.isSuccess(session.returnCode) && outFile.exists() && outFile.length() > 0L) {
            outFile
        } else {
            outFile.delete()
            null
        }
    }

    /**
     * Extrae las líneas de texto de una pista de subtítulos en SRT temporal para contar líneas
     * y mostrar 4 o 5 frases de ejemplo en el diálogo con blur.
     */
    fun extraerPreviewSubtitulo(
        context: Context,
        mkvFile: File,
        subIndexRelativo: Int
    ): SubPreview {
        val outDir = File(context.cacheDir, "mkv_previews").apply { mkdirs() }
        val outFile = File(outDir, "preview_s_${subIndexRelativo}_${System.currentTimeMillis()}.srt")
        return try {
            val cmd = "-y -i ${escaparArg(mkvFile.absolutePath)} " +
                "-map 0:s:$subIndexRelativo -c:s srt ${escaparArg(outFile.absolutePath)}"
            val session = FFmpegKit.execute(cmd)
            if (!ReturnCode.isSuccess(session.returnCode) || !outFile.exists()) {
                return SubPreview(0, listOf("(No se pudo extraer vista previa de texto)"))
            }

            val lineas = outFile.readLines(Charsets.UTF_8)
            val textos = mutableListOf<String>()
            var ultimoTiempo = ""
            for (l in lineas) {
                val t = l.trim()
                if (t.isEmpty() || t.all { it.isDigit() }) continue
                if (t.contains("-->")) {
                    ultimoTiempo = t.substringBefore("-->").trim().substringBefore(",")
                    continue
                }
                val limpio = t.replace(Regex("<[^>]*>"), "").replace(Regex("\\{[^}]*\\}"), "").trim()
                if (limpio.isNotEmpty()) {
                    textos.add(if (ultimoTiempo.isNotEmpty()) "[$ultimoTiempo] $limpio" else limpio)
                }
            }
            SubPreview(totalLineas = textos.size, muestras = textos.take(5))
        } catch (_: Exception) {
            SubPreview(0, listOf("(Error leyendo subtítulo)"))
        } finally {
            outFile.delete()
        }
    }

    /**
     * Ejecuta el remuxing sin pérdida (-c copy) reportando progreso 0..100%.
     */
    fun aplicarEdicion(
        entrada: File,
        salida: File,
        configs: List<TrackEditConfig>,
        onProgreso: (Int) -> Unit
    ): Boolean {
        val tempOut = File(salida.parentFile, ".tmp_${System.currentTimeMillis()}_${salida.name}")
        val durMs = obtenerDuracionMs(entrada).coerceAtLeast(1L)

        val seleccionadas = configs.filter { it.mantener }
        if (seleccionadas.isEmpty()) return false

        val sb = StringBuilder()
        sb.append("-y -i ").append(escaparArg(entrada.absolutePath)).append(' ')

        // Mapeos
        seleccionadas.forEach { cfg ->
            val tipoLetra = when (cfg.tipo) {
                1 -> "v"
                2 -> "a"
                else -> "s"
            }
            sb.append("-map 0:$tipoLetra:${cfg.streamIndexRelativo} ")
        }

        sb.append("-c copy ")

        // Metadatos y disposiciones por tipo en el archivo de salida
        var outV = 0
        var outA = 0
        var outS = 0
        seleccionadas.forEach { cfg ->
            val (letra, idxOut) = when (cfg.tipo) {
                1 -> "v" to outV++
                2 -> "a" to outA++
                else -> "s" to outS++
            }
            if (cfg.nuevoTitulo.isNotBlank()) {
                sb.append("-metadata:s:$letra:$idxOut title=${escaparArg(cfg.nuevoTitulo)} ")
            }
            val disp = buildList {
                if (cfg.isDefault) add("default")
                if (cfg.isForced) add("forced")
            }.joinToString("+").ifEmpty { "0" }
            sb.append("-disposition:$letra:$idxOut $disp ")
        }

        sb.append(escaparArg(tempOut.absolutePath))

        var exito = false
        val session = FFmpegKit.executeAsync(
            sb.toString(),
            { sess -> exito = ReturnCode.isSuccess(sess.returnCode) },
            { /* log */ },
            { stats ->
                val timeMs = stats.time.toLong()
                if (timeMs > 0L && durMs > 0L) {
                    val pct = ((timeMs * 100) / durMs).toInt().coerceIn(0, 99)
                    onProgreso(pct)
                }
            }
        )

        // Espera síncrona dentro de la corrutina IO
        while (session.state.name == "CREATED" || session.state.name == "RUNNING") {
            Thread.sleep(120L)
        }

        exito = ReturnCode.isSuccess(session.returnCode) && tempOut.exists() && tempOut.length() > 0L
        if (!exito) {
            tempOut.delete()
            return false
        }

        onProgreso(100)
        if (salida.exists() && salida.absolutePath != entrada.absolutePath) {
            salida.delete()
        }
        val mismoArchivo = salida.absolutePath == entrada.absolutePath
        if (mismoArchivo) {
            entrada.delete()
        }
        return tempOut.renameTo(salida)
    }
}
