# WiniPDF para Android: progreso

Lector de PDF, EPUB y cómics (CBR y CBZ) para el S23. Sin anuncios, cuentas ni permiso de internet.

## Estado al 2026-12-26: versión 0.2.0, funciona en el S23

- **0.1.0**: se cerraba al crear las portadas. Corregido en la 0.1.1.
- **0.1.1**: Osvaldo confirmó en su S23 que abre y escanea bien todo el teléfono.
- **0.2.0**: colecciones, burbuja doble, menús nuevos y memoria de la última vista. Osvaldo la probó en su S23 y respondió "todo bien" a la lista de colecciones, copiar, y reabrir en la misma vista y página. También confirmó que EPUB y cómics abren bien.

- **Publicada** el 2026-12-26 como versión estable: <https://github.com/osvrangel03-ranger/WiniPDF-Android>, GPL-3.0, enlazada con el repositorio de Windows en ambos sentidos. **Faltan las capturas** en el README y la release.
- Con GPL-3.0, la licencia UnRAR de junrar no es compatible: descartarlo para RAR4 sólido salvo que se cambie la licencia.

### Qué trae la 0.2.0 (pedido por Osvaldo)
- Burbuja doble Todos / Colecciones. La app reabre en la última vista, incluida la colección abierta.
- Colección = carpeta real, creada donde el usuario elija o ya existente. Dentro: avance total, Leyendo, Sin empezar y Leídos.
- Agregar documentos moviendo o copiando; aviso especial para los de WhatsApp. Quitar una colección no borra nada.
- "Elegir archivo" abre un archivo o una carpeta, también de USB. "Actualizar" vuelve a buscar en todo el teléfono.
- El + de la barra se quitó hasta que haya editor: volverá para crear documentos (etapa 2).

### Comprobado en la PC
- El reconocimiento de formatos acierta con 100 PDF, 12 EPUB y 3 CBR reales de la Biblioteca y con 6 cómics de muestra.
- Mover y copiar (`pruebas/PruebaTraslado.java`): no pisa archivos, y si algo falla el original sigue en su sitio. No se probó entre memoria y tarjeta SD.
- El orden de páginas es natural (2 antes que 10).
- libarchive 3.8.4 (el `tar` de Windows, no la copia que va en la app) sacó idénticas las páginas de RAR4, RAR5 y RAR5 sólido.
- El APK no pide internet. Pide acceso a todos los archivos, para encontrar documentos y ordenar colecciones; sin él se eligen carpetas o archivos.

### Lista de pruebas en el S23 (lo no confirmado sigue pendiente)
1. Actualizar sobre la 0.1.0, dar el permiso y ver que encuentre todo, con portadas y nombres. También negar el permiso y usar una carpeta.
2. PDF: desplazar, zoom nítido, ir a página, girar, cerrar y reabrir en el mismo lugar.
3. EPUB: que cargue sin permiso de internet, pasar página, letra, índice, reabrir.
4. CBZ, RAR4, RAR5 y RAR5 sólido (`pruebas/muestras`): deslizar, tocar lados, zoom, sentido de lectura, reabrir.
5. Colecciones: crear, agregar carpeta existente, mover, copiar, progreso conservado, reabrir en la misma vista. "Elegir archivo" con una USB.
6. "Abrir con" desde Mis Archivos y WhatsApp. Temas claro y oscuro. Icono en el lanzador.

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
| Colecciones | Carpetas de verdad, no etiquetas | El orden se conserva sin la app |
| Copias | Un documento con varias copias comparte progreso | La identidad sale del contenido |
| Interfaz | Vistas de Android, sin Compose | Menos peso y menos que descargar |

## Límites conocidos

- **RAR4 sólido no abre**: libarchive no lo admite; la app lo explica. junrar 8.1.2 (248 KB, Maven Central) dice leer RAR hasta v7 y con contraseña. Usa la licencia UnRAR; falta la decisión de Osvaldo.
- Cómics con contraseña: no. PDF con contraseña: solo en Android 15 o posterior.
- PDF sin búsqueda de texto, selección ni enlaces.
- Un archivo abierto desde otra app con permiso temporal recuerda su página, pero no aparece en la biblioteca.

## Cómo se arma

`armar.ps1` compila, firma y deja el APK aquí. Usa el Gradle y el SDK de `Tools\android-simplymusic` solo para leer, y caché propia en `Tools\android-winipdf`.

**Respaldar `firma\`**: no está en git. Sin esa llave no se puede actualizar la app instalada sin perder el progreso.

## Etapa 2: prueba de Office en curso

Word, Excel y PowerPoint con OpenDocument.core 7.17.0 (MPL-2.0, Maven Central). El módulo `prueba-office` arma una app aparte, "Prueba Office" (`app.winipdf.prueba`), que solo trabaja con copias.

- **Peso**: el paquete es de 172 MB, pero en la app suma unos 5 MB (solo arm64 y sin símbolos de depuración, que quita el NDK de `Tools\android-emugames`).
- **Según su documentación**: crea, edita y guarda DOCX, XLSX y PPTX, sin internet. La edición ocurre en un WebView y al guardar se aplica al archivo.
- **Sin comprobar**: que corra en el S23, que el teclado escriba bien y que Word o WPS abran lo guardado.

Si funciona: agregar los formatos en `Formato.kt`, su pantalla y su portada; el + para crear preguntando dónde; autoguardado en una carpeta privada de la app (no en la caché, que Android puede vaciar). Si falla: plan B, Collabora.
