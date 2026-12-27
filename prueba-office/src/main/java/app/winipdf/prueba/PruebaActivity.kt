package app.winipdf.prueba

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.opendocument.core.Document
import app.opendocument.core.Element
import app.opendocument.core.ElementType
import app.opendocument.core.FileType
import app.opendocument.core.Html
import app.opendocument.core.HtmlConfig
import app.opendocument.core.Odr
import org.json.JSONTokener
import java.io.File
import java.util.concurrent.Executors

/**
 * Responde una sola pregunta: ¿OpenDocument.core sirve para crear, editar, guardar y reabrir en el teléfono?
 * Trabaja siempre sobre copias dentro de la app: los archivos del usuario no se tocan.
 */
class PruebaActivity : AppCompatActivity() {
    private val hilo = Executors.newSingleThreadExecutor() // la biblioteca nativa se usa siempre desde aquí
    private lateinit var web: WebView
    private lateinit var estado: TextView
    private lateinit var inicio: LinearLayout
    private lateinit var herramientas: View
    private var doc: Document? = null
    private var archivo: File? = null
    private var editado = false // edit() salió bien y falta save(): repetir las operaciones las aplicaría dos veces
    private val carpeta by lazy { File(filesDir, "pruebas").apply { mkdirs() } }

    private val elegir = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) traer(u) }
    private val exportar = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { u -> if (u != null) sacar(u) }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(null)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        estado = TextView(this).apply { setPadding(24, 16, 24, 16); textSize = 14f; setTextIsSelectable(true) }
        col.addView(estado)
        val fila = LinearLayout(this)
        fun b(t: String, f: () -> Unit) = fila.addView(Button(this).apply { text = t; isAllCaps = false; setOnClickListener { f() } })
        b("Guardar") { guardar() }
        b("Negrita") { js("odr.editing.toggle('bold')") }; b("Cursiva") { js("odr.editing.toggle('italic')") }
        b("Deshacer") { js("odr.editing.undo()") }; b("Rehacer") { js("odr.editing.redo()") }
        b("Guardar copia…") { archivo?.let { exportar.launch(it.name) } }
        herramientas = HorizontalScrollView(this).apply { addView(fila) }
        col.addView(herramientas)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = true // solo carga el HTML que generamos en la caché; no hay permiso de internet
            settings.builtInZoomControls = true; settings.displayZoomControls = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: android.webkit.WebResourceRequest) = true // los enlaces del documento no navegan
                override fun onPageFinished(v: WebView, url: String) = if (url == "about:blank") Unit else js("typeof odr === 'object' && odr.editing.enable()") { r ->
                    estado.append(if (r == "true") "\nListo para escribir: toca el texto." else "\nLa página no permite editar ($r).")
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(m: ConsoleMessage): Boolean { if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) estado.append("\nError de la página: ${m.message()}"); return true }
            }
        }
        inicio = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            fun i(t: String, f: () -> Unit) = addView(Button(context).apply { text = t; isAllCaps = false; setOnClickListener { f() } }, LinearLayout.LayoutParams(700, WRAP_CONTENT))
            i("Crear Word") { crear(FileType.OFFICE_OPEN_XML_DOCUMENT, "prueba.docx") }
            i("Crear Excel") { crear(FileType.OFFICE_OPEN_XML_WORKBOOK, "prueba.xlsx") }
            i("Crear PowerPoint") { crear(FileType.OFFICE_OPEN_XML_PRESENTATION, "prueba.pptx") }
            i("Reabrir uno guardado") { reabrir() }
            i("Abrir un archivo mío (en copia)") { elegir.launch(arrayOf("*/*")) }
        }
        col.addView(inicio, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)); col.addView(web, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(col)
        ViewCompat.setOnApplyWindowInsetsListener(col) { v, i ->
            val s = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()); v.setPadding(s.left, s.top, s.right, s.bottom); i
        }
        onBackPressedDispatcher.addCallback(this, atras)
        portada()
        tarea("Cargar la biblioteca") { val v = Odr.version(); ({ estado.append("\nOpenDocument.core $v") }) }
    }

    private val atras = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { AlertDialog.Builder(this@PruebaActivity).setMessage("¿Salir del documento? Lo que no guardaste se pierde.").setPositiveButton("Salir") { _, _ -> portada() }.setNegativeButton("Seguir", null).show() }
    }

    private fun portada() {
        atras.isEnabled = false; web.visibility = View.GONE; herramientas.visibility = View.GONE; inicio.visibility = View.VISIBLE
        web.loadUrl("about:blank"); estado.text = "Prueba de Word, Excel y PowerPoint. No toca tus archivos."
    }

    /** Corre en el hilo de la biblioteca y enseña el error completo: aquí interesa saber qué falló. */
    private fun tarea(que: String, f: () -> (() -> Unit)) = hilo.execute {
        val r = runCatching(f)
        runOnUiThread { if (!isDestroyed) r.onSuccess { it() }.onFailure { estado.append("\nFALLÓ «$que»: ${it.javaClass.simpleName}: ${it.message}"); herramientas.isEnabled = true } }
    }

    private fun js(codigo: String, usar: (String) -> Unit = {}) = web.evaluateJavascript(codigo) { usar(it ?: "null") }

    private fun crear(t: FileType, nombre: String) = tarea("Crear $nombre") {
        val f = File(carpeta, nombre); val d = Odr.createDocument(t); d.save(f.path); mostrar(d, f)
    }

    private fun abrir(f: File) = tarea("Abrir ${f.name}") { mostrar(Odr.open(f.path).asDocumentFile().document(), f) }

    private fun mostrar(d: Document, f: File): () -> Unit {
        val t0 = System.currentTimeMillis(); val dir = File(cacheDir, "pagina").apply { deleteRecursively(); mkdirs() }
        val conf = HtmlConfig().apply { editable = true }
        val servicio = Html.translate(d, conf)
        val pagina = servicio.bringOffline(dir.path, listOf(servicio.listViews().first())).pages().first().path
        val ms = System.currentTimeMillis() - t0; val puede = d.isEditable && d.isSavable
        doc = d; editado = false
        return {
            archivo = f; inicio.visibility = View.GONE; web.visibility = View.VISIBLE; herramientas.visibility = View.VISIBLE; atras.isEnabled = true
            estado.text = "${f.name}: ${f.length() / 1024} KB, abierto en $ms ms" + if (puede) "" else "\nSolo lectura: este archivo no se puede guardar."
            web.loadUrl(Uri.fromFile(File(pagina)).toString())
        }
    }

    private fun guardar() {
        val f = archivo ?: return
        js("(function(){odr.editing.disable();return odr.editing.getOperations()})()") { r ->
            val ops = JSONTokener(r).nextValue() as? String ?: return@js estado.append("\nLa página no entregó los cambios: $r")
            tarea("Guardar") {
                val d = doc!!; val t0 = System.currentTimeMillis()
                if (!editado) { d.edit(ops); editado = true }
                d.save(f.path); editado = false
                val ms = System.currentTimeMillis() - t0
                val leido = texto(Odr.open(f.path).asDocumentFile().document().rootElement()) // la prueba de verdad: leerlo de nuevo del disco
                ({
                    js("odr.editing.committed();odr.editing.enable()")
                    estado.text = "Guardado en $ms ms (${f.length() / 1024} KB). Leído de vuelta: ${leido.length} letras.\n«${leido.take(90)}${if (leido.length > 90) "…" else ""}»"
                })
            }
        }
    }

    private fun texto(e: Element?): String = buildString {
        fun bajar(x: Element) { if (x.type() == ElementType.TEXT) append(x.asText().content()) else { for (h in x.children()) bajar(h); if (x.type() == ElementType.PARAGRAPH) append(' ') } }
        e?.let(::bajar)
    }.trim()

    private fun reabrir() {
        val l = carpeta.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        if (l.isEmpty()) { estado.append("\nTodavía no hay ninguno guardado."); return }
        AlertDialog.Builder(this).setItems(l.map { it.name }.toTypedArray()) { _, i -> abrir(l[i]) }.show()
    }

    private fun traer(u: Uri) = tarea("Copiar el archivo") {
        var n = "documento"; contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) n = it.getString(0) ?: n }
        val f = File(carpeta, "copia de " + n.replace('/', '_')); contentResolver.openInputStream(u)!!.use { e -> f.outputStream().use { e.copyTo(it) } }
        ({ abrir(f) })
    }

    private fun sacar(u: Uri) = tarea("Guardar copia") {
        contentResolver.openOutputStream(u, "wt")!!.use { s -> archivo!!.inputStream().use { it.copyTo(s) } }
        ({ estado.append("\nCopia lista: ábrela con WPS o Word para comparar.") })
    }

    override fun onDestroy() { super.onDestroy(); web.destroy(); hilo.shutdown() }
}
