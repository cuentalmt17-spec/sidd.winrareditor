package com.sidd.winrareditor.utils

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.runBlocking
import net.sf.sevenzipjbinding.*
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

data class ResultadoExtraccion(
    val archivos: List<File>,
    val requierePassword: Boolean = false,
    val esDanado: Boolean = false,
    val error: String? = null
)

data class EntradaArchivo(val ruta: String, val tamano: Long, val esCarpeta: Boolean)

object ArchiveExtractor {

    val extsComprimidos = setOf("rar", "zip", "7z", "tar", "gz", "bz2", "xz", "cab", "iso", "001", "exe")

    fun normalizarRuta(ruta: String): String {
        var r = ruta.trim().replace("//", "/")
        if (r.startsWith("/storage/emulated/0")) {
            r = r.replaceFirst("/storage/emulated/0", "/sdcard")
        }
        while (r.startsWith("/sdcard/sdcard")) {
            r = r.replaceFirst("/sdcard/sdcard", "/sdcard")
        }
        return if (r.length > 1 && r.endsWith("/")) r.dropLast(1) else r
    }

    fun formatearTamano(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
        bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }

    /** Nota 4: Filtra solo carpetas que siguen existiendo y son válidas. */
    fun filtrarRutasExistentes(rutas: List<String>): List<String> {
        return rutas.map { normalizarRuta(it) }.filter {
            val f = File(it)
            f.exists() && f.isDirectory
        }.distinct()
    }

    /** Nota 3: Obtiene bytes libres en el almacenamiento de la ruta destino. */
    fun obtenerEspacioLibre(carpetaDestino: File): Long {
        return try {
            var dir = carpetaDestino
            while (!dir.exists() && dir.parentFile != null) {
                dir = dir.parentFile!!
            }
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
    }

    /** Nota 3: Calcula tamaño estimado descomprimido (si está cifrado, usa el tamaño del archivo). */
    fun calcularTamanoDescomprimido(archivo: File): Long {
        var raf: RandomAccessFile? = null
        var inArchive: IInArchive? = null
        return try {
            raf = RandomAccessFile(archivo, "r")
            inArchive = abrirArchivoConFormatos(RandomAccessFileInStream(raf), archivo, null)
            var total = 0L
            for (i in 0 until inArchive.numberOfItems) {
                val isFolder = (inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean) ?: false
                if (!isFolder) {
                    val sz = (inArchive.getProperty(i, PropID.SIZE) as? Long) ?: 0L
                    if (sz > 0) total += sz
                }
            }
            if (total > 0L) total else archivo.length()
        } catch (_: Exception) {
            archivo.length()
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }

    /** Nota 7: Detecta si un archivo comprimido requiere contraseña antes de empezar. */
    fun requierePasswordArchivo(archivo: File): Boolean {
        var raf: RandomAccessFile? = null
        var inArchive: IInArchive? = null
        return try {
            raf = RandomAccessFile(archivo, "r")
            inArchive = abrirArchivoConFormatos(RandomAccessFileInStream(raf), archivo, null)
            for (i in 0 until inArchive.numberOfItems) {
                val enc = (inArchive.getProperty(i, PropID.ENCRYPTED) as? Boolean) ?: false
                if (enc) return true
            }
            false
        } catch (e: Exception) {
            val msg = e.message?.lowercase() ?: ""
            val ext = archivo.extension.lowercase()
            msg.contains("password") ||
                msg.contains("encrypted") ||
                msg.contains("wrong") ||
                msg.contains("can't be opened") ||
                msg.contains("hresult") ||
                (ext in setOf("rar", "7z", "zip", "exe") && msg.contains("open"))
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }

    fun resolverRutaDesdeArchivoUri(context: Context, uri: Uri): String? = try {
        val docId = DocumentsContract.getDocumentId(uri)
        val split = docId.split(":")
        if (split.size >= 2 && split[0].equals("primary", ignoreCase = true)) {
            normalizarRuta("${Environment.getExternalStorageDirectory()}/${split[1]}")
        } else {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nombre = c.getString(0)
                    val enDescargas = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), nombre)
                    if (enDescargas.exists()) return normalizarRuta(enDescargas.absolutePath)
                }
            }
            null
        }
    } catch (_: Exception) {
        null
    }

    private fun abrirArchivoConFormatos(
        inStream: IInStream,
        archivo: File,
        password: String?
    ): IInArchive {
        val intentos = mutableListOf<ArchiveFormat?>(null)
        if (archivo.extension.lowercase() in listOf("rar", "exe")) {
            intentos.add(ArchiveFormat.RAR5)
            intentos.add(ArchiveFormat.RAR)
        }
        var ultimoError: Exception? = null
        for (formato in intentos) {
            try {
                return if (password.isNullOrEmpty()) {
                    SevenZip.openInArchive(formato, inStream)
                } else {
                    SevenZip.openInArchive(formato, inStream, password)
                }
            } catch (e: Exception) {
                ultimoError = e
            }
        }
        throw ultimoError ?: SevenZipException("No se pudo abrir el archivo.")
    }

    /** Lee nombres y tamaños sin extraer; null indica que no se pudo inspeccionar. */
    fun listarContenido(archivo: File, password: String? = null): List<EntradaArchivo>? {
        var raf: RandomAccessFile? = null
        var inArchive: IInArchive? = null
        return try {
            raf = RandomAccessFile(archivo, "r")
            inArchive = abrirArchivoConFormatos(RandomAccessFileInStream(raf), archivo, password)
            (0 until inArchive.numberOfItems).map { i ->
                EntradaArchivo(
                    ruta = (inArchive.getProperty(i, PropID.PATH) as? String) ?: "archivo_$i",
                    tamano = (inArchive.getProperty(i, PropID.SIZE) as? Long) ?: 0L,
                    esCarpeta = (inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean) ?: false
                )
            }
        } catch (_: Exception) {
            null
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }

    fun extraerConSevenZip(
        archivo: File,
        destDir: File,
        password: String?,
        permitirDanado: Boolean = false,
        onProgress: (Int) -> Unit,
        onArchivoExiste: (suspend (File) -> Boolean)? = null,
        transformarRuta: (String) -> String = { it }
    ): ResultadoExtraccion {
        val extraidos = mutableListOf<File>()
        var raf: RandomAccessFile? = null
        var inArchive: IInArchive? = null

        return try {
            if (!destDir.exists()) destDir.mkdirs()
            raf = RandomAccessFile(archivo, "r")
            val inStream = RandomAccessFileInStream(raf)
            inArchive = abrirArchivoConFormatos(inStream, archivo, password)

            val totalItems = inArchive.numberOfItems
            var totalBytes = 0L
            for (i in 0 until totalItems) {
                val isFolder = (inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean) ?: false
                if (!isFolder) {
                    val sz = (inArchive.getProperty(i, PropID.SIZE) as? Long) ?: 0L
                    if (sz > 0) totalBytes += sz
                }
            }
            if (totalBytes <= 0L) totalBytes = archivo.length().coerceAtLeast(1L)

            var writtenBytes = 0L
            var lastReportedPct = -1
            var falloPassword = false
            var falloDanado = false

            for (i in 0 until totalItems) {
                val isFolder = (inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean) ?: false
                val path = (inArchive.getProperty(i, PropID.PATH) as? String) ?: "archivo_$i"
                val rutaSalida = transformarRuta(path).replace('\\', '/').trimStart('/')
                if (rutaSalida.split('/').any { it == ".." }) continue
                var outFile = File(destDir, rutaSalida)

                if (isFolder) {
                    outFile.mkdirs()
                } else {
                    if (outFile.exists() && onArchivoExiste != null) {
                        val continuar = runBlocking { onArchivoExiste(outFile) }
                        if (!continuar) continue
                        outFile = FileTools.resolverNombreConSufijo(outFile)
                    }

                    outFile.parentFile?.mkdirs()
                    val result = FileOutputStream(outFile).use { fos ->
                        val callback = ISequentialOutStream { data ->
                            fos.write(data)
                            writtenBytes += data.size
                            val pct = ((writtenBytes * 100) / totalBytes).toInt().coerceIn(0, 99)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onProgress(pct)
                            }
                            data.size
                        }
                        if (password.isNullOrEmpty()) {
                            inArchive.extractSlow(i, callback)
                        } else {
                            inArchive.extractSlow(i, callback, password)
                        }
                    }

                    when {
                        result == ExtractOperationResult.OK -> extraidos.add(outFile)
                        result == ExtractOperationResult.WRONG_PASSWORD -> {
                            falloPassword = true
                            break
                        }
                        result == ExtractOperationResult.DATAERROR && !permitirDanado -> {
                            if (password.isNullOrEmpty() && archivo.extension.lowercase() in listOf("rar", "zip", "7z")) {
                                falloPassword = true
                            } else {
                                falloDanado = true
                            }
                            break
                        }
                        result == ExtractOperationResult.DATAERROR && permitirDanado -> {
                            if (outFile.exists() && outFile.length() > 0L) extraidos.add(outFile)
                        }
                        result == ExtractOperationResult.CRCERROR && permitirDanado -> {
                            if (outFile.exists() && outFile.length() > 0L) extraidos.add(outFile)
                        }
                        result == ExtractOperationResult.CRCERROR ||
                        result == ExtractOperationResult.UNEXPECTED_END -> {
                            falloDanado = true
                            break
                        }
                    }
                }
            }

            when {
                falloPassword -> ResultadoExtraccion(emptyList(), requierePassword = true, error = "Contraseña incorrecta")
                falloDanado -> ResultadoExtraccion(emptyList(), esDanado = true, error = "Archivo dañado o incompleto")
                else -> {
                    onProgress(100)
                    ResultadoExtraccion(extraidos)
                }
            }
        } catch (e: Exception) {
            val msg = e.message?.lowercase() ?: ""
            val ext = archivo.extension.lowercase()
            val esPass = msg.contains("password") ||
                msg.contains("encrypted") ||
                msg.contains("wrong") ||
                msg.contains("can't be opened") ||
                msg.contains("hresult") ||
                (password.isNullOrEmpty() && ext in setOf("rar", "7z", "zip", "exe"))
            val esDanado = !esPass && (
                msg.contains("crc") ||
                msg.contains("corrupt") ||
                msg.contains("unexpected") ||
                msg.contains("headers")
            )

            ResultadoExtraccion(
                archivos = emptyList(),
                requierePassword = esPass,
                esDanado = esDanado,
                error = when {
                    esPass -> "Contraseña requerida o incorrecta"
                    esDanado -> "Archivo dañado o incompleto"
                    else -> e.message ?: "Error al extraer"
                }
            )
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }

    /**
     * Nota 8: Intenta extraer ignorando errores de CRC/datos (modo reparación).
     * Si no recupera ningún archivo válido, deja el archivo original intacto.
     */
    fun intentarRepararArchivo(
        archivo: File,
        destDir: File,
        password: String?,
        onProgress: (Int) -> Unit
    ): ResultadoExtraccion {
        return extraerConSevenZip(
            archivo = archivo,
            destDir = destDir,
            password = password,
            permitirDanado = true,
            onProgress = onProgress
        )
    }
}
