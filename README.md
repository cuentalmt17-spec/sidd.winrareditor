<div align="center">
  <img src="app/src/main/res/drawable/icon.jpg" alt="Winrar Editor Sidd" width="240" height="240" />
  <h1>Winrar Editor Sidd</h1>
  <p>
    Utilidad nativa para Android orientada a la extracción con motor <code>sevenzipjbinding</code>, división/unión de bloques y organización de bibliotecas de video.
  </p>
  <p>
    <sub>Android · Kotlin · GitHub Actions · Dark UI</sub>
  </p>
</div>

---

## Descripción

**Winrar Editor Sidd** reúne en una interfaz oscura, minimalista y con pestañas aisladas (**Extraer**, **Partir/Unir** y **MKV**) las herramientas necesarias para trabajar con archivos pesados sin pisar procesos ni perder el orden de tus carpetas.

## Funciones principales

- **Extracción inteligente y contraseña maestra**  
  Soporte para `.rar`, `.rar5`, `.7z`, `.zip` y formatos compatibles, con un único cartel según haya o no archivos protegidos, contraseña maestra (`M`) con excepciones (`X`) sin borrar ni pisar la clave principal, intentos ilimitados e historial local con desplegable y borrado individual.
- **Renombrado automático estricto por patrón `x.y`**  
  Si activás el renombrado automático, la app actúa únicamente sobre archivos de **video** cuyo nombre tenga el código de temporada y episodio `x.y` (ignorando subtítulos, imágenes u otros extras), reemplazando el prefijo sucio por el nombre base elegido y conservando `x.y` y la extensión:
  ```text
  Archivo extraído: Idkwkwkd 2.5.mkv
  Nombre base:      Goku black
  Resultado final:  Goku black 2.5.mkv

  Qué se conserva:  "2.5" (temporada.episodio) + ".mkv" (extensión)
  Qué se ignora:    "Idkwkwkd" (se reemplaza) · subtítulos/imágenes (no se tocan)
