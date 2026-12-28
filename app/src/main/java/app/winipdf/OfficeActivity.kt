package app.winipdf

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import app.opendocument.core.DocumentFile
import app.opendocument.core.Html
import app.opendocument.core.HtmlConfig
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.text.DateFormat
import java.util.Date

/** Que Android pregunte dónde guardar, con el tipo correcto para que no cambie la extensión. */
class CrearArchivo : ActivityResultContract<Pair<String, String>, Uri?>() {
    /** [input]: tipo y nombre. */
    override fun createIntent(context: Context, input: Pair<String, String>) =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.first).putExtra(Intent.EXTRA_TITLE, input.second)
    override fun parseResult(resultCode: Int, intent: Intent?) = intent?.data.takeIf { resultCode == android.app.Activity.RESULT_OK }
}

/** Ver y editar Word, Excel y PowerPoint. Se abre para leer; "Editar" enciende las herramientas. */
class OfficeActivity : AppCompatActivity() {
    private lateinit var doc: Documento
    private lateinit var destino: Uri
    private lateinit var web: WebView
    private lateinit var titulo: TextView
    private lateinit var principal: TextView
    private lateinit var herramientas: View
    private lateinit var fila: LinearLayout
    private lateinit var espera: ProgressBar
    private val reloj = Handler(Looper.getMainLooper())
    private val botones = HashMap<String, TextView>()
    private var estilo = JSONObject()
    private val ext by lazy { Biblioteca.de(this).nombreDeArchivo(doc).substringAfterLast('.').lowercase() }

    // Los cambian los trabajos de Office.hilo
    @Volatile private var base: File? = null
    @Volatile private var guardadas = Office.VACIO  // cambios desde la base que el archivo ya tiene
    @Volatile private var debe = false              // la base trae algo recuperado que el archivo no tiene
    @Volatile private var huella = ""               // para notar si otra app cambió el archivo
    @Volatile private var respaldado = false
    @Volatile private var cerrado = false

    private var editable = false
    private var editando = false
    private var sucio = false
    private var guardando = false

    private val pedirCopia = registerForActivityResult(CrearArchivo()) { u -> if (u != null) guardarEn(u) }
    private val pedirAnterior = registerForActivityResult(CrearArchivo()) { u -> if (u != null) sacarAnterior(u) }
    private val pedirImagen = registerForActivityResult(ActivityResultContracts.GetContent()) { u -> if (u != null) ponerImagen(u) }
    private var alCopiar: () -> Unit = {}
    private var mudar = false // la copia sustituye a un original que no se pudo escribir: se sigue trabajando en ella

    override fun onCreate(b: Bundle?) {
        super.onCreate(null) // lo que importa vive en la carpeta de edición
        val d = intent.getStringExtra("id")?.let { Biblioteca.de(this).buscar(it) } ?: return finish()
        if (!Office.abiertos.add(d.id)) { aviso("Ese documento ya está abierto"); return finish() }
        doc = d; destino = intent.data ?: d.uri
        Biblioteca.de(this).marcarAbierto(d.id)
        armar()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() = salir() })
        val pendiente = Office.borrador(this, d.id)
        if (pendiente == null) preparar() else AlertDialog.Builder(this).setCancelable(false).setTitle("Quedaron cambios sin guardar")
            .setMessage("Son del ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(pendiente.cuando))}. ¿Los recupero?")
            .setPositiveButton("Recuperar") { _, _ -> recuperar(pendiente) }
            .setNegativeButton("Descartar") { _, _ -> confirmar("¿Descartar esos cambios?", "No se podrán recuperar.", "Descartar", { finish() }) { preparar() } }.show()
    }

    // ---- pantalla ----
    @SuppressLint("SetJavaScriptEnabled")
    private fun armar() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(getColor(R.color.panel)) }
        val barra = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(4), 0) }
        barra.addView(icono(R.drawable.ic_atras, "Volver") { salir() })
        titulo = texto(doc.nombre, 16f, negrita = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        barra.addView(titulo, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        principal = texto("Editar", 15f, R.color.sobre_boton, true).apply {
            gravity = Gravity.CENTER; setPadding(dp(18), 0, dp(18), 0); background = tocable(getColor(R.color.boton), dp(18)); visibility = View.GONE
            setOnClickListener { if (editando) guardar() else editar() }
        }
        barra.addView(principal, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { marginStart = dp(8) })
        barra.addView(icono(R.drawable.ic_mas, "Más", ::abrirMenu))
        col.addView(barra, MATCH_PARENT, dp(56))

        val marco = FrameLayout(this)
        web = WebView(this).apply {
            setBackgroundColor(Color.WHITE)
            settings.apply {
                javaScriptEnabled = true; allowFileAccess = true; blockNetworkLoads = true
                builtInZoomControls = true; displayZoomControls = false; useWideViewPort = true; textZoom = 100
            }
            addJavascriptInterface(Puente(), "winiHost")
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true // los enlaces del documento no navegan
                override fun onPageFinished(v: WebView, url: String) { if (url.startsWith("file:")) alCargar() }
                override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
                    if (!isFinishing) { reloj.removeCallbacksAndMessages(null); aviso("El documento necesitó demasiada memoria. Al volver a abrirlo podrás recuperar lo último que se autoguardó."); cerrado = true; finish() }
                    return true
                }
            }
        }
        marco.addView(web, MATCH_PARENT, MATCH_PARENT)
        espera = ProgressBar(this); marco.addView(espera, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        col.addView(marco, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        fila = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), 0, dp(6), 0) }
        herramientas = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE; addView(fila, WRAP_CONTENT, dp(52)) }
        col.addView(herramientas); armarHerramientas()
        ViewCompat.setOnApplyWindowInsetsListener(col) { v, i ->
            val s = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(s.left, s.top, s.right, s.bottom); WindowInsetsCompat.CONSUMED
        }
        setContentView(col)
    }

    private fun herramienta(t: String, dicho: String, clave: String? = null, hacer: (View) -> Unit): TextView = texto(t, 16f).apply {
        gravity = Gravity.CENTER; minWidth = dp(44); setPadding(dp(12), 0, dp(12), 0); contentDescription = dicho; tooltipText = dicho
        background = tocable(0, dp(10)); setOnClickListener(hacer); if (clave != null) botones[clave] = this
        fila.addView(this, LinearLayout.LayoutParams(WRAP_CONTENT, dp(42)).apply { marginEnd = dp(2) })
    }

    private fun armarHerramientas() {
        herramienta("↶", "Deshacer") { orden("undo()") }.textSize = 22f
        herramienta("↷", "Rehacer") { orden("redo()") }.textSize = 22f
        herramienta("N", "Negrita", "bold") { orden("toggle('bold')") }.typeface = Typeface.DEFAULT_BOLD
        herramienta("K", "Cursiva", "italic") { orden("toggle('italic')") }.setTypeface(Typeface.SERIF, Typeface.ITALIC)
        herramienta("S", "Subrayado", "underline") { orden("toggle('underline')") }.apply { paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG }
        herramienta("T", "Tachado", "strikethrough") { orden("toggle('strikethrough')") }.apply { paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG }
        herramienta("Tamaño", "Tamaño de letra", "size") { v -> menu(v, listOf(8, 10, 11, 12, 14, 16, 18, 20, 24, 28, 36, 48, 72).map { "$it" to { formato("size", "${it}pt") } }) }
        herramienta("Color", "Color de letra") { colores("Color de letra", "color", "Automático") }
        if (doc.formato == Formato.EXCEL) herramienta("Relleno", "Color de la celda") { colores("Color de la celda", "fill", "Sin relleno") }
        else herramienta("Resaltar", "Color de resaltado") { colores("Resaltar", "highlight", "Sin resaltar") }
        herramienta("Alinear", "Alinear") { v -> menu(v, listOfNotNull("Izquierda" to { formato("align", "left") }, "Centro" to { formato("align", "center") }, "Derecha" to { formato("align", "right") },
            ("Justificar" to { formato("align", "justify") }).takeIf { doc.formato != Formato.EXCEL })) }
        if (doc.formato != Formato.EXCEL) herramienta("Lista", "Lista") { v -> menu(v, listOf("Con viñetas" to { orden("toggle('unorderedList')") }, "Numerada" to { orden("toggle('orderedList')") },
            "Más sangría" to { orden("shiftIndent()") }, "Menos sangría" to { orden("shiftIndent(true)") })) }
        when (doc.formato) {
            Formato.WORD -> {
                herramienta("Tabla", "Tabla") { v -> menu(v, listOf("Insertar tabla…" to ::pedirTabla, "Agregar fila" to { orden("insertTableRow({after:true})") }, "Agregar columna" to { orden("insertTableColumn({after:true})") },
                    "Quitar fila" to { orden("removeTableRow()") }, "Quitar columna" to { orden("removeTableColumn()") }, "Quitar tabla" to { orden("removeTable()") })) }
                herramienta("Imagen", "Insertar imagen") { pedirImagen.launch("image/*") }
            }
            Formato.EXCEL -> {
                herramienta("Filas", "Filas") { v -> menu(v, listOf("Insertar arriba" to { orden("insertRows('above')") }, "Insertar abajo" to { orden("insertRows('below')") }, "Quitar" to { orden("deleteRows()") })) }
                herramienta("Columnas", "Columnas") { v -> menu(v, listOf("Insertar a la izquierda" to { orden("insertColumns('left')") }, "Insertar a la derecha" to { orden("insertColumns('right')") }, "Quitar" to { orden("deleteColumns()") })) }
                herramienta("Hojas", "Hojas") { v -> menu(v, listOf("Nueva hoja…" to ::pedirHoja, "Quitar esta hoja" to { orden("removeSheet()") })) }
            }
            else -> {
                herramienta("Diapositiva", "Diapositiva") { v -> menu(v, listOf("Nueva" to ::nuevaDiapositiva, "Mover antes" to { orden("moveSlide({by:-1})") }, "Mover después" to { orden("moveSlide({by:1})") }, "Quitar" to { orden("removeSlide()") })) }
                herramienta("Texto", "Insertar cuadro de texto") { orden("insertTextBox()") }
                herramienta("Imagen", "Insertar imagen") { pedirImagen.launch("image/*") }
            }
        }
    }

    private fun menu(ancla: View, l: List<Pair<String, () -> Unit>>) = PopupMenu(this, ancla).apply { for ((t, f) in l) menu.add(t).setOnMenuItemClickListener { f(); true } }.show()

    private fun abrirMenu(v: View) = menu(v, buildList {
        if (base != null) add("Buscar" to ::buscar)
        if (editable) add("Guardar copia…" to { mudar = false; alCopiar = {}; copia() })
        if (editable && Office.anterior(this@OfficeActivity, doc.id, ext).exists()) add("Rescatar la versión anterior…" to { pedirAnterior.launch(Office.TIPOS.getValue(ext) to "${doc.nombre} (anterior).$ext") })
    })

    private fun pintarEstado() {
        titulo.text = (if (sucio) "• " else "") + doc.nombre; titulo.contentDescription = doc.nombre + if (sucio) ", con cambios sin guardar" else ""
        principal.visibility = if (editable) View.VISIBLE else View.GONE
        principal.text = if (!editando) "Editar" else if (guardando) "Guardando…" else "Guardar"
        principal.alpha = if (editando && (!sucio || guardando)) .6f else 1f
        herramientas.visibility = if (editando) View.VISIBLE else View.GONE
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun confirmar(t: String, m: String, si: String, alNo: () -> Unit = {}, alSi: () -> Unit) {
        AlertDialog.Builder(this).setTitle(t).setMessage(m).setPositiveButton(si) { _, _ -> alSi() }.setNegativeButton("Cancelar") { _, _ -> alNo() }.setOnCancelListener { alNo() }.show()
    }

    private fun preguntar(t: String, pista: String, tipo: Int, si: String, alSi: (String) -> Unit, alNo: () -> Unit = {}) {
        val e = EditText(this).apply { hint = pista; inputType = tipo; setSingleLine() }
        val caja = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(e) }
        val d = AlertDialog.Builder(this).setTitle(t).setView(caja).setPositiveButton(si) { _, _ -> alSi(e.text.toString()) }.setNegativeButton("Cancelar") { _, _ -> alNo() }.setOnCancelListener { alNo() }.create()
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE); d.show(); e.requestFocus()
    }

    // ---- hablar con la página ----
    private fun js(codigo: String, usar: (Any?) -> Unit = {}) = web.evaluateJavascript(codigo) { r -> if (!isDestroyed) usar(runCatching { JSONTokener(r ?: "null").nextValue() }.getOrNull().takeIf { it != JSONObject.NULL }) }

    /** Una acción del editor. Las que no aplican a lo seleccionado avisan por [Puente.rechazo]. */
    private fun orden(o: String) = js("try{odr.editing.$o}catch(e){winiHost.rechazo('')}")

    private fun formato(clave: String, valor: String?) = orden("format(${JSONObject().put(clave, valor ?: JSONObject.NULL)})")

    private inner class Puente {
        @JavascriptInterface fun cambio() = reloj.post { if (!sucio) { sucio = true; pintarEstado() }; if (!porAnotar) { porAnotar = true; reloj.postDelayed(anotar, 8000) } }.let { }
        @JavascriptInterface fun estilo(s: String) = reloj.post {
            estilo = runCatching { JSONObject(s) }.getOrDefault(JSONObject())
            for ((k, b) in botones) if (k != "size") b.background = tocable(if (estilo.optBoolean(k)) getColor(R.color.boton) else 0, dp(10))
            botones["size"]?.text = estilo.optString("size").removeSuffix("pt").takeIf { it.isNotEmpty() && it != "null" } ?: "Tamaño"
        }.let { }
        @JavascriptInterface fun rechazo(motivo: String) = reloj.post { aviso(when (motivo) {
            "range" -> "Toca primero dónde quieres hacerlo"
            "lastPage" -> "Tiene que quedar al menos una diapositiva"
            "formula", "formulaInput" -> "Esta fórmula no se puede editar aquí"
            "formulaInvalid" -> "Esa fórmula no está bien escrita"
            "rich", "array" -> "Esa celda tiene contenido que no se puede editar aquí"
            else -> "Eso no se puede hacer en esta parte"
        }) }.let { }
    }

    // ---- abrir ----
    private fun <T> trabajo(f: () -> T, alFallar: (Throwable) -> Unit, bien: (T) -> Unit) = Office.hilo.execute {
        val r = runCatching(f); runOnUiThread { if (!isDestroyed) r.fold(bien, alFallar) }
    }

    private fun fallo(m: String) {
        espera.visibility = View.GONE; if (isFinishing) return
        AlertDialog.Builder(this).setTitle("No se pudo abrir").setMessage(m).setPositiveButton("Volver") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
    }

    private fun archivoDestino() = destino.takeIf { it.scheme == "file" }?.path?.let(::File)
    private fun huellaActual() = archivoDestino()?.let { "${it.length()}:${it.lastModified()}" } ?: ""

    private fun preparar() = trabajo({
        val dir = Office.sesion(this, doc.id); dir.deleteRecursively(); dir.mkdirs()
        huella = huellaActual()
        val f = File(dir, "base-0.$ext"); Epub.copiar(this, destino, f); dibujar(f, null)
    }, { fallo("El archivo no está, está dañado o usa algo que todavía no sé leer.") }, ::mostrar)

    private fun recuperar(b: Office.Borrador) = trabajo({
        val nueva = File(b.base.parentFile, "base-${System.currentTimeMillis()}.$ext")
        Office.aplicar(b.base, b.cambios, nueva)
        Office.anotar(this, doc.id, nueva, Office.VACIO, doc.nombre) // de aquí en adelante, la base ya los trae
        debe = true; huella = huellaActual(); dibujar(nueva, null)
    }, {
        AlertDialog.Builder(this).setCancelable(false).setTitle("No pude recuperar los cambios").setMessage("Los dejo guardados en la app por si se puede después. Tu archivo sigue como estaba.").setPositiveButton("Volver") { _, _ -> cerrado = true; finish() }.show()
    }) { sucio = true; mostrar(it) }

    private class Pagina(val url: Uri?, val editable: Boolean, val bloqueado: DocumentFile?, val base: File)

    /** Convierte la base en la página que se ve. Con contraseña solo se puede leer. */
    private fun dibujar(f: File, clave: String?, cerradoCon: DocumentFile? = null): Pagina {
        var a = cerradoCon ?: Office.abrir(f)
        if (a.passwordEncrypted()) { if (clave == null) return Pagina(null, false, a, f); a = a.decrypt(clave) }
        var d = a.document(); val puede = clave == null && ext in Office.TIPOS && d.isEditable && d.isSavable
        // Se dibuja desde una copia más fiel; los cambios se siguen aplicando a la base, que queda intacta.
        val completo = clave == null && ext in Office.TIPOS; val vista = File(Office.sesion(this, doc.id).apply { mkdirs() }, "vista.$ext")
        if (completo && runCatching { Fidelidad.copiaParaVer(f, vista) }.getOrDefault(false)) runCatching { Office.abrir(vista).document() }.onSuccess { d.close(); d = it }
        val s = Html.translate(d, HtmlConfig().apply { editable = puede; textDocumentPagination = doc.formato == Formato.WORD })
        val dir = File(Office.sesion(this, doc.id), "pagina").apply { deleteRecursively(); mkdirs() }
        val p = s.bringOffline(dir.path, listOf(s.listViews().first())).pages().first().path
        val html = File(p).let { if (it.isAbsolute) it else File(dir, p) }
        if (completo) runCatching { Fidelidad.completar(html, f, assets.open("fidelidad.js").use { it.readBytes() }.toString(Charsets.UTF_8)) }
        return Pagina(Uri.fromFile(html), puede, null, f)
    }

    private fun mostrar(p: Pagina) {
        if (p.bloqueado != null) return preguntar("Tiene contraseña", "Contraseña", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, "Abrir",
            { c -> trabajo({ dibujar(p.base, c, p.bloqueado) }, { aviso("Esa contraseña no es"); mostrar(p) }, ::mostrar) }, { finish() })
        base = p.base; editable = p.editable; web.loadUrl(p.url.toString())
    }

    private fun alCargar() {
        espera.visibility = View.GONE
        js("""odr.onEditChange=function(){winiHost.cambio()};odr.onSelectionChange=function(d){winiHost.estilo(JSON.stringify(d))};
            odr.onEditRefused=function(d){winiHost.rechazo(d.reason)};${doc.opciones.takeIf { it.startsWith("{") }?.let { "try{odr.setPosition($it).catch(function(){})}catch(e){};" } ?: ""}
            odr.editing?odr.editing.isEditable():false""") { r ->
            editable = editable && r == true
            if (!editable) aviso(if (ext in Office.TIPOS) "Este documento solo se puede leer aquí" else "Formato antiguo: solo se puede leer")
            pintarEstado(); if (editable && (intent.getBooleanExtra("editar", false) || debe)) editar()
        }
    }

    private fun editar() = js("odr.editing.enable()") { r ->
        if (r != true) { aviso("Este documento no se puede editar"); return@js }
        editando = true; pintarEstado()
        js("odr.editing.setFramePrompt('Toca para escribir')")
        if (doc.formato == Formato.EXCEL) js("odr.editing.loadFormulas&&odr.editing.loadFormulas().catch(function(){});0")
    }

    // ---- autoguardado: a la carpeta privada, nunca al archivo ----
    private var porAnotar = false
    private val anotar = Runnable { porAnotar = false; anotarYa() }

    private fun anotarYa() {
        if (cerrado || !editando) return
        js("odr.editing.getOperations()") { ops -> if (ops is String) {
            if (alDia(ops)) { sucio = false; pintarEstado() }
            Office.hilo.execute { runCatching { anotarCambios(ops) } }
        } }
    }

    /** Deshacer puede volver justo a lo que ya está en el archivo. */
    private fun alDia(ops: String) = ops == guardadas && !debe

    private fun anotarCambios(ops: String) {
        val b = base ?: return; if (cerrado) return
        if (alDia(ops)) Office.sinPendientes(this, doc.id) else Office.anotar(this, doc.id, b, ops, doc.nombre)
    }

    override fun onPause() {
        super.onPause(); if (!::doc.isInitialized || cerrado || base == null) return
        anotarYa(); js("JSON.stringify(odr.getPosition())") { p -> if (p is String) Biblioteca.de(this).guardarOpciones(doc.id, p) }
    }

    override fun onDestroy() {
        super.onDestroy(); reloj.removeCallbacksAndMessages(null)
        if (::doc.isInitialized && ::web.isInitialized) { Office.abiertos.remove(doc.id); web.destroy() }
    }

    // ---- guardar ----
    /** Toma los cambios, incluida la celda o palabra a medio escribir, y deja el resultado en un archivo privado ya comprobado. */
    private fun resultado(alFallar: () -> Unit = {}, usar: (File, String) -> Unit) = js("(function(){odr.editing.disable();var o=odr.editing.getOperations();${if (editando) "odr.editing.enable();" else ""}return o})()") { ops ->
        val b = base; if (ops !is String || b == null) { alFallar(); return@js }
        trabajo({ anotarCambios(ops); File(b.parentFile, "salida.$ext").also { it.delete(); Office.aplicar(b, ops, it) } }, { alFallar() }) { usar(it, ops) }
    }

    private fun quedoGuardado(ops: String) {
        guardadas = ops; debe = false
        Office.hilo.execute { Office.sinPendientes(this, doc.id) }
        // Lo escrito mientras se guardaba sigue pendiente.
        js("odr.editing.getOperations()") { o -> sucio = o is String && o != ops; pintarEstado(); if (sucio) anotarYa() }
    }

    private fun guardar(luego: () -> Unit = {}) {
        if (guardando || base == null) return
        if (!sucio) return luego()
        guardando = true; pintarEstado()
        fun mal(m: String) {
            guardando = false; pintarEstado()
            AlertDialog.Builder(this).setTitle("No se guardó").setMessage("$m\n\nTus cambios siguen aquí.").setPositiveButton("Guardar copia…") { _, _ -> mudar = true; alCopiar = luego; copia() }.setNegativeButton("Cerrar", null).show()
        }
        resultado({ mal("No pude armar el archivo con estos cambios. El original no se tocó.") }) { salida, ops ->
            fun escribir() = trabajo({
                if (!respaldado) { Office.respaldar(this, doc.id, ext, base!!.parentFile!!.resolve("base-0.$ext").takeIf { it.exists() } ?: base!!); respaldado = true }
                escribirEn(destino, salida); huella = huellaActual()
            }, { mal(if (it is SecurityException) "No tengo permiso para cambiar ese archivo: vino de otra app." else "No se pudo escribir en ese lugar. Revisa el espacio libre.") }) {
                guardando = false; quedoGuardado(ops); aviso("Guardado"); luego()
            }
            if (huellaActual() == huella) escribir() else AlertDialog.Builder(this).setCancelable(false).setTitle("El archivo cambió")
                .setMessage("Otra app lo modificó, lo movió o lo borró desde que lo abriste. Si lo reemplazas, queda tu versión.")
                .setPositiveButton("Reemplazar") { _, _ -> escribir() }.setNegativeButton("Guardar copia…") { _, _ -> guardando = false; pintarEstado(); mudar = true; alCopiar = luego; copia() }
                .setNeutralButton("Cancelar") { _, _ -> guardando = false; pintarEstado() }.show()
        }
    }

    /** En un archivo del teléfono el reemplazo es de golpe: o queda el viejo o queda el nuevo, nunca uno a medias. */
    private fun escribirEn(u: Uri, f: File) {
        if (u.scheme == "file") {
            val d = File(u.path!!); val t = File.createTempFile(".wini", ".parcial", d.parentFile)
            try {
                t.outputStream().use { s -> f.inputStream().use { it.copyTo(s) }; s.fd.sync() }
                if (t.length() != f.length() || !t.renameTo(d)) throw IOException("no se pudo reemplazar")
            } finally { t.delete() }
            Biblioteca.de(this).anotarArchivo(d)
        } else (contentResolver.openOutputStream(u, "wt") ?: throw IOException()).use { s -> f.inputStream().use { it.copyTo(s) } }
    }

    private fun copia() = pedirCopia.launch(Office.TIPOS.getValue(ext) to "${Traslado.limpiarNombre(doc.nombre)}.$ext")

    private fun guardarEn(u: Uri) {
        val luego = alCopiar; alCopiar = {}
        val mal = { aviso("No se pudo guardar la copia. Tus cambios siguen aquí.") }
        resultado(mal) { salida, ops -> trabajo({ escribirEn(u, salida); Biblioteca.de(this).registrar(u) }, { mal() }) {
            if (mudar) { destino = u; huella = huellaActual(); quedoGuardado(ops) }
            aviso("Copia guardada"); luego()
        } }
    }

    private fun sacarAnterior(u: Uri) = trabajo({ escribirEn(u, Office.anterior(this, doc.id, ext)); Biblioteca.de(this).registrar(u) }, { aviso("No se pudo sacar la versión anterior") }) { aviso("Listo: quedó como un archivo aparte") }

    // ---- salir ----
    private fun salir() {
        if (guardando) return
        if (!sucio) return cerrar()
        js("odr.editing.getOperations()") { ops -> if (ops is String && alDia(ops)) cerrar() else preguntarSalida() }
    }

    private fun preguntarSalida() {
        AlertDialog.Builder(this).setTitle("¿Guardar los cambios?").setPositiveButton("Guardar") { _, _ -> guardar { js("0") { salir() } } }
            .setNegativeButton("No guardar") { _, _ -> cerrar() }.setNeutralButton("Seguir editando", null).show()
    }

    private fun cerrar() {
        if (base != null) js("JSON.stringify(odr.getPosition())") { p -> if (p is String) Biblioteca.de(this).guardarOpciones(doc.id, p); limpiarYSalir() } else finish()
    }

    private fun limpiarYSalir() { cerrado = true; val dir = Office.sesion(applicationContext, doc.id); Office.hilo.execute { dir.deleteRecursively() }; finish() }

    // ---- insertar ----
    private fun colores(t: String, clave: String, ninguno: String) {
        val l = listOf("#000000", "#5f6368", "#c62828", "#ef6c00", "#f9a825", "#2e7d32", "#1565c0", "#6a1b9a", "#ffffff", "#e0e0e0", "#ffcdd2", "#ffe0b2", "#fff59d", "#c8e6c9", "#bbdefb", "#e1bee7")
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(16), dp(20), 0) }
        val d = AlertDialog.Builder(this).setTitle(t).setView(col).setNegativeButton("Cancelar", null).setNeutralButton(ninguno) { _, _ -> formato(clave, null) }.create()
        for (parte in l.chunked(8)) col.addView(LinearLayout(this).apply { for (c in parte) addView(View(context).apply {
            background = redondo(Color.parseColor(c), dp(16)).apply { setStroke(dp(1), getColor(R.color.texto2)) }; contentDescription = c; setOnClickListener { d.dismiss(); formato(clave, c) }
        }, LinearLayout.LayoutParams(0, dp(32), 1f).apply { setMargins(dp(2), dp(6), dp(2), dp(6)) }) })
        d.show()
    }

    private fun pedirTabla() {
        val o = listOf(2 to 2, 3 to 2, 3 to 3, 4 to 3, 5 to 4, 8 to 4)
        AlertDialog.Builder(this).setTitle("Insertar tabla").setItems(o.map { "${it.first} filas × ${it.second} columnas" }.toTypedArray()) { _, i -> orden("insertTable({rows:${o[i].first},columns:${o[i].second}})") }.show()
    }

    private fun pedirHoja() = preguntar("Nueva hoja", "Nombre (opcional)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, "Crear", { n ->
        val limpio = n.filter { it !in "[]:*?/\\" }.trim().trim('\'').take(31); orden(if (limpio.isEmpty()) "insertSheet()" else "insertSheet(${JSONObject().put("name", limpio)})")
    })

    private fun nuevaDiapositiva() = js("odr.editing.slideLayouts()") { r ->
        val l = (r as? JSONArray)?.let { a -> List(a.length()) { a.optString(it).ifEmpty { "Diseño ${it + 1}" } } }.orEmpty()
        if (l.size < 2) orden("insertSlide()") else AlertDialog.Builder(this).setTitle("Diseño").setItems(l.toTypedArray()) { _, i -> orden("insertSlide({layout:$i})") }.show()
    }

    private fun ponerImagen(u: Uri) = trabajo({
        val t = File.createTempFile("imagen", null, cacheDir)
        try {
            contentResolver.openInputStream(u)!!.use { e -> t.outputStream().use { e.copyTo(it) } }
            val giro = runCatching { @Suppress("DEPRECATION") android.media.ExifInterface(t.path).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1) }.getOrDefault(1)
            var b = Portadas.decodificar(t, 1600, 1600) ?: throw IOException()
            val e = minOf(1f, 1600f / maxOf(b.width, b.height)); val grados = when (giro) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
            if (e < 1f || grados != 0f) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postScale(e, e); postRotate(grados) }, true)
            val s = ByteArrayOutputStream(); val png = b.hasAlpha(); b.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 85, s)
            val ancho = minOf(12f, 12f * b.width / b.height); val alto = ancho * b.height / b.width
            JSONObject().put("data", Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP)).put("type", if (png) "image/png" else "image/jpeg")
                .put("width", String.format(java.util.Locale.ROOT, "%.2fcm", ancho)).put("height", String.format(java.util.Locale.ROOT, "%.2fcm", alto))
        } finally { t.delete() }
    }, { aviso("No se pudo leer esa imagen") }) { orden("insertImage($it)") }

    // ---- buscar ----
    private var buscado = ""
    private fun buscar() = preguntar("Buscar", buscado.ifEmpty { "Texto" }, InputType.TYPE_CLASS_TEXT, "Buscar", { t ->
        if (t.isNotEmpty()) buscado = t
        if (buscado.isNotEmpty()) js("odr.searchNext(${JSONObject.quote(buscado)})") { n -> if (n == 0) aviso("No encontré «$buscado»") }
    })
}
