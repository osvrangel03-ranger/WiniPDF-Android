# WiniPDF para Android: progreso

Lector de PDF, EPUB y cómics (CBR y CBZ) para el S23. Sin anuncios, cuentas ni permiso de internet.

## Estado al 2026-12-26: versión 0.1.1, armada; falta probarla en el S23

- **0.1.0 falló en el S23 de Osvaldo**: abría, listaba los PDF y se cerraba al crear las portadas (prefijo de archivo temporal de una sola letra; Java exige tres). El mismo error habría dejado sin portada a EPUB y cómics.
- **0.1.1** corrige eso y agrega la búsqueda en todo el teléfono, que pidió Osvaldo. Compila y está firmada; **no se ha probado en un aparato**.
- La etapa 1 no está cerrada hasta pasar la lista de abajo en el S23.

### Comprobado en la PC
- El reconocimiento de formatos acierta con 100 PDF, 12 EPUB y 3 CBR reales de la Biblioteca y con 6 cómics de muestra.
- El orden de páginas es natural (2 antes que 10).
- libarchive 3.8.4 (el `tar` de Windows, no la copia que va en la app) sacó idénticas las páginas de RAR4, RAR5 y RAR5 sólido.
- El APK no pide internet. Pide acceso a todos los archivos, solo para encontrar documentos; sin él se eligen carpetas o archivos.

### Falta probar en el S23
1. Actualizar sobre la 0.1.0, dar el permiso y ver que encuentre todo, con portadas y nombres. También negar el permiso y usar una carpeta.
2. PDF: desplazar, zoom nítido, ir a página, girar, cerrar y reabrir en el mismo lugar.
3. EPUB: que cargue sin permiso de internet, pasar página, letra, índice, reabrir.
4. CBZ, RAR4, RAR5 y RAR5 sólido (`pruebas/muestras`): deslizar, tocar lados, zoom, sentido de lectura, reabrir.
5. "Abrir con" desde Mis Archivos y WhatsApp. Temas claro y oscuro. Icono en el lanzador.

La virtualización de la PC está apagada en la BIOS: el emulador necesitaría encenderla y bajar 1.2 GB.

## Decisiones

| Tema | Elección | Por qué |
| --- | --- | --- |
| PDF | `PdfRenderer` de Android, con vista propia | Ya viene en el teléfono; no suma peso |
| EPUB | Readium Kotlin Toolkit 3.4.0 (BSD-3-Clause) | Paginado, índice y posición resueltos |
| Cómics | libarchive-android 1.1.7 (Apache 2.0; libarchive es BSD) | Lee ZIP, RAR4 y RAR5 con licencia libre |
| Formato | Por contenido, no por extensión | Los CBR de la Biblioteca son ZIP por dentro |
| Progreso | Identidad por contenido (tamaño y primeros 64 KB) | Sobrevive a mover o renombrar el archivo |
| Búsqueda | Recorre memoria y SD, sin carpetas ocultas ni `Android/data` y `Android/obb` | Google Play restringe este permiso: habría que justificarlo si algún día se publica ahí |
| Interfaz | Vistas de Android, sin Compose | Menos peso y menos que descargar |

## Límites conocidos

- **RAR4 sólido no abre**: libarchive no lo admite; la app lo explica. junrar 8.1.2 (248 KB, Maven Central) dice leer RAR hasta v7 y con contraseña. Usa la licencia UnRAR; falta la decisión de Osvaldo.
- Cómics con contraseña: no. PDF con contraseña: solo en Android 15 o posterior.
- PDF sin búsqueda de texto, selección ni enlaces.
- Un archivo abierto desde otra app con permiso temporal recuerda su página, pero no aparece en la biblioteca.

## Cómo se arma

`armar.ps1` compila, firma y deja el APK aquí. Usa el Gradle y el SDK de `Tools\android-simplymusic` solo para leer, y caché propia en `Tools\android-winipdf`.

**Respaldar `firma\`**: no está en git. Sin esa llave no se puede actualizar la app instalada sin perder el progreso.

## Etapa 2 (sin empezar)

Word, Excel y PowerPoint; base prevista: OpenDocument.core. Para sumar un formato: valor nuevo en `Formato.kt`, su pantalla y su portada en `Portadas.kt`.
