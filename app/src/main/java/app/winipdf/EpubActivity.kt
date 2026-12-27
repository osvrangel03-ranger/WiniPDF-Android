@file:OptIn(org.readium.r2.shared.ExperimentalReadiumApi::class)

package app.winipdf

import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.isRestricted
import org.readium.r2.shared.publication.services.positions
import org.readium.r2.shared.util.AbsoluteUrl
import java.io.File

/** EPUB con Readium. El avance se mide en porcentaje: las "páginas" cambian con el tamaño de letra. */
class EpubActivity : LectorActivity(), EpubNavigatorFragment.Listener {
    private var libro: Publication? = null
    private var lector: EpubNavigatorFragment? = null
    private var posiciones = emptyList<Locator>()
    private var lugar: Locator? = null
    private var letra = 1.0
    private var continuo = false

    override fun acciones(barra: LinearLayout) {
        barra.addView(icono(R.drawable.ic_indice, "Índice") { indice() })
        barra.addView(icono(R.drawable.ic_letra, "Letra") { v -> menu(v) { m ->
            m.opcion("Letra más grande") { cambiarLetra(.1) }
            m.opcion("Letra más chica") { cambiarLetra(-.1) }
            m.opcion("Tamaño normal") { cambiarLetra(1.0 - letra) }
            m.opcion("Desplazar en vez de pasar página", continuo) { continuo = !continuo; aplicar() }
        } })
    }

    override fun crear() {
        val a = App.ajustes(this); letra = a.getFloat("letra", 1f).toDouble(); continuo = a.getBoolean("continuo", false)
        marco.setBackgroundColor(getColor(R.color.fondo)); marco.id = View.generateViewId()
        avance.max = 1000
        lifecycleScope.launch {
            val f = File(cacheDir, "epub/${doc.id}.epub")
            val p = withContext(Dispatchers.IO) { runCatching {
                if (!f.exists()) {
                    f.parentFile!!.mkdirs()
                    f.parentFile!!.listFiles()?.sortedByDescending { it.lastModified() }?.drop(9)?.forEach { it.delete() }
                    val t = File(f.path + ".tmp"); Epub.copiar(this@EpubActivity, doc.uri, t); t.renameTo(f)
                }
                f.setLastModified(System.currentTimeMillis()); Epub.abrir(this@EpubActivity, f)
            } }
            val pub = p.getOrNull() ?: return@launch fallo(if (p.exceptionOrNull() is java.io.IOException) "El archivo ya no está donde estaba." else "El EPUB está dañado o tiene protección anticopia.")
            if (pub.isRestricted) { pub.close(); return@launch fallo("Este libro tiene protección anticopia (DRM) y WiniPDF no puede abrirlo.") }
            libro = pub
            val inicio = doc.posicion?.let { runCatching { Locator.fromJSON(JSONObject(it)) }.getOrNull() }
            supportFragmentManager.fragmentFactory = EpubNavigatorFactory(pub).createFragmentFactory(initialLocator = inicio, initialPreferences = preferencias(), listener = this@EpubActivity)
            if (isDestroyed) return@launch
            supportFragmentManager.beginTransaction().replace(marco.id, EpubNavigatorFragment::class.java, null, "libro").commitNowAllowingStateLoss()
            val n = supportFragmentManager.findFragmentByTag("libro") as EpubNavigatorFragment
            lector = n
            n.addInputListener(object : InputListener {
                override fun onTap(event: TapEvent): Boolean {
                    val w = n.publicationView.width
                    when {
                        !continuo && event.point.x < w * .28f -> n.goBackward(true)
                        !continuo && event.point.x > w * .72f -> n.goForward(true)
                        else -> alternarBarras()
                    }
                    return true
                }
            })
            listo()
            launch { posiciones = withContext(Dispatchers.IO) { pub.positions() } }
            n.currentLocator.collect { l ->
                lugar = l; val t = ((l.locations.totalProgression ?: 0.0) * 1000).toInt()
                avance.progress = t; etiqueta.text = rotulo(t)
            }
        }
    }

    private fun preferencias() = EpubPreferences(
        backgroundColor = Color(getColor(R.color.fondo)), textColor = Color(getColor(R.color.texto)), fontSize = letra, scroll = continuo,
    )

    private fun aplicar() {
        App.ajustes(this).edit().putFloat("letra", letra.toFloat()).putBoolean("continuo", continuo).apply()
        lector?.submitPreferences(preferencias())
    }

    private fun cambiarLetra(d: Double) { letra = (letra + d).coerceIn(.6, 2.5); aplicar(); etiqueta.text = "Letra ${Math.round(letra * 100)}%" }

    private fun indice() {
        val p = libro ?: return
        val l = ArrayList<Pair<String, Link>>()
        fun bajar(x: List<Link>, nivel: Int) { for (k in x) { l += ("      ".repeat(nivel) + (k.title?.trim()?.ifEmpty { null } ?: "Sin título")) to k; bajar(k.children, nivel + 1) } }
        bajar(p.tableOfContents, 0)
        if (l.isEmpty()) return aviso("Este libro no trae índice")
        AlertDialog.Builder(this).setTitle("Índice").setItems(l.map { it.first }.toTypedArray()) { _, i -> lector?.go(l[i].second, false); alternarBarras() }.show()
    }

    override fun rotulo(n: Int) = "${n / 10} %"

    override fun irA(n: Int) {
        val i = (n / 1000.0 * (posiciones.size - 1)).toInt()
        posiciones.getOrNull(i)?.let { lector?.go(it, false) }
    }

    override fun pedirIr() {} // aquí no hay páginas fijas: para saltar están la barra y el índice

    override fun onExternalLinkActivated(url: AbsoluteUrl) {
        AlertDialog.Builder(this).setTitle("Enlace externo").setMessage(url.toString()).setNegativeButton("Cancelar", null)
            .setPositiveButton("Abrir en el navegador") { _, _ -> runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url.toString()))) } }.show()
    }

    override fun guardar() {
        val l = lugar ?: return
        Biblioteca.de(this).guardarAvance(doc.id, l.toJSON().toString(), (l.locations.totalProgression ?: 0.0).toFloat(), 0)
    }

    override fun onDestroy() { super.onDestroy(); libro?.close() }
}
