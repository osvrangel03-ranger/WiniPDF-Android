package app.winipdf

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.Menu
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/** Lo común a los tres lectores: pantalla completa, barras que aparecen al tocar y guardar por dónde vas. */
abstract class LectorActivity : AppCompatActivity() {
    protected lateinit var doc: Documento
    protected lateinit var marco: FrameLayout
    private lateinit var arriba: LinearLayout
    private lateinit var abajo: LinearLayout
    protected lateinit var avance: SeekBar
    protected lateinit var etiqueta: TextView
    private lateinit var espera: ProgressBar
    private var barras = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(null) // el estado vive en la biblioteca, no en el sistema
        val d = intent.getStringExtra("id")?.let { Biblioteca.de(this).buscar(it) } ?: return finish()
        doc = d.copy(uri = intent.data ?: d.uri)
        Biblioteca.de(this).marcarAbierto(doc.id)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.apply {
            if (android.os.Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val raiz = FrameLayout(this)
        marco = FrameLayout(this)
        raiz.addView(marco, MATCH_PARENT, MATCH_PARENT)
        espera = ProgressBar(this)
        raiz.addView(espera, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))

        arriba = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(getColor(R.color.panel)); isClickable = true }
        arriba.addView(icono(R.drawable.ic_atras, "Volver") { finish() })
        arriba.addView(texto(doc.nombre, 16f, negrita = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        acciones(arriba)
        raiz.addView(arriba, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP))

        abajo = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setBackgroundColor(getColor(R.color.panel)); isClickable = true }
        avance = SeekBar(this).apply { max = 0 }
        etiqueta = texto("", 14f, R.color.texto2).apply { gravity = Gravity.CENTER; minWidth = dp(88); setPadding(dp(8), dp(14), dp(12), dp(14)); setOnClickListener { pedirIr() } }
        abajo.addView(avance, LinearLayout.LayoutParams(0, dp(48), 1f)); abajo.addView(etiqueta)
        raiz.addView(abajo, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        avance.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, tocado: Boolean) { if (tocado) etiqueta.text = rotulo(p) }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) = irA(s.progress)
        })
        ViewCompat.setOnApplyWindowInsetsListener(raiz) { _, i ->
            // Con las barras ocultas también se reserva su sitio: si no, brincarían al aparecer.
            val s = i.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            arriba.setPadding(s.left + dp(4), s.top, s.right + dp(4), 0); abajo.setPadding(s.left + dp(8), 0, s.right, s.bottom); i
        }
        setContentView(raiz)
        mostrarBarras(false)
        crear()
    }

    /** Arma la vista dentro de [marco]. */
    protected abstract fun crear()
    protected abstract fun irA(n: Int)
    protected open fun rotulo(n: Int) = "${n + 1} / ${avance.max + 1}"
    protected open fun acciones(barra: LinearLayout) {}
    protected abstract fun guardar()

    protected fun listo() { espera.visibility = View.GONE }

    protected fun alternarBarras() = mostrarBarras(!barras)

    private fun mostrarBarras(si: Boolean) {
        barras = si
        val v = if (si) View.VISIBLE else View.GONE
        arriba.visibility = v; abajo.visibility = v
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (si) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
            isAppearanceLightNavigationBars = resources.getBoolean(R.bool.claro)
        }
    }

    protected fun menu(ancla: View, armar: (Menu) -> Unit) = PopupMenu(this, ancla).apply { armar(menu) }.show()

    protected fun Menu.opcion(t: String, marcada: Boolean? = null, hacer: () -> Unit) {
        add(t).apply { if (marcada != null) { isCheckable = true; isChecked = marcada }; setOnMenuItemClickListener { hacer(); true } }
    }

    protected open fun pedirIr() {
        if (avance.max <= 0) return
        val e = EditText(this).apply { inputType = InputType.TYPE_CLASS_NUMBER; hint = "1 a ${avance.max + 1}"; setSingleLine() }
        val caja = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) }
        val ir = { e.text.toString().toIntOrNull()?.let { irA((it - 1).coerceIn(0, avance.max)) } }
        val d = AlertDialog.Builder(this).setTitle("Ir a la página").setView(caja).setPositiveButton("Ir") { _, _ -> ir() }.setNegativeButton("Cancelar", null).create()
        e.setOnEditorActionListener { _, _, _ -> ir(); d.dismiss(); true }
        d.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        d.show(); e.requestFocus()
    }

    protected fun fallo(mensaje: String) {
        listo(); if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this).setTitle("No se pudo abrir").setMessage(mensaje).setPositiveButton("Volver") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
    }

    protected fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    override fun onStop() { super.onStop(); if (::doc.isInitialized) guardar() }

    protected companion object { const val NEGRO = Color.BLACK }
}
