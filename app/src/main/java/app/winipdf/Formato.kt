package app.winipdf

import android.app.Activity

/**
 * Formatos que abre la app. Para sumar uno: agregar aquí su valor con la pantalla
 * que lo abre, reconocerlo en [detectar] y darle portada en Portadas.
 */
enum class Formato(val etiqueta: String, val pantalla: Class<out Activity>) {
    PDF("PDF", PdfActivity::class.java),
    EPUB("EPUB", EpubActivity::class.java),
    COMIC("Cómic", ComicActivity::class.java),
    WORD("Word", OfficeActivity::class.java),
    EXCEL("Excel", OfficeActivity::class.java),
    POWERPOINT("PowerPoint", OfficeActivity::class.java);

    /** Se editan, así que no tienen "por dónde vas" ni una identidad que salga del contenido. */
    val office get() = pantalla == OfficeActivity::class.java

    companion object {
        const val CABECERA = 1100

        /** Manda el contenido, no el nombre: hay .cbr que por dentro son ZIP y al revés. */
        fun detectar(b: ByteArray, nombre: String): Formato? {
            val ext = nombre.substringAfterLast('.', "").lowercase()
            fun empieza(vararg v: Int) = b.size >= v.size && v.indices.all { b[it] == v[it].toByte() }
            val texto = String(b, 0, minOf(b.size, CABECERA), Charsets.ISO_8859_1)
            return when {
                texto.contains("%PDF-") -> PDF // la norma permite basura antes, hasta 1024 bytes
                empieza('P'.code, 'K'.code, 3, 4) -> when {
                    texto.startsWith("mimetypeapplication/epub+zip", 30) || ext == "epub" -> EPUB
                    ext in COMICS -> COMIC
                    else -> OFFICE[ext]?.takeIf { ext.length == 4 }
                }
                // Los de antes de 2007 y los que tienen contraseña
                empieza(0xD0, 0xCF, 0x11, 0xE0) -> OFFICE[ext]
                empieza('R'.code, 'a'.code, 'r'.code, '!'.code) || empieza('7'.code, 'z'.code, 0xBC, 0xAF) ||
                    texto.startsWith("ustar", 257) -> if (ext in COMICS) COMIC else null
                else -> null
            }
        }

        private val COMICS = setOf("cbz", "cbr", "cb7", "cbt")
        private val OFFICE = mapOf("docx" to WORD, "doc" to WORD, "xlsx" to EXCEL, "xls" to EXCEL, "pptx" to POWERPOINT, "ppt" to POWERPOINT)
        private val EXTENSIONES = COMICS + OFFICE.keys + setOf("pdf", "epub")

        /** Para no abrir al escanear una carpeta lo que seguro no es de aquí. */
        fun quiza(nombre: String) = !nombre.startsWith("~$") && nombre.substringAfterLast('.', "").lowercase() in EXTENSIONES
    }
}

/** Orden de personas: "pagina 2" antes que "pagina 10". */
val ordenNatural = Comparator<String> { a, b ->
    var i = 0; var j = 0; var r = 0
    while (r == 0 && i < a.length && j < b.length) {
        if (a[i].isDigit() && b[j].isDigit()) {
            val x = a.substring(i).takeWhile(Char::isDigit); val y = b.substring(j).takeWhile(Char::isDigit)
            val p = x.trimStart('0'); val q = y.trimStart('0')
            r = if (p.length != q.length) p.length - q.length else p.compareTo(q)
            i += x.length; j += y.length
        } else { r = a[i].lowercaseChar().compareTo(b[j].lowercaseChar()); i++; j++ }
    }
    if (r != 0) r else if ((a.length - i) != (b.length - j)) (a.length - i) - (b.length - j) else a.compareTo(b)
}
