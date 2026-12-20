package com.sidd.winrareditor

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.*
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
    private lateinit var etRuta: EditText
    private lateinit var etNombreBase: EditText
    private lateinit var etTamanoMB: EditText
    private lateinit var btnAccion: Button
    private lateinit var cbBorrarPartes: CheckBox
    private var tabActual = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pedirPermisoAlmacenamiento()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0E0E14.toInt())
            setPadding(36, 48, 36, 36)
        }

        val titulo = TextView(this).apply {
            text = "Winrar Editor Sidd"
            textSize = 22f
            setTextColor(0xFFB388FF.toInt())
            setPadding(0, 0, 0, 24)
        }
        root.addView(titulo)

        val tabs = TabLayout(this).apply {
            setBackgroundColor(0xFF181822.toInt())
            setTabTextColors(0xFF8E8E9E.toInt(), 0xFFB388FF.toInt())
            setSelectedTabIndicatorColor(0xFFB388FF.toInt())
            addTab(newTab().setText("Extraer"))
            addTab(newTab().setText("Partir/Unir"))
            addTab(newTab().setText("MKV"))
        }
        root.addView(tabs)

        etRuta = EditText(this).apply {
            hint = "Ruta carpeta o archivo (ej. /sdcard/Download)"
            setText("/sdcard/Download")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF777788.toInt())
            setPadding(16, 32, 16, 20)
        }
        root.addView(etRuta)

        etNombreBase = EditText(this).apply {
            hint = "Nombre base al renombrar (ej. Goku black)"
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF777788.toInt())
            setPadding(16, 20, 16, 20)
        }
        root.addView(etNombreBase)

        etTamanoMB = EditText(this).apply {
            hint = "Tamaño por parte en MB (ej. 1024 = 1GB)"
            setText("1024")
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF777788.toInt())
            visibility = android.view.View.GONE
        }
        root.addView(etTamanoMB)

        cbBorrarPartes = CheckBox(this).apply {
            text = "Borrar partes al terminar de unir"
            isChecked = true
            setTextColor(0xFFCCCCDD.toInt())
            visibility = android.view.View.GONE
        }
        root.addView(cbBorrarPartes)

        btnAccion = Button(this).apply {
            text = "Renombrar videos en carpeta"
            setBackgroundColor(0xFF7C4DFF.toInt())
            setTextColor(0xFFFFFFFF.toInt())
        }
        root.addView(btnAccion)

        val btnUnir = Button(this).apply {
            text = "Unir partes (.part.00 / .001)"
            setBackgroundColor(0xFF2E2E3E.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            visibility = android.view.View.GONE
        }
        root.addView(btnUnir)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = 24 }
        }
        tvLog = TextView(this).apply {
            text = "Listo. Selecciona una pestaña."
            setTextColor(0xFFA0F0B0.toInt())
            textSize = 13f
            setBackgroundColor(0xFF14141C.toInt())
            setPadding(24, 24, 24, 24)
        }
        scroll.addView(tvLog)
        root.addView(scroll)

        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                tabActual = tab.position
                when (tabActual) {
                    0 -> {
                        etNombreBase.visibility = android.view.View.VISIBLE
                        etTamanoMB.visibility = android.view.View.GONE
                        cbBorrarPartes.visibility = android.view.View.GONE
                        btnUnir.visibility = android.view.View.GONE
                        btnAccion.text = "Renombrar extraídos"
                    }
                    1 -> {
                        etNombreBase.visibility = android.view.View.GONE
                        etTamanoMB.visibility = android.view.View.VISIBLE
                        cbBorrarPartes.visibility = android.view.View.VISIBLE
                        btnUnir.visibility = android.view.View.VISIBLE
                        btnAccion.text = "Partir archivo"
                    }
                    2 -> {
                        etNombreBase.visibility = android.view.View.VISIBLE
                        etTamanoMB.visibility = android.view.View.GONE
                        cbBorrarPartes.visibility = android.view.View.GONE
                        btnUnir.visibility = android.view.View.GONE
                        btnAccion.text = "Analizar carpeta MKV"
                    }
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        btnAccion.setOnClickListener {
            val ruta = etRuta.text.toString().trim()
            val file = File(ruta)
            if (!file.exists()) {
                tvLog.text = "[-] No existe la ruta: $ruta"
                return@setOnClickListener
            }

            when (tabActual) {
                0 -> {
                    val base = etNombreBase.text.toString().trim()
                    if (base.isEmpty()) {
                        tvLog.text = "[-] Escribe un nombre base (ej. Goku black)"
                        return@setOnClickListener
                    }
                    lifecycleScope.launch(Dispatchers.IO) {
                        val archivos = if (file.isDirectory) file.listFiles()?.toList() ?: emptyList() else listOf(file)
                        val sb = StringBuilder("Renombrando...\n")
                        for (f in archivos) {
                            if (f.isFile) {
                                val res = FileTools.renombrarExtraido(f, base)
                                if (res.name != f.name) sb.append("[✓] ${f.name} -> ${res.name}\n")
                            }
                        }
                        withContext(Dispatchers.Main) { tvLog.text = sb.toString() }
                    }
                }
                1 -> {
                    if (!file.isFile) {
                        tvLog.text = "[-] Para partir, escribe la ruta completa de un archivo."
                        return@setOnClickListener
                    }
                    val mb = etTamanoMB.text.toString().toLongOrNull() ?: 1024L
                    val salida = File(file.parentFile, "winrar - partes/Partes de ${file.name}")
                    tvLog.text = "[*] Partiendo ${file.name} en partes de ${mb}MB..."
                    lifecycleScope.launch(Dispatchers.IO) {
                        val partes = FileTools.partirArchivo(file, salida, mb)
                        withContext(Dispatchers.Main) {
                            tvLog.text = "[✓] Listo: ${partes.size} partes creadas en:\n${salida.absolutePath}"
                        }
                    }
                }
                2 -> {
                    val videos = (if (file.isDirectory) file.listFiles()?.toList() ?: emptyList() else listOf(file))
                        .filter { it.isFile && it.extension.lowercase() in listOf("mkv", "mp4", "avi", "mov") }
                    tvLog.text = if (videos.isEmpty()) {
                        "[-] Sin videos en $ruta"
                    } else {
                        "Videos encontrados (${videos.size}):\n" + videos.joinToString("\n") { "• ${it.name}" }
                    }
                }
            }
        }

        btnUnir.setOnClickListener {
            val file = File(etRuta.text.toString().trim())
            if (!file.isFile) {
                tvLog.text = "[-] Escribe la ruta de la primera parte (.part.00 o .001)."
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
