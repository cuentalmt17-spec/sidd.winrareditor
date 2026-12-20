package com.sidd.winrareditor

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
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
                        onStatus("Nueva versión v$remoteName encontrada (tienes v$currentVersionName).")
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

        var dialog: AlertDialog? = null
        var tvPorcentaje: TextView? = null
        var progressBar: ProgressBar? = null

        withContext(Dispatchers.Main) {
            val card = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 36f
                    setColor(Color.parseColor("#CC0F172A"))
                    setStroke(2, Color.parseColor("#4D38BDF8"))
                }
                setPadding(52, 46, 52, 46)
            }

            val tvTitulo = TextView(activity).apply {
                text = "Actualizando"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#F1F5F9"))
                letterSpacing = 0.04f
            }

            val tvSub = TextView(activity).apply {
                text = "Winrar Editor Sidd · v$remoteName"
                textSize = 12f
                setTextColor(Color.parseColor("#94A3B8"))
                setPadding(0, 6, 0, 24)
            }

            progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = 0
                progressTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#38BDF8"))
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#3394A3B8"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 18
                ).apply { bottomMargin = 16 }
            }

            tvPorcentaje = TextView(activity).apply {
                text = "0%"
                textSize = 14f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#2DD4BF"))
                gravity = Gravity.END
            }

            card.addView(tvTitulo)
            card.addView(tvSub)
            card.addView(progressBar)
            card.addView(tvPorcentaje)

            dialog = AlertDialog.Builder(activity)
                .setView(card)
                .setCancelable(false)
                .create()

            dialog?.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            dialog?.show()
        }

        try {
            val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 15_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", "WinrarEditorSidd")
            }

            val totalBytes = conn.contentLengthLong
            var downloadedBytes = 0L
            var lastPercent = -1

            conn.inputStream.use { input ->
                apkFile.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var count: Int
                    while (input.read(buffer).also { count = it } != -1) {
                        output.write(buffer, 0, count)
                        downloadedBytes += count
                        if (totalBytes > 0) {
                            val percent = ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                withContext(Dispatchers.Main) {
                                    progressBar?.progress = percent
                                    tvPorcentaje?.text = "$percent%"
                                    onStatus("Descargando v$remoteName...$percent%")
                                }
                            }
                        }
                    }
                }
            }
            conn.disconnect()

            withContext(Dispatchers.Main) {
                dialog?.dismiss()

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
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                dialog?.dismiss()
                val msg = "Error al descargar la actualización: ${e.message}"
                onStatus(msg)
                Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
