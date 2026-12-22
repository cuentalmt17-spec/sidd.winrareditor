package com.sidd.winrareditor

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.sidd.winrareditor.ui.UiTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

object Updater {

    private const val VERSION_JSON_URL =
        "https://github.com/cuentalmt17-spec/sidd.winrareditor/releases/download/latest/version.json"

    suspend fun checkAndUpdate(
        activity: Activity,
        currentVersionCode: Int,
        currentVersionName: String,
        onStatus: (String) -> Unit
    ) {
        try {
            val remote = withContext(Dispatchers.IO) { fetchVersionJson() }
            if (remote == null) {
                onStatus("No se pudo consultar version.json.")
                return
            }

            val remoteCode = remote.optInt("versionCode", remote.optInt("version_code", 0))
            val remoteName = remote.optString(
                "versionName",
                remote.optString("version_name", remote.optString("tag", "latest"))
            )
            val apkUrl = remote.optString(
                "apkUrl",
                remote.optString("apk_url", remote.optString("download_url", ""))
            )

            if (remoteCode <= currentVersionCode || apkUrl.isBlank()) {
                onStatus(
                    "Ya tenés la última versión (v$currentVersionName · code $currentVersionCode vs $remoteCode)."
                )
                return
            }

            onStatus("Descargando $remoteName...")

            val cancelado = AtomicBoolean(false)
            val dialog = withContext(Dispatchers.Main) {
                ProgresoActualizacionDialog(activity, "v$remoteName") {
                    cancelado.set(true)
                }.also { it.show() }
            }

            val apkFile = try {
                withContext(Dispatchers.IO) {
                    descargarApk(activity, apkUrl, cancelado) { descargados, total ->
                        dialog.actualizar(descargados, total, "Winrar Editor Sidd · $remoteName")
                    }
                }
            } finally {
                dialog.dismiss()
            }

            if (cancelado.get()) {
                onStatus("Actualización cancelada.")
                return
            }

            if (apkFile == null || !apkFile.exists()) {
                onStatus("Error al descargar el APK.")
                return
            }

            withContext(Dispatchers.Main) {
                instalarApk(activity, apkFile)
            }
            onStatus("Listo para instalar $remoteName.")
        } catch (e: Exception) {
            onStatus("Error al actualizar: ${e.message ?: "fallo de red"}")
        }
    }

    private fun fetchVersionJson(): JSONObject? {
        val sep = if (VERSION_JSON_URL.contains("?")) "&" else "?"
        val urlConCacheBuster = "$VERSION_JSON_URL${sep}t=${System.currentTimeMillis()}"
        val conn = (URL(urlConCacheBuster).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 12_000
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("Cache-Control", "no-cache, no-store, must-revalidate")
            setRequestProperty("Pragma", "no-cache")
        }
        return try {
            conn.inputStream.use { stream ->
                val raw = stream.bufferedReader().readText()
                JSONObject(raw)
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun descargarApk(
        activity: Activity,
        apkUrl: String,
        cancelado: AtomicBoolean,
        onProgreso: (descargados: Long, total: Long) -> Unit
    ): File? {
        val outDir = File(activity.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(outDir, "WinrarEditorSidd.apk")

        val sep = if (apkUrl.contains("?")) "&" else "?"
        val urlFinal = "$apkUrl${sep}t=${System.currentTimeMillis()}"
        val conn = (URL(urlFinal).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            useCaches = false
            instanceFollowRedirects = true
            setRequestProperty("Cache-Control", "no-cache, no-store, must-revalidate")
        }

        val totalBytes = conn.contentLengthLong
        var descargados = 0L

        return try {
            conn.inputStream.use { input ->
                FileOutputStream(outFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var lastReport = 0L
                    while (true) {
                        if (cancelado.get()) {
                            outFile.delete()
                            return null
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        descargados += read

                        val now = System.currentTimeMillis()
                        if (now - lastReport >= 120L || (totalBytes > 0L && descargados == totalBytes)) {
                            lastReport = now
                            onProgreso(descargados, totalBytes)
                        }
                    }
                    output.flush()
                }
            }
            onProgreso(descargados, totalBytes)
            outFile
        } finally {
            conn.disconnect()
        }
    }

    private fun instalarApk(activity: Activity, apkFile: File) {
        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", apkFile)
        } else {
            Uri.fromFile(apkFile)
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }
}

class ProgresoActualizacionDialog(
    private val activity: Activity,
    private val versionObjetivo: String,
    private val onCancelar: (() -> Unit)? = null
) {
    private val tvSubtitulo: TextView
    private val tvBytes: TextView
    private val tvPct: TextView
    private val progressBar: ProgressBar
    private val dialog: AlertDialog

    init {
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(44, 38, 44, 34)
        }

        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 10)
        }

        val ivIcon = ImageView(activity).apply {
            setImageResource(R.drawable.ic_refresh_minimal)
            setColorFilter(UiTheme.accentTeal)
            layoutParams = LinearLayout.LayoutParams(44, 44).apply { marginEnd = 14 }
        }

        val colTitulo = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        colTitulo.addView(TextView(activity).apply {
            text = "Actualizando"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        tvSubtitulo = TextView(activity).apply {
            text = "Winrar Editor Sidd · $versionObjetivo"
            textSize = 12f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 2, 0, 0)
        }
        colTitulo.addView(tvSubtitulo)

        val chipVersion = TextView(activity).apply {
            text = versionObjetivo
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearCardOpaca(14f, "#FF0B242B", "#552DD4BF")
            setPadding(16, 8, 16, 8)
        }

        header.addView(ivIcon)
        header.addView(colTitulo)
        header.addView(chipVersion)
        card.addView(header)

        val track = GradientDrawable().apply {
            cornerRadius = 999f
            setColor(Color.parseColor("#2294A3B8"))
        }
        val fill = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(UiTheme.accentBlue, UiTheme.accentTeal)
        ).apply { cornerRadius = 999f }

        val layer = LayerDrawable(
            arrayOf(track, ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL))
        ).apply {
            setId(0, android.R.id.background)
            setId(1, android.R.id.progress)
        }

        progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000
            progress = 0
            progressDrawable = layer
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                20
            ).apply { topMargin = 16; bottomMargin = 14 }
        }
        card.addView(progressBar)

        val filaStats = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        tvBytes = TextView(activity).apply {
            text = "Preparando descarga..."
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(UiTheme.textSecondary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        tvPct = TextView(activity).apply {
            text = "0%"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentTeal)
        }
        filaStats.addView(tvBytes)
        filaStats.addView(tvPct)
        card.addView(filaStats)

        if (onCancelar != null) {
            val filaBtn = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, 22, 0, 0)
            }
            filaBtn.addView(Button(activity).apply {
                text = "Cancelar"
                isAllCaps = false
                textSize = 12f
                setTextColor(Color.parseColor("#F87171"))
                background = UiTheme.crearFondoGlass(16f, Color.parseColor("#40F87171"))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 82)
                setPadding(24, 0, 24, 0)
                setOnClickListener {
                    onCancelar.invoke()
                    dismiss()
                }
            })
            card.addView(filaBtn)
        }

        dialog = AlertDialog.Builder(activity)
            .setView(card)
            .setCancelable(false)
            .create()

        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.58f)
        }
        UiTheme.aplicarBlurDialog(activity, dialog)
    }

    fun show() {
        if (!activity.isFinishing && !activity.isDestroyed && !dialog.isShowing) {
            dialog.show()
        }
    }

    fun actualizar(bytesDescargados: Long, totalBytes: Long, estadoExtra: String? = null) {
        activity.runOnUiThread {
            if (!estadoExtra.isNullOrBlank()) {
                tvSubtitulo.text = estadoExtra
            }
            if (totalBytes > 0L) {
                val pct = ((bytesDescargados * 100.0) / totalBytes).coerceIn(0.0, 100.0)
                progressBar.isIndeterminate = false
                progressBar.progress = (pct * 10).toInt()
                tvPct.text = "${pct.toInt()}%"
                tvBytes.text = "${formatearMb(bytesDescargados)} / ${formatearMb(totalBytes)}"
            } else {
                progressBar.isIndeterminate = true
                tvBytes.text = "${formatearMb(bytesDescargados)} descargados"
                tvPct.text = "..."
            }
        }
    }

    fun dismiss() {
        activity.runOnUiThread {
            if (dialog.isShowing) dialog.dismiss()
        }
    }

    private fun formatearMb(bytes: Long): String =
        String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
