package app.winipdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.util.LruCache
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.OverScroller
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * Páginas en una columna continua. PdfRenderer solo admite una página abierta a la vez, así que todo se
 * dibuja en un hilo: primero la página entera al ancho de la pantalla y, con zoom y el dedo quieto,
 * un recorte nítido de lo que se ve.
 */
class VistaPdf(ctx: Context) : View(ctx) {
    var alCambiar: (pagina: Int) -> Unit = {}
    var alTocar: () -> Unit = {}
    var alDibujar: () -> Unit = {}
    var oscuro = false; set(v) { field = v; pintura.colorFilter = if (v) INVERTIR else null; invalidate() }

    private var pdf: PdfRenderer? = null
    private val hilo = Executors.newSingleThreadExecutor()
    @Volatile private var cerrado = false
    private var alto = FloatArray(0)          // alto de cada página cuando el ancho vale 1
    private var tope = FloatArray(1)          // dónde empieza cada una, en px con zoom 1
    private var z = 1f
    private var x = 0f
    private var y = 0f                        // esquina visible, en px ya con zoom
    private var inicio: Pair<Int, Float>? = null
    private var actual = -1

    private class Recorte(val pag: Int, val zona: RectF, val b: Bitmap)  // zona en px con zoom 1, relativa a la página
    private val hojas = object : LruCache<Int, Bitmap>(140 shl 20) { override fun sizeOf(k: Int, b: Bitmap) = b.byteCount }
    private var recortes = emptyList<Recorte>()
    @Volatile private var deseadas = emptyList<Int>()
    @Volatile private var turno = 0
    private val malas = HashSet<Int>()

    private val pintura = Paint(Paint.FILTER_BITMAP_FLAG)
    private val papel = Paint()
    private val hueco = ctx.dp(8).toFloat()
    private val rect = RectF()

    fun abrir(r: PdfRenderer, pagina: Int, fraccion: Float) {
        pdf = r; inicio = pagina to fraccion
        alto = FloatArray(r.pageCount) { 1.414f }
        encolar { medir(r, pagina.coerceIn(0, r.pageCount - 1)) }
    }

    /** Se empieza por la página guardada para mostrarla enseguida; las demás se corrigen por tandas. */
    private fun medir(r: PdfRenderer, desde: Int) {
        val n = r.pageCount; val a = FloatArray(n)
        fun una(i: Int) { a[i] = runCatching { r.openPage(i).use { it.height.toFloat() / max(1, it.width) } }.getOrDefault(1.414f).coerceIn(.05f, 20f) }
        una(desde); a.fill(a[desde])
        fun publicar() { val c = a.copyOf(); post { if (!ordenado || !c.contentEquals(alto)) { val p = ancla(); rodillo.forceFinished(true); alto = c; ordenar(); volver(p); atender() } } }
        publicar()
        fun tanda(i: Int) { if (cerrado) return; for (k in i until min(n, i + 100)) una(k); publicar(); if (i + 100 < n) encolar { tanda(i + 100) } }
        encolar { tanda(0) }
    }

    private val ordenado get() = alto.isNotEmpty() && tope.size == alto.size + 1
    /** Tras cerrar, el hilo ya no acepta trabajo: se ignora en vez de fallar. */
    private fun encolar(f: () -> Unit) { if (!cerrado) runCatching { hilo.execute(f) } }

    private fun ordenar() {
        tope = FloatArray(alto.size + 1)
        for (i in alto.indices) tope[i + 1] = tope[i] + alto[i] * width + hueco
        hojasAncho()
    }

    private var anchoHojas = 0
    private fun hojasAncho() { if (anchoHojas != width) { anchoHojas = width; hojas.evictAll(); recortes = emptyList(); ultimos = emptyList() } }

    /** Página de arriba y qué fracción de ella ya pasó: sobrevive a girar el teléfono. */
    fun ancla(): Pair<Int, Float> {
        inicio?.let { return it }
        if (width == 0 || alto.isEmpty()) return 0 to 0f
        val i = paginaEn(y); return i to ((y / z - tope[i]) / (alto[i] * width)).coerceIn(0f, 1f)
    }

    private fun volver(p: Pair<Int, Float>) {
        if (width == 0 || alto.isEmpty()) return
        val i = p.first.coerceIn(0, alto.size - 1)
        y = (tope[i] + p.second * alto[i] * width) * z; inicio = null; mover(0f, 0f)
    }

    fun ir(pagina: Int) { if (!ordenado) return; rodillo.forceFinished(true); volver(pagina to 0f) }

    private fun paginaEn(py: Float): Int {
        val v = py / z; var a = 0; var b = alto.size - 1
        while (a < b) { val m = (a + b + 1) / 2; if (tope[m] <= v) a = m else b = m - 1 }
        return a
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (alto.isEmpty() || w == 0) return
        val p = inicio ?: if (ow > 0) { val i = paginaEn(y); i to ((y / z - tope[i]) / (alto[i] * ow)).coerceIn(0f, 1f) } else 0 to 0f
        ordenar(); volver(p)
    }

    private fun mover(dx: Float, dy: Float) {
        val total = (tope.last() - hueco) * z
        x = (x + dx).coerceIn(0f, width * (z - 1)); y = (y + dy).coerceIn(0f, max(0f, total - height))
        val arriba = paginaEn(y)
        val i = if (y >= total - height - 1) alto.size - 1 else paginaEn(y + min(height / 3f, alto[arriba] * width * z / 2))
        if (i != actual) { actual = i; alCambiar(i) }
        invalidate()
    }

    private fun zoom(nuevo: Float, fx: Float, fy: Float) {
        val n = nuevo.coerceIn(1f, 8f); val k = n / z
        val nx = (x + fx) * k - fx; val ny = (y + fy) * k - fy
        z = n; x = nx; y = ny; mover(0f, 0f)
    }

    override fun onDraw(c: Canvas) {
        if (!ordenado || width == 0) return
        papel.color = if (oscuro) CARBON else Color.WHITE
        val a = paginaEn(y); val b = paginaEn(y + height); var falta = false
        for (i in a..b) {
            val py = tope[i] * z - y
            rect.set(-x, py, width * z - x, py + alto[i] * width * z)
            val h = hojas[i]
            if (h == null) { c.drawRect(rect, papel); if (synchronized(malas) { i !in malas }) falta = true } else { c.drawBitmap(h, null, rect, pintura); if (primera) { primera = false; post { alDibujar() } } }
        }
        if (z > 1.02f) for (r in recortes) if (r.pag in a..b) {
            val py = tope[r.pag] * z - y
            rect.set(r.zona.left * z - x, r.zona.top * z + py, r.zona.right * z - x, r.zona.bottom * z + py)
            c.drawBitmap(r.b, null, rect, pintura)
        }
        val d = ((a..b) + (b + 1) + (a - 1) + (b + 2)).filter { it in alto.indices }
        if (d != deseadas || falta) { deseadas = d; atender() }
        removeCallbacks(nitidez); if (z > 1.02f && !tocando) postDelayed(nitidez, 90)
    }
    private var primera = true

    /** Dibuja lo que se necesita ahora, no lo que se pidió hace rato: al pasar rápido no se acumula cola. */
    private fun atender() {
        val yo = ++turno
        encolar {
            while (!cerrado && yo == turno) {
                val w = anchoHojas; if (w == 0) return@encolar
                val i = deseadas.firstOrNull { hojas[it] == null && synchronized(malas) { it !in malas } } ?: return@encolar
                val b = runCatching {
                    pdf!!.openPage(i).use { p ->
                        val h = (w.toFloat() * p.height / max(1, p.width)).toInt().coerceIn(1, 16_000_000 / w)
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { it.eraseColor(Color.WHITE); p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                    }
                }.getOrNull()
                if (b == null) synchronized(malas) { malas += i } else if (w == anchoHojas) hojas.put(i, b)
                postInvalidate()
            }
        }
    }

    private val nitidez = Runnable {
        if (z <= 1.02f || !rodillo.isFinished) return@Runnable
        val w = width; val zz = z; val pedidos = ArrayList<Pair<Int, RectF>>()
        for (i in paginaEn(y)..paginaEn(y + height)) {
            val t = tope[i] * z
            val s = max(0f, y - t); val f = min(alto[i] * w * z, y + height - t)
            if (f - s > 1) pedidos += i to RectF(x / z, s / z, (x + w) / z, f / z)
        }
        if (pedidos == ultimos) return@Runnable
        ultimos = pedidos
        val yo = ++turnoNitido
        encolar {
            if (cerrado || yo != turnoNitido) return@encolar
            val r = pedidos.mapNotNull { (i, zona) ->
                runCatching {
                    pdf!!.openPage(i).use { p ->
                        val b = Bitmap.createBitmap(max(1, (zona.width() * zz).toInt()), max(1, (zona.height() * zz).toInt()), Bitmap.Config.ARGB_8888)
                        b.eraseColor(Color.WHITE); val e = w * zz / p.width
                        p.render(b, null, Matrix().apply { setScale(e, e); postTranslate(-zona.left * zz, -zona.top * zz) }, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        Recorte(i, zona, b)
                    }
                }.getOrNull()
            }
            post { if (yo == turnoNitido) { recortes = r; invalidate() } }
        }
    }
    @Volatile private var turnoNitido = 0
    private var ultimos: List<Pair<Int, RectF>> = emptyList()

    // ---- gestos ----
    private val rodillo = OverScroller(ctx)
    private var tocando = false

    private val pellizco = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { zoom(z * d.scaleFactor, d.focusX, d.focusY); return true }
    }).apply { isQuickScaleEnabled = false }

    private val gestos = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { rodillo.forceFinished(true); return true }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { mover(dx, dy); return true }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
            rodillo.fling(x.toInt(), y.toInt(), -vx.toInt(), -vy.toInt(), 0, (width * (z - 1)).toInt(), 0, max(0f, (tope.last() - hueco) * z - height).toInt())
            postInvalidateOnAnimation(); return true
        }
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean { alTocar(); return true }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            val de = z; val a = if (z > 1.3f) 1f else 2.5f
            android.animation.ValueAnimator.ofFloat(de, a).setDuration(220).apply { addUpdateListener { zoom(it.animatedValue as Float, e.x, e.y) } }.start()
            return true
        }
    })

    override fun computeScroll() {
        if (rodillo.computeScrollOffset()) { mover(rodillo.currX - x, rodillo.currY - y); postInvalidateOnAnimation() }
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!ordenado || width == 0) return true
        tocando = e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL
        pellizco.onTouchEvent(e)
        gestos.onTouchEvent(e)
        if (!tocando) invalidate()
        return true
    }

    fun cerrar() {
        cerrado = true; removeCallbacks(nitidez)
        runCatching { hilo.execute { runCatching { pdf?.close() } } }; hilo.shutdown()
    }

    companion object {
        const val CARBON = 0xFF1C1C1E.toInt()
        /** Blanco pasa a WiniCarbon y negro a casi blanco. */
        private val INVERTIR = ColorMatrixColorFilter(floatArrayOf(
            -.847f, 0f, 0f, 0f, 244f, 0f, -.847f, 0f, 0f, 244f, 0f, 0f, -.843f, 0f, 245f, 0f, 0f, 0f, 1f, 0f))
    }
}
