package com.sidd.winrareditor.utils

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import kotlin.math.min

object MkvInspector {

    data class MkvTrack(
        val tipo: Int, // 1 = Video, 2 = Audio, 17 = Subtítulo
        val numero: Int,
        val nombre: String?,
        val idioma: String?,
        val codecId: String?,
        val isDefault: Boolean,
        val isForced: Boolean,
        val width: Int = 0,
        val height: Int = 0,
        val channels: Int = 0,
        val sampleRate: Double = 0.0
    )

    data class MkvInfo(
        val file: File,
        val meta: String,
        val videos: List<MkvTrack>,
        val audios: List<MkvTrack>,
        val subs: List<MkvTrack>,
        val nombreSugerido: String? = null,
        val error: String? = null
    )

    fun nombreIdioma(codigo: String?): String = when (codigo?.lowercase(Locale.ROOT)) {
        "spa", "es", "es-419", "es-mx", "lat" -> "Español"
        "jpn", "ja" -> "Japonés"
        "eng", "en" -> "Inglés"
        "por", "pt", "pt-br" -> "Portugués"
        "fre", "fra", "fr" -> "Francés"
        "ita", "it" -> "Italiano"
        "ger", "deu", "de" -> "Alemán"
        "kor", "ko" -> "Coreano"
        "chi", "zho", "zh" -> "Chino"
        null, "", "und" -> "Indef."
        else -> codigo.uppercase(Locale.ROOT)
    }

    fun nombreCodec(codecId: String?): String {
        val raw = codecId?.uppercase(Locale.ROOT) ?: return "?"
        return when {
            raw.contains("AVC") || raw.contains("H264") -> "H.264"
            raw.contains("HEVC") || raw.contains("H265") -> "H.265"
            raw.contains("AV1") -> "AV1"
            raw.contains("AAC") || raw.contains("MP4A") -> "AAC"
            raw.contains("EAC3") -> "E-AC3"
            raw.contains("AC3") -> "AC3"
            raw.contains("OPUS") -> "OPUS"
            raw.contains("FLAC") -> "FLAC"
            raw.contains("DTS") -> "DTS"
            raw.contains("ASS") || raw.contains("SSA") -> "ASS"
            raw.contains("UTF8") || raw.contains("SUBRIP") || raw.contains("SRT") -> "SRT"
            raw.contains("PGS") -> "PGS"
            raw.contains("VOBSUB") -> "VOBSUB"
            else -> raw.substringAfterLast('/').take(8)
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

    fun canalesTexto(ch: Int): String = when (ch) {
        1 -> "1.0"
        2 -> "2.0"
        6 -> "5.1"
        8 -> "7.1"
        else -> if (ch > 0) "${ch}ch" else ""
    }

    private class EbmlReader(val buf: ByteArray, start: Int = 0, private val end: Int = buf.size) {
        var pos = start.coerceIn(0, end)

        fun hasNext(): Boolean = pos < end

        fun readId(): Long {
            if (pos >= end) return -1L
            val first = buf[pos++].toInt() and 0xFF
            if (first == 0) return -1L
            var mask = 0x80
            var len = 1
            while (len <= 4 && (first and mask) == 0) {
                mask = mask shr 1
                len++
            }
            if (len > 4) return -1L
            var value = first.toLong()
            for (i in 1 until len) {
                if (pos >= end) return -1L
                value = (value shl 8) or (buf[pos++].toLong() and 0xFF)
            }
            return value
        }

        fun readSize(): Long {
            if (pos >= end) return -1L
            val first = buf[pos++].toInt() and 0xFF
            if (first == 0) return -1L
            var mask = 0x80
            var len = 1
            while (len <= 8 && (first and mask) == 0) {
                mask = mask shr 1
                len++
            }
            if (len > 8) return -1L
            var value = (first and (mask - 1)).toLong()
            for (i in 1 until len) {
                if (pos >= end) return -1L
                value = (value shl 8) or (buf[pos++].toLong() and 0xFF)
            }
            return if (value < 0L || value > (end - pos).toLong()) -1L else value
        }

        fun readUInt(size: Int): Long {
            val safe = size.coerceIn(0, (end - pos).coerceAtLeast(0))
            var v = 0L
            repeat(safe) {
                v = (v shl 8) or (buf[pos++].toLong() and 0xFF)
            }
            return v
        }

        fun readString(size: Int): String {
            val safe = size.coerceIn(0, (end - pos).coerceAtLeast(0))
            val s = pos
            val e = s + safe
            pos = e
            return String(buf, s, safe, Charsets.UTF_8).trim('\u0000', ' ')
        }

        fun readFloat(size: Int): Double {
            val safe = size.coerceIn(0, (end - pos).coerceAtLeast(0))
            if (safe == 4) {
                return java.lang.Float.intBitsToFloat(readUInt(4).toInt()).toDouble()
            }
            if (safe == 8) {
                return java.lang.Double.longBitsToDouble(readUInt(8))
            }
            pos = (pos + safe).coerceAtMost(end)
            return 0.0
        }
    }

    private fun leerTracksEbml(archivo: File): List<MkvTrack> {
        val maxRead = min(archivo.length(), 4L * 1024L * 1024L).toInt()
        if (maxRead <= 0) return emptyList()
        val data = ByteArray(maxRead)
        RandomAccessFile(archivo, "r").use { raf ->
            raf.readFully(data)
        }

        var idx = 0
        while (idx + 4 < data.size) {
            if (data[idx] == 0x16.toByte() &&
                data[idx + 1] == 0x54.toByte() &&
                data[idx + 2] == 0xAE.toByte() &&
                data[idx + 3] == 0x6B.toByte()
            ) {
                val r = EbmlReader(data, idx + 4, data.size)
                val size = r.readSize()
                if (size > 0L) {
                    val tracksEnd = (r.pos + size.toInt()).coerceIn(r.pos, data.size)
                    val tracksReader = EbmlReader(data, r.pos, tracksEnd)
                    val parsed = mutableListOf<MkvTrack>()
                    var valido = true
                    while (tracksReader.hasNext()) {
                        val elId = tracksReader.readId()
                        val elSize = tracksReader.readSize()
                        if (elId < 0L || elSize < 0L) {
                            valido = false
                            break
                        }
                        val elEnd = (tracksReader.pos + elSize.toInt()).coerceIn(tracksReader.pos, tracksEnd)
                        if (elId == 0xAEL) {
                            val entry = parseTrackEntry(EbmlReader(data, tracksReader.pos, elEnd))
                            if (entry != null) parsed.add(entry)
                        }
                        tracksReader.pos = elEnd
                    }
                    if (valido && parsed.isNotEmpty()) return parsed
                }
            }
            idx++
        }
        return emptyList()
    }

    private fun parseTrackEntry(r: EbmlReader): MkvTrack? {
        var numero = 0
        var tipo = 0
        var nombre: String? = null
        var idioma: String? = null
        var idiomaIetf: String? = null
        var codecId: String? = null
        var isDefault = true
        var isForced = false
        var w = 0
        var h = 0
        var ch = 0
        var sr = 0.0

        while (r.hasNext()) {
            val id = r.readId()
            val sz = r.readSize()
            if (id < 0L || sz < 0L) break
            val safeSz = sz.toInt()
            val next = (r.pos + safeSz).coerceIn(r.pos, r.buf.size)
            when (id) {
                0xD7L -> numero = r.readUInt(safeSz).toInt()
                0x83L -> tipo = r.readUInt(safeSz).toInt()
                0x88L -> isDefault = r.readUInt(safeSz) == 1L
                0x55AAL -> isForced = r.readUInt(safeSz) == 1L
                0x536EL -> nombre = r.readString(safeSz)
                0x22B59CL -> idioma = r.readString(safeSz)
                0x22B59DL -> idiomaIetf = r.readString(safeSz)
                0x86L -> codecId = r.readString(safeSz)
                0xE0L -> {
                    val vr = EbmlReader(r.buf, r.pos, next)
                    while (vr.hasNext()) {
                        val vid = vr.readId()
                        val vsz = vr.readSize()
                        if (vid < 0L || vsz < 0L) break
                        val vSafe = vsz.toInt()
                        val vnext = (vr.pos + vSafe).coerceIn(vr.pos, next)
                        when (vid) {
                            0xB0L -> w = vr.readUInt(vSafe).toInt()
                            0xBAL -> h = vr.readUInt(vSafe).toInt()
                        }
                        vr.pos = vnext
                    }
                }
                0xE1L -> {
                    val ar = EbmlReader(r.buf, r.pos, next)
                    while (ar.hasNext()) {
                        val aid = ar.readId()
                        val asz = ar.readSize()
                        if (aid < 0L || asz < 0L) break
                        val aSafe = asz.toInt()
                        val anext = (ar.pos + aSafe).coerceIn(ar.pos, next)
                        when (aid) {
                            0x9FL -> ch = ar.readUInt(aSafe).toInt()
                            0xB5L -> sr = ar.readFloat(aSafe)
                        }
                        ar.pos = anext
                    }
                }
            }
            r.pos = next
        }
        if (tipo == 0) return null
        return MkvTrack(
            tipo = tipo,
            numero = numero,
            nombre = nombre?.takeIf { it.isNotBlank() },
            idioma = idiomaIetf?.takeIf { it.isNotBlank() } ?: idioma,
            codecId = codecId,
            isDefault = isDefault,
            isForced = isForced,
            width = w,
            height = h,
            channels = ch,
            sampleRate = sr
        )
    }

    private fun leerTracksFallback(archivo: File): List<MkvTrack> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(archivo.absolutePath)
            val lista = mutableListOf<MkvTrack>()
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                val lang = if (format.containsKey(MediaFormat.KEY_LANGUAGE)) format.getString(MediaFormat.KEY_LANGUAGE) else null
                when {
                    mime.startsWith("video/") -> lista.add(
                        MkvTrack(
                            tipo = 1,
                            numero = i + 1,
                            nombre = null,
                            idioma = lang,
                            codecId = mime.substringAfter('/'),
                            isDefault = true,
                            isForced = false,
                            width = if (format.containsKey(MediaFormat.KEY_WIDTH)) format.getInteger(MediaFormat.KEY_WIDTH) else 0,
                            height = if (format.containsKey(MediaFormat.KEY_HEIGHT)) format.getInteger(MediaFormat.KEY_HEIGHT) else 0
                        )
                    )
                    mime.startsWith("audio/") -> lista.add(
                        MkvTrack(
                            tipo = 2,
                            numero = i + 1,
                            nombre = null,
                            idioma = lang,
                            codecId = mime.substringAfter('/'),
                            isDefault = false,
                            isForced = false,
                            channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 0,
                            sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE).toDouble() else 0.0
                        )
                    )
                    mime.startsWith("text/") || mime.startsWith("application/") -> lista.add(
                        MkvTrack(
                            tipo = 17,
                            numero = i + 1,
                            nombre = null,
                            idioma = lang,
                            codecId = mime.substringAfter('/'),
                            isDefault = false,
                            isForced = false
                        )
                    )
                }
            }
            lista
        } catch (_: Exception) {
            emptyList()
        } finally {
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun flagsTexto(t: MkvTrack): String {
        val f = mutableListOf<String>()
        if (t.isDefault) f.add("DEF")
        if (t.isForced) f.add("FORZ")
        return if (f.isNotEmpty()) "  [${f.joinToString("/")}]" else ""
    }

    fun analizarInfo(archivo: File, nombreSugerido: String? = null): MkvInfo {
        return try {
            val ebml = leerTracksEbml(archivo)
            val tracks = if (ebml.isNotEmpty()) ebml else leerTracksFallback(archivo)

            val durMs = obtenerDuracionMs(archivo)
            val tamano = ArchiveExtractor.formatearTamano(archivo.length())
            val bitrateStr = if (durMs > 0) {
                val kbps = (archivo.length() * 8L) / durMs
                if (kbps >= 1000) String.format(Locale.ROOT, "%.1f Mbps", kbps / 1000.0)
                else "${kbps} kbps"
            } else null
            val meta = listOfNotNull(tamano, if (durMs > 0) formatearDuracion(durMs) else null, bitrateStr)
                .joinToString(" · ")

            MkvInfo(
                file = archivo,
                meta = meta,
                videos = tracks.filter { it.tipo == 1 },
                audios = tracks.filter { it.tipo == 2 },
                subs = tracks.filter { it.tipo == 17 },
                nombreSugerido = nombreSugerido,
                error = null
            )
        } catch (e: Exception) {
            MkvInfo(
                file = archivo,
                meta = "",
                videos = emptyList(),
                audios = emptyList(),
                subs = emptyList(),
                nombreSugerido = nombreSugerido,
                error = "Error leyendo MKV: ${e.message}"
            )
        }
    }

    fun analizar(archivo: File, nombreSugerido: String? = null): String {
        val info = analizarInfo(archivo, nombreSugerido)
        if (info.error != null) return "▸ ${archivo.name}\n  ${info.error}"

        val sb = StringBuilder()
        sb.appendLine("▸ ${info.file.name}")
        sb.appendLine("  ${info.meta}")
        sb.appendLine("  ────────────────────────────")

        if (info.videos.isNotEmpty()) {
            info.videos.forEachIndexed { i, v ->
                val res = if (v.width > 0 && v.height > 0) "${v.width}x${v.height}" else "?"
                val codec = nombreCodec(v.codecId)
                val title = v.nombre?.let { "\n      «$it»" } ?: ""
                sb.appendLine("  V${i + 1}  $codec · $res${flagsTexto(v)}$title")
            }
        }

        if (info.audios.isNotEmpty()) {
            info.audios.forEachIndexed { i, a ->
                val lang = nombreIdioma(a.idioma)
                val codec = nombreCodec(a.codecId)
                val ch = canalesTexto(a.channels)
                val hz = if (a.sampleRate > 0) "${(a.sampleRate / 1000).toInt()}kHz" else ""
                val specs = listOf(codec, ch, hz).filter { it.isNotBlank() }.joinToString(" ")
                val title = a.nombre?.let { "\n      «$it»" } ?: ""
                sb.appendLine("  A${i + 1}  $lang · $specs${flagsTexto(a)}$title")
            }
        } else {
            sb.appendLine("  Audio: no detectado")
        }

        if (info.subs.isNotEmpty()) {
            info.subs.forEachIndexed { i, s ->
                val lang = nombreIdioma(s.idioma)
                val codec = nombreCodec(s.codecId)
                val title = s.nombre?.let { "\n      «$it»" } ?: ""
                sb.appendLine("  S${i + 1}  $lang · $codec${flagsTexto(s)}$title")
            }
        } else {
            sb.appendLine("  Subs: ninguno")
        }

        if (!info.nombreSugerido.isNullOrBlank()) {
            sb.appendLine("  ────────────────────────────")
            sb.appendLine("  ↳ ${info.nombreSugerido}")
        }

        return sb.toString().trimEnd()
    }
}
