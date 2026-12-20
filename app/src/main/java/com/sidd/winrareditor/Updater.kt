package com.sidd.winrareditor

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object Updater {
    private const val VERSION_URL =
        "https://github.com/cuentalmt17-spec/sidd.winrareditor/releases/download/latest/version.json"

    suspend fun checkAndUpdate(
        activity: Activity,
        currentVersionCode: Int,
        currentVersionName: String,
        onStatus: (String) -> Unit
    ) {
        withContext(Dispatchers.IO) {
            try {
                val jsonText = descargarTexto(VERSION_URL)
                val json = JSONObject(jsonText)
                val remoteCode = json.getInt("versionCode")
                val remoteName = json.optString("versionName", "$remoteCode")
                val apkUrl = json.getString("apkUrl")

                val hayNuevaVersion = remoteCode > currentVersionCode ||
                    (remoteCode == currentVersionCode && remoteName != currentVersionName)

                if (hayNuevaVersion) {
                    withContext(Dispatchers.Main) {
                        onStatus("Nueva versión v$remoteName encontrada (tienes v$currentVersionName). Descargando...")
                        Toast.makeText(
                            activity,
                            "Descargando v$remoteName...",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    descargarEInstalar(activity, apkUrl, remoteName, onStatus)
                } else {
                    withContext(Dispatchers.Main) {
                        val msg = "Ya tienes la última versión (v$currentVersionName · build $currentVersionCode)."
                        onStatus(msg)
                        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    val msg = "Error al buscar actualización: ${e.message}"
                    onStatus(msg)
                    Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun descargarTexto(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "WinrarEditorSidd")
            setRequestProperty("Cache-Control", "no-cache")
        }
        return conn.inputStream.bufferedReader().use { it.readText() }.also {
            conn.disconnect()
        }
    }

    private suspend fun descargarEInstalar(
        activity: Activity,
        apkUrl: String,
        remoteName: String,
        onStatus: (String) -> Unit
    ) {
        val cacheDir = activity.externalCacheDir ?: activity.cacheDir
        val apkFile = File(cacheDir, "WinrarEditorSidd_update.apk")

        val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", "WinrarEditorSidd")
        }

        conn.inputStream.use { input ->
            apkFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        conn.disconnect()

        withContext(Dispatchers.Main) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !activity.packageManager.canRequestPackageInstalls()
            ) {
                onStatus("Activa 'Instalar apps desconocidas' para instalar v$remoteName.")
                Toast.makeText(
                    activity,
                    "Activa 'Instalar apps desconocidas' para continuar.",
                    Toast.LENGTH_LONG
                ).show()
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${activity.packageName}")
                )
                activity.startActivity(permIntent)
                return@withContext
            }

            onStatus("Descarga completa. Abriendo instalador de v$remoteName...")
            val uri: Uri = FileProvider.getUriForFile(
                activity,
                "${activity.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activity.startActivity(intent)
        }
    }
}
