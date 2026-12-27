package app.winipdf

import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.text.InputType
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import kotlin.concurrent.thread

class PdfActivity : LectorActivity() {
    private lateinit var vista: VistaPdf
    private var paginas = 0
    private var pagina = 0

    override fun acciones(barra: LinearLayout) {
        barra.addView(icono(R.drawable.ic_mas, "Opciones") { v -> menu(v) { m ->
            m.opcion("Páginas oscuras", vista.oscuro) { vista.oscuro = !vista.oscuro; App.ajustes(this).edit().putBoolean("pdfOscuro", vista.oscuro).apply() }
        } })
    }

    override fun crear() {
        vista = VistaPdf(this).apply {
            oscuro = App.ajustes(context).getBoolean("pdfOscuro", false)
            alTocar = ::alternarBarras; alDibujar = ::listo
            alCambiar = { pagina = it; avance.progress = it; etiqueta.text = rotulo(it) }
        }
        marco.addView(vista, MATCH_PARENT, MATCH_PARENT)
        abrir(null)
    }

    private fun abrir(clave: String?) {
        thread {
            val r = runCatching {
                val p = Biblioteca.abrir(this, doc.uri)
                try {
                    if (clave != null && Build.VERSION.SDK_INT >= 35) PdfRenderer(p, LoadParams.Builder().setPassword(clave).build()) else PdfRenderer(p)
                } catch (e: Throwable) { p.close(); throw e }
            }
            runOnUiThread {
                val pdf = r.getOrNull()
                when {
                    isDestroyed -> pdf?.close()
                    pdf != null && pdf.pageCount == 0 -> { pdf.close(); fallo("Este PDF no tiene páginas.") }
                    pdf != null -> {
                        paginas = pdf.pageCount; avance.max = paginas - 1
                        val (a, b) = (doc.posicion ?: "0;0").split(';')
                        pagina = a.toInt().coerceIn(0, paginas - 1); avance.progress = pagina; etiqueta.text = rotulo(pagina)
                        vista.abrir(pdf, pagina, b.toFloat())
                    }
                    r.exceptionOrNull() is SecurityException -> if (Build.VERSION.SDK_INT >= 35) pedirClave(clave != null) else fallo("Este PDF tiene contraseña. Para abrirlo hace falta Android 15 o posterior.")
                    r.exceptionOrNull() is java.io.FileNotFoundException -> fallo("El archivo ya no está donde estaba.")
                    else -> fallo("El PDF está dañado o Android no lo entiende.")
                }
            }
        }
    }

    private fun pedirClave(fallida: Boolean) {
        val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        AlertDialog.Builder(this).setTitle(if (fallida) "Contraseña incorrecta" else "Este PDF tiene contraseña")
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) })
            .setPositiveButton("Abrir") { _, _ -> abrir(e.text.toString()) }.setNegativeButton("Volver") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
    }

    override fun irA(n: Int) = vista.ir(n)

    override fun guardar() {
        if (paginas == 0) return
        val (p, f) = vista.ancla()
        Biblioteca.de(this).guardarAvance(doc.id, "$p;$f", (pagina + 1f) / paginas, paginas)
    }

    override fun onDestroy() { super.onDestroy(); if (::vista.isInitialized) vista.cerrar() }
}
