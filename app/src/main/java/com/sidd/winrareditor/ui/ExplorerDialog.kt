package com.sidd.winrareditor.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.sidd.winrareditor.R
import com.sidd.winrareditor.utils.ArchiveExtractor
import java.io.File

enum class ModoExplorador {
    COMPRIMIDOS,
    PARTES,
    VIDEOS
}

object ExplorerDialog {

    val extsVideos = setOf("mkv")

    fun coincideConModo(archivo: File, modo: ModoExplorador): Boolean {
        val nombre = archivo.name.lowercase()
        val ext = archivo.extension.lowercase()
        return when (modo) {
            ModoExplorador.COMPRIMIDOS -> ext in ArchiveExtractor.extsComprimidos
            ModoExplorador.VIDEOS -> ext in extsVideos
            ModoExplorador.PARTES -> {
                ext in ArchiveExtractor.extsComprimidos ||
                    nombre.contains(".part.") ||
                    Regex("""\.(part\d+\.rar|\d{3}|r\d{2})$""").containsMatchIn(nombre)
            }
        }
    }

    /**
     * Detecta automáticamente almacenamiento interno + cualquier USB / SD montado en /storage/.
     */
    fun obtenerAlmacenamientos(): List<Pair<String, File>> {
        val resultado = mutableListOf<Pair<String, File>>()
        val interno = File("/storage/emulated/0")
        if (interno.exists() && interno.canRead()) {
            resultado.add("Interno" to interno)
        }
        val storageDir = File("/storage")
        storageDir.listFiles()?.sortedBy { it.name.lowercase() }?.forEach { dir ->
            val name = dir.name
            if (dir.isDirectory && name != "emulated" && name != "self" && dir.canRead()) {
                resultado.add("USB ($name)" to dir)
            }
        }
        return resultado.ifEmpty { listOf("Interno" to File("/sdcard")) }
    }

    fun abrirExplorador(
        context: Context,
        carpetaInicial: File,
        soloCarpetas: Boolean,
        modo: ModoExplorador = ModoExplorador.COMPRIMIDOS,
        onConfirmar: (dirActual: File, seleccionados: List<File>) -> Unit
    ) {
        val inicio = File(ArchiveExtractor.normalizarRuta(carpetaInicial.absolutePath))
        var dirActual = if (inicio.exists() && inicio.isDirectory) inicio else File("/sdcard")
        val marcados = mutableSetOf<File>()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog(28f)
            setPadding(36, 34, 36, 30)
        }

        val filaEncabezado = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 12)
        }
        val tvTitulo = TextView(context).apply {
            text = when {
                soloCarpetas -> "Elegir carpeta de destino"
                modo == ModoExplorador.VIDEOS -> "Explorador de MKV"
                modo == ModoExplorador.PARTES -> "Explorador de partes y archivos"
                else -> "Explorador de comprimidos"
            }
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tvContador = TextView(context).apply {
            textSize = 10.5f
            setTextColor(UiTheme.accentTeal)
            gravity = Gravity.END
        }
        filaEncabezado.addView(tvTitulo)
        filaEncabezado.addView(tvContador)
        card.addView(filaEncabezado)

        // Barra automática de almacenamientos (solo muestra USB/SD si está conectado)
        val filaAlmacenamientos = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 10)
        }
        val scrollAlmac = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 4 }
            addView(filaAlmacenamientos)
        }
        card.addView(scrollAlmac)

        val tvRutaExp = TextView(context).apply {
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(UiTheme.accentBlue)
            background = UiTheme.crearCardOpaca(14f, "#FF0F172A", "#3338BDF8")
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        card.addView(tvRutaExp)

        val filaNav = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 12)
        }
        val btnSubir = Button(context).apply {
            text = "Subir"
            isAllCaps = false
            textSize = 12f
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearCardOpaca(14f, "#FF162032", "#4D94A3B8")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78).apply { marginEnd = 10 }
            setPadding(20, 0, 24, 0)
            UiTheme.aplicarIcono(context, this, R.drawable.ic_arrow_back_minimal, sizeDp = 16, paddingDp = 6)
        }
        val btnNuevaCarpeta = Button(context).apply {
            text = "Nueva carpeta"
            isAllCaps = false
            textSize = 12f
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearCardOpaca(14f, "#FF0F292B", "#4D2DD4BF")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78)
            setPadding(20, 0, 24, 0)
            visibility = if (soloCarpetas) View.VISIBLE else View.GONE
            UiTheme.aplicarIcono(context, this, R.drawable.ic_folder_add_minimal, sizeDp = 17, paddingDp = 6)
        }
        filaNav.addView(btnSubir)
        filaNav.addView(btnNuevaCarpeta)
        card.addView(filaNav)

        val listaContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        card.addView(ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 660).apply { bottomMargin = 18 }
            addView(listaContainer)
        })

        lateinit var renderizarDir: () -> Unit

        fun renderizarAlmacenamientos() {
            filaAlmacenamientos.removeAllViews()
            val vols = obtenerAlmacenamientos()
            scrollAlmac.visibility = if (vols.size > 1) View.VISIBLE else View.GONE
            val rutaNormActual = ArchiveExtractor.normalizarRuta(dirActual.absolutePath)
            vols.forEach { (etiqueta, dir) ->
                val rutaVol = ArchiveExtractor.normalizarRuta(dir.absolutePath)
                val activo = rutaNormActual.startsWith(rutaVol, ignoreCase = true)
                filaAlmacenamientos.addView(Button(context).apply {
                    text = etiqueta
                    isAllCaps = false
                    textSize = 11f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(if (activo) UiTheme.accentTeal else UiTheme.textSecondary)
                    background = UiTheme.crearCardOpaca(
                        12f,
                        if (activo) "#FF0F292B" else "#FF111827",
                        if (activo) "#802DD4BF" else "#3394A3B8"
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        66
                    ).apply { marginEnd = 8 }
                    setPadding(22, 0, 22, 0)
                    setOnClickListener {
                        dirActual = dir
                        renderizarDir()
                    }
                })
            }
        }

        renderizarDir = {
            renderizarAlmacenamientos()
            val rutaLimpia = ArchiveExtractor.normalizarRuta(dirActual.absolutePath)
            tvRutaExp.text = "▸ $rutaLimpia"
            listaContainer.removeAllViews()

            val elementos = dirActual.listFiles() ?: emptyArray()
            val carpetas = elementos.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
            val archivos = if (soloCarpetas) emptyList() else {
                elementos.filter { it.isFile && coincideConModo(it, modo) }
                    .sortedBy { it.name.lowercase() }
            }

            tvContador.text = when {
                soloCarpetas -> "${carpetas.size} subcarpetas"
                modo == ModoExplorador.VIDEOS -> "${carpetas.size} carpetas · ${archivos.size} MKV"
                modo == ModoExplorador.PARTES -> "${carpetas.size} carpetas · ${archivos.size} partes/archivos"
                else -> "${carpetas.size} carpetas · ${archivos.size} comprimidos"
            }

            for (c in carpetas) {
                val filaDir = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.crearCardOpaca(14f, "#FF111827", "#2694A3B8")
                    setPadding(18, 14, 18, 14)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
                    setOnClickListener { dirActual = c; renderizarDir() }
                }
                if (!soloCarpetas) {
                    filaDir.addView(CheckBox(context).apply {
                        isEnabled = false
                        buttonTintList = ColorStateList.valueOf(Color.parseColor("#3394A3B8"))
                    })
                }
                filaDir.addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_folder_minimal)
                    layoutParams = LinearLayout.LayoutParams(54, 54).apply { marginEnd = 16 }
                })
                filaDir.addView(TextView(context).apply {
                    text = c.name
                    textSize = 13f
                    setTextColor(UiTheme.textPrimary)
                    typeface = Typeface.DEFAULT_BOLD
                    setSingleLine(true)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                filaDir.addView(TextView(context).apply {
                    text = "›"
                    textSize = 18f
                    setTextColor(UiTheme.accentBlue)
                    setPadding(12, 0, 0, 0)
                })
                listaContainer.addView(filaDir)
            }

            for (a in archivos) {
                val fila = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.crearCardOpaca(14f, "#FF0E1D24", "#402DD4BF")
                    setPadding(14, 12, 18, 12)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
                }
                val cb = CheckBox(context).apply {
                    isChecked = marcados.contains(a)
                    buttonTintList = ColorStateList.valueOf(UiTheme.accentTeal)
                    setOnCheckedChangeListener { _, checked -> if (checked) marcados.add(a) else marcados.remove(a) }
                }
                fila.addView(cb)
                fila.addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_archive_minimal)
                    layoutParams = LinearLayout.LayoutParams(54, 54).apply { marginEnd = 16 }
                    setOnClickListener { cb.isChecked = !cb.isChecked }
                })
                val info = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener { cb.isChecked = !cb.isChecked }
                }
                info.addView(TextView(context).apply {
                    text = a.name
                    textSize = 12.5f
                    setTextColor(UiTheme.textPrimary)
                    typeface = Typeface.DEFAULT_BOLD
                    setSingleLine(true)
                })
                info.addView(TextView(context).apply {
                    text = "${a.extension.uppercase()} · ${ArchiveExtractor.formatearTamano(a.length())}"
                    textSize = 10.5f
                    setTextColor(UiTheme.accentTeal)
                    setPadding(0, 2, 0, 0)
                })
                fila.addView(info)
                listaContainer.addView(fila)
            }

            if (carpetas.isEmpty() && archivos.isEmpty()) {
                listaContainer.addView(TextView(context).apply {
                    text = when {
                        soloCarpetas -> "No hay subcarpetas aquí.\nPuedes crear una o tocar 'Usar esta carpeta'."
                        modo == ModoExplorador.VIDEOS -> "No hay archivos MKV en esta carpeta."
                        modo == ModoExplorador.PARTES -> "No hay partes ni archivos compatibles en esta carpeta."
                        else -> "No hay archivos comprimidos en esta carpeta."
                    }
                    textSize = 12f
                    setTextColor(UiTheme.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(16, 48, 16, 48)
                })
            }
        }

        btnSubir.setOnClickListener {
            val parent = dirActual.parentFile
            if (parent != null && parent.canRead()) { dirActual = parent; renderizarDir() }
        }
        btnNuevaCarpeta.setOnClickListener {
            mostrarNuevaCarpeta(context, dirActual) { nueva -> dirActual = nueva; renderizarDir() }
        }

        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val filaPie = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        filaPie.addView(Button(context).apply {
            text = "Cerrar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearCardOpaca(14f, "#FF162032", "#3394A3B8")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90).apply { marginEnd = 10 }
            setPadding(26, 0, 26, 0)
            setOnClickListener { dialog.dismiss() }
        })
        filaPie.addView(Button(context).apply {
            text = if (soloCarpetas) "Usar esta carpeta" else "Agregar seleccionados"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(14f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90)
            setPadding(28, 0, 28, 0)
            setOnClickListener { onConfirmar(dirActual, marcados.toList()); dialog.dismiss() }
        })
        card.addView(filaPie)
        renderizarDir()
        dialog.show()
    }

    fun mostrarNuevaCarpeta(context: Context, dirActual: File, onCreada: (File) -> Unit) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog(28f)
            setPadding(44, 38, 44, 32)
        }
        val filaTitulo = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 18)
        }
        filaTitulo.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_folder_add_minimal)
            layoutParams = LinearLayout.LayoutParams(48, 48).apply { marginEnd = 12 }
        })
        filaTitulo.addView(TextView(context).apply {
            text = "Nueva carpeta"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        card.addView(filaTitulo)

        val etNom = EditText(context).apply {
            hint = "Nombre de carpeta"
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 13.5f
            background = UiTheme.crearFondoInput(14f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 22 }
        }
        card.addView(etNom)

        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val fila = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        fila.addView(Button(context).apply {
            text = "Cancelar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(14f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86).apply { marginEnd = 10 }
            setPadding(24, 0, 24, 0)
            setOnClickListener { dialog.dismiss() }
        })
        fila.addView(Button(context).apply {
            text = "Crear"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(14f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(28, 0, 28, 0)
            setOnClickListener {
                val nombre = etNom.text.toString().trim()
                if (nombre.isNotEmpty()) {
                    val nueva = File(dirActual, nombre)
                    if (nueva.mkdirs() || nueva.exists()) onCreada(nueva)
                }
                dialog.dismiss()
            }
        })
        card.addView(fila)
        dialog.show()
    }

    fun mostrarHistorialDestinos(
        context: Context,
        rutas: List<String>,
        onSeleccionar: (String) -> Unit
    ) {
        val rutasValidas = ArchiveExtractor.filtrarRutasExistentes(rutas)
        if (rutasValidas.isEmpty()) {
            UiTheme.mostrarAlertaFlotante(context, "No hay carpetas guardadas", "warn")
            return
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog(28f)
            setPadding(36, 34, 36, 28)
        }
        card.addView(TextView(context).apply {
            text = "Carpetas guardadas"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            setPadding(0, 0, 0, 18)
            UiTheme.aplicarIcono(context, this, R.drawable.ic_bookmark_minimal, sizeDp = 19, paddingDp = 8)
        })

        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val listaLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (r in rutasValidas) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.crearCardOpaca(14f, "#FF111827", "#2694A3B8")
                setPadding(20, 16, 20, 16)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 10 }
                setOnClickListener { onSeleccionar(r); dialog.dismiss() }
            }
            item.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_folder_minimal)
                layoutParams = LinearLayout.LayoutParams(44, 44).apply { marginEnd = 14 }
            })
            item.addView(TextView(context).apply {
                text = r
                textSize = 12.5f
                setTextColor(UiTheme.accentTeal)
                setSingleLine(true)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            listaLayout.addView(item)
        }

        card.addView(ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 14 }
            addView(listaLayout)
        })

        val filaPie = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        filaPie.addView(Button(context).apply {
            text = "Cerrar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(14f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(28, 0, 28, 0)
            setOnClickListener { dialog.dismiss() }
        })
        card.addView(filaPie)
        dialog.show()
    }
}
