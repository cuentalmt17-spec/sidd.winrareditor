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
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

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
    private var passwordGlobal: String? = null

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
            var agregados = 0
            var primero: File? = null

            for (uri in uris) {
                val ruta = resolverRutaDesdeArchivoUri(uri)
                if (ruta != null) {
                    val f = File(ruta)
                    if (archivosSeleccionados.none { it.first.absolutePath == f.absolutePath }) {
                        if (primero == null) primero = f
                        agregarItemArchivoUI(f)
                        agregados++
                    }
                }
            }

            primero?.let {
                etRuta.setText(it.absolutePath)
                tvRutaActual.text = it.parent ?: it.absolutePath
            }
            scrollArchivos.visibility = if (archivosSeleccionados.isNotEmpty()) View.VISIBLE else View.GONE
            tvLog.text = "Se agregaron $agregados archivo(s). Total en lista: ${archivosSeleccionados.size}."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pedirPermisoAlmacenamiento()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#0A111D"), colorBgDark, Color.parseColor("#04070B"))
            )
            setPadding(44, 60, 44, 38)
        }

        // Encabezado (sin búsqueda automática de actualización al iniciar)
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
            text = "ARCHIVE EDITOR · v${BuildConfig.VERSION_NAME}"
            textSize = 10f
            setTextColor(colorAccentBlue)
            letterSpacing = 0.18f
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
            text = "Limpiar lista"
            textSize = 11f
            setTextColor(colorAccentBlue)
            setOnClickListener {
                archivosSeleccionados.clear()
                contenedorArchivos.removeAllViews()
                scrollArchivos.visibility = View.GONE
                tvLog.text = "Lista limpiada."
            }
        })
        cardUbicacion.addView(filaTopUbic)

        tvRutaActual = TextView(this).apply {
            text = "/sdcard/Download"
            textSize = 12f
            setTextColor(colorAccentBlue)
            setPadding(0, 4, 0, 14)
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

        val scrollLog = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            background = crearFondoGlass(28f)
        }
        tvLog = TextView(this).apply {
            text = "Listo. Soporta RAR5, RAR4, SFX, ZIP, 7Z, TAR y GZ."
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

                    passwordGlobal = null
                    tvLog.text = "Iniciando extracción de ${objetivo.size} archivo(s)..."

                    lifecycleScope.launch(Dispatchers.IO) {
                        val sb = StringBuilder()
                        var extraidos = 0
                        var renombrados = 0
                        val extsSoportadas = setOf("rar", "zip", "7z", "tar", "gz", "bz2", "xz", "cab", "iso", "001", "exe")

                        for (f in objetivo) {
                            if (f.extension.lowercase() in extsSoportadas) {
                                val carpetaDestino = File(f.parentFile, f.nameWithoutExtension)
                                var passAUsar: String? = passwordGlobal

                                var resultado = extraerConSevenZip(f, carpetaDestino, passAUsar)

                                if (resultado.requierePassword) {
                                    var intentos = 0
                                    while (resultado.requierePassword && intentos < 3) {
                                        val entrada = pedirPasswordDialog(f.name) ?: break
                                        passAUsar = entrada.first
                                        if (entrada.second) {
                                            passwordGlobal = passAUsar
                                        }
                                        resultado = extraerConSevenZip(f, carpetaDestino, passAUsar)
                                        intentos++
                                    }
                                }

                                if (resultado.archivos.isNotEmpty()) {
                                    extraidos += resultado.archivos.size
                                    sb.append("[✓] Extraído: ${f.name} (${resultado.archivos.size} archivos)\n")
                                    sb.append("    -> ${carpetaDestino.absolutePath}\n")
                                    if (base.isNotEmpty()) {
                                        for (ex in resultado.archivos) {
                                            val res = FileTools.renombrarExtraido(ex, base)
                                            if (res.name != ex.name) {
                                                renombrados++
                                                sb.append("    [R] ${ex.name} -> ${res.name}\n")
                                            }
                                        }
                                    }
                                } else {
                                    sb.append("[!] ${f.name}: ${resultado.error ?: "No se pudo extraer"}\n")
                                }
                            } else if (base.isNotEmpty()) {
                                val res = FileTools.renombrarExtraido(f, base)
                                if (res.name != f.name) {
                                    renombrados++
                                    sb.append("[R] ${f.name} -> ${res.name}\n")
                                }
                            }
                        }

                        if (sb.isEmpty()) {
                            sb.append("No se encontraron archivos comprimidos soportados.")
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
        password: String?
    ): ResultadoExtraccion {
        val extraidos = mutableListOf<File>()
        var raf: RandomAccessFile? = null
        var inArchive: IInArchive? = null

        return try {
            if (!destDir.exists()) destDir.mkdirs()
            raf = RandomAccessFile(archivo, "r")
            val inStream = RandomAccessFileInStream(raf)

            inArchive = abrirArchivoConFormatos(inStream, archivo, password)

            val items = inArchive.numberOfItems
            var falloPassword = false

            for (i in 0 until items) {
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

    private suspend fun pedirPasswordDialog(nombreArchivo: String): Pair<String, Boolean>? =
        withContext(Dispatchers.Main) {
            val deferred = CompletableDeferred<Pair<String, Boolean>?>()

            val container = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(48, 24, 48, 8)
            }

            val input = EditText(this@MainActivity).apply {
                hint = "Ingrese la contraseña"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setTextColor(colorTextPrimary)
                setHintTextColor(colorTextSecondary)
                background = crearFondoInput(16f)
                setPadding(24, 18, 24, 18)
            }

            val cbTodos = CheckBox(this@MainActivity).apply {
                text = "Aplicar contraseña para todos"
                setTextColor(colorTextPrimary)
                buttonTintList = ColorStateList.valueOf(colorAccentBlue)
                setPadding(0, 16, 0, 0)
            }

            container.addView(input)
            container.addView(cbTodos)

            AlertDialog.Builder(this@MainActivity)
                .setTitle("Archivo protegido")
                .setMessage("Ingrese la contraseña para:\n$nombreArchivo")
                .setView(container)
                .setCancelable(false)
                .setPositiveButton("Extraer") { _, _ ->
                    deferred.complete(input.text.toString() to cbTodos.isChecked)
                }
                .setNegativeButton("Omitir") { _, _ ->
                    deferred.complete(null)
                }
                .show()

            deferred.await()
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
