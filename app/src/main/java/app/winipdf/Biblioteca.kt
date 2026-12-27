package app.winipdf

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

data class Documento(
    val id: String, val uri: Uri, val nombre: String, val formato: Formato, val abierto: Long,
    val posicion: String?, val progreso: Float, val paginas: Int, val opciones: String,
)

/**
 * Los documentos conocidos y por dónde va cada uno. La identidad sale del contenido (tamaño + primeros
 * 64 KB), así el progreso sobrevive a mover o renombrar el archivo y a abrirlo desde otra app.
 */
class Biblioteca private constructor(private val ctx: Context) : SQLiteOpenHelper(ctx, "biblioteca.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) = db.execSQL(
        """CREATE TABLE doc(id TEXT PRIMARY KEY, uri TEXT NOT NULL, nombre TEXT NOT NULL, formato TEXT NOT NULL,
           tam INTEGER, fecha INTEGER, origen TEXT NOT NULL, abierto INTEGER NOT NULL DEFAULT 0, posicion TEXT,
           progreso REAL NOT NULL DEFAULT 0, paginas INTEGER NOT NULL DEFAULT 0, opciones TEXT NOT NULL DEFAULT '')"""
    )

    override fun onUpgrade(db: SQLiteDatabase, vieja: Int, nueva: Int) {}

    private fun leer(c: Cursor): Documento? {
        fun s(n: String) = c.getString(c.getColumnIndexOrThrow(n))
        val f = Formato.entries.find { it.name == s("formato") } ?: return null
        return Documento(
            s("id"), Uri.parse(s("uri")), s("nombre"), f, s("abierto").toLong(), s("posicion"),
            c.getFloat(c.getColumnIndexOrThrow("progreso")), s("paginas").toInt(), s("opciones")
        )
    }

    private fun consultar(donde: String, args: Array<String>? = null, orden: String? = null): List<Documento> =
        readableDatabase.query("doc", null, donde, args, null, null, orden).use { c ->
            buildList { while (c.moveToNext()) leer(c)?.let(::add) }
        }

    fun buscar(id: String) = consultar("id=?", arrayOf(id)).firstOrNull()
    fun todos() = consultar("origen NOT IN ('$TEMPORAL','$PERDIDO')").sortedWith(compareBy(ordenNatural) { it.nombre })
    fun recientes() = consultar("abierto>0 AND origen NOT IN ('$TEMPORAL','$PERDIDO')", null, "abierto DESC").take(12)

    private fun cambiar(id: String, vararg v: Pair<String, Any?>) {
        val cv = ContentValues()
        for ((k, x) in v) when (x) {
            null -> cv.putNull(k); is Long -> cv.put(k, x); is Int -> cv.put(k, x); is Float -> cv.put(k, x); else -> cv.put(k, x.toString())
        }
        writableDatabase.update("doc", cv, "id=?", arrayOf(id))
    }

    fun marcarAbierto(id: String) = cambiar(id, "abierto" to System.currentTimeMillis())
    fun guardarAvance(id: String, posicion: String, progreso: Float, paginas: Int) =
        cambiar(id, "posicion" to posicion, "progreso" to progreso.coerceIn(0f, 1f), "paginas" to paginas)
    fun guardarOpciones(id: String, o: String) = cambiar(id, "opciones" to o)
    fun ponerTitulo(id: String, t: String) = cambiar(id, "nombre" to t)
    fun quitarDeRecientes(id: String) = cambiar(id, "abierto" to 0L)
    fun reiniciar(id: String) = cambiar(id, "posicion" to null, "progreso" to 0f, "abierto" to 0L)

    fun esSuelto(id: String) = readableDatabase.rawQuery("SELECT origen FROM doc WHERE id=?", arrayOf(id)).use { it.moveToFirst() && it.getString(0) == SUELTO }

    /** Solo lo saca de la lista: el archivo no se toca. */
    fun quitar(d: Documento) {
        cambiar(d.id, "origen" to PERDIDO)
        runCatching { ctx.contentResolver.releasePersistableUriPermission(d.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    // ---- entrada de archivos ----

    /** Anota un archivo abierto a mano o desde otra app. null: no es un formato conocido. */
    fun registrar(uri: Uri): Documento? {
        var nombre = uri.lastPathSegment?.substringAfterLast('/') ?: "Documento"; var tam = -1L
        if (uri.scheme == "content") runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) { it.getString(0)?.let { n -> nombre = n }; if (!it.isNull(1)) tam = it.getLong(1) }
            }
        }
        val fijo = runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
        return anotar(uri, nombre, tam, 0, if (fijo) SUELTO else TEMPORAL)?.let(::buscar)
    }

    private fun anotar(uri: Uri, nombre: String, tamDicho: Long, fecha: Long, origen: String): String? {
        val b = ByteArray(65536); var n = 0
        val tam = abrir(ctx, uri).use { p ->
            FileInputStream(p.fileDescriptor).let { while (n < b.size) { val k = it.read(b, n, b.size - n); if (k <= 0) break; n += k } }
            if (p.statSize > 0) p.statSize else tamDicho
        }
        val f = Formato.detectar(b.copyOf(n), nombre) ?: return null
        val h = MessageDigest.getInstance("SHA-1").apply { update(b, 0, n); update(tam.toString().toByteArray()) }
        val id = h.digest().joinToString("") { "%02x".format(it) }
        val db = writableDatabase
        val previo = db.rawQuery("SELECT origen FROM doc WHERE id=?", arrayOf(id)).use { if (it.moveToFirst()) it.getString(0) else null }
        val cv = ContentValues().apply { put("uri", uri.toString()); put("tam", tam); put("fecha", fecha); put("origen", origen) }
        when {
            previo == null -> {
                cv.put("id", id); cv.put("formato", f.name)
                cv.put("nombre", nombre.substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { nombre })
                db.insertOrThrow("doc", null, cv)
            }
            // un permiso prestado no reemplaza a uno que dura, ni un archivo suelto a su carpeta
            origen == TEMPORAL && previo != TEMPORAL && previo != PERDIDO -> {}
            origen == SUELTO && (previo.startsWith("content:") || previo == TELEFONO) -> {}
            // copias del mismo archivo: se queda la primera mientras exista
            origen == TELEFONO && previo == TELEFONO && File(buscar(id)?.uri?.path ?: "").exists() -> {}
            else -> db.update("doc", cv, "id=?", arrayOf(id))
        }
        return id
    }

    /** Permiso para leer todo el almacenamiento, que solo da el usuario. */
    fun veTodo() = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    private fun conocidos(origen: String) = HashMap<String, Triple<String, Long, Long>>().also { m ->
        readableDatabase.rawQuery("SELECT uri,id,tam,fecha FROM doc WHERE origen=?", arrayOf(origen)).use {
            while (it.moveToNext()) m[it.getString(0)] = Triple(it.getString(1), it.getLong(2), it.getLong(3))
        }
    }

    /** Memoria interna y tarjetas SD, sin carpetas ocultas ni las privadas de otras apps. */
    private fun escanearTelefono(avance: () -> Unit) {
        val conocidos = conocidos(TELEFONO); val vistos = HashSet<String>(); var nuevos = 0
        val raices = if (Build.VERSION.SDK_INT >= 30) ctx.getSystemService(StorageManager::class.java).storageVolumes.mapNotNull { it.directory }
            else @Suppress("DEPRECATION") listOf(Environment.getExternalStorageDirectory())
        val privadas = raices.flatMap { listOf(File(it, "Android/data"), File(it, "Android/obb")) }.toSet()
        val pendientes = ArrayDeque(raices)
        while (pendientes.isNotEmpty()) for (f in pendientes.removeFirst().listFiles().orEmpty()) {
            if (f.name.startsWith(".")) continue
            if (!Formato.quiza(f.name)) { if (f.isDirectory && f !in privadas) pendientes += f; continue }
            if (!f.isFile) continue
            val uri = Uri.fromFile(f); val tam = f.length(); val fecha = f.lastModified(); val ya = conocidos[uri.toString()]
            if (ya != null && ya.second == tam && ya.third == fecha) { vistos += ya.first; continue }
            runCatching { anotar(uri, f.name, tam, fecha, TELEFONO) }.getOrNull()?.let {
                vistos += it
                if (ya != null && ya.first != it) cambiar(ya.first, "origen" to PERDIDO) // el archivo cambió por dentro: entra el nuevo, sale el viejo
            }
            if (++nuevos % 20 == 0) avance()
        }
        // Se confirma archivo por archivo: un fallo de lectura no los saca. Los de una SD vuelven, con su avance, al montarla.
        for ((uri, v) in conocidos) if (v.first !in vistos && !File(Uri.parse(uri).path!!).exists()) cambiar(v.first, "origen" to PERDIDO)
    }

    fun carpetas(): List<Uri> = ctx.contentResolver.persistedUriPermissions.map { it.uri }.filter { DocumentsContract.isTreeUri(it) }

    fun olvidarCarpeta(arbol: Uri) {
        writableDatabase.execSQL("UPDATE doc SET origen='$PERDIDO' WHERE origen=?", arrayOf(arbol.toString()))
        runCatching { ctx.contentResolver.releasePersistableUriPermission(arbol, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    /** Recorre las carpetas elegidas. Lo que no cambió no se vuelve a leer. Llamar fuera del hilo principal. */
    fun escanear(avance: () -> Unit) {
        val todo = veTodo()
        if (todo) escanearTelefono(avance)
        else writableDatabase.execSQL("UPDATE doc SET origen='$PERDIDO' WHERE origen='$TELEFONO'") // sin permiso ya no se pueden abrir
        for (arbol in carpetas()) {
            if (todo && arbol.authority == "com.android.externalstorage.documents") continue // ya se recorrió arriba
            val conocidos = conocidos(arbol.toString())
            val vistos = HashSet<String>(); var completo = true; var nuevos = 0
            val pendientes = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(arbol)))
            while (pendientes.isNotEmpty()) {
                val hijos = DocumentsContract.buildChildDocumentsUriUsingTree(arbol, pendientes.removeFirst())
                val c = runCatching {
                    ctx.contentResolver.query(hijos, arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED), null, null, null)
                }.getOrNull()
                if (c == null) { completo = false; continue }
                c.use {
                    while (c.moveToNext()) {
                        val docId = c.getString(0); val nombre = c.getString(1) ?: continue
                        if (c.getString(2) == Document.MIME_TYPE_DIR) { if (!nombre.startsWith(".")) pendientes += docId; continue }
                        if (!Formato.quiza(nombre)) continue
                        val uri = DocumentsContract.buildDocumentUriUsingTree(arbol, docId); val tam = c.getLong(3); val fecha = c.getLong(4)
                        val ya = conocidos[uri.toString()]
                        if (ya != null && ya.second == tam && ya.third == fecha) { vistos += ya.first; continue }
                        runCatching { anotar(uri, nombre, tam, fecha, arbol.toString()) }.onSuccess { id -> id?.let(vistos::add) }.onFailure { completo = false }
                        if (++nuevos % 20 == 0) avance()
                    }
                }
            }
            if (completo) for ((id) in conocidos.values) if (id !in vistos) cambiar(id, "origen" to PERDIDO)
        }
        avance()
    }

    companion object {
        private const val SUELTO = "suelto"
        private const val TEMPORAL = "temporal"
        private const val PERDIDO = "perdido"
        private const val TELEFONO = "telefono"
        @Volatile private var una: Biblioteca? = null
        fun de(c: Context) = una ?: synchronized(this) { una ?: Biblioteca(c.applicationContext).also { una = it } }

        /** Descriptor de solo lectura y con saltos. Si el proveedor da un tubo, se copia a la caché. */
        fun abrir(ctx: Context, uri: Uri): ParcelFileDescriptor {
            val p = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw java.io.FileNotFoundException(uri.toString())
            if (runCatching { android.system.Os.lseek(p.fileDescriptor, 0, android.system.OsConstants.SEEK_CUR) }.isSuccess) return p
            val t = File.createTempFile("tubo", null, ctx.cacheDir)
            try {
                ParcelFileDescriptor.AutoCloseInputStream(p).use { e -> t.outputStream().use { e.copyTo(it) } }
                return ParcelFileDescriptor.open(t, ParcelFileDescriptor.MODE_READ_ONLY)
            } finally { t.delete() } // el descriptor abierto lo mantiene vivo
        }
    }
}
