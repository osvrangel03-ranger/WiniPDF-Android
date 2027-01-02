# WiniPDF para Android: progreso

Lector de PDF, EPUB y cómics (CBR y CBZ), con edición de Word, Excel y PowerPoint, para el S23. Sin anuncios, cuentas ni permiso de internet.

## Estado al 2026-12-28: COMPLETADO Y ESTABLE (hoy en la 0.3.3)

Osvaldo cerró el proyecto: le sirve como está y **no queda nada pendiente**. Lo que se agregue desde aquí es un complemento o una actualización, solo si él lo pide. Lo que abajo figura como faltante o no probado es registro histórico y límites conocidos, no tareas.

## Historial hasta el 2026-12-26: versión 0.2.0, funciona en el S23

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

### Para retomarlo

- Versión actual: `numero = 7`, `nombre = "0.3.3"`.
- Publicada: rama `main`, etiqueta `v0.3.3`. Antes de cada versión, subir `numero` y `nombre` en `app\build.gradle`.
- El NDK (solo para recortar símbolos) se toma de `Tools\android-emugames\sdk\ndk`. Si se borra esa carpeta, el APK crece o hay que ajustar `ndkPath`. Si se borra `Tools\android-simplymusic`, faltarán Gradle y el SDK.
- Banco para comparar con Office en la PC, sin teléfono: `pruebas\muestras\banco-office` (no se sube). `muestras.py` crea los documentos, `r.mjs` los dibuja con el mismo motor en WebAssembly (7.17.0), `cdp.mjs` toma la captura con Edge y `ref-*.pdf` son la referencia de Office.
- La sesión de Claude donde se hizo ("WiniPDF para Android: icono y lector") se cerró el 2026-12-28 y lo útil se pasó a estas notas; si ya no aparece, está en Archivadas.

## Etapa 2: Office dentro de WiniPDF (0.3.0, en la rama `office`)

Osvaldo pidió pasar directo a la versión conjunta. **Compila y está firmada con la misma llave; no se ha probado en un aparato.** La 0.2.0 sigue siendo la estable (`main`, etiqueta `v0.2.0` y release). No juntar `office` con `main` ni publicarla hasta que él la confirme.

- **Biblioteca**: OpenDocument.core 7.17.0 (MPL-2.0, Maven Central). Edita en un WebView, sin internet. El APK pasa de 16 a 29 MB.
- **Abre y edita** DOCX, XLSX y PPTX; **solo lee** DOC, XLS, PPT y los que tienen contraseña.
- **Botón +**: crea Word, Excel, PowerPoint o una colección y pregunta nombre y carpeta. Sin el permiso general, pregunta el propio Android.
- **Se abre para leer**; "Editar" muestra las herramientas. Guardar es a mano.
- **Guardado** (`Office.kt`): los cambios se aplican a una copia fresca de lo que se abrió, el resultado se vuelve a leer y solo entonces reemplaza al archivo de golpe. Si otra app lo cambió mientras tanto, pregunta.
- **Autoguardado**: 8 segundos después de un cambio y al salir de la app, en la carpeta privada, nunca sobre el archivo. Al volver ofrece recuperar.
- **Versión anterior**: antes del primer guardado de cada edición se aparta cómo estaba (las últimas 15). Se saca desde los tres puntos.
- **Identidad**: la de Office es su ubicación, no su contenido, porque cambia al editarse. En las colecciones van en "Documentos" y no cuentan para el avance de lectura.
- `prueba-office` ya cumplió: borrarlo cuando la 0.3.0 quede confirmada.

**Comprobado en PC**: reconoce Word, Excel y PowerPoint reales y rechaza uno falso; permisos sin cambios (sin internet).
**Falta en el S23**: escribir con el teclado, guardar y reabrir, abrir lo guardado en Word o WPS, recuperar tras cerrar de golpe, documentos grandes.

**Volver atrás**: Android no deja instalar la 0.2.0 encima de la 0.3.0, y desinstalar borra el progreso. Si hay que regresar, armar el código de `v0.2.0` con un número de versión mayor. La base de datos no cambió, así que el progreso se conserva.

### 0.3.1: que se vea como en Office

Osvaldo abrió un Word con membrete y no se parecía a su PDF. El motor no dibuja encabezados, pies, marcas de agua, colores de celda ni párrafo, estilos de tabla, gráficas, formas ni formato condicional, y no aplica el estilo "Normal" si el archivo no lo nombra.

- `Fidelidad.kt` + `assets/fidelidad.js`: se dibuja desde una copia retocada y encima se pinta lo que falta. **Los cambios se siguen aplicando al original**: los identificadores de la copia son los mismos (comprobado) y nada de esto llega al archivo guardado. Si algo falla, se ve como en la 0.3.0.
- Word ahora va por hojas con sus márgenes.
- **Comprobado en PC** contra Office real con tres Word, un Excel y un PowerPoint de muestra: se ven casi iguales; lo editado cae en su lugar y Word abre lo guardado. **No probado en el teléfono.**
- **Sigue distinto**: letras que Android no tiene (Aptos, Calibri), así que el renglón corta en otro lado; una fila de tabla alta pasa entera a la hoja siguiente; varias secciones usan los márgenes, encabezado y pie de la primera; no hay gráficas dentro del cuerpo de un Word, SmartArt, sombras ni bordes de estilo por fila.
- El membrete se ve pero no se edita.

### 0.3.2: icono nuevo

Osvaldo eligió la propuesta D1: la hoja ámbar con la esquina doblada completa sobre fondo oscuro, con la etiqueta "Wini PDF". Al no usar el borde del icono como hoja, ningún recorte de Android la rompe. El dibujo está en `icono/anterior-0.3.2.svg`; `generar-anterior.py` hace el icono viejo.

**Publicada el 28 de diciembre de 2026** a pedido de Osvaldo: `office` se juntó con `main`, etiqueta y release `v0.3.2`.

### 0.3.3: el icono de escritorio (2027-01-01)

Osvaldo pidió usar el mismo icono que WiniPDF para Windows: el documento con la etiqueta WINI dentro del cubo de ámbar. Solo cambian el icono y el número de versión.

- `icono/generar.py` repite el dibujo de `diseno/icono-capsula/generar.py` de la versión de Windows y crea los recursos.
- El canto biselado del cubo no va en el teléfono: Android recorta el icono en círculo o cuadrado y lo cortaría disparejo. El ámbar llena todo el fondo.
- Comprobado en PC: misma llave y mismos permisos que la 0.3.2. Publicada el 2027-01-01 a pedido de Osvaldo, sin confirmación todavía de cómo se ve en el S23.
