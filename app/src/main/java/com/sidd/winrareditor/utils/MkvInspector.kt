package com.sidd.winrareditor.utils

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

    private fun nombreIdioma(codigo: String?): String = when (codigo?.lowercase(Locale.ROOT)) {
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

    private fun nombreCodec(codecId: String?): String {
        val raw = codecId?.uppercase(Locale.ROOT) ?: return "?"
        return when {
            raw.contains("V_MPEG4/ISO/AVC") -> "H.264"
            raw.contains("V_MPEGH/ISO/HEVC") -> "H.265"
            raw.contains("V_AV1") -> "AV1"
            raw.contains("A_AAC") -> "AAC"
            raw.contains("A_AC3") -> "AC3"
            raw.contains("A_EAC3") -> "E-AC3"
            raw.contains("A_OPUS") -> "OPUS"
            raw.contains("A_FLAC") -> "FLAC"
            raw.contains("A_DTS") -> "DTS"
            raw.contains("S_TEXT/ASS") || raw.contains("S_TEXT/SSA") -> "ASS"
            raw.contains("S_TEXT/UTF8") -> "SRT"
            raw.contains("S_HDMV/PGS") -> "PGS"
            raw.contains("S_VOBSUB") -> "VOBSUB"
            else -> raw.substringAfterLast('/').take(10)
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
        else -> if (ch > 0) "${ch}ch" else ""
    }

    // --- Mini lector EBML para extraer TrackEntry reales ---
    private class EbmlReader(private val buf: ByteArray, private val start: Int = 0, private val end: Int = buf.size) {
        var pos = start

        fun hasNext(): Boolean = pos < end

        fun readId(): Long {
            if (pos >= end) return -1L
            val first = buf[pos++].toInt() and 0xFF
            var mask = 0x80
            var len = 1
            while (len <= 4 && (first and mask) == 0) {
                mask = mask shr 1
                len++
            }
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
            var mask = 0x80
            var len = 1
            while (len <= 8 && (first and mask) == 0) {
                mask = mask shr 1
                len++
            }
            var value = (first and (mask - 1)).toLong()
            for (i in 1 until len) {
                if (pos >= end) return -1L
                value = (value shl 8) or (buf[pos++].toLong() and 0xFF)
            }
            return value
        }

        fun readUInt(size: Int): Long {
            var v = 0L
            repeat(size) {
                if (pos < end) v = (v shl 8) or (buf[pos++].toLong() and 0xFF)
            }
            return v
        }

        fun readString(size: Int): String {
            val s = pos
            val e = min(end, pos + size)
            pos = e
            return String(buf, s, e - s, Charsets.UTF_8).trim('\u0000', ' ')
        }

        fun readFloat(size: Int): Double {
            if (size == 4 && pos + 4 <= end) {
                val bits = readUInt(4).toInt()
                return java.lang.Float.intBitsToFloat(bits).toDouble()
            }
            if (size == 8 && pos + 8 <= end) {
                return java.lang.Double.longBitsToDouble(readUInt(8))
            }
            pos = min(end, pos + size)
            return 0.0
        }
    }

    private fun leerTracksEbml(archivo: File): List<MkvTrack> {
        val maxRead = min(archivo.length(), 4L * 1024L * 1024L).toInt() // primeros 4 MB
        if (maxRead <= 0) return emptyList()
        val data = ByteArray(maxRead)
        RandomAccessFile(archivo, "r").use { raf ->
            raf.readFully(data)
        }

        // Buscar firma Tracks (0x1654AE6B) dentro de los primeros 4 MB
        val tracks = mutableListOf<MkvTrack>()
        var idx = 0
        while (idx + 4 < data.size) {
            if (data[idx] == 0x16.toByte() &&
                data[idx + 1] == 0x54.toByte() &&
                data[idx + 2] == 0xAE.toByte() &&
                data[idx + 3] == 0x6B.toByte()
            ) {
                val r = EbmlReader(data, idx + 4, data.size)
                val size = r.readSize()
                if (size > 0 && r.pos + size <= data.size) {
                    val tracksReader = EbmlReader(data, r.pos, r.pos + size.toInt())
                    while (tracksReader.hasNext()) {
                        val elId = tracksReader.readId()
                        val elSize = tracksReader.readSize()
                        if (elId < 0 || elSize < 0) break
                        val elEnd = min(tracksReader.pos + elSize.toInt(), data.size)
                        if (elId == 0xAEL) { // TrackEntry
                            val entry = parseTrackEntry(EbmlReader(data, tracksReader.pos, elEnd))
                            if (entry != null) tracks.add(entry)
                        }
                        tracksReader.pos = elEnd
                    }
                    break
                }
            }
            idx++
        }
        return tracks
    }

    private fun parseTrackEntry(r: EbmlReader): MkvTrack? {
        var numero = 0
        var tipo = 0
        var nombre: String? = null
        var idioma: String? = null
        var idiomaIetf: String? = null
        var codecId: String? = null
        var isDefault = true // En Matroska FlagDefault es 1 si no se especifica
        var isForced = false
        var w = 0
        var h = 0
        var ch = 0
        var sr = 0.0

        while (r.hasNext()) {
            val id = r.readId()
            val sz = r.readSize()
            if (id < 0 || sz < 0) break
            val next = min(r.pos + sz.toInt(), r.buf.size)
            when (id) {
                0xD7L -> numero = r.readUInt(sz.toInt()).toInt()
                0x83L -> tipo = r.readUInt(sz.toInt()).toInt()
                0x88L -> isDefault = r.readUInt(sz.toInt()) == 1L
                0x55AAL -> isForced = r.readUInt(sz.toInt()) == 1L
                0x536EL -> nombre = r.readString(sz.toInt())
                0x22B59CL -> idioma = r.readString(sz.toInt())
                0x22B59DL -> idiomaIetf = r.readString(sz.toInt())
                0x86L -> codecId = r.readString(sz.toInt())
                0xE0L -> { // Video
                    val vr = EbmlReader(r.buf, r.pos, next)
                    while (vr.hasNext()) {
                        val vid = vr.readId()
                        val vsz = vr.readSize()
                        if (vid < 0 || vsz < 0) break
                        val vnext = min(vr.pos + vsz.toInt(), next)
                        when (vid) {
                            0xB0L -> w = vr.readUInt(vsz.toInt()).toInt()
                            0xBAL -> h = vr.readUInt(vsz.toInt()).toInt()
                        }
                        vr.pos = vnext
                    }
                }
                0xE1L -> { // Audio
                    val ar = EbmlReader(r.buf, r.pos, next)
                    while (ar.hasNext()) {
                        val aid = ar.readId()
                        val asz = ar.readSize()
                        if (aid < 0 || asz < 0) break
                        val anext = min(ar.pos + asz.toInt(), next)
                        when (aid) {
                            0x9FL -> ch = ar.readUInt(asz.toInt()).toInt()
                            0xB5L -> sr = ar.readFloat(asz.toInt())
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

    private fun flagsTexto(t: MkvTrack): String {
        val f = mutableListOf<String>()
        if (t.isDefault) f.add("DEF")
        if (t.isForced) f.add("FORZ")
        return if (f.isNotEmpty()) " [${f.joinToString("/")}]" else ""
    }

    fun analizar(archivo: File, nombreSugerido: String? = null): String {
        return try {
            val tracks = leerTracksEbml(archivo)
            val durMs = obtenerDuracionMs(archivo)
            val tamano = ArchiveExtractor.formatearTamano(archivo.length())
            val bitrateStr = if (durMs > 0) {
                val kbps = ((archivo.length() * 8L) / durMs)
                if (kbps >= 1000) String.format(Locale.ROOT, "%.1f Mbps", kbps / 1000.0)
                else "${kbps} kbps"
            } else null
            val meta = listOfNotNull(tamano, if (durMs > 0) formatearDuracion(durMs) else null, bitrateStr)
                .joinToString(" · ")

            val videos = tracks.filter { it.tipo == 1 }
            val audios = tracks.filter { it.tipo == 2 }
            val subs = tracks.filter { it.tipo == 17 }

            val sb = StringBuilder()
            sb.appendLine("┏━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            sb.appendLine("┃ ${archivo.name}")
            sb.appendLine("┃ $meta")
            sb.appendLine("┠──────────────────────────────")

            if (videos.isNotEmpty()) {
                sb.appendLine("┃ VIDEO (${videos.size})")
                videos.forEachIndexed { i, v ->
                    val res = if (v.width > 0 && v.height > 0) "${v.width}x${v.height}" else "?"
                    val codec = nombreCodec(v.codecId)
                    val title = v.nombre?.let { "  «$it»" } ?: ""
                    sb.appendLine("┃  ${i + 1}. $codec · $res${flagsTexto(v)}$title")
                }
            }

            if (audios.isNotEmpty()) {
                sb.appendLine("┃ AUDIO (${audios.size})")
                audios.forEachIndexed { i, a ->
                    val lang = nombreIdioma(a.idioma)
                    val codec = nombreCodec(a.codecId)
                    val ch = canalesTexto(a.channels)
                    val hz = if (a.sampleRate > 0) "${(a.sampleRate / 1000).toInt()}kHz" else ""
                    val specs = listOf(codec, ch, hz).filter { it.isNotBlank() }.joinToString(" ")
                    val title = a.nombre?.let { "  «$it»" } ?: ""
                    sb.appendLine("┃  ${i + 1}. $lang · $specs${flagsTexto(a)}$title")
                }
            } else {
                sb.appendLine("┃ AUDIO: no detectado")
            }

            if (subs.isNotEmpty()) {
                sb.appendLine("┃ SUBS (${subs.size})")
                subs.forEachIndexed { i, s ->
                    val lang = nombreIdioma(s.idioma)
                    val codec = nombreCodec(s.codecId)
                    val title = s.nombre?.let { "  «$it»" } ?: ""
                    sb.appendLine("┃  ${i + 1}. $lang · $codec${flagsTexto(s)}$title")
                }
            } else {
                sb.appendLine("┃ SUBS: ninguno")
            }

            if (!nombreSugerido.isNullOrBlank()) {
                sb.appendLine("┠──────────────────────────────")
                sb.appendLine("┃ ↳ Nuevo: $nombreSugerido")
            }
            sb.append("┗━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
            sb.toString()
        } catch (e: Exception) {
            "┏━ ${archivo.name}\n┗━ Error leyendo MKV: ${e.message}"
        }
    }
}
