package com.sidd.winrareditor

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.tabs.TabLayout
import com.sidd.winrareditor.utils.FileTools
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.sf.sevenzipjbinding.*
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

class MainActivity : AppCompatActivity() {

    private lateinit var tvLog: TextView
    private lateinit var tvRutaActual: TextView
    private lateinit var etRuta: EditText
    private lateinit var etNombreBase: EditText
    private lateinit var etTamanoMB: EditText
    private lateinit var cbEliminarAlExtraer: CheckBox
    private lateinit var btnAccion: Button
    private lateinit var btnUnir: Button
    private lateinit var cbBorrarPartes: CheckBox
    private lateinit var contenedorArchivos: LinearLayout
    private lateinit var scrollArchivos: ScrollView
    private lateinit var barraProgresoExtraccion: ProgressBar
    private lateinit var tvProgresoExtraccion: TextView
    private lateinit var layoutProgresoExtraccion: LinearLayout
    private lateinit var layoutDestino: LinearLayout
    private lateinit var rgDestino: RadioGroup
    private lateinit var tvDestinoPersonalizado: TextView
    private lateinit var btnElegirDestino: Button
    private lateinit var btnHistorialDestino: Button

    private var tabActual = 0
    private val extsComprimidos = setOf("rar", "zip", "7z", "tar", "gz", "bz2", "xz", "cab", "iso", "001", "exe")

    private val prefs by lazy { getSharedPreferences("sidd_winrar_prefs", Context.MODE_PRIVATE) }

    private var ultimaCarpetaNavegada: String
        get() = normalizarRuta(prefs.getString("ultima_carpeta", "/sdcard/Download") ?: "/sdcard/Download")
        set(value) = prefs.edit().putString("ultima_carpeta", normalizarRuta(value)).apply()

    private var destinoPersonalizado: String
        get() = normalizarRuta(prefs.getString("destino_personalizado", "/sdcard/Download") ?: "/sdcard/Download")
        set(value) {
            val limpia = normalizarRuta(value)
            prefs.edit().putString("destino_personalizado", limpia).apply()
            guardarRutaEnHistorial(limpia)
        }

    // 0 = Propia carpeta, 1 = Misma carpeta, 2 = Destino personalizado
    private var modoDestino: Int
        get() = prefs.getInt("modo_destino", 0)
        set(value) = prefs.edit().putInt("modo_destino", value).apply()

    private data class ItemArchivo(val file: File, val checkBox: CheckBox, val rowView: View)
    private val archivosSeleccionados = mutableListOf<ItemArchivo>()
    private var passwordGlobal: String? = null

    private val colorBgDark = Color.parseColor("#06090F")
    private val colorGlassFill = Color.parseColor("#331E293B")
    private val colorGlassInput = Color.parseColor("#4D0F172A")
    private val colorGlassStroke = Color.parseColor("#3394A3B8")
    private val colorDialogBg = Color.parseColor("#F7070D18")
    private val colorAccentBlue = Color.parseColor("#38BDF8")
    private val colorAccentTeal = Color.parseColor("#2DD4BF")
    private val colorTextPrimary = Color.parseColor("#F1F5F9")
    private val colorTextSecondary = Color.parseColor("#94A3B8")

    private val pickFilesSistema = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            var agregados = 0
            var primero: File? = null
            for (uri in uris) {
                val ruta = resolverRutaDesdeArchivoUri(uri)
                if (ruta != null) {
                    val f = File(normalizarRuta(ruta))
                    if (archivosSeleccionados.none { normalizarRuta(it.file.absolutePath) == normalizarRuta(f.absolutePath) }) {
                        if (primero == null) primero = f
                        agregarItemArchivoUI(f)
                        agregados++
                    }
                }
            }
            primero?.let {
                val parent = normalizarRuta(it.parent ?: it.absolutePath)
                etRuta.setText(normalizarRuta(it.absolutePath))
                tvRutaActual.text = "▸ $parent"
                ultimaCarpetaNavegada = parent
            }
            actualizarVisibilidadLista()
            tvLog.text = "✓ Se agregaron $agregados archivo(s). Total en lista: ${archivosSeleccionados.size}."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pedirPermisoAlmacenamiento()

        val rootOuter = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#0A111D"), colorBgDark, Color.parseColor("#04070B"))
            )
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 52, 40, 40)
        }
        rootOuter.addView(root)

        // Encabezado
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 24)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(TextView(this).apply {
            text = "SIDD"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
            letterSpacing = 0.12f
        })
        header.addView(TextView(this).apply {
            text = "ARCHIVE EDITOR · v${BuildConfig.VERSION_NAME}"
            textSize = 10f
            setTextColor(colorAccentBlue)
            letterSpacing = 0.18f
        })
        headerRow.addView(header)

        val btnActualizar = Button(this).apply {
            text = "↻ Actualizar"
            isAllCaps = false
            textSize = 12f
            setTextColor(colorAccentTeal)
            background = crearFondoGlass(22f, Color.parseColor("#4D2DD4BF"))
            setPadding(28, 10, 28, 10)
            setOnClickListener {
                tvLog.text = "↻ Buscando actualización..."
                lifecycleScope.launch {
                    Updater.checkAndUpdate(
                        activity = this@MainActivity,
                        currentVersionCode = BuildConfig.VERSION_CODE,
                        currentVersionName = BuildConfig.VERSION_NAME
                    ) { estado ->
                        tvLog.text = estado
                    }
                }
            }
        }
        headerRow.addView(btnActualizar)
        root.addView(headerRow)

        // Pestañas cristal
        val tabs = TabLayout(this).apply {
            background = crearFondoGlass(26f)
            setTabTextColors(colorTextSecondary, colorTextPrimary)
            setSelectedTabIndicatorColor(colorAccentBlue)
            setSelectedTabIndicatorHeight(4)
            addTab(newTab().setText("Extraer"))
            addTab(newTab().setText("Partir/Unir"))
            addTab(newTab().setText("MKV"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }
        root.addView(tabs)

        // Tarjeta de ubicación y explorador propio
        val cardUbicacion = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = crearFondoGlass(30f)
            setPadding(26, 22, 26, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }

        val filaTopUbic = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        filaTopUbic.addView(TextView(this).apply {
            text = "UBICACIÓN"
            textSize = 10f
            setTextColor(colorTextSecondary)
            letterSpacing = 0.16f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        filaTopUbic.addView(TextView(this).apply {
            text = "× Limpiar lista"
            textSize = 11f
            setTextColor(colorAccentBlue)
            setOnClickListener {
                archivosSeleccionados.clear()
                contenedorArchivos.removeAllViews()
                actualizarVisibilidadLista()
                tvLog.text = "Lista limpiada."
            }
        })
        cardUbicacion.addView(filaTopUbic)

        tvRutaActual = TextView(this).apply {
            text = "▸ $ultimaCarpetaNavegada"
            textSize = 11.5f
            setTextColor(colorAccentBlue)
            setPadding(0, 6, 0, 10)
        }
        cardUbicacion.addView(tvRutaActual)

        etRuta = EditText(this).apply {
            hint = "Ruta de carpeta o archivo"
            setText(ultimaCarpetaNavegada)
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 12f
            background = crearFondoInput(18f)
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        cardUbicacion.addView(etRuta)

        val filaBotones = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }

        val btnExplorarPropio = Button(this).apply {
            text = "▤ Explorar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(colorTextPrimary)
            background = crearFondoGlass(20f, Color.parseColor("#4D38BDF8"))
            layoutParams = LinearLayout.LayoutParams(0, 96, 1f).apply { marginEnd = 8 }
            setOnClickListener {
                abrirExploradorPropio(File(ultimaCarpetaNavegada), soloCarpetas = false)
            }
        }

        val btnSistema = Button(this).apply {
            text = "◇ Selector Android"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(colorTextPrimary)
            background = crearFondoGlass(20f, Color.parseColor("#402DD4BF"))
            layoutParams = LinearLayout.LayoutParams(0, 96, 1f).apply { marginStart = 8 }
            setOnClickListener { pickFilesSistema.launch(arrayOf("*/*")) }
        }

        filaBotones.addView(btnExplorarPropio)
        filaBotones.addView(btnSistema)
        cardUbicacion.addView(filaBotones)

        // Lista dinámica compacta
        contenedorArchivos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollArchivos = ScrollView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 14 }
            addView(contenedorArchivos)
        }
        cardUbicacion.addView(scrollArchivos)
        root.addView(cardUbicacion)

        // Tarjeta de opciones de destino
        layoutDestino = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = crearFondoGlass(26f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }

        layoutDestino.addView(TextView(this).apply {
            text = "DÓNDE GUARDAR EXTRAÍDOS"
            textSize = 9.5f
            setTextColor(colorTextSecondary)
            letterSpacing = 0.14f
            setPadding(0, 0, 0, 8)
        })

        rgDestino = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }

        val rbPropia = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Propia carpeta"
            textSize = 11f
            setTextColor(colorTextPrimary)
            buttonTintList = ColorStateList.valueOf(colorAccentBlue)
            layoutParams = RadioGroup.LayoutParams(0, RadioGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val rbMisma = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Misma carpeta"
            textSize = 11f
            setTextColor(colorTextPrimary)
            buttonTintList = ColorStateList.valueOf(colorAccentBlue)
            layoutParams = RadioGroup.LayoutParams(0, RadioGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val rbElegir = RadioButton(this).apply {
            id = View.generateViewId()
            text = "Elegir ruta"
            textSize = 11f
            setTextColor(colorTextPrimary)
            buttonTintList = ColorStateList.valueOf(colorAccentBlue)
            layoutParams = RadioGroup.LayoutParams(0, RadioGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        rgDestino.addView(rbPropia)
        rgDestino.addView(rbMisma)
        rgDestino.addView(rbElegir)
        layoutDestino.addView(rgDestino)

        val filaDestinoExtra = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (modoDestino == 2) View.VISIBLE else View.GONE
            setPadding(0, 12, 0, 0)
        }

        tvDestinoPersonalizado = TextView(this).apply {
            text = "↳ $destinoPersonalizado"
            textSize = 11f
            setTextColor(colorAccentTeal)
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        btnElegirDestino = Button(this).apply {
            text = "▤ Cambiar"
            isAllCaps = false
            textSize = 11f
            setTextColor(colorTextPrimary)
            background = crearFondoGlass(16f, Color.parseColor("#4D38BDF8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 74).apply {
                marginStart = 8
            }
            setPadding(20, 0, 20, 0)
            setOnClickListener {
                abrirExploradorPropio(File(destinoPersonalizado), soloCarpetas = true)
            }
        }

        btnHistorialDestino = Button(this).apply {
            text = "∗ Guardadas"
            isAllCaps = false
            textSize = 11f
            setTextColor(colorAccentTeal)
            background = crearFondoGlass(16f, Color.parseColor("#402DD4BF"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 74).apply {
                marginStart = 6
            }
            setPadding(18, 0, 18, 0)
            setOnClickListener { mostrarHistorialDestinos() }
        }

        filaDestinoExtra.addView(tvDestinoPersonalizado)
        filaDestinoExtra.addView(btnElegirDestino)
        filaDestinoExtra.addView(btnHistorialDestino)
        layoutDestino.addView(filaDestinoExtra)

        when (modoDestino) {
            1 -> rgDestino.check(rbMisma.id)
            2 -> rgDestino.check(rbElegir.id)
            else -> rgDestino.check(rbPropia.id)
        }

        rgDestino.setOnCheckedChangeListener { _, checkedId ->
            when (checkedId) {
                rbPropia.id -> {
                    modoDestino = 0
                    filaDestinoExtra.visibility = View.GONE
                }
                rbMisma.id -> {
                    modoDestino = 1
                    filaDestinoExtra.visibility = View.GONE
                }
                rbElegir.id -> {
                    modoDestino = 2
                    filaDestinoExtra.visibility = View.VISIBLE
                }
            }
        }

        root.addView(layoutDestino)

        // Campo Nombre base (opcional)
        etNombreBase = EditText(this).apply {
            hint = "Renombrar (opcional, ej. Goku black)"
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 13f
            background = crearFondoGlass(22f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }
        root.addView(etNombreBase)

        cbEliminarAlExtraer = CheckBox(this).apply {
            text = "Eliminar archivo comprimido al extraer"
            isChecked = false
            textSize = 12f
            setTextColor(colorTextSecondary)
            buttonTintList = ColorStateList.valueOf(colorAccentBlue)
            setPadding(6, 0, 0, 14)
        }
        root.addView(cbEliminarAlExtraer)

        etTamanoMB = EditText(this).apply {
            hint = "Tamaño por parte en MB (ej. 1024 = 1GB)"
            setText("1024")
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 13f
            background = crearFondoGlass(22f)
            setPadding(24, 18, 24, 18)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }
        root.addView(etTamanoMB)

        cbBorrarPartes = CheckBox(this).apply {
            text = "Borrar partes al terminar de unir"
            isChecked = true
            setTextColor(colorTextPrimary)
            visibility = View.GONE
            buttonTintList = ColorStateList.valueOf(colorAccentBlue)
            setPadding(6, 0, 0, 14)
        }
        root.addView(cbBorrarPartes)

        // Botón Principal
        btnAccion = Button(this).apply {
            text = "EXTRAER"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
            setTextColor(colorTextPrimary)
            background = crearBotonPrincipal(24f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 114
            ).apply { bottomMargin = 16 }
        }
        root.addView(btnAccion)

        btnUnir = Button(this).apply {
            text = "Unir partes (.part.00 / .001)"
            isAllCaps = false
            setTextColor(colorAccentBlue)
            background = crearFondoGlass(22f, Color.parseColor("#4D38BDF8"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 102
            ).apply { bottomMargin = 16 }
        }
        root.addView(btnUnir)

        // Barra de progreso real
        layoutProgresoExtraccion = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = crearFondoGlass(22f, Color.parseColor("#4038BDF8"))
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        tvProgresoExtraccion = TextView(this).apply {
            text = "Extrayendo... 0%"
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(colorAccentTeal)
            setPadding(0, 0, 0, 10)
        }
        barraProgresoExtraccion = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(colorAccentBlue)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 14
            )
        }
        layoutProgresoExtraccion.addView(tvProgresoExtraccion)
        layoutProgresoExtraccion.addView(barraProgresoExtraccion)
        root.addView(layoutProgresoExtraccion)

        // Consola minimalista
        val cardLog = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = crearFondoGlass(26f)
            setPadding(26, 22, 26, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        tvLog = TextView(this).apply {
            text = "Listo. Toca '▤ Explorar' para ver solo archivos comprimidos."
            setTextColor(colorTextSecondary)
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setLineSpacing(6f, 1f)
            minHeight = 160
        }
        cardLog.addView(tvLog)
        root.addView(cardLog)

        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                tabActual = tab.position
                when (tabActual) {
                    0 -> {
                        layoutDestino.visibility = View.VISIBLE
                        etNombreBase.visibility = View.VISIBLE
                        cbEliminarAlExtraer.visibility = View.VISIBLE
                        etTamanoMB.visibility = View.GONE
                        cbBorrarPartes.visibility = View.GONE
                        btnUnir.visibility = View.GONE
                        btnAccion.text = "EXTRAER"
                    }
                    1 -> {
                        layoutDestino.visibility = View.GONE
                        etNombreBase.visibility = View.GONE
                        cbEliminarAlExtraer.visibility = View.GONE
                        etTamanoMB.visibility = View.VISIBLE
                        cbBorrarPartes.visibility = View.VISIBLE
                        btnUnir.visibility = View.VISIBLE
                        btnAccion.text = "PARTIR ARCHIVO"
                    }
                    2 -> {
                        layoutDestino.visibility = View.GONE
                        etNombreBase.visibility = View.VISIBLE
                        cbEliminarAlExtraer.visibility = View.GONE
                        etTamanoMB.visibility = View.GONE
                        cbBorrarPartes.visibility = View.GONE
                        btnUnir.visibility = View.GONE
                        btnAccion.text = "ANALIZAR CARPETA MKV"
                    }
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        btnAccion.setOnClickListener {
            val ruta = normalizarRuta(etRuta.text.toString().trim())
            val file = File(ruta)
            val marcados = archivosSeleccionados.filter { it.checkBox.isChecked }.map { it.file }

            when (tabActual) {
                0 -> {
                    val base = etNombreBase.text.toString().trim()
                    val eliminarOriginal = cbEliminarAlExtraer.isChecked
                    val objetivo = when {
                        marcados.isNotEmpty() -> marcados
                        file.exists() && file.isDirectory ->
                            file.listFiles()?.filter { it.isFile && it.extension.lowercase() in extsComprimidos } ?: emptyList()
                        file.exists() && file.isFile -> listOf(file)
                        else -> {
                            tvLog.text = "× No existe la ruta: $ruta"
                            return@setOnClickListener
                        }
                    }

                    if (objetivo.isEmpty()) {
                        tvLog.text = "No hay archivos comprimidos para extraer en esa ubicación."
                        return@setOnClickListener
                    }

                    passwordGlobal = null
                    layoutProgresoExtraccion.visibility = View.VISIBLE
                    barraProgresoExtraccion.progress = 0
                    tvProgresoExtraccion.text = "Preparando ${objetivo.size} archivo(s)... 0%"
                    tvLog.text = "Iniciando extracción..."

                    lifecycleScope.launch(Dispatchers.IO) {
                        val sb = StringBuilder()
                        var extraidos = 0
                        var renombrados = 0
                        var eliminados = 0
                        var cancelado = false
                        val totalArchivos = objetivo.size.coerceAtLeast(1)

                        for ((idx, f) in objetivo.withIndex()) {
                            if (cancelado) break
                            val numeroActual = idx + 1

                            val carpetaDestino = when (modoDestino) {
                                1 -> f.parentFile ?: File(destinoPersonalizado)
                                2 -> File(destinoPersonalizado)
                                else -> File(f.parentFile, f.nameWithoutExtension)
                            }
                            guardarRutaEnHistorial(carpetaDestino.absolutePath)

                            var passAUsar: String? = passwordGlobal

                            val onItemProgress: (Int) -> Unit = { itemPct ->
                                val globalPct = (((idx * 100) + itemPct) / totalArchivos).coerceIn(0, 100)
                                runOnUiThread {
                                    barraProgresoExtraccion.progress = globalPct
                                    tvProgresoExtraccion.text =
                                        "◇ $numeroActual/$totalArchivos · $globalPct% (${f.name})"
                                }
                            }

                            var resultado = extraerConSevenZip(f, carpetaDestino, passAUsar, onItemProgress)

                            if (resultado.requierePassword) {
                                var intentos = 0
                                while (resultado.requierePassword && intentos < 3) {
                                    val respuesta = pedirPasswordDialog(
                                        nombreArchivo = f.name,
                                        mostrarAplicarTodos = totalArchivos > 1
                                    )
                                    if (respuesta == RespuestaPassword.Cancelar) {
                                        cancelado = true
                                        sb.append("\n× Extracción cancelada por el usuario.\n")
                                        break
                                    } else if (respuesta == RespuestaPassword.Omitir) {
                                        sb.append("— Omitido: ${f.name}\n")
                                        break
                                    } else if (respuesta is RespuestaPassword.Extraer) {
                                        passAUsar = respuesta.password
                                        if (respuesta.aplicarATodos) {
                                            passwordGlobal = passAUsar
                                        }
                                        resultado = extraerConSevenZip(f, carpetaDestino, passAUsar, onItemProgress)
                                        intentos++
                                    }
                                }
                            }

                            if (cancelado) break

                            if (resultado.archivos.isNotEmpty()) {
                                extraidos += resultado.archivos.size
                                sb.append("✓ Extraído: ${f.name} (${resultado.archivos.size} archivo(s))\n")
                                sb.append("  ↳ ${normalizarRuta(carpetaDestino.absolutePath)}\n")

                                if (base.isNotEmpty()) {
                                    for (ex in resultado.archivos) {
                                        val res = FileTools.renombrarExtraido(ex, base)
                                        if (res.name != ex.name) {
                                            renombrados++
                                            sb.append("  ▸ ${ex.name} → ${res.name}\n")
                                        }
                                    }
                                }

                                if (eliminarOriginal && f.exists()) {
                                    if (f.delete()) {
                                        eliminados++
                                        sb.append("  × Original eliminado: ${f.name}\n")
                                    }
                                }

                                withContext(Dispatchers.Main) {
                                    quitarItemDeLista(f)
                                }
                            } else if (!resultado.requierePassword) {
                                sb.append("× ${f.name}: ${resultado.error ?: "No se pudo extraer"}\n")
                            }
                        }

                        withContext(Dispatchers.Main) {
                            if (!cancelado) {
                                barraProgresoExtraccion.progress = 100
                                tvProgresoExtraccion.text = "✓ Completado · 100%"
                            } else {
                                tvProgresoExtraccion.text = "× Cancelado"
                            }

                            val extraMsg = if (eliminados > 0) ", $eliminados eliminado(s)" else ""
                            sb.append("\nResumen: $extraidos extraído(s), $renombrados renombrado(s)$extraMsg.")
                            tvLog.text = sb.toString()
                        }
                    }
                }
                1 -> {
                    val archivoPartir = marcados.firstOrNull() ?: file
                    if (!archivoPartir.exists() || !archivoPartir.isFile) {
                        tvLog.text = "Selecciona un archivo o escribe su ruta completa."
                        return@setOnClickListener
                    }
                    val mb = etTamanoMB.text.toString().toLongOrNull() ?: 1024L
                    val salida = File(archivoPartir.parentFile, "winrar - partes/Partes de ${archivoPartir.name}")
                    tvLog.text = "Partiendo ${archivoPartir.name} en partes de ${mb}MB..."
                    lifecycleScope.launch(Dispatchers.IO) {
                        val partes = FileTools.partirArchivo(archivoPartir, salida, mb)
                        withContext(Dispatchers.Main) {
                            tvLog.text = "✓ ${partes.size} partes creadas en:\n↳ ${normalizarRuta(salida.absolutePath)}"
                        }
                    }
                }
                2 -> {
                    val fuente = when {
                        marcados.isNotEmpty() -> marcados
                        file.exists() && file.isDirectory -> file.listFiles()?.toList() ?: emptyList()
                        file.exists() && file.isFile -> listOf(file)
                        else -> {
                            tvLog.text = "× No existe la ruta: $ruta"
                            return@setOnClickListener
                        }
                    }
                    val videos = fuente.filter {
                        it.isFile && it.extension.lowercase() in listOf("mkv", "mp4", "avi", "mov")
                    }
                    tvLog.text = if (videos.isEmpty()) {
                        "Sin videos en $ruta"
                    } else {
                        "Videos encontrados (${videos.size}):\n" + videos.joinToString("\n") { "▸ ${it.name}" }
                    }
                }
            }
        }

        btnUnir.setOnClickListener {
            val file = archivosSeleccionados.firstOrNull { it.checkBox.isChecked }?.file
                ?: File(normalizarRuta(etRuta.text.toString().trim()))

            if (!file.exists() || !file.isFile) {
                tvLog.text = "Selecciona la primera parte (.part.00 o .001)."
                return@setOnClickListener
            }
            val borrar = cbBorrarPartes.isChecked
            tvLog.text = "Uniendo partes de ${file.name}..."
            lifecycleScope.launch(Dispatchers.IO) {
                val unido = FileTools.unirPartes(file, borrar)
                withContext(Dispatchers.Main) {
                    tvLog.text = if (unido != null) {
                        "✓ Archivo unido:\n↳ ${normalizarRuta(unido.absolutePath)}"
                    } else {
                        "× No se pudieron unir las partes."
                    }
                }
            }
        }

        setContentView(rootOuter)
    }

    private fun normalizarRuta(ruta: String): String {
        var r = ruta.trim().replace("//", "/")
        if (r.startsWith("/storage/emulated/0")) {
            r = r.replaceFirst("/storage/emulated/0", "/sdcard")
        }
        while (r.startsWith("/sdcard/sdcard")) {
            r = r.replaceFirst("/sdcard/sdcard", "/sdcard")
        }
        return if (r.length > 1 && r.endsWith("/")) r.dropLast(1) else r
    }

    private fun abrirExploradorPropio(carpetaInicial: File, soloCarpetas: Boolean) {
        val inicio = File(normalizarRuta(carpetaInicial.absolutePath))
        var dirActual = if (inicio.exists() && inicio.isDirectory) inicio else File("/sdcard")
        val marcadosEnExplorador = mutableSetOf<File>()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = crearFondoDialog()
            setPadding(36, 34, 36, 30)
        }

        val tvTitulo = TextView(this).apply {
            text = if (soloCarpetas) "▤ Elegir carpeta de destino" else "▤ Explorador de comprimidos"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
        }

        val tvContador = TextView(this).apply {
            text = ""
            textSize = 11f
            setTextColor(colorAccentTeal)
            setPadding(0, 4, 0, 10)
        }

        val tvRutaExp = TextView(this).apply {
            text = normalizarRuta(dirActual.absolutePath)
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(colorAccentBlue)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f
                setColor(Color.parseColor("#FF0F172A"))
                setStroke(1, Color.parseColor("#3338BDF8"))
            }
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }

        val filaNav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, 12)
        }

        val btnSubir = Button(this).apply {
            text = "← Subir"
            isAllCaps = false
            textSize = 12f
            setTextColor(colorTextPrimary)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f
                setColor(Color.parseColor("#FF162032"))
                setStroke(1, Color.parseColor("#4D94A3B8"))
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78).apply {
                marginEnd = 10
            }
            setPadding(24, 0, 24, 0)
        }

        val btnNuevaCarpeta = Button(this).apply {
            text = "＋ Nueva carpeta"
            isAllCaps = false
            textSize = 12f
            setTextColor(colorAccentTeal)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 16f
                setColor(Color.parseColor("#FF0F292B"))
                setStroke(1, Color.parseColor("#4D2DD4BF"))
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 78)
            setPadding(24, 0, 24, 0)
            visibility = if (soloCarpetas) View.VISIBLE else View.GONE
        }

        filaNav.addView(btnSubir)
        filaNav.addView(btnNuevaCarpeta)

        val listaContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        val scrollExp = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 660
            ).apply { bottomMargin = 18 }
            addView(listaContainer)
        }

        fun formatearTamano(bytes: Long): String {
            return when {
                bytes >= 1024L * 1024L * 1024L -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
                bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
                bytes >= 1024L -> "${bytes / 1024L} KB"
                else -> "$bytes B"
            }
        }

        fun renderizarDir() {
            val rutaLimpia = normalizarRuta(dirActual.absolutePath)
            tvRutaExp.text = "▸ $rutaLimpia"
            listaContainer.removeAllViews()

            val elementos = dirActual.listFiles() ?: emptyArray()
            val carpetas = elementos.filter { it.isDirectory && !it.name.startsWith(".") }.sortedBy { it.name.lowercase() }
            val archivos = if (soloCarpetas) emptyList() else {
                elementos.filter { it.isFile && it.extension.lowercase() in extsComprimidos }
                    .sortedBy { it.name.lowercase() }
            }

            tvContador.text = if (soloCarpetas) {
                "▤ ${carpetas.size} subcarpeta(s)"
            } else {
                "▤ ${carpetas.size} carpeta(s)  ·  ◇ ${archivos.size} comprimido(s)"
            }

            for (c in carpetas) {
                val filaDir = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 16f
                        setColor(Color.parseColor("#FF111827"))
                        setStroke(1, Color.parseColor("#2694A3B8"))
                    }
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

                val tvIcon = TextView(this).apply {
                    text = "▤"
                    textSize = 15f
                    setTextColor(colorAccentBlue)
                    setPadding(0, 0, 18, 0)
                }

                val tvNombre = TextView(this).apply {
                    text = c.name
                    textSize = 13.5f
                    setTextColor(colorTextPrimary)
                    setSingleLine(true)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val tvFlecha = TextView(this).apply {
                    text = "›"
                    textSize = 18f
                    setTextColor(colorAccentBlue)
                    setPadding(12, 0, 0, 0)
                }

                filaDir.addView(tvIcon)
                filaDir.addView(tvNombre)
                filaDir.addView(tvFlecha)
                listaContainer.addView(filaDir)
            }

            for (a in archivos) {
                val fila = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = 16f
                        setColor(Color.parseColor("#FF0E1D24"))
                        setStroke(1, Color.parseColor("#402DD4BF"))
                    }
                    setPadding(14, 12, 18, 12)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 8 }
                }

                val cb = CheckBox(this).apply {
                    isChecked = marcadosEnExplorador.contains(a)
                    buttonTintList = ColorStateList.valueOf(colorAccentTeal)
                    setOnCheckedChangeListener { _, checked ->
                        if (checked) marcadosEnExplorador.add(a) else marcadosEnExplorador.remove(a)
                    }
                }

                val info = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener { cb.isChecked = !cb.isChecked }
                }

                val tvNombre = TextView(this).apply {
                    text = "◇  ${a.name}"
                    textSize = 12.5f
                    setTextColor(colorTextPrimary)
                    setSingleLine(true)
                }

                val tvMeta = TextView(this).apply {
                    text = "${a.extension.uppercase()}  ·  ${formatearTamano(a.length())}"
                    textSize = 10.5f
                    setTextColor(colorAccentTeal)
                    setPadding(34, 2, 0, 0)
                }

                info.addView(tvNombre)
                info.addView(tvMeta)
                fila.addView(cb)
                fila.addView(info)
                listaContainer.addView(fila)
            }

            if (carpetas.isEmpty() && archivos.isEmpty()) {
                listaContainer.addView(TextView(this).apply {
                    text = if (soloCarpetas) {
                        "No hay subcarpetas aquí.\nPuedes crear una o tocar 'Usar esta carpeta'."
                    } else {
                        "No hay archivos comprimidos en esta carpeta."
                    }
                    textSize = 12f
                    setTextColor(colorTextSecondary)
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
            mostrarDialogoNuevaCarpeta(dirActual) { nueva ->
                dirActual = nueva
                renderizarDir()
            }
        }

        val dialog = AlertDialog.Builder(this)
            .setView(card)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val filaPie = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val btnCerrar = Button(this).apply {
            text = "Cerrar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(colorTextSecondary)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 18f
                setColor(Color.parseColor("#FF162032"))
                setStroke(1, Color.parseColor("#3394A3B8"))
            }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90).apply {
                marginEnd = 10
            }
            setPadding(26, 0, 26, 0)
            setOnClickListener { dialog.dismiss() }
        }

        val btnConfirmar = Button(this).apply {
            text = if (soloCarpetas) "✓ Usar esta carpeta" else "✓ Agregar"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
            background = crearBotonPrincipal(18f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 90)
            setPadding(28, 0, 28, 0)
            setOnClickListener {
                val rutaLimpia = normalizarRuta(dirActual.absolutePath)
                if (soloCarpetas) {
                    destinoPersonalizado = rutaLimpia
                    tvDestinoPersonalizado.text = "↳ $rutaLimpia"
                    tvLog.text = "✓ Destino guardado:\n↳ $rutaLimpia"
                } else {
                    ultimaCarpetaNavegada = rutaLimpia
                    etRuta.setText(rutaLimpia)
                    tvRutaActual.text = "▸ $rutaLimpia"
                    guardarRutaEnHistorial(rutaLimpia)

                    val aAgregar = if (marcadosEnExplorador.isNotEmpty()) {
                        marcadosEnExplorador.toList()
                    } else {
                        dirActual.listFiles()?.filter { it.isFile && it.extension.lowercase() in extsComprimidos } ?: emptyList()
                    }

                    var nuevos = 0
                    for (f in aAgregar) {
                        val norm = normalizarRuta(f.absolutePath)
                        if (archivosSeleccionados.none { normalizarRuta(it.file.absolutePath) == norm }) {
                            agregarItemArchivoUI(File(norm))
                            nuevos++
                        }
                    }
                    actualizarVisibilidadLista()
                    tvLog.text = "✓ Agregados $nuevos archivo(s) desde:\n↳ $rutaLimpia"
                }
                dialog.dismiss()
            }
        }

        filaPie.addView(btnCerrar)
        filaPie.addView(btnConfirmar)

        card.addView(tvTitulo)
        card.addView(tvContador)
        card.addView(tvRutaExp)
        card.addView(filaNav)
        card.addView(scrollExp)
        card.addView(filaPie)

        renderizarDir()
        dialog.show()
    }

    private fun mostrarDialogoNuevaCarpeta(dirActual: File, onCreada: (File) -> Unit) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = crearFondoDialog()
            setPadding(44, 38, 44, 32)
        }

        card.addView(TextView(this).apply {
            text = "＋ Nueva carpeta"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
            setPadding(0, 0, 0, 18)
        })

        val etNom = EditText(this).apply {
            hint = "Nombre de carpeta"
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 13.5f
            background = crearFondoInput(18f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 22 }
        }
        card.addView(etNom)

        val dialog = AlertDialog.Builder(this)
            .setView(card)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val fila = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }

        val btnCancelar = Button(this).apply {
            text = "Cancelar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(colorTextSecondary)
            background = crearFondoGlass(16f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86).apply {
                marginEnd = 10
            }
            setPadding(24, 0, 24, 0)
            setOnClickListener { dialog.dismiss() }
        }

        val btnCrear = Button(this).apply {
            text = "＋ Crear"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
            background = crearBotonPrincipal(16f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(28, 0, 28, 0)
            setOnClickListener {
                val nombre = etNom.text.toString().trim()
                if (nombre.isNotEmpty()) {
                    val nueva = File(dirActual, nombre)
                    if (nueva.mkdirs() || nueva.exists()) {
                        onCreada(nueva)
                    }
                }
                dialog.dismiss()
            }
        }

        fila.addView(btnCancelar)
        fila.addView(btnCrear)
        card.addView(fila)
        dialog.show()
    }

    private fun guardarRutaEnHistorial(ruta: String) {
        val limpia = normalizarRuta(ruta)
        val lista = obtenerHistorialDestinos().toMutableList()
        lista.removeAll { it.equals(limpia, ignoreCase = true) }
        lista.add(0, limpia)
        val recortada = lista.take(10)
        val json = JSONArray(recortada).toString()
        prefs.edit().putString("historial_rutas", json).apply()
    }

    private fun obtenerHistorialDestinos(): List<String> {
        val raw = prefs.getString("historial_rutas", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            val vistas = LinkedHashSet<String>()
            for (i in 0 until arr.length()) {
                val r = normalizarRuta(arr.optString(i))
                if (r.isNotBlank()) vistas.add(r)
            }
            vistas.toList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun mostrarHistorialDestinos() {
        val rutas = obtenerHistorialDestinos()
        if (rutas.isEmpty()) {
            Toast.makeText(this, "Aún no hay carpetas guardadas.", Toast.LENGTH_SHORT).show()
            return
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = crearFondoDialog()
            setPadding(36, 34, 36, 28)
        }

        card.addView(TextView(this).apply {
            text = "∗ Carpetas guardadas"
            textSize = 17f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
            setPadding(0, 0, 0, 18)
        })

        val dialog = AlertDialog.Builder(this)
            .setView(card)
            .create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        val listaLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        for (r in rutas) {
            val item = TextView(this).apply {
                text = "▤  $r"
                textSize = 12.5f
                setTextColor(colorAccentTeal)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 16f
                    setColor(Color.parseColor("#FF111827"))
                    setStroke(1, Color.parseColor("#2694A3B8"))
                }
                setPadding(22, 18, 22, 18)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
                setOnClickListener {
                    destinoPersonalizado = r
                    tvDestinoPersonalizado.text = "↳ $r"
                    tvLog.text = "✓ Destino seleccionado:\n↳ $r"
                    dialog.dismiss()
                }
            }
            listaLayout.addView(item)
        }

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
            addView(listaLayout)
        }
        card.addView(scroll)

        val filaPie = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val btnCerrar = Button(this).apply {
            text = "Cerrar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(colorTextSecondary)
            background = crearFondoGlass(16f, Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 86)
            setPadding(28, 0, 28, 0)
            setOnClickListener { dialog.dismiss() }
        }
        filaPie.addView(btnCerrar)
        card.addView(filaPie)

        dialog.show()
    }

    private sealed class RespuestaPassword {
        data class Extraer(val password: String, val aplicarATodos: Boolean) : RespuestaPassword()
        object Omitir : RespuestaPassword()
        object Cancelar : RespuestaPassword()
    }

    private data class ResultadoExtraccion(
        val archivos: List<File>,
        val requierePassword: Boolean = false,
        val error: String? = null
    )

    private fun abrirArchivoConFormatos(
        inStream: IInStream,
        archivo: File,
        password: String?
    ): IInArchive {
        val intentos = mutableListOf<ArchiveFormat?>(null)
        if (archivo.extension.lowercase() in listOf("rar", "exe")) {
            intentos.add(ArchiveFormat.RAR5)
            intentos.add(ArchiveFormat.RAR)
        }
        var ultimoError: Exception? = null
        for (formato in intentos) {
            try {
                return if (password.isNullOrEmpty()) {
                    SevenZip.openInArchive(formato, inStream)
                } else {
                    SevenZip.openInArchive(formato, inStream, password)
                }
            } catch (e: Exception) {
                ultimoError = e
            }
        }
        throw ultimoError ?: SevenZipException("No se pudo abrir el archivo.")
    }

    private fun extraerConSevenZip(
        archivo: File,
        destDir: File,
        password: String?,
        onProgress: (Int) -> Unit
    ): ResultadoExtraccion {
        val extraidos = mutableListOf<File>()
        var raf: RandomAccessFile? = null
        var inArchive: IInArchive? = null

        return try {
            if (!destDir.exists()) destDir.mkdirs()
            raf = RandomAccessFile(archivo, "r")
            val inStream = RandomAccessFileInStream(raf)
            inArchive = abrirArchivoConFormatos(inStream, archivo, password)

            val totalItems = inArchive.numberOfItems
            var totalBytes = 0L
            for (i in 0 until totalItems) {
                val isFolder = (inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean) ?: false
                if (!isFolder) {
                    val sz = (inArchive.getProperty(i, PropID.SIZE) as? Long) ?: 0L
                    if (sz > 0) totalBytes += sz
                }
            }
            if (totalBytes <= 0L) totalBytes = archivo.length().coerceAtLeast(1L)

            var writtenBytes = 0L
            var lastReportedPct = -1
            var falloPassword = false

            for (i in 0 until totalItems) {
                val isFolder = (inArchive.getProperty(i, PropID.IS_FOLDER) as? Boolean) ?: false
                val path = (inArchive.getProperty(i, PropID.PATH) as? String) ?: "archivo_$i"
                val outFile = File(destDir, path)

                if (isFolder) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    val result = FileOutputStream(outFile).use { fos ->
                        val callback = ISequentialOutStream { data ->
                            fos.write(data)
                            writtenBytes += data.size
                            val pct = ((writtenBytes * 100) / totalBytes).toInt().coerceIn(0, 99)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onProgress(pct)
                            }
                            data.size
                        }
                        if (password.isNullOrEmpty()) {
                            inArchive.extractSlow(i, callback)
                        } else {
                            inArchive.extractSlow(i, callback, password)
                        }
                    }

                    if (result != ExtractOperationResult.OK) {
                        if (result == ExtractOperationResult.WRONG_PASSWORD ||
                            result == ExtractOperationResult.DATAERROR
                        ) {
                            falloPassword = true
                            break
                        }
                    } else {
                        extraidos.add(outFile)
                    }
                }
            }

            if (falloPassword) {
                ResultadoExtraccion(emptyList(), requierePassword = true, error = "Contraseña requerida o incorrecta")
            } else {
                onProgress(100)
                ResultadoExtraccion(extraidos)
            }
        } catch (e: Exception) {
            val msg = e.message?.lowercase() ?: ""
            val esRarOExe = archivo.extension.lowercase() in listOf("rar", "exe")
            val esPass = msg.contains("password") ||
                msg.contains("encrypted") ||
                msg.contains("wrong") ||
                msg.contains("open") ||
                (password.isNullOrEmpty() && esRarOExe)

            ResultadoExtraccion(
                archivos = emptyList(),
                requierePassword = esPass,
                error = if (esPass) "Contraseña requerida o formato SFX cifrado" else (e.message ?: "Error al extraer")
            )
        } finally {
            try { inArchive?.close() } catch (_: Exception) {}
            try { raf?.close() } catch (_: Exception) {}
        }
    }

    private suspend fun pedirPasswordDialog(
        nombreArchivo: String,
        mostrarAplicarTodos: Boolean
    ): RespuestaPassword =
        withContext(Dispatchers.Main) {
            val deferred = CompletableDeferred<RespuestaPassword>()

            val card = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = crearFondoDialog()
                setPadding(46, 40, 46, 34)
            }

            card.addView(TextView(this@MainActivity).apply {
                text = "Archivo protegido"
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(colorTextPrimary)
            })

            card.addView(TextView(this@MainActivity).apply {
                text = "Ingrese la contraseña para:\n◇ $nombreArchivo"
                textSize = 12.5f
                setTextColor(colorTextSecondary)
                setPadding(0, 8, 0, 22)
            })

            val input = EditText(this@MainActivity).apply {
                hint = "Contraseña"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setTextColor(colorTextPrimary)
                setHintTextColor(colorTextSecondary)
                textSize = 14f
                background = crearFondoInput(18f)
                setPadding(24, 18, 24, 18)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 14 }
            }

            val cbVerPassword = CheckBox(this@MainActivity).apply {
                text = "Ver contraseña"
                textSize = 12.5f
                setTextColor(colorTextSecondary)
                buttonTintList = ColorStateList.valueOf(colorAccentTeal)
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

            val cbTodos = CheckBox(this@MainActivity).apply {
                text = "Aplicar contraseña para todos"
                textSize = 12.5f
                setTextColor(colorTextPrimary)
                buttonTintList = ColorStateList.valueOf(colorAccentBlue)
                visibility = if (mostrarAplicarTodos) View.VISIBLE else View.GONE
                setPadding(0, 4, 0, 14)
            }

            val filaBotones = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, 14, 0, 0)
            }

            val dialog = AlertDialog.Builder(this@MainActivity)
                .setView(card)
                .setCancelable(false)
                .create()
            dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

            val btnCancelar = Button(this@MainActivity).apply {
                text = "Cancelar"
                isAllCaps = false
                textSize = 12.5f
                setTextColor(Color.parseColor("#F87171"))
                background = crearFondoGlass(18f, Color.parseColor("#40F87171"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, 92
                ).apply { marginEnd = 10 }
                setPadding(24, 0, 24, 0)
                setOnClickListener {
                    dialog.dismiss()
                    deferred.complete(RespuestaPassword.Cancelar)
                }
            }

            val btnOmitir = Button(this@MainActivity).apply {
                text = "Omitir"
                isAllCaps = false
                textSize = 12.5f
                setTextColor(colorTextSecondary)
                background = crearFondoGlass(18f, Color.parseColor("#3394A3B8"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, 92
                ).apply { marginEnd = 10 }
                setPadding(24, 0, 24, 0)
                setOnClickListener {
                    dialog.dismiss()
                    deferred.complete(RespuestaPassword.Omitir)
                }
            }

            val btnExtraer = Button(this@MainActivity).apply {
                text = "Extraer"
                isAllCaps = false
                textSize = 12.5f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(colorTextPrimary)
                background = crearBotonPrincipal(18f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, 92
                )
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
            }

            filaBotones.addView(btnCancelar)
            filaBotones.addView(btnOmitir)
            filaBotones.addView(btnExtraer)

            card.addView(input)
            card.addView(cbVerPassword)
            card.addView(cbTodos)
            card.addView(filaBotones)

            dialog.show()
            deferred.await()
        }

    private fun quitarItemDeLista(archivo: File) {
        val norm = normalizarRuta(archivo.absolutePath)
        val item = archivosSeleccionados.find { normalizarRuta(it.file.absolutePath) == norm }
        if (item != null) {
            contenedorArchivos.removeView(item.rowView)
            archivosSeleccionados.remove(item)
            actualizarVisibilidadLista()
        }
    }

    private fun actualizarVisibilidadLista() {
        scrollArchivos.visibility = if (archivosSeleccionados.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun agregarItemArchivoUI(archivo: File) {
        val fila = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = crearFondoInput(16f)
            setPadding(14, 6, 14, 6)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 6 }
        }

        val cb = CheckBox(this).apply {
            isChecked = true
            buttonTintList = ColorStateList.valueOf(colorAccentBlue)
        }

        val tv = TextView(this).apply {
            text = "◇  ${archivo.name}"
            setTextColor(colorTextPrimary)
            textSize = 11.5f
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        fila.addView(cb)
        fila.addView(tv)
        contenedorArchivos.addView(fila)
        archivosSeleccionados.add(ItemArchivo(archivo, cb, fila))
    }

    private fun resolverRutaDesdeArchivoUri(uri: Uri): String? {
        return try {
            val docId = DocumentsContract.getDocumentId(uri)
            val split = docId.split(":")
            if (split.size >= 2 && split[0].equals("primary", ignoreCase = true)) {
                return normalizarRuta("${Environment.getExternalStorageDirectory()}/${split[1]}")
            }
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nombre = c.getString(0)
                    val enDescargas = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), nombre)
                    if (enDescargas.exists()) return normalizarRuta(enDescargas.absolutePath)
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun crearFondoDialog(): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 36f
            setColor(colorDialogBg)
            setStroke(2, Color.parseColor("#4D38BDF8"))
        }
    }

    private fun crearFondoGlass(radius: Float, strokeColor: Int = colorGlassStroke): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(colorGlassFill)
            setStroke(1, strokeColor)
        }
    }

    private fun crearFondoInput(radius: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(colorGlassInput)
            setStroke(1, Color.parseColor("#2694A3B8"))
        }
    }

    private fun crearBotonPrincipal(radius: Float): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#0D9488"))
        ).apply {
            cornerRadius = radius
            setStroke(1, Color.parseColor("#6638BDF8"))
        }
    }

    private fun pedirPermisoAlmacenamiento() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }
        }
    }
}
