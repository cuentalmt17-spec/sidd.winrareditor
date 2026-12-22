package com.sidd.winrareditor.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.sidd.winrareditor.utils.MkvInspector

class MkvCardsRenderer(
    private val context: Context,
    private val container: LinearLayout,
    private val btnToggle: Button,
    private val tvLog: TextView
) {
    private data class MkvCardRef(
        val card: LinearLayout,
        val body: LinearLayout,
        val chevron: TextView,
        var abierta: Boolean,
        val setEstado: (Boolean) -> Unit
    )

    private val mkvCardRefs = mutableListOf<MkvCardRef>()
    private val activePulseAnimators = mutableListOf<ObjectAnimator>()
    private var todosAbiertos = false

    fun detenerAnimaciones() {
        activePulseAnimators.forEach { it.cancel() }
        activePulseAnimators.clear()
    }

    fun limpiar() {
        detenerAnimaciones()
        mkvCardRefs.clear()
        container.removeAllViews()
        container.visibility = View.GONE
        btnToggle.visibility = View.GONE
        tvLog.visibility = View.VISIBLE
        todosAbiertos = false
        btnToggle.text = "Expandir"
    }

    fun toggleTodas() {
        todosAbiertos = !todosAbiertos
        mkvCardRefs.forEach { it.setEstado(todosAbiertos) }
        btnToggle.text = if (todosAbiertos) "Contraer" else "Expandir"
    }

    fun hayTarjetas(): Boolean = container.childCount > 0

    private fun iniciarPulsoAlpha(view: View, minAlpha: Float = 0.42f, duracionMs: Long = 950L, delayMs: Long = 0L) {
        view.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        val anim = ObjectAnimator.ofFloat(view, View.ALPHA, 1f, minAlpha).apply {
            duration = duracionMs
            startDelay = delayMs
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
        activePulseAnimators.add(anim)
    }

    private fun extraerCodigoEpisodio(nombreArchivo: String): String {
        val m = Regex("""(\d+\.\d+)""").find(nombreArchivo)
        return m?.groupValues?.get(1) ?: "MKV"
    }

    private fun crearPildoraResumen(texto: String, colorTexto: String, colorFondo: String, colorBorde: String): TextView {
        return TextView(context).apply {
            text = texto
            textSize = 9.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(colorTexto))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(Color.parseColor(colorFondo))
                setStroke(1, Color.parseColor(colorBorde))
            }
            setPadding(18, 6, 18, 6)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 8 }
        }
    }

    private fun crearBadgePulsante(
        texto: String,
        colorTexto: String,
        colorFondo: String,
        colorBorde: String,
        delayMs: Long = 0L,
        duracionMs: Long = 950L
    ): TextView {
        return TextView(context).apply {
            text = texto
            textSize = 8.8f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(colorTexto))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 999f
                setColor(Color.parseColor(colorFondo))
                setStroke(1, Color.parseColor(colorBorde))
            }
            setPadding(15, 5, 15, 5)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = 6 }
            iniciarPulsoAlpha(this, minAlpha = 0.45f, duracionMs = duracionMs, delayMs = delayMs)
        }
    }

    private fun crearFilaPistaV3(
        colorAcento: String,
        colorFondoHalo: String,
        colorBorde: String,
        detalle: String,
        tituloInterno: String?,
        isDefault: Boolean,
        isForced: Boolean,
        badgeDelayMs: Long
    ): LinearLayout {
        val fila = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f
                setColor(Color.parseColor("#B80F172A"))
                setStroke(1, Color.parseColor(colorBorde))
            }
            setPadding(16, 14, 16, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }

        val halo = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(colorFondoHalo))
            }
            layoutParams = LinearLayout.LayoutParams(28, 28).apply { marginEnd = 14 }
        }
        val dot = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(colorAcento))
            }
            layoutParams = FrameLayout.LayoutParams(14, 14, Gravity.CENTER)
            iniciarPulsoAlpha(this, minAlpha = 0.38f, duracionMs = 1050L, delayMs = badgeDelayMs)
        }
        halo.addView(dot)
        fila.addView(halo)

        val textos = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textos.addView(TextView(context).apply {
            text = detalle
            textSize = 11.4f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        if (!tituloInterno.isNullOrBlank()) {
            textos.addView(TextView(context).apply {
                text = tituloInterno
                textSize = 10f
                setTextColor(UiTheme.textSecondary)
                setPadding(0, 2, 0, 0)
            })
        }
        fila.addView(textos)

        if (isDefault) {
            fila.addView(crearBadgePulsante("DEF", colorAcento, colorFondoHalo, colorBorde, badgeDelayMs, 950L))
        }
        if (isForced) {
            fila.addView(crearBadgePulsante("FORZ", "#FBBF24", "#26FBBF24", "#80FBBF24", 120L, 750L))
        }
        return fila
    }

    fun mostrar(resultados: List<MkvInspector.MkvInfo>) {
        detenerAnimaciones()
        mkvCardRefs.clear()
        container.removeAllViews()

        tvLog.visibility = View.GONE
        container.visibility = View.VISIBLE
        btnToggle.visibility = if (resultados.isNotEmpty()) View.VISIBLE else View.GONE
        todosAbiertos = false
        btnToggle.text = "Expandir"

        resultados.forEachIndexed { index, info ->
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = UiTheme.crearCardOpaca(26f, "#FF0C1521", "#2894A3B8")
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 14 }
                alpha = 0f
                translationY = 24f
                scaleX = 0.985f
                scaleY = 0.985f
            }

            val head = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(20, 18, 20, 18)
            }

            head.addView(TextView(context).apply {
                text = extraerCodigoEpisodio(info.file.name)
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.accentBlue)
                gravity = Gravity.CENTER
                background = UiTheme.crearCardOpaca(16f, "#1E38BDF8", "#6038BDF8")
                layoutParams = LinearLayout.LayoutParams(76, 76).apply { marginEnd = 16 }
            })

            val headInfo = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            headInfo.addView(TextView(context).apply {
                text = info.file.name
                textSize = 13.2f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.textPrimary)
                setSingleLine(true)
            })
            headInfo.addView(TextView(context).apply {
                text = if (info.error != null) "Error al leer MKV" else info.meta.replace("·", "•")
                textSize = 10.4f
                setTextColor(if (info.error != null) Color.parseColor("#F87171") else UiTheme.textSecondary)
                setPadding(0, 3, 0, 0)
                setSingleLine(true)
            })
            head.addView(headInfo)

            val chevron = TextView(context).apply {
                text = "▼"
                textSize = 9.5f
                gravity = Gravity.CENTER
                setTextColor(UiTheme.textSecondary)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#CC0F172A"))
                    setStroke(1, Color.parseColor("#3894A3B8"))
                }
                layoutParams = LinearLayout.LayoutParams(54, 54).apply { marginStart = 12 }
            }
            head.addView(chevron)
            card.addView(head)

            val body = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(20, 0, 20, 18)
            }
            body.addView(View(context).apply {
                setBackgroundColor(Color.parseColor("#1E94A3B8"))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                    bottomMargin = 14
                }
            })

            val trackViews = mutableListOf<View>()
            if (info.error != null) {
                body.addView(TextView(context).apply {
                    text = info.error
                    textSize = 11f
                    setTextColor(Color.parseColor("#F87171"))
                })
            } else {
                val pillRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, 14)
                }
                pillRow.addView(crearPildoraResumen(if (info.videos.size == 1) "1 Video" else "${info.videos.size} Videos", "#38BDF8", "#1F38BDF8", "#4838BDF8"))
                pillRow.addView(crearPildoraResumen(if (info.audios.size == 1) "1 Audio" else "${info.audios.size} Audios", "#2DD4BF", "#1F2DD4BF", "#482DD4BF"))
                pillRow.addView(crearPildoraResumen(if (info.subs.size == 1) "1 Sub" else "${info.subs.size} Subs", "#C084FC", "#1FC084FC", "#48C084FC"))
                body.addView(pillRow)

                info.videos.forEachIndexed { i, v ->
                    val res = if (v.width > 0 && v.height > 0) "${v.width}×${v.height}" else "?"
                    val fila = crearFilaPistaV3("#38BDF8", "#2E38BDF8", "#3D38BDF8", "${MkvInspector.nombreCodec(v.codecId)} · $res", v.nombre, v.isDefault, v.isForced, i * 90L)
                    trackViews.add(fila)
                    body.addView(fila)
                }
                info.audios.forEachIndexed { i, a ->
                    val specs = listOf(MkvInspector.nombreCodec(a.codecId), MkvInspector.canalesTexto(a.channels), if (a.sampleRate > 0) "${(a.sampleRate / 1000).toInt()} kHz" else "").filter { it.isNotBlank() }.joinToString(" ")
                    val fila = crearFilaPistaV3("#2DD4BF", "#2E2DD4BF", "#3D2DD4BF", "${MkvInspector.nombreIdioma(a.idioma)} · $specs", a.nombre, a.isDefault, a.isForced, 200L + i * 90L)
                    trackViews.add(fila)
                    body.addView(fila)
                }
                info.subs.forEachIndexed { i, s ->
                    val fila = crearFilaPistaV3("#A78BFA", "#2EA78BFA", "#3DA78BFA", "${MkvInspector.nombreIdioma(s.idioma)} · ${MkvInspector.nombreCodec(s.codecId)}", s.nombre, s.isDefault, s.isForced, 400L + i * 90L)
                    trackViews.add(fila)
                    body.addView(fila)
                }

                if (!info.nombreSugerido.isNullOrBlank()) {
                    val renameBox = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 16f
                            setColor(Color.parseColor("#1438BDF8"))
                            setStroke(1, Color.parseColor("#6638BDF8"), 10f, 8f)
                        }
                        setPadding(18, 13, 18, 13)
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = 4 }
                    }
                    renameBox.addView(TextView(context).apply {
                        text = "Nuevo nombre"
                        textSize = 10.2f
                        setTextColor(Color.parseColor("#7DD3FC"))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    renameBox.addView(TextView(context).apply {
                        text = info.nombreSugerido
                        textSize = 10.5f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(Color.parseColor("#BAE6FD"))
                    })
                    body.addView(renameBox)
                }
            }
            card.addView(body)

            lateinit var ref: MkvCardRef
            val aplicarEstado: (Boolean) -> Unit = { abrir ->
                ref.abierta = abrir
                card.background = UiTheme.crearCardOpaca(26f, "#FF0C1521", if (abrir) "#6B2DD4BF" else "#2894A3B8")
                chevron.animate().rotation(if (abrir) 180f else 0f).setDuration(240L).setInterpolator(DecelerateInterpolator(1.3f)).start()
                chevron.setTextColor(if (abrir) UiTheme.accentBlue else UiTheme.textSecondary)
                if (abrir) {
                    body.visibility = View.VISIBLE
                    trackViews.forEachIndexed { ti, tv ->
                        tv.alpha = 0f
                        tv.translationX = -16f
                        tv.animate().alpha(1f).translationX(0f).setStartDelay((ti * 38L).coerceAtMost(240L)).setDuration(220L).setInterpolator(DecelerateInterpolator(1.4f)).start()
                    }
                } else {
                    body.visibility = View.GONE
                }
            }

            ref = MkvCardRef(card, body, chevron, false, aplicarEstado)
            mkvCardRefs.add(ref)
            head.setOnClickListener { aplicarEstado(!ref.abierta) }
            if (index == 0) aplicarEstado(true)

            container.addView(card)
            card.animate()
                .alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(index.coerceAtMost(10) * 55L)
                .setDuration(280L)
                .setInterpolator(DecelerateInterpolator(1.4f))
                .withLayer()
                .start()
        }
    }
}
