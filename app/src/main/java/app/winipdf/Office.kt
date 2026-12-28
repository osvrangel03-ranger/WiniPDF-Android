package app.winipdf

import android.content.Context
import app.opendocument.core.DocumentFile
import app.opendocument.core.FileType
import app.opendocument.core.Odr
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/**
 * Word, Excel y PowerPoint con OpenDocument.core.
 *
 * Mientras se edita hay una carpeta privada por documento con la "base" (copia exacta de lo que se abrió) y
 * "cambios.json" (lo editado desde entonces). Guardar aplica todos los cambios a una copia fresca de la base;
 * por eso el original no se toca hasta tener el resultado completo y comprobado, y Deshacer sobrevive a guardar.
 */
object Office {
    /** La biblioteca nativa se usa siempre desde este hilo. */
    val hilo = Executors.newSingleThreadExecutor()!!
    const val VACIO = "{\"version\":3,\"ops\":[]}"

    /** Documentos con el editor abierto: dos editores del mismo se pisarían. */
    val abiertos: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())

    val TIPOS = mapOf(
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    )

    fun crear(f: Formato, destino: File) {
        val t = when (f) { Formato.WORD -> FileType.OFFICE_OPEN_XML_DOCUMENT; Formato.EXCEL -> FileType.OFFICE_OPEN_XML_WORKBOOK; else -> FileType.OFFICE_OPEN_XML_PRESENTATION }
        Odr.createDocument(t).use { it.save(destino.path) }
    }

    fun abrir(f: File): DocumentFile = Odr.open(f.path).asDocumentFile()

    /** [base] con los [cambios] aplicados, en [salida]. Lanza un error antes que dejar un archivo a medias. */
    fun aplicar(base: File, cambios: String, salida: File) {
        abrir(base).document().use { d -> if (cambios != VACIO) d.edit(cambios); d.save(salida.path) }
        abrir(salida).document().close() // si no se puede volver a leer, no sirve
        if (salida.length() == 0L) throw IOException("archivo vacío")
    }

    // ---- carpeta de edición ----
    private fun raiz(c: Context) = File(c.filesDir, "edicion")
    fun sesion(c: Context, id: String) = File(raiz(c), id)

    class Borrador(val id: String, val base: File, val cambios: String, val nombre: String, val cuando: Long)

    /** Lo que quedó sin guardar de [id], si algo quedó. */
    fun borrador(c: Context, id: String): Borrador? = runCatching {
        val dir = sesion(c, id); val j = JSONObject(File(dir, "cambios.json").readText())
        Borrador(id, File(dir, j.getString("base")), j.getString("ops"), j.getString("nombre"), j.getLong("cuando")).takeIf { it.base.length() > 0 }
    }.getOrNull()

    fun pendientes(c: Context): List<Borrador> = raiz(c).list().orEmpty().filter { it !in abiertos }.mapNotNull { borrador(c, it) }

    fun anotar(c: Context, id: String, base: File, cambios: String, nombre: String) {
        val f = File(sesion(c, id), "cambios.json"); val t = File(f.path + ".tmp")
        t.outputStream().use { s -> s.write(JSONObject().put("base", base.name).put("ops", cambios).put("nombre", nombre).put("cuando", System.currentTimeMillis()).toString().toByteArray()); s.fd.sync() }
        if (!t.renameTo(f)) throw IOException("no se pudo anotar")
    }

    fun sinPendientes(c: Context, id: String) { File(sesion(c, id), "cambios.json").delete() }

    /** Cómo estaba el archivo antes de la primera vez que se guardó en la última edición. Se quedan las 15 más nuevas. */
    fun anterior(c: Context, id: String, ext: String) = File(File(c.filesDir, "anteriores").apply { mkdirs() }, "$id.$ext")

    fun respaldar(c: Context, id: String, ext: String, base: File) {
        val f = anterior(c, id, ext); val t = File(f.path + ".tmp"); base.copyTo(t, true)
        if (!t.renameTo(f)) throw IOException("no se pudo respaldar")
        f.setLastModified(System.currentTimeMillis())
        f.parentFile!!.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(15).forEach { it.delete() }
    }
}
