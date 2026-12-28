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
        var objetivo = objetivoInicial
        var passwordGlobal: String? = null
        var nombreBaseGlobal = ""
        var eliminarGlobal = false

        try {
            val carpetaRef = when (modoDestino) {
                1 -> objetivo.first().parentFile ?: File(destinoPersonalizado)
                2 -> File(destinoPersonalizado)
                else -> objetivo.first().parentFile ?: File(destinoPersonalizado)
            }
            val espacioLibre = ArchiveExtractor.obtenerEspacioLibre(carpetaRef)
            val conTamano = objetivo.map { it to ArchiveExtractor.calcularTamanoDescomprimido(it) }
            val totalNecesario = conTamano.sumOf { it.second }

            if (totalNecesario > espacioLibre) {
                if (objetivo.size == 1) {
                    Dialogs.mostrarEspacioInsuficienteSimple(context, totalNecesario, espacioLibre)
                    onEstado("Espacio insuficiente", "No hay suficiente espacio libre en la ruta de destino.")
                    return
                } else {
                    val filtrados = Dialogs.mostrarEspacioInsuficienteInteractivo(context, conTamano, espacioLibre)
                    if (filtrados.isNullOrEmpty()) {
                        onEstado("Cancelado", "Extracción cancelada por espacio insuficiente.")
                        return
                    }
                    objetivo = filtrados
                }
            }

            val algunoProtegido = objetivo.any { ArchiveExtractor.requierePasswordArchivo(it) }
            val respuestaInicial = if (algunoProtegido) {
                val primerProtegido = objetivo.firstOrNull { ArchiveExtractor.requierePasswordArchivo(it) } ?: objetivo.first()
                Dialogs.pedirPasswordDialog(context, primerProtegido.name, objetivo.size, nombreBaseGlobal, eliminarGlobal)
            } else {
                Dialogs.pedirOpcionesExtraccion(context, objetivo.size, nombreBaseGlobal, eliminarGlobal)
            }

            if (respuestaInicial is RespuestaPassword.Cancelar) {
                onEstado("Cancelado", "Extracción cancelada por el usuario.")
                return
            }
            if (respuestaInicial is RespuestaPassword.Extraer) {
                nombreBaseGlobal = respuestaInicial.nombreBase
                eliminarGlobal = respuestaInicial.eliminarAlExtraer
                if (respuestaInicial.aplicarATodos && respuestaInicial.password.isNotEmpty()) {
                    passwordGlobal = respuestaInicial.password
                }
            }

            onProgreso("Preparando ${objetivo.size} archivo(s)...", 0)
            onEstado("Extrayendo...", "Iniciando proceso.")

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
                onGuardarRuta(carpetaDestino.absolutePath)

                var passAUsar: String? = passwordGlobal ?: (
                    if (respuestaInicial is RespuestaPassword.Extraer && idx == 0 && respuestaInicial.password.isNotEmpty()) {
                        respuestaInicial.password
                    } else {
                        null
                    }
                )

                val onProgress: (Int) -> Unit = { itemPct ->
                    val globalPct = (((idx * 100) + itemPct) / totalArchivos).coerceIn(0, 100)
                    onProgreso("$numeroActual/$totalArchivos · ${f.name}", globalPct)
                    WorkService.actualizarProgreso(context, "Extrayendo...", f.name, globalPct)
                }

                var resultado = ArchiveExtractor.extraerConSevenZip(
                    archivo = f,
                    destDir = carpetaDestino,
                    password = passAUsar,
                    onProgress = onProgress,
                    onArchivoExiste = { existe -> Dialogs.mostrarArchivoExistente(context, existe) }
                )

                while (resultado.requierePassword && !cancelado) {
                    when (val resp = Dialogs.pedirExcepcionPassword(context, f.name)) {
                        RespuestaExcepcion.Cancelar -> {
                            cancelado = true
                            sb.append("Extracción cancelada por el usuario.\n")
                            break
                        }
                        RespuestaExcepcion.Omitir -> {
                            sb.append("— Omitido: ${f.name}\n")
                            break
                        }
                        is RespuestaExcepcion.Reintentar -> {
                            passAUsar = resp.password
                            resultado = ArchiveExtractor.extraerConSevenZip(
                                archivo = f,
                                destDir = carpetaDestino,
                                password = passAUsar,
                                onProgress = onProgress,
                                onArchivoExiste = { existe -> Dialogs.mostrarArchivoExistente(context, existe) }
                            )
                        }
                    }
                }
                if (cancelado) break

                if (resultado.esDanado) {
                    val reparar = Dialogs.mostrarRepararDanado(context, f.name)
                    if (reparar) {
                        resultado = ArchiveExtractor.intentarRepararArchivo(f, carpetaDestino, passAUsar, onProgress)
                        sb.append(
                            if (resultado.archivos.isNotEmpty()) "• Reparado parcialmente: ${f.name}\n"
                            else "× No se pudo reparar (se dejó intacto): ${f.name}\n"
                        )
                    } else {
                        sb.append("— Dañado (se dejó intacto): ${f.name}\n")
                    }
                }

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
                    withContext(Dispatchers.Main) { onQuitarDeLista(f) }
                } else if (!resultado.requierePassword && !resultado.esDanado) {
                    sb.append("× ${f.name}: ${resultado.error ?: "No se pudo extraer"}\n")
                }
            }

            val extraMsg = if (eliminados > 0) ", $eliminados eliminado(s)" else ""
            val tituloFinal = if (!cancelado) "Extracción completada" else "Extracción cancelada"
            sb.append("\n$extraidos extraído(s), $renombrados renombrado(s)$extraMsg.")
            onEstado(tituloFinal, sb.toString().trim())
        } finally {
            WorkService.detener(context)
            onFinalizado()
        }
    }
}
