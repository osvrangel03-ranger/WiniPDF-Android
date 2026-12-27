package app.winipdf

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Una página a la vez: deslizar o tocar los lados para pasar, pellizcar o doble toque para acercar. */
class VistaComic(ctx: Context) : View(ctx) {
    var paginas = 0
    var pagina = 0; private set
    var derechaAIzquierda = false; set(v) { field = v; invalidate() }
    var alCambiar: (Int) -> Unit = {}
    var alTocar: () -> Unit = {}
    /** La vista pide las páginas que quiere tener a mano, la más urgente primero. */
    var pedir: (List<Int>) -> Unit = {}

    private val hojas = HashMap<Int, Bitmap>()
    private var z = 1f
    private var px = 0f
    private var py = 0f         // esquina visible de la página, en px de pantalla
    private var arrastre = 0f   // desplazamiento entre páginas
    private var anima: ValueAnimator? = null
    private val pintura = Paint(Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()

    /** false: el lector ya se fue lejos y la página se descarta. */
    fun poner(i: Int, b: Bitmap): Boolean {
        if (abs(i - pagina) > 2) return false
        hojas[i] = b; if (i == pagina && z == 1f) alInicio(); invalidate(); return true
    }

    fun ir(n: Int) {
        anima?.cancel(); rodillo.forceFinished(true)
        if (paginas == 0) return
        pagina = n.coerceIn(0, paginas - 1); arrastre = 0f; z = 1f; alInicio()
        hojas.keys.retainAll { abs(it - pagina) <= 2 }
        pedir(listOf(pagina, pagina + 1, pagina - 1, pagina + 2).filter { it in 0 until paginas })
        alCambiar(pagina); invalidate()
    }

    /** Entera en pantalla; al ancho si es una tira larga o el teléfono está acostado. */
    private fun escala(b: Bitmap): Float {
        val a = width.toFloat() / b.width; val h = height.toFloat() / b.height
        return if (b.height > b.width * 2.6f || (width > height && b.height > b.width)) a else min(a, h)
    }
    private fun ancho(b: Bitmap) = b.width * escala(b) * z
    private fun alto(b: Bitmap) = b.height * escala(b) * z
    private fun maxX() = hojas[pagina]?.let { max(0f, ancho(it) - width) } ?: 0f
    private fun maxY() = hojas[pagina]?.let { max(0f, alto(it) - height) } ?: 0f
    private fun alInicio() { px = if (derechaAIzquierda) maxX() else 0f; py = 0f }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { z = 1f; arrastre = 0f; alInicio(); if (paginas > 0) ir(pagina) }

    override fun onDraw(c: Canvas) {
        if (paginas == 0) return
        dibujar(c, pagina, arrastre, px, py, z)
        val lado = if (derechaAIzquierda) -1 else 1
        if (arrastre < 0) dibujar(c, pagina + lado, arrastre + width, 0f, 0f, 1f)
        if (arrastre > 0) dibujar(c, pagina - lado, arrastre - width, 0f, 0f, 1f)
    }

    private fun dibujar(c: Canvas, i: Int, dx: Float, ox: Float, oy: Float, zoom: Float) {
        val b = hojas[i] ?: return
        val w = b.width * escala(b) * zoom; val h = b.height * escala(b) * zoom
        val l = dx + if (w <= width) (width - w) / 2 else -ox
        val t = if (h <= height) (height - h) / 2 else -oy
        rect.set(l, t, l + w, t + h)
        c.save(); c.clipRect(dx, 0f, dx + width, height.toFloat()); c.drawBitmap(b, null, rect, pintura); c.restore()
    }

    private fun mover(dx: Float, dy: Float) { px = (px + dx).coerceIn(0f, maxX()); py = (py + dy).coerceIn(0f, maxY()); invalidate() }

    private fun zoom(nuevo: Float, fx: Float, fy: Float) {
        val b = hojas[pagina] ?: return
        val w0 = ancho(b); val h0 = alto(b)
        val u = (fx - if (w0 <= width) (width - w0) / 2 else -px) / w0; val v = (fy - if (h0 <= height) (height - h0) / 2 else -py) / h0
        z = nuevo.coerceIn(1f, 6f)
        px = u * ancho(b) - fx; py = v * alto(b) - fy; mover(0f, 0f)
    }

    /** [hacia]: -1 entra la página de la derecha, 1 la de la izquierda, 0 regresa. */
    private fun soltar(hacia: Int) {
        val lado = if (derechaAIzquierda) -1 else 1; val destino = pagina - hacia * lado
        val meta = if (hacia != 0 && destino in 0 until paginas) hacia * width.toFloat() else 0f
        anima?.cancel(); var cancelada = false
        anima = ValueAnimator.ofFloat(arrastre, meta).setDuration(190).apply {
            addUpdateListener { arrastre = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationCancel(a: Animator) { cancelada = true }
                override fun onAnimationEnd(a: Animator) { anima = null; if (!cancelada && meta != 0f) ir(destino) }
            })
            start()
        }
    }

    private fun terminarAnimacion() { anima?.end() }

    // ---- gestos ----
    private val rodillo = OverScroller(ctx)
    private var bordeIzq = false
    private var bordeDer = false
    private var decidido = 0      // 1: pasar página, 2: mover la imagen
    private var velocidad = 0f
    private var varios = false

    private val pellizco = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean { zoom(z * d.scaleFactor, d.focusX, d.focusY); return true }
    }).apply { isQuickScaleEnabled = false }

    private val gestos = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean {
            terminarAnimacion(); rodillo.forceFinished(true)
            bordeIzq = px <= 1f; bordeDer = px >= maxX() - 1f; decidido = 0; velocidad = 0f; varios = false; return true
        }
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean {
            if (varios) { mover(dx, dy); return true }
            if (decidido == 0) decidido = if (abs(dx) > abs(dy) && ((dx > 0 && bordeDer) || (dx < 0 && bordeIzq))) 1 else 2
            if (decidido == 1) {
                val lado = if (derechaAIzquierda) -1 else 1; val n = arrastre - dx
                val otra = if (n < 0) pagina + lado else pagina - lado
                arrastre = if (otra in 0 until paginas) n.coerceIn(-width.toFloat(), width.toFloat()) else arrastre - dx / 4 // tope: cede un poco
                invalidate()
            } else mover(dx, dy)
            return true
        }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean {
            if (decidido == 1) velocidad = vx
            else if (!varios) { rodillo.fling(px.toInt(), py.toInt(), -vx.toInt(), -vy.toInt(), 0, maxX().toInt(), 0, maxY().toInt()); postInvalidateOnAnimation() }
            return true
        }
        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            if (lado(e) == 0) alTocar(); return true
        }
        // Los lados pasan página al instante, sin esperar a ver si viene un segundo toque.
        override fun onSingleTapUp(e: MotionEvent): Boolean { if (lado(e) != 0) soltar(lado(e)); return true }
        private fun lado(e: MotionEvent) = when { z > 1.02f -> 0; e.x < width * .28f -> 1; e.x > width * .72f -> -1; else -> 0 }
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (lado(e) != 0) { soltar(lado(e)); return true } // dos toques rápidos al lado: dos páginas
            ValueAnimator.ofFloat(z, if (z > 1.3f) 1f else 2.2f).setDuration(220).apply { addUpdateListener { zoom(it.animatedValue as Float, e.x, e.y) } }.start()
            return true
        }
    })

    override fun computeScroll() { if (rodillo.computeScrollOffset()) { px = rodillo.currX.toFloat(); py = rodillo.currY.toFloat(); mover(0f, 0f); postInvalidateOnAnimation() } }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (paginas == 0 || width == 0) return true
        if (e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) { varios = true; if (arrastre != 0f) soltar(0) }
        pellizco.onTouchEvent(e); gestos.onTouchEvent(e)
        if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) if (decidido == 1 && arrastre != 0f) {
            val rapido = abs(velocidad) > context.dp(350)
            soltar(when { rapido && velocidad * arrastre > 0 -> if (velocidad > 0) 1 else -1; !rapido && abs(arrastre) > width / 3 -> if (arrastre > 0) 1 else -1; else -> 0 })
        }
        return true
    }
}
