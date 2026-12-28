package com.sidd.winrareditor.utils

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object FileTools {

    private val extsVideo = setOf("mkv", "mp4", "avi", "mov", "webm", "ts", "m4v")

    /**
     * Nota 11: Renombra ÚNICAMENTE archivos de video que cumplan el patrón x.y.[extensión].
     * Ejemplo: "Idkwkwkd 2.5.mkv" -> "Goku black 2.5.mkv"
     * Subtítulos, imágenes u otros archivos se dejan intactos.
     */
    fun renombrarExtraido(archivo: File, nombreBase: String): File {
        val baseLimpia = nombreBase.trim()
        if (baseLimpia.isEmpty() || !archivo.exists() || !archivo.isFile) return archivo

        if (archivo.extension.lowercase() !in extsVideo) return archivo

        val regex = Regex("""^.*?(\d+\.\d+(?:\[\d+\])?)(\.[^.]+)$""")
        val match = regex.find(archivo.name) ?: return archivo

        val codigoEp = match.groupValues[1]   // ej. "2.5" o "4.5"
        val ext = match.groupValues[2]        // ej. ".mkv"
        val nuevoNombre = "$baseLimpia $codigoEp$ext"
        val destino = File(archivo.parentFile, nuevoNombre)

        return if (archivo.absolutePath != destino.absolutePath && !destino.exists()) {
            if (archivo.renameTo(destino)) destino else archivo
        } else {
            archivo
        }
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
