<div align="center">
  <img src="app/src/main/res/drawable/icon.jpg" alt="Winrar Editor Sidd" width="240" height="240" />
  <h1>Winrar Editor Sidd</h1>
  <p>
    Utilidad nativa para Android orientada a la extracción con motor <code>sevenzipjbinding</code>, división/unión en bloques y organización de bibliotecas de video.
  </p>
  <p>
    <sub>Android · Kotlin · GitHub Actions · Dark UI</sub>
  </p>
</div>

---

## Por qué existe este proyecto

La mayoría de extractores móviles te cortan el ritmo: o se traban con archivos grandes en segundo plano, o te pisan un video que ya tenías en la carpeta, o te obligan a renombrar capítulo por capítulo a mano después de descomprimir. **Winrar Editor Sidd** nació para resolver exactamente mi flujo diario: descomprimir lotes mezclados (`.rar`, `.rar5`, `.7z`, `.zip` y variantes), mover y dividir bloques pesados y dejar las series listas sin limpiar basura a mano.

---

## Pestañas y cómo está separado el trabajo

La interfaz mantiene un tema oscuro con acentos fríos y separa cada operación para que no se mezclen estados, barras de progreso ni logs:

| Pestaña | Enfoque | Comportamiento clave |
| :--- | :--- | :--- |
| **Extraer** | Descompresión por lotes y renombrado | Control de espacio previo, detección de claves, conflictos en destino y cola protegida contra doble ejecución. |
| **Partir/Unir** | Bloques y reconstrucción | División por tamaño en MB y unión de partes (`.part.00`, `.001`) con borrado opcional al terminar. |
| **MKV** | Inspección de biblioteca | Búsqueda y listado rápido de videos en carpetas o selecciones. |

---

## Funciones y reglas de negocio

### 1. Extracción, contraseñas e historial local
- **Cartel inicial según el lote:** si detecta archivos protegidos (incluidos encabezados cifrados que bloquean la apertura previa), entra directo al flujo de contraseña; si no, pide solo opciones de extracción.
- **Clave maestra `M` y excepciones `X`:** si marcás aplicar a todos, `M` se reutiliza sin pisarse cuando aparece un archivo con otra clave. En las excepciones solo se resuelve la clave (o se omite), respetando siempre lo que elegiste al inicio sobre renombrado y borrado.
- **Intentos sin límite:** no te corta por cantidad de intentos; vos decidís si reintentás, omitís o cancelás.
- **Historial con `PasswordStore`:** guarda contraseñas usadas sin duplicados, muestra un desplegable con subtítulo *"Contraseña guardada"* y permite borrar cualquiera desde su ícono de basurero.

### 2. Renombrado automático estricto (`x.y`)
Cuando escribís un nombre base, la regla no toca cualquier archivo suelto del paquete: exige que sea un **video** (`.mkv`, `.mp4`, `.avi`, `.mov`, `.webm`, `.ts`, `.m4v`) y que conserve el código `x.y` (o `x.y[total]`). Subtítulos, carátulas o notas quedan intactos.

```text
Archivo extraído: Idkwkwkd 2.5.mkv
Nombre base:      Goku black
Resultado final:  Goku black 2.5.mkv

Qué se conserva:  2.5 (temporada.episodio) + .mkv (extensión)
Qué se reemplaza: Idkwkwkd (prefijo del paquete)
Qué no se toca:   subtítulos (.srt/.ass), imágenes o archivos fuera del patrón
