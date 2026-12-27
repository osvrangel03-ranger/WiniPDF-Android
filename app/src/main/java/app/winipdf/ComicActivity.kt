package app.winipdf

import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class ComicActivity : LectorActivity() {
    private lateinit var vista: VistaComic
    private lateinit var comic: Comic
    private val hilo = Executors.newSingleThreadExecutor()
    @Volatile private var pedidas = emptyList<Int>()
    private val puestas = ConcurrentHashMap.newKeySet<Int>()

    override fun acciones(barra: LinearLayout) {
        barra.addView(icono(R.drawable.ic_mas, "Opciones") { v -> menu(v) { m ->
            m.opcion("Leer de derecha a izquierda", vista.derechaAIzquierda) {
                vista.derechaAIzquierda = !vista.derechaAIzquierda; sentido()
                Biblioteca.de(this).guardarOpciones(doc.id, if (vista.derechaAIzquierda) "rtl" else "")
            }
        } })
    }

    private fun sentido() { avance.layoutDirection = if (vista.derechaAIzquierda) android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR }

    override fun crear() {
        marco.setBackgroundColor(NEGRO)
        comic = Comic(this, doc)
        vista = VistaComic(this).apply {
            derechaAIzquierda = doc.opciones == "rtl"; alTocar = ::alternarBarras
            alCambiar = { avance.progress = it; etiqueta.text = rotulo(it) }
            pedir = { l -> pedidas = l; puestas.retainAll(l.toSet()); decodificar() }
        }
        sentido(); marco.addView(vista, MATCH_PARENT, MATCH_PARENT)
        val desde = doc.posicion?.toIntOrNull() ?: 0
        thread {
            val r = runCatching {
                comic.abrir(desde, { n -> runOnUiThread { avance.max = n - 1; vista.paginas = n; vista.ir(desde) } }, { i -> if (i in pedidas) decodificar() })
            }
            r.exceptionOrNull()?.let { e -> runOnUiThread {
                if (vista.paginas == 0 || comic.archivo(vista.pagina) == null) fallo(Archivador.explicar(e))
                else aviso("El archivo está dañado: faltan páginas al final.")
            } }
        }
    }

    private fun decodificar() {
        if (hilo.isShutdown) return
        runCatching { hilo.execute {
            while (true) {
                val i = pedidas.firstOrNull { it !in puestas && comic.archivo(it) != null } ?: return@execute
                puestas += i
                val w = resources.displayMetrics.widthPixels
                val b = comic.archivo(i)?.let { runCatching { Portadas.decodificar(it, w, w) }.getOrNull() }
                    ?: android.graphics.Bitmap.createBitmap(200, 300, android.graphics.Bitmap.Config.RGB_565) // página ilegible: hueco negro, no un cierre
                runOnUiThread { if (!vista.poner(i, b)) puestas -= i; if (i == vista.pagina) listo() }
            }
        } }
    }

    override fun irA(n: Int) = vista.ir(n)

    override fun guardar() {
        if (vista.paginas > 0) Biblioteca.de(this).guardarAvance(doc.id, vista.pagina.toString(), (vista.pagina + 1f) / vista.paginas, vista.paginas)
    }

    override fun onDestroy() { super.onDestroy(); if (::comic.isInitialized) comic.cerrar(); hilo.shutdown() }
}
