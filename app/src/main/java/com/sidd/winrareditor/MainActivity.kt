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
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowInsetsControllerCompat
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
    private lateinit var btnAccion: Button
    private lateinit var btnUnir: Button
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
    private lateinit var gestureDetector: GestureDetector

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isTabAnimating = false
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
    private var nombreBaseGlobal: String = ""
    private var eliminarGlobal: Boolean = false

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
            actualizarEstado("Listo para extraer", "Se agregaron $agregados archivo(s). Total en lista: ${archivosSeleccionados.size}.")
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::gestureDetector.isInitialized) {
            gestureDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configurarBarraEstadoOscura()
        pedirPermisoAlmacenamiento()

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

        // Nota 1: Icono de la app + Winrar Editor Sidd + CODE VERSION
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
                actualizarEstado("Buscando actualización...", "Verificando la última versión disponible.")
                lifecycleScope.launch {
                    Updater.checkAndUpdate(this@MainActivity, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME) {
                        actualizarEstado("Actualizador", it)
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

        // Nota 2: Toda esta zona es la que se anima al cambiar de pestaña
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
                archivosSeleccionados.clear()
                contenedorArchivos.removeAllViews()
                actualizarVisibilidadLista()
                actualizarEstado("Lista vacía", "Toca 'Explorar' o 'Selector Android' para agregar archivos.")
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
                    actualizarEstado("Archivos agregados", "Se sumaron $nuevos archivo(s) desde:\n↳ $rutaLimpia")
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
                    actualizarEstado("Destino guardado", limpia)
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
                    actualizarEstado("Destino seleccionado", r)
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

        cbBorrarPartes = CheckBox(this).apply {
            text = "Borrar partes al terminar de unir"
            isChecked = true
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
            setPadding(26, 22, 26, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        tvEstadoTitulo = TextView(this).apply {
            text = "Listo"
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(UiTheme.accentTeal)
            setPadding(0, 0, 0, 6)
        }
        tvLog = TextView(this).apply {
            text = "Toca 'Explorar' para seleccionar tus archivos comprimidos."
            setTextColor(UiTheme.textSecondary)
            textSize = 12f
            setLineSpacing(6f, 1f)
            minHeight = 96
        }
        cardLog.addView(tvEstadoTitulo)
        cardLog.addView(tvLog)
        contentZone.addView(cardLog)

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

        setContentView(rootOuter)
    }

    // Misma animación suave de salida -> cambio -> entrada de toggleRotation()
    private fun animarCambioTab(nuevoTab: Int) {
        if (isTabAnimating) return
        isTabAnimating = true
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
                layoutDestino.visibility = if (tabActual == 0) View.VISIBLE else View.GONE
                etTamanoMB.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                cbBorrarPartes.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                btnUnir.visibility = if (tabActual == 1) View.VISIBLE else View.GONE
                btnAccion.text = when (tabActual) {
                    1 -> "PARTIR ARCHIVO"
                    2 -> "ANALIZAR CARPETA MKV"
                    else -> "EXTRAER"
                }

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

    private fun configurarBarraEstadoOscura() {
        window.statusBarColor = UiTheme.bgTop
        window.navigationBarColor = Color.parseColor("#04070B")
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = false
        controller.isAppearanceLightNavigationBars = false
    }

    private fun actualizarEstado(titulo: String, detalle: String) {
        tvEstadoTitulo.text = titulo
        tvLog.text = detalle
    }

    private fun ejecutarAccionPrincipal() {
        val ruta = ArchiveExtractor.normalizarRuta(etRuta.text.toString().trim())
        val file = File(ruta)
        val marcados = archivosSeleccionados.filter { it.checkBox.isChecked }.map { it.file }

        when (tabActual) {
            0 -> {
                val objetivo = when {
                    marcados.isNotEmpty() -> marcados
                    file.exists() && file.isDirectory ->
                        file.listFiles()?.filter { it.isFile && it.extension.lowercase() in ArchiveExtractor.extsComprimidos } ?: emptyList()
                    file.exists() && file.isFile -> listOf(file)
                    else -> {
                        actualizarEstado("Ruta no encontrada", "No existe: $ruta")
                        return
                    }
                }
                if (objetivo.isEmpty()) {
                    actualizarEstado("Sin archivos", "No hay archivos comprimidos para extraer en esa ubicación.")
                    return
                }

                passwordGlobal = null
                nombreBaseGlobal = ""
                eliminarGlobal = false

                lifecycleScope.launch(Dispatchers.IO) {
                    val opciones = Dialogs.pedirOpcionesExtraccion(
                        context = this@MainActivity,
                        totalArchivos = objetivo.size,
                        nombreBaseActual = nombreBaseGlobal,
                        eliminarActual = eliminarGlobal
                    )
                    if (opciones is RespuestaPassword.Cancelar) {
                        withContext(Dispatchers.Main) {
                            actualizarEstado("Cancelado", "Extracción cancelada por el usuario.")
                        }
                        return@launch
                    }
                    if (opciones is RespuestaPassword.Extraer) {
                        nombreBaseGlobal = opciones.nombreBase
                        eliminarGlobal = opciones.eliminarAlExtraer
                    }

                    withContext(Dispatchers.Main) {
                        layoutProgresoExtraccion.visibility = View.VISIBLE
                        barraProgresoExtraccion.progress = 0
                        tvProgresoExtraccion.text = "Preparando ${objetivo.size} archivo(s)..."
                        tvProgresoPct.text = "0%"
                        actualizarEstado("Extrayendo...", "Iniciando proceso.")
                    }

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
                                tvProgresoExtraccion.text = "$numeroActual/$totalArchivos · ${f.name}"
                                tvProgresoPct.text = "$globalPct%"
                            }
                        }

                        var resultado = ArchiveExtractor.extraerConSevenZip(f, carpetaDestino, passAUsar, onProgress)
                        if (resultado.requierePassword) {
                            var intentos = 0
                            while (resultado.requierePassword && intentos < 3) {
                                when (val resp = Dialogs.pedirPasswordDialog(
                                    context = this@MainActivity,
                                    nombreArchivo = f.name,
                                    totalArchivos = totalArchivos,
                                    nombreBaseActual = nombreBaseGlobal,
                                    eliminarActual = eliminarGlobal
                                )) {
                                    RespuestaPassword.Cancelar -> {
                                        cancelado = true
                                        sb.append("Extracción cancelada por el usuario.\n")
                                        break
                                    }
                                    RespuestaPassword.Omitir -> {
                                        sb.append("— Omitido: ${f.name}\n")
                                        break
                                    }
                                    is RespuestaPassword.Extraer -> {
                                        passAUsar = resp.password
                                        nombreBaseGlobal = resp.nombreBase
                                        eliminarGlobal = resp.eliminarAlExtraer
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
                            sb.append("✓ ${f.name} (${resultado.archivos.size})\n")
                            sb.append("  ↳ ${ArchiveExtractor.normalizarRuta(carpetaDestino.absolutePath)}\n")
                            if (nombreBaseGlobal.isNotEmpty()) {
                                for (ex in resultado.archivos) {
                                    val res = FileTools.renombrarExtraido(ex, nombreBaseGlobal)
                                    if (res.name != ex.name) {
                                        renombrados++
                                        sb.append("  ▸ ${ex.name} → ${res.name}\n")
                                    }
                                }
                            }
                            if (eliminarGlobal && f.exists() && f.delete()) {
                                eliminados++
                                sb.append("  × Original eliminado: ${f.name}\n")
                            }
                            withContext(Dispatchers.Main) { quitarItemDeLista(f) }
                        } else if (!resultado.requierePassword) {
                            sb.append("× ${f.name}: ${resultado.error ?: "No se pudo extraer"}\n")
                        }
                    }

                    withContext(Dispatchers.Main) {
                        val finalPct = if (!cancelado) 100 else barraProgresoExtraccion.progress
                        barraProgresoExtraccion.progress = finalPct
                        tvProgresoPct.text = "$finalPct%"
                        tvProgresoExtraccion.text = if (!cancelado) "Completado" else "Cancelado"
                        val extraMsg = if (eliminados > 0) ", $eliminados eliminado(s)" else ""
                        val tituloFinal = if (!cancelado) "Extracción completada" else "Extracción cancelada"
                        sb.append("\n$extraidos extraído(s), $renombrados renombrado(s)$extraMsg.")
                        actualizarEstado(tituloFinal, sb.toString().trim())
                    }
                }
            }
            1 -> {
                val archivoPartir = marcados.firstOrNull() ?: file
                if (!archivoPartir.exists() || !archivoPartir.isFile) {
                    actualizarEstado("Falta archivo", "Selecciona un archivo o escribe su ruta completa.")
                    return
                }
                val mb = etTamanoMB.text.toString().toLongOrNull() ?: 1024L
                val salida = File(archivoPartir.parentFile, "winrar - partes/Partes de ${archivoPartir.name}")
                actualizarEstado("Partiendo archivo...", "${archivoPartir.name} en partes de ${mb} MB.")
                lifecycleScope.launch(Dispatchers.IO) {
                    val partes = FileTools.partirArchivo(archivoPartir, salida, mb)
                    withContext(Dispatchers.Main) {
                        actualizarEstado(
                            "Partes creadas (${partes.size})",
                            ArchiveExtractor.normalizarRuta(salida.absolutePath)
                        )
                    }
                }
            }
            2 -> {
                val fuente = when {
                    marcados.isNotEmpty() -> marcados
                    file.exists() && file.isDirectory -> file.listFiles()?.toList() ?: emptyList()
                    file.exists() && file.isFile -> listOf(file)
                    else -> {
                        actualizarEstado("Ruta no encontrada", "No existe: $ruta")
                        return
                    }
                }
                val videos = fuente.filter { it.isFile && it.extension.lowercase() in listOf("mkv", "mp4", "avi", "mov") }
                if (videos.isEmpty()) {
                    actualizarEstado("Sin videos", "No se encontraron videos en $ruta")
                } else {
                    actualizarEstado(
                        "Videos encontrados (${videos.size})",
                        videos.joinToString("\n") { "▸ ${it.name}" }
                    )
                }
            }
        }
    }

    private fun ejecutarUnirPartes() {
        val file = archivosSeleccionados.firstOrNull { it.checkBox.isChecked }?.file
            ?: File(ArchiveExtractor.normalizarRuta(etRuta.text.toString().trim()))
        if (!file.exists() || !file.isFile) {
            actualizarEstado("Falta primera parte", "Selecciona la primera parte (.part.00 o .001).")
            return
        }
        val borrar = cbBorrarPartes.isChecked
        actualizarEstado("Uniendo partes...", file.name)
        lifecycleScope.launch(Dispatchers.IO) {
            val unido = FileTools.unirPartes(file, borrar)
            withContext(Dispatchers.Main) {
                if (unido != null) {
                    actualizarEstado("Archivo unido", ArchiveExtractor.normalizarRuta(unido.absolutePath))
                } else {
                    actualizarEstado("Error", "No se pudieron unir las partes.")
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
        val visible = if (archivosSeleccionados.isNotEmpty()) View.VISIBLE else View.GONE
        layoutListaHeader.visibility = visible
        scrollArchivos.visibility = visible
        val count = archivosSeleccionados.size
        tvContadorLista.text = if (count == 1) "1 listo" else "$count listos"
    }

    private fun agregarItemArchivoUI(archivo: File) {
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
        val cb = CheckBox(this).apply {
            isChecked = true
            buttonTintList = ColorStateList.valueOf(UiTheme.accentTeal)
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

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
    }
}
