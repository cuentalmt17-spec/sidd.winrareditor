package com.sidd.winrareditor

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.sidd.winrareditor.ui.UiTheme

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

        // Encabezado: ícono + título + chip de versión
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

        // Barra degradada azul -> turquesa
        val track = GradientDrawable().apply {
            cornerRadius = 999f
            setColor(Color.parseColor("#2294A3B8"))
        }
        val fill = GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(UiTheme.accentBlue, UiTheme.accentTeal)
        ).apply { cornerRadius = 999f }

        val layer = LayerDrawable(arrayOf(track, ClipDrawable(fill, Gravity.START, ClipDrawable.HORIZONTAL))).apply {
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

        // Fila de métricas: cuánto va / cuánto pesa + %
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
