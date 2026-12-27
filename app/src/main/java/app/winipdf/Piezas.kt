package app.winipdf

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import java.io.File

/** Dos burbujas encimadas: la del frente es la vista actual y la otra asoma detrás con su nombre. */
class BurbujaDoble(ctx: Context, private val alCambiar: () -> Unit) : FrameLayout(ctx) {
    private val atras = pastilla(); private val frente = pastilla()

    private fun pastilla() = context.texto("", 14f, R.color.texto, true).apply { gravity = Gravity.CENTER; isSingleLine = true }

    init {
        addView(atras, LayoutParams(WRAP_CONTENT, context.dp(32), Gravity.CENTER_VERTICAL)); addView(frente, LayoutParams(WRAP_CONTENT, context.dp(36), Gravity.CENTER_VERTICAL))
        frente.setPadding(context.dp(16), 0, context.dp(16), 0); atras.setOnClickListener { alCambiar() }
    }

    /** [encendida]: la vista del frente está sin filtro. Con un filtro puesto, tocarla lo quita en vez de cambiar. */
    fun poner(nombre: String, otra: String, encendida: Boolean, alTocarFrente: () -> Unit, animar: Boolean) {
        frente.text = nombre; atras.text = otra
        frente.setTextColor(context.getColor(if (encendida) R.color.sobre_boton else R.color.texto))
        frente.background = context.tocable(context.getColor(if (encendida) R.color.boton else R.color.panel), context.dp(18))
        atras.background = context.tocable(context.getColor(R.color.borde), context.dp(16))
        frente.elevation = context.dp(3).toFloat(); frente.setOnClickListener { alTocarFrente() }
        frente.contentDescription = nombre; atras.contentDescription = "Cambiar a $otra"
        frente.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
        val solape = context.dp(16)
        (atras.layoutParams as LayoutParams).marginStart = frente.measuredWidth - solape
        atras.setPadding(solape + context.dp(9), 0, context.dp(14), 0); atras.requestLayout()
        if (animar) {
            frente.translationX = (frente.measuredWidth - solape).toFloat(); frente.scaleX = .9f; frente.scaleY = .9f
            frente.animate().translationX(0f).scaleX(1f).scaleY(1f).setDuration(190).start()
            atras.translationX = -context.dp(40).toFloat(); atras.animate().translationX(0f).setDuration(190).start()
        }
    }
}

/** Elegir una carpeta del teléfono. Propio porque el de Android no deja usar Descargas ni la raíz. */
class ElegirCarpeta(private val a: Activity, private val titulo: String, inicio: File?, private val alElegir: (File) -> Unit) {
    private val raices: List<Pair<String, File>> = if (Build.VERSION.SDK_INT >= 30)
        a.getSystemService(StorageManager::class.java).storageVolumes.mapNotNull { v -> v.directory?.let { (if (v.isPrimary) "Memoria del teléfono" else v.getDescription(a)) to it } }
    else @Suppress("DEPRECATION") listOf("Memoria del teléfono" to Environment.getExternalStorageDirectory())
    private var aqui: File? = inicio ?: raices.singleOrNull()?.second
    private var filas = emptyList<Pair<String, File?>>()
    private val ruta = a.texto("", 13f, R.color.texto2).apply { setPadding(a.dp(24), a.dp(4), a.dp(24), a.dp(8)) }
    private val lista = ListView(a).apply { divider = null }
    private val d: AlertDialog

    init {
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; addView(ruta); addView(lista, LinearLayout.LayoutParams(MATCH_PARENT, a.dp(340))) }
        d = AlertDialog.Builder(a).setTitle(titulo).setView(col).setPositiveButton("Usar esta") { _, _ -> aqui?.let(alElegir) }.setNegativeButton("Cancelar", null).create()
        lista.setOnItemClickListener { _, _, i, _ -> aqui = filas[i].second; pintar() }
        d.show(); pintar()
    }

    private fun pintar() {
        val f = aqui
        filas = if (f == null) raices else {
            val arriba = if (raices.any { it.second == f }) null else f.parentFile
            (if (arriba != null || raices.size > 1) listOf<Pair<String, File?>>("↑  Subir" to arriba) else emptyList()) +
                f.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") && !(it.name == "Android" && arriba == null) }
                    .sortedWith(compareBy(ordenNatural) { it.name }).map { it.name to it }
        }
        ruta.text = f?.let(::rutaCorta) ?: "Elige dónde"
        lista.adapter = object : ArrayAdapter<String>(a, 0, filas.map { it.first }) {
            override fun getView(i: Int, v: View?, p: android.view.ViewGroup): View = ((v as? TextView) ?: a.texto("", 16f).apply { setPadding(a.dp(24), a.dp(12), a.dp(24), a.dp(12)) }).apply { text = getItem(i) }
        }
        d.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = f != null && raices.none { it.second == f }
    }

    companion object {
        fun rutaCorta(f: File) = f.path.replaceFirst(Regex("^/storage/emulated/\\d+"), "Teléfono").replaceFirst(Regex("^/storage/[^/]+"), "Tarjeta SD").replace("/", " › ")
    }
}
