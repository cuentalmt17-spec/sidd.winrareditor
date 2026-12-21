package com.sidd.winrareditor

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.tabs.TabLayout
import com.sidd.winrareditor.ui.Dialogs
import com.sidd.winrareditor.ui.RespuestaPassword
import com.sidd.winrareditor.ui.UiTheme
import com.sidd.winrareditor.utils.ArchiveExtractor
import com.sidd.winrareditor.utils.FileTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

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

    private var tabActual = 0
    private val prefs by lazy { getSharedPreferences("sidd_winrar_prefs", Context.MODE_PRIVATE) }

    private var ultimaCarpetaNavegada: String
        get() = ArchiveExtractor.normalizarRuta(prefs.getString("ultima_carpeta", "/sdcard/Download") ?: "/sdcard/Download")
        set(value) = prefs.edit().putString("ultima_carpeta", ArchiveExtractor.normalizarRuta(value)).apply()

    private var destinoPersonalizado: String
        get() = ArchiveExtractor.normalizarRuta(prefs.getString("destino_personalizado", "/sdcard/Download") ?: "/sdcard/Download")
        set(value) {
            val limpia = ArchiveExtractor.normalizarRuta(value)
            prefs.edit().putString("destino_personalizado", limpia).apply()
            guardarRutaEnHistorial(limpia)
        }

    private var modoDestino: Int
        get() = prefs.getInt("modo_destino", 0)
        set(value) = prefs.edit().putInt("modo_destino", value).apply()

    private data class ItemArchivo(val file: File, val checkBox: CheckBox, val rowView: View)
    private val archivosSeleccionados = mutableListOf<ItemArchivo>()
    private var passwordGlobal: String? = null

    private val pickFilesSistema = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            var agregados = 0
            var primero: File? = null
            for (uri in uris) {
                val ruta = ArchiveExtractor.resolverRutaDesdeArchivoUri(this, uri) ?: continue
                val f = File(ruta)
                if (archivosSeleccionados.none { ArchiveExtractor.normalizarRuta(it.file.absolutePath) == ruta }) {
                    if (primero == null) primero = f
                    agregarItemArchivoUI(f)
                    agregados++
                }
            }
            primero?.let {
                val parent = ArchiveExtractor.normalizarRuta(it.parent ?: it.absolutePath)
                etRuta.setText(ArchiveExtractor.normalizarRuta(it.absolutePath))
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
                intArrayOf(Color.parseColor("#0A111D"), UiTheme.bgDark, Color.parseColor("#04070B"))
            )
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 52, 40, 40)
        }
        rootOuter.addView(root)

        // Header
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
            setTextColor(UiTheme.textPrimary)
            letterSpacing = 0.12f
        })
        header.addView(TextView(this).apply {
            text = "ARCHIVE EDITOR · v${BuildConfig.VERSION_NAME}"
            textSize = 10f
            setTextColor(UiTheme.accentBlue)
            letterSpacing = 0.18f
        })
        headerRow.addView(header)
        headerRow.addView(Button(this).apply {
            text = "Actualizar"
            isAllCaps = false
            textSize = 12f
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearFondoGlass(22f, Color.parseColor("#4D2DD4BF"))
            setPadding(24, 10, 26, 10)
            UiTheme.aplicarIcono(this@MainActivity, this, R.drawable.ic_refresh_minimal, sizeDp = 16, paddingDp = 6)
            setOnClickListener {
                tvLog.text = "↻ Buscando actualización..."
                lifecycleScope.launch {
                    Updater.checkAndUpdate(this@MainActivity, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME) {
                        tvLog.text = it
                    }
                }
            }
        })
        root.addView(headerRow)

        // Tabs
        val tabs = TabLayout(this).apply {
            background = UiTheme.crearFondoGlass(26f)
            setTabTextColors(UiTheme.textSecondary, UiTheme.textPrimary)
            setSelectedTabIndicatorColor(UiTheme.accentBlue)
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

        // Tarjeta Ubicación
        val cardUbicacion = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoGlass(30f)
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
            setTextColor(UiTheme.textSecondary)
            letterSpacing = 0.16f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        filaTopUbic.addView(TextView(this).apply {
            text = "Limpiar lista"
            textSize = 11f
            setTextColor(UiTheme.accentBlue)
            UiTheme.aplicarIcono(this@MainActivity, this, R.drawable.ic_trash_minimal, sizeDp = 14, paddingDp = 5)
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
            setTextColor(UiTheme.accentBlue)
            setPadding(0, 6, 0, 10)
        }
        cardUbicacion.addView(tvRutaActual)

        etRuta = EditText(this).apply {
            hint = "Ruta de carpeta o archivo"
            setText(ultimaCarpetaNavegada)
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 12f
            background = UiTheme.crearFondoInput(18f)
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
        filaBotones.addView(Button(this).apply {
            text = "Explorar"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearFondoGlass(20f, Color.parseColor("#4D38BDF8"))
            layoutParams = LinearLayout.LayoutParams(0, 96, 1f).apply { marginEnd = 8 }
            setPadding(24, 0, 24, 0)
            UiTheme.aplicarIcono(this@MainActivity, this, R.drawable.ic_folder_minimal, sizeDp = 17, paddingDp = 8)
            setOnClickListener {
                Dialogs.abrirExplorador(this@MainActivity, File(ultimaCarpetaNavegada), soloCarpetas = false) { dir, sel ->
                    val rutaLimpia = ArchiveExtractor.normalizarRuta(dir.absolutePath)
                    ultimaCarpetaNavegada = rutaLimpia
                    etRuta.setText(rutaLimpia)
                    tvRutaActual.text = "▸ $rutaLimpia"
                    guardarRutaEnHistorial(rutaLimpia)

                    val aAgregar = sel.ifEmpty {
                        dir.listFiles()?.filter { it.isFile && it.extension.lowercase() in ArchiveExtractor.extsComprimidos } ?: emptyList()
                    }
                    var nuevos = 0
                    for (f in aAgregar) {
                        val norm = ArchiveExtractor.normalizarRuta(f.absolutePath)
                        if (archivosSeleccionados.none { ArchiveExtractor.normalizarRuta(it.file.absolutePath) == norm }) {
                            agregarItemArchivoUI(File(norm))
                            nuevos++
                        }
                    }
                    actualizarVisibilidadLista()
                    tvLog.text = "✓ Agregados $nuevos archivo(s) desde:\n↳ $rutaLimpia"
                }
            }
        })
        filaBotones.addView(Button(this).apply {
            text = "Selector Android"
            isAllCaps = false
            textSize = 12.5f
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearFondoGlass(20f, Color.parseColor("#402DD4BF"))
            layoutParams = LinearLayout.LayoutParams(0, 96, 1f).apply { marginStart = 8 }
            setPadding(20, 0, 20, 0)
            UiTheme.aplicarIcono(this@MainActivity, this, R.drawable.ic_archive_minimal, sizeDp = 17, paddingDp = 8)
            setOnClickListener { pickFilesSistema.launch(arrayOf("*/*")) }
        })
        cardUbicacion.addView(filaBotones)

        contenedorArchivos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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

        // Tarjeta Destino
        layoutDestino = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoGlass(26f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        layoutDestino.addView(TextView(this).apply {
            text = "DÓNDE GUARDAR EXTRAÍDOS"
            textSize = 9.5f
            setTextColor(UiTheme.textSecondary)
            letterSpacing = 0.14f
            setPadding(0, 0, 0, 8)
        })

        rgDestino = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        val rbPropia = crearRadio("Propia carpeta")
        val rbMisma = crearRadio("Misma carpeta")
        val rbElegir = crearRadio("Elegir ruta")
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
            setTextColor(UiTheme.accentTeal)
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        filaDestinoExtra.addView(tvDestinoPersonalizado)
        filaDestinoExtra.addView(Button(this).apply {
            text = "Cambiar"
            isAllCaps = false
            textSize = 11f
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#4D38BDF8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 74).apply { marginStart = 8 }
            setPadding(16, 0, 18, 0)
            UiTheme.aplicarIcono(this@MainActivity, this, R.drawable.ic_folder_minimal, sizeDp = 15, paddingDp = 6)
            setOnClickListener {
                Dialogs.abrirExplorador(this@MainActivity, File(destinoPersonalizado), soloCarpetas = true) { dir, _ ->
                    val limpia = ArchiveExtractor.normalizarRuta(dir.absolutePath)
                    destinoPersonalizado = limpia
                    tvDestinoPersonalizado.text = "↳ $limpia"
                    tvLog.text = "✓ Destino guardado:\n↳ $limpia"
                }
            }
        })
        filaDestinoExtra.addView(Button(this).apply {
            text = "Guardadas"
            isAllCaps = false
            textSize = 11f
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearFondoGlass(16f, Color.parseColor("#402DD4BF"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 74).apply { marginStart = 6 }
            setPadding(16, 0, 18, 0)
            UiTheme.aplicarIcono(this@MainActivity, this, R.drawable.ic_bookmark_minimal, sizeDp = 15, paddingDp = 6)
            setOnClickListener {
                Dialogs.mostrarHistorialDestinos(this@MainActivity, obtenerHistorialDestinos()) { r ->
                    destinoPersonalizado = r
                    tvDestinoPersonalizado.text = "↳ $r"
                    tvLog.text = "✓ Destino seleccionado:\n↳ $r"
                }
            }
        })
        layoutDestino.addView(filaDestinoExtra)

        when (modoDestino) {
            1 -> rgDestino.check(rbMisma.id)
            2 -> rgDestino.check(rbElegir.id)
            else -> rgDestino.check(rbPropia.id)
        }
        rgDestino.setOnCheckedChangeListener { _, checkedId ->
            modoDestino = when (checkedId) {
                rbMisma.id -> 1
                rbElegir.id -> 2
                else -> 0
            }
            filaDestinoExtra.visibility = if (modoDestino == 2) View.VISIBLE else View.GONE
        }
        root.addView(layoutDestino)

        // Inputs extra
        etNombreBase = EditText(this).apply {
            hint = "Renombrar (opcional, ej. Goku black)"
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 13f
            background = UiTheme.crearFondoGlass(22f)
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
            setTextColor(UiTheme.textSecondary)
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            setPadding(6, 0, 0, 14)
        }
        root.addView(cbEliminarAlExtraer)

        etTamanoMB = EditText(this).apply {
            hint = "Tamaño por parte en MB (ej. 1024 = 1GB)"
            setText("1024")
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 13f
            background = UiTheme.crearFondoGlass(22f)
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
            setTextColor(UiTheme.textPrimary)
            visibility = View.GONE
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            setPadding(6, 0, 0, 14)
        }
        root.addView(cbBorrarPartes)

        // Botones de acción
        btnAccion = Button(this).apply {
            text = "EXTRAER"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearBotonPrincipal(24f)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 114).apply {
                bottomMargin = 16
            }
        }
        root.addView(btnAccion)

        btnUnir = Button(this).apply {
            text = "Unir partes (.part.00 / .001)"
            isAllCaps = false
            setTextColor(UiTheme.accentBlue)
            background = UiTheme.crearFondoGlass(22f, Color.parseColor("#4D38BDF8"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 102).apply {
                bottomMargin = 16
            }
        }
        root.addView(btnUnir)

        // Progreso
        layoutProgresoExtraccion = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = UiTheme.crearFondoGlass(22f, Color.parseColor("#4038BDF8"))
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
            setTextColor(UiTheme.accentTeal)
            setPadding(0, 0, 0, 10)
        }
        barraProgresoExtraccion = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#3394A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 14)
        }
        layoutProgresoExtraccion.addView(tvProgresoExtraccion)
        layoutProgresoExtraccion.addView(barraProgresoExtraccion)
        root.addView(layoutProgresoExtraccion)

        // Consola
        val cardLog = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoGlass(26f)
            setPadding(26, 22, 26, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        tvLog = TextView(this).apply {
            text = "Listo. Toca 'Explorar' para ver solo archivos comprimidos."
            setTextColor(UiTheme.textSecondary)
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
                layoutDestino.visibility = if (tabActual == 0) View.VISIBLE else View.GONE
                etNombreBase.visibility = if (tabActual != 1) View.VISIBLE else View.GONE
                cbEliminarAlExtraer.visibility = if (tabActual == 0) View.VISIBLE else View.GONE
                etTamanoMB.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                cbBorrarPartes.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                btnUnir.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                btnAccion.text = when (tabActual) {
                    1 -> "PARTIR ARCHIVO"
                    2 -> "ANALIZAR CARPETA MKV"
                    else -> "EXTRAER"
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        btnAccion.setOnClickListener { ejecutarAccionPrincipal() }
        btnUnir.setOnClickListener { ejecutarUnirPartes() }

        setContentView(rootOuter)
    }

    private fun ejecutarAccionPrincipal() {
        val ruta = ArchiveExtractor.normalizarRuta(etRuta.text.toString().trim())
        val file = File(ruta)
        val marcados = archivosSeleccionados.filter { it.checkBox.isChecked }.map { it.file }

        when (tabActual) {
            0 -> {
                val base = etNombreBase.text.toString().trim()
                val eliminarOriginal = cbEliminarAlExtraer.isChecked
                val objetivo = when {
                    marcados.isNotEmpty() -> marcados
                    file.exists() && file.isDirectory ->
                        file.listFiles()?.filter { it.isFile && it.extension.lowercase() in ArchiveExtractor.extsComprimidos } ?: emptyList()
                    file.exists() && file.isFile -> listOf(file)
                    else -> {
                        tvLog.text = "× No existe la ruta: $ruta"
                        return
                    }
                }
                if (objetivo.isEmpty()) {
                    tvLog.text = "No hay archivos comprimidos para extraer en esa ubicación."
                    return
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
                        val onProgress: (Int) -> Unit = { itemPct ->
                            val globalPct = (((idx * 100) + itemPct) / totalArchivos).coerceIn(0, 100)
                            runOnUiThread {
                                barraProgresoExtraccion.progress = globalPct
                                tvProgresoExtraccion.text = "$numeroActual/$totalArchivos · $globalPct% (${f.name})"
                            }
                        }

                        var resultado = ArchiveExtractor.extraerConSevenZip(f, carpetaDestino, passAUsar, onProgress)
                        if (resultado.requierePassword) {
                            var intentos = 0
                            while (resultado.requierePassword && intentos < 3) {
                                when (val resp = Dialogs.pedirPasswordDialog(this@MainActivity, f.name, totalArchivos > 1)) {
                                    RespuestaPassword.Cancelar -> {
                                        cancelado = true
                                        sb.append("\n× Extracción cancelada por el usuario.\n")
                                        break
                                    }
                                    RespuestaPassword.Omitir -> {
                                        sb.append("— Omitido: ${f.name}\n")
                                        break
                                    }
                                    is RespuestaPassword.Extraer -> {
                                        passAUsar = resp.password
                                        if (resp.aplicarATodos) passwordGlobal = passAUsar
                                        resultado = ArchiveExtractor.extraerConSevenZip(f, carpetaDestino, passAUsar, onProgress)
                                        intentos++
                                    }
                                }
                            }
                        }
                        if (cancelado) break

                        if (resultado.archivos.isNotEmpty()) {
                            extraidos += resultado.archivos.size
                            sb.append("✓ Extraído: ${f.name} (${resultado.archivos.size} archivo(s))\n")
                            sb.append("  ↳ ${ArchiveExtractor.normalizarRuta(carpetaDestino.absolutePath)}\n")
                            if (base.isNotEmpty()) {
                                for (ex in resultado.archivos) {
                                    val res = FileTools.renombrarExtraido(ex, base)
                                    if (res.name != ex.name) {
                                        renombrados++
                                        sb.append("  ▸ ${ex.name} → ${res.name}\n")
                                    }
                                }
                            }
                            if (eliminarOriginal && f.exists() && f.delete()) {
                                eliminados++
                                sb.append("  × Original eliminado: ${f.name}\n")
                            }
                            withContext(Dispatchers.Main) { quitarItemDeLista(f) }
                        } else if (!resultado.requierePassword) {
                            sb.append("× ${f.name}: ${resultado.error ?: "No se pudo extraer"}\n")
                        }
                    }

                    withContext(Dispatchers.Main) {
                        barraProgresoExtraccion.progress = if (!cancelado) 100 else barraProgresoExtraccion.progress
                        tvProgresoExtraccion.text = if (!cancelado) "✓ Completado · 100%" else "× Cancelado"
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
                    return
                }
                val mb = etTamanoMB.text.toString().toLongOrNull() ?: 1024L
                val salida = File(archivoPartir.parentFile, "winrar - partes/Partes de ${archivoPartir.name}")
                tvLog.text = "Partiendo ${archivoPartir.name} en partes de ${mb}MB..."
                lifecycleScope.launch(Dispatchers.IO) {
                    val partes = FileTools.partirArchivo(archivoPartir, salida, mb)
                    withContext(Dispatchers.Main) {
                        tvLog.text = "✓ ${partes.size} partes creadas en:\n↳ ${ArchiveExtractor.normalizarRuta(salida.absolutePath)}"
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
                        return
                    }
                }
                val videos = fuente.filter { it.isFile && it.extension.lowercase() in listOf("mkv", "mp4", "avi", "mov") }
                tvLog.text = if (videos.isEmpty()) "Sin videos en $ruta"
                else "Videos encontrados (${videos.size}):\n" + videos.joinToString("\n") { "▸ ${it.name}" }
            }
        }
    }

    private fun ejecutarUnirPartes() {
        val file = archivosSeleccionados.firstOrNull { it.checkBox.isChecked }?.file
            ?: File(ArchiveExtractor.normalizarRuta(etRuta.text.toString().trim()))
        if (!file.exists() || !file.isFile) {
            tvLog.text = "Selecciona la primera parte (.part.00 o .001)."
            return
        }
        val borrar = cbBorrarPartes.isChecked
        tvLog.text = "Uniendo partes de ${file.name}..."
        lifecycleScope.launch(Dispatchers.IO) {
            val unido = FileTools.unirPartes(file, borrar)
            withContext(Dispatchers.Main) {
                tvLog.text = if (unido != null) {
                    "✓ Archivo unido:\n↳ ${ArchiveExtractor.normalizarRuta(unido.absolutePath)}"
                } else {
                    "× No se pudieron unir las partes."
                }
            }
        }
    }

    private fun crearRadio(texto: String) = RadioButton(this).apply {
        id = View.generateViewId()
        text = texto
        textSize = 11f
        setTextColor(UiTheme.textPrimary)
        buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
        layoutParams = RadioGroup.LayoutParams(0, RadioGroup.LayoutParams.WRAP_CONTENT, 1f)
    }

    private fun guardarRutaEnHistorial(ruta: String) {
        val limpia = ArchiveExtractor.normalizarRuta(ruta)
        val lista = obtenerHistorialDestinos().toMutableList()
        lista.removeAll { it.equals(limpia, ignoreCase = true) }
        lista.add(0, limpia)
        prefs.edit().putString("historial_rutas", JSONArray(lista.take(10)).toString()).apply()
    }

    private fun obtenerHistorialDestinos(): List<String> = try {
        val arr = JSONArray(prefs.getString("historial_rutas", "[]") ?: "[]")
        val vistas = LinkedHashSet<String>()
        for (i in 0 until arr.length()) {
            val r = ArchiveExtractor.normalizarRuta(arr.optString(i))
            if (r.isNotBlank()) vistas.add(r)
        }
        vistas.toList()
    } catch (_: Exception) {
        emptyList()
    }

    private fun quitarItemDeLista(archivo: File) {
        val norm = ArchiveExtractor.normalizarRuta(archivo.absolutePath)
        val item = archivosSeleccionados.find { ArchiveExtractor.normalizarRuta(it.file.absolutePath) == norm }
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
            background = UiTheme.crearFondoInput(16f)
            setPadding(14, 6, 14, 6)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 6 }
        }
        val cb = CheckBox(this).apply {
            isChecked = true
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
        }
        val tv = TextView(this).apply {
            text = archivo.name
            setTextColor(UiTheme.textPrimary)
            textSize = 11.5f
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            UiTheme.aplicarIcono(this@MainActivity, this, R.drawable.ic_archive_minimal, sizeDp = 16, paddingDp = 8)
        }
        fila.addView(cb)
        fila.addView(tv)
        contenedorArchivos.addView(fila)
        archivosSeleccionados.add(ItemArchivo(archivo, cb, fila))
    }

    private fun pedirPermisoAlmacenamiento() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            })
        }
    }
}
