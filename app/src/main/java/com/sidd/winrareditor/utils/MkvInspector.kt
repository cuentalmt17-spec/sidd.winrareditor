package com.sidd.winrareditor.utils

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File
import java.util.Locale

object MkvInspector {

    private fun nombreIdioma(codigo: String?): String = when (codigo?.lowercase(Locale.ROOT)) {
        "spa", "es", "es-419", "lat" -> "Español"
        "jpn", "ja" -> "Japonés"
        "eng", "en" -> "Inglés"
        "por", "pt" -> "Portugués"
        "fre", "fra", "fr" -> "Francés"
        "ita", "it" -> "Italiano"
        "ger", "deu", "de" -> "Alemán"
        "kor", "ko" -> "Coreano"
        "chi", "zho", "zh" -> "Chino"
        null, "", "und" -> "Indef."
        else -> codigo.uppercase(Locale.ROOT)
    }

    private fun nombreCodec(mime: String): String {
        val raw = mime.substringAfter('/').lowercase(Locale.ROOT)
        return when {
            raw == "avc" -> "H.264"
            raw == "hevc" -> "H.265"
            raw == "mp4a-latm" || raw == "aac" -> "AAC"
            raw == "ac3" -> "AC3"
            raw == "eac3" -> "E-AC3"
            raw == "opus" -> "OPUS"
            raw == "flac" -> "FLAC"
            raw == "ass" || raw == "x-ssa" -> "ASS"
            raw == "x-subrip" || raw == "srt" -> "SRT"
            raw == "pgs" || raw == "x-pgs" -> "PGS"
            else -> raw.uppercase(Locale.ROOT)
        }
    }

    private fun formatearDuracion(ms: Long): String {
        if (ms <= 0L) return "—"
        val totalSeg = ms / 1000
        val h = totalSeg / 3600
        val m = (totalSeg % 3600) / 60
        val s = totalSeg % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.ROOT, "%02d:%02d", m, s)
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

    private fun canalesTexto(ch: Int): String = when (ch) {
        1 -> "1.0"
        2 -> "2.0"
        6 -> "5.1"
        8 -> "7.1"
        else -> "${ch}ch"
    }

    fun analizar(archivo: File, nombreSugerido: String? = null): String {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(archivo.absolutePath)

            val durMs = obtenerDuracionMs(archivo)
            val tamano = ArchiveExtractor.formatearTamano(archivo.length())
            val bitrateStr = if (durMs > 0) {
                val kbps = ((archivo.length() * 8L) / durMs)
                if (kbps >= 1000) String.format(Locale.ROOT, "%.1f Mbps", kbps / 1000.0)
                else "${kbps} kbps"
            } else null

            val videos = mutableListOf<String>()
            val audios = mutableListOf<String>()
            val subs = mutableListOf<String>()

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                val lang = nombreIdioma(
                    if (format.containsKey(MediaFormat.KEY_LANGUAGE)) format.getString(MediaFormat.KEY_LANGUAGE)
                    else null
                )
                val codec = nombreCodec(mime)

                when {
                    mime.startsWith("video/") -> {
                        val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                        val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                        val res = if (w > 0 && h > 0) "${w}x${h}" else "?"
                        val fps = if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            "${format.getInteger(MediaFormat.KEY_FRAME_RATE)} fps"
                        } else null
                        val extra = listOfNotNull(res, fps).joinToString(" · ")
                        videos.add("$codec · $extra")
                    }
                    mime.startsWith("audio/") -> {
                        val ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            canalesTexto(format.getInteger(MediaFormat.KEY_CHANNEL_COUNT))
                        } else null
                        val hz = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            "${format.getInteger(MediaFormat.KEY_SAMPLE_RATE) / 1000} kHz"
                        } else null
                        val extra = listOfNotNull(codec, ch, hz).joinToString(" ")
                        audios.add("[$lang] $extra")
                    }
                    mime.startsWith("text/") || mime.startsWith("application/") -> {
                        subs.add("[$lang] $codec")
                    }
                }
            }

            val metaHeader = listOfNotNull(tamano, if (durMs > 0) formatearDuracion(durMs) else null, bitrateStr)
                .joinToString("  •  ")

            val sb = StringBuilder()
            sb.appendLine("┌─ ${archivo.name}")
            sb.appendLine("│  $metaHeader")
            sb.appendLine("├─ Video  : ${if (videos.isNotEmpty()) videos.joinToString(" | ") else "—"}")
            sb.appendLine("├─ Audio  : ${if (audios.isNotEmpty()) audios.joinToString(" | ") else "No detectado"}")
            sb.appendLine("└─ Subs   : ${if (subs.isNotEmpty()) subs.joinToString(" | ") else "Ninguno"}")
            if (!nombreSugerido.isNullOrBlank()) {
                sb.appendLine("   ↳ Nuevo: $nombreSugerido")
            }
            sb.toString().trimEnd()
        } catch (e: Exception) {
            "┌─ ${archivo.name}\n└─ Error leyendo pistas: ${e.message}"
        } finally {
            extractor.release()
        }
    }
}
