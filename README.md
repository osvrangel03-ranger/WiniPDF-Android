# WiniPDF para Android

<p align="center"><img src="icono/icono-512.png" width="130" alt="WiniPDF"></p>

<h3 align="center"><a href="https://github.com/osvrangel03-ranger/WiniPDF-Android/releases/download/v0.3.2/WiniPDF-0.3.2.apk">⬇ Descargar WiniPDF para Android (.apk, 29 MB)</a></h3>
<p align="center"><sub>Android 8 o posterior · ¿Buscas la de computadora? <a href="https://github.com/osvrangel03-ranger/WiniPDF">WiniPDF para Windows</a></sub></p>

Un lector de **PDF, EPUB y cómics** que también **crea y edita Word, Excel y
PowerPoint**. Sencillo, rápido y en español. Sin anuncios, sin cuentas y **sin permiso de internet**: tus documentos no salen del teléfono.

## Qué hace

- **Todos o Colecciones.** Abre algo rápido desde "Todos", o ten tu biblioteca
  ordenada en "Colecciones". La app vuelve a la vista donde la dejaste.
- **Colecciones que son carpetas de verdad.** Se crean donde tú elijas y el orden
  se conserva aunque dejes la app. Cada una muestra su avance, lo que estás leyendo
  y lo que falta.
- **Recuerda por dónde ibas**, aunque muevas o renombres el archivo.
- **PDF:** desplazamiento continuo, zoom, ir a página y páginas oscuras.
- **EPUB:** tamaño de letra, índice, y pasar página o desplazar.
- **Cómics CBR y CBZ:** deslizar o tocar los lados, zoom y lectura de derecha a izquierda.
- **Word, Excel y PowerPoint:** crea, abre y edita DOCX, XLSX y PPTX. Los cambios se
  respaldan solos mientras escribes, y siempre puedes sacar la versión anterior.
- **Temas** WiniAmber (claro) y WiniCarbon (oscuro).
- Aparece en "Abrir con" para esos formatos.

## Instalar

1. Descarga el APK y ábrelo en el teléfono.
2. Android pedirá permiso para instalar apps de esa fuente: es normal fuera de Google Play.
3. Al entrar, la app ofrece buscar en todo el teléfono. El permiso de acceso a los
   archivos es opcional para leer, pero las colecciones lo necesitan.

Para actualizar, instala la versión nueva encima. Si desinstalas, se pierde el progreso.

## Límites conocidos

- Probada solo en un Samsung Galaxy S23.
- No abre cómics con contraseña ni en RAR4 sólido, una variante antigua.
- Los PDF con contraseña necesitan Android 15 o posterior.
- La edición de Office es nueva: conserva una copia de los documentos importantes.
- DOC, XLS, PPT y los documentos de Office con contraseña solo se leen.
- El formato se parece mucho al de Office, pero no es idéntico: cambian algunas letras y
  cortes de renglón, y el encabezado y el pie se ven, pero no se editan.
- En PDF todavía no hay búsqueda de texto, selección ni enlaces.

## Relación con WiniPDF para Windows

Comparten nombre, identidad y temas, pero no código. La edición de Office solo está en Android. La de
[Windows](https://github.com/osvrangel03-ranger/WiniPDF) es un fork de SumatraPDF;
esta se escribió desde cero en Kotlin.

## Compilar

Necesitas JDK 17 o posterior, el SDK de Android 37.2 y Gradle 9.9. Con `JAVA_HOME` y `ANDROID_HOME` definidos:

```powershell
.\armar.ps1
```

Sin la llave de `firma/`, que no está en el repositorio, sale firmada con la de depuración.

## Créditos y licencia

- [Readium Kotlin Toolkit](https://github.com/readium/kotlin-toolkit) (BSD-3-Clause), para EPUB.
- [libarchive](https://github.com/libarchive/libarchive) (BSD) mediante
  [libarchive-android](https://github.com/zhanghai/libarchive-android) (Apache 2.0), para cómics.
- [OpenDocument.core](https://github.com/opendocument-app/OpenDocument.core) 7.17.0 (MPL-2.0), para Word, Excel y PowerPoint.
- AndroidX (Apache 2.0).
- Identidad, icono y dirección de diseño: **Osvaldo** ([@osvrangel03-ranger](https://github.com/osvrangel03-ranger)).
  Desarrollo asistido por herramientas de IA.

Código bajo [GPL-3.0](LICENSE), igual que WiniPDF para Windows.
