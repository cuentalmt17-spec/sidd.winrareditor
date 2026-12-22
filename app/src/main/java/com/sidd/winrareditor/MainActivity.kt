package com.sidd.winrareditor

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.tabs.TabLayout
import com.sidd.winrareditor.ui.Dialogs
import com.sidd.winrareditor.ui.ExplorerDialog
import com.sidd.winrareditor.ui.ModoExplorador
import com.sidd.winrareditor.ui.UiTheme
import com.sidd.winrareditor.utils.ArchiveExtractor
import com.sidd.winrareditor.utils.ExtractionController
import com.sidd.winrareditor.utils.FileTools
import com.sidd.winrareditor.utils.MkvInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.File
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var tabs: TabLayout
    private lateinit var contentZone: LinearLayout
    private lateinit var tvEstadoTitulo: TextView
    private lateinit var tvLog: TextView
    private lateinit var tvRutaActual: TextView
    private lateinit var tvContadorLista: TextView
    private lateinit var etRuta: EditText
    private lateinit var etTamanoMB: EditText
    private lateinit var layoutMkvOpciones: LinearLayout
    private lateinit var etNombreMkv: EditText
    private lateinit var etTotalTemporada: EditText
    private lateinit var btnAccion: Button
    private lateinit var btnUnir: Button
    private lateinit var btnRenombrarMkv: Button
    private lateinit var btnToggleMkv: Button
    private lateinit var layoutMkvHeaderRow: LinearLayout
    private lateinit var contenedorMkvCards: LinearLayout
    private lateinit var cbBorrarPartes: CheckBox
    private lateinit var contenedorArchivos: LinearLayout
    private lateinit var layoutListaHeader: LinearLayout
    private lateinit var scrollArchivos: ScrollView
    private lateinit var barraProgresoExtraccion: ProgressBar
    private lateinit var tvProgresoExtraccion: TextView
    private lateinit var tvProgresoPct: TextView
    private lateinit var layoutProgresoExtraccion: LinearLayout
    private lateinit var layoutDestino: LinearLayout
    private lateinit var rgDestino: RadioGroup
    private lateinit var tvDestinoPersonalizado: TextView
    private lateinit var toastFlotante: TextView
    private lateinit var gestureDetector: GestureDetector

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isTabAnimating = false
    private var tabActual = 0
    private var todosMkvAbiertos = false
    private val prefs by lazy { getSharedPreferences("sidd_winrar_prefs", Context.MODE_PRIVATE) }

    // Referencias para expandir/contraer todas las tarjetas MKV y limpiar animadores
    private data class MkvCardRef(
        val card: LinearLayout,
        val body: LinearLayout,
        val chevron: TextView,
        var abierta: Boolean,
        val setEstado: (Boolean) -> Unit
    )

    private val mkvCardRefs = mutableListOf<MkvCardRef>()
    private val activePulseAnimators = mutableListOf<ObjectAnimator>()

    @Volatile
    private var extrayendo = false

    private data class EstadoTab(
        var titulo: String = "Listo",
        var log: String = "",
        var progresoVisible: Boolean = false,
        var progresoPct: Int = 0,
        var progresoTexto: String = "Preparando..."
    )

    private val estadosPorTab = arrayOf(
        EstadoTab("Listo", "Toca 'Explorar' para seleccionar tus archivos comprimidos."),
        EstadoTab("Partir/Unir", "Selecciona un archivo para partir o la primera parte (.part.00 / .001) para unir."),
        EstadoTab("MKV", "Selecciona una carpeta o archivo .mkv para analizar o renombrar en lote.")
    )

    private var ultimaCarpetaNavegada: String
        get() {
            val guardada = ArchiveExtractor.normalizarRuta(prefs.getString("ultima_carpeta", "/sdcard/Download") ?: "/sdcard/Download")
            val f = File(guardada)
            return if (f.exists() && f.isDirectory) guardada else "/sdcard/Download"
        }
        set(value) = prefs.edit().putString("ultima_carpeta", ArchiveExtractor.normalizarRuta(value)).apply()

    private fun obtenerRutaTab(tab: Int): String {
        val idx = tab.coerceIn(0, 2)
        val clave = "ruta_tab_$idx"
        val def = ultimaCarpetaNavegada
        val guardada = ArchiveExtractor.normalizarRuta(prefs.getString(clave, def) ?: def)
        val f = File(guardada)
        return when {
            f.exists() && f.isDirectory -> guardada
            f.exists() && f.isFile -> guardada
            else -> def
        }
    }

    private fun guardarRutaTab(tab: Int, ruta: String) {
        val idx = tab.coerceIn(0, 2)
        val limpia = ArchiveExtractor.normalizarRuta(ruta)
        prefs.edit().putString("ruta_tab_$idx", limpia).apply()
        val f = File(limpia)
        if (f.exists() && f.isDirectory) {
            ultimaCarpetaNavegada = limpia
        } else if (f.exists() && f.isFile) {
            f.parent?.let { ultimaCarpetaNavegada = it }
        }
    }

    private var destinoPersonalizado: String
        get() {
            val guardada = ArchiveExtractor.normalizarRuta(prefs.getString("destino_personalizado", "/sdcard/Download") ?: "/sdcard/Download")
            val f = File(guardada)
            return if (f.exists() && f.isDirectory) guardada else "/sdcard/Download"
        }
        set(value) {
            val limpia = ArchiveExtractor.normalizarRuta(value)
            prefs.edit().putString("destino_personalizado", limpia).apply()
            guardarRutaEnHistorial(limpia)
        }

    private var modoDestino: Int
        get() = prefs.getInt("modo_destino", 0)
        set(value) = prefs.edit().putInt("modo_destino", value).apply()

    private data class ItemArchivo(val file: File, val checkBox: CheckBox, var rowView: View? = null)

    private val listasPorTab = arrayOf(
        mutableListOf<ItemArchivo>(),
        mutableListOf<ItemArchivo>(),
        mutableListOf<ItemArchivo>()
    )

    private fun listaActual(): MutableList<ItemArchivo> = listasPorTab[tabActual.coerceIn(0, 2)]

    private fun modoDeTab(tab: Int): ModoExplorador = when (tab) {
        1 -> ModoExplorador.PARTES
        2 -> ModoExplorador.VIDEOS
        else -> ModoExplorador.COMPRIMIDOS
    }

    private fun depurarListaPorTab(tab: Int) {
        val idx = tab.coerceIn(0, 2)
        val modo = modoDeTab(idx)
        listasPorTab[idx].retainAll { ExplorerDialog.coincideConModo(it.file, modo) }
    }

    private val pedirNotificaciones = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* opcional */ }

    private val pickFilesSistema = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            val tabDestino = tabActual
            val modoDestinoTab = modoDeTab(tabDestino)
            var agregados = 0
            var primero: File? = null
            for (uri in uris) {
                val ruta = ArchiveExtractor.resolverRutaDesdeArchivoUri(this, uri) ?: continue
                val f = File(ruta)
                if (!ExplorerDialog.coincideConModo(f, modoDestinoTab)) continue
                if (listasPorTab[tabDestino].none { ArchiveExtractor.normalizarRuta(it.file.absolutePath) == ruta }) {
                    if (primero == null) primero = f
                    listasPorTab[tabDestino].add(ItemArchivo(f, crearCheckBoxItem(true)))
                    agregados++
                }
            }
            primero?.let {
                val parent = ArchiveExtractor.normalizarRuta(it.parent ?: it.absolutePath)
                guardarRutaTab(tabDestino, ArchiveExtractor.normalizarRuta(it.absolutePath))
                if (tabActual == tabDestino) {
                    etRuta.setText(ArchiveExtractor.normalizarRuta(it.absolutePath))
                    tvRutaActual.text = "▸ $parent"
                }
            }
            renderizarListaTab(tabDestino)
            actualizarEstadoTab(tabDestino, "Listo", "Se agregaron $agregados archivo(s). Total en lista: ${listasPorTab[tabDestino].size}.")
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::gestureDetector.isInitialized) {
            gestureDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        pedirPermisoAlmacenamiento()
        limpiarHistorialInexistente()
        if (::tvDestinoPersonalizado.isInitialized) {
            tvDestinoPersonalizado.text = "↳ $destinoPersonalizado"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configurarBarraEstadoOscura()
        pedirPermisoAlmacenamiento()
        solicitarPermisoNotificacionesSiHaceFalta()

        gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val diffX = e2.x - e1.x
                val diffY = e2.y - e1.y
                if (abs(diffX) > abs(diffY) && abs(diffX) > 120 && abs(velocityX) > 250) {
                    if (diffX < 0 && tabActual < 2) {
                        tabs.getTabAt(tabActual + 1)?.select()
                        return true
                    } else if (diffX > 0 && tabActual > 0) {
                        tabs.getTabAt(tabActual - 1)?.select()
                        return true
                    }
                }
                return false
            }
        })

        val frameRoot = FrameLayout(this)

        val rootOuter = ScrollView(this).apply {
            isFillViewport = true
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(UiTheme.bgTop, UiTheme.bgDark, Color.parseColor("#04070B"))
            )
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(38, 42, 38, 40)
        }
        rootOuter.addView(root)
        frameRoot.addView(rootOuter)

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 24)
        }

        val brandContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = 12
            }
        }

        val ivAppIcon = ImageView(this).apply {
            setImageDrawable(applicationInfo.loadIcon(packageManager))
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = UiTheme.crearCardOpaca(24f, "#FF0B1C24", "#4D38BDF8")
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(98, 98).apply {
                marginEnd = 20
            }
        }

        val headerText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        headerText.addView(TextView(this).apply {
            text = "Winrar Editor Sidd"
            textSize = 16.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            letterSpacing = 0.02f
            setSingleLine(true)
        })
        headerText.addView(TextView(this).apply {
            text = "CODE VERSION v${BuildConfig.VERSION_NAME}"
            textSize = 9.8f
            setTextColor(UiTheme.accentBlue)
            letterSpacing = 0.16f
            setPadding(0, 4, 0, 0)
            setSingleLine(true)
        })

        brandContainer.addView(ivAppIcon)
        brandContainer.addView(headerText)
        headerRow.addView(brandContainer)

        headerRow.addView(Button(this).apply {
            text = "Actualizar"
            isAllCaps = false
            textSize = 11.5f
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearCardOpaca(24f, "#FF0B1C24", "#552DD4BF")
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 80)
            setPadding(22, 0, 24, 0)
            UiTheme.aplicarIcono(this@MainActivity, this, R.drawable.ic_refresh_minimal, sizeDp = 15, paddingDp = 6)
            setOnClickListener {
                actualizarEstadoTab(tabActual, "Buscando actualización...", "Verificando la última versión disponible.")
                lifecycleScope.launch {
                    Updater.checkAndUpdate(this@MainActivity, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME) { msg: String ->
                        actualizarEstadoTab(tabActual, "Actualizador", msg)
                    }
                }
            }
        })
        root.addView(headerRow)

        tabs = TabLayout(this).apply {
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

        contentZone = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(contentZone)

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
                listaActual().clear()
                renderizarListaTab(tabActual)
                if (tabActual == 2) limpiarTarjetasMkv()
                actualizarEstadoTab(tabActual, "Lista vacía", "Toca 'Explorar' o 'Selector Android' para agregar archivos.")
            }
        })
        cardUbicacion.addView(filaTopUbic)

        val rutaInicial = obtenerRutaTab(0)
        tvRutaActual = TextView(this).apply {
            text = "▸ $rutaInicial"
            textSize = 11.5f
            setTextColor(UiTheme.accentBlue)
            setPadding(0, 6, 0, 10)
        }
        cardUbicacion.addView(tvRutaActual)

        etRuta = EditText(this).apply {
            hint = "Ruta de carpeta o archivo"
            setText(rutaInicial)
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
                val tabDestino = tabActual
                val modo = modoDeTab(tabDestino)
                val baseDir = File(obtenerRutaTab(tabDestino)).let { if (it.isFile) it.parentFile ?: File(ultimaCarpetaNavegada) else it }
                ExplorerDialog.abrirExplorador(
                    context = this@MainActivity,
                    carpetaInicial = baseDir,
                    soloCarpetas = false,
                    modo = modo
                ) { dir, sel ->
                    val rutaLimpia = ArchiveExtractor.normalizarRuta(dir.absolutePath)
                    guardarRutaTab(tabDestino, rutaLimpia)
                    if (tabActual == tabDestino) {
                        etRuta.setText(rutaLimpia)
                        tvRutaActual.text = "▸ $rutaLimpia"
                    }
                    guardarRutaEnHistorial(rutaLimpia)

                    val aAgregar = sel.ifEmpty {
                        dir.listFiles()?.filter { it.isFile && ExplorerDialog.coincideConModo(it, modo) } ?: emptyList()
                    }
                    var nuevos = 0
                    for (f in aAgregar) {
                        val norm = ArchiveExtractor.normalizarRuta(f.absolutePath)
                        if (listasPorTab[tabDestino].none { ArchiveExtractor.normalizarRuta(it.file.absolutePath) == norm }) {
                            listasPorTab[tabDestino].add(ItemArchivo(File(norm), crearCheckBoxItem(true)))
                            nuevos++
                        }
                    }
                    renderizarListaTab(tabDestino)
                    val etiqueta = when (modo) {
                        ModoExplorador.VIDEOS -> "archivo(s) .mkv"
                        ModoExplorador.PARTES -> "parte(s)/archivo(s)"
                        ModoExplorador.COMPRIMIDOS -> "archivo(s)"
                    }
                    actualizarEstadoTab(tabDestino, "Archivos agregados", "Se sumaron $nuevos $etiqueta desde:\n↳ $rutaLimpia")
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
            setOnClickListener {
                val mime = if (tabActual == 2) arrayOf("video/x-matroska") else arrayOf("*/*")
                pickFilesSistema.launch(mime)
            }
        })
        cardUbicacion.addView(filaBotones)

        layoutListaHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(4, 18, 4, 8)
        }
        layoutListaHeader.addView(TextView(this).apply {
            text = "CAPÍTULOS / ARCHIVOS"
            textSize = 9.5f
            setTextColor(UiTheme.textSecondary)
            letterSpacing = 0.14f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        tvContadorLista = TextView(this).apply {
            text = "0 listos"
            textSize = 10.5f
            setTextColor(UiTheme.accentTeal)
        }
        layoutListaHeader.addView(tvContadorLista)
        cardUbicacion.addView(layoutListaHeader)

        contenedorArchivos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollArchivos = ScrollView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                340
            )
            addView(contenedorArchivos)
        }
        cardUbicacion.addView(scrollArchivos)
        contentZone.addView(cardUbicacion)

        layoutDestino = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoGlass(26f)
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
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
                    actualizarEstadoTab(0, "Destino guardado", limpia)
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
                limpiarHistorialInexistente()
                Dialogs.mostrarHistorialDestinos(this@MainActivity, obtenerHistorialDestinos()) { r ->
                    destinoPersonalizado = r
                    tvDestinoPersonalizado.text = "↳ $r"
                    actualizarEstadoTab(0, "Destino seleccionado", r)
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
        contentZone.addView(layoutDestino)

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
        contentZone.addView(etTamanoMB)

        layoutMkvOpciones = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearFondoGlass(26f)
            setPadding(24, 18, 24, 18)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        layoutMkvOpciones.addView(TextView(this).apply {
            text = "RENOMBRADO MKV (PATRÓN x.y)"
            textSize = 9.5f
            setTextColor(UiTheme.textSecondary)
            letterSpacing = 0.14f
            setPadding(0, 0, 0, 8)
        })
        etNombreMkv = EditText(this).apply {
            hint = "Nombre base (ej. Vinland Saga)"
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 12.5f
            background = UiTheme.crearFondoInput(18f)
            setPadding(20, 14, 20, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 10 }
        }
        layoutMkvOpciones.addView(etNombreMkv)

        etTotalTemporada = EditText(this).apply {
            hint = "Total de temporada (opcional, ej. 24 para T2+)"
            setTextColor(UiTheme.textPrimary)
            setHintTextColor(UiTheme.textSecondary)
            textSize = 12f
            background = UiTheme.crearFondoInput(18f)
            setPadding(20, 14, 20, 14)
        }
        layoutMkvOpciones.addView(etTotalTemporada)
        contentZone.addView(layoutMkvOpciones)

        cbBorrarPartes = CheckBox(this).apply {
            text = "Borrar partes al terminar de unir"
            isChecked = false
            setTextColor(UiTheme.textPrimary)
            visibility = View.GONE
            buttonTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            setPadding(6, 0, 0, 14)
        }
        contentZone.addView(cbBorrarPartes)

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
        contentZone.addView(btnAccion)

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
        contentZone.addView(btnUnir)

        btnRenombrarMkv = Button(this).apply {
            text = "Renombrar MKV (x.y)"
            isAllCaps = false
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentTeal)
            background = UiTheme.crearFondoGlass(22f, Color.parseColor("#4D2DD4BF"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 102).apply {
                bottomMargin = 16
            }
        }
        contentZone.addView(btnRenombrarMkv)

        layoutProgresoExtraccion = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = UiTheme.crearCardOpaca(24f, "#FF0B1422", "#4038BDF8")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        val filaProg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 10)
        }
        tvProgresoExtraccion = TextView(this).apply {
            text = "Preparando..."
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        tvProgresoPct = TextView(this).apply {
            text = "0%"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentTeal)
            setPadding(12, 0, 0, 0)
        }
        filaProg.addView(tvProgresoExtraccion)
        filaProg.addView(tvProgresoPct)

        barraProgresoExtraccion = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            progressTintList = ColorStateList.valueOf(UiTheme.accentBlue)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#2694A3B8"))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 16)
        }
        layoutProgresoExtraccion.addView(filaProg)
        layoutProgresoExtraccion.addView(barraProgresoExtraccion)
        contentZone.addView(layoutProgresoExtraccion)

        val cardLog = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = UiTheme.crearCardOpaca(26f, "#FF0B111B", "#2694A3B8")
            setPadding(24, 20, 24, 20)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }

        layoutMkvHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 8)
        }
        tvEstadoTitulo = TextView(this).apply {
            text = estadosPorTab[0].titulo
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentTeal)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnToggleMkv = Button(this).apply {
            text = "Expandir"
            isAllCaps = false
            textSize = 10.5f
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearFondoGlass(14f, Color.parseColor("#3394A3B8"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, 66)
            setPadding(18, 0, 18, 0)
            setOnClickListener { toggleTodasTarjetasMkv() }
        }
        layoutMkvHeaderRow.addView(tvEstadoTitulo)
        layoutMkvHeaderRow.addView(btnToggleMkv)

        tvLog = TextView(this).apply {
            text = estadosPorTab[0].log
            setTextColor(UiTheme.textSecondary)
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setLineSpacing(5f, 1f)
            minHeight = 96
        }
        contenedorMkvCards = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = 6 }
        }

        cardLog.addView(layoutMkvHeaderRow)
        cardLog.addView(tvLog)
        cardLog.addView(contenedorMkvCards)
        contentZone.addView(cardLog)

        toastFlotante = TextView(this).apply {
            text = "Espera, aún se están extrayendo archivos"
            textSize = 12.5f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
            background = UiTheme.crearCardOpaca(22f, "#EE0F172A", "#8038BDF8")
            setPadding(34, 20, 34, 20)
            gravity = Gravity.CENTER
            alpha = 0f
            visibility = View.GONE
            elevation = 18f
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                bottomMargin = 110
            }
        }
        frameRoot.addView(toastFlotante)

        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                if (tab.position == tabActual) return
                animarCambioTab(tab.position)
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        btnAccion.setOnClickListener { ejecutarAccionPrincipal() }
        btnUnir.setOnClickListener { ejecutarUnirPartes() }
        btnRenombrarMkv.setOnClickListener { ejecutarRenombrarMkv() }

        renderizarListaTab(0)
        setContentView(frameRoot)
    }

    // --- Tarjetas MKV v3 con animación de parpadeo / pulso fluida en GPU ---

    private fun detenerAnimadoresPulso() {
        activePulseAnimators.forEach { it.cancel() }
        activePulseAnimators.clear()
    }

    private fun limpiarTarjetasMkv() {
        detenerAnimadoresPulso()
        mkvCardRefs.clear()
        contenedorMkvCards.removeAllViews()
        contenedorMkvCards.visibility = View.GONE
        btnToggleMkv.visibility = View.GONE
        tvLog.visibility = View.VISIBLE
        todosMkvAbiertos = false
        btnToggleMkv.text = "Expandir"
    }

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
        return TextView(this).apply {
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
        return TextView(this).apply {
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
        val fila = LinearLayout(this).apply {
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

        // Puntito con halo pulsante
        val halo = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(colorFondoHalo))
            }
            layoutParams = LinearLayout.LayoutParams(28, 28).apply { marginEnd = 14 }
        }
        val dot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(colorAcento))
            }
            layoutParams = FrameLayout.LayoutParams(14, 14, Gravity.CENTER)
            iniciarPulsoAlpha(this, minAlpha = 0.38f, duracionMs = 1050L, delayMs = badgeDelayMs)
        }
        halo.addView(dot)
        fila.addView(halo)

        val textos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textos.addView(TextView(this).apply {
            text = detalle
            textSize = 11.4f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.textPrimary)
        })
        if (!tituloInterno.isNullOrBlank()) {
            textos.addView(TextView(this).apply {
                text = tituloInterno
                textSize = 10f
                setTextColor(UiTheme.textSecondary)
                setPadding(0, 2, 0, 0)
            })
        }
        fila.addView(textos)

        if (isDefault) {
            fila.addView(
                crearBadgePulsante(
                    "DEF",
                    colorAcento,
                    colorFondoHalo,
                    colorBorde,
                    delayMs = badgeDelayMs,
                    duracionMs = 950L
                )
            )
        }
        if (isForced) {
            fila.addView(
                crearBadgePulsante(
                    "FORZ",
                    "#FBBF24",
                    "#26FBBF24",
                    "#80FBBF24",
                    delayMs = 120L,
                    duracionMs = 750L
                )
            )
        }

        return fila
    }

    private fun toggleTodasTarjetasMkv() {
        todosMkvAbiertos = !todosMkvAbiertos
        mkvCardRefs.forEach { it.setEstado(todosMkvAbiertos) }
        btnToggleMkv.text = if (todosMkvAbiertos) "Contraer" else "Expandir"
    }

    private fun mostrarTarjetasMkvAnimadas(resultados: List<MkvInspector.MkvInfo>) {
        detenerAnimadoresPulso()
        mkvCardRefs.clear()
        contenedorMkvCards.removeAllViews()

        estadosPorTab[2].titulo = "MKV analizados (${resultados.size})"
        estadosPorTab[2].log = ""
        tvEstadoTitulo.text = estadosPorTab[2].titulo
        tvLog.visibility = View.GONE
        contenedorMkvCards.visibility = View.VISIBLE
        btnToggleMkv.visibility = if (resultados.isNotEmpty()) View.VISIBLE else View.GONE
        todosMkvAbiertos = false
        btnToggleMkv.text = "Expandir"

        resultados.forEachIndexed { index, info ->
            val card = LinearLayout(this).apply {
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

            // Cabecera clicable
            val head = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(20, 18, 20, 18)
            }

            val epBox = TextView(this).apply {
                text = extraerCodigoEpisodio(info.file.name)
                textSize = 11f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.accentBlue)
                gravity = Gravity.CENTER
                background = UiTheme.crearCardOpaca(16f, "#1E38BDF8", "#6038BDF8")
                layoutParams = LinearLayout.LayoutParams(76, 76).apply { marginEnd = 16 }
            }

            val headInfo = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            headInfo.addView(TextView(this).apply {
                text = info.file.name
                textSize = 13.2f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(UiTheme.textPrimary)
                setSingleLine(true)
            })
            headInfo.addView(TextView(this).apply {
                text = if (info.error != null) "Error al leer MKV" else info.meta.replace("·", "•")
                textSize = 10.4f
                setTextColor(if (info.error != null) Color.parseColor("#F87171") else UiTheme.textSecondary)
                setPadding(0, 3, 0, 0)
                setSingleLine(true)
            })

            val chevron = TextView(this).apply {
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

            head.addView(epBox)
            head.addView(headInfo)
            head.addView(chevron)
            card.addView(head)

            // Cuerpo desplegable
            val body = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(20, 0, 20, 18)
            }

            val divisor = View(this).apply {
                setBackgroundColor(Color.parseColor("#1E94A3B8"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    1
                ).apply { bottomMargin = 14 }
            }
            body.addView(divisor)

            val trackViews = mutableListOf<View>()

            if (info.error != null) {
                body.addView(TextView(this).apply {
                    text = info.error
                    textSize = 11f
                    setTextColor(Color.parseColor("#F87171"))
                })
            } else {
                // Píldoras de resumen
                val pillRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, 0, 0, 14)
                }
                val vLabel = if (info.videos.size == 1) "1 Video" else "${info.videos.size} Videos"
                val aLabel = if (info.audios.size == 1) "1 Audio" else "${info.audios.size} Audios"
                val sLabel = if (info.subs.size == 1) "1 Sub" else "${info.subs.size} Subs"
                pillRow.addView(crearPildoraResumen(vLabel, "#38BDF8", "#1F38BDF8", "#4838BDF8"))
                pillRow.addView(crearPildoraResumen(aLabel, "#2DD4BF", "#1F2DD4BF", "#482DD4BF"))
                pillRow.addView(crearPildoraResumen(sLabel, "#C084FC", "#1FC084FC", "#48C084FC"))
                body.addView(pillRow)

                // Pistas de video
                info.videos.forEachIndexed { i, v ->
                    val res = if (v.width > 0 && v.height > 0) "${v.width}×${v.height}" else "?"
                    val codec = MkvInspector.nombreCodec(v.codecId)
                    val fila = crearFilaPistaV3(
                        "#38BDF8", "#2E38BDF8", "#3D38BDF8",
                        "$codec · $res", v.nombre, v.isDefault, v.isForced,
                        badgeDelayMs = i * 90L
                    )
                    trackViews.add(fila)
                    body.addView(fila)
                }

                // Pistas de audio
                info.audios.forEachIndexed { i, a ->
                    val lang = MkvInspector.nombreIdioma(a.idioma)
                    val codec = MkvInspector.nombreCodec(a.codecId)
                    val ch = MkvInspector.canalesTexto(a.channels)
                    val hz = if (a.sampleRate > 0) "${(a.sampleRate / 1000).toInt()} kHz" else ""
                    val specs = listOf(codec, ch, hz).filter { it.isNotBlank() }.joinToString(" ")
                    val fila = crearFilaPistaV3(
                        "#2DD4BF", "#2E2DD4BF", "#3D2DD4BF",
                        "$lang · $specs", a.nombre, a.isDefault, a.isForced,
                        badgeDelayMs = 200L + i * 90L
                    )
                    trackViews.add(fila)
                    body.addView(fila)
                }

                // Pistas de subtítulos
                info.subs.forEachIndexed { i, s ->
                    val lang = MkvInspector.nombreIdioma(s.idioma)
                    val codec = MkvInspector.nombreCodec(s.codecId)
                    val fila = crearFilaPistaV3(
                        "#A78BFA", "#2EA78BFA", "#3DA78BFA",
                        "$lang · $codec", s.nombre, s.isDefault, s.isForced,
                        badgeDelayMs = 400L + i * 90L
                    )
                    trackViews.add(fila)
                    body.addView(fila)
                }

                if (!info.nombreSugerido.isNullOrBlank()) {
                    val renameBox = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 16f
                            setColor(Color.parseColor("#1438BDF8"))
                            setStroke(1, Color.parseColor("#6638BDF8"), 10f, 8f)
                        }
                        setPadding(18, 13, 18, 13)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = 4 }
                    }
                    renameBox.addView(TextView(this).apply {
                        text = "Nuevo nombre"
                        textSize = 10.2f
                        setTextColor(Color.parseColor("#7DD3FC"))
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    renameBox.addView(TextView(this).apply {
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
                card.background = UiTheme.crearCardOpaca(
                    26f,
                    "#FF0C1521",
                    if (abrir) "#6B2DD4BF" else "#2894A3B8"
                )
                chevron.animate()
                    .rotation(if (abrir) 180f else 0f)
                    .setDuration(240L)
                    .setInterpolator(DecelerateInterpolator(1.3f))
                    .start()
                chevron.setTextColor(if (abrir) UiTheme.accentBlue else UiTheme.textSecondary)

                if (abrir) {
                    body.visibility = View.VISIBLE
                    trackViews.forEachIndexed { ti, tv ->
                        tv.alpha = 0f
                        tv.translationX = -16f
                        tv.animate()
                            .alpha(1f)
                            .translationX(0f)
                            .setStartDelay((ti * 38L).coerceAtMost(240L))
                            .setDuration(220L)
                            .setInterpolator(DecelerateInterpolator(1.4f))
                            .start()
                    }
                } else {
                    body.visibility = View.GONE
                }
            }

            ref = MkvCardRef(card, body, chevron, false, aplicarEstado)
            mkvCardRefs.add(ref)

            head.setOnClickListener {
                aplicarEstado(!ref.abierta)
            }

            // Abrir solo la primera tarjeta por defecto
            if (index == 0) {
                aplicarEstado(true)
            }

            contenedorMkvCards.addView(card)

            val delay = (index.coerceAtMost(10) * 55L)
            card.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setStartDelay(delay)
                .setDuration(280L)
                .setInterpolator(DecelerateInterpolator(1.4f))
                .withLayer()
                .start()
        }
    }

    private fun obtenerVideosMkvActuales(ruta: String, file: File, marcados: List<File>): List<File> {
        val fuente = when {
            marcados.isNotEmpty() -> marcados
            file.exists() && file.isDirectory -> file.listFiles()?.toList() ?: emptyList()
            file.exists() && file.isFile -> listOf(file)
            else -> emptyList()
        }
        return fuente
            .filter { it.isFile && it.extension.equals("mkv", ignoreCase = true) }
            .sortedBy { it.name.lowercase() }
    }

    private fun construirNombreMkv(baseName: String, archivo: File, totalTemporada: String): String {
        val patron = Regex("""(\d+)\.(\d+)""")
        val match = patron.find(archivo.nameWithoutExtension)
        val ext = archivo.extension.lowercase()
        if (match == null) {
            return "$baseName ${archivo.nameWithoutExtension}.$ext"
        }
        val temporada = match.groupValues[1].toIntOrNull() ?: 1
        val episodio = match.groupValues[2]
        val sufijoTotal = if (temporada >= 2 && totalTemporada.isNotBlank()) "[$totalTemporada]" else ""
        return "$baseName $temporada.$episodio$sufijoTotal.$ext"
    }

    private fun ejecutarRenombrarMkv() {
        val baseName = etNombreMkv.text.toString().trim()
        if (baseName.isEmpty()) {
            limpiarTarjetasMkv()
            actualizarEstadoTab(2, "Falta nombre base", "Escribí un nombre base (ej. Vinland Saga) antes de renombrar.")
            return
        }
        val ruta = ArchiveExtractor.normalizarRuta(etRuta.text.toString().trim())
        guardarRutaTab(2, ruta)
        val file = File(ruta)
        val marcados = listaActual().filter { it.checkBox.isChecked }.map { it.file }
        val videos = obtenerVideosMkvActuales(ruta, file, marcados)
        if (videos.isEmpty()) {
            limpiarTarjetasMkv()
            actualizarEstadoTab(2, "Sin MKV", "No hay archivos .mkv seleccionados o en $ruta")
            return
        }
        val totalTemp = etTotalTemporada.text.toString().trim()

        lifecycleScope.launch(Dispatchers.IO) {
            val cambios = mutableListOf<String>()
            val listaTab2 = listasPorTab[2]
            for (original in videos) {
                val destinoNombre = construirNombreMkv(baseName, original, totalTemp)
                val destinoFile = FileTools.renombrarExtraido(original, destinoNombre)
                val ok = original.renameTo(destinoFile)
                if (ok) {
                    cambios.add("✓ ${original.name} → ${destinoFile.name}")
                    val idx = listaTab2.indexOfFirst {
                        ArchiveExtractor.normalizarRuta(it.file.absolutePath) == ArchiveExtractor.normalizarRuta(original.absolutePath)
                    }
                    if (idx >= 0) {
                        val cbPrev = listaTab2[idx].checkBox
                        listaTab2[idx] = ItemArchivo(destinoFile, cbPrev)
                    }
                } else {
                    cambios.add("✕ ${original.name}")
                }
            }
            runOnUiThread {
                limpiarTarjetasMkv()
                renderizarListaTab(2)
                actualizarEstadoTab(
                    2,
                    "Renombrado MKV (${cambios.count { it.startsWith("✓") }}/${videos.size})",
                    cambios.joinToString("\n")
                )
            }
        }
    }

    private fun mostrarCartelFlotante(mensaje: String) {
        toastFlotante.text = mensaje
        toastFlotante.animate().cancel()
        toastFlotante.visibility = View.VISIBLE
        toastFlotante.translationY = 24f
        toastFlotante.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(200L)
            .withEndAction {
                mainHandler.postDelayed({
                    toastFlotante.animate()
                        .alpha(0f)
                        .translationY(18f)
                        .setDuration(240L)
                        .withEndAction { toastFlotante.visibility = View.GONE }
                        .start()
                }, 1700L)
            }
            .start()
    }

    private fun animarCambioTab(nuevoTab: Int) {
        if (isTabAnimating) return
        isTabAnimating = true
        guardarRutaTab(tabActual, etRuta.text.toString().trim())
        tabActual = nuevoTab

        val outInterpolator = AccelerateDecelerateInterpolator()
        val inInterpolator = DecelerateInterpolator(1.3f)

        contentZone.animate().cancel()
        contentZone.animate()
            .alpha(0f)
            .scaleX(0.985f)
            .scaleY(0.985f)
            .setDuration(180L)
            .setInterpolator(outInterpolator)
            .withLayer()
            .withEndAction {
                val rutaTab = obtenerRutaTab(tabActual)
                etRuta.setText(rutaTab)
                tvRutaActual.text = "▸ $rutaTab"

                layoutDestino.visibility = if (tabActual == 0) View.VISIBLE else View.GONE
                etTamanoMB.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                cbBorrarPartes.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                btnUnir.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                layoutMkvOpciones.visibility = if (tabActual == 2) View.VISIBLE else View.GONE
                btnRenombrarMkv.visibility = if (tabActual == 2) View.VISIBLE else View.GONE
                btnAccion.text = when (tabActual) {
                    1 -> "PARTIR ARCHIVO"
                    2 -> "ANALIZAR CARPETA MKV"
                    else -> "EXTRAER"
                }
                renderizarListaTab(tabActual)
                renderizarEstadoTab(tabActual)

                mainHandler.postDelayed({
                    contentZone.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(240L)
                        .setInterpolator(inInterpolator)
                        .withLayer()
                        .withEndAction { isTabAnimating = false }
                        .start()
                }, 40L)
            }
            .start()
    }

    private fun renderizarEstadoTab(tab: Int) {
        val st = estadosPorTab[tab]
        tvEstadoTitulo.text = st.titulo
        tvLog.text = st.log
        val mostrarCards = tab == 2 && contenedorMkvCards.childCount > 0
        contenedorMkvCards.visibility = if (mostrarCards) View.VISIBLE else View.GONE
        btnToggleMkv.visibility = if (mostrarCards) View.VISIBLE else View.GONE
        tvLog.visibility = if (mostrarCards) View.GONE else View.VISIBLE
        layoutProgresoExtraccion.visibility = if (st.progresoVisible) View.VISIBLE else View.GONE
        barraProgresoExtraccion.progress = st.progresoPct
        tvProgresoPct.text = "${st.progresoPct}%"
        tvProgresoExtraccion.text = st.progresoTexto
    }

    private fun actualizarEstadoTab(tab: Int, titulo: String, detalle: String) {
        val st = estadosPorTab[tab]
        st.titulo = titulo
        st.log = detalle
        runOnUiThread {
            if (tabActual == tab) {
                tvEstadoTitulo.text = titulo
                tvLog.text = detalle
            }
        }
    }

    private fun actualizarProgresoTab(tab: Int, visible: Boolean, texto: String, pct: Int) {
        val st = estadosPorTab[tab]
        st.progresoVisible = visible
        st.progresoTexto = texto
        st.progresoPct = pct.coerceIn(0, 100)
        runOnUiThread {
            if (tabActual == tab) {
                layoutProgresoExtraccion.visibility = if (visible) View.VISIBLE else View.GONE
                tvProgresoExtraccion.text = st.progresoTexto
                barraProgresoExtraccion.progress = st.progresoPct
                tvProgresoPct.text = "${st.progresoPct}%"
            }
        }
    }

    private fun configurarBarraEstadoOscura() {
        window.statusBarColor = UiTheme.bgTop
        window.navigationBarColor = Color.parseColor("#04070B")
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }

    private fun ejecutarAccionPrincipal() {
        val ruta = ArchiveExtractor.normalizarRuta(etRuta.text.toString().trim())
        guardarRutaTab(tabActual, ruta)
        val file = File(ruta)
        val marcados = listaActual().filter { it.checkBox.isChecked }.map { it.file }

        when (tabActual) {
            0 -> {
                if (extrayendo) {
                    mostrarCartelFlotante("Espera, aún se están extrayendo archivos")
                    return
                }

                val objetivo = when {
                    marcados.isNotEmpty() -> marcados
                    file.exists() && file.isDirectory ->
                        file.listFiles()?.filter { it.isFile && it.extension.lowercase() in ArchiveExtractor.extsComprimidos } ?: emptyList()
                    file.exists() && file.isFile -> listOf(file)
                    else -> {
                        actualizarProgresoTab(0, false, "", 0)
                        actualizarEstadoTab(0, "Ruta no encontrada", "No existe: $ruta")
                        return
                    }
                }
                if (objetivo.isEmpty()) {
                    actualizarProgresoTab(0, false, "", 0)
                    actualizarEstadoTab(0, "Sin archivos", "No hay archivos comprimidos para extraer en esa ubicación.")
                    return
                }

                extrayendo = true
                lifecycleScope.launch(Dispatchers.IO) {
                    ExtractionController.ejecutarLote(
                        context = this@MainActivity,
                        objetivoInicial = objetivo,
                        modoDestino = modoDestino,
                        destinoPersonalizado = destinoPersonalizado,
                        onGuardarRuta = { guardarRutaEnHistorial(it) },
                        onQuitarDeLista = { quitarItemDeLista(it, 0) },
                        onProgreso = { texto, pct -> actualizarProgresoTab(0, true, texto, pct) },
                        onEstado = { titulo, detalle -> actualizarEstadoTab(0, titulo, detalle) },
                        onFinalizado = { extrayendo = false }
                    )
                }
            }
            1 -> {
                val archivoPartir = marcados.firstOrNull() ?: file
                if (!archivoPartir.exists() || !archivoPartir.isFile) {
                    actualizarEstadoTab(1, "Falta archivo", "Selecciona un archivo o escribe su ruta completa.")
                    return
                }
                val mb = etTamanoMB.text.toString().toLongOrNull() ?: 1024L
                val salida = File(archivoPartir.parentFile, "winrar - partes/Partes de ${archivoPartir.name}")
                actualizarEstadoTab(1, "Partiendo archivo...", "${archivoPartir.name} en partes de ${mb} MB.")
                actualizarProgresoTab(1, true, "Partiendo ${archivoPartir.name}", 0)

                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        val partes = FileTools.partirArchivo(archivoPartir, salida, mb) { _, escritos, total ->
                            val pct = if (total > 0) ((escritos * 100) / total).toInt() else 0
                            actualizarProgresoTab(1, true, "Partiendo ${archivoPartir.name}", pct)
                            WorkService.actualizarProgreso(this@MainActivity, "Partiendo archivo...", archivoPartir.name, pct)
                        }
                        actualizarProgresoTab(1, true, "Completado", 100)
                        actualizarEstadoTab(
                            1,
                            "Partes creadas (${partes.size})",
                            ArchiveExtractor.normalizarRuta(salida.absolutePath)
                        )
                    } finally {
                        WorkService.detener(this@MainActivity)
                    }
                }
            }
            2 -> {
                val videos = obtenerVideosMkvActuales(ruta, file, marcados)
                if (videos.isEmpty()) {
                    limpiarTarjetasMkv()
                    actualizarEstadoTab(2, "Sin MKV", "No se encontraron archivos .mkv en $ruta")
                } else {
                    limpiarTarjetasMkv()
                    actualizarEstadoTab(2, "Analizando ${videos.size} MKV...", "Leyendo pistas, títulos internos y metadatos...")
                    lifecycleScope.launch(Dispatchers.IO) {
                        val baseName = etNombreMkv.text.toString().trim()
                        val totalTemp = etTotalTemporada.text.toString().trim()
                        val resultados = videos.map { vid ->
                            val sugerido = if (baseName.isNotEmpty()) construirNombreMkv(baseName, vid, totalTemp) else null
                            MkvInspector.analizarInfo(vid, sugerido)
                        }
                        runOnUiThread {
                            if (tabActual == 2) {
                                mostrarTarjetasMkvAnimadas(resultados)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun ejecutarUnirPartes() {
        val file = listaActual().firstOrNull { it.checkBox.isChecked }?.file
            ?: File(ArchiveExtractor.normalizarRuta(etRuta.text.toString().trim()))
        if (!file.exists() || !file.isFile) {
            actualizarEstadoTab(1, "Falta primera parte", "Selecciona la primera parte (.part.00 o .001).")
            return
        }
        val borrar = cbBorrarPartes.isChecked
        actualizarEstadoTab(1, "Uniendo partes...", file.name)
        actualizarProgresoTab(1, true, "Uniendo ${file.name}", 0)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                WorkService.actualizarProgreso(this@MainActivity, "Uniendo partes...", file.name, 0)
                val unido = FileTools.unirPartes(file, borrar)
                if (unido != null) {
                    actualizarProgresoTab(1, true, "Completado", 100)
                    actualizarEstadoTab(1, "Archivo unido", ArchiveExtractor.normalizarRuta(unido.absolutePath))
                } else {
                    actualizarProgresoTab(1, false, "", 0)
                    actualizarEstadoTab(1, "Error", "No se pudieron unir las partes.")
                }
            } finally {
                WorkService.detener(this@MainActivity)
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
        val f = File(limpia)
        if (!f.exists() || !f.isDirectory) return
        val lista = obtenerHistorialDestinos().toMutableList()
        lista.removeAll { it.equals(limpia, ignoreCase = true) }
        lista.add(0, limpia)
        prefs.edit().putString("historial_rutas", JSONArray(lista.take(10)).toString()).apply()
    }

    private fun limpiarHistorialInexistente() {
        val validas = ArchiveExtractor.filtrarRutasExistentes(obtenerHistorialDestinos())
        prefs.edit().putString("historial_rutas", JSONArray(validas).toString()).apply()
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

    private fun quitarItemDeLista(archivo: File, tab: Int = tabActual) {
        val norm = ArchiveExtractor.normalizarRuta(archivo.absolutePath)
        val lista = listasPorTab[tab.coerceIn(0, 2)]
        val item = lista.find { ArchiveExtractor.normalizarRuta(it.file.absolutePath) == norm }
        if (item != null) {
            lista.remove(item)
            if (tabActual == tab) renderizarListaTab(tab)
        }
    }

    private fun crearCheckBoxItem(checked: Boolean) = CheckBox(this).apply {
        isChecked = checked
        buttonTintList = ColorStateList.valueOf(UiTheme.accentTeal)
    }

    private fun renderizarListaTab(tab: Int) {
        val idx = tab.coerceIn(0, 2)
        depurarListaPorTab(idx)
        val lista = listasPorTab[idx]
        contenedorArchivos.removeAllViews()

        for (item in lista) {
            val archivo = item.file
            val cb = item.checkBox
            (cb.parent as? ViewGroup)?.removeView(cb)
            val fila = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = UiTheme.crearCardOpaca(18f, "#FF0E1D24", "#402DD4BF")
                setPadding(16, 14, 18, 14)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = 10 }
            }
            val ivIcon = ImageView(this).apply {
                setImageResource(R.drawable.ic_archive_minimal)
                layoutParams = LinearLayout.LayoutParams(52, 52).apply { marginEnd = 14 }
                setOnClickListener { cb.isChecked = !cb.isChecked }
            }
            val info = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { cb.isChecked = !cb.isChecked }
            }
            info.addView(TextView(this).apply {
                text = archivo.name
                setTextColor(UiTheme.textPrimary)
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setSingleLine(true)
            })
            info.addView(TextView(this).apply {
                text = "${archivo.extension.uppercase()} · ${ArchiveExtractor.formatearTamano(archivo.length())}"
                setTextColor(UiTheme.accentTeal)
                textSize = 10.5f
                setPadding(0, 3, 0, 0)
            })
            fila.addView(cb)
            fila.addView(ivIcon)
            fila.addView(info)
            item.rowView = fila
            contenedorArchivos.addView(fila)
        }

        val visible = if (lista.isNotEmpty()) View.VISIBLE else View.GONE
        layoutListaHeader.visibility = visible
        scrollArchivos.visibility = visible
        val count = lista.size
        tvContadorLista.text = if (count == 1) "1 listo" else "$count listos"
    }

    private fun pedirPermisoAlmacenamiento() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            })
        }
    }

    private fun solicitarPermisoNotificacionesSiHaceFalta() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pedirNotificaciones.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onDestroy() {
        detenerAnimadoresPulso()
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
    }
}
