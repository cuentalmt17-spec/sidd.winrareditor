package com.sidd.winrareditor.utils

import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

object MkvInspector {

    fun analizar(archivo: File): String {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(archivo.absolutePath)
            val videos = mutableListOf<String>()
            val audios = mutableListOf<String>()
            val subs = mutableListOf<String>()

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                val lang = if (format.containsKey(MediaFormat.KEY_LANGUAGE)) {
                    format.getString(MediaFormat.KEY_LANGUAGE)?.uppercase() ?: "UND"
                } else {
                    "UND"
                }
                val codec = mime.substringAfter('/').uppercase()

                when {
                    mime.startsWith("video/") -> {
                        val w = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0
                        val h = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                        val res = if (w > 0 && h > 0) "${w}x${h}" else "?"
                        videos.add("V${videos.size + 1}: $codec · $res")
                    }
                    mime.startsWith("audio/") -> {
                        val ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) "${format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)}ch" else ""
                        audios.add("A${audios.size + 1}: $lang · $codec ${ch}".trim())
                    }
                    mime.startsWith("text/") || mime.startsWith("application/") -> {
                        subs.add("S${subs.size + 1}: $lang · $codec")
                    }
                }
            }

            val sb = StringBuilder()
            sb.appendLine("▸ ${archivo.name}")
            if (videos.isNotEmpty()) sb.appendLine("   Video: ${videos.joinToString(" | ")}")
            if (audios.isNotEmpty()) sb.appendLine("   Audio: ${audios.joinToString(" | ")}") else sb.appendLine("   Audio: (no detectado)")
            if (subs.isNotEmpty()) sb.appendLine("   Subs:  ${subs.joinToString(" | ")}") else sb.appendLine("   Subs:  (ninguno / no soportado por MediaExtractor)")
            sb.toString().trimEnd()
        } catch (e: Exception) {
            "▸ ${archivo.name}\n   Error leyendo pistas: ${e.message}"
        } finally {
            extractor.release()
        }
    }
}
