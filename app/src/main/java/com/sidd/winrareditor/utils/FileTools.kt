package com.sidd.winrareditor.utils

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object FileTools {

    private val extsVideo = setOf("mkv", "mp4", "avi", "mov", "webm", "ts", "m4v")

    data class CoincidenciaCapitulo(val nombreLimpio: String, val codigo: String)

    fun esVideo(nombre: String): Boolean = File(nombre).extension.lowercase() in extsVideo

    /**
     * Reconoce x.y únicamente al final del nombre significativo. Se permiten
     * símbolos/espacios sobrantes después del código, pero nunca letras o números.
     * El límite anterior evita falsos positivos como DDP5.1.
     */
    fun detectarCapitulo(nombre: String): CoincidenciaCapitulo? {
        if (!esVideo(nombre)) return null
        val ext = nombre.substringAfterLast('.', "")
        if (ext.isEmpty()) return null
        val base = nombre.dropLast(ext.length + 1)
        val match = Regex("""^(.*?)(?:^|[\\s._-])(\\d+\\.\\d+)[^\\p{L}\\p{N}]*$""").find(base) ?: return null
        val prefijo = match.groupValues[1].trimEnd()
        val codigo = match.groupValues[2]
        val limpio = (if (prefijo.isEmpty()) codigo else "$prefijo $codigo") + ".$ext"
        return CoincidenciaCapitulo(limpio, codigo)
    }

    /** Limpia solo sufijos sobrantes tras el código X.Y; no modifica otros nombres. */
    fun limpiarNombreCapitulo(archivo: File): File {
        if (!archivo.exists() || !archivo.isFile) return archivo
        val coincidencia = detectarCapitulo(archivo.name) ?: return archivo
        val destino = File(archivo.parentFile, coincidencia.nombreLimpio)
        if (destino == archivo || destino.exists()) return archivo
        return if (archivo.renameTo(destino)) destino else archivo
    }

    fun renombrarExtraido(archivo: File, nombreBase: String): File {
        val baseLimpia = nombreBase.trim()
        if (baseLimpia.isEmpty() || !archivo.exists() || !archivo.isFile) return archivo
        val coincidencia = detectarCapitulo(archivo.name) ?: return archivo
        val ext = archivo.extension
        val destino = File(archivo.parentFile, "$baseLimpia ${coincidencia.codigo}.$ext")
        if (destino == archivo || destino.exists()) return archivo
        return if (archivo.renameTo(destino)) destino else archivo
    }

    /**
     * Nota 9: Si ya existe un archivo en destino, genera "[Datos] [1].[extension]", "[2]", etc.
     */
    fun resolverNombreConSufijo(destinoOriginal: File): File {
        if (!destinoOriginal.exists()) return destinoOriginal
        val dir = destinoOriginal.parentFile ?: return destinoOriginal
        val nombreSinExt = destinoOriginal.nameWithoutExtension
        val ext = destinoOriginal.extension
        var contador = 1
        while (true) {
            val candidato = if (ext.isNotEmpty()) {
                File(dir, "$nombreSinExt [$contador].$ext")
            } else {
                File(dir, "$nombreSinExt [$contador]")
            }
            if (!candidato.exists()) return candidato
            contador++
        }
    }

    /**
     * Parte un archivo en bloques de `tamanoMB` (ej. 1024 = 1 GB).
     */
    fun partirArchivo(
        origen: File,
        carpetaSalida: File,
        tamanoMB: Long,
        onProgreso: (parte: Int, bytesEscritos: Long, totalBytes: Long) -> Unit = { _, _, _ -> }
    ): List<File> {
        carpetaSalida.mkdirs()
        val tamanoParte = tamanoMB * 1024L * 1024L
        val buffer = ByteArray(8 * 1024 * 1024)
        val partes = mutableListOf<File>()
        val total = origen.length()
        var leidosGlobal = 0L
        var indice = 0

        BufferedInputStream(FileInputStream(origen)).use { input ->
            var bytesEnParte = 0L
            var output: BufferedOutputStream? = null

            while (true) {
                val maxLeer = minOf(buffer.size.toLong(), tamanoParte - bytesEnParte).toInt()
                val leidos = input.read(buffer, 0, if (maxLeer > 0) maxLeer else buffer.size)
                if (leidos == -1) break

                if (output == null) {
                    val sufijo = indice.toString().padStart(2, '0')
                    val archivoParte = File(carpetaSalida, "${origen.name}.part.$sufijo")
                    partes.add(archivoParte)
                    output = BufferedOutputStream(FileOutputStream(archivoParte))
                }

                output.write(buffer, 0, leidos)
                bytesEnParte += leidos
                leidosGlobal += leidos
                onProgreso(indice + 1, leidosGlobal, total)

                if (bytesEnParte >= tamanoParte) {
                    output.flush()
                    output.close()
                    output = null
                    bytesEnParte = 0L
                    indice++
                }
            }
            output?.flush()
            output?.close()
        }
        return partes
    }

    /**
     * Nota 10: Une partes tipo ".part.00", ".part.01" o ".001", ".002".
     * Solo borra todas las partes relacionadas si `borrarPartes` es true y la unión salió bien.
     */
    fun unirPartes(primeraParte: File, borrarPartes: Boolean = false): File? {
        val dir = primeraParte.parentFile ?: return null
        val nombreBase = primeraParte.name
            .replace(Regex("""\.part\.\d{2}$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\.\d{3}$"""), "")

        val esPart = primeraParte.name.contains(Regex("""\.part\.\d{2}$""", RegexOption.IGNORE_CASE))
        val regexPartes = if (esPart) {
            Regex("""^${Regex.escape(nombreBase)}\.part\.\d{2}$""", RegexOption.IGNORE_CASE)
        } else {
            Regex("""^${Regex.escape(nombreBase)}\.\d{3}$""")
        }

        val partesOrdenadas = dir.listFiles()
            ?.filter { it.isFile && regexPartes.matches(it.name) }
            ?.sortedBy { it.name.lowercase() }
            ?: return null

        if (partesOrdenadas.isEmpty()) return null

        val destino = File(dir, nombreBase)
        val buffer = ByteArray(8 * 1024 * 1024)

        BufferedOutputStream(FileOutputStream(destino)).use { output ->
            for (parte in partesOrdenadas) {
                BufferedInputStream(FileInputStream(parte)).use { input ->
                    var leidos: Int
                    while (input.read(buffer).also { leidos = it } != -1) {
                        output.write(buffer, 0, leidos)
                    }
                }
            }
        }

        if (destino.exists() && destino.length() > 0L && borrarPartes) {
            partesOrdenadas.forEach { it.delete() }
        }
        return destino
    }
}
