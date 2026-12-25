package com.sidd.winrareditor.utils

import android.content.Context
import com.sidd.winrareditor.WorkService
import com.sidd.winrareditor.ui.Dialogs
import com.sidd.winrareditor.ui.RespuestaExcepcion
import com.sidd.winrareditor.ui.RespuestaPassword
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ExtractionController {
    suspend fun ejecutarLote(
        context: Context,
        objetivoInicial: List<File>,
        modoDestino: Int,
        destinoPersonalizado: String,
        onGuardarRuta: (String) -> Unit,
        onQuitarDeLista: (File) -> Unit,
        onProgreso: (texto: String, pct: Int) -> Unit,
        onEstado: (titulo: String, log: String) -> Unit,
        onFinalizado: () -> Unit
    ) {
        var objetivo = objetivoInicial.filter { it.isFile && it.extension.lowercase() in ArchiveExtractor.extsComprimidos }
        var passwordGlobal: String? = null
        var passwordInicial: String? = null
        val passwordsPorArchivo = mutableMapOf<File, String>()
        val omitidosPorPassword = mutableSetOf<File>()
        var eliminarGlobal = false

        fun carpetaDestino(archivo: File): File = when (modoDestino) {
            1 -> archivo.parentFile ?: File(destinoPersonalizado)
            2 -> File(destinoPersonalizado)
            else -> File(archivo.parentFile ?: File(destinoPersonalizado), archivo.nameWithoutExtension)
        }

        try {
            if (objetivo.isEmpty()) {
                onEstado("Sin archivos", "No hay comprimidos válidos seleccionados.")
                return
            }
            onProgreso("Analizando comprimidos...", 0)
            var inspecciones = objetivo.associateWith { ArchiveExtractor.listarContenido(it) }
            val tamanos = objetivo.map { archivo ->
                val entradas = inspecciones[archivo]
                archivo to (entradas?.filterNot { it.esCarpeta }?.sumOf { it.tamano }?.takeIf { it > 0L }
                    ?: ArchiveExtractor.calcularTamanoDescomprimido(archivo))
            }
            val totalNecesario = tamanos.sumOf { it.second }
            val espacioLibre = ArchiveExtractor.obtenerEspacioLibre(carpetaDestino(objetivo.first()))
            if (totalNecesario > espacioLibre) {
                if (objetivo.size == 1) {
                    Dialogs.mostrarEspacioInsuficienteSimple(context, totalNecesario, espacioLibre)
                    onEstado("Espacio insuficiente", "No hay suficiente espacio libre en la ruta de destino.")
                    return
                }
                val filtrados = Dialogs.mostrarEspacioInsuficienteInteractivo(context, tamanos, espacioLibre)
                if (filtrados.isNullOrEmpty()) {
                    onEstado("Cancelado", "Extracción cancelada por espacio insuficiente.")
                    return
                }
                objetivo = filtrados
            }

            val algunoProtegido = objetivo.any { ArchiveExtractor.requierePasswordArchivo(it) }
            val respuestaInicial = if (algunoProtegido) {
                val primero = objetivo.firstOrNull { ArchiveExtractor.requierePasswordArchivo(it) } ?: objetivo.first()
                Dialogs.pedirPasswordDialog(context, primero.name, objetivo.count { ArchiveExtractor.requierePasswordArchivo(it) }, "", false)
            } else {
                Dialogs.pedirOpcionesExtraccion(context, objetivo.size, "", false)
            }
            if (respuestaInicial !is RespuestaPassword.Extraer) {
                onEstado("Cancelado", "Extracción cancelada por el usuario.")
                return
            }
            eliminarGlobal = respuestaInicial.eliminarAlExtraer
            passwordInicial = respuestaInicial.password
            val protegidos = objetivo.filter { ArchiveExtractor.requierePasswordArchivo(it) }
            val primeroProtegido = protegidos.firstOrNull()
            if (respuestaInicial.aplicarATodos && !passwordInicial.isNullOrEmpty()) {
                passwordGlobal = passwordInicial
                protegidos.forEach { passwordsPorArchivo[it] = passwordInicial!! }
            } else if (!passwordInicial.isNullOrEmpty() && primeroProtegido != null) {
                passwordsPorArchivo[primeroProtegido] = passwordInicial!!
            } else if (primeroProtegido != null) {
                when (val respuesta = Dialogs.pedirExcepcionPassword(
                    context, primeroProtegido.name, "Ingresa la contraseña para analizar:"
                )) {
                    is RespuestaExcepcion.Reintentar -> passwordsPorArchivo[primeroProtegido] = respuesta.password
                    RespuestaExcepcion.Omitir -> omitidosPorPassword.add(primeroProtegido)
                    RespuestaExcepcion.Cancelar -> {
                        onEstado("Cancelado", "Análisis cancelado al solicitar la contraseña.")
                        return
                    }
                }
            }

            // Si no se eligió contraseña maestra, solicita una por cada otro comprimido protegido.
            if (passwordGlobal == null) {
                for (protegido in protegidos.filter { it != primeroProtegido }) {
                    when (val respuesta = Dialogs.pedirExcepcionPassword(
                        context, protegido.name, "Ingresa la contraseña para analizar:"
                    )) {
                        is RespuestaExcepcion.Reintentar -> passwordsPorArchivo[protegido] = respuesta.password
                        RespuestaExcepcion.Omitir -> omitidosPorPassword.add(protegido)
                        RespuestaExcepcion.Cancelar -> {
                            onEstado("Cancelado", "Análisis cancelado al solicitar contraseñas.")
                            return
                        }
                    }
                }
            }
            objetivo = objetivo.filterNot { it in omitidosPorPassword }
            if (objetivo.isEmpty()) {
                onEstado("Sin archivos", "Todos los comprimidos protegidos fueron omitidos.")
                return
            }
            inspecciones = objetivo.associateWith { archivo ->
                ArchiveExtractor.listarContenido(archivo, passwordsPorArchivo[archivo] ?: passwordGlobal)
            }

            data class VideoPendiente(val archivo: File, val ruta: String)
            val videos = mutableListOf<VideoPendiente>()
            for (archivo in objetivo) {
                for (entrada in inspecciones[archivo].orEmpty()) {
                    if (entrada.esCarpeta || !FileTools.esVideo(entrada.ruta)) continue
                    if (FileTools.detectarCapitulo(File(entrada.ruta).name) == null) videos.add(VideoPendiente(archivo, entrada.ruta))
                }
            }
            val renombres = mutableMapOf<String, String>()
            var aplicarATodos = false
            for ((indice, video) in videos.withIndex()) {
                val respuesta = Dialogs.pedirRenombradoVideo(
                    context,
                    File(video.ruta).name,
                    mostrarAplicarATodas = indice == 0 && videos.size > 1,
                    mostrarPreguntaInicial = !aplicarATodos
                )
                if (!respuesta.omitir) {
                    val extension = File(video.ruta).extension
                    val nombreSeguro = respuesta.nombre.replace("/", "_").replace("\\", "_").trim().trimEnd('.')
                    if (nombreSeguro.isNotBlank()) {
                        renombres[video.archivo.absolutePath + "::" + video.ruta] = if (extension.isNotEmpty()) "$nombreSeguro.$extension" else nombreSeguro
                    }
                }
                if (indice == 0 && respuesta.aplicarATodas) aplicarATodos = true
            }

            onProgreso("Preparando ${objetivo.size} comprimido(s)...", 0)
            onEstado("Extrayendo...", "Análisis previo completado. Iniciando extracción.")
            val sb = StringBuilder()
            var extraidos = 0
            var renombrados = 0
            var eliminados = 0
            var cancelado = false
            val totalArchivos = objetivo.size.coerceAtLeast(1)

            for ((idx, archivo) in objetivo.withIndex()) {
                if (cancelado) break
                val destino = carpetaDestino(archivo)
                onGuardarRuta(destino.absolutePath)
                val protegida = ArchiveExtractor.requierePasswordArchivo(archivo)
                var passAUsar = when {
                    passwordGlobal != null -> passwordGlobal
                    protegida -> passwordsPorArchivo[archivo]
                    else -> null
                }
                val progreso: (Int) -> Unit = { itemPct ->
                    val pct = (((idx * 100) + itemPct) / totalArchivos).coerceIn(0, 100)
                    onProgreso("${idx + 1}/$totalArchivos · ${archivo.name}", pct)
                    WorkService.actualizarProgreso(context, "Extrayendo...", archivo.name, pct)
                }
                val transformar: (String) -> String = { ruta ->
                    val separador = ruta.lastIndexOf('/')
                    val carpeta = if (separador >= 0) ruta.substring(0, separador + 1) else ""
                    val nombre = if (separador >= 0) ruta.substring(separador + 1) else ruta
                    val renombrado = renombres["${archivo.absolutePath}::$ruta"]
                    val capitulo = FileTools.detectarCapitulo(nombre)
                    val finalNombre = renombrado ?: capitulo?.nombreLimpio ?: nombre
                    if (finalNombre != nombre) renombrados++
                    carpeta + finalNombre
                }
                var resultado = ArchiveExtractor.extraerConSevenZip(
                    archivo, destino, passAUsar, onProgress = progreso,
                    onArchivoExiste = { existe -> Dialogs.mostrarArchivoExistente(context, existe) },
                    transformarRuta = transformar
                )
                while (resultado.requierePassword && !cancelado) {
                    when (val respuesta = Dialogs.pedirExcepcionPassword(context, archivo.name)) {
                        RespuestaExcepcion.Cancelar -> {
                            cancelado = true
                            sb.append("Extracción cancelada por el usuario.\n")
                        }
                        RespuestaExcepcion.Omitir -> {
                            sb.append("— Omitido: ${archivo.name}\n")
                            break
                        }
                        is RespuestaExcepcion.Reintentar -> {
                            passAUsar = respuesta.password
                            resultado = ArchiveExtractor.extraerConSevenZip(
                                archivo, destino, passAUsar, onProgress = progreso,
                                onArchivoExiste = { existe -> Dialogs.mostrarArchivoExistente(context, existe) },
                                transformarRuta = transformar
                            )
                        }
                    }
                    if (cancelado) break
                }
                if (cancelado) break
                var reparado = false
                if (resultado.esDanado) {
                    if (Dialogs.mostrarRepararDanado(context, archivo.name)) {
                        resultado = ArchiveExtractor.intentarRepararArchivo(archivo, destino, passAUsar, progreso)
                        reparado = true
                        sb.append(if (resultado.archivos.isNotEmpty()) "• Recuperación parcial: ${archivo.name}\n" else "× No se pudo reparar: ${archivo.name}\n")
                    } else sb.append("— Dañado (se dejó intacto): ${archivo.name}\n")
                }
                if (resultado.archivos.isNotEmpty()) {
                    extraidos += resultado.archivos.size
                    sb.append("✓ ${archivo.name} (${resultado.archivos.size})\n")
                    sb.append("  ↳ ${ArchiveExtractor.normalizarRuta(destino.absolutePath)}\n")
                    val esperados = inspecciones[archivo]?.count { !it.esCarpeta }
                    val completo = !reparado && !resultado.requierePassword && !resultado.esDanado &&
                        resultado.error == null && (esperados != null && esperados == resultado.archivos.size)
                    if (eliminarGlobal && completo && archivo.exists() && archivo.delete()) {
                        eliminados++
                        sb.append("  × Original eliminado: ${archivo.name}\n")
                    } else if (eliminarGlobal && !completo) {
                        sb.append("  ! Original conservado: extracción no verificada como completa.\n")
                    }
                    withContext(Dispatchers.Main) { onQuitarDeLista(archivo) }
                } else if (!resultado.requierePassword && !resultado.esDanado) {
                    sb.append("× ${archivo.name}: ${resultado.error ?: "No se pudo extraer"}\n")
                }
            }
            val extra = if (eliminados > 0) ", $eliminados eliminado(s)" else ""
            sb.append("\n$extraidos archivo(s) extraído(s), $renombrados nombre(s) ajustado(s)$extra.")
            onEstado(if (cancelado) "Extracción cancelada" else "Extracción finalizada", sb.toString().trim())
        } finally {
            WorkService.detener(context)
            onFinalizado()
        }
    }
}
