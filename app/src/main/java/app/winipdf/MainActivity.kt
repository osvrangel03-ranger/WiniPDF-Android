package app.winipdf

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.util.concurrent.Executors

/** Dos vistas: "Todos", para abrir algo rápido, y "Colecciones", para tener la biblioteca ordenada en carpetas. */
class MainActivity : AppCompatActivity() {
    private val base by lazy { Biblioteca.de(this) }
    private val hilo = Executors.newSingleThreadExecutor()
    private val rastreo = Executors.newSingleThreadExecutor() // aparte: una carpeta grande no debe frenar lo demás
    private lateinit var lista: RecyclerView
    private lateinit var buscador: EditText
    private lateinit var titulo: TextView
    private lateinit var regresar: ImageButton
    private lateinit var vacio: LinearLayout
    private lateinit var filtros: LinearLayout
    private lateinit var burbuja: BurbujaDoble
    private lateinit var confirmar: TextView
    private lateinit var crear: View
    private var espera: AlertDialog? = null

    private var cargado = false
    private var todos = emptyList<Documento>()
    private var recientes = emptyList<Documento>()
    private var colecciones = emptyList<Coleccion>()

    // Qué se está viendo. Las dos primeras se recuerdan al cerrar la app.
    private var enColecciones = false
    private var abierta = -1L
    private var filtro: Formato? = null
    private var eligiendo: Coleccion? = null            // marcando documentos para meterlos ahí
    private val marcados = LinkedHashSet<String>()
    private var explorando: Pair<String, Set<String>>? = null // carpeta abierta desde "Elegir archivo"
    private val coleccion get() = if (enColecciones) colecciones.find { it.id == abierta } else null

    private val pedirArchivo = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) abrirNuevo(u) }
    private val pedirCarpeta = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { u -> if (u != null) explorar(u) }
    private val pedirLectura = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    private var veiaTodo = false

    // ---- permiso ----
    private fun pedirTodo() {
        if (Build.VERSION.SDK_INT < 30) return pedirLectura.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        // Android solo deja darlo desde su propia pantalla de ajustes.
        runCatching { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } }
    }

    /** Se ofrece una sola vez; después queda en el menú. */
    private fun ofrecerTodo() {
        val a = App.ajustes(this); if (veiaTodo || a.getBoolean("ofrecido", false)) return
        a.edit().putBoolean("ofrecido", true).apply()
        AlertDialog.Builder(this).setTitle("¿Busco en todo el teléfono?")
            .setMessage("WiniPDF puede encontrar solo tus PDF, EPUB, cómics y documentos de Office. Android te pedirá activar el acceso a todos los archivos. WiniPDF solo mueve o copia lo que tú le digas, y no tiene permiso de internet.")
            .setPositiveButton("Permitir") { _, _ -> pedirTodo() }.setNegativeButton("Ahora no", null).show()
    }

    private fun conPermiso(hacer: () -> Unit) {
        if (base.veTodo()) return hacer()
        AlertDialog.Builder(this).setTitle("Falta un permiso").setMessage("Las colecciones son carpetas de tu teléfono. Para crearlas y ordenar archivos, activa el acceso a todos los archivos.")
            .setPositiveButton("Permitir") { _, _ -> pedirTodo() }.setNegativeButton("Ahora no", null).show()
    }

    // ---- pantalla ----
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        App.ajustes(this).let { enColecciones = it.getBoolean("enColecciones", false); abierta = it.getLong("coleccion", -1) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val barra = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(4)) }
        regresar = icono(R.drawable.ic_atras, "Volver") { volver() }
        titulo = texto("WiniPDF", 24f, negrita = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(16), 0, 0, 0) }
        buscador = EditText(this).apply {
            hint = "Buscar por nombre"; setSingleLine(); visibility = View.GONE; background = null
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH; doAfterTextChanged { pintar() }
        }
        barra.addView(regresar)
        barra.addView(titulo, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f)); barra.addView(buscador, LinearLayout.LayoutParams(0, dp(48), 1f))
        barra.addView(icono(R.drawable.ic_buscar, "Buscar") { buscar(buscador.visibility != View.VISIBLE) })
        barra.addView(icono(R.drawable.ic_mas, "Más", ::abrirMenu))
        col.addView(barra)

        burbuja = BurbujaDoble(this) { cambiarVista() }
        filtros = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), 0, dp(16), dp(8)); clipToPadding = false; clipChildren = false }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(filtros, WRAP_CONTENT, dp(48)) })

        lista = RecyclerView(this).apply { clipToPadding = false; adapter = cuadricula; itemAnimator = null }
        val caja = FrameLayout(this).apply { addView(lista, MATCH_PARENT, MATCH_PARENT) }
        vacio = LinearLayout(this).apply {
            visibility = View.GONE
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(32), 0, dp(32), dp(48))
            addView(texto("Aquí van tus documentos", 20f, negrita = true).apply { gravity = Gravity.CENTER })
            addView(texto("PDF, EPUB, cómics y documentos de Word, Excel o PowerPoint. WiniPDF puede buscarlos en todo el teléfono o abrir solo los que elijas.", 15f, R.color.texto2).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(20)) })
            addView(boton("Buscar en el teléfono", true) { if (base.veTodo()) escanear(true) else pedirTodo() }, dp(220), dp(48))
            addView(boton("Elegir archivo", false) { elegirArchivo() }, LinearLayout.LayoutParams(dp(220), dp(48)).apply { topMargin = dp(10) })
        }
        caja.addView(vacio, MATCH_PARENT, MATCH_PARENT)
        confirmar = boton("", true) { eligiendo?.let { c -> val l = todos.filter { it.id in marcados }; if (l.isNotEmpty()) preguntarTraslado(l, c) } }.apply { elevation = dp(4).toFloat(); visibility = View.GONE }
        val abajo = FrameLayout.LayoutParams(dp(260), dp(52), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        caja.addView(confirmar, abajo)
        crear = icono(R.drawable.ic_crear, "Crear") { elegirQueCrear() }.apply { background = tocable(getColor(R.color.boton), dp(18)); elevation = dp(4).toFloat() }
        val esquina = FrameLayout.LayoutParams(dp(60), dp(60), Gravity.BOTTOM or Gravity.END)
        caja.addView(crear, esquina)
        col.addView(caja, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        setContentView(col)

        ViewCompat.setOnApplyWindowInsetsListener(col) { _, i ->
            val s = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            col.setPadding(s.left, s.top, s.right, 0); lista.setPadding(dp(10), 0, dp(10), dp(88) + s.bottom)
            abajo.bottomMargin = s.bottom + dp(16); confirmar.layoutParams = abajo
            esquina.setMargins(0, 0, dp(18), s.bottom + dp(18)); crear.layoutParams = esquina; i
        }
        lista.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ -> if (r - l != or - ol) lista.post { columnas(r - l) } }
        columnas(resources.displayMetrics.widthPixels)
        onBackPressedDispatcher.addCallback(this, atras)
        veiaTodo = base.veTodo()
        pintar()
        if (b == null) { escanear(false); ofrecerTodo(); avisarPendientes() }
    }

    private val atras = object : OnBackPressedCallback(false) { override fun handleOnBackPressed() = volver() }

    private fun volver() {
        when {
            buscador.visibility == View.VISIBLE -> return buscar(false)
            eligiendo != null -> terminarEleccion()
            explorando != null -> explorando = null
            else -> { abierta = -1; recordar() }
        }
        filtro = null; pintar(); lista.scrollToPosition(0)
    }

    private fun columnas(ancho: Int) {
        val n = maxOf(3, (ancho - dp(20)) / dp(124))
        lista.layoutManager = GridLayoutManager(this, n).apply { spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(p: Int) = when (filas.getOrNull(p)) { is Documento, is Coleccion, is Mas -> 1; else -> n }
        } }
    }

    override fun onStart() {
        super.onStart(); cargar()
        val ve = base.veTodo(); if (ve && !veiaTodo) { aviso("Buscando documentos en el teléfono…"); escanear(true) }; veiaTodo = ve
    }
    override fun onDestroy() { super.onDestroy(); espera?.dismiss(); hilo.shutdown(); rastreo.shutdown() }

    private fun refrescar() {
        val t = base.todos(); val r = base.recientes(); val c = base.colecciones()
        runOnUiThread { todos = t; recientes = r; colecciones = c; cargado = true; pintar() }
    }

    private fun cargar() = hilo.execute { refrescar() }

    private fun escanear(avisar: Boolean) = rastreo.execute {
        val antes = base.todos().size
        runCatching { base.escanear { refrescar() } }
        if (avisar) { val n = base.todos().size - antes; runOnUiThread { aviso(if (n > 0) "$n documentos nuevos" else "Todo está al día") } }
    }

    // ---- cambiar de vista ----
    private fun recordar() = App.ajustes(this).edit().putBoolean("enColecciones", enColecciones).putLong("coleccion", abierta).apply()

    private fun cambiarVista() { enColecciones = !enColecciones; abierta = -1; filtro = null; recordar(); pintar(true); lista.scrollToPosition(0) }

    private fun abrirColeccion(id: Long) { enColecciones = true; abierta = id; filtro = null; recordar(); pintar(); lista.scrollToPosition(0) }

    private fun terminarEleccion() { eligiendo = null; marcados.clear() }

    private fun abrirMenu(v: View) = PopupMenu(this, v).apply {
        fun op(t: String, f: () -> Unit) { menu.add(t).setOnMenuItemClickListener { f(); true } }
        if (eligiendo == null) {
            val c = coleccion
            if (enColecciones && explorando == null) {
                if (c == null) op("Agregar carpeta existente") { conPermiso { agregarCarpeta() } }
                else { op("Agregar documentos") { elegirPara(c) }; op("Quitar colección") { quitarColeccion(c) } }
            }
            op("Elegir archivo") { elegirArchivo() }
        }
        if (base.veTodo() || base.carpetas().isNotEmpty()) op("Actualizar") { aviso("Buscando documentos nuevos…"); escanear(true) }
        if (eligiendo == null && base.carpetas().isNotEmpty()) op("Dejar de mostrar una carpeta") { olvidarCarpeta() }
        if (!base.veTodo()) op("Buscar en todo el teléfono") { pedirTodo() }
        op("Tema") { App.elegirTema(this@MainActivity) }
        op("Acerca de") { acercaDe() }
    }.show()

    // ---- abrir algo en particular ----
    private fun elegirArchivo() {
        AlertDialog.Builder(this).setTitle("Elegir").setItems(arrayOf("Un archivo", "Una carpeta")) { _, i ->
            if (i == 0) pedirArchivo.launch(arrayOf("*/*")) else pedirCarpeta.launch(null) // muchos exploradores no saben qué tipo es un .cbr
        }.show()
    }

    private fun abrirNuevo(u: Uri) = hilo.execute {
        val r = runCatching { base.registrar(u) }
        runOnUiThread { r.getOrNull()?.let { AbrirActivity.abrir(this, it, if (it.uri.scheme == "file") it.uri else u) } ?: aviso(if (r.isFailure) "No se pudo leer el archivo" else "WiniPDF no reconoce este formato") }
    }

    private fun explorar(u: Uri) {
        // Lo del teléfono ya se ve con el permiso general; lo de una USB hay que recordarlo aparte.
        if (!(base.veTodo() && base.delTelefono(u))) runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        val nombre = runCatching { DocumentsContract.getTreeDocumentId(u) }.getOrDefault("").substringAfter(':').substringAfterLast('/').ifEmpty { "Carpeta" }
        aviso("Abriendo $nombre…")
        rastreo.execute {
            val ids = runCatching { base.escanearArbol(u) {} }.getOrDefault(emptySet()); refrescar()
            runOnUiThread { if (ids.isEmpty()) aviso("No hay documentos que pueda abrir en esa carpeta") else { terminarEleccion(); explorando = nombre to ids; filtro = null; pintar(); lista.scrollToPosition(0) } }
        }
    }

    private fun olvidarCarpeta() {
        val c = base.carpetas()
        AlertDialog.Builder(this).setTitle("Dejar de mostrar").setItems(c.map { (it.lastPathSegment ?: "").substringAfter(':').ifEmpty { "Unidad completa" } }.toTypedArray()) { _, i ->
            explorando = null; hilo.execute { base.olvidarCarpeta(c[i]); refrescar() }
        }.setNegativeButton("Cancelar", null).show()
    }

    private fun aviso(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

    private fun buscar(si: Boolean) {
        buscador.visibility = if (si) View.VISIBLE else View.GONE; titulo.visibility = if (si) View.GONE else View.VISIBLE
        val teclado = getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        if (si) { buscador.requestFocus(); teclado.showSoftInput(buscador, 0) } else { buscador.text.clear(); teclado.hideSoftInputFromWindow(buscador.windowToken, 0) }
        pintar()
    }

    private fun boton(t: String, lleno: Boolean, tocar: () -> Unit) = texto(t, 15f, if (lleno) R.color.sobre_boton else R.color.texto, true).apply {
        gravity = Gravity.CENTER; background = tocable(getColor(if (lleno) R.color.boton else R.color.panel), dp(26)); setOnClickListener { tocar() }
    }

    private fun acercaDe() {
        val v = packageManager.getPackageInfo(packageName, 0).versionName
        AlertDialog.Builder(this).setTitle("WiniPDF $v").setMessage(
            "Sin anuncios, sin cuentas y sin permiso de internet: tus documentos no salen del teléfono.\n\n" +
                "Usa Readium Kotlin Toolkit (BSD-3-Clause), libarchive (BSD) con libarchive-android (Apache 2.0), OpenDocument.core (MPL-2.0) y AndroidX (Apache 2.0).\n\nCódigo: github.com/osvrangel03-ranger/WiniPDF-Android (GPL-3.0)"
        ).setPositiveButton("Cerrar", null).show()
    }

    // ---- crear documentos ----
    private val pedirNuevo = registerForActivityResult(CrearArchivo()) { u -> val f = nuevo; if (u != null && f != null) crearEn(f) { t ->
        (contentResolver.openOutputStream(u, "wt") ?: throw java.io.IOException()).use { s -> t.inputStream().use { it.copyTo(s) } }; base.registrar(u) to u
    } }
    private var nuevo: Formato? = null

    private fun elegirQueCrear() {
        val tipos = listOf(Formato.WORD, Formato.EXCEL, Formato.POWERPOINT)
        AlertDialog.Builder(this).setTitle("Crear").setItems((listOf("Documento de Word", "Hoja de Excel", "Presentación de PowerPoint") + "Colección").toTypedArray()) { _, i ->
            tipos.getOrNull(i)?.let(::crearDocumento) ?: crearColeccion()
        }.show()
    }

    private fun crearDocumento(f: Formato) {
        val ext = when (f) { Formato.WORD -> "docx"; Formato.EXCEL -> "xlsx"; else -> "pptx" }
        // Sin el permiso general, Android mismo pregunta dónde.
        if (!base.veTodo()) { nuevo = f; pedirNuevo.launch(Office.TIPOS.getValue(ext) to "Documento.$ext"); return }
        pedirNombreYLugar("Crear ${f.etiqueta}", "dondeDocumentos", coleccion?.dir) { n, dir, listo, mal ->
            val d = File(dir, "$n.$ext")
            if (d.exists()) mal("Ya hay uno con ese nombre") else {
                listo(); crearEn(f) { t ->
                    val g = Traslado.copiar({ t.inputStream() }, dir, d.name, t.length(), 0)
                    android.media.MediaScannerConnection.scanFile(this, arrayOf(g.path), null, null)
                    val id = base.anotarArchivo(g); id?.let(base::buscar) to Uri.fromFile(g)
                }
            }
        }
    }

    /** Lo arma en privado y [poner] lo lleva a su lugar; después se abre listo para escribir. */
    private fun crearEn(f: Formato, poner: (File) -> Pair<Documento?, Uri>) = Office.hilo.execute {
        val t = File.createTempFile("nuevo", null, cacheDir)
        val r = runCatching { Office.crear(f, t); poner(t) }; t.delete()
        runOnUiThread {
            val (d, u) = r.getOrNull() ?: (null to null)
            if (d == null || u == null) aviso("No se pudo crear ahí. Prueba con otra carpeta.") else AbrirActivity.abrir(this, d, u, true) { putExtra("editar", true) }
        }
    }

    /** Si la app se cerró de golpe mientras se editaba algo. */
    private fun avisarPendientes() = hilo.execute {
        val l = Office.pendientes(this).sortedByDescending { it.cuando }.mapNotNull { base.buscar(it.id) }; if (l.isEmpty()) return@execute
        runOnUiThread { if (!isFinishing) AlertDialog.Builder(this).setTitle("Quedaron cambios sin guardar").setItems(l.map { it.nombre }.toTypedArray()) { _, i -> AbrirActivity.abrir(this, l[i]) }.setNegativeButton("Luego", null).show() }
    }

    // ---- colecciones ----
    /** Pide nombre y carpeta. [usar] recibe ambos y decide: cerrar el diálogo (primer aviso) o marcar un error en el nombre (segundo). */
    private fun pedirNombreYLugar(titulo: String, recuerdo: String, sugerida: File?, usar: (String, File, () -> Unit, (String) -> Unit) -> Unit) {
        val a = App.ajustes(this)
        var donde = sugerida?.takeIf { it.isDirectory } ?: a.getString(recuerdo, null)?.let(::File)?.takeIf { it.isDirectory }
            ?: @Suppress("DEPRECATION") Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val nombre = EditText(this).apply { hint = "Nombre"; setSingleLine(); inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        val lugar = texto("", 14f, R.color.texto2).apply { setPadding(dp(4), dp(12), dp(4), dp(12)) }
        fun rotular() { lugar.text = "Se guarda en ${ElegirCarpeta.rutaCorta(donde)}\nToca para cambiar" }
        rotular(); lugar.setOnClickListener { ElegirCarpeta(this, "¿Dónde lo guardo?", donde.takeIf { it.isDirectory }) { donde = it; rotular() } }
        val caja = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(nombre); addView(lugar) }
        val d = AlertDialog.Builder(this).setTitle(titulo).setView(caja).setPositiveButton("Crear", null).setNegativeButton("Cancelar", null).create()
        d.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE); d.show(); nombre.requestFocus()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { // propio, para no cerrar si falta el nombre
            val n = Traslado.limpiarNombre(nombre.text.toString())
            if (n.isEmpty()) nombre.error = "Ponle un nombre"
            else if (!donde.isDirectory && !donde.mkdirs()) nombre.error = "No se pudo crear aquí"
            else usar(n, donde, { a.edit().putString(recuerdo, donde.path).apply(); d.dismiss() }) { nombre.error = it }
        }
    }

    private fun crearColeccion(alCrear: (Coleccion) -> Unit = { abrirColeccion(it.id) }) = conPermiso {
        pedirNombreYLugar("Crear colección", "dondeColecciones", null) { n, donde, listo, mal ->
            val dir = File(donde, n)
            when {
                dir.isDirectory -> AlertDialog.Builder(this).setTitle("Esa carpeta ya existe").setMessage("¿La uso como colección con lo que tenga dentro?")
                    .setPositiveButton("Usarla") { _, _ -> listo(); guardarColeccion(n, dir, alCrear) }.setNegativeButton("Otro nombre", null).show()
                dir.mkdirs() -> { listo(); guardarColeccion(n, dir, alCrear) }
                else -> mal("No se pudo crear aquí")
            }
        }
    }

    private fun agregarCarpeta() { ElegirCarpeta(this, "Agregar carpeta existente", null) { guardarColeccion(it.name, it) { c -> abrirColeccion(c.id) } } }

    private fun guardarColeccion(nombre: String, dir: File, alCrear: (Coleccion) -> Unit) = hilo.execute {
        val id = base.crearColeccion(nombre, dir); refrescar()
        runOnUiThread { if (id == null) aviso("Esa carpeta ya es una colección") else colecciones.find { it.id == id }?.let(alCrear) }
    }

    private fun quitarColeccion(c: Coleccion) {
        AlertDialog.Builder(this).setTitle("¿Quitar ${c.nombre}?").setMessage("Solo deja de verse como colección. La carpeta y sus archivos se quedan en tu teléfono.")
            .setPositiveButton("Quitar") { _, _ -> if (abierta == c.id) { abierta = -1; recordar() }; hilo.execute { base.quitarColeccion(c.id); refrescar() } }.setNegativeButton("Cancelar", null).show()
    }

    private fun elegirPara(c: Coleccion) = conPermiso { eligiendo = c; marcados.clear(); filtro = null; pintar(); lista.scrollToPosition(0) }

    private fun elegirColeccion(d: Documento) = conPermiso {
        val l = colecciones.filter { c -> c.docs.none { it.id == d.id } }
        AlertDialog.Builder(this).setTitle("Agregar a una colección").setItems((l.map { it.nombre } + "Crear colección…").toTypedArray()) { _, i ->
            if (i < l.size) preguntarTraslado(listOf(d), l[i]) else crearColeccion { preguntarTraslado(listOf(d), it) }
        }.show()
    }

    private fun preguntarTraslado(docs: List<Documento>, c: Coleccion) {
        if (!c.dir.isDirectory) return aviso("La carpeta de ${c.nombre} ya no está en el teléfono")
        val ajenos = docs.count { it.uri.scheme != "file" }; val whats = docs.count { it.uri.path.orEmpty().contains("whatsapp", true) }
        val cuantos = if (docs.size == 1) "«${docs[0].nombre}»" else "${docs.size} documentos"
        val m = buildString {
            append("Mover los saca de donde están y no ocupa más espacio. Copiar deja el original en su lugar.")
            if (whats > 0) append("\n\n${if (docs.size == 1) "Es" else "$whats son"} de WhatsApp: si ${if (whats == 1) "lo" else "los"} mueves, el chat ya no podrá abrirl${if (whats == 1) "o" else "os"}. Mejor copia.")
            if (ajenos in 1 until docs.size) append("\n\n$ajenos ${if (ajenos == 1) "viene" else "vienen"} de fuera del teléfono y solo se ${if (ajenos == 1) "copiará" else "copiarán"}.")
        }
        AlertDialog.Builder(this).setTitle("$cuantos a ${c.nombre}").setNeutralButton("Cancelar", null).setPositiveButton("Copiar") { _, _ -> trasladar(docs, c, false) }.apply {
            if (ajenos < docs.size) { setMessage(m); setNegativeButton("Mover") { _, _ -> trasladar(docs, c, true) } } else setMessage("Se guardará una copia en la colección.")
        }.show()
    }

    private fun trasladar(docs: List<Documento>, c: Coleccion, mover: Boolean) {
        terminarEleccion(); abrirColeccion(c.id)
        val d = AlertDialog.Builder(this).setMessage("Preparando…").setCancelable(false).show(); espera = d
        rastreo.execute { // mismo hilo que el escaneo: así nunca se cruzan
            var mal = 0
            docs.forEachIndexed { i, x ->
                runOnUiThread { d.setMessage("${if (mover) "Moviendo" else "Copiando"} ${i + 1} de ${docs.size}…") }
                runCatching { base.llevar(x, c.dir, mover) }.onFailure { mal++ }
            }
            refrescar()
            runOnUiThread {
                espera = null; if (!isDestroyed) d.dismiss()
                val bien = docs.size - mal
                aviso(if (mal == 0) (if (bien == 1) "Listo, 1 documento" else "Listo, $bien documentos") else "$bien listos. $mal no se pudieron: revisa el espacio libre. Los originales siguen en su lugar.")
            }
        }
    }

    // ---- cuadrícula ----
    private class Mas(val nombre: String, val hacer: () -> Unit)
    private class Boton(val nombre: String, val hacer: () -> Unit)
    private class Resumen(val texto: String, val progreso: Float)
    private var filas = emptyList<Any>()   // String: título de sección; List: tira de recientes; lo demás, su clase

    private fun pintar(animar: Boolean = false) {
        val q = sinAcentos(buscador.text.toString().trim()); val elige = eligiendo; val exp = explorando
        val c = coleccion.takeIf { elige == null && exp == null }
        val raiz = elige == null && exp == null && enColecciones && c == null
        val dentro = elige != null || exp != null || c != null
        val base0 = when { elige != null -> { val ya = elige.docs.mapTo(HashSet()) { it.id }; todos.filter { it.id !in ya } }; exp != null -> todos.filter { it.id in exp.second }; c != null -> c.docs; else -> todos }
        val t = base0.filter { (filtro == null || it.formato == filtro) && (q.isEmpty() || sinAcentos(it.nombre).contains(q)) }
        val limpio = q.isEmpty() && filtro == null

        titulo.text = when { elige != null -> "Agregar a ${elige.nombre}"; exp != null -> exp.first; c != null -> c.nombre; else -> "WiniPDF" }
        titulo.textSize = if (dentro) 20f else 24f; titulo.setPadding(if (dentro) dp(4) else dp(16), 0, 0, 0)
        regresar.visibility = if (dentro) View.VISIBLE else View.GONE
        atras.isEnabled = dentro || buscador.visibility == View.VISIBLE
        confirmar.visibility = if (elige != null && marcados.isNotEmpty()) View.VISIBLE else View.GONE
        confirmar.text = if (marcados.size == 1) "Agregar 1 documento" else "Agregar ${marcados.size} documentos"
        crear.visibility = if (elige == null && exp == null && buscador.visibility != View.VISIBLE) View.VISIBLE else View.GONE
        vacio.visibility = if (cargado && todos.isEmpty() && !enColecciones && !dentro) View.VISIBLE else View.GONE

        filas = if (!cargado) emptyList() else buildList {
            when {
                raiz -> {
                    if (q.isEmpty()) add(Mas("Crear colección") { crearColeccion() })
                    val l = colecciones.filter { q.isEmpty() || sinAcentos(it.nombre).contains(q) }; addAll(l)
                    if (l.isEmpty()) add(if (q.isEmpty()) "Junta tus libros, cómics o documentos en carpetas. Con los tres puntos puedes agregar una que ya tengas." else "Ninguna colección se llama así")
                    if (!this@MainActivity.base.veTodo()) add(Boton("Permitir acceso a los archivos") { pedirTodo() })
                }
                c != null -> {
                    if (limpio) {
                        if (c.lecturas.isNotEmpty()) add(Resumen("${c.lecturas.count { it.leido }} de ${c.lecturas.size} leídos · ${(c.progreso * 100).toInt()} %", c.progreso))
                        else if (c.docs.isEmpty()) add(if (c.dir.isDirectory) "Todavía no hay nada aquí" else "La carpeta de esta colección ya no está en el teléfono")
                    }
                    fun seccion(n: String, l: List<Documento>) { if (l.isNotEmpty()) { add(n); addAll(l) } }
                    val (office, lecturas) = t.partition { it.formato.office }; val (leidos, resto) = lecturas.partition { it.leido }; val (leyendo, nuevos) = resto.partition { it.posicion != null }
                    seccion("Leyendo", leyendo.sortedByDescending { it.abierto }); seccion("Sin empezar", nuevos); seccion("Leídos", leidos); seccion("Documentos", office)
                    if (limpio) add(Mas("Agregar") { elegirPara(c) })
                }
                else -> {
                    if (limpio && !dentro && recientes.isNotEmpty()) { add("Recientes"); add(recientes); add("Todos") }
                    addAll(t)
                }
            }
            if (!raiz && t.isEmpty() && base0.isNotEmpty()) add("Nada con ese nombre o formato")
            if (elige != null && base0.isEmpty()) add("Ya está todo en esta colección")
        }

        filtros.removeAllViews()
        if (elige == null && exp == null) {
            val a = if (enColecciones) "Colecciones" else "Todos"; val b = if (enColecciones) "Todos" else "Colecciones"
            burbuja.poner(a, b, filtro == null, { when { filtro != null -> { filtro = null; pintar() }; abierta >= 0 -> volver(); else -> cambiarVista() } }, animar)
            filtros.addView(burbuja, LinearLayout.LayoutParams(WRAP_CONTENT, dp(40)).apply { marginEnd = dp(8) })
        } else pastilla("Todos", filtro == null) { filtro = null; pintar() }
        if (!raiz) for (f in Formato.entries.filter { f -> base0.any { it.formato == f } }) pastilla(if (f == Formato.COMIC) "Cómics" else f.etiqueta, f == filtro) { filtro = f; pintar() }
        @Suppress("NotifyDataSetChanged") cuadricula.notifyDataSetChanged()
    }

    private fun pastilla(t: String, si: Boolean, tocar: () -> Unit) = filtros.addView(texto(t, 14f, if (si) R.color.sobre_boton else R.color.texto, si).apply {
        gravity = Gravity.CENTER; setPadding(dp(16), 0, dp(16), 0); background = tocable(getColor(if (si) R.color.boton else R.color.panel), dp(18)); setOnClickListener { tocar() }
    }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(36)).apply { marginEnd = dp(8) })

    private fun sinAcentos(s: String) = java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** Portada con nombre y avance. Sirve a documentos (una imagen) y a colecciones (mosaico de cuatro). */
    private inner class Celda(val v: LinearLayout, val marco: FrameLayout, val imagenes: List<ImageView>, val reserva: TextView, val barra: View, val resto: View, val nombre: TextView, val detalle: TextView, val marca: TextView) : RecyclerView.ViewHolder(v) {
        private fun avance(p: Float, ver: Boolean) {
            (barra.layoutParams as LinearLayout.LayoutParams).weight = p; (resto.layoutParams as LinearLayout.LayoutParams).weight = 1 - p
            (barra.parent as View).apply { visibility = if (ver) View.VISIBLE else View.INVISIBLE; requestLayout() }
        }
        fun poner(d: Documento) {
            val portada = imagenes[0]; val elige = eligiendo != null; val si = elige && d.id in marcados
            reserva.text = d.formato.etiqueta; reserva.setTextColor(getColor(when (d.formato) { Formato.WORD -> R.color.word; Formato.EXCEL -> R.color.excel; Formato.POWERPOINT -> R.color.powerpoint; else -> R.color.ambar })); nombre.text = d.nombre
            detalle.text = when { d.leido -> "Leído"; d.posicion == null -> d.formato.etiqueta; else -> "${(d.progreso * 100).toInt()} %" }
            avance(d.progreso, d.posicion != null)
            marca.visibility = if (elige) View.VISIBLE else View.GONE; marca.text = if (si) "✓" else ""
            marca.background = redondo(getColor(if (si) R.color.boton else R.color.borde), dp(14)); marco.alpha = if (elige && !si) .7f else 1f
            Portadas.poner(portada, d) { t -> base.ponerTitulo(d.id, t); v.post { if (portada.tag == d.id) nombre.text = t } }
            v.contentDescription = "${d.nombre}, ${d.formato.etiqueta}, ${detalle.text}" + if (si) ", elegido" else ""
            v.setOnClickListener { if (elige) { if (!marcados.remove(d.id)) marcados += d.id; pintar() } else AbrirActivity.abrir(this@MainActivity, d) }
            v.setOnLongClickListener { if (!elige) opciones(d); true }
        }
        fun poner(c: Coleccion) {
            reserva.text = if (c.docs.isEmpty()) "Vacía" else ""; nombre.text = c.nombre
            detalle.text = if (c.docs.isEmpty()) "0" else "${c.docs.size}" + if (c.lecturas.isEmpty()) "" else " · ${(c.progreso * 100).toInt()} %"; avance(c.progreso, c.lecturas.isNotEmpty())
            val caras = c.lecturas + c.docs.filter { it.formato.office } // las que tienen portada, primero
            imagenes.forEachIndexed { i, img -> caras.getOrNull(i)?.let { d -> Portadas.poner(img, d) { t -> base.ponerTitulo(d.id, t) } } ?: run { img.tag = null; img.setImageBitmap(null) } }
            v.contentDescription = "Colección ${c.nombre}, ${c.docs.size} documentos"
            v.setOnClickListener { abrirColeccion(c.id) }; v.setOnLongClickListener { quitarColeccion(c); true }
        }
    }

    private fun celda(ancho: Int, altoPortada: Int, mosaico: Boolean = false): Celda {
        val v = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(10)); background = tocable(0, dp(12)); layoutParams = RecyclerView.LayoutParams(ancho, WRAP_CONTENT) }
        val marco = FrameLayout(this).apply { background = redondo(getColor(R.color.panel), dp(if (mosaico) 14 else 8)); clipToOutline = true }
        val reserva = texto("", 16f, R.color.ambar, true).apply { gravity = Gravity.CENTER }
        fun imagen() = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        marco.addView(reserva, MATCH_PARENT, MATCH_PARENT)
        val imagenes = if (!mosaico) listOf(imagen().also { marco.addView(it, MATCH_PARENT, MATCH_PARENT) }) else {
            val l = List(4) { imagen().apply { background = redondo(getColor(R.color.fondo), dp(5)); clipToOutline = true } }
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(6)) }
            for (r in 0..1) col.addView(LinearLayout(this).apply { for (k in 0..1) addView(l[r * 2 + k], LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            marco.addView(col, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)); l
        }
        val marca = texto("", 16f, R.color.sobre_boton, true).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        marco.addView(marca, FrameLayout.LayoutParams(dp(28), dp(28), Gravity.TOP or Gravity.END).apply { setMargins(0, dp(6), dp(6), 0) })
        v.addView(marco, MATCH_PARENT, altoPortada)
        val barra = View(this).apply { setBackgroundColor(getColor(R.color.boton)) }; val resto = View(this)
        v.addView(riel(barra, resto), LinearLayout.LayoutParams(MATCH_PARENT, dp(3)).apply { topMargin = dp(6); bottomMargin = dp(4) })
        val nombre = texto("", 13f).apply { setLines(2); ellipsize = TextUtils.TruncateAt.END }; val detalle = texto("", 12f, R.color.texto2)
        v.addView(nombre); v.addView(detalle)
        return Celda(v, marco, imagenes, reserva, barra, resto, nombre, detalle, marca)
    }

    private fun riel(barra: View, resto: View) = LinearLayout(this).apply {
        background = redondo(getColor(R.color.borde), dp(2)); clipToOutline = true
        addView(barra, LinearLayout.LayoutParams(0, MATCH_PARENT, 0f)); addView(resto, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
    }

    private inner class Tira(val datos: List<Documento>) : RecyclerView.Adapter<Celda>() {
        override fun getItemCount() = datos.size
        override fun onCreateViewHolder(p: ViewGroup, t: Int) = celda(dp(124), dp(158))
        override fun onBindViewHolder(c: Celda, i: Int) = c.poner(datos[i])
    }

    private class Simple(v: View) : RecyclerView.ViewHolder(v)

    private val cuadricula = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        override fun getItemCount() = filas.size
        override fun getItemViewType(i: Int) = when (filas[i]) { is String -> 0; is List<*> -> 1; is Documento -> 2; is Coleccion -> 3; is Mas -> 4; is Boton -> 5; else -> 6 }
        override fun onCreateViewHolder(p: ViewGroup, t: Int): RecyclerView.ViewHolder {
            val todoAncho = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
            return when (t) {
                0 -> Simple(texto("", 16f, negrita = true).apply { setPadding(dp(6), dp(12), dp(6), dp(6)); layoutParams = todoAncho })
                1 -> Simple(RecyclerView(this@MainActivity).apply { layoutManager = LinearLayoutManager(context, RecyclerView.HORIZONTAL, false); layoutParams = todoAncho })
                2 -> celda(MATCH_PARENT, dp(150))
                3 -> celda(MATCH_PARENT, dp(150), true)
                4 -> Simple(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(6), dp(10)); layoutParams = todoAncho; background = tocable(0, dp(12))
                    addView(ImageView(context).apply { setImageResource(R.drawable.ic_abrir); scaleType = ImageView.ScaleType.CENTER_INSIDE; setPadding(dp(28), dp(28), dp(28), dp(28)); background = redondo(getColor(R.color.borde), dp(14)) }, MATCH_PARENT, dp(150))
                    addView(texto("", 13f, negrita = true), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(13) })
                })
                5 -> Simple(boton("", true) {}.apply { layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, dp(48)).apply { setMargins(dp(24), dp(12), dp(24), dp(12)) } })
                else -> Simple(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(4), dp(6), dp(8)); layoutParams = todoAncho
                    addView(texto("", 14f, R.color.texto2))
                    addView(riel(View(context).apply { setBackgroundColor(getColor(R.color.boton)) }, View(context)), LinearLayout.LayoutParams(MATCH_PARENT, dp(5)).apply { topMargin = dp(8) })
                })
            }
        }
        @Suppress("UNCHECKED_CAST")
        override fun onBindViewHolder(h: RecyclerView.ViewHolder, i: Int) { when (val f = filas[i]) {
            is String -> (h.itemView as TextView).text = f
            is List<*> -> (h.itemView as RecyclerView).adapter = Tira(f as List<Documento>)
            is Documento -> (h as Celda).poner(f)
            is Coleccion -> (h as Celda).poner(f)
            is Mas -> { ((h.itemView as LinearLayout).getChildAt(1) as TextView).text = f.nombre; h.itemView.contentDescription = f.nombre; h.itemView.setOnClickListener { f.hacer() } }
            is Boton -> { (h.itemView as TextView).text = f.nombre; h.itemView.setOnClickListener { f.hacer() } }
            is Resumen -> (h.itemView as LinearLayout).let { v ->
                (v.getChildAt(0) as TextView).text = f.texto; val r = v.getChildAt(1) as LinearLayout
                (r.getChildAt(0).layoutParams as LinearLayout.LayoutParams).weight = f.progreso; (r.getChildAt(1).layoutParams as LinearLayout.LayoutParams).weight = 1 - f.progreso; r.requestLayout()
            }
        } }
    }

    private fun opciones(d: Documento) {
        val o = ArrayList<Pair<String, () -> Unit>>()
        o += (if (coleccion != null) "Mover o copiar a otra colección" else "Agregar a una colección") to { elegirColeccion(d) }
        if (d.abierto > 0) o += "Quitar de recientes" to { base.quitarDeRecientes(d.id) }
        if (d.posicion != null) o += "Olvidar por dónde iba" to { base.reiniciar(d.id) }
        if (base.esSuelto(d.id)) o += "Quitar de la biblioteca (no borra el archivo)" to { base.quitar(d) }
        AlertDialog.Builder(this).setTitle(d.nombre).setItems(o.map { it.first }.toTypedArray()) { _, i -> o[i].second(); cargar() }.show()
    }
}
