package app.winipdf

import java.io.File
import java.io.IOException
import java.io.InputStream

/** Mover y copiar archivos del usuario. Regla: el original solo se borra cuando la copia ya está completa en el disco. */
object Traslado {
    fun limpiarNombre(n: String) = n.map { if (it in "/\\:*?\"<>|" || it < ' ') ' ' else it }.joinToString("").trim().trimStart('.').trimEnd('.', ' ').take(120).trim()

    /** "libro.pdf", "libro (1).pdf"...: nunca se escribe encima de otro archivo. */
    fun libre(dir: File, nombre: String): File {
        val punto = nombre.lastIndexOf('.').let { if (it <= 0) nombre.length else it }
        var f = File(dir, nombre); var i = 1
        while (f.exists()) f = File(dir, nombre.substring(0, punto) + " (${i++})" + nombre.substring(punto))
        return f
    }

    /** [tam]: lo que debe medir, o -1 si no se sabe. */
    fun copiar(abrir: () -> InputStream, dir: File, nombre: String, tam: Long, fecha: Long): File {
        val t = File.createTempFile(".wini", ".parcial", dir)
        try {
            var n = 0L
            t.outputStream().use { s -> abrir().use { n = it.copyTo(s, 1 shl 17) }; s.flush(); s.fd.sync() }
            if (t.length() != n || (tam >= 0 && n != tam)) throw IOException("copia incompleta")
            if (fecha > 0) t.setLastModified(fecha)
            val d = libre(dir, nombre)
            if (!t.renameTo(d)) throw IOException("no se pudo guardar $nombre")
            return d
        } finally { t.delete() }
    }

    fun mover(f: File, dir: File): File {
        val tam = f.length(); val d = libre(dir, f.name)
        if (f.renameTo(d)) return d // mismo disco: instantáneo
        val c = copiar({ f.inputStream() }, dir, f.name, tam, f.lastModified()) // de la SD al teléfono o al revés
        if (!f.delete()) { c.delete(); throw IOException("no se pudo quitar ${f.name} de su lugar") }
        return c
    }
}
