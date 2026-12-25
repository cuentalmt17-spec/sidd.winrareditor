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
import com.sidd.winrareditor.utils.PasswordStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

sealed class RespuestaExcepcion {
    data class Reintentar(val password: String) : RespuestaExcepcion()
    object Omitir : RespuestaExcepcion()
    object Cancelar : RespuestaExcepcion()
}

data class RespuestaRenombrado(val nombre: String, val omitir: Boolean, val aplicarATodas: Boolean)

object PasswordDialogs {

    private fun construirCampoPasswordConHistorial(
        context: Context,
        cardPadre: LinearLayout,
        hintTexto: String = "Contraseña"
    ): EditText {
        val filaInput = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = UiTheme.crearFondoInput(18f)
            setPadding(22, 6, 14, 6)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }

        val input = EditText(context).apply {
            hint = hintTexto
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 14f
            background = null
            setPadding(0, 14, 8, 14)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnFlecha = TextView(context).apply {
            text = "⌄"
            textSize = 22f
            setTextColor(UiTheme.accentBlue)
            gravity = Gravity.CENTER
            setPadding(16, 4, 16, 12)
        }

        filaInput.addView(input)
        filaInput.addView(btnFlecha)
        cardPadre.addView(filaInput)

        val contenedorHistorial = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = UiTheme.crearCardOpaca(16f, "#FF0F172A", "#3394A3B8")
            setPadding(10, 10, 10, 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }

        fun refrescarHistorial() {
            contenedorHistorial.removeAllViews()
            val lista = PasswordStore.obtenerTodas(context)
            if (lista.isEmpty()) {
                contenedorHistorial.addView(TextView(context).apply {
                    text = "Sin contraseñas guardadas"
                    textSize = 11.5f
                    setTextColor(UiTheme.textSecondary)
                    gravity = Gravity.CENTER
                    setPadding(12, 16, 12, 16)
                })
                return
            }
            for (pwd in lista) {
                val fila = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = UiTheme.crearCardOpaca(12f, "#FF111827", "#2694A3B8")
                    setPadding(16, 12, 12, 12)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 6 }
                    setOnClickListener {
                        input.setText(pwd)
                        input.setSelection(pwd.length)
                        contenedorHistorial.visibility = View.GONE
                        btnFlecha.text = "⌄"
                    }
                }

                val ivKey = ImageView(context).apply {
                    setImageResource(R.drawable.ic_lock_minimal)
                    layoutParams = LinearLayout.LayoutParams(38, 38).apply { marginEnd = 14 }
                }

                val colTexto = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                colTexto.addView(TextView(context).apply {
                    text = pwd
                    textSize = 13.5f
                    typeface = Typeface.MONOSPACE
                    setTextColor(UiTheme.textPrimary)
                    setSingleLine(true)
                })
                colTexto.addView(TextView(context).apply {
                    text = "Contraseña guardada"
                    textSize = 10.5f
                    setTextColor(UiTheme.textSecondary)
                })

                val btnBorrar = ImageButton(context).apply {
                    setImageResource(android.R.drawable.ic_menu_delete)
                    setColorFilter(Color.parseColor("#94A3B8"))
                    background = null
                    layoutParams = LinearLayout.LayoutParams(72, 72)
                    setOnClickListener {
                        PasswordStore.eliminar(context, pwd)
                        refrescarHistorial()
                    }
                }

                fila.addView(ivKey)
                fila.addView(colTexto)
                fila.addView(btnBorrar)
                contenedorHistorial.addView(fila)
            }
        }

        btnFlecha.setOnClickListener {
            if (contenedorHistorial.visibility == View.VISIBLE) {
                contenedorHistorial.visibility = View.GONE
                btnFlecha.text = "⌄"
            } else {
                refrescarHistorial()
                contenedorHistorial.visibility = View.VISIBLE
                btnFlecha.text = "⌃"
            }
        }
        cardPadre.addView(contenedorHistorial)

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
        cardPadre.addView(cbVer)
        return input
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
            ).apply { topMargin = 6; bottomMargin = 12 }
        }

        val cbEliminar = CheckBox(context).apply {
            text = if (totalArchivos > 1) "Eliminar archivos comprimidos al extraer" else "Eliminar archivo comprimido al extraer"
            isChecked = eliminarActual
            textSize = 12f
            setTextColor(UiTheme.textSecondary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            setPadding(4, 0, 0, 16)
        }

        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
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
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90).apply { marginEnd = 10 }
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
            text = if (totalArchivos > 1) "Archivos protegidos ($totalArchivos)" else "Archivo protegido"
            textSize = 17.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        card.addView(filaTitulo)

        card.addView(TextView(context).apply {
            text = "Ingrese la contraseña para:\n$nombreArchivo"
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 8, 0, 16)
        })

        val input = construirCampoPasswordConHistorial(context, card)

        val cbTodos = CheckBox(context).apply {
            text = "Aplicar contraseña para todos"
            textSize = 12.5f
            setTextColor(UiTheme.textPrimary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            visibility = if (mostrarTodos) View.VISIBLE else View.GONE
            setPadding(0, 4, 0, 8)
        }
        card.addView(cbTodos)

        card.addView(View(context).apply {
            setBackgroundColor(Color.parseColor("#2694A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1).apply {
                topMargin = 14; bottomMargin = 14
            }
        })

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
        card.addView(etRenombrar)

        val cbEliminar = CheckBox(context).apply {
            text = if (totalArchivos > 1) "Eliminar archivos comprimidos al extraer" else "Eliminar archivo comprimido al extraer"
            isChecked = eliminarActual
            textSize = 12f
            setTextColor(UiTheme.textSecondary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            setPadding(4, 0, 0, 12)
        }
        card.addView(cbEliminar)

        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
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
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 92).apply { marginEnd = 10 }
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
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 92)
            setPadding(30, 0, 30, 0)
            setOnClickListener {
                val pwd = input.text.toString()
                if (pwd.isNotEmpty()) PasswordStore.guardar(context, pwd)
                dialog.dismiss()
                deferred.complete(
                    RespuestaPassword.Extraer(
                        password = pwd,
                        aplicarATodos = mostrarTodos && cbTodos.isChecked,
                        nombreBase = etRenombrar.text.toString().trim(),
                        eliminarAlExtraer = cbEliminar.isChecked
                    )
                )
            }
        })
        card.addView(fila)
        dialog.show()
        deferred.await()
    }

    suspend fun pedirExcepcionPassword(
        context: Context,
        nombreArchivo: String,
        mensajeError: String = "La contraseña no coincide para:"
    ): RespuestaExcepcion = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<RespuestaExcepcion>()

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
            text = "Contraseña requerida"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        card.addView(filaTitulo)

        card.addView(TextView(context).apply {
            text = "$mensajeError\n$nombreArchivo"
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 8, 0, 16)
        })

        val input = construirCampoPasswordConHistorial(context, card, "Ingresar contraseña")

        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val fila = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, 14, 0, 0)
        }
        fila.addView(Button(context).apply {
            text = "Cancelar"
            isAllCaps = false
            textSize = 12f
            setTextColor(Color.parseColor("#F87171"))
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#40F87171"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 88).apply { marginEnd = 8 }
            setPadding(20, 0, 20, 0)
            setOnClickListener {
                dialog.dismiss()
                deferred.complete(RespuestaExcepcion.Cancelar)
            }
        })
        fila.addView(Button(context).apply {
            text = "Omitir"
            isAllCaps = false
            textSize = 12f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 88).apply { marginEnd = 8 }
            setPadding(22, 0, 22, 0)
            setOnClickListener {
                dialog.dismiss()
                deferred.complete(RespuestaExcepcion.Omitir)
            }
        })
        fila.addView(Button(context).apply {
            text = "Extraer"
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 88)
            setPadding(26, 0, 26, 0)
            setOnClickListener {
                val pwd = input.text.toString()
                if (pwd.isNotEmpty()) PasswordStore.guardar(context, pwd)
                dialog.dismiss()
                deferred.complete(RespuestaExcepcion.Reintentar(pwd))
            }
        })
        card.addView(fila)
        dialog.show()
        deferred.await()
    }

    suspend fun pedirRenombradoVideo(
        context: Context,
        nombreArchivo: String,
        mostrarAplicarATodas: Boolean,
        mostrarPreguntaInicial: Boolean
    ): RespuestaRenombrado = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<RespuestaRenombrado>()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(46, 40, 46, 34)
        }
        card.addView(TextView(context).apply {
            text = if (mostrarPreguntaInicial) "¿Quieres renombrar este archivo?" else "Renombrar archivo"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            setPadding(0, 0, 0, 8)
        })
        card.addView(TextView(context).apply {
            text = nombreArchivo
            textSize = 12f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 14)
        })
        val input = EditText(context).apply {
            hint = "Nuevo nombre (sin extensión)"
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 13f
            background = UiTheme.crearFondoInput(16f)
            setPadding(22, 16, 22, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }
        card.addView(input)
        val cbTodos = CheckBox(context).apply {
            text = "Aplicar a todas"
            textSize = 12.5f
            setTextColor(UiTheme.textPrimary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            visibility = if (mostrarAplicarATodas) View.VISIBLE else View.GONE
            setPadding(2, 0, 0, 12)
        }
        card.addView(cbTodos)
        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)
        val fila = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        fila.addView(Button(context).apply {
            text = "Omitir"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(0, 88, 1f).apply { marginEnd = 8 }
            setOnClickListener {
                dialog.dismiss()
                deferred.complete(RespuestaRenombrado("", true, cbTodos.isChecked))
            }
        })
        fila.addView(Button(context).apply {
            text = "Renombrar"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(0, 88, 1f)
            setOnClickListener {
                val nuevo = input.text.toString().trim()
                if (nuevo.isBlank()) {
                    input.error = "Escribe un nombre"
                    return@setOnClickListener
                }
                dialog.dismiss()
                deferred.complete(RespuestaRenombrado(nuevo, false, cbTodos.isChecked))
            }
        })
        card.addView(fila)
        dialog.show()
        deferred.await()
    }

}
