package app.winipdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.runBlocking
import org.readium.r2.shared.publication.services.cover
import java.io.File
import java.util.concurrent.Executors

object Portadas {
    private const val ANCHO = 360
    private val hilos = Executors.newFixedThreadPool(2)
    private val principal = Handler(Looper.getMainLooper())
    private val memoria = object : LruCache<String, Bitmap>(48 shl 20) { override fun sizeOf(k: String, b: Bitmap) = b.byteCount }

    /** Pone la portada en [v]; [alFallar] deja el dibujo de reserva. */
    fun poner(v: ImageView, d: Documento, alTitulo: (String) -> Unit) {
        v.tag = d.id; v.setImageBitmap(memoria[d.id])
        if (memoria[d.id] != null) return
        val ctx = v.context.applicationContext
        hilos.execute {
            if (v.tag != d.id) return@execute // la celda ya muestra otro
            val dir = File(ctx.cacheDir, "portadas2").apply { mkdirs() }
            val f = File(dir, d.id); val nada = File(dir, d.id + ".no")
            if (nada.exists()) return@execute
            val b = if (f.exists()) BitmapFactory.decodeFile(f.path) else runCatching { hacer(ctx, d, alTitulo)?.let(::reducir)?.also { b ->
                val t = File.createTempFile("portada", null, dir)
                @Suppress("DEPRECATION") t.outputStream().use { b.compress(Bitmap.CompressFormat.WEBP, 82, it) }
                t.renameTo(f)
            } }.getOrNull() // una portada que falla nunca debe cerrar la app
            if (b == null) { nada.createNewFile(); return@execute }
            memoria.put(d.id, b)
            principal.post { if (v.tag == d.id) v.setImageBitmap(b) }
        }
    }

    private fun reducir(b: Bitmap) = if (b.width <= ANCHO) b else Bitmap.createScaledBitmap(b, ANCHO, (b.height.toLong() * ANCHO / b.width).toInt().coerceIn(1, ANCHO * 3), true)

    private fun hacer(ctx: Context, d: Documento, alTitulo: (String) -> Unit): Bitmap? = when (d.formato) {
        Formato.WORD, Formato.EXCEL, Formato.POWERPOINT -> null // cambian al editarlos: llevan su nombre y color
        Formato.PDF -> Biblioteca.abrir(ctx, d.uri).use { p ->
            PdfRenderer(p).use { r -> r.openPage(0).use { g ->
                Bitmap.createBitmap(ANCHO, (ANCHO * g.height / g.width).coerceIn(1, ANCHO * 3), Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(Color.WHITE); g.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            } }
        }
        Formato.COMIC -> {
            val n = ArrayList<String>(); Archivador.recorrer(ctx, d.uri) { x, _ -> n.add(x) }
            val primera = n.minWithOrNull(ordenNatural); val t = File.createTempFile("comic", null, ctx.cacheDir)
            try {
                Archivador.recorrer(ctx, d.uri) { x, guardar -> if (x == primera) { guardar(t); false } else true }
                decodificar(t, ANCHO, ANCHO * 3)
            } finally { t.delete() }
        }
        Formato.EPUB -> {
            val t = File.createTempFile("libro", ".epub", ctx.cacheDir)
            try {
                Epub.copiar(ctx, d.uri, t)
                runBlocking {
                    val pub = Epub.abrir(ctx, t) ?: return@runBlocking null
                    try { pub.metadata.title?.trim()?.takeIf { it.isNotEmpty() && it != d.nombre }?.let(alTitulo); pub.cover() } finally { pub.close() }
                }
            } finally { t.delete() }
        }
    }

    /** Decodifica sin pasar de unas [w]x[h], para no llenar la memoria con páginas enormes. */
    fun decodificar(f: File, w: Int, h: Int, conf: Bitmap.Config = Bitmap.Config.ARGB_8888): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        if (o.outWidth <= 0) return null
        var s = 1
        while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= minOf(h, w)) s *= 2
        while (o.outWidth.toLong() / s * (o.outHeight / s) > 12_000_000L || o.outHeight / s > 16000) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = conf })
    }
}
