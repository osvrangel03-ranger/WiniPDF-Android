package app.winipdf

import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Lo que OpenDocument.core no dibuja: encabezados, pies, marcas de agua, colores de tabla, gráficas...
 * Aquí se saca del archivo lo necesario y assets/fidelidad.js lo pinta en la página. Solo afecta a cómo se ve:
 * nada de esto llega al documento que se guarda. Sin nada de Android, para poder probarlo en la PC.
 */
object Fidelidad {
    private val PARTES = Regex(
        "word/(document|styles|settings|numbering|theme/theme\\d+|(header|footer|charts/chart)\\d*|_rels/(document|(header|footer)\\d*)\\.xml)\\.(xml|rels)" +
            "|xl/(workbook|styles|theme/theme\\d+|(drawings/drawing|charts/chart)\\d*|_rels/workbook\\.xml|(worksheets|drawings)/_rels/[^/]+\\.xml)\\.(xml|rels)" +
            "|ppt/(presentation|tableStyles|theme/theme1|slides/slide\\d+|charts/chart\\d*|_rels/presentation\\.xml|slides/_rels/slide\\d+\\.xml)\\.(xml|rels)")
    private const val TOPE = 24L shl 20 // más que esto, el teléfono no lo aguanta dentro de una página

    /**
     * Copia para ver: el motor no aplica el estilo por omisión ("Normal") a los párrafos que no lo nombran, y Word
     * no lo escribe. Aquí se nombra. Los elementos y su orden no cambian, así que lo editado vale para el original.
     */
    fun copiaParaVer(f: File, salida: File): Boolean = ZipFile(f).use { z ->
        fun leer(n: String) = z.getEntry(n)?.takeIf { it.size in 1..TOPE }?.let { e -> z.getInputStream(e).use { it.readBytes() }.toString(Charsets.UTF_8) }
        val estilos = leer("word/styles.xml") ?: return false; val doc = leer("word/document.xml") ?: return false
        val normal = Regex("<w:style\\b[^>]*>").findAll(estilos).map { it.value }.find { it.contains("w:type=\"paragraph\"") && Regex("w:default=\"(1|true|on)\"").containsMatchIn(it) }
            ?.let { Regex("w:styleId=\"([^\"]+)\"").find(it)?.groupValues?.get(1) } ?: return false
        val nuevo = nombrarEstilo(doc, normal)
        ZipOutputStream(salida.outputStream().buffered()).use { s ->
            for (e in z.entries()) { if (e.isDirectory) continue
                s.putNextEntry(ZipEntry(e.name)); if (e.name == "word/document.xml") s.write(nuevo.toByteArray()) else if (e.name == "word/numbering.xml" && e.size in 1..TOPE) s.write(simbolos(leer(e.name)!!).toByteArray()) else z.getInputStream(e).use { it.copyTo(s) }; s.closeEntry()
            }
        }
        true
    }

    /** Las viñetas de Word usan las letras Symbol y Wingdings, que Android no tiene: se cambian por su igual. */
    private fun simbolos(x: String) = Regex("(?<=<w:lvlText w:val=\")[\uF000-\uF0FF](?=\")").replace(x) { when (it.value[0].code and 0xFF) { 0xA7 -> "\u25AA"; 0xD8 -> "\u27A2"; 0xFC -> "\u2713"; 0x76 -> "\u2756"; 0xA8, 0x6F -> "\u25A1"; 0xE0 -> "\u2192"; else -> "\u2022" } }

    private val PARRAFO = Regex("<w:p(?=[\\s>/])[^>]*>")

    fun nombrarEstilo(x: String, estilo: String): String {
        val b = StringBuilder(x.length + x.length / 8); var i = 0; val nombre = "<w:pStyle w:val=\"$estilo\"/>"
        for (m in PARRAFO.findAll(x)) {
            val fin = m.range.last + 1
            if (m.value.endsWith("/>")) { b.append(x, i, fin - 2).append("><w:pPr>").append(nombre).append("</w:pPr></w:p>"); i = fin; continue }
            b.append(x, i, fin); i = fin
            var j = fin; while (j < x.length && x[j].isWhitespace()) j++
            when {
                x.startsWith("<w:pPr/>", j) -> { b.append("<w:pPr>").append(nombre).append("</w:pPr>"); i = j + 8 }
                x.startsWith("<w:pPr>", j) -> { var k = j + 7; while (k < x.length && x[k].isWhitespace()) k++; if (!x.startsWith("<w:pStyle", k)) { b.append("<w:pPr>").append(nombre); i = j + 7 } }
                else -> b.append("<w:pPr>").append(nombre).append("</w:pPr>")
            }
        }
        return b.append(x, i, x.length).toString()
    }

    /** Mete en la página los datos y el programa que la completa, antes de que arranquen los del motor. */
    fun completar(pagina: File, f: File, programa: String): Boolean {
        val datos = datos(f) ?: return false
        val h = pagina.readText(); val c = h.indexOf("<body"); val i = if (c < 0) -1 else h.indexOf("<script", c); if (i < 0) return false
        pagina.bufferedWriter().use { s -> s.write(h, 0, i); s.write("<script>window.WINI="); s.write(datos); s.write(";\n"); s.write(programa); s.write("</script>"); s.write(h, i, h.length - i) }
        return true
    }

    private fun datos(f: File): String? = ZipFile(f).use { z ->
        val entradas = z.entries().asSequence().associateBy { it.name }; var total = 0L
        val b = StringBuilder("{\"partes\":{"); val rels = ArrayList<Pair<String, String>>(); var n = 0
        fun texto(e: ZipEntry) = z.getInputStream(e).use { it.readBytes() }.toString(Charsets.UTF_8)
        fun poner(k: String, v: String) { if (n++ > 0) b.append(','); cadena(b, k); b.append(':'); cadena(b, v) }
        for ((k, e) in entradas) {
            val hoja = k.startsWith("xl/worksheets/") && k.endsWith(".xml")
            if (!hoja && !PARTES.matches(k)) continue
            if (e.size > TOPE) continue
            var x = texto(e)
            // De una hoja solo hace falta lo que va después de los datos: puede medir muchos megas.
            if (hoja) { val i = x.indexOf("</sheetData>"); x = "<h xmlns:r=\"r\">" + (if (i < 0) "" else Regex("<conditionalFormatting.*?</conditionalFormatting>|<drawing\\b[^>]*/>", RegexOption.DOT_MATCHES_ALL).findAll(x, i).joinToString("") { it.value }) + "</h>" }
            total += x.length; if (total > TOPE) return null
            if (k.endsWith(".rels") && !k.contains("/_rels/document.xml") && !k.contains("workbook") && !k.contains("presentation") && !k.contains("/slides/")) rels += k to x
            poner(k, x)
        }
        b.append("},\"medios\":{"); n = 0; val vistos = HashSet<String>()
        for ((k, x) in rels) for (m in Regex("Target=\"([^\"]+)\"").findAll(x)) {
            val r = resolver(k.substringBefore("_rels/"), m.groupValues[1]); val e = entradas[r] ?: continue
            val tipo = when (r.substringAfterLast('.').lowercase()) { "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "gif" -> "image/gif"; "bmp" -> "image/bmp"; "svg" -> "image/svg+xml"; "webp" -> "image/webp"; else -> continue }
            if (!vistos.add(r) || e.size > 8L shl 20 || total + e.size > TOPE) continue
            total += e.size; poner(r, "data:$tipo;base64," + Base64.getEncoder().encodeToString(z.getInputStream(e).use { it.readBytes() }))
        }
        b.append("}}").toString()
    }

    private fun resolver(base: String, destino: String): String {
        if (destino.startsWith("/")) return destino.drop(1)
        val p = ArrayList<String>(); for (s in (base + destino).split('/')) when (s) { "..", -> if (p.isNotEmpty()) p.removeAt(p.size - 1); "", "." -> {}; else -> p += s }
        return p.joinToString("/")
    }

    private fun cadena(b: StringBuilder, s: String) {
        b.append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> b.append('\\').append(c)
            c < ' ' || c == '<' || c == '\u2028' || c == '\u2029' -> b.append(String.format("\\u%04x", c.code)) // el < no debe cerrar el <script>
            else -> b.append(c)
        }
        b.append('"')
    }
}
