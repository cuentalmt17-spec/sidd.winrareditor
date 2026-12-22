<div align="center">
  <img src="app/src/main/res/drawable/icon.jpg" alt="Winrar Editor Sidd" width="240" height="240" />
  <h1>Winrar Editor Sidd</h1>
  <p>
    Utilidad nativa para Android orientada a la extracción con motor <code>sevenzipjbinding</code>, división/unión en bloques e inspección y organización de bibliotecas <code>.mkv</code>.
  </p>
  <p>
    <sub>Android · Kotlin · GitHub Actions · Dark UI</sub>
  </p>
</div>

---

## Por qué existe este proyecto

La mayoría de extractores móviles te cortan el ritmo: se traban con archivos grandes en segundo plano, pisan un video que ya tenías en la carpeta o te obligan a renombrar capítulo por capítulo después de descomprimir. **Winrar Editor Sidd** nació para resolver mi flujo diario: descomprimir lotes mezclados (`.rar`, `.rar5`, `.7z`, `.zip` y variantes), dividir o unir bloques pesados y dejar las series inspeccionadas y listas sin limpiar basura a mano.

---

## Pestañas y cómo está separado el trabajo

La interfaz mantiene un tema oscuro con acentos fríos y separa cada operación para que no se mezclen estados, rutas, barras de progreso ni logs:

| Pestaña | Enfoque | Comportamiento clave |
| :--- | :--- | :--- |
| **Extraer** | Descompresión por lotes y renombrado | Control de espacio previo, detección de claves, resolución de conflictos en destino y cola protegida contra doble ejecución. |
| **Partir/Unir** | Bloques y reconstrucción | División por tamaño en MB y unión de partes (`.part.00`, `.001`) con borrado opcional al terminar. |
| **MKV** | Inspección técnica y renombrado | Lectura directa de pistas internas (video, audio y subtítulos), tarjetas animadas y renombrado por lote con patrón `x.y`. |

---

## Funciones y reglas de negocio

### 1. Extracción, contraseñas e historial local
* **Cartel inicial según el lote:** si detecta archivos protegidos (incluidos encabezados cifrados que bloquean la apertura previa), entra directo al flujo de contraseña; si no, pide solo opciones de extracción.
* **Clave maestra `M` y excepciones `X`:** si marcás aplicar a todos, `M` se reutiliza sin pisarse cuando aparece un archivo con otra clave. En las excepciones solo se resuelve la clave (o se omite), respetando lo elegido al inicio sobre renombrado y borrado.
* **Intentos sin límite:** no corta por cantidad de intentos; vos decidís si reintentás, omitís o cancelás.
* **Historial con `PasswordStore`:** guarda contraseñas usadas sin duplicados, muestra un desplegable con subtítulo *"Contraseña guardada"* y permite borrar cualquiera desde su ícono de basurero.

### 2. Inspección MKV nativa (`MkvInspector`)
Lee los metadatos directamente desde la cabecera **EBML** del archivo `.mkv` sin depender de binarios externos (`ffprobe`/`mkvmerge`), con respaldo automático en `MediaExtractor` si un archivo tiene una estructura inusual:
* **Datos generales:** tamaño, duración y bitrate estimado.
* **Pistas detalladas:** resolución, códec (`H.264`, `H.265`, `AAC`, `ASS`, `SRT`, etc.), idioma, canales y frecuencia.
* **Títulos internos y flags:** expone el nombre real incrustado en cada pista (`«Español Latino»`, `«FORZADO»`, marcas de agua) junto con badges visuales `DEF` y `FORZ`.
* **Vista en tarjetas animadas:** cada episodio se renderiza en su propia tarjeta oscura con chips de color por tipo de pista (Video, Audio, Subs) y entrada escalonada.

### 3. Renombrado automático estricto (`x.y`)
Disponible tanto al extraer como en lote desde la pestaña **MKV**. Cuando escribís un nombre base, exige que sea un **video** (`.mkv`, `.mp4`, `.avi`, `.mov`, `.webm`, `.ts`, `.m4v`) y conserva el código `x.y` (o `x.y[total]` si completás el total de temporada para `T2+`). Subtítulos, carátulas o notas quedan intactos.

```text
Archivo extraído: Idkwkwkd 2.5.mkv
Nombre base:      Goku black
Resultado final:  Goku black 2.5.mkv

Qué se conserva:  2.5 (temporada.episodio) + .mkv (extensión)
Qué se reemplaza: Idkwkwkd (prefijo del paquete)
Qué no se toca:   subtítulos (.srt/.ass), imágenes o archivos fuera del patrón
