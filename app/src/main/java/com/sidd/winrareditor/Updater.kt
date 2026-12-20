package com.sidd.winrareditor

import android.app.Activity
import android.content.Intent
import android.net.Uri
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

    suspend fun checkAndUpdate(activity: Activity, currentVersionCode: Int) {
        withContext(Dispatchers.IO) {
            try {
                val jsonText = URL(VERSION_URL).readText()
                val json = JSONObject(jsonText)
                val remoteCode = json.getInt("versionCode")
                val apkUrl = json.getString("apkUrl")

                if (remoteCode > currentVersionCode) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(activity, "Descargando actualización v$remoteCode...", Toast.LENGTH_LONG).show()
                    }
                    descargarEInstalar(activity, apkUrl)
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(activity, "Ya tienes la última versión.", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(activity, "Error al buscar actualización: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private suspend fun descargarEInstalar(activity: Activity, apkUrl: String) {
        val apkFile = File(activity.externalCacheDir, "update.apk")
        val conn = URL(apkUrl).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.inputStream.use { input ->
            apkFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        withContext(Dispatchers.Main) {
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
