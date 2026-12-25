package com.sidd.winrareditor.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.widget.*
import androidx.appcompat.app.AlertDialog
import com.sidd.winrareditor.utils.ArchiveExtractor
import com.sidd.winrareditor.utils.FileTools
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object Dialogs {

    fun abrirExplorador(
        context: Context,
        carpetaInicial: File,
        soloCarpetas: Boolean,
        modo: ModoExplorador = ModoExplorador.COMPRIMIDOS,
        onConfirmar: (dirActual: File, seleccionados: List<File>) -> Unit
    ) = ExplorerDialog.abrirExplorador(context, carpetaInicial, soloCarpetas, modo, onConfirmar)

    fun mostrarNuevaCarpeta(context: Context, dirActual: File, onCreada: (File) -> Unit) =
        ExplorerDialog.mostrarNuevaCarpeta(context, dirActual, onCreada)

    fun mostrarHistorialDestinos(context: Context, rutas: List<String>, onSeleccionar: (String) -> Unit) =
        ExplorerDialog.mostrarHistorialDestinos(context, rutas, onSeleccionar)

    suspend fun pedirOpcionesExtraccion(
        context: Context,
        totalArchivos: Int,
        nombreBaseActual: String,
        eliminarActual: Boolean
    ): RespuestaPassword = PasswordDialogs.pedirOpcionesExtraccion(context, totalArchivos, nombreBaseActual, eliminarActual)

    suspend fun pedirPasswordDialog(
        context: Context,
        nombreArchivo: String,
        totalArchivos: Int,
        nombreBaseActual: String,
        eliminarActual: Boolean
    ): RespuestaPassword = PasswordDialogs.pedirPasswordDialog(context, nombreArchivo, totalArchivos, nombreBaseActual, eliminarActual)

    suspend fun pedirExcepcionPassword(
        context: Context,
        nombreArchivo: String,
        mensajeError: String = "La contraseña no coincide para:"
    ): RespuestaExcepcion = PasswordDialogs.pedirExcepcionPassword(context, nombreArchivo, mensajeError)

    suspend fun mostrarEspacioInsuficienteSimple(
        context: Context,
        necesario: Long,
        disponible: Long
    ) = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<Unit>()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(44, 38, 44, 32)
        }
        card.addView(TextView(context).apply {
            text = "Espacio insuficiente"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F87171"))
            setPadding(0, 0, 0, 10)
        })
        card.addView(TextView(context).apply {
            text = "Necesitas ${ArchiveExtractor.formatearTamano(necesario)} pero solo hay ${ArchiveExtractor.formatearTamano(disponible)} disponibles en destino."
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 20)
        })
        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)
        val fila = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        fila.addView(Button(context).apply {
            text = "Entendido"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(28, 0, 28, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(Unit) }
        })
        card.addView(fila)
        dialog.setOnCancelListener { deferred.complete(Unit) }
        dialog.show()
        deferred.await()
    }

    suspend fun mostrarEspacioInsuficienteInteractivo(
        context: Context,
        archivosConTamano: List<Pair<File, Long>>,
        espacioDisponible: Long
    ): List<File>? = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<List<File>?>()
        val seleccionados = archivosConTamano.toMutableList()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(40, 36, 40, 30)
        }
        card.addView(TextView(context).apply {
            text = "Espacio insuficiente"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#F87171"))
            setPadding(0, 0, 0, 6)
        })
        val tvResumen = TextView(context).apply {
            textSize = 12f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 14)
        }
        card.addView(tvResumen)

        val listaLayout = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        card.addView(ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 460).apply { bottomMargin = 16 }
            addView(listaLayout)
        })

        val btnExtraer = Button(context).apply {
            text = "Extraer"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(28, 0, 28, 0)
        }

        fun actualizarEstado() {
            val total = seleccionados.sumOf { it.second }
            val alcanza = seleccionados.isNotEmpty() && total <= espacioDisponible
            tvResumen.text = if (alcanza) {
                "Ahora alcanza: ${ArchiveExtractor.formatearTamano(total)} de ${ArchiveExtractor.formatearTamano(espacioDisponible)} libres."
            } else {
                "Quita algunos archivos. Necesitas ${ArchiveExtractor.formatearTamano(total)} y hay ${ArchiveExtractor.formatearTamano(espacioDisponible)} libres."
            }
            tvResumen.setTextColor(if (alcanza) UiTheme.accentTeal else UiTheme.textSecondary)
            btnExtraer.isEnabled = alcanza
            btnExtraer.alpha = if (alcanza) 1f else 0.45f
        }

        for (par in archivosConTamano) {
            val fila = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.crearCardOpaca(14f, "#FF111827", "#2694A3B8")
                setPadding(12, 10, 16, 10)
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 8 }
            }
            val cb = CheckBox(context).apply {
                isChecked = true
                buttonTintList = ColorStateList.valueOf(UiTheme.accentTeal)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) { if (!seleccionados.contains(par)) seleccionados.add(par) } else { seleccionados.remove(par) }
                    actualizarEstado()
                }
            }
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            col.addView(TextView(context).apply {
                text = par.first.name
                textSize = 12f
                setTextColor(UiTheme.textPrimary)
                setSingleLine(true)
            })
            col.addView(TextView(context).apply {
                text = ArchiveExtractor.formatearTamano(par.second)
                textSize = 10.5f
                setTextColor(UiTheme.accentTeal)
            })
            fila.addView(cb)
            fila.addView(col)
            listaLayout.addView(fila)
        }

        val dialog = AlertDialog.Builder(context).setView(card).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val filaPie = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        filaPie.addView(Button(context).apply {
            text = "Cancelar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(Color.parseColor("#F87171"))
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#40F87171"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86).apply { marginEnd = 10 }
            setPadding(24, 0, 24, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(null) }
        })
        btnExtraer.setOnClickListener { dialog.dismiss(); deferred.complete(seleccionados.map { it.first }) }
        filaPie.addView(btnExtraer)
        card.addView(filaPie)

        actualizarEstado()
        dialog.setOnCancelListener { deferred.complete(null) }
        dialog.show()
        deferred.await()
    }

    suspend fun mostrarRepararDanado(context: Context, nombreArchivo: String): Boolean = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<Boolean>()
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(44, 38, 44, 32)
        }
        card.addView(TextView(context).apply {
            text = "Archivo dañado o incompleto"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#FBBF24"))
            setPadding(0, 0, 0, 10)
        })
        card.addView(TextView(context).apply {
            text = "$nombreArchivo parece estar corrupto.\n¿Quieres intentar repararlo y extraer lo recuperable? Si no se puede, se dejará intacto."
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 20)
        })
        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val fila = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        fila.addView(Button(context).apply {
            text = "Dejar intacto"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86).apply { marginEnd = 10 }
            setPadding(24, 0, 24, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(false) }
        })
        fila.addView(Button(context).apply {
            text = "Intentar reparar"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(26, 0, 26, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(true) }
        })
        card.addView(fila)
        dialog.show()
        deferred.await()
    }

    suspend fun mostrarArchivoExistente(context: Context, archivoExistente: File): Boolean = withContext(Dispatchers.Main) {
        val deferred = CompletableDeferred<Boolean>()
        val sugerido = FileTools.resolverNombreConSufijo(archivoExistente).name

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoDialog()
            setPadding(44, 38, 44, 32)
        }
        card.addView(TextView(context).apply {
            text = "El archivo ya existe"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            setPadding(0, 0, 0, 10)
        })
        card.addView(TextView(context).apply {
            text = "Ya existe \"${archivoExistente.name}\" en el destino.\n\nSi continúas, se guardará como:\n$sugerido\n\nSi no continúas, no se borrará nada."
            textSize = 12.5f
            setTextColor(UiTheme.textSecondary)
            setPadding(0, 0, 0, 20)
        })
        val dialog = AlertDialog.Builder(context).setView(card).setCancelable(false).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        UiTheme.aplicarBlurDialog(context, dialog)

        val fila = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        fila.addView(Button(context).apply {
            text = "No continuar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(Color.parseColor("#F87171"))
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#40F87171"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86).apply { marginEnd = 10 }
            setPadding(24, 0, 24, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(false) }
        })
        fila.addView(Button(context).apply {
            text = "Continuar"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(28, 0, 28, 0)
            setOnClickListener { dialog.dismiss(); deferred.complete(true) }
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
    ): RespuestaRenombrado = PasswordDialogs.pedirRenombradoVideo(
        context, nombreArchivo, mostrarAplicarATodas, mostrarPreguntaInicial
    )

}
