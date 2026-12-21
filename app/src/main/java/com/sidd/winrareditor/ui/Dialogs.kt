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
import com.sidd.winrareditor.utils.ArchiveExtractor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class RespuestaPassword {
    data class Extraer(val password: String, val aplicarATodos: Boolean) : RespuestaPassword()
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

        val tvTitulo = TextView(context).apply {
            text = if (soloCarpetas) "▤ Elegir carpeta de destino" else "▤ Explorador de comprimidos"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        }

        val tvContador = TextView(context).apply {
            textSize = 11f
            setTextColor(UiTheme.accentTeal)
            setPadding(0, 4, 0, 10)
        }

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

        val filaNav = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 12)
        }

        val btnSubir = Button(context).apply {
            text = "← Subir"
            isAllCaps = false
            textSize = 12f
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearCardOpaca(16f, "#FF162032", "#4D94A3B8")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78).apply {
                marginEnd = 10
            }
            setPadding(24, 0, 24, 0)
        }

        val btnNuevaCarpeta = Button(context).apply {
            text = "＋ Nueva carpeta"
            isAllCaps = false
            textSize = 12f
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearCardOpaca(16f, "#FF0F292B", "#4D2DD4BF")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78)
            setPadding(24, 0, 24, 0)
            visibility = if (soloCarpetas) View.VISIBLE else View.GONE
        }

        filaNav.addView(btnSubir)
        filaNav.addView(btnNuevaCarpeta)

        val listaContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val scrollExp = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 660
            ).apply { bottomMargin = 18 }
            addView(listaContainer)
        }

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
                "▤ ${carpetas.size} subcarpeta(s)"
            } else {
                "▤ ${carpetas.size} carpeta(s)  ·  ◇ ${archivos.size} comprimido(s)"
            }

            for (c in carpetas) {
                val filaDir = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.crearCardOpaca(16f, "#FF111827", "#2694A3B8")
                    setPadding(22, 18, 22, 18)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 8 }
                    setOnClickListener {
                        dirActual = c
                        renderizarDir()
                    }
                }
                filaDir.addView(TextView(context).apply {
                    text = "▤"
                    textSize = 15f
                    setTextColor(UiTheme.accentBlue)
                    setPadding(0, 0, 18, 0)
                })
                filaDir.addView(TextView(context).apply {
                    text = c.name
                    textSize = 13.5f
                    setTextColor(UiTheme.textPrimary)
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
                val info = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener { cb.isChecked = !cb.isChecked }
                }
                info.addView(TextView(context).apply {
                    text = "◇  ${a.name}"
                    textSize = 12.5f
                    setTextColor(UiTheme.textPrimary)
                    setSingleLine(true)
                })
                info.addView(TextView(context).apply {
                    text = "${a.extension.uppercase()}  ·  ${ArchiveExtractor.formatearTamano(a.length())}"
                    textSize = 10.5f
                    setTextColor(UiTheme.accentTeal)
                    setPadding(34, 2, 0, 0)
                })
                fila.addView(cb)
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
            text = if (soloCarpetas) "✓ Usar esta carpeta" else "✓ Agregar"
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

        card.addView(tvTitulo)
        card.addView(tvContador)
        card.addView(tvRutaExp)
        card.addView(filaNav)
        card.addView(scrollExp)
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
        card.addView(TextView(context).apply {
            text = "＋ Nueva carpeta"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            setPadding(0, 0, 0, 18)
        })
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
            text = "＋ Crear"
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
            text = "∗ Carpetas guardadas"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            setPadding(0, 0, 0, 18)
        })

        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val listaLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (r in rutas) {
            listaLayout.addView(TextView(context).apply {
                text = "▤  $r"
                textSize = 12.5f
                setTextColor(UiTheme.accentTeal)
                background = UiTheme.crearCardOpaca(16f, "#FF111827", "#2694A3B8")
                setPadding(22, 18, 22, 18)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
                setOnClickListener {
                    onSeleccionar(r)
                    dialog.dismiss()
                }
            })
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

    suspend fun pedirPasswordDialog(
        context: Context,
        nombreArchivo: String,
        mostrarAplicarTodos: Boolean
    ): RespuestaPassword = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<RespuestaPassword>()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(46, 40, 46, 34)
        }
        card.addView(TextView(context).apply {
            text = "Archivo protegido"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        card.addView(TextView(context).apply {
            text = "Ingrese la contraseña para:\n◇ $nombreArchivo"
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 8, 0, 22)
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
            ).apply { bottomMargin = 14 }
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
            visibility = if (mostrarAplicarTodos) View.VISIBLE else View.GONE
            setPadding(0, 4, 0, 14)
        }

        val dialog = AlertDialog.Builder(context)
            .setView(card)
            .setCancelable(false)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val fila = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, 14, 0, 0)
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
                        aplicarATodos = mostrarAplicarTodos && cbTodos.isChecked
                    )
                )
            }
        })

        card.addView(input)
        card.addView(cbVer)
        card.addView(cbTodos)
        card.addView(fila)

        dialog.show()
        deferred.await()
    }
}
