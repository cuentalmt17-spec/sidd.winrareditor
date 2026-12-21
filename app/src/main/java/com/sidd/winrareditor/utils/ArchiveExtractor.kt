package com.sidd.winrareditor.utils

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import net.sf.sevenzipjbinding.*
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

data class ResultadoExtraccion(
    val archivos: List<File>,
    val requierePassword: Boolean = false,
    val error: String? = null
)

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

    fun extraerConSevenZip(
        archivo: File,
        destDir: File,
        password: String?,
        onProgress: (Int) -> Unit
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

            for (i in 0 until totalItems) {
                val isFolder = (inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean) ?: false
                val path = (inArchive.getProperty(i, PropID.PATH) as? String) ?: "archivo_$i"
                val outFile = File(destDir, path)

                if (isFolder) {
                    outFile.mkdirs()
                } else {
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

                    if (result != ExtractOperationResult.OK) {
                        if (result == ExtractOperationResult.WRONG_PASSWORD ||
                            result == ExtractOperationResult.DATAERROR
                        ) {
                            falloPassword = true
                            break
                        }
                    } else {
                        extraidos.add(outFile)
                    }
                }
            }

            if (falloPassword) {
                ResultadoExtraccion(emptyList(), requierePassword = true, error = "Contraseña requerida o incorrecta")
            } else {
                onProgress(100)
                ResultadoExtraccion(extraidos)
            }
        } catch (e: Exception) {
            val msg = e.message?.lowercase() ?: ""
            val esRarOExe = archivo.extension.lowercase() in listOf("rar", "exe")
            val esPass = msg.contains("password") ||
                msg.contains("encrypted") ||
                msg.contains("wrong") ||
                msg.contains("open") ||
                (password.isNullOrEmpty() && esRarOExe)

            ResultadoExtraccion(
                archivos = emptyList(),
                requierePassword = esPass,
                error = if (esPass) "Contraseña requerida o formato SFX cifrado" else (e.message ?: "Error al extraer")
            )
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }
}
