package com.sidd.winrareditor.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.media.MediaPlayer
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.sidd.winrareditor.utils.AnimeSeasonsDb
import com.sidd.winrareditor.utils.MkvEditor
import com.sidd.winrareditor.utils.MkvInspector
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private typealias SubDecisionMap = Map<Int, MkvDialogs.AccionSub>

object MkvDialogs {

    enum class AccionSub { FORZADA, NORMAL, DESCARTAR }

    private fun animarEntrada(vista: View) {
        vista.alpha = 0f
        vista.scaleX = 0.94f
        vista.scaleY = 0.94f
        vista.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator(1.4f))
            .start()
    }

    private fun reproducirPreviewAudio(
        context: Context,
        mkvFile: File,
        audioIdx: Int,
        scope: CoroutineScope,
        mediaPlayerRef: Array<MediaPlayer?>,
        onEstado: (texto: String, activo: Boolean) -> Unit
    ) {
        scope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { onEstado("Cargando...", true) }
            val clip = MkvEditor.extraerClipAudioPreview(context, mkvFile, audioIdx)
            withContext(Dispatchers.Main) {
                if (clip == null) {
                    onEstado("Reintentar", false)
                    return@withContext
                }
                try {
                    mediaPlayerRef[0]?.release()
                    mediaPlayerRef[0] = MediaPlayer().apply {
                        setDataSource(clip.absolutePath)
                        prepare()
                        setOnCompletionListener {
                            onEstado("Escuchar", false)
                            clip.delete()
                        }
                        start()
                    }
                    onEstado("Sonando...", true)
                } catch (_: Exception) {
                    onEstado("Reintentar", false)
                }
            }
        }
    }

    /**
     * Cartel aparte con difuminado de fondo para ver TODAS las líneas de un subtítulo.
     */
    fun mostrarSubCompleto(
        context: Context,
        titulo: String,
        preview: MkvEditor.SubPreview
    ) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(36, 32, 36, 26)
        }
        card.addView(TextView(context).apply {
            text = titulo
            textSize = 15.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#C084FC"))
            setPadding(0, 0, 0, 4)
        })
        card.addView(TextView(context).apply {
            text = "${preview.totalLineas} línea(s) extraídas"
            textSize = 11f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 12)
        })

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                780
            ).apply { bottomMargin = 16 }
            background = UiTheme.crearCardOpaca(16f, "#FF0B111B", "#38A78BFA")
            setPadding(18, 14, 18, 14)
        }
        scroll.addView(TextView(context).apply {
            text = preview.lineasCompletas.joinToString("\n").ifBlank { "(Sin texto legible)" }
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextColor(UiTheme.textPrimary)
            setLineSpacing(5f, 1f)
            setTextIsSelectable(true)
        })
        card.addView(scroll)

        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val pie = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        pie.addView(Button(context).apply {
            text = "Cerrar"
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 80)
            setPadding(30, 0, 30, 0)
            setOnClickListener { dialog.dismiss() }
        })
        card.addView(pie)
        dialog.show()
        animarEntrada(card)
    }

    /**
     * Gestor local de Animes y Temporadas (botón discreto "Temporadas").
     */
    fun abrirGestorTemporadas(context: Context) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(36, 32, 36, 26)
        }
        card.addView(TextView(context).apply {
            text = "Temporadas guardadas"
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentTeal)
            setPadding(0, 0, 0, 4)
        })
        card.addView(TextView(context).apply {
            text = "Se usa automáticamente al renombrar T2+ (ej. 2.2 → [26])."
            textSize = 11f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 14)
        })

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                560
            ).apply { bottomMargin = 14 }
        }
        val listaView = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(listaView)
        card.addView(scroll)

        fun renderLista() {
            listaView.removeAllViews()
            val animes = AnimeSeasonsDb.cargarTodos(context)
            if (animes.isEmpty()) {
                listaView.addView(TextView(context).apply {
                    text = "Todavía no agregaste animes.\nTocá '+ Agregar Anime' para cargar uno."
                    textSize = 11.5f
                    setTextColor(UiTheme.textSecondary)
                    setPadding(8, 24, 8, 24)
                    gravity = Gravity.CENTER
                })
                return
            }
            animes.forEach { anime ->
                val box = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = UiTheme.crearCardOpaca(16f, "#FF111827", "#382DD4BF")
                    setPadding(18, 14, 18, 14)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 10 }
                }
                box.addView(TextView(context).apply {
                    text = anime.nombre
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(UiTheme.textPrimary)
                })
                val resumen = anime.temporadas.mapIndexed { idx, cant -> "T${idx + 1}: $cant" }.joinToString(" · ")
                box.addView(TextView(context).apply {
                    text = resumen.ifBlank { "Sin temporadas" }
                    textSize = 11f
                    setTextColor(UiTheme.accentTeal)
                    setPadding(0, 4, 0, 10)
                })
                val rowBtns = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
                rowBtns.addView(Button(context).apply {
                    text = "Borrar"
                    isAllCaps = false
                    textSize = 10.5f
                    setTextColor(Color.parseColor("#F87171"))
                    background = UiTheme.crearFondoGlass(12f, Color.parseColor("#33F87171"))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 64).apply { marginEnd = 8 }
                    setPadding(18, 0, 18, 0)
                    setOnClickListener {
                        AnimeSeasonsDb.eliminar(context, anime.nombre)
                        renderLista()
                    }
                })
                rowBtns.addView(Button(context).apply {
                    text = "Editar"
                    isAllCaps = false
                    textSize = 10.5f
                    setTextColor(UiTheme.accentBlue)
                    background = UiTheme.crearFondoGlass(12f, Color.parseColor("#3338BDF8"))
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 64)
                    setPadding(18, 0, 18, 0)
                    setOnClickListener {
                        abrirEditorAnime(context, anime) { renderLista() }
                    }
                })
                box.addView(rowBtns)
                listaView.addView(box)
            }
        }

        renderLista()

        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val pie = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        pie.addView(Button(context).apply {
            text = "Cerrar"
            isAllCaps = false
            textSize = 11.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(14f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78).apply { marginEnd = 10 }
            setPadding(22, 0, 22, 0)
            setOnClickListener { dialog.dismiss() }
        })
        pie.addView(Button(context).apply {
            text = "+ Agregar Anime"
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(14f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78)
            setPadding(24, 0, 24, 0)
            setOnClickListener {
                abrirEditorAnime(context, null) { renderLista() }
            }
        })
        card.addView(pie)
        dialog.show()
        animarEntrada(card)
    }

    private fun abrirEditorAnime(
        context: Context,
        existente: AnimeSeasonsDb.AnimeEntry?,
        onGuardado: () -> Unit
    ) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(36, 32, 36, 26)
        }
        card.addView(TextView(context).apply {
            text = if (existente == null) "Nuevo anime" else "Editar anime"
            textSize = 15.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentBlue)
            setPadding(0, 0, 0, 12)
        })

        val etNombre = EditText(context).apply {
            hint = "Nombre (ej. Vinland Saga)"
            setText(existente?.nombre ?: "")
            textSize = 12.5f
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoInput(14f)
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        card.addView(etNombre)

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                380
            ).apply { bottomMargin = 10 }
        }
        val contenedorTemps = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(contenedorTemps)
        card.addView(scroll)

        val inputsTemps = mutableListOf<EditText>()
        fun agregarFilaTemporada(valorInicial: String = "") {
            val num = inputsTemps.size + 1
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 8 }
            }
            row.addView(TextView(context).apply {
                text = "Temporada $num:"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            val etCant = EditText(context).apply {
                hint = "Ej. 24"
                setText(valorInicial)
                inputType = InputType.TYPE_CLASS_NUMBER
                textSize = 12f
                gravity = Gravity.CENTER
                setTextColor(UiTheme.accentTeal)
                setHintTextColor(UiTheme.textSecondary)
                background = UiTheme.crearFondoInput(12f)
                setPadding(16, 10, 16, 10)
                layoutParams = LinearLayout.LayoutParams(160, LinearLayout.LayoutParams.WRAP_CONTENT)
            }
            inputsTemps.add(etCant)
            row.addView(etCant)
            contenedorTemps.addView(row)
        }

        val iniciales = existente?.temporadas?.takeIf { it.isNotEmpty() } ?: listOf(0)
        iniciales.forEach { cant ->
            agregarFilaTemporada(if (cant > 0) cant.toString() else "")
        }

        val btnAddTemp = Button(context).apply {
            text = "+ Agregar Temporada"
            isAllCaps = false
            textSize = 11f
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearFondoGlass(14f, Color.parseColor("#332DD4BF"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                72
            ).apply { bottomMargin = 14 }
            setOnClickListener { agregarFilaTemporada("") }
        }
        card.addView(btnAddTemp)

        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val pie = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        pie.addView(Button(context).apply {
            text = "Cancelar"
            isAllCaps = false
            textSize = 11.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(14f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 76).apply { marginEnd = 10 }
            setPadding(22, 0, 22, 0)
            setOnClickListener { dialog.dismiss() }
        })
        pie.addView(Button(context).apply {
            text = "Guardar"
            isAllCaps = false
            textSize = 11.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(14f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 76)
            setPadding(24, 0, 24, 0)
            setOnClickListener {
                val nombre = etNombre.text.toString().trim()
                if (nombre.isEmpty()) return@setOnClickListener
                val temps = inputsTemps.mapNotNull { it.text.toString().trim().toIntOrNull()?.takeIf { n -> n > 0 } }
                AnimeSeasonsDb.guardarOActualizar(context, AnimeSeasonsDb.AnimeEntry(nombre, temps))
                dialog.dismiss()
                onGuardado()
            }
        })
        card.addView(pie)
        dialog.show()
        animarEntrada(card)
    }

    /**
     * Cartel con blur para elegir audio cuando hay 2+ pistas spa ambiguas.
     */
    suspend fun pedirAudioAmbiguo(
        context: Context,
        mkvFile: File,
        candidatos: List<Pair<Int, MkvInspector.MkvTrack>>
    ): List<Int>? = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<List<Int>?>()
        val mediaPlayerRef = arrayOfNulls<MediaPlayer>(1)
        val scope = CoroutineScope(Dispatchers.Main)
        val seleccionados = mutableSetOf<Int>()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(40, 34, 40, 28)
        }
        card.addView(TextView(context).apply {
            text = "Elegir audio Español Latino"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentTeal)
            setPadding(0, 0, 0, 6)
        })
        card.addView(TextView(context).apply {
            text = "${mkvFile.name}\nSe encontraron ${candidatos.size} audios en español sin pistas claras. Escuchalos (min 17:00) y marcá cuál(es) conservar:"
            textSize = 11.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 14)
        })

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        val lista = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(lista)
        card.addView(scroll)

        candidatos.forEach { (idx, track) ->
            val fila = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.crearCardOpaca(16f, "#FF111827", "#382DD4BF")
                setPadding(14, 12, 16, 12)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
            }
            val cb = CheckBox(context).apply {
                buttonTintList = ColorStateList.valueOf(UiTheme.accentTeal)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) seleccionados.add(idx) else seleccionados.remove(idx)
                }
            }
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(context).apply {
                text = "Audio ${idx + 1} · ${MkvInspector.nombreCodec(track.codecId)} ${MkvInspector.canalesTexto(track.channels)}"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.textPrimary)
            })
            col.addView(TextView(context).apply {
                text = track.nombre ?: "Sin título interno"
                textSize = 10.5f
                setTextColor(UiTheme.textSecondary)
            })
            val btnPlay = Button(context).apply {
                text = "Escuchar"
                isAllCaps = false
                textSize = 10.5f
                setTextColor(UiTheme.accentBlue)
                background = UiTheme.crearFondoGlass(14f, Color.parseColor("#4D38BDF8"))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 72)
                setPadding(18, 0, 18, 0)
            }
            btnPlay.setOnClickListener {
                reproducirPreviewAudio(context, mkvFile, idx, scope, mediaPlayerRef) { estado, activo ->
                    btnPlay.text = estado
                    btnPlay.setTextColor(if (activo) UiTheme.accentTeal else UiTheme.accentBlue)
                }
            }
            fila.addView(cb)
            fila.addView(col)
            fila.addView(btnPlay)
            lista.addView(fila)
        }

        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)
        dialog.setOnDismissListener {
            mediaPlayerRef[0]?.release()
            mediaPlayerRef[0] = null
        }

        val pie = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        pie.addView(Button(context).apply {
            text = "Omitir archivo"
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.parseColor("#F87171"))
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#40F87171"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 82).apply { marginEnd = 10 }
            setPadding(22, 0, 22, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(null) }
        })
        pie.addView(Button(context).apply {
            text = "Confirmar"
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 82)
            setPadding(26, 0, 26, 0)
            setOnClickListener {
                val res = if (seleccionados.isNotEmpty()) seleccionados.sorted() else listOf(candidatos.first().first)
                dialog.dismiss()
                deferred.complete(res)
            }
        })
        card.addView(pie)
        dialog.show()
        animarEntrada(card)
        deferred.await()
    }

    /**
     * Cartel con blur para diferenciar subtítulos ambiguos (conteo de líneas + frases reales + ver completo).
     */
    suspend fun pedirSubAmbiguo(
        context: Context,
        mkvFile: File,
        candidatos: List<Triple<Int, MkvInspector.MkvTrack, MkvEditor.SubPreview>>
    ): Map<Int, AccionSub>? = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<SubDecisionMap?>()
        val decisiones = mutableMapOf<Int, AccionSub>()
        candidatos.forEach { (idx, _, _) -> decisiones[idx] = AccionSub.DESCARTAR }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(38, 34, 38, 28)
        }
        card.addView(TextView(context).apply {
            text = "Identificar subtítulos"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#C084FC"))
            setPadding(0, 0, 0, 6)
        })
        card.addView(TextView(context).apply {
            text = "${mkvFile.name}\nEl que tiene menos líneas suele ser el [Forzada] (carteles/letreros)."
            textSize = 11.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 14)
        })

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                560
            ).apply { bottomMargin = 14 }
        }
        val lista = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(lista)
        card.addView(scroll)

        candidatos.forEach { (idx, track, preview) ->
            val box = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = UiTheme.crearCardOpaca(16f, "#FF111827", "#40A78BFA")
                setPadding(18, 14, 18, 14)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
            }
            val topSub = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            topSub.addView(TextView(context).apply {
                text = "Sub ${idx + 1} · ${MkvInspector.nombreCodec(track.codecId)} · ${preview.totalLineas} líneas"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            topSub.addView(Button(context).apply {
                text = "Ver todo"
                isAllCaps = false
                textSize = 10f
                setTextColor(Color.parseColor("#C084FC"))
                background = UiTheme.crearFondoGlass(12f, Color.parseColor("#33A78BFA"))
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 58)
                setPadding(14, 0, 14, 0)
                setOnClickListener {
                    mostrarSubCompleto(context, "Sub ${idx + 1} · ${MkvInspector.nombreIdioma(track.idioma)}", preview)
                }
            })
            box.addView(topSub)

            if (!track.nombre.isNullOrBlank()) {
                box.addView(TextView(context).apply {
                    text = "Título actual: ${track.nombre}"
                    textSize = 10.2f
                    setTextColor(Color.parseColor("#C084FC"))
                })
            }
            box.addView(TextView(context).apply {
                text = preview.muestras.joinToString("\n").ifBlank { "(sin texto)" }
                textSize = 10f
                typeface = Typeface.MONOSPACE
                setTextColor(UiTheme.textSecondary)
                setPadding(0, 6, 0, 10)
            })

            val rg = RadioGroup(context).apply { orientation = RadioGroup.HORIZONTAL }
            val rbForz = RadioButton(context).apply {
                id = View.generateViewId()
                text = "Forzada"
                textSize = 10.5f
                setTextColor(Color.parseColor("#FBBF24"))
                buttonTintList = ColorStateList.valueOf(Color.parseColor("#FBBF24"))
            }
            val rbNorm = RadioButton(context).apply {
                id = View.generateViewId()
                text = "Normal"
                textSize = 10.5f
                setTextColor(UiTheme.accentTeal)
                buttonTintList = ColorStateList.valueOf(UiTheme.accentTeal)
            }
            val rbDel = RadioButton(context).apply {
                id = View.generateViewId()
                text = "Borrar"
                textSize = 10f
                setTextColor(Color.parseColor("#F87171"))
                buttonTintList = ColorStateList.valueOf(Color.parseColor("#F87171"))
            }
            rg.addView(rbForz)
            rg.addView(rbNorm)
            rg.addView(rbDel)
            rg.check(rbDel.id)
            rg.setOnCheckedChangeListener { _, checkedId ->
                decisiones[idx] = when (checkedId) {
                    rbForz.id -> AccionSub.FORZADA
                    rbNorm.id -> AccionSub.NORMAL
                    else -> AccionSub.DESCARTAR
                }
            }
            box.addView(rg)
            lista.addView(box)
        }

        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val pie = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        pie.addView(Button(context).apply {
            text = "Omitir"
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.parseColor("#F87171"))
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#40F87171"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 82).apply { marginEnd = 10 }
            setPadding(22, 0, 22, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(null) }
        })
        pie.addView(Button(context).apply {
            text = "Aplicar"
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 82)
            setPadding(26, 0, 26, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(decisiones) }
        })
        card.addView(pie)
        dialog.show()
        animarEntrada(card)
        deferred.await()
    }

    /**
     * Editor Manual MKV rediseñado: más limpio, animado, audio preview en min 17:00
     * y botón de subtítulos que abre el cartel aparte con blur mostrando todas las líneas.
     */
    suspend fun editarMkvManual(
        context: Context,
        info: MkvInspector.MkvInfo,
        tituloVideoSugerido: String
    ): List<MkvEditor.TrackEditConfig>? = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<List<MkvEditor.TrackEditConfig>?>()
        val mediaPlayerRef = arrayOfNulls<MediaPlayer>(1)
        val scope = CoroutineScope(Dispatchers.Main)

        data class FilaEstado(
            val tipo: Int,
            val relIdx: Int,
            val track: MkvInspector.MkvTrack,
            val cbMantener: CheckBox,
            val etTitulo: EditText,
            val cbDef: CheckBox,
            val cbForz: CheckBox
        )

        val estados = mutableListOf<FilaEstado>()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(36, 32, 36, 26)
        }
        card.addView(TextView(context).apply {
            text = "Editor manual MKV"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentBlue)
            setPadding(0, 0, 0, 4)
        })
        card.addView(TextView(context).apply {
            text = info.file.name
            textSize = 11.2f
            setTextColor(UiTheme.textSecondary)
            setSingleLine(true)
            setPadding(0, 0, 0, 12)
        })

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                780
            ).apply { bottomMargin = 16 }
        }
        val lista = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(lista)
        card.addView(scroll)

        fun agregarSeccion(titulo: String, colorHex: String, tracks: List<MkvInspector.MkvTrack>, tipo: Int) {
            if (tracks.isEmpty()) return
            lista.addView(TextView(context).apply {
                text = titulo
                textSize = 10f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor(colorHex))
                letterSpacing = 0.14f
                setPadding(4, 12, 0, 8)
            })
            tracks.forEachIndexed { i, t ->
                val box = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    background = UiTheme.crearCardOpaca(18f, "#FF0F1826", "#44${colorHex.removePrefix("#")}")
                    setPadding(18, 14, 18, 14)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 12 }
                }

                val top = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val cbMant = CheckBox(context).apply {
                    isChecked = true
                    buttonTintList = ColorStateList.valueOf(Color.parseColor(colorHex))
                }
                val desc = when (tipo) {
                    1 -> "Video ${i + 1} · ${MkvInspector.nombreCodec(t.codecId)} ${t.width}×${t.height}"
                    2 -> "Audio ${i + 1} · ${MkvInspector.nombreIdioma(t.idioma)} · ${MkvInspector.nombreCodec(t.codecId)}"
                    else -> "Sub ${i + 1} · ${MkvInspector.nombreIdioma(t.idioma)} · ${MkvInspector.nombreCodec(t.codecId)}"
                }
                top.addView(cbMant)
                top.addView(TextView(context).apply {
                    text = desc
                    textSize = 11.8f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(UiTheme.textPrimary)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                if (tipo == 2) {
                    val btnPlay = Button(context).apply {
                        text = "Escuchar"
                        isAllCaps = false
                        textSize = 10.2f
                        setTextColor(UiTheme.accentBlue)
                        background = UiTheme.crearFondoGlass(14f, Color.parseColor("#4D38BDF8"))
                        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 66)
                        setPadding(18, 0, 18, 0)
                    }
                    btnPlay.setOnClickListener {
                        reproducirPreviewAudio(context, info.file, i, scope, mediaPlayerRef) { estado, activo ->
                            btnPlay.text = estado
                            btnPlay.setTextColor(if (activo) UiTheme.accentTeal else UiTheme.accentBlue)
                        }
                    }
                    top.addView(btnPlay)
                }
                box.addView(top)

                val sugerido = when {
                    tipo == 1 -> tituloVideoSugerido
                    tipo == 2 && MkvEditor.esEspanol(t.idioma) -> "Español Latino"
                    tipo == 17 && MkvEditor.esEspanol(t.idioma) && MkvEditor.pareceForzado(t) -> "Español Latino [Forzada]"
                    tipo == 17 && MkvEditor.esEspanol(t.idioma) -> "Español Latino"
                    else -> t.nombre ?: ""
                }
                val et = EditText(context).apply {
                    hint = "Título interno"
                    setText(sugerido)
                    textSize = 11.8f
                    setTextColor(UiTheme.textPrimary)
                    setHintTextColor(UiTheme.textSecondary)
                    background = UiTheme.crearFondoInput(12f)
                    setPadding(18, 12, 18, 12)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { topMargin = 8; bottomMargin = 8 }
                }
                box.addView(et)

                val flagsRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val cbDef = CheckBox(context).apply {
                    text = "DEF"
                    textSize = 10.5f
                    isChecked = t.isDefault
                    setTextColor(UiTheme.accentBlue)
                    buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
                }
                val cbForz = CheckBox(context).apply {
                    text = "FORZ"
                    textSize = 10.5f
                    isChecked = t.isForced
                    setTextColor(Color.parseColor("#FBBF24"))
                    buttonTintList = ColorStateList.valueOf(Color.parseColor("#FBBF24"))
                }
                flagsRow.addView(cbDef)
                flagsRow.addView(cbForz)

                if (tipo == 17) {
                    val btnVer = Button(context).apply {
                        text = "Ver líneas"
                        isAllCaps = false
                        textSize = 10.2f
                        setTextColor(Color.parseColor("#C084FC"))
                        background = UiTheme.crearFondoGlass(12f, Color.parseColor("#44A78BFA"))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            62
                        ).apply { marginStart = 14 }
                        setPadding(18, 0, 18, 0)
                    }
                    btnVer.setOnClickListener {
                        btnVer.text = "Leyendo..."
                        scope.launch(Dispatchers.IO) {
                            val prev = MkvEditor.extraerPreviewSubtitulo(context, info.file, i)
                            withContext(Dispatchers.Main) {
                                btnVer.text = "Ver líneas (${prev.totalLineas})"
                                mostrarSubCompleto(
                                    context,
                                    "Sub ${i + 1} · ${MkvInspector.nombreIdioma(t.idioma)}",
                                    prev
                                )
                            }
                        }
                    }
                    flagsRow.addView(btnVer)
                }

                box.addView(flagsRow)
                lista.addView(box)
                estados.add(FilaEstado(tipo, i, t, cbMant, et, cbDef, cbForz))
            }
        }

        agregarSeccion("VIDEO", "#38BDF8", info.videos, 1)
        agregarSeccion("AUDIOS", "#2DD4BF", info.audios, 2)
        agregarSeccion("SUBTÍTULOS", "#A78BFA", info.subs, 17)

        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)
        dialog.setOnDismissListener {
            mediaPlayerRef[0]?.release()
            mediaPlayerRef[0] = null
        }

        val pie = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        pie.addView(Button(context).apply {
            text = "Omitir"
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.parseColor("#F87171"))
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#40F87171"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 82).apply { marginEnd = 10 }
            setPadding(22, 0, 22, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(null) }
        })
        pie.addView(Button(context).apply {
            text = "Aplicar cambios"
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 82)
            setPadding(24, 0, 24, 0)
            setOnClickListener {
                val res = estados.map { e ->
                    MkvEditor.TrackEditConfig(
                        tipo = e.tipo,
                        streamIndexRelativo = e.relIdx,
                        mantener = e.cbMantener.isChecked,
                        nuevoTitulo = e.etTitulo.text.toString().trim(),
                        isDefault = e.cbDef.isChecked,
                        isForced = e.cbForz.isChecked,
                        original = e.track
                    )
                }
                dialog.dismiss()
                deferred.complete(res)
            }
        })
        card.addView(pie)
        dialog.show()
        animarEntrada(card)
        deferred.await()
    }
}
