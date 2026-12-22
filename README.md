<div align="center">
  <img src="app/src/main/res/drawable/icon.jpg" alt="Winrar Editor Sidd" width="220" height="220" />
  <h1>Winrar Editor Sidd</h1>
  <p>
    Una app para Android que armé para descomprimir archivos grandes, partir/unir partes y ordenar mis videos <code>.mkv</code> sin renegar.
  </p>
</div>

---

## ¿Qué hace?

La hice básicamente para resolver mi flujo diario: en vez de usar tres apps distintas o que se me cuelgue un extractor en segundo plano, acá tengo todo separado en tres pestañas:

* **Extraer:** descomprime `.rar`, `.rar5`, `.7z`, `.zip` y archivos divididos usando `sevenzipjbinding`. Detecta si tienen contraseña, te deja guardar las que ya usaste y avisa si ya existe un archivo con ese nombre para no pisarlo.
* **Partir/Unir:** divide archivos pesados por MB y vuelve a unir partes (`.part.00`, `.001`, etc.), con la opción de borrar las partes cuando termina.
* **MKV:** analiza la carpeta para ver qué pistas trae cada video y te deja renombrarlos todos juntos.

## Algunas cosas útiles

### Inspector de MKV
Lee directamente la info de adentro del `.mkv` (sin necesidad de `ffprobe` ni nada externo) y te lo muestra en tarjetas:
* Peso, duración y bitrate aproximado.
* Pistas de video, audio y subtítulos con su idioma, códec y canales.
* Los títulos internos reales de cada pista (por ejemplo `Español Latino`, `FORZADO`, etc.) y si están marcadas como `DEF` o `FORZ`.

### Renombrado rápido (`x.y`)
Si ponés un nombre base, cambia el prefijo raro del archivo pero respeta el número de temporada/episodio y la extensión. No toca subtítulos ni imágenes.

```text
Antes:   Idkwkwkd 2.5.mkv
Base:    Goku black
Después: Goku black 2.5.mkv
