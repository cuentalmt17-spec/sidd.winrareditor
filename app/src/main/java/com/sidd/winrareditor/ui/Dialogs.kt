package com.sidd.winrareditor.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.sidd.winrareditor.R
import com.sidd.winrareditor.utils.ArchiveExtractor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class RespuestaPassword {
    data class Extraer(
        val password: String,
        val aplicarATodos: Boolean,
        val nombreBase: String,
        val eliminarAlExtraer: Boolean
    ) : RespuestaPassword()
    object Omitir : RespuestaPassword()
    object Cancelar : RespuestaPassword()
}

object Dialogs {

    fun abrirExplorador(
        context: Context,
        carpetaInicial: File,
        soloCarpetas: Boolean,
        onConfirmar: (dirActual: File, seleccionados: List<File>) -> Unit
    ) {
        val inicio = File(ArchiveExtractor.normalizarRuta(carpetaInicial.absolutePath))
        var dirActual = if (inicio.exists() && inicio.isDirectory) inicio else File("/sdcard")
        val marcados = mutableSetOf<File>()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(36, 34, 36, 30)
        }

        val filaEncabezado = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 12)
        }

        val tvTitulo = TextView(context).apply {
            text = if (soloCarpetas) "Elegir carpeta de destino" else "Explorador de comprimidos"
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
            background = UiTheme.crearCardOpaca(16f, "#FF162032", "#4D94A3B8")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78).apply {
                marginEnd = 10
            }
            setPadding(20, 0, 24, 0)
            UiTheme.aplicarIcono(context, this, R.drawable.ic_arrow_back_minimal, sizeDp = 16, paddingDp = 6)
        }

        val btnNuevaCarpeta = Button(context).apply {
            text = "Nueva carpeta"
            isAllCaps = false
            textSize = 12f
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearCardOpaca(16f, "#FF0F292B", "#4D2DD4BF")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78)
            setPadding(20, 0, 24, 0)
            visibility = if (soloCarpetas) View.VISIBLE else View.GONE
            UiTheme.aplicarIcono(context, this, R.drawable.ic_folder_add_minimal, sizeDp = 17, paddingDp = 6)
        }

        filaNav.addView(btnSubir)
        filaNav.addView(btnNuevaCarpeta)
        card.addView(filaNav)

        val listaContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val scrollExp = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 660
            ).apply { bottomMargin = 18 }
            addView(listaContainer)
        }
        card.addView(scrollExp)

        fun renderizarDir() {
            val rutaLimpia = ArchiveExtractor.normalizarRuta(dirActual.absolutePath)
            tvRutaExp.text = "▸ $rutaLimpia"
            listaContainer.removeAllViews()

            val elementos = dirActual.listFiles() ?: emptyArray()
            val carpetas = elementos.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
            val archivos = if (soloCarpetas) emptyList() else {
                elementos.filter { it.isFile && it.extension.lowercase() in ArchiveExtractor.extsComprimidos }
                    .sortedBy { it.name.lowercase() }
            }

            tvContador.text = if (soloCarpetas) {
                "${carpetas.size} subcarpetas"
            } else {
                "${carpetas.size} carpetas · ${archivos.size} comprimidos"
            }

            for (c in carpetas) {
                val filaDir = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.crearCardOpaca(16f, "#FF111827", "#2694A3B8")
                    setPadding(18, 14, 18, 14)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 8 }
                    setOnClickListener {
                        dirActual = c
                        renderizarDir()
                    }
                }

                val checkFalso = CheckBox(context).apply {
                    visibility = if (soloCarpetas) View.GONE else View.VISIBLE
                    isEnabled = false
                    buttonTintList = ColorStateList.valueOf(Color.parseColor("#3394A3B8"))
                }

                val ivFolder = ImageView(context).apply {
                    setImageResource(R.drawable.ic_folder_minimal)
                    layoutParams = LinearLayout.LayoutParams(54, 54).apply { marginEnd = 16 }
                }

                val tvNombre = TextView(context).apply {
                    text = c.name
                    textSize = 13f
                    setTextColor(UiTheme.textPrimary)
                    typeface = Typeface.DEFAULT_BOLD
                    setSingleLine(true)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val tvFlecha = TextView(context).apply {
                    text = "›"
                    textSize = 18f
                    setTextColor(UiTheme.accentBlue)
                    setPadding(12, 0, 0, 0)
                }

                if (!soloCarpetas) filaDir.addView(checkFalso)
                filaDir.addView(ivFolder)
                filaDir.addView(tvNombre)
                filaDir.addView(tvFlecha)
                listaContainer.addView(filaDir)
            }

            for (a in archivos) {
                val fila = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.crearCardOpaca(16f, "#FF0E1D24", "#402DD4BF")
                    setPadding(14, 12, 18, 12)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 8 }
                }

                val cb = CheckBox(context).apply {
                    isChecked = marcados.contains(a)
                    buttonTintList = ColorStateList.valueOf(UiTheme.accentTeal)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) marcados.add(a) else marcados.remove(a)
                    }
                }

                val ivFile = ImageView(context).apply {
                    setImageResource(R.drawable.ic_archive_minimal)
                    layoutParams = LinearLayout.LayoutParams(54, 54).apply { marginEnd = 16 }
                    setOnClickListener { cb.isChecked = !cb.isChecked }
                }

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

                fila.addView(cb)
                fila.addView(ivFile)
                fila.addView(info)
                listaContainer.addView(fila)
            }

            if (carpetas.isEmpty() && archivos.isEmpty()) {
                listaContainer.addView(TextView(context).apply {
                    text = if (soloCarpetas) {
                        "No hay subcarpetas aquí.\nPuedes crear una o tocar 'Usar esta carpeta'."
                    } else {
                        "No hay archivos comprimidos en esta carpeta."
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
            if (parent != null && parent.canRead()) {
                dirActual = parent
                renderizarDir()
            }
        }

        btnNuevaCarpeta.setOnClickListener {
            mostrarNuevaCarpeta(context, dirActual) { nueva ->
                dirActual = nueva
                renderizarDir()
            }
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
            background = UiTheme.crearCardOpaca(18f, "#FF162032", "#3394A3B8")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90).apply {
                marginEnd = 10
            }
            setPadding(26, 0, 26, 0)
            setOnClickListener { dialog.dismiss() }
        })

        filaPie.addView(Button(context).apply {
            text = if (soloCarpetas) "Usar esta carpeta" else "Agregar seleccionados"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(18f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90)
            setPadding(28, 0, 28, 0)
            setOnClickListener {
                onConfirmar(dirActual, marcados.toList())
                dialog.dismiss()
            }
        })
        card.addView(filaPie)

        renderizarDir()
        dialog.show()
    }

    fun mostrarNuevaCarpeta(context: Context, dirActual: File, onCreada: (File) -> Unit) {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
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
            background = UiTheme.crearFondoInput(18f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 22 }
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
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86).apply {
                marginEnd = 10
            }
            setPadding(24, 0, 24, 0)
            setOnClickListener { dialog.dismiss() }
        })

        fila.addView(Button(context).apply {
            text = "Crear"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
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
        if (rutas.isEmpty()) {
            Toast.makeText(context, "Aún no hay carpetas guardadas.", Toast.LENGTH_SHORT).show()
            return
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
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
        for (r in rutas) {
            val item = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.crearCardOpaca(16f, "#FF111827", "#2694A3B8")
                setPadding(20, 16, 20, 16)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
                setOnClickListener {
                    onSeleccionar(r)
                    dialog.dismiss()
                }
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
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
            addView(listaLayout)
        })

        val filaPie = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        filaPie.addView(Button(context).apply {
            text = "Cerrar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(28, 0, 28, 0)
            setOnClickListener { dialog.dismiss() }
        })
        card.addView(filaPie)
        dialog.show()
    }

    suspend fun pedirOpcionesExtraccion(
        context: Context,
        totalArchivos: Int,
        nombreBaseActual: String,
        eliminarActual: Boolean
    ): RespuestaPassword = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<RespuestaPassword>()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(46, 40, 46, 34)
        }

        val filaTitulo = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 12)
        }

        filaTitulo.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_archive_minimal)
            layoutParams = LinearLayout.LayoutParams(48, 48).apply { marginEnd = 12 }
        })

        filaTitulo.addView(TextView(context).apply {
            text = if (totalArchivos > 1) "Opciones de extracción ($totalArchivos)" else "Opciones de extracción"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        card.addView(filaTitulo)

        val etRenombrar = EditText(context).apply {
            hint = "Renombrado automático (opcional, ejemplo Vinland Saga x.y.mkv)"
            setText(nombreBaseActual)
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 12f
            background = UiTheme.crearFondoInput(16f)
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 6
                bottomMargin = 12
            }
        }

        val cbEliminar = CheckBox(context).apply {
            text = if (totalArchivos > 1) {
                "Eliminar archivos comprimidos al extraer"
            } else {
                "Eliminar archivo comprimido al extraer"
            }
            isChecked = eliminarActual
            textSize = 12f
            setTextColor(UiTheme.textSecondary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            setPadding(4, 0, 0, 16)
        }

        val dialog = AlertDialog.Builder(context)
            .setView(card)
            .setCancelable(false)
            .create()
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
            setTextColor(Color.parseColor("#F87171"))
            background = UiTheme.crearFondoGlass(18f, Color.parseColor("#40F87171"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90).apply {
                marginEnd = 10
            }
            setPadding(24, 0, 24, 0)
            setOnClickListener {
                dialog.dismiss()
                deferred.complete(RespuestaPassword.Cancelar)
            }
        })
        fila.addView(Button(context).apply {
            text = "Extraer"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(18f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90)
            setPadding(30, 0, 30, 0)
            setOnClickListener {
                dialog.dismiss()
                deferred.complete(
                    RespuestaPassword.Extraer(
                        password = "",
                        aplicarATodos = false,
                        nombreBase = etRenombrar.text.toString().trim(),
                        eliminarAlExtraer = cbEliminar.isChecked
                    )
                )
            }
        })

        card.addView(etRenombrar)
        card.addView(cbEliminar)
        card.addView(fila)

        dialog.show()
        deferred.await()
    }

    suspend fun pedirPasswordDialog(
        context: Context,
        nombreArchivo: String,
        totalArchivos: Int,
        nombreBaseActual: String,
        eliminarActual: Boolean
    ): RespuestaPassword = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<RespuestaPassword>()
        val mostrarTodos = totalArchivos > 1

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(46, 40, 46, 34)
        }

        val filaTitulo = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        filaTitulo.addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_lock_minimal)
            layoutParams = LinearLayout.LayoutParams(48, 48).apply { marginEnd = 12 }
        })

        filaTitulo.addView(TextView(context).apply {
            text = "Archivo protegido"
            textSize = 17.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        card.addView(filaTitulo)

        card.addView(TextView(context).apply {
            text = "Ingrese la contraseña para:\n$nombreArchivo"
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 8, 0, 20)
        })

        val input = EditText(context).apply {
            hint = "Contraseña"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 14f
            background = UiTheme.crearFondoInput(18f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }

        val cbVer = CheckBox(context).apply {
            text = "Ver contraseña"
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentTeal)
            setOnCheckedChangeListener { _, isChecked ->
                val pos = input.selectionEnd
                input.inputType = if (isChecked) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                input.setSelection(pos.coerceAtLeast(0))
            }
        }

        val cbTodos = CheckBox(context).apply {
            text = "Aplicar contraseña para todos"
            textSize = 12.5f
            setTextColor(UiTheme.textPrimary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            visibility = if (mostrarTodos) View.VISIBLE else View.GONE
            setPadding(0, 4, 0, 8)
        }

        val separador = View(context).apply {
            setBackgroundColor(Color.parseColor("#2694A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                topMargin = 14
                bottomMargin = 14
            }
        }

        val etRenombrar = EditText(context).apply {
            hint = "Renombrado automático (opcional, ejemplo Vinland Saga x.y.mkv)"
            setText(nombreBaseActual)
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 12f
            background = UiTheme.crearFondoInput(16f)
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }

        val cbEliminar = CheckBox(context).apply {
            text = if (totalArchivos > 1) {
                "Eliminar archivos comprimidos al extraer"
            } else {
                "Eliminar archivo comprimido al extraer"
            }
            isChecked = eliminarActual
            textSize = 12f
            setTextColor(UiTheme.textSecondary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            setPadding(4, 0, 0, 12)
        }

        val dialog = AlertDialog.Builder(context)
            .setView(card)
            .setCancelable(false)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val fila = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, 10, 0, 0)
        }
        fila.addView(Button(context).apply {
            text = "Cancelar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(Color.parseColor("#F87171"))
            background = UiTheme.crearFondoGlass(18f, Color.parseColor("#40F87171"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 92).apply {
                marginEnd = 10
            }
            setPadding(24, 0, 24, 0)
            setOnClickListener {
                dialog.dismiss()
                deferred.complete(RespuestaPassword.Cancelar)
            }
        })
        fila.addView(Button(context).apply {
            text = "Omitir"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(18f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 92).apply {
                marginEnd = 10
            }
            setPadding(24, 0, 24, 0)
            setOnClickListener {
                dialog.dismiss()
                deferred.complete(RespuestaPassword.Omitir)
            }
        })
        fila.addView(Button(context).apply {
            text = "Extraer"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(18f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 92)
            setPadding(30, 0, 30, 0)
            setOnClickListener {
                dialog.dismiss()
                deferred.complete(
                    RespuestaPassword.Extraer(
                        password = input.text.toString(),
                        aplicarATodos = mostrarTodos && cbTodos.isChecked,
                        nombreBase = etRenombrar.text.toString().trim(),
                        eliminarAlExtraer = cbEliminar.isChecked
                    )
                )
            }
        })

        card.addView(input)
        card.addView(cbVer)
        card.addView(cbTodos)
        card.addView(separador)
        card.addView(etRenombrar)
        card.addView(cbEliminar)
        card.addView(fila)

        dialog.show()
        deferred.await()
    }
}
