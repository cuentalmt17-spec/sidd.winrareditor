package com.sidd.winrareditor

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.tabs.TabLayout
import com.sidd.winrareditor.utils.FileTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var tvLog: TextView
    private lateinit var tvRutaActual: TextView
    private lateinit var etRuta: EditText
    private lateinit var etNombreBase: EditText
    private lateinit var etTamanoMB: EditText
    private lateinit var btnAccion: Button
    private lateinit var btnUnir: Button
    private lateinit var cbBorrarPartes: CheckBox
    private lateinit var contenedorArchivos: LinearLayout
    private lateinit var scrollArchivos: ScrollView
    private var tabActual = 0

    // Lista de archivos seleccionados manualmente (File + CheckBox)
    private val archivosSeleccionados = mutableListOf<Pair<File, CheckBox>>()

    // Colores del ícono (Verde neón + Azul cian + Glassmorphism oscuro)
    private val colorBgDark = Color.parseColor("#070D11")
    private val colorGlassFill = Color.parseColor("#18252E99")
    private val colorGlassStroke = Color.parseColor("#35596680")
    private val colorNeonGreen = Color.parseColor("#9EF056")
    private val colorNeonCyan = Color.parseColor("#4DD8F0")
    private val colorTextPrimary = Color.parseColor("#E8F4F8")
    private val colorTextSecondary = Color.parseColor("#7D9AA6")

    // Selector visual de carpeta
    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            val ruta = resolverRutaDesdeUri(it)
            if (ruta != null) {
                etRuta.setText(ruta)
                tvRutaActual.text = ruta
                cargarListaArchivosEnCarpeta(File(ruta))
                tvLog.text = "[✓] Carpeta seleccionada:\n$ruta"
            } else {
                tvLog.text = "[-] No se pudo obtener la ruta directa. Puedes escribirla abajo."
            }
        }
    }

    // Selector múltiple de archivos
    private val pickFiles = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            archivosSeleccionados.clear()
            contenedorArchivos.removeAllViews()
            var primero: File? = null

            for (uri in uris) {
                val ruta = resolverRutaDesdeArchivoUri(uri)
                if (ruta != null) {
                    val f = File(ruta)
                    if (primero == null) primero = f
                    agregarItemArchivoUI(f)
                }
            }

            primero?.let {
                etRuta.setText(it.absolutePath)
                tvRutaActual.text = it.parent ?: it.absolutePath
            }
            scrollArchivos.visibility = if (archivosSeleccionados.isNotEmpty()) View.VISIBLE else View.GONE
            tvLog.text = "[✓] ${archivosSeleccionados.size} archivo(s) seleccionado(s)."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pedirPermisoAlmacenamiento()

        // Buscar actualización automáticamente al abrir la app
        lifecycleScope.launch {
            Updater.checkAndUpdate(this@MainActivity, BuildConfig.VERSION_CODE)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colorBgDark)
            setPadding(42, 56, 42, 36)
        }

        // Encabezado minimalista con botón de actualización manual
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 28)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(TextView(this).apply {
            text = "SIDD"
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(colorTextPrimary)
            letterSpacing = 0.08f
        })
        header.addView(TextView(this).apply {
            text = "WINRAR EDITOR"
            textSize = 11f
            setTextColor(colorNeonCyan)
            letterSpacing = 0.2f
        })
        headerRow.addView(header)

        val btnActualizar = Button(this).apply {
            text = "Actualizar"
            isAllCaps = false
            textSize = 12f
            setTextColor(colorNeonGreen)
            background = crearFondoGlass(20f, strokeColor = Color.parseColor("#559EF056"))
            setPadding(28, 12, 28, 12)
            setOnClickListener {
                tvLog.text = "[*] Buscando actualización..."
                lifecycleScope.launch {
                    Updater.checkAndUpdate(this@MainActivity, BuildConfig.VERSION_CODE)
                }
            }
        }
        headerRow.addView(btnActualizar)
        root.addView(headerRow)

        // Pestañas con efecto cristal
        val tabs = TabLayout(this).apply {
            background = crearFondoGlass(28f)
            setTabTextColors(colorTextSecondary, colorNeonGreen)
            setSelectedTabIndicatorColor(colorNeonGreen)
            setSelectedTabIndicatorHeight(6)
            addTab(newTab().setText("Extraer"))
            addTab(newTab().setText("Partir/Unir"))
            addTab(newTab().setText("MKV"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 28 }
        }
        root.addView(tabs)

        // Tarjeta de ubicación y selección de archivos
        val cardUbicacion = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = crearFondoGlass(34f)
            setPadding(28, 24, 28, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 22 }
        }

        cardUbicacion.addView(TextView(this).apply {
            text = "UBICACIÓN Y ARCHIVOS"
            textSize = 10f
            setTextColor(colorTextSecondary)
            letterSpacing = 0.14f
            setPadding(0, 0, 0, 10)
        })

        tvRutaActual = TextView(this).apply {
            text = "/sdcard/Download"
            textSize = 12f
            setTextColor(colorNeonCyan)
            setPadding(0, 0, 0, 14)
        }
        cardUbicacion.addView(tvRutaActual)

        etRuta = EditText(this).apply {
            hint = "Ruta carpeta o archivo"
            setText("/sdcard/Download")
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 13f
            background = crearFondoGlass(20f, strokeColor = Color.parseColor("#2A445080"))
            setPadding(20, 18, 20, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        cardUbicacion.addView(etRuta)

        // Fila de botones: Elegir carpeta / Elegir archivos
        val filaBotones = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }

        val btnCarpeta = Button(this).apply {
            text = "Elegir carpeta"
            isAllCaps = false
            textSize = 13f
            setTextColor(colorNeonGreen)
            background = crearFondoGlass(22f, strokeColor = Color.parseColor("#559EF056"))
            layoutParams = LinearLayout.LayoutParams(0, 110, 1f).apply { marginEnd = 10 }
            setOnClickListener { pickFolder.launch(null) }
        }

        val btnArchivos = Button(this).apply {
            text = "Elegir archivos"
            isAllCaps = false
            textSize = 13f
            setTextColor(colorNeonCyan)
            background = crearFondoGlass(22f, strokeColor = Color.parseColor("#554DD8F0"))
            layoutParams = LinearLayout.LayoutParams(0, 110, 1f).apply { marginStart = 10 }
            setOnClickListener { pickFiles.launch(arrayOf("*/*")) }
        }

        filaBotones.addView(btnCarpeta)
        filaBotones.addView(btnArchivos)
        cardUbicacion.addView(filaBotones)

        // Lista desplegable de archivos seleccionados con CheckBox
        contenedorArchivos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollArchivos = ScrollView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 300
            ).apply { topMargin = 18 }
            addView(contenedorArchivos)
        }
        cardUbicacion.addView(scrollArchivos)

        root.addView(cardUbicacion)

        // Campo Nombre base
        etNombreBase = EditText(this).apply {
            hint = "Nombre base al renombrar (ej. Goku black)"
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 14f
            background = crearFondoGlass(26f)
            setPadding(28, 24, 28, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }
        root.addView(etNombreBase)

        // Campo Tamaño MB (pestaña Partir/Unir)
        etTamanoMB = EditText(this).apply {
            hint = "Tamaño por parte en MB (ej. 1024 = 1GB)"
            setText("1024")
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 14f
            background = crearFondoGlass(26f)
            setPadding(28, 24, 28, 24)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        root.addView(etTamanoMB)

        // Checkbox borrar partes
        cbBorrarPartes = CheckBox(this).apply {
            text = "Borrar partes al terminar de unir"
            isChecked = true
            setTextColor(colorTextPrimary)
            visibility = View.GONE
            buttonTintList = android.content.res.ColorStateList.valueOf(colorNeonGreen)
            setPadding(8, 0, 0, 16)
        }
        root.addView(cbBorrarPartes)

        // Botón Principal Degradado Verde -> Azul
        btnAccion = Button(this).apply {
            text = "RENOMBRAR EXTRAÍDOS"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
            setTextColor(colorBgDark)
            background = crearBotonDegradado(28f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 130
            ).apply { bottomMargin = 16 }
        }
        root.addView(btnAccion)

        // Botón Secundario Unir partes
        btnUnir = Button(this).apply {
            text = "Unir partes (.part.00 / .001)"
            isAllCaps = false
            setTextColor(colorNeonCyan)
            background = crearFondoGlass(24f, strokeColor = Color.parseColor("#554DD8F0"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 118
            ).apply { bottomMargin = 16 }
        }
        root.addView(btnUnir)

        // Consola de estado minimalista
        val scrollLog = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            background = crearFondoGlass(28f)
        }
        tvLog = TextView(this).apply {
            text = "Listo. Selecciona una carpeta o archivo."
            setTextColor(colorNeonGreen)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(28, 24, 28, 24)
        }
        scrollLog.addView(tvLog)
        root.addView(scrollLog)

        // Cambio de pestañas
        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                tabActual = tab.position
                when (tabActual) {
                    0 -> {
                        etNombreBase.visibility = View.VISIBLE
                        etTamanoMB.visibility = View.GONE
                        cbBorrarPartes.visibility = View.GONE
                        btnUnir.visibility = View.GONE
                        btnAccion.text = "RENOMBRAR EXTRAÍDOS"
                    }
                    1 -> {
                        etNombreBase.visibility = View.GONE
                        etTamanoMB.visibility = View.VISIBLE
                        cbBorrarPartes.visibility = View.VISIBLE
                        btnUnir.visibility = View.VISIBLE
                        btnAccion.text = "PARTIR ARCHIVO"
                    }
                    2 -> {
                        etNombreBase.visibility = View.VISIBLE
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

        // Acción principal
        btnAccion.setOnClickListener {
            val ruta = etRuta.text.toString().trim()
            val file = File(ruta)

            // Si el usuario marcó archivos específicos con los CheckBox, usamos esos primero
            val marcados = archivosSeleccionados.filter { it.second.isChecked }.map { it.first }

            when (tabActual) {
                0 -> {
                    val base = etNombreBase.text.toString().trim()
                    if (base.isEmpty()) {
                        tvLog.text = "[-] Escribe un nombre base (ej. Goku black)"
                        return@setOnClickListener
                    }
                    val objetivo = when {
                        marcados.isNotEmpty() -> marcados
                        file.exists() && file.isDirectory -> file.listFiles()?.filter { it.isFile } ?: emptyList()
                        file.exists() && file.isFile -> listOf(file)
                        else -> {
                            tvLog.text = "[-] No existe la ruta: $ruta"
                            return@setOnClickListener
                        }
                    }

                    lifecycleScope.launch(Dispatchers.IO) {
                        val sb = StringBuilder("Renombrando...\n")
                        for (f in objetivo) {
                            val res = FileTools.renombrarExtraido(f, base)
                            if (res.name != f.name) sb.append("[✓] ${f.name} -> ${res.name}\n")
                        }
                        withContext(Dispatchers.Main) { tvLog.text = sb.toString() }
                    }
                }
                1 -> {
                    val archivoPartir = marcados.firstOrNull() ?: file
                    if (!archivoPartir.exists() || !archivoPartir.isFile) {
                        tvLog.text = "[-] Selecciona un archivo o escribe su ruta completa."
                        return@setOnClickListener
                    }
                    val mb = etTamanoMB.text.toString().toLongOrNull() ?: 1024L
                    val salida = File(archivoPartir.parentFile, "winrar - partes/Partes de ${archivoPartir.name}")
                    tvLog.text = "[*] Partiendo ${archivoPartir.name} en partes de ${mb}MB..."
                    lifecycleScope.launch(Dispatchers.IO) {
                        val partes = FileTools.partirArchivo(archivoPartir, salida, mb)
                        withContext(Dispatchers.Main) {
                            tvLog.text = "[✓] Listo: ${partes.size} partes creadas en:\n${salida.absolutePath}"
                        }
                    }
                }
                2 -> {
                    val fuente = when {
                        marcados.isNotEmpty() -> marcados
                        file.exists() && file.isDirectory -> file.listFiles()?.toList() ?: emptyList()
                        file.exists() && file.isFile -> listOf(file)
                        else -> {
                            tvLog.text = "[-] No existe la ruta: $ruta"
                            return@setOnClickListener
                        }
                    }
                    val videos = fuente.filter {
                        it.isFile && it.extension.lowercase() in listOf("mkv", "mp4", "avi", "mov")
                    }
                    tvLog.text = if (videos.isEmpty()) {
                        "[-] Sin videos en $ruta"
                    } else {
                        "Videos encontrados (${videos.size}):\n" + videos.joinToString("\n") { "• ${it.name}" }
                    }
                }
            }
        }

        // Acción Unir partes
        btnUnir.setOnClickListener {
            val file = archivosSeleccionados.firstOrNull { it.second.isChecked }?.first
                ?: File(etRuta.text.toString().trim())

            if (!file.exists() || !file.isFile) {
                tvLog.text = "[-] Selecciona la primera parte (.part.00 o .001)."
                return@setOnClickListener
            }
            val borrar = cbBorrarPartes.isChecked
            tvLog.text = "[*] Uniendo partes de ${file.name}..."
            lifecycleScope.launch(Dispatchers.IO) {
                val unido = FileTools.unirPartes(file, borrar)
                withContext(Dispatchers.Main) {
                    tvLog.text = if (unido != null) {
                        "[✓] Archivo unido con éxito:\n${unido.absolutePath}"
                    } else {
                        "[-] No se pudieron unir las partes."
                    }
                }
            }
        }

        setContentView(root)
    }

    private fun cargarListaArchivosEnCarpeta(carpeta: File) {
        archivosSeleccionados.clear()
        contenedorArchivos.removeAllViews()
        val lista = carpeta.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()
        for (f in lista) {
            agregarItemArchivoUI(f)
        }
        scrollArchivos.visibility = if (lista.isNotEmpty()) View.VISIBLE else View.GONE
    }

    private fun agregarItemArchivoUI(archivo: File) {
        val fila = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = crearFondoGlass(18f, strokeColor = Color.parseColor("#25455260"))
            setPadding(16, 8, 16, 8)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }

        val cb = CheckBox(this).apply {
            isChecked = true
            buttonTintList = android.content.res.ColorStateList.valueOf(colorNeonGreen)
        }

        val tv = TextView(this).apply {
            text = archivo.name
            setTextColor(colorTextPrimary)
            textSize = 12f
            setSingleLine(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        fila.addView(cb)
        fila.addView(tv)
        contenedorArchivos.addView(fila)
        archivosSeleccionados.add(archivo to cb)
    }

    private fun resolverRutaDesdeUri(treeUri: Uri): String? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val split = docId.split(":")
            if (split.size >= 2 && split[0].equals("primary", ignoreCase = true)) {
                "${Environment.getExternalStorageDirectory()}/${split[1]}"
            } else {
                "/sdcard/${split.lastOrNull() ?: ""}"
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun resolverRutaDesdeArchivoUri(uri: Uri): String? {
        return try {
            val docId = DocumentsContract.getDocumentId(uri)
            val split = docId.split(":")
            if (split.size >= 2 && split[0].equals("primary", ignoreCase = true)) {
                return "${Environment.getExternalStorageDirectory()}/${split[1]}"
            }
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val nombre = c.getString(0)
                    val enDescargas = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), nombre)
                    if (enDescargas.exists()) return enDescargas.absolutePath
                }
            }
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun crearFondoGlass(radius: Float, strokeColor: Int = colorGlassStroke): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(colorGlassFill)
            setStroke(2, strokeColor)
        }
    }

    private fun crearBotonDegradado(radius: Float): GradientDrawable {
        return GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(colorNeonGreen, colorNeonCyan)
        ).apply {
            cornerRadius = radius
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
