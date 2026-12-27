package app.winipdf

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArraySet

/** Lee ZIP, RAR4, RAR5, 7z y TAR con libarchive. */
object Archivador {
    /** Recorre las imágenes en el orden del archivo; [usar] devuelve false para terminar. */
    fun recorrer(ctx: Context, uri: Uri, usar: (nombre: String, guardar: (File) -> Unit) -> Boolean) {
        Biblioteca.abrir(ctx, uri).use { p ->
            val a = Archive.readNew()
            try {
                Archive.setCharset(a, "UTF-8".toByteArray())
                Archive.readSupportFilterAll(a); Archive.readSupportFormatAll(a)
                Archive.readOpenFd(a, p.fd, 65536)
                while (true) {
                    val e = Archive.readNextHeader(a); if (e == 0L) break
                    if (ArchiveEntry.filetype(e) != ArchiveEntry.AE_IFREG) continue
                    val nombre = ArchiveEntry.pathnameUtf8(e) ?: ArchiveEntry.pathname(e)?.let { String(it) } ?: continue
                    if (!esImagen(nombre)) continue
                    if (ArchiveEntry.isEncrypted(e)) throw IOException("Este cómic tiene contraseña y WiniPDF todavía no los abre.")
                    if (!usar(nombre) { destino ->
                            ParcelFileDescriptor.open(destino, ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
                                .use { Archive.readDataIntoFd(a, it.fd) }
                        }) break
                }
            } finally { runCatching { Archive.readFree(a) } }
        }
    }

    private fun esImagen(n: String): Boolean {
        val s = n.substringAfterLast('/').substringAfterLast('\\')
        return !s.startsWith(".") && !n.contains("__MACOSX") &&
            s.substringAfterLast('.', "").lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "heic")
    }

    fun explicar(e: Throwable): String {
        val m = e.message.orEmpty()
        return when {
            m.contains("solid", true) -> "Este cómic usa RAR4 sólido, una variante antigua que WiniPDF todavía no abre."
            m.contains("encrypt", true) || m.contains("passphrase", true) -> "Este cómic tiene contraseña y WiniPDF todavía no los abre."
            e is IOException && m.startsWith("Este") -> m
            else -> "No se pudo abrir el cómic: el archivo está dañado o incompleto."
        }
    }
}

/**
 * Un cómic abierto. Las páginas se sacan una sola vez a la caché, empezando por la que se está leyendo;
 * así pasar página es leer un archivo, también en los RAR sólidos que solo se pueden recorrer en orden.
 */
class Comic(private val ctx: Context, private val doc: Documento) {
    private val dir = File(ctx.cacheDir, "comics/${doc.id}")
    private val lista = File(dir, "lista")
    private val listas = CopyOnWriteArraySet<Int>()
    @Volatile private var cerrado = false
    var paginas = 0; private set

    fun archivo(i: Int): File? = File(dir, i.toString()).takeIf { i in listas }

    /** Bloquea: llamar en su propio hilo. [alContar] avisa el total y [alSacar] cada página lista. */
    fun abrir(desde: Int, alContar: (Int) -> Unit, alSacar: (Int) -> Unit) {
        dir.mkdirs(); dir.setLastModified(System.currentTimeMillis())
        if (lista.exists()) { // ya estaba completo
            paginas = lista.readText().toInt()
            if ((0 until paginas).all { File(dir, "$it").exists() }) {
                listas += 0 until paginas; alContar(paginas); for (i in 0 until paginas) alSacar(i); return
            }
        }
        val nombres = ArrayList<String>()
        Archivador.recorrer(ctx, doc.uri) { n, _ -> nombres += n; !cerrado }
        if (cerrado) return
        if (nombres.isEmpty()) throw IOException("Este archivo no tiene imágenes dentro.")
        // por posición y no por nombre: puede haber nombres repetidos
        val numero = IntArray(nombres.size)
        nombres.indices.sortedWith { a, b -> ordenNatural.compare(nombres[a], nombres[b]) }.forEachIndexed { pag, k -> numero[k] = pag }
        paginas = nombres.size; alContar(paginas)
        val ini = numero.indexOf(desde.coerceIn(0, paginas - 1))
        fun sacar(rango: IntRange) {
            var k = -1
            Archivador.recorrer(ctx, doc.uri) { _, guardar ->
                k++
                if (k in rango) {
                    val pag = numero[k]; val t = File(dir, "$pag.tmp")
                    guardar(t); t.renameTo(File(dir, "$pag")); listas += pag; alSacar(pag)
                }
                !cerrado && k < rango.last
            }
        }
        sacar(ini until paginas)
        if (ini > 0 && !cerrado) sacar(0 until ini)
        if (listas.size == paginas) lista.writeText(paginas.toString())
        limpiar()
    }

    fun cerrar() { cerrado = true }

    /** Deja en caché los cómics más recientes, hasta 600 MB. */
    private fun limpiar() {
        var total = 0L
        for (d in dir.parentFile?.listFiles().orEmpty().sortedByDescending { it.lastModified() }) {
            total += d.listFiles().orEmpty().sumOf { it.length() }
            if (total > 600L shl 20 && d != dir) d.deleteRecursively()
        }
    }
}
