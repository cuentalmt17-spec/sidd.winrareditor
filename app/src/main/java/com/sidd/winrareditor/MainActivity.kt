package com.sidd.winrareditor

import android.content.Intent
import android.content.res.ColorStateList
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
import com.github.junrar.Junrar
import com.google.android.material.tabs.TabLayout
import com.sidd.winrareditor.utils.FileTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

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

    private val archivosSeleccionados = mutableListOf<Pair<File, CheckBox>>()

    // Paleta minimalista y sobria (Glassmorphism oscuro)
    private val colorBgDark = Color.parseColor("#06090F")
    private val colorGlassFill = Color.parseColor("#331E293B")
    private val colorGlassInput = Color.parseColor("#4D0F172A")
    private val colorGlassStroke = Color.parseColor("#3394A3B8")
    private val colorAccentBlue = Color.parseColor("#38BDF8")
    private val colorAccentTeal = Color.parseColor("#2DD4BF")
    private val colorTextPrimary = Color.parseColor("#F1F5F9")
    private val colorTextSecondary = Color.parseColor("#94A3B8")

    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            val ruta = resolverRutaDesdeUri(it)
            if (ruta != null) {
                etRuta.setText(ruta)
                tvRutaActual.text = ruta
                cargarListaArchivosEnCarpeta(File(ruta))
                tvLog.text = "Carpeta cargada:\n$ruta"
            } else {
                tvLog.text = "No se pudo leer la ruta. Escríbela manualmente."
            }
        }
    }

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
            tvLog.text = "${archivosSeleccionados.size} archivo(s) listo(s)."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pedirPermisoAlmacenamiento()

        lifecycleScope.launch {
            Updater.checkAndUpdate(this@MainActivity, BuildConfig.VERSION_CODE)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#0A111D"), colorBgDark, Color.parseColor("#04070B"))
            )
            setPadding(44, 60, 44, 38)
        }

        // Encabezado
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 30)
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
            text = "ARCHIVE EDITOR"
            textSize = 10f
            setTextColor(colorAccentBlue)
            letterSpacing = 0.22f
        })
        headerRow.addView(header)

        val btnActualizar = Button(this).apply {
            text = "Actualizar"
            isAllCaps = false
            textSize = 12f
            setTextColor(colorAccentTeal)
            background = crearFondoGlass(22f, Color.parseColor("#4D2DD4BF"))
            setPadding(30, 10, 30, 10)
            setOnClickListener {
                tvLog.text = "Buscando actualización..."
                lifecycleScope.launch {
                    Updater.checkAndUpdate(this@MainActivity, BuildConfig.VERSION_CODE)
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
            ).apply { bottomMargin = 26 }
        }
        root.addView(tabs)

        // Tarjeta de ubicación y archivos
        val cardUbicacion = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = crearFondoGlass(32f)
            setPadding(28, 26, 28, 26)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }

        cardUbicacion.addView(TextView(this).apply {
            text = "UBICACIÓN"
            textSize = 10f
            setTextColor(colorTextSecondary)
            letterSpacing = 0.16f
            setPadding(0, 0, 0, 6)
        })

        tvRutaActual = TextView(this).apply {
            text = "/sdcard/Download"
            textSize = 12f
            setTextColor(colorAccentBlue)
            setPadding(0, 0, 0, 14)
        }
        cardUbicacion.addView(tvRutaActual)

        etRuta = EditText(this).apply {
            hint = "Ruta de carpeta o archivo"
            setText("/sdcard/Download")
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 12.5f
            background = crearFondoInput(20f)
            setPadding(22, 18, 22, 18)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
        }
        cardUbicacion.addView(etRuta)

        val filaBotones = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = 2f
        }

        val btnCarpeta = Button(this).apply {
            text = "Elegir carpeta"
            isAllCaps = false
            textSize = 13f
            setTextColor(colorTextPrimary)
            background = crearFondoGlass(22f, Color.parseColor("#4038BDF8"))
            layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply { marginEnd = 10 }
            setOnClickListener { pickFolder.launch(null) }
        }

        val btnArchivos = Button(this).apply {
            text = "Elegir archivos"
            isAllCaps = false
            textSize = 13f
            setTextColor(colorTextPrimary)
            background = crearFondoGlass(22f, Color.parseColor("#402DD4BF"))
            layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply { marginStart = 10 }
            setOnClickListener { pickFiles.launch(arrayOf("*/*")) }
        }

        filaBotones.addView(btnCarpeta)
        filaBotones.addView(btnArchivos)
        cardUbicacion.addView(filaBotones)

        contenedorArchivos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollArchivos = ScrollView(this).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 280
            ).apply { topMargin = 16 }
            addView(contenedorArchivos)
        }
        cardUbicacion.addView(scrollArchivos)

        root.addView(cardUbicacion)

        // Campo Nombre base (opcional)
        etNombreBase = EditText(this).apply {
            hint = "Renombrar (opcional, ej. Goku black)"
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 13.5f
            background = crearFondoGlass(24f)
            setPadding(28, 22, 28, 22)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 20 }
        }
        root.addView(etNombreBase)

        etTamanoMB = EditText(this).apply {
            hint = "Tamaño por parte en MB (ej. 1024 = 1GB)"
            setText("1024")
            setTextColor(colorTextPrimary)
            setHintTextColor(colorTextSecondary)
            textSize = 13.5f
            background = crearFondoGlass(24f)
            setPadding(28, 22, 28, 22)
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 14 }
        }
        root.addView(etTamanoMB)

        cbBorrarPartes = CheckBox(this).apply {
            text = "Borrar partes al terminar de unir"
            isChecked = true
            setTextColor(colorTextPrimary)
            visibility = View.GONE
            buttonTintList = ColorStateList.valueOf(colorAccentBlue)
            setPadding(8, 0, 0, 16)
        }
        root.addView(cbBorrarPartes)

        // Botón Principal
        btnAccion = Button(this).apply {
            text = "EXTRAER"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
            setTextColor(colorTextPrimary)
            background = crearBotonPrincipal(26f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 126
            ).apply { bottomMargin = 16 }
        }
        root.addView(btnAccion)

        btnUnir = Button(this).apply {
            text = "Unir partes (.part.00 / .001)"
            isAllCaps = false
            setTextColor(colorAccentBlue)
            background = crearFondoGlass(24f, Color.parseColor("#4D38BDF8"))
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 114
            ).apply { bottomMargin = 16 }
        }
        root.addView(btnUnir)

        // Consola minimalista
        val scrollLog = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            background = crearFondoGlass(28f)
        }
        tvLog = TextView(this).apply {
            text = "Listo. Selecciona un .zip, .rar o carpeta."
            setTextColor(colorTextSecondary)
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setPadding(28, 24, 28, 24)
        }
        scrollLog.addView(tvLog)
        root.addView(scrollLog)

        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                tabActual = tab.position
                when (tabActual) {
                    0 -> {
                        etNombreBase.visibility = View.VISIBLE
                        etTamanoMB.visibility = View.GONE
                        cbBorrarPartes.visibility = View.GONE
                        btnUnir.visibility = View.GONE
                        btnAccion.text = "EXTRAER"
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

        btnAccion.setOnClickListener {
            val ruta = etRuta.text.toString().trim()
            val file = File(ruta)
            val marcados = archivosSeleccionados.filter { it.second.isChecked }.map { it.first }

            when (tabActual) {
                0 -> {
                    val base = etNombreBase.text.toString().trim()
                    val objetivo = when {
                        marcados.isNotEmpty() -> marcados
                        file.exists() && file.isDirectory -> file.listFiles()?.filter { it.isFile } ?: emptyList()
                        file.exists() && file.isFile -> listOf(file)
                        else -> {
                            tvLog.text = "No existe la ruta: $ruta"
                            return@setOnClickListener
                        }
                    }

                    tvLog.text = "Procesando..."
                    lifecycleScope.launch(Dispatchers.IO) {
                        val sb = StringBuilder()
                        var extraidos = 0
                        var renombrados = 0

                        for (f in objetivo) {
                            when (f.extension.lowercase()) {
                                "zip" -> {
                                    val carpetaDestino = File(f.parentFile, f.nameWithoutExtension)
                                    val archivosZip = extraerZip(f, carpetaDestino)
                                    if (archivosZip.isNotEmpty()) {
                                        extraidos += archivosZip.size
                                        sb.append("[✓] ZIP extraído: ${f.name} (${archivosZip.size} archivos)\n")
                                        sb.append("    -> ${carpetaDestino.absolutePath}\n")
                                        if (base.isNotEmpty()) {
                                            for (ex in archivosZip) {
                                                val res = FileTools.renombrarExtraido(ex, base)
                                                if (res.name != ex.name) {
                                                    renombrados++
                                                    sb.append("    [R] ${ex.name} -> ${res.name}\n")
                                                }
                                            }
                                        }
                                    } else {
                                        sb.append("[-] El zip está vacío o no se pudo leer: ${f.name}\n")
                                    }
                                }
                                "rar" -> {
                                    val carpetaDestino = File(f.parentFile, f.nameWithoutExtension)
                                    if (!carpetaDestino.exists()) carpetaDestino.mkdirs()
                                    try {
                                        val archivosRar = Junrar.extract(f, carpetaDestino)
                                        if (archivosRar.isNotEmpty()) {
                                            val soloArchivos = archivosRar.filter { it.isFile }
                                            extraidos += soloArchivos.size
                                            sb.append("[✓] RAR extraído: ${f.name} (${soloArchivos.size} archivos)\n")
                                            sb.append("    -> ${carpetaDestino.absolutePath}\n")
                                            if (base.isNotEmpty()) {
                                                for (ex in soloArchivos) {
                                                    val res = FileTools.renombrarExtraido(ex, base)
                                                    if (res.name != ex.name) {
                                                        renombrados++
                                                        sb.append("    [R] ${ex.name} -> ${res.name}\n")
                                                    }
                                                }
                                            }
                                        } else {
                                            sb.append("[-] No se extrajeron archivos de ${f.name}.\n")
                                        }
                                    } catch (e: Exception) {
                                        sb.append("[!] Error al extraer ${f.name}: ${e.message ?: "Puede ser RAR5 o tener contraseña"}\n")
                                    }
                                }
                                "7z" -> {
                                    sb.append("[!] ${f.name}: extracción de .7z pendiente de motor nativo.\n")
                                }
                                else -> {
                                    if (base.isNotEmpty()) {
                                        val res = FileTools.renombrarExtraido(f, base)
                                        if (res.name != f.name) {
                                            renombrados++
                                            sb.append("[R] ${f.name} -> ${res.name}\n")
                                        }
                                    }
                                }
                            }
                        }

                        if (sb.isEmpty()) {
                            sb.append("No se encontraron archivos .zip/.rar para extraer ni coincidencias para renombrar.")
                        } else {
                            sb.append("\nResumen: $extraidos extraído(s), $renombrados renombrado(s).")
                        }

                        withContext(Dispatchers.Main) {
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
                            tvLog.text = "[✓] ${partes.size} partes creadas en:\n${salida.absolutePath}"
                        }
                    }
                }
                2 -> {
                    val fuente = when {
                        marcados.isNotEmpty() -> marcados
                        file.exists() && file.isDirectory -> file.listFiles()?.toList() ?: emptyList()
                        file.exists() && file.isFile -> listOf(file)
                        else -> {
                            tvLog.text = "No existe la ruta: $ruta"
                            return@setOnClickListener
                        }
                    }
                    val videos = fuente.filter {
                        it.isFile && it.extension.lowercase() in listOf("mkv", "mp4", "avi", "mov")
                    }
                    tvLog.text = if (videos.isEmpty()) {
                        "Sin videos en $ruta"
                    } else {
                        "Videos encontrados (${videos.size}):\n" + videos.joinToString("\n") { "• ${it.name}" }
                    }
                }
            }
        }

        btnUnir.setOnClickListener {
            val file = archivosSeleccionados.firstOrNull { it.second.isChecked }?.first
                ?: File(etRuta.text.toString().trim())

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
                        "[✓] Archivo unido:\n${unido.absolutePath}"
                    } else {
                        "[-] No se pudieron unir las partes."
                    }
                }
            }
        }

        setContentView(root)
    }

    private fun extraerZip(zipFile: File, destDir: File): List<File> {
        val extraidos = mutableListOf<File>()
        try {
            if (!destDir.exists()) destDir.mkdirs()
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                val buffer = ByteArray(8192)
                while (entry != null) {
                    val outFile = File(destDir, entry.name)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            var len: Int
                            while (zis.read(buffer).also { len = it } > 0) {
                                fos.write(buffer, 0, len)
                            }
                        }
                        extraidos.add(outFile)
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return extraidos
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
            background = crearFondoInput(18f)
            setPadding(16, 8, 16, 8)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 8 }
        }

        val cb = CheckBox(this).apply {
            isChecked = true
            buttonTintList = ColorStateList.valueOf(colorAccentBlue)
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
